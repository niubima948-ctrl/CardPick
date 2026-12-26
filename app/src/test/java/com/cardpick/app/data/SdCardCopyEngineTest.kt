package com.cardpick.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

class SdCardCopyEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun makeMinimalJpeg(payloadFill: Byte, extraBytes: Int = 64): ByteArray {
        val out = ByteArray(4 + extraBytes)
        out[0] = 0xFF.toByte()
        out[1] = 0xD8.toByte()
        for (i in 2 until out.size - 2) {
            out[i] = payloadFill
        }
        out[out.size - 2] = 0xFF.toByte()
        out[out.size - 1] = 0xD9.toByte()
        return out
    }

    @Test
    fun expansionPolicy_defaultsIncludeRawExcludeXmpAndNeverIncludeCrop() {
        val photos = listOf(
            SdCopyPhotoDescriptor(
                key = "DSC01001.JPG|5000",
                uri = null,
                name = "DSC01001.JPG",
                sizeBytes = 5_000L,
                flag = PhotoFlag.PICKED,
                relatedFiles = listOf(
                    SdCopyRelatedDescriptor(null, "DSC01001.ARW", 40_000_000L, isRaw = true),
                    SdCopyRelatedDescriptor(null, "DSC01001.xmp", 1_500L, isRaw = false),
                    SdCopyRelatedDescriptor(null, "DSC01001.XML", 900L, isRaw = false)
                ),
                hasCroppedVariant = true
            ),
            SdCopyPhotoDescriptor(
                key = "DSC01002.JPG|6000",
                uri = null,
                name = "DSC01002.JPG",
                sizeBytes = 6_000L,
                flag = PhotoFlag.REJECTED,
                relatedFiles = emptyList(),
                hasCroppedVariant = true
            )
        )

        // Default: RAW on, XMP off, CROP never included, XML never included
        val defaultSummary = SdCardCopyEngine.summarizeDescriptors(photos, SdCopyOptions())
        assertEquals(2, defaultSummary.photoCount)
        assertEquals(1, defaultSummary.rawPhotoCount)
        assertEquals(1, defaultSummary.rawFileCount)
        assertEquals(1, defaultSummary.xmpFileCount)
        assertEquals(1, defaultSummary.rejectedPhotoCount)
        assertEquals(3, defaultSummary.plannedFileCount) // 2 JPG + 1 ARW
        assertEquals(5_000L + 40_000_000L + 6_000L, defaultSummary.plannedTotalBytes)

        // Toggle RAW off, XMP on -> recalculates live
        val xmpOnlySummary = SdCardCopyEngine.summarizeDescriptors(
            photos,
            SdCopyOptions(includeRaw = false, includeXmp = true)
        )
        assertEquals(3, xmpOnlySummary.plannedFileCount) // 2 JPG + 1 XMP
        assertEquals(5_000L + 1_500L + 6_000L, xmpOnlySummary.plannedTotalBytes)

        val xmpOnlyGroups = SdCardCopyEngine.buildPhotoGroupsFromDescriptors(
            photos,
            SdCopyOptions(includeRaw = false, includeXmp = true)
        )
        assertEquals(
            listOf("DSC01001.JPG", "DSC01001.xmp"),
            xmpOnlyGroups[0].items.map { it.originalFileName }
        )
        assertEquals(
            listOf("DSC01002.JPG"),
            xmpOnlyGroups[1].items.map { it.originalFileName }
        )
    }

    @Test
    fun conflictResolution_identicalSizeAlwaysSkippedAcrossAllStrategies() {
        val group = SdCopyPhotoGroup(
            photoKey = "k1",
            primaryFileName = "DSC01234.JPG",
            primaryStem = "DSC01234",
            items = listOf(
                SdCopyFileItem(null, "DSC01234.JPG", 10_000L, SdCopyItemKind.PRIMARY_JPG),
                SdCopyFileItem(null, "DSC01234.ARW", 45_000_000L, SdCopyItemKind.RAW)
            )
        )

        for (strategy in SdCopyConflictStrategy.entries) {
            val existing = mutableMapOf(
                "dsc01234.jpg" to 10_000L,
                "dsc01234.arw" to 45_000_000L
            )
            val plan = SdCardCopyEngine.resolveGroupPlan(group, strategy, existing)
            assertEquals(
                "All identical files must skip under $strategy",
                listOf(SdCopyFileActionKind.SKIP_IDENTICAL, SdCopyFileActionKind.SKIP_IDENTICAL),
                plan.actions.map { it.kind }
            )
        }
    }

    @Test
    fun conflictResolution_autoNumberKeepsJpgRawXmpOnSameNewPrefix() {
        val group = SdCopyPhotoGroup(
            photoKey = "k1",
            primaryFileName = "DSC01234.JPG",
            primaryStem = "DSC01234",
            items = listOf(
                SdCopyFileItem(null, "DSC01234.JPG", 12_000L, SdCopyItemKind.PRIMARY_JPG),
                SdCopyFileItem(null, "DSC01234.ARW", 48_000_000L, SdCopyItemKind.RAW),
                SdCopyFileItem(null, "DSC01234.xmp", 1_400L, SdCopyItemKind.XMP),
                SdCopyFileItem(null, "DSC01234.ARW.xmp", 1_600L, SdCopyItemKind.XMP)
            )
        )

        // Existing JPG has different size -> whole group moves together to DSC01234_1
        val existing = mutableMapOf("dsc01234.jpg" to 9_999L)
        val plan = SdCardCopyEngine.resolveGroupPlan(
            group = group,
            strategy = SdCopyConflictStrategy.AUTO_NUMBER,
            existingFilesLower = existing
        )

        assertEquals("DSC01234_1", plan.targetStem)
        assertEquals(
            listOf("DSC01234_1.JPG", "DSC01234_1.ARW", "DSC01234_1.xmp", "DSC01234_1.ARW.xmp"),
            plan.actions.map { it.targetFileName }
        )
        assertTrue(plan.actions.all { it.kind == SdCopyFileActionKind.WRITE_NEW })

        // Re-running with the updated index is idempotent (matches _1 identical sizes and skips)
        val secondPlan = SdCardCopyEngine.resolveGroupPlan(
            group = group,
            strategy = SdCopyConflictStrategy.AUTO_NUMBER,
            existingFilesLower = existing
        )
        assertEquals("DSC01234_1", secondPlan.targetStem)
        assertTrue(secondPlan.actions.all { it.kind == SdCopyFileActionKind.SKIP_IDENTICAL })
    }

    @Test
    fun conflictResolution_overwriteAndSkipBehaveStrictly() {
        val group = SdCopyPhotoGroup(
            photoKey = "k1",
            primaryFileName = "DSC02000.JPG",
            primaryStem = "DSC02000",
            items = listOf(
                SdCopyFileItem(null, "DSC02000.JPG", 15_000L, SdCopyItemKind.PRIMARY_JPG),
                SdCopyFileItem(null, "DSC02000.ARW", 50_000_000L, SdCopyItemKind.RAW),
                SdCopyFileItem(null, "DSC02000.xmp", 1_200L, SdCopyItemKind.XMP)
            )
        )

        // OVERWRITE: JPG differs -> overwrite, ARW identical -> skip, XMP missing -> write new
        val existingOverwrite = mutableMapOf(
            "dsc02000.jpg" to 11_000L,
            "dsc02000.arw" to 50_000_000L
        )
        val overwritePlan = SdCardCopyEngine.resolveGroupPlan(
            group, SdCopyConflictStrategy.OVERWRITE, existingOverwrite
        )
        assertEquals(
            listOf(
                SdCopyFileActionKind.OVERWRITE,
                SdCopyFileActionKind.SKIP_IDENTICAL,
                SdCopyFileActionKind.WRITE_NEW
            ),
            overwritePlan.actions.map { it.kind }
        )

        // SKIP: Primary JPG collides -> skip JPG and avoid orphaning missing XMP next to foreign JPG
        val existingSkip = mutableMapOf(
            "dsc02000.jpg" to 11_000L,
            "dsc02000.arw" to 50_000_000L
        )
        val skipPlan = SdCardCopyEngine.resolveGroupPlan(
            group, SdCopyConflictStrategy.SKIP, existingSkip
        )
        assertEquals(
            listOf(
                SdCopyFileActionKind.SKIP_CONFLICT,
                SdCopyFileActionKind.SKIP_IDENTICAL,
                SdCopyFileActionKind.SKIP_CONFLICT
            ),
            skipPlan.actions.map { it.kind }
        )
    }

    @Test
    fun freeSpaceCheck_enforces64MiBSafetyReserveAndHandlesUnknownSaf() {
        val reserve = SdCardCopyEngine.SAFETY_RESERVE_BYTES
        assertEquals(64L * 1024L * 1024L, reserve)

        val planned = 100L * 1024L * 1024L
        val exactOk = SdCardCopyEngine.evaluateFreeSpace(planned, planned + reserve)
        assertTrue(exactOk.sufficient)
        assertEquals(0L, exactOk.deficitBytes)
        assertEquals(planned + reserve, exactOk.requiredWithReserveBytes)

        val shortByOne = SdCardCopyEngine.evaluateFreeSpace(planned, planned + reserve - 1L)
        assertFalse(shortByOne.sufficient)
        assertEquals(1L, shortByOne.deficitBytes)

        val unknownSaf = SdCardCopyEngine.evaluateFreeSpace(planned, null)
        assertTrue(unknownSaf.sufficient)
        assertEquals(0L, unknownSaf.deficitBytes)
    }

    @Test
    fun fileCopyBatch_cleansHistoricalTempFilesCopiesAtomicallyAndSkipsOnRepeat() = runBlocking {
        val volumeRoot = tempFolder.newFolder("sd_root")
        val pickedDir = File(volumeRoot, SdCardCopyEngine.PICKED_FOLDER_NAME).apply { mkdirs() }
        val staleTmp = File(pickedDir, "DSC00001.JPG${SdCardCopyEngine.TMP_SUFFIX}").apply {
            writeBytes(byteArrayOf(1, 2, 3))
        }
        val staleBak = File(pickedDir, "DSC00001.JPG${SdCardCopyEngine.BAK_SUFFIX}").apply {
            writeBytes(byteArrayOf(4, 5, 6))
        }

        val jpgBytes = makeMinimalJpeg(0x2A, extraBytes = 256)
        val rawBytes = ByteArray(160 * 1024) { (it % 251).toByte() } // > 2 x 64 KiB streaming chunks
        val xmpBytes = "<x:xmpmeta>rating=5</x:xmpmeta>".toByteArray()

        val group = SdCopyPhotoGroup(
            photoKey = "k1",
            primaryFileName = "DSC03001.JPG",
            primaryStem = "DSC03001",
            items = listOf(
                SdCopyFileItem(null, "DSC03001.JPG", jpgBytes.size.toLong(), SdCopyItemKind.PRIMARY_JPG),
                SdCopyFileItem(null, "DSC03001.ARW", rawBytes.size.toLong(), SdCopyItemKind.RAW),
                SdCopyFileItem(null, "DSC03001.xmp", xmpBytes.size.toLong(), SdCopyItemKind.XMP)
            )
        )
        val payloads = mapOf(
            "DSC03001.JPG" to jpgBytes,
            "DSC03001.ARW" to rawBytes,
            "DSC03001.xmp" to xmpBytes
        )

        val progressCalls = mutableListOf<Pair<Int, Int>>()
        val res1 = SdCardCopyEngine.executeFileCopyBatch(
            volumeRoot = volumeRoot,
            groups = listOf(group),
            options = SdCopyOptions(includeRaw = true, includeXmp = true),
            totalFiles = 3,
            queryAvailableBytes = { 512L * 1024L * 1024L },
            openSourceStream = { item -> payloads[item.originalFileName]?.let(::ByteArrayInputStream) },
            onProgress = { done, total -> progressCalls.add(done to total) }
        )

        assertFalse(staleTmp.exists())
        assertFalse(staleBak.exists())
        assertEquals(1, res1.copiedPhotos)
        assertEquals(0, res1.skippedPhotos)
        assertEquals(0, res1.failedPhotos)
        assertEquals(3, res1.copiedFiles)
        assertFalse(res1.cancelled)
        assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), progressCalls)
        assertArrayEquals(jpgBytes, File(pickedDir, "DSC03001.JPG").readBytes())
        assertArrayEquals(rawBytes, File(pickedDir, "DSC03001.ARW").readBytes())
        assertArrayEquals(xmpBytes, File(pickedDir, "DSC03001.xmp").readBytes())

        // Repeat copy: all identical files skipped cleanly
        val res2 = SdCardCopyEngine.executeFileCopyBatch(
            volumeRoot = volumeRoot,
            groups = listOf(group),
            options = SdCopyOptions(includeRaw = true, includeXmp = true),
            totalFiles = 3,
            queryAvailableBytes = { 512L * 1024L * 1024L },
            openSourceStream = { error("Identical files must not be re-read") },
            onProgress = { _, _ -> }
        )
        assertEquals(0, res2.copiedPhotos)
        assertEquals(1, res2.skippedPhotos)
        assertEquals(3, res2.skippedFiles)
    }

    @Test
    fun fileCopyBatch_cancellationStopsMidStreamCleansPartialAndPreservesCompleted() = runBlocking {
        val volumeRoot = tempFolder.newFolder("sd_cancel_root")
        val jpg1 = makeMinimalJpeg(0x11, extraBytes = 128)
        val bigRaw2 = ByteArray(256 * 1024) { 0x55 } // 4 chunks of 64 KiB

        val groups = listOf(
            SdCopyPhotoGroup(
                photoKey = "k1",
                primaryFileName = "DSC04001.JPG",
                primaryStem = "DSC04001",
                items = listOf(
                    SdCopyFileItem(null, "DSC04001.JPG", jpg1.size.toLong(), SdCopyItemKind.PRIMARY_JPG)
                )
            ),
            SdCopyPhotoGroup(
                photoKey = "k2",
                primaryFileName = "DSC04002.ARW",
                primaryStem = "DSC04002",
                items = listOf(
                    SdCopyFileItem(null, "DSC04002.ARW", bigRaw2.size.toLong(), SdCopyItemKind.RAW)
                )
            )
        )

        var result: SdCopyResult? = null
        val jobScope = this
        // Cancel after the first chunk of the second file is read
        result = SdCardCopyEngine.executeFileCopyBatch(
            volumeRoot = volumeRoot,
            groups = groups,
            options = SdCopyOptions(includeRaw = true, includeXmp = false),
            totalFiles = 2,
            queryAvailableBytes = { 512L * 1024L * 1024L },
            openSourceStream = { item ->
                if (item.originalFileName == "DSC04001.JPG") {
                    ByteArrayInputStream(jpg1)
                } else {
                    object : InputStream() {
                        private var readCalls = 0
                        private var offset = 0
                        override fun read(): Int = -1
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            if (readCalls >= 1) {
                                throw CancellationException("User cancelled mid-stream")
                            }
                            readCalls++
                            val take = minOf(len, bigRaw2.size - offset)
                            System.arraycopy(bigRaw2, offset, b, off, take)
                            offset += take
                            return take
                        }
                    }
                }
            },
            onProgress = { _, _ -> }
        )

        val pickedDir = File(volumeRoot, SdCardCopyEngine.PICKED_FOLDER_NAME)
        assertTrue(result.cancelled)
        assertEquals(1, result.copiedPhotos)
        assertTrue(File(pickedDir, "DSC04001.JPG").exists())
        assertArrayEquals(jpg1, File(pickedDir, "DSC04001.JPG").readBytes())
        assertFalse(File(pickedDir, "DSC04002.ARW").exists())
        // Zero leftover ._cp_tmp.part files
        val remainingTemps = pickedDir.listFiles().orEmpty().filter {
            SdCardCopyEngine.isTempArtifactName(it.name)
        }
        assertTrue("Expected zero temp artifacts after cancel, found: $remainingTemps", remainingTemps.isEmpty())
    }

    @Test
    fun fileCopyBatch_rejectsWhenFreeSpaceBelow64MiBReserve() = runBlocking {
        val volumeRoot = tempFolder.newFolder("sd_low_space")
        val jpg = makeMinimalJpeg(0x33, extraBytes = 1024)
        val group = SdCopyPhotoGroup(
            photoKey = "k1",
            primaryFileName = "DSC05001.JPG",
            primaryStem = "DSC05001",
            items = listOf(SdCopyFileItem(null, "DSC05001.JPG", jpg.size.toLong(), SdCopyItemKind.PRIMARY_JPG))
        )

        val res = SdCardCopyEngine.executeFileCopyBatch(
            volumeRoot = volumeRoot,
            groups = listOf(group),
            options = SdCopyOptions(),
            totalFiles = 1,
            queryAvailableBytes = { SdCardCopyEngine.SAFETY_RESERVE_BYTES }, // missing jpg.size bytes
            openSourceStream = { ByteArrayInputStream(jpg) },
            onProgress = { _, _ -> }
        )

        assertTrue(res.outOfSpace)
        assertEquals(0, res.copiedPhotos)
        val pickedDir = File(volumeRoot, SdCardCopyEngine.PICKED_FOLDER_NAME)
        assertFalse(File(pickedDir, "DSC05001.JPG").exists())
    }

    @Test
    fun scanExclusionAndSafRootValidation_matchExpectedContracts() {
        assertTrue(SdCardCopyEngine.isIgnoredPickedOutputDirName("CardPick_Picked"))
        assertTrue(SdCardCopyEngine.isIgnoredPickedOutputDirName("cardpick_picked"))
        assertTrue(SdCardCopyEngine.isIgnoredPickedOutputDirName("CARDPICK_PICKED"))
        assertFalse(SdCardCopyEngine.isIgnoredPickedOutputDirName("DCIM"))
        assertFalse(SdCardCopyEngine.isIgnoredPickedOutputDirName("CROP"))
        assertFalse(SdCardCopyEngine.isIgnoredPickedOutputDirName("CardPick_Picked_2"))

        // SAF root check contract reused by SdCardCopyEngine.inspectTarget
        assertTrue(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1234-5678:", "SD"))
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1234-5678:DCIM", "DCIM"))
        assertFalse(A7cPluginProtocol.isSafTreeLikelyVolumeRoot("1234-5678:DCIM/100MSDCF", "100MSDCF"))
    }

    /**
     * Pure-JVM mock implementing [FatFsVolumeOps] with virtual-size file support so tests can
     * exercise >64 MB RAW 64 KiB streaming copy without allocating >64 MB heap arrays.
     */
    private class StreamingMockFatFsVolume(
        var availableBytes: Long = 512L * 1024L * 1024L
    ) : FatFsVolumeOps {
        val dirs = linkedSetOf("/")
        val fileSizes = linkedMapOf<String, Long>()
        val filePayloads = linkedMapOf<String, ByteArray>()
        val corruptJpegPaths = linkedSetOf<String>()
        val readOnlyFiles = linkedSetOf<String>()
        var syncCalls = 0
        var streamCopyCalls = 0
        var maxChunkBytesSeen = 0
        var cancelOnFilePath: String? = null
        var cancelAfterChunksInFile: Int = Int.MAX_VALUE
        var diskFullOnFilePath: String? = null
        var diskFullAfterBytesInFile: Long = Long.MAX_VALUE
        val copiedByteProgressEvents = mutableListOf<Triple<String, Long, Long>>()

        fun putVirtualFile(path: String, sizeBytes: Long, readOnly: Boolean = false) {
            val norm = normalizePath(path)
            ensureDir(parentOf(norm))
            fileSizes[norm] = sizeBytes
            filePayloads.remove(norm)
            if (readOnly) readOnlyFiles.add(norm)
        }

        fun putRealFile(path: String, bytes: ByteArray, readOnly: Boolean = false) {
            val norm = normalizePath(path)
            ensureDir(parentOf(norm))
            filePayloads[norm] = bytes.copyOf()
            fileSizes[norm] = bytes.size.toLong()
            if (readOnly) readOnlyFiles.add(norm)
        }

        private fun parentOf(norm: String): String {
            val idx = norm.lastIndexOf('/')
            return if (idx <= 0) "/" else norm.substring(0, idx)
        }

        override fun normalizePath(raw: String): String {
            val cleaned = raw.replace('\\', '/').trim()
            val parts = cleaned.split('/').filter { it.isNotEmpty() && it != "." }
            require(parts.none { it == ".." }) { "Invalid path: $raw" }
            return if (parts.isEmpty()) "/" else "/" + parts.joinToString("/")
        }

        override fun stat(path: String): FatFsStat? {
            val norm = normalizePath(path)
            if (norm in dirs) return FatFsStat(0L, true, 0L, false)
            val sz = fileSizes[norm] ?: return null
            return FatFsStat(sz, false, 0L, norm in readOnlyFiles)
        }

        override fun exists(path: String): Boolean = stat(path) != null

        override fun listDir(path: String): List<FatFsDirEntry> {
            val norm = normalizePath(path)
            if (norm !in dirs) throw FatFsException(FatFsNativeBridge.FR_NO_PATH, "missing dir $norm")
            val out = mutableListOf<FatFsDirEntry>()
            for (d in dirs) {
                if (d != "/" && parentOf(d) == norm) {
                    out.add(FatFsDirEntry(d.substringAfterLast('/'), true, 0L, false))
                }
            }
            for ((f, sz) in fileSizes) {
                if (parentOf(f) == norm) {
                    out.add(FatFsDirEntry(f.substringAfterLast('/'), false, sz, f in readOnlyFiles))
                }
            }
            return out
        }

        override fun mkdir(path: String) {
            val norm = normalizePath(path)
            dirs.add(norm)
        }

        override fun ensureDir(path: String) {
            val norm = normalizePath(path)
            if (norm == "/") return
            var cur = ""
            for (seg in norm.removePrefix("/").split('/')) {
                cur = "$cur/$seg"
                dirs.add(cur)
            }
        }

        override fun readBytes(path: String, maxBytes: Int): ByteArray {
            val norm = normalizePath(path)
            return filePayloads[norm]?.copyOf()
                ?: throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "no payload $norm")
        }

        override fun writeFileRaw(path: String, bytes: ByteArray) {
            putRealFile(path, bytes)
        }

        override fun unlink(path: String) {
            if (!unlinkIfExists(path)) {
                throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "missing $path")
            }
        }

        override fun unlinkIfExists(path: String): Boolean {
            val norm = normalizePath(path)
            if (norm in readOnlyFiles) {
                throw FatFsException(FatFsNativeBridge.FR_DENIED, "read-only $norm")
            }
            val removed = fileSizes.remove(norm) != null
            filePayloads.remove(norm)
            return removed
        }

        override fun rename(oldPath: String, newPath: String) {
            val normOld = normalizePath(oldPath)
            val normNew = normalizePath(newPath)
            if (normNew in fileSizes || normNew in dirs) {
                throw FatFsException(FatFsNativeBridge.FR_EXIST, "exists $normNew")
            }
            val sz = fileSizes.remove(normOld)
                ?: throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "missing $normOld")
            fileSizes[normNew] = sz
            filePayloads.remove(normOld)?.let { filePayloads[normNew] = it }
            if (readOnlyFiles.remove(normOld)) readOnlyFiles.add(normNew)
        }

        override fun clearReadOnly(path: String) = setReadOnly(path, false)

        override fun setReadOnly(path: String, readOnly: Boolean) {
            val norm = normalizePath(path)
            if (readOnly) readOnlyFiles.add(norm) else readOnlyFiles.remove(norm)
        }

        override fun freeBytes(): Long = availableBytes

        override fun sync() {
            syncCalls++
        }

        override fun copyFileStreaming(
            srcPath: String,
            dstTmpPath: String,
            dstFinalPath: String,
            verifyJpeg: Boolean,
            callback: FatFsStreamCopyCallback?
        ): FatFsStreamCopyResult {
            streamCopyCalls++
            val normSrc = normalizePath(srcPath)
            val normTmp = normalizePath(dstTmpPath)
            val normFinal = normalizePath(dstFinalPath)
            val expectedSize = fileSizes[normSrc]
                ?: throw FatFsException(FatFsNativeBridge.FR_NO_FILE, "missing src $normSrc")

            // Simulate creating temporary file during streaming
            fileSizes[normTmp] = 0L

            if (callback?.isCancelled() == true) {
                unlinkIfExists(normTmp)
                return FatFsStreamCopyResult(0L, cancelled = true)
            }

            val chunkSize = 65536
            var copied = 0L
            var chunks = 0
            var lastReported = 0L
            while (copied < expectedSize) {
                if (callback?.isCancelled() == true ||
                    (normFinal == cancelOnFilePath && chunks >= cancelAfterChunksInFile)
                ) {
                    unlinkIfExists(normTmp)
                    return FatFsStreamCopyResult(copied, cancelled = true)
                }
                val take = minOf(chunkSize.toLong(), expectedSize - copied).toInt()
                if (take > maxChunkBytesSeen) maxChunkBytesSeen = take
                if (normFinal == diskFullOnFilePath && copied + take > diskFullAfterBytesInFile) {
                    unlinkIfExists(normTmp)
                    throw FatFsException(FatFsNativeBridge.FR_DISK_FULL, "disk full mid-stream")
                }
                copied += take
                chunks++
                fileSizes[normTmp] = copied
                if (copied == expectedSize || copied - lastReported >= 512L * 1024L) {
                    lastReported = copied
                    callback?.onProgress(copied, expectedSize)
                    copiedByteProgressEvents.add(Triple(normFinal, copied, expectedSize))
                }
            }

            if (verifyJpeg) {
                val payload = filePayloads[normSrc]
                val bad = normSrc in corruptJpegPaths ||
                    (payload != null && (!OtgIoEngine.hasJpegSoi(payload) || !OtgIoEngine.hasJpegEoi(payload)))
                if (bad) {
                    unlinkIfExists(normTmp)
                    throw FatFsException(FatFsNativeBridge.FR_CORRUPT_JPEG, "corrupt jpeg")
                }
            }

            filePayloads[normSrc]?.let { filePayloads[normTmp] = it.copyOf() }
            rename(normTmp, normFinal)
            availableBytes = (availableBytes - copied).coerceAtLeast(0L)
            return FatFsStreamCopyResult(copied, cancelled = false)
        }
    }

    @Test
    fun fatFsCopyBatch_streamsOver64MbRawIn64KiBChunksWithThrottledProgress() {
        val raw70Mb = 70L * 1024L * 1024L // Exceeds old 64 MB ByteArray JNI limit
        val jpg = makeMinimalJpeg(0x2B, extraBytes = 256)
        val xmp = "<x:xmpmeta>rating=5</x:xmpmeta>".toByteArray()

        val vol = StreamingMockFatFsVolume(availableBytes = 512L * 1024L * 1024L)
        vol.putRealFile("/DCIM/100MSDCF/DSC06001.JPG", jpg)
        vol.putVirtualFile("/DCIM/100MSDCF/DSC06001.ARW", raw70Mb)
        vol.putRealFile("/DCIM/100MSDCF/DSC06001.xmp", xmp)
        vol.putRealFile("/CROP/DSC06001.JPG", makeMinimalJpeg(0x7F, extraBytes = 64))

        val descriptor = SdCopyPhotoDescriptor(
            key = "k1",
            uri = null,
            name = "DSC06001.JPG",
            sizeBytes = jpg.size.toLong(),
            relatedFiles = listOf(
                SdCopyRelatedDescriptor(null, "DSC06001.ARW", raw70Mb, isRaw = true),
                SdCopyRelatedDescriptor(null, "DSC06001.xmp", xmp.size.toLong(), isRaw = false)
            ),
            hasCroppedVariant = true
        )
        val groups = SdCardCopyEngine.buildPhotoGroupsFromDescriptors(
            listOf(descriptor),
            SdCopyOptions(includeRaw = true, includeXmp = true)
        )
        val pathMap = mapOf(
            "DSC06001.JPG" to "/DCIM/100MSDCF/DSC06001.JPG",
            "DSC06001.ARW" to "/DCIM/100MSDCF/DSC06001.ARW",
            "DSC06001.xmp" to "/DCIM/100MSDCF/DSC06001.xmp"
        )

        val progress = mutableListOf<Pair<Int, Int>>()
        val res = SdCardCopyEngine.executeFatFsCopyBatch(
            vol = vol,
            groups = groups,
            options = SdCopyOptions(includeRaw = true, includeXmp = true),
            totalFiles = 3,
            resolveSourcePath = { pathMap[it.originalFileName] },
            onProgress = { done, total -> progress.add(done to total) }
        )

        assertEquals(1, res.copiedPhotos)
        assertEquals(3, res.copiedFiles)
        assertEquals(0, res.failedPhotos)
        assertFalse(res.cancelled)
        assertFalse(res.outOfSpace)
        assertEquals(65536, vol.maxChunkBytesSeen)
        assertEquals(3, vol.streamCopyCalls)
        assertEquals(raw70Mb, vol.stat("/CardPick_Picked/DSC06001.ARW")?.sizeBytes)
        assertArrayEquals(jpg, vol.readBytes("/CardPick_Picked/DSC06001.JPG"))
        assertArrayEquals(xmp, vol.readBytes("/CardPick_Picked/DSC06001.xmp"))
        assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), progress)
        // Throttled: 70 MB / 512 KiB = 140 events (far less than 1120 chunk iterations)
        val rawProgressEvents = vol.copiedByteProgressEvents.count { it.first == "/CardPick_Picked/DSC06001.ARW" }
        assertEquals(140, rawProgressEvents)
        assertTrue(vol.syncCalls >= 1)
    }

    @Test
    fun fatFsCopyBatch_autoSkipIdenticalAndAutoNumberConflictKeepsGroupPrefixConsistent() {
        val vol = StreamingMockFatFsVolume(availableBytes = 512L * 1024L * 1024L)
        val jpg1 = makeMinimalJpeg(0x12, extraBytes = 128)
        val raw1 = ByteArray(128 * 1024) { 0x34 }
        val xmp1 = "<x:xmpmeta>5</x:xmpmeta>".toByteArray()

        // Existing identical files -> must skip without calling copyFileStreaming
        vol.putRealFile("/DCIM/100MSDCF/DSC07001.JPG", jpg1)
        vol.putRealFile("/CardPick_Picked/DSC07001.JPG", jpg1)

        // Existing colliding JPG with different size -> entire group moves to DSC07002_1
        val jpg2 = makeMinimalJpeg(0x22, extraBytes = 200)
        vol.putRealFile("/DCIM/100MSDCF/DSC07002.JPG", jpg2)
        vol.putRealFile("/DCIM/100MSDCF/DSC07002.ARW", raw1)
        vol.putRealFile("/DCIM/100MSDCF/DSC07002.xmp", xmp1)
        vol.putRealFile("/CardPick_Picked/DSC07002.JPG", makeMinimalJpeg(0x99.toByte(), extraBytes = 50))

        val groups = listOf(
            SdCopyPhotoGroup(
                photoKey = "k1",
                primaryFileName = "DSC07001.JPG",
                primaryStem = "DSC07001",
                items = listOf(SdCopyFileItem(null, "DSC07001.JPG", jpg1.size.toLong(), SdCopyItemKind.PRIMARY_JPG))
            ),
            SdCopyPhotoGroup(
                photoKey = "k2",
                primaryFileName = "DSC07002.JPG",
                primaryStem = "DSC07002",
                items = listOf(
                    SdCopyFileItem(null, "DSC07002.JPG", jpg2.size.toLong(), SdCopyItemKind.PRIMARY_JPG),
                    SdCopyFileItem(null, "DSC07002.ARW", raw1.size.toLong(), SdCopyItemKind.RAW),
                    SdCopyFileItem(null, "DSC07002.xmp", xmp1.size.toLong(), SdCopyItemKind.XMP)
                )
            )
        )

        val res = SdCardCopyEngine.executeFatFsCopyBatch(
            vol = vol,
            groups = groups,
            options = SdCopyOptions(includeRaw = true, includeXmp = true),
            totalFiles = 4,
            resolveSourcePath = { "/DCIM/100MSDCF/${it.originalFileName}" },
            onProgress = { _, _ -> }
        )

        assertEquals(1, res.skippedPhotos)
        assertEquals(1, res.copiedPhotos)
        assertEquals(1, res.skippedFiles)
        assertEquals(3, res.copiedFiles)
        assertEquals(3, vol.streamCopyCalls) // Skipped identical file was NOT re-copied
        assertTrue(vol.exists("/CardPick_Picked/DSC07002_1.JPG"))
        assertTrue(vol.exists("/CardPick_Picked/DSC07002_1.ARW"))
        assertTrue(vol.exists("/CardPick_Picked/DSC07002_1.xmp"))
    }

    @Test
    fun fatFsCopyBatch_cancelsAtChunkBoundaryCleansTempAndPreservesCompleted() {
        val vol = StreamingMockFatFsVolume(availableBytes = 512L * 1024L * 1024L)
        val jpg1 = makeMinimalJpeg(0x01, extraBytes = 128)
        vol.putRealFile("/DCIM/100MSDCF/DSC08001.JPG", jpg1)
        vol.putVirtualFile("/DCIM/100MSDCF/DSC08002.ARW", 10L * 1024L * 1024L)
        vol.cancelOnFilePath = "/CardPick_Picked/DSC08002.ARW"
        vol.cancelAfterChunksInFile = 2

        val groups = listOf(
            SdCopyPhotoGroup(
                photoKey = "k1",
                primaryFileName = "DSC08001.JPG",
                primaryStem = "DSC08001",
                items = listOf(SdCopyFileItem(null, "DSC08001.JPG", jpg1.size.toLong(), SdCopyItemKind.PRIMARY_JPG))
            ),
            SdCopyPhotoGroup(
                photoKey = "k2",
                primaryFileName = "DSC08002.ARW",
                primaryStem = "DSC08002",
                items = listOf(SdCopyFileItem(null, "DSC08002.ARW", 10L * 1024L * 1024L, SdCopyItemKind.RAW))
            )
        )

        val res = SdCardCopyEngine.executeFatFsCopyBatch(
            vol = vol,
            groups = groups,
            options = SdCopyOptions(includeRaw = true, includeXmp = false),
            totalFiles = 2,
            resolveSourcePath = { "/DCIM/100MSDCF/${it.originalFileName}" },
            onProgress = { _, _ -> }
        )

        assertTrue(res.cancelled)
        assertEquals(1, res.copiedPhotos)
        assertArrayEquals(jpg1, vol.readBytes("/CardPick_Picked/DSC08001.JPG"))
        assertFalse(vol.exists("/CardPick_Picked/DSC08002.ARW"))
        assertTrue(
            "Zero temp files must remain after chunk-boundary cancel",
            vol.listDir("/CardPick_Picked").none { FatFsAtomicOperations.isInternalArtifactName(it.name) }
        )
    }

    @Test
    fun fatFsCopyBatch_enforces64MiBReserveAndHandlesMidStreamDiskFull() {
        val jpg = makeMinimalJpeg(0x05, extraBytes = 256)
        val volLow = StreamingMockFatFsVolume(availableBytes = SdCardCopyEngine.SAFETY_RESERVE_BYTES)
        volLow.putRealFile("/DCIM/100MSDCF/DSC09001.JPG", jpg)
        val group = listOf(
            SdCopyPhotoGroup(
                photoKey = "k1",
                primaryFileName = "DSC09001.JPG",
                primaryStem = "DSC09001",
                items = listOf(SdCopyFileItem(null, "DSC09001.JPG", jpg.size.toLong(), SdCopyItemKind.PRIMARY_JPG))
            )
        )

        val lowRes = SdCardCopyEngine.executeFatFsCopyBatch(
            vol = volLow,
            groups = group,
            options = SdCopyOptions(),
            totalFiles = 1,
            resolveSourcePath = { "/DCIM/100MSDCF/${it.originalFileName}" },
            onProgress = { _, _ -> }
        )
        assertTrue(lowRes.outOfSpace)
        assertEquals(0, volLow.streamCopyCalls)
        assertFalse(volLow.exists("/CardPick_Picked/DSC09001.JPG"))

        // Mid-stream FR_DISK_FULL cleans temp and surfaces outOfSpace=true
        val volMid = StreamingMockFatFsVolume(availableBytes = 512L * 1024L * 1024L)
        volMid.putVirtualFile("/DCIM/100MSDCF/DSC09002.ARW", 4L * 1024L * 1024L)
        volMid.diskFullOnFilePath = "/CardPick_Picked/DSC09002.ARW"
        volMid.diskFullAfterBytesInFile = 128L * 1024L
        val midRes = SdCardCopyEngine.executeFatFsCopyBatch(
            vol = volMid,
            groups = listOf(
                SdCopyPhotoGroup(
                    photoKey = "k2",
                    primaryFileName = "DSC09002.ARW",
                    primaryStem = "DSC09002",
                    items = listOf(SdCopyFileItem(null, "DSC09002.ARW", 4L * 1024L * 1024L, SdCopyItemKind.RAW))
                )
            ),
            options = SdCopyOptions(),
            totalFiles = 1,
            resolveSourcePath = { "/DCIM/100MSDCF/${it.originalFileName}" },
            onProgress = { _, _ -> }
        )
        assertTrue(midRes.outOfSpace)
        assertEquals(0, midRes.copiedPhotos)
        assertFalse(volMid.exists("/CardPick_Picked/DSC09002.ARW"))
        assertTrue(volMid.listDir("/CardPick_Picked").none { FatFsAtomicOperations.isInternalArtifactName(it.name) })
    }

    @Test
    fun fatFsCopyBatch_cleansHistoricalTempArtifactsBeforeCopy() {
        val vol = StreamingMockFatFsVolume(availableBytes = 512L * 1024L * 1024L)
        val jpg = makeMinimalJpeg(0x07, extraBytes = 128)
        vol.putRealFile("/DCIM/100MSDCF/DSC09500.JPG", jpg)
        vol.putRealFile("/CardPick_Picked/OLD.ARW._cp_tmp.part", byteArrayOf(1, 2, 3), readOnly = true)

        val res = SdCardCopyEngine.executeFatFsCopyBatch(
            vol = vol,
            groups = listOf(
                SdCopyPhotoGroup(
                    photoKey = "k1",
                    primaryFileName = "DSC09500.JPG",
                    primaryStem = "DSC09500",
                    items = listOf(SdCopyFileItem(null, "DSC09500.JPG", jpg.size.toLong(), SdCopyItemKind.PRIMARY_JPG))
                )
            ),
            options = SdCopyOptions(),
            totalFiles = 1,
            resolveSourcePath = { "/DCIM/100MSDCF/${it.originalFileName}" },
            onProgress = { _, _ -> }
        )

        assertEquals(1, res.copiedPhotos)
        assertFalse(vol.exists("/CardPick_Picked/OLD.ARW._cp_tmp.part"))
        assertTrue(vol.exists("/CardPick_Picked/DSC09500.JPG"))
    }

    @Test
    fun fatFsCopyBatch_rejectsCorruptJpegWithoutCommittingFormalFile() {
        val vol = StreamingMockFatFsVolume(availableBytes = 512L * 1024L * 1024L)
        val badJpeg = ByteArray(1024) { 0x33 }
        vol.putRealFile("/DCIM/100MSDCF/DSC09999.JPG", badJpeg)
        vol.corruptJpegPaths.add("/DCIM/100MSDCF/DSC09999.JPG")

        val res = SdCardCopyEngine.executeFatFsCopyBatch(
            vol = vol,
            groups = listOf(
                SdCopyPhotoGroup(
                    photoKey = "k1",
                    primaryFileName = "DSC09999.JPG",
                    primaryStem = "DSC09999",
                    items = listOf(SdCopyFileItem(null, "DSC09999.JPG", badJpeg.size.toLong(), SdCopyItemKind.PRIMARY_JPG))
                )
            ),
            options = SdCopyOptions(),
            totalFiles = 1,
            resolveSourcePath = { "/DCIM/100MSDCF/${it.originalFileName}" },
            onProgress = { _, _ -> }
        )

        assertEquals(0, res.copiedPhotos)
        assertEquals(1, res.failedPhotos)
        assertFalse(vol.exists("/CardPick_Picked/DSC09999.JPG"))
        assertTrue(vol.listDir("/CardPick_Picked").none { FatFsAtomicOperations.isInternalArtifactName(it.name) })
    }
}
