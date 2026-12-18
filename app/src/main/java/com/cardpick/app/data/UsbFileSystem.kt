package com.cardpick.app.data

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

data class ClusterRun(
    val startCluster: Long,
    val clusterCount: Long
)

data class UsbFsNode(
    val name: String,
    val relativePath: String, // e.g. "DCIM/100MSDCF/DSC06273.JPG"
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val firstCluster: Long,
    val noFatChain: Boolean
)

/**
 * Pure Kotlin, zero-dependency, strictly READ-ONLY exFAT & FAT32 filesystem parser
 * over [RawBlockDevice].
 *
 * Performance features:
 * - Zero-FAT-lookup fast path for exFAT contiguous files (NoFatChain = 1, typical for camera photos)
 * - 64KB-paged LRU FAT cache (up to 1MB) for fragmented / FAT32 files
 * - Contiguous cluster run merging so reads issue 256KB synchronous 16KB-URB SCSI READ(10) commands
 * - Strictly double-read verifies all filesystem metadata (MBR/GPT/Boot/FAT/Directories)
 */
abstract class UsbFileSystem(
    protected val blockDevice: RawBlockDevice,
    val fsType: String,
    val partitionStartLba: Long,
    val partitionSectorCount: Long,
    val bytesPerSector: Int,
    val sectorsPerCluster: Int
) {
    val bytesPerCluster: Long = bytesPerSector.toLong() * sectorsPerCluster.toLong()
    val sectorsPerDeviceBlock: Int = (bytesPerSector / blockDevice.blockSize).coerceAtLeast(1)

    abstract val volumeLabel: String
    open val volumeSerialNumber: String = ""
    abstract val rootCluster: Long

    abstract fun listDirectory(dirCluster: Long, dirNoFatChain: Boolean, dirSize: Long, parentRelPath: String): List<UsbFsNode>
    protected abstract fun clusterToPartitionSector(cluster: Long): Long
    protected abstract fun readNextFatCluster(cluster: Long): Long?

    fun listRoot(): List<UsbFsNode> {
        return listDirectory(rootCluster, dirNoFatChain = false, dirSize = 0L, parentRelPath = "")
    }

    fun listNodeChildren(dir: UsbFsNode): List<UsbFsNode> {
        require(dir.isDirectory) { "Not a directory: ${dir.relativePath}" }
        return listDirectory(dir.firstCluster, dir.noFatChain, dir.sizeBytes, dir.relativePath)
    }

    fun resolveRuns(node: UsbFsNode): List<ClusterRun> {
        if (node.firstCluster < 2L) return emptyList()
        val expectedClusters = if (node.sizeBytes > 0L) {
            (node.sizeBytes + bytesPerCluster - 1L) / bytesPerCluster
        } else {
            0L
        }
        if (node.noFatChain && expectedClusters > 0L) {
            return listOf(ClusterRun(node.firstCluster, expectedClusters))
        }

        val runs = mutableListOf<ClusterRun>()
        var current = node.firstCluster
        var runStart = current
        var runLen = 0L
        var totalClusters = 0L
        val maxClusters = if (expectedClusters > 0L) expectedClusters + 2L else 262_144L

        while (current >= 2L && totalClusters < maxClusters) {
            if (runLen == 0L) {
                runStart = current
                runLen = 1L
            } else if (current == runStart + runLen) {
                runLen++
            } else {
                runs.add(ClusterRun(runStart, runLen))
                runStart = current
                runLen = 1L
            }
            totalClusters++
            if (expectedClusters > 0L && totalClusters >= expectedClusters) break
            val next = readNextFatCluster(current) ?: break
            if (next == current) break // cycle guard
            current = next
        }
        if (runLen > 0L) {
            runs.add(ClusterRun(runStart, runLen))
        }
        return runs
    }

    protected fun readFsSectors(
        partRelativeSector: Long,
        fsSectorCount: Int,
        dest: ByteArray,
        destOffset: Int = 0,
        strictVerify: Boolean = false
    ): Boolean {
        val deviceLba = partitionStartLba + partRelativeSector * sectorsPerDeviceBlock.toLong()
        val deviceSectors = fsSectorCount * sectorsPerDeviceBlock
        return if (strictVerify) {
            blockDevice.readSectorsVerified(deviceLba, deviceSectors, dest, destOffset)
        } else {
            blockDevice.readSectors(deviceLba, deviceSectors, dest, destOffset)
        }
    }

    protected fun readDirectoryBytes(dirCluster: Long, noFatChain: Boolean, dirSize: Long): ByteArray {
        val fakeNode = UsbFsNode(
            name = "",
            relativePath = "",
            isDirectory = true,
            sizeBytes = dirSize,
            lastModifiedMillis = 0L,
            firstCluster = dirCluster,
            noFatChain = noFatChain
        )
        val runs = resolveRuns(fakeNode)
        if (runs.isEmpty()) return ByteArray(0)

        // Cap directory read to 16MB to protect against corrupt circular FAT chains
        val maxDirBytes = 16L * 1024L * 1024L
        val rawTotal = runs.sumOf { it.clusterCount } * bytesPerCluster
        val targetBytes = (if (dirSize > 0L) minOf(rawTotal, dirSize) else rawTotal)
            .coerceAtMost(maxDirBytes)
            .toInt()
        if (targetBytes <= 0) return ByteArray(0)

        val out = ByteArray(targetBytes)
        var written = 0
        for (run in runs) {
            if (written >= targetBytes) break
            val runBytes = (run.clusterCount * bytesPerCluster).coerceAtMost((targetBytes - written).toLong())
            val sectorsNeeded = ((runBytes + bytesPerSector - 1L) / bytesPerSector).toInt()
            val startSec = clusterToPartitionSector(run.startCluster)
            if (sectorsNeeded * bytesPerSector == runBytes.toInt() && written + sectorsNeeded * bytesPerSector <= out.size) {
                if (!readFsSectors(startSec, sectorsNeeded, out, written, strictVerify = true)) break
                written += runBytes.toInt()
            } else {
                val tmp = ByteArray(sectorsNeeded * bytesPerSector)
                if (!readFsSectors(startSec, sectorsNeeded, tmp, 0, strictVerify = true)) break
                val toCopy = minOf(runBytes.toInt(), targetBytes - written)
                System.arraycopy(tmp, 0, out, written, toCopy)
                written += toCopy
            }
        }
        return if (written == out.size) out else out.copyOf(written)
    }

    /**
     * Reads [count] bytes starting at file [offset] using pre-resolved [runs].
     * Aligns reads to sector boundaries and issues up to 256KB contiguous SCSI reads.
     */
    internal fun readFileRange(
        fileSize: Long,
        runs: List<ClusterRun>,
        offset: Long,
        dest: ByteArray,
        destOffset: Int,
        count: Int,
        strictVerify: Boolean = false
    ): Int {
        if (offset < 0L || offset >= fileSize || count <= 0 || runs.isEmpty()) return -1
        val toReadTotal = minOf(count.toLong(), fileSize - offset).toInt()
        if (toReadTotal <= 0) return 0

        var filePos = offset
        var remaining = toReadTotal
        var outPos = destOffset
        var runFileStart = 0L

        for (run in runs) {
            if (remaining <= 0) break
            val runBytes = run.clusterCount * bytesPerCluster
            val runFileEnd = runFileStart + runBytes
            if (filePos >= runFileEnd) {
                runFileStart = runFileEnd
                continue
            }

            val offsetInRun = filePos - runFileStart
            val availInRun = runBytes - offsetInRun
            val sliceLen = minOf(remaining.toLong(), availInRun).toInt()

            val firstSecInRun = offsetInRun / bytesPerSector
            val leadTrim = (offsetInRun % bytesPerSector).toInt()
            val lastByteInRun = offsetInRun + sliceLen - 1L
            val lastSecInRun = lastByteInRun / bytesPerSector
            val totalSectorsToRead = (lastSecInRun - firstSecInRun + 1L).toInt()

            val runStartPartSector = clusterToPartitionSector(run.startCluster)
            val maxBatchSectors = (UsbBotBlockDevice.OPTIMAL_SCSI_READ_BYTES / bytesPerSector).coerceAtLeast(1)

            var secCursor = 0
            var sliceRemaining = sliceLen
            var firstBatch = true

            while (sliceRemaining > 0 && secCursor < totalSectorsToRead) {
                val batchSecs = minOf(maxBatchSectors, totalSectorsToRead - secCursor)
                val batchByteLen = batchSecs * bytesPerSector
                val absPartSec = runStartPartSector + firstSecInRun + secCursor

                val skip = if (firstBatch) leadTrim else 0
                val copyLen = minOf(sliceRemaining, batchByteLen - skip)

                // Zero-copy fast path when aligned & buffer fits full sector read
                if (skip == 0 && copyLen == batchByteLen && outPos + batchByteLen <= dest.size) {
                    if (!readFsSectors(absPartSec, batchSecs, dest, outPos, strictVerify = strictVerify)) {
                        throw IOException("USB 扇区读取失败 (sec=$absPartSec count=$batchSecs)")
                    }
                } else {
                    val scratch = ByteArray(batchByteLen)
                    if (!readFsSectors(absPartSec, batchSecs, scratch, 0, strictVerify = strictVerify)) {
                        throw IOException("USB 扇区读取失败 (sec=$absPartSec count=$batchSecs)")
                    }
                    System.arraycopy(scratch, skip, dest, outPos, copyLen)
                }

                outPos += copyLen
                sliceRemaining -= copyLen
                secCursor += batchSecs
                firstBatch = false
            }

            filePos += sliceLen
            remaining -= sliceLen
            runFileStart = runFileEnd
        }

        return outPos - destOffset
    }

    fun openRandomAccess(node: UsbFsNode): RandomAccessReader {
        val runs = resolveRuns(node)
        return UsbFsRandomAccessReader(this, node.sizeBytes, runs)
    }

    fun openInputStream(node: UsbFsNode, strictVerify: Boolean = false): InputStream {
        val runs = resolveRuns(node)
        return UsbFsInputStream(this, node.sizeBytes, runs, strictVerify)
    }

    companion object {
        /**
         * Inspects MBR / GPT / Superfloppy on [blockDevice] and mounts the best exFAT or FAT32
         * partition (preferring one containing a DCIM folder, otherwise the largest valid partition).
         */
        fun mountBestPartition(blockDevice: RawBlockDevice): UsbFileSystem? {
            val sec0 = ByteArray(blockDevice.blockSize)
            if (!blockDevice.readSectorsVerified(0L, 1, sec0, 0)) return null

            val candidatePartitions = LinkedHashMap<Long, Long>()
            val mbrParts = UsbBotProtocol.parseMbrPartitions(sec0)

            // Handle GPT protective MBR (type 0xEE)
            val hasGpt = mbrParts.any { it.typeCode == 0xEE }
            if (hasGpt && blockDevice.blockCount > 34L) {
                val sec1 = ByteArray(blockDevice.blockSize)
                if (blockDevice.readSectorsVerified(1L, 1, sec1, 0)) {
                    val gptHeader = UsbBotProtocol.parseGptHeader(sec1)
                    if (gptHeader != null) {
                        val entriesBytesLen = minOf(
                            gptHeader.numPartitionEntries * gptHeader.sizeOfPartitionEntry,
                            32 * 1024
                        )
                        val entriesSectors = (entriesBytesLen + blockDevice.blockSize - 1) / blockDevice.blockSize
                        val entriesBuf = ByteArray(entriesSectors * blockDevice.blockSize)
                        if (blockDevice.readSectorsVerified(gptHeader.partitionEntriesStartLba, entriesSectors, entriesBuf, 0)) {
                            UsbBotProtocol.parseGptPartitions(entriesBuf, gptHeader)
                                .sortedByDescending { it.sectorCount }
                                .forEach { candidatePartitions.putIfAbsent(it.startLba, it.sectorCount) }
                        }
                    }
                }
            }

            // Standard MBR partitions (largest first)
            mbrParts
                .filter { it.typeCode != 0xEE }
                .sortedByDescending { it.sectorCount }
                .forEach { candidatePartitions.putIfAbsent(it.startLba, it.sectorCount) }

            // Superfloppy fallback (filesystem directly at LBA 0)
            candidatePartitions.putIfAbsent(0L, 0L)

            val mounted = mutableListOf<UsbFileSystem>()
            for ((startLba, partSectorCountHint) in candidatePartitions) {
                val fs = tryMountPartition(blockDevice, startLba, partSectorCountHint)
                if (fs != null) mounted.add(fs)
            }
            if (mounted.isEmpty()) return null
            if (mounted.size == 1) return mounted.first()

            // Prefer partition containing a DCIM directory
            return mounted.firstOrNull { fs ->
                runCatching {
                    fs.listRoot().any { it.isDirectory && it.name.equals("DCIM", ignoreCase = true) }
                }.getOrDefault(false)
            } ?: mounted.first()
        }

        fun tryMountPartition(
            blockDevice: RawBlockDevice,
            partStartLba: Long,
            partSectorCountHint: Long = 0L
        ): UsbFileSystem? {
            if (partStartLba < 0L || partStartLba >= blockDevice.blockCount) return null
            val boot = ByteArray(blockDevice.blockSize)
            if (!blockDevice.readSectorsVerified(partStartLba, 1, boot, 0)) return null
            if (boot.size < 512) return null

            ExFatFileSystem.tryCreate(blockDevice, partStartLba, boot, partSectorCountHint)?.let { return it }
            Fat32FileSystem.tryCreate(blockDevice, partStartLba, boot, partSectorCountHint)?.let { return it }
            return null
        }

        internal fun resolvePartitionSectorCount(
            blockDevice: RawBlockDevice,
            partStartLba: Long,
            partSectorCountHint: Long,
            fsVolumeFsSectors: Long,
            fsBytesPerSector: Int
        ): Long {
            val maxAvail = (blockDevice.blockCount - partStartLba).coerceAtLeast(1L)
            val sectorsPerDevBlock = (fsBytesPerSector / blockDevice.blockSize).coerceAtLeast(1)
            val fsDevSectors = if (fsVolumeFsSectors > 0L && fsVolumeFsSectors <= Long.MAX_VALUE / sectorsPerDevBlock) {
                fsVolumeFsSectors * sectorsPerDevBlock.toLong()
            } else {
                0L
            }
            return when {
                partSectorCountHint > 0L -> minOf(partSectorCountHint, maxAvail)
                fsDevSectors > 0L -> minOf(fsDevSectors, maxAvail)
                else -> maxAvail
            }.coerceAtLeast(1L)
        }

        internal fun readU16Le(buf: ByteArray, off: Int): Int {
            return (buf[off].toInt() and 0xFF) or ((buf[off + 1].toInt() and 0xFF) shl 8)
        }

        internal fun readU32Le(buf: ByteArray, off: Int): Long {
            return (buf[off].toLong() and 0xFFL) or
                ((buf[off + 1].toLong() and 0xFFL) shl 8) or
                ((buf[off + 2].toLong() and 0xFFL) shl 16) or
                ((buf[off + 3].toLong() and 0xFFL) shl 24)
        }

        internal fun readU64Le(buf: ByteArray, off: Int): Long {
            val lo = readU32Le(buf, off)
            val hi = readU32Le(buf, off + 4)
            return lo or (hi shl 32)
        }

        internal fun dosToEpochMillis(
            year: Int,
            month: Int,
            day: Int,
            hour: Int,
            minute: Int,
            second: Int,
            extraMillis: Long = 0L,
            zone: ZoneId = ZoneId.systemDefault()
        ): Long {
            return try {
                val safeMonth = month.coerceIn(1, 12)
                val safeDay = day.coerceIn(1, 31)
                val safeHour = hour.coerceIn(0, 23)
                val safeMin = minute.coerceIn(0, 59)
                val safeSec = second.coerceIn(0, 59)
                val ldt = LocalDateTime.of(year, safeMonth, safeDay, safeHour, safeMin, safeSec)
                ldt.atZone(zone).toInstant().toEpochMilli() + extraMillis
            } catch (_: Exception) {
                0L
            }
        }
    }
}

private class UsbFsRandomAccessReader(
    private val fs: UsbFileSystem,
    override val length: Long,
    private val runs: List<ClusterRun>
) : RandomAccessReader {
    override fun readAt(offset: Long, buffer: ByteArray, destOffset: Int, count: Int): Int {
        return fs.readFileRange(length, runs, offset, buffer, destOffset, count)
    }

    override fun close() {
        // Underlying block device session is managed by UsbDirectDriveManager
    }
}

/**
 * Buffered 256KB sequential InputStream over [UsbFileSystem] backed by self-verifying
 * synchronous 16KB-URB SCSI reads.
 */
private class UsbFsInputStream(
    private val fs: UsbFileSystem,
    private val fileSize: Long,
    private val runs: List<ClusterRun>,
    private val strictVerify: Boolean
) : InputStream() {
    private val chunkSize = UsbBotBlockDevice.OPTIMAL_SCSI_READ_BYTES
    private val buf = ByteArray(chunkSize)
    private var bufPos = 0
    private var bufLen = 0
    private var filePos = 0L

    private fun refill(): Boolean {
        if (filePos >= fileSize) return false
        val toRead = minOf(chunkSize.toLong(), fileSize - filePos).toInt()
        val got = fs.readFileRange(fileSize, runs, filePos, buf, 0, toRead, strictVerify = strictVerify)
        if (got <= 0) return false
        filePos += got
        bufPos = 0
        bufLen = got
        return true
    }

    override fun read(): Int {
        if (bufPos >= bufLen && !refill()) return -1
        return buf[bufPos++].toInt() and 0xFF
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        if (bufPos >= bufLen && !refill()) return -1
        val avail = bufLen - bufPos
        val n = minOf(len, avail)
        System.arraycopy(buf, bufPos, b, off, n)
        bufPos += n
        return n
    }
}

/**
 * LRU-cached 64KB FAT page reader shared by exFAT and FAT32.
 */
private class CachedFatTable(
    private val fatStartPartSector: Long,
    private val fatLengthSectors: Long,
    private val bytesPerSector: Int,
    private val readSectorsFn: (partRelativeSector: Long, fsSectorCount: Int, dest: ByteArray) -> Boolean
) {
    private val pageBytes = 64 * 1024
    private val sectorsPerPage = (pageBytes / bytesPerSector).coerceAtLeast(1)
    private val actualPageBytes = sectorsPerPage * bytesPerSector
    private val maxPages = 16

    private val cache = object : LinkedHashMap<Long, ByteArray>(maxPages + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?): Boolean {
            return size > maxPages
        }
    }

    @Synchronized
    fun readEntryU32(cluster: Long): Long? {
        val byteOffset = cluster * 4L
        val pageIndex = byteOffset / actualPageBytes
        val offsetInPage = (byteOffset % actualPageBytes).toInt()

        var page = cache[pageIndex]
        if (page == null) {
            val secOffsetInFat = pageIndex * sectorsPerPage.toLong()
            if (secOffsetInFat >= fatLengthSectors) return null
            val secsToRead = minOf(sectorsPerPage.toLong(), fatLengthSectors - secOffsetInFat).toInt()
            val data = ByteArray(secsToRead * bytesPerSector)
            if (!readSectorsFn(fatStartPartSector + secOffsetInFat, secsToRead, data)) return null
            page = data
            cache[pageIndex] = page
        }

        if (offsetInPage + 4 > page.size) return null
        return UsbFileSystem.readU32Le(page, offsetInPage)
    }
}

/**
 * Microsoft exFAT Specification read-only implementation.
 */
class ExFatFileSystem private constructor(
    blockDevice: RawBlockDevice,
    partitionStartLba: Long,
    partitionSectorCount: Long,
    bytesPerSector: Int,
    sectorsPerCluster: Int,
    private val fatOffset: Long,
    private val fatLength: Long,
    private val clusterHeapOffset: Long,
    private val clusterCount: Long,
    override val rootCluster: Long,
    override val volumeSerialNumber: String = ""
) : UsbFileSystem(blockDevice, "exFAT", partitionStartLba, partitionSectorCount, bytesPerSector, sectorsPerCluster) {

    private val fatTable = CachedFatTable(fatOffset, fatLength, bytesPerSector) { sec, cnt, dst ->
        readFsSectors(sec, cnt, dst, 0, strictVerify = true)
    }

    @Volatile
    private var cachedVolumeLabel: String? = null

    override val volumeLabel: String
        get() {
            cachedVolumeLabel?.let { return it }
            listRoot()
            return cachedVolumeLabel ?: "SD 卡"
        }

    override fun clusterToPartitionSector(cluster: Long): Long {
        return clusterHeapOffset + (cluster - 2L) * sectorsPerCluster.toLong()
    }

    override fun readNextFatCluster(cluster: Long): Long? {
        val next = fatTable.readEntryU32(cluster) ?: return null
        if (next >= 0xFFFF_FFF8L || next < 2L || next > clusterCount + 1L) return null
        return next
    }

    override fun listDirectory(
        dirCluster: Long,
        dirNoFatChain: Boolean,
        dirSize: Long,
        parentRelPath: String
    ): List<UsbFsNode> {
        val raw = readDirectoryBytes(dirCluster, dirNoFatChain, dirSize)
        if (raw.size < 32) return emptyList()

        val nodes = mutableListOf<UsbFsNode>()
        val totalEntries = raw.size / 32
        var i = 0

        while (i < totalEntries) {
            val base = i * 32
            val entryType = raw[base].toInt() and 0xFF
            if (entryType == 0x00) break

            if (entryType == 0x83) {
                // Volume Label directory entry (root dir)
                val charCount = (raw[base + 1].toInt() and 0xFF).coerceAtMost(11)
                if (charCount > 0) {
                    val label = decodeUtf16Le(raw, base + 2, charCount).trim()
                    if (label.isNotEmpty()) cachedVolumeLabel = label
                }
                i++
                continue
            }

            if (entryType == 0x85) {
                val secondaryCount = raw[base + 1].toInt() and 0xFF
                if (secondaryCount < 2 || i + secondaryCount >= totalEntries) {
                    i++
                    continue
                }
                val storedChecksum = readU16Le(raw, base + 2)
                val computedChecksum = computeExFatEntrySetChecksum(raw, base, 1 + secondaryCount)
                if (storedChecksum != computedChecksum) {
                    i += 1 + secondaryCount
                    continue
                }

                val fileAttr = readU16Le(raw, base + 4)
                val isDir = (fileAttr and 0x10) != 0
                val lastModDos = readU32Le(raw, base + 12)
                val lastMod10ms = raw[base + 21].toInt() and 0xFF
                val lastModTz = raw[base + 23].toInt() and 0xFF

                val streamBase = (i + 1) * 32
                val streamType = raw[streamBase].toInt() and 0xFF
                if (streamType == 0xC0) {
                    val secFlags = raw[streamBase + 1].toInt() and 0xFF
                    val noFatChain = (secFlags and 0x02) != 0
                    val nameLength = raw[streamBase + 3].toInt() and 0xFF
                    val validDataLength = readU64Le(raw, streamBase + 8)
                    val firstCluster = readU32Le(raw, streamBase + 20)
                    val dataLength = readU64Le(raw, streamBase + 24)
                    val effectiveSize = if (isDir) {
                        dataLength.coerceAtLeast(0L)
                    } else if (validDataLength >= 0L && dataLength >= 0L) {
                        minOf(validDataLength, dataLength)
                    } else {
                        dataLength.coerceAtLeast(0L)
                    }

                    val nameBuilder = StringBuilder(nameLength)
                    for (s in 2..secondaryCount) {
                        val nameBase = (i + s) * 32
                        if ((raw[nameBase].toInt() and 0xFF) != 0xC1) continue
                        val remain = nameLength - nameBuilder.length
                        if (remain <= 0) break
                        val take = minOf(15, remain)
                        nameBuilder.append(decodeUtf16Le(raw, nameBase + 2, take))
                    }

                    val name = nameBuilder.toString()
                    if (name.isNotEmpty()) {
                        val relPath = if (parentRelPath.isEmpty()) name else "$parentRelPath/$name"
                        val lastModMs = parseExFatTimestamp(lastModDos, lastMod10ms, lastModTz)
                        nodes.add(
                            UsbFsNode(
                                name = name,
                                relativePath = relPath,
                                isDirectory = isDir,
                                sizeBytes = effectiveSize,
                                lastModifiedMillis = lastModMs,
                                firstCluster = firstCluster,
                                noFatChain = noFatChain
                            )
                        )
                    }
                }
                i += 1 + secondaryCount
                continue
            }

            i++
        }

        return nodes
    }

    private fun parseExFatTimestamp(dos: Long, extra10ms: Int, tzByte: Int): Long {
        if (dos == 0L) return 0L
        val sec = ((dos and 0x1FL) * 2L).toInt()
        val min = ((dos ushr 5) and 0x3FL).toInt()
        val hour = ((dos ushr 11) and 0x1FL).toInt()
        val day = ((dos ushr 16) and 0x1FL).toInt()
        val month = ((dos ushr 21) and 0x0FL).toInt()
        val year = 1980 + ((dos ushr 25) and 0x7FL).toInt()

        val zone: ZoneId = if ((tzByte and 0x80) != 0) {
            var signed7 = tzByte and 0x7F
            if (signed7 >= 64) signed7 -= 128
            ZoneOffset.ofTotalSeconds(signed7 * 15 * 60)
        } else {
            ZoneId.systemDefault()
        }
        return dosToEpochMillis(year, month, day, hour, minute = min, second = sec, extraMillis = extra10ms * 10L, zone = zone)
    }

    private fun decodeUtf16Le(buf: ByteArray, offset: Int, charCount: Int): String {
        val chars = CharArray(charCount)
        for (k in 0 until charCount) {
            val idx = offset + k * 2
            val lo = buf[idx].toInt() and 0xFF
            val hi = buf[idx + 1].toInt() and 0xFF
            chars[k] = ((hi shl 8) or lo).toChar()
        }
        return String(chars)
    }

    companion object {
        fun tryCreate(
            blockDevice: RawBlockDevice,
            partStartLba: Long,
            boot: ByteArray,
            partSectorCountHint: Long = 0L
        ): ExFatFileSystem? {
            if (boot.size < 512) return null
            // Signature "EXFAT   " at bytes 3..10
            val oem = String(boot, 3, 8, Charsets.US_ASCII)
            if (oem != "EXFAT   ") return null
            if ((boot[510].toInt() and 0xFF) != 0x55 || (boot[511].toInt() and 0xFF) != 0xAA) return null

            val bpsShift = boot[108].toInt() and 0xFF
            val spcShift = boot[109].toInt() and 0xFF
            if (bpsShift !in 9..12 || spcShift > (25 - bpsShift)) return null

            val bps = 1 shl bpsShift
            val spc = 1 shl spcShift
            val volumeLength = readU64Le(boot, 72)
            val fatOffset = readU32Le(boot, 80)
            val fatLength = readU32Le(boot, 84)
            val clusterHeapOffset = readU32Le(boot, 88)
            val clusterCount = readU32Le(boot, 92)
            val rootCluster = readU32Le(boot, 96)

            if (fatOffset == 0L || fatLength == 0L || clusterHeapOffset < fatOffset + fatLength ||
                clusterCount < 2L || rootCluster < 2L || rootCluster > clusterCount + 1L
            ) {
                return null
            }

            val partSectors = resolvePartitionSectorCount(
                blockDevice = blockDevice,
                partStartLba = partStartLba,
                partSectorCountHint = partSectorCountHint,
                fsVolumeFsSectors = volumeLength,
                fsBytesPerSector = bps
            )

            val volSerial = readU32Le(boot, 100)
            val serialStr = if (volSerial != 0L) formatVolumeSerialHex(volSerial) else ""
            return ExFatFileSystem(
                blockDevice = blockDevice,
                partitionStartLba = partStartLba,
                partitionSectorCount = partSectors,
                bytesPerSector = bps,
                sectorsPerCluster = spc,
                fatOffset = fatOffset,
                fatLength = fatLength,
                clusterHeapOffset = clusterHeapOffset,
                clusterCount = clusterCount,
                rootCluster = rootCluster,
                volumeSerialNumber = serialStr
            )
        }
    }
}

/**
 * Microsoft FAT32 Specification read-only implementation (with full LFN Unicode filename support).
 */
class Fat32FileSystem private constructor(
    blockDevice: RawBlockDevice,
    partitionStartLba: Long,
    partitionSectorCount: Long,
    bytesPerSector: Int,
    sectorsPerCluster: Int,
    private val fatStartSector: Long,
    private val fatSizeSectors: Long,
    private val dataStartSector: Long,
    private val clusterCount: Long,
    override val rootCluster: Long,
    private val bootLabel: String,
    override val volumeSerialNumber: String = ""
) : UsbFileSystem(blockDevice, "FAT32", partitionStartLba, partitionSectorCount, bytesPerSector, sectorsPerCluster) {

    private val fatTable = CachedFatTable(fatStartSector, fatSizeSectors, bytesPerSector) { sec, cnt, dst ->
        readFsSectors(sec, cnt, dst, 0, strictVerify = true)
    }

    @Volatile
    private var rootVolumeLabel: String? = null

    override val volumeLabel: String
        get() = rootVolumeLabel?.takeIf { it.isNotBlank() }
            ?: bootLabel.takeIf { it.isNotBlank() && !it.equals("NO NAME", ignoreCase = true) }
            ?: "SD 卡"

    override fun clusterToPartitionSector(cluster: Long): Long {
        return dataStartSector + (cluster - 2L) * sectorsPerCluster.toLong()
    }

    override fun readNextFatCluster(cluster: Long): Long? {
        val raw = fatTable.readEntryU32(cluster) ?: return null
        val next = raw and 0x0FFF_FFFFL
        if (next >= 0x0FFF_FFF8L || next < 2L || next > clusterCount + 1L) return null
        return next
    }

    internal data class LfnPart(val seq: Int, val checksum: Int, val text: String, val isLast: Boolean)

    override fun listDirectory(
        dirCluster: Long,
        dirNoFatChain: Boolean,
        dirSize: Long,
        parentRelPath: String
    ): List<UsbFsNode> {
        val raw = readDirectoryBytes(dirCluster, noFatChain = false, dirSize = 0L)
        if (raw.size < 32) return emptyList()

        val nodes = mutableListOf<UsbFsNode>()
        val lfnParts = mutableListOf<LfnPart>()
        val totalEntries = raw.size / 32

        for (i in 0 until totalEntries) {
            val base = i * 32
            val firstByte = raw[base].toInt() and 0xFF
            if (firstByte == 0x00) break
            if (firstByte == 0xE5) {
                lfnParts.clear()
                continue
            }

            val attr = raw[base + 11].toInt() and 0xFF
            if (attr == 0x0F) {
                // Long File Name (LFN) entry
                val seq = firstByte and 0x3F
                val isLast = (firstByte and 0x40) != 0
                val checksum = raw[base + 13].toInt() and 0xFF
                val partText = extractLfnChars(raw, base)
                if (isLast) {
                    lfnParts.clear()
                }
                lfnParts.add(LfnPart(seq, checksum, partText, isLast))
                continue
            }

            if ((attr and 0x08) != 0) {
                // Volume label entry
                val lbl = String(raw, base, 11, Charsets.US_ASCII).trim()
                if (lbl.isNotEmpty()) rootVolumeLabel = lbl
                lfnParts.clear()
                continue
            }

            val checksum = computeShortNameChecksum(raw, base)
            val lfnName = assembleValidatedFat32Lfn(lfnParts, checksum)
            lfnParts.clear()

            val name = lfnName?.takeIf { it.isNotEmpty() } ?: decodeShortName(raw, base)
            if (name == "." || name == ".." || name.isEmpty()) continue

            val isDir = (attr and 0x10) != 0
            val clusterHi = readU16Le(raw, base + 20)
            val clusterLo = readU16Le(raw, base + 26)
            val firstCluster = (((clusterHi shl 16) or clusterLo).toLong()) and 0x0FFF_FFFFL
            val fileSize = readU32Le(raw, base + 28)
            val modTime = readU16Le(raw, base + 22)
            val modDate = readU16Le(raw, base + 24)

            val lastModMs = parseFat32Timestamp(modDate, modTime)
            val relPath = if (parentRelPath.isEmpty()) name else "$parentRelPath/$name"

            nodes.add(
                UsbFsNode(
                    name = name,
                    relativePath = relPath,
                    isDirectory = isDir,
                    sizeBytes = fileSize,
                    lastModifiedMillis = lastModMs,
                    firstCluster = firstCluster,
                    noFatChain = false
                )
            )
        }

        return nodes
    }

    private fun extractLfnChars(raw: ByteArray, base: Int): String {
        val offsets = intArrayOf(
            base + 1, base + 3, base + 5, base + 7, base + 9,
            base + 14, base + 16, base + 18, base + 20, base + 22, base + 24,
            base + 28, base + 30
        )
        val sb = StringBuilder(13)
        for (off in offsets) {
            val code = readU16Le(raw, off)
            if (code == 0x0000 || code == 0xFFFF) break
            sb.append(code.toChar())
        }
        return sb.toString()
    }

    private fun computeShortNameChecksum(raw: ByteArray, base: Int): Int {
        var sum = 0
        for (k in 0 until 11) {
            sum = (((sum and 1) shl 7) or ((sum ushr 1) and 0x7F)) + (raw[base + k].toInt() and 0xFF)
            sum = sum and 0xFF
        }
        return sum
    }

    private fun decodeShortName(raw: ByteArray, base: Int): String {
        val ntRes = raw[base + 12].toInt() and 0xFF
        var baseName = String(raw, base, 8, Charsets.ISO_8859_1).trimEnd(' ')
        var ext = String(raw, base + 8, 3, Charsets.ISO_8859_1).trimEnd(' ')
        if ((ntRes and 0x08) != 0) baseName = baseName.lowercase()
        if ((ntRes and 0x10) != 0) ext = ext.lowercase()
        return if (ext.isNotEmpty()) "$baseName.$ext" else baseName
    }

    private fun parseFat32Timestamp(dosDate: Int, dosTime: Int): Long {
        if (dosDate == 0) return 0L
        val day = dosDate and 0x1F
        val month = (dosDate ushr 5) and 0x0F
        val year = 1980 + ((dosDate ushr 9) and 0x7F)
        val sec = (dosTime and 0x1F) * 2
        val min = (dosTime ushr 5) and 0x3F
        val hour = (dosTime ushr 11) and 0x1F
        return dosToEpochMillis(year, month, day, hour, min, sec)
    }

    companion object {
        fun tryCreate(
            blockDevice: RawBlockDevice,
            partStartLba: Long,
            boot: ByteArray,
            partSectorCountHint: Long = 0L
        ): Fat32FileSystem? {
            if (boot.size < 512) return null
            if ((boot[510].toInt() and 0xFF) != 0x55 || (boot[511].toInt() and 0xFF) != 0xAA) return null

            val bps = readU16Le(boot, 11)
            val spc = boot[13].toInt() and 0xFF
            val reservedSectors = readU16Le(boot, 14)
            val numFats = boot[16].toInt() and 0xFF
            val rootEntryCount = readU16Le(boot, 17)
            val fatSize16 = readU16Le(boot, 22)
            val totalSectors32 = readU32Le(boot, 32)
            val fatSize32 = readU32Le(boot, 36)
            val rootCluster = readU32Le(boot, 44)

            if (bps !in listOf(512, 1024, 2048, 4096)) return null
            if (spc == 0 || (spc and (spc - 1)) != 0) return null
            if (reservedSectors == 0 || numFats == 0 || rootEntryCount != 0 || fatSize16 != 0 || fatSize32 == 0L) {
                return null
            }

            val dataStart = reservedSectors.toLong() + numFats.toLong() * fatSize32
            if (totalSectors32 <= dataStart) return null
            val clusterCount = (totalSectors32 - dataStart) / spc.toLong()
            if (clusterCount < 65525L) return null // FAT32 requires >= 65525 clusters per Microsoft spec
            if (rootCluster < 2L || rootCluster > clusterCount + 1L) return null

            val partSectors = resolvePartitionSectorCount(
                blockDevice = blockDevice,
                partStartLba = partStartLba,
                partSectorCountHint = partSectorCountHint,
                fsVolumeFsSectors = totalSectors32,
                fsBytesPerSector = bps
            )

            val bootLabel = String(boot, 71, 11, Charsets.US_ASCII).trim()
            val volSerial = readU32Le(boot, 67)
            val serialStr = if (volSerial != 0L) formatVolumeSerialHex(volSerial) else ""
            return Fat32FileSystem(
                blockDevice = blockDevice,
                partitionStartLba = partStartLba,
                partitionSectorCount = partSectors,
                bytesPerSector = bps,
                sectorsPerCluster = spc,
                fatStartSector = reservedSectors.toLong(),
                fatSizeSectors = fatSize32,
                dataStartSector = dataStart,
                clusterCount = clusterCount,
                rootCluster = rootCluster,
                bootLabel = bootLabel,
                volumeSerialNumber = serialStr
            )
        }
    }
}

internal fun formatVolumeSerialHex(serial: Long): String {
    val u32 = serial and 0xFFFF_FFFFL
    val hi = (u32 ushr 16) and 0xFFFFL
    val lo = u32 and 0xFFFFL
    return String.format("%04X-%04X", hi, lo)
}

/**
 * Microsoft exFAT Specification §7.4.1.2 Entry Set Checksum across all 32-byte entries in the set,
 * excluding bytes 2 and 3 (the stored SetChecksum field itself) of the primary entry.
 */
internal fun computeExFatEntrySetChecksum(raw: ByteArray, startOffset: Int, entryCount: Int): Int {
    var sum = 0
    val totalBytes = entryCount * 32
    for (idx in 0 until totalBytes) {
        if (idx == 2 || idx == 3) continue
        val b = raw[startOffset + idx].toInt() and 0xFF
        sum = (((sum and 1) shl 15) or (sum ushr 1)) + b
        sum = sum and 0xFFFF
    }
    return sum
}

/**
 * Validates FAT32 LFN parts for matching short-name checksum, last-entry marker, and strictly
 * contiguous 1..N sequence numbers without stripping significant spaces.
 */
internal fun assembleValidatedFat32Lfn(parts: List<Fat32FileSystem.LfnPart>, expectedChecksum: Int): String? {
    if (parts.isEmpty()) return null
    if (parts.any { it.checksum != expectedChecksum }) return null
    val sorted = parts.sortedBy { it.seq }
    if (!sorted.last().isLast) return null
    for (i in sorted.indices) {
        if (sorted[i].seq != i + 1) return null
    }
    val joined = sorted.joinToString("") { it.text }
    return joined.takeIf { it.isNotEmpty() }
}
