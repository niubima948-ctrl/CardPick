package com.cardpick.app.data

import com.cardpick.app.R

import androidx.annotation.VisibleForTesting

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

sealed class OtgCopyResult {
    data class Success(val bytesCopied: Long) : OtgCopyResult()
    data class Truncated(val expectedBytes: Long, val actualBytes: Long) : OtgCopyResult()
    data class CorruptJpeg(val detail: String) : OtgCopyResult()
    data object Empty : OtgCopyResult()
}

data class MpfImageRange(
    val offset: Long,
    val size: Int,
    val isClass2Hd: Boolean
)

data class JpegHeaderMeta(
    val orientationDegrees: Int,
    val mpfPreview: MpfImageRange?,
    val photoMetadata: PhotoMetadata? = null
)

interface RandomAccessReader : AutoCloseable {
    val length: Long
    fun readAt(offset: Long, buffer: ByteArray, destOffset: Int, count: Int): Int
}

object OtgIoEngine {

    const val STREAM_BUFFER_BYTES = 64 * 1024
    const val HEADER_PREFETCH_BYTES = 128 * 1024
    const val MAX_HEADER_SCAN_BYTES = 512 * 1024
    const val EOI_TAIL_SCAN_BYTES = 4096
    const val DEFAULT_ZERO_RUN_THRESHOLD = 512

    val ORIGINAL_RETRY_DELAYS_MS = longArrayOf(250L, 600L, 1200L)
    val THUMB_RETRY_DELAYS_MS = longArrayOf(200L, 550L)

    /**
     * Locates the byte offset immediately after the primary JPEG SOS (0xFF 0xDA) segment header,
     * where entropy-coded scan data begins. Returns -1 if [buf] is not a JPEG or SOS is not reached.
     */
    fun findJpegSosDataStart(buf: ByteArray, length: Int = buf.size): Int {
        val limit = length.coerceAtMost(buf.size)
        if (limit < 4 || !hasJpegSoi(buf, limit)) return -1
        var pos = 2
        while (pos + 2 <= limit) {
            if ((buf[pos].toInt() and 0xFF) != 0xFF) {
                pos++
                continue
            }
            var marker = buf[pos + 1].toInt() and 0xFF
            pos += 2
            while (marker == 0xFF && pos < limit) {
                marker = buf[pos].toInt() and 0xFF
                pos++
            }
            if (marker == 0xD9) return -1
            if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) continue
            if (pos + 2 > limit) return -1
            val segLen = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
            if (segLen < 2) return -1
            val nextPos = pos + segLen
            if (marker == 0xDA) {
                return if (nextPos <= limit) nextPos else -1
            }
            if (nextPos > limit) return -1
            pos = nextPos
        }
        return -1
    }

    /**
     * Scans a JPEG buffer for any contiguous run of >= [threshold] `0x00` bytes strictly inside
     * the entropy-coded scan data (after SOS 0xFF 0xDA and before EOI 0xFF 0xD9).
     * Properly handles JPEG `0xFF 0x00` byte stuffing so stuffed bytes never cause false positives.
     *
     * Returns the starting offset of the first qualifying zero run, or -1 if none is found.
     */
    @VisibleForTesting
    fun findLongZeroRun(
        buf: ByteArray,
        length: Int = buf.size,
        threshold: Int = DEFAULT_ZERO_RUN_THRESHOLD
    ): Int {
        if (threshold <= 0) return -1
        val limit = length.coerceAtMost(buf.size)
        val sosStart = findJpegSosDataStart(buf, limit)
        if (sosStart < 0 || sosStart >= limit) return -1

        var zeroRun = 0
        var zeroStart = -1
        var i = sosStart
        while (i < limit) {
            val b = buf[i].toInt() and 0xFF
            if (b == 0xFF) {
                zeroRun = 0
                zeroStart = -1
                // Skip any fill 0xFF bytes per JPEG spec
                var nextIdx = i + 1
                while (nextIdx < limit && (buf[nextIdx].toInt() and 0xFF) == 0xFF) {
                    nextIdx++
                }
                if (nextIdx >= limit) break
                val marker = buf[nextIdx].toInt() and 0xFF
                when {
                    marker == 0x00 -> {
                        // Stuffed 0xFF 0x00 represents literal 0xFF in entropy data, NOT a zero byte
                        i = nextIdx + 1
                        continue
                    }
                    marker == 0xD9 -> {
                        // Reached primary image EOI
                        break
                    }
                    marker in 0xD0..0xD7 -> {
                        // Restart marker inside entropy stream
                        i = nextIdx + 1
                        continue
                    }
                    else -> {
                        // Unexpected marker inside scan; stop primary entropy scan
                        break
                    }
                }
            } else if (b == 0x00) {
                if (zeroRun == 0) zeroStart = i
                zeroRun++
                if (zeroRun >= threshold) return zeroStart
            } else {
                zeroRun = 0
                zeroStart = -1
            }
            i++
        }
        return -1
    }

    /**
     * Stateful chunked scanner for detecting silent `>= threshold` all-zero runs across streaming
     * JPEG entropy-coded chunks (after SOS, before EOI) without loading the entire file into RAM.
     */
    class JpegEntropyZeroRunScanner(private val threshold: Int = DEFAULT_ZERO_RUN_THRESHOLD) {
        private var zeroRun = 0
        private var inFfEscape = false
        var reachedEoi: Boolean = false
            private set
        var hitCount: Int = 0
            private set

        fun feed(buf: ByteArray, offset: Int, length: Int) {
            if (reachedEoi || length <= 0 || threshold <= 0) return
            val end = (offset + length).coerceAtMost(buf.size)
            var i = offset
            while (i < end && !reachedEoi) {
                val b = buf[i].toInt() and 0xFF
                if (inFfEscape) {
                    when {
                        b == 0xFF -> {
                            // Repeated fill 0xFF
                        }
                        b == 0x00 -> {
                            // Byte-stuffed 0xFF 0x00 -> literal 0xFF, not a zero
                            inFfEscape = false
                            zeroRun = 0
                        }
                        b == 0xD9 -> {
                            inFfEscape = false
                            reachedEoi = true
                        }
                        b in 0xD0..0xD7 -> {
                            inFfEscape = false
                            zeroRun = 0
                        }
                        else -> {
                            inFfEscape = false
                            reachedEoi = true
                        }
                    }
                } else {
                    when (b) {
                        0xFF -> {
                            inFfEscape = true
                            zeroRun = 0
                        }
                        0x00 -> {
                            zeroRun++
                            if (zeroRun == threshold) {
                                hitCount++
                            }
                        }
                        else -> {
                            zeroRun = 0
                        }
                    }
                }
                i++
            }
        }
    }

    fun hasJpegSoi(bytes: ByteArray, length: Int = bytes.size): Boolean {
        return length >= 2 &&
            (bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8
    }

    /**
     * Checks for JPEG EOI marker (0xFF 0xD9) within the trailing window of [bytes].
     * Allowing a bounded trailing window handles both strict camera JPGs (ending right at FF D9)
     * and edited/3rd-party JPGs that append trailing zero padding or metadata after EOI.
     */
    fun hasJpegEoi(bytes: ByteArray, length: Int = bytes.size): Boolean {
        if (length < 2) return false
        val scanStart = (length - EOI_TAIL_SCAN_BYTES).coerceAtLeast(0)
        for (i in length - 2 downTo scanStart) {
            if ((bytes[i].toInt() and 0xFF) == 0xFF && (bytes[i + 1].toInt() and 0xFF) == 0xD9) {
                return true
            }
        }
        return false
    }

    /**
     * Validates a local JPEG file's existence, exact size (when expectedBytes > 0),
     * SOI header (FF D8), and EOI tail (FF D9).
     */
    fun isValidJpegFile(file: File, expectedBytes: Long = 0L): Boolean {
        if (!file.exists() || !file.isFile) return false
        val len = file.length()
        if (len < 4L) return false
        if (expectedBytes > 0L && len != expectedBytes) return false

        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val head = ByteArray(2)
                if (raf.read(head) != 2 || !hasJpegSoi(head, 2)) {
                    return@use false
                }
                val tailLen = minOf(len, EOI_TAIL_SCAN_BYTES.toLong()).toInt()
                val tail = ByteArray(tailLen)
                raf.seek(len - tailLen)
                var readTotal = 0
                while (readTotal < tailLen) {
                    val n = raf.read(tail, readTotal, tailLen - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                hasJpegEoi(tail, readTotal)
            }
        }.getOrDefault(false)
    }

    /**
     * Streams [input] into [output] in 64KB chunks while verifying byte count and JPEG SOI/EOI framing
     * in-flight with zero extra I/O passes.
     */
    fun copyStreamVerified(
        input: InputStream,
        output: OutputStream,
        expectedBytes: Long = 0L,
        verifyJpeg: Boolean = true,
        bufferSize: Int = STREAM_BUFFER_BYTES,
        checkActive: () -> Unit = {},
        onProgress: (percent: Int) -> Unit = {}
    ): OtgCopyResult {
        val buffer = ByteArray(bufferSize)
        val head = ByteArray(2)
        var headFilled = 0
        val tailRing = ByteArray(EOI_TAIL_SCAN_BYTES)
        var tailValidLen = 0
        var totalRead = 0L
        var lastReportedPct = -1

        while (true) {
            checkActive()
            val n = input.read(buffer)
            if (n == -1) break
            if (n == 0) continue

            output.write(buffer, 0, n)

            if (headFilled < 2) {
                val take = minOf(2 - headFilled, n)
                System.arraycopy(buffer, 0, head, headFilled, take)
                headFilled += take
            }

            if (verifyJpeg) {
                if (n >= EOI_TAIL_SCAN_BYTES) {
                    System.arraycopy(buffer, n - EOI_TAIL_SCAN_BYTES, tailRing, 0, EOI_TAIL_SCAN_BYTES)
                    tailValidLen = EOI_TAIL_SCAN_BYTES
                } else if (tailValidLen + n <= EOI_TAIL_SCAN_BYTES) {
                    System.arraycopy(buffer, 0, tailRing, tailValidLen, n)
                    tailValidLen += n
                } else {
                    val keep = EOI_TAIL_SCAN_BYTES - n
                    System.arraycopy(tailRing, tailValidLen - keep, tailRing, 0, keep)
                    System.arraycopy(buffer, 0, tailRing, keep, n)
                    tailValidLen = EOI_TAIL_SCAN_BYTES
                }
            }

            totalRead += n
            if (expectedBytes > 0L) {
                val pct = ((totalRead * 100L) / expectedBytes).toInt().coerceIn(0, 99)
                if (pct >= lastReportedPct + 4) {
                    lastReportedPct = pct
                    onProgress(pct)
                }
            }
        }
        output.flush()

        if (totalRead <= 0L) {
            return OtgCopyResult.Empty
        }
        if (expectedBytes > 0L && totalRead != expectedBytes) {
            return OtgCopyResult.Truncated(expectedBytes = expectedBytes, actualBytes = totalRead)
        }
        if (verifyJpeg) {
            if (!hasJpegSoi(head, headFilled)) {
                return OtgCopyResult.CorruptJpeg(AppStrings.get(R.string.io_err_corrupt_header, "缺少 JPEG 文件头"))
            }
            if (!hasJpegEoi(tailRing, tailValidLen)) {
                return OtgCopyResult.CorruptJpeg(AppStrings.get(R.string.io_err_corrupt_eof, "JPEG 数据不完整"))
            }
        }
        return OtgCopyResult.Success(totalRead)
    }

    /**
     * Atomically copies [input] into [targetFile] via a unique temporary file.
     * Deletes the temp file and never touches [targetFile] if the stream is empty, truncated,
     * corrupt, or cancelled.
     */
    fun copyStreamToFileAtomic(
        input: InputStream,
        targetFile: File,
        expectedBytes: Long = 0L,
        verifyJpeg: Boolean = true,
        bufferSize: Int = STREAM_BUFFER_BYTES,
        checkActive: () -> Unit = {},
        onProgress: (percent: Int) -> Unit = {}
    ): OtgCopyResult {
        targetFile.parentFile?.mkdirs()
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.${System.nanoTime()}.tmp")
        try {
            val result = FileOutputStream(tmpFile).use { out ->
                copyStreamVerified(
                    input = input,
                    output = out,
                    expectedBytes = expectedBytes,
                    verifyJpeg = verifyJpeg,
                    bufferSize = bufferSize,
                    checkActive = checkActive,
                    onProgress = onProgress
                )
            }
            if (result !is OtgCopyResult.Success) {
                runCatching { tmpFile.delete() }
                return result
            }
            if (!tmpFile.exists() || tmpFile.length() != result.bytesCopied) {
                runCatching { tmpFile.delete() }
                return OtgCopyResult.Truncated(result.bytesCopied, tmpFile.length())
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            targetFile.setLastModified(System.currentTimeMillis())
            onProgress(100)
            return result
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            throw t
        }
    }

    /**
     * Single-buffer sequential JPEG header parser: reads up to 128KB (expanding to 512KB only if
     * needed) in ONE sequential OTG read instead of dozens of 2-byte FUSE seek+read syscalls.
     */
    fun parseHeaderWithPrefetch(reader: RandomAccessReader): JpegHeaderMeta {
        val fileLen = reader.length
        val initialSize = if (fileLen > 0L) {
            minOf(fileLen, HEADER_PREFETCH_BYTES.toLong()).toInt()
        } else {
            HEADER_PREFETCH_BYTES
        }
        if (initialSize < 4) return JpegHeaderMeta(0, null)

        val buf = ByteArray(initialSize)
        val read = reader.readAt(0L, buf, 0, initialSize)
        if (read < 4) return JpegHeaderMeta(0, null)

        val h0 = buf[0].toInt() and 0xFF
        val h1 = buf[1].toInt() and 0xFF

        // TIFF-based RAW files (Sony .ARW, Nikon .NEF, DNG, etc.)
        if ((h0 == 'I'.code && h1 == 'I'.code) || (h0 == 'M'.code && h1 == 'M'.code)) {
            return parseTiffRawPreviewMeta(reader, fileLen)
        }
        if (h0 != 0xFF || h1 != 0xD8) {
            return JpegHeaderMeta(0, null)
        }

        val firstPass = parseJpegHeaderFromBuffer(buf, read, fileLen)
        val parsedMeta = runCatching {
            SonyMetadataParser.parseFromJpegHeaderBuffer(buf, read)
        }.getOrNull()
        if (firstPass.mpfPreview != null || firstPass.reachedSos || read < initialSize ||
            (fileLen > 0L && read.toLong() >= fileLen)
        ) {
            return JpegHeaderMeta(firstPass.orientationDegrees, firstPass.mpfPreview, parsedMeta)
        }

        // Rare case: huge XMP/ICC pushed APP2/MPF beyond 128KB -> single sequential top-up to 512KB
        val extendedSize = if (fileLen > 0L) {
            minOf(fileLen, MAX_HEADER_SCAN_BYTES.toLong()).toInt()
        } else {
            MAX_HEADER_SCAN_BYTES
        }
        if (extendedSize <= read) {
            return JpegHeaderMeta(firstPass.orientationDegrees, firstPass.mpfPreview, parsedMeta)
        }
        val bigBuf = ByteArray(extendedSize)
        System.arraycopy(buf, 0, bigBuf, 0, read)
        val extra = reader.readAt(read.toLong(), bigBuf, read, extendedSize - read)
        val total = read + extra.coerceAtLeast(0)
        val secondPass = parseJpegHeaderFromBuffer(bigBuf, total, fileLen)
        val finalMeta = parsedMeta ?: runCatching {
            SonyMetadataParser.parseFromJpegHeaderBuffer(bigBuf, total)
        }.getOrNull()
        return JpegHeaderMeta(
            orientationDegrees = if (secondPass.orientationDegrees != 0) secondPass.orientationDegrees else firstPass.orientationDegrees,
            mpfPreview = secondPass.mpfPreview ?: firstPass.mpfPreview,
            photoMetadata = finalMeta
        )
    }

    internal data class BufferHeaderParseResult(
        val orientationDegrees: Int,
        val mpfPreview: MpfImageRange?,
        val reachedSos: Boolean
    )

    internal fun parseJpegHeaderFromBuffer(
        buf: ByteArray,
        validLen: Int,
        totalFileLen: Long
    ): BufferHeaderParseResult {
        if (validLen < 4 || !hasJpegSoi(buf, validLen)) {
            return BufferHeaderParseResult(0, null, false)
        }

        var pos = 2
        var orientationDegrees = 0
        var bestMpf: MpfImageRange? = null
        var reachedSos = false

        while (pos + 4 <= validLen) {
            val b0 = buf[pos].toInt() and 0xFF
            if (b0 != 0xFF) {
                pos++
                continue
            }
            var marker = buf[pos + 1].toInt() and 0xFF
            pos += 2
            while (marker == 0xFF && pos < validLen) {
                marker = buf[pos].toInt() and 0xFF
                pos++
            }

            if (marker == 0xDA || marker == 0xD9) {
                reachedSos = true
                break
            }
            if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) continue

            if (pos + 2 > validLen) break
            val segLen = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
            if (segLen < 2) break

            val payloadStart = pos + 2
            val payloadLen = segLen - 2
            if (payloadStart + payloadLen > validLen) {
                // Segment extends past current prefetch buffer
                break
            }

            if (marker == 0xE1 && orientationDegrees == 0 && payloadLen in 14..65535) {
                orientationDegrees = parseExifOrientation(buf, payloadStart, payloadLen)
            } else if (marker == 0xE2 && bestMpf == null && payloadLen in 16..65535) {
                val candidate = parseMpfSegment(buf, payloadStart, payloadLen, payloadStart.toLong(), totalFileLen)
                if (candidate != null) {
                    bestMpf = candidate
                }
            }

            pos = payloadStart + payloadLen
            if (bestMpf != null && orientationDegrees != 0) break
        }

        return BufferHeaderParseResult(orientationDegrees, bestMpf, reachedSos)
    }

    private fun parseTiffRawPreviewMeta(reader: RandomAccessReader, fileLen: Long): JpegHeaderMeta {
        val head = ByteArray(8)
        if (reader.readAt(0L, head, 0, 8) < 8) return JpegHeaderMeta(0, null)
        val isLe = when {
            head[0] == 'I'.code.toByte() && head[1] == 'I'.code.toByte() -> true
            head[0] == 'M'.code.toByte() && head[1] == 'M'.code.toByte() -> false
            else -> return JpegHeaderMeta(0, null)
        }
        if (readU16(head, 2, isLe) != 0x002A) return JpegHeaderMeta(0, null)
        val ifd0Offset = readU32(head, 4, isLe)

        var orientationDegrees = 0
        var bestPreview: MpfImageRange? = null

        fun scanIfd(ifdOffset: Long, depth: Int) {
            if (depth > 2 || ifdOffset <= 0L || (fileLen > 0L && ifdOffset + 2 > fileLen)) return
            val countBuf = ByteArray(2)
            if (reader.readAt(ifdOffset, countBuf, 0, 2) < 2) return
            val count = readU16(countBuf, 0, isLe).coerceAtMost(256)
            val tableBytes = ByteArray(count * 12)
            if (reader.readAt(ifdOffset + 2, tableBytes, 0, tableBytes.size) < tableBytes.size) return

            var jpegOffset = 0L
            var jpegLength = 0L
            val subIfdOffsets = mutableListOf<Long>()

            for (i in 0 until count) {
                val ep = i * 12
                val tag = readU16(tableBytes, ep, isLe)
                val type = readU16(tableBytes, ep + 2, isLe)
                val valCount = readU32(tableBytes, ep + 4, isLe)
                when (tag) {
                    0x0112 -> {
                        if (orientationDegrees == 0) {
                            orientationDegrees = mapExifOrientation(readU16(tableBytes, ep + 8, isLe))
                        }
                    }
                    0x0201 -> jpegOffset = readU32(tableBytes, ep + 8, isLe)
                    0x0202 -> jpegLength = readU32(tableBytes, ep + 8, isLe)
                    0x014A -> {
                        if (type == 4 || type == 13) {
                            if (valCount == 1L) {
                                subIfdOffsets.add(readU32(tableBytes, ep + 8, isLe))
                            } else if (valCount in 2L..8L) {
                                val arrOff = readU32(tableBytes, ep + 8, isLe)
                                val subBuf = ByteArray((valCount * 4).toInt())
                                if (reader.readAt(arrOff, subBuf, 0, subBuf.size) == subBuf.size) {
                                    for (s in 0 until valCount.toInt()) {
                                        subIfdOffsets.add(readU32(subBuf, s * 4, isLe))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (jpegOffset > 0L && jpegLength in 8_000L..12_000_000L &&
                (fileLen <= 0L || jpegOffset + jpegLength <= fileLen)
            ) {
                val candidate = MpfImageRange(jpegOffset, jpegLength.toInt(), true)
                if (bestPreview == null || candidate.size > bestPreview!!.size) {
                    bestPreview = candidate
                }
            }

            for (sub in subIfdOffsets) {
                scanIfd(sub, depth + 1)
            }

            if (depth == 0) {
                val nextBuf = ByteArray(4)
                if (reader.readAt(ifdOffset + 2 + count * 12L, nextBuf, 0, 4) == 4) {
                    val nextIfd = readU32(nextBuf, 0, isLe)
                    if (nextIfd > 0L) scanIfd(nextIfd, depth + 1)
                }
            }
        }

        scanIfd(ifd0Offset, 0)
        return JpegHeaderMeta(orientationDegrees, bestPreview)
    }

    private fun parseExifOrientation(buf: ByteArray, start: Int, len: Int): Int {
        if (len < 16) return 0
        if (buf[start] != 'E'.code.toByte() ||
            buf[start + 1] != 'x'.code.toByte() ||
            buf[start + 2] != 'i'.code.toByte() ||
            buf[start + 3] != 'f'.code.toByte() ||
            buf[start + 4].toInt() != 0 ||
            buf[start + 5].toInt() != 0
        ) return 0

        val tiffBase = start + 6
        val limit = start + len
        val isLe = when {
            buf[tiffBase] == 'I'.code.toByte() && buf[tiffBase + 1] == 'I'.code.toByte() -> true
            buf[tiffBase] == 'M'.code.toByte() && buf[tiffBase + 1] == 'M'.code.toByte() -> false
            else -> return 0
        }
        if (readU16(buf, tiffBase + 2, isLe) != 0x002A) return 0

        val firstIfdOffset = readU32(buf, tiffBase + 4, isLe).toInt()
        val ifdPos = tiffBase + firstIfdOffset
        if (ifdPos < tiffBase || ifdPos + 2 > limit) return 0

        val entryCount = readU16(buf, ifdPos, isLe)
        for (i in 0 until entryCount) {
            val ep = ifdPos + 2 + i * 12
            if (ep + 12 > limit) break
            val tag = readU16(buf, ep, isLe)
            if (tag == 0x0112) {
                return mapExifOrientation(readU16(buf, ep + 8, isLe))
            }
        }
        return 0
    }

    private fun parseMpfSegment(
        buf: ByteArray,
        start: Int,
        len: Int,
        payloadFileStart: Long,
        fileLen: Long
    ): MpfImageRange? {
        if (len < 16) return null
        if (buf[start] != 'M'.code.toByte() ||
            buf[start + 1] != 'P'.code.toByte() ||
            buf[start + 2] != 'F'.code.toByte() ||
            buf[start + 3].toInt() != 0
        ) return null

        val tiffBase = start + 4
        val limit = start + len
        val mpHeaderFileOffset = payloadFileStart + 4L
        val isLe = when {
            buf[tiffBase] == 'I'.code.toByte() && buf[tiffBase + 1] == 'I'.code.toByte() -> true
            buf[tiffBase] == 'M'.code.toByte() && buf[tiffBase + 1] == 'M'.code.toByte() -> false
            else -> return null
        }
        if (readU16(buf, tiffBase + 2, isLe) != 0x002A) return null

        val firstIfdOffset = readU32(buf, tiffBase + 4, isLe).toInt()
        val ifdPos = tiffBase + firstIfdOffset
        if (ifdPos < tiffBase || ifdPos + 2 > limit) return null

        val entryCount = readU16(buf, ifdPos, isLe)
        var best: MpfImageRange? = null

        for (i in 0 until entryCount) {
            val ep = ifdPos + 2 + i * 12
            if (ep + 12 > limit) break
            val tag = readU16(buf, ep, isLe)
            if (tag == 0xB002) {
                val byteCount = readU32(buf, ep + 4, isLe).toInt()
                val valOffset = readU32(buf, ep + 8, isLe).toInt()
                val mpTableStart = tiffBase + valOffset
                val numEntries = byteCount / 16
                for (e in 0 until numEntries) {
                    val entryOffset = mpTableStart + e * 16
                    if (entryOffset < tiffBase || entryOffset + 16 > limit) break
                    val attr = readU32(buf, entryOffset, isLe)
                    val imgSize = readU32(buf, entryOffset + 4, isLe)
                    val imgRelOffset = readU32(buf, entryOffset + 8, isLe)

                    if (imgRelOffset <= 0L || imgSize < 8_000L || imgSize > 5_000_000L) continue
                    val absOffset = mpHeaderFileOffset + imgRelOffset
                    if (fileLen > 0L && absOffset + imgSize > fileLen) continue

                    val mpType = attr and 0x00FFFFFFL
                    val isClass2Hd = (mpType == 0x010002L)
                    val candidate = MpfImageRange(absOffset, imgSize.toInt(), isClass2Hd)

                    if (best == null ||
                        (candidate.isClass2Hd && !best.isClass2Hd) ||
                        (candidate.isClass2Hd == best.isClass2Hd && candidate.size > best.size)
                    ) {
                        best = candidate
                    }
                }
            }
        }
        return best
    }

    private fun mapExifOrientation(orient: Int): Int = when (orient) {
        3 -> 180
        6 -> 90
        8 -> 270
        else -> 0
    }

    private fun readU16(buf: ByteArray, offset: Int, littleEndian: Boolean): Int {
        val b0 = buf[offset].toInt() and 0xFF
        val b1 = buf[offset + 1].toInt() and 0xFF
        return if (littleEndian) (b1 shl 8) or b0 else (b0 shl 8) or b1
    }

    private fun readU32(buf: ByteArray, offset: Int, littleEndian: Boolean): Long {
        val b0 = (buf[offset].toInt() and 0xFF).toLong()
        val b1 = (buf[offset + 1].toInt() and 0xFF).toLong()
        val b2 = (buf[offset + 2].toInt() and 0xFF).toLong()
        val b3 = (buf[offset + 3].toInt() and 0xFF).toLong()
        return if (littleEndian) {
            (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
        } else {
            (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }
    }
}
