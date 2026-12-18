package com.cardpick.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

class OtgIoEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    /**
     * Builds a synthetic Sony A7C-like JPEG containing:
     * - SOI (FF D8)
     * - APP1 EXIF Orientation tag (little-endian, orientation = 6 -> 90 deg)
     * - Optional padding segment (to test >128KB header top-up)
     * - APP2 CIPA MPF segment pointing to an embedded Class-2 HD JPEG preview
     * - SOS (FF DA) + main image payload + EOI (FF D9)
     * - Embedded MPF HD preview JPEG (FF D8 ... FF D9) at the exact MPF offset
     */
    private fun buildSyntheticSonyMpfJpeg(
        paddingBeforeMpfBytes: Int = 0,
        trailingPaddingAfterEoi: Int = 0
    ): Pair<ByteArray, MpfImageRange> {
        val out = ByteArrayOutputStream()
        // SOI
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))

        // APP1 EXIF with Orientation = 6 (90 deg)
        val exifPayload = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("Exif\u0000\u0000".toByteArray(Charsets.US_ASCII))
            put("II".toByteArray(Charsets.US_ASCII))
            putShort(0x002A)
            putInt(8) // IFD0 offset from TIFF base
            putShort(1) // 1 entry
            putShort(0x0112) // Orientation tag
            putShort(3) // SHORT
            putInt(1) // count
            putShort(6) // 90 deg CW
            putShort(0)
            putInt(0) // next IFD
        }.array()
        writeSegment(out, 0xE1, exifPayload)

        // Optional large padding APP1/APP15 segments to push APP2 past 128KB
        var remainingPad = paddingBeforeMpfBytes
        while (remainingPad > 0) {
            val chunk = minOf(remainingPad, 60_000)
            writeSegment(out, 0xEF, ByteArray(chunk) { 0x42 })
            remainingPad -= chunk
        }

        // Prepare embedded MPF preview JPEG (~16KB)
        val mpfPreviewBytes = ByteArray(16_384) { 0x55 }.apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[size - 2] = 0xFF.toByte()
            this[size - 1] = 0xD9.toByte()
        }

        // APP2 MPF segment: payload starts at (out.size() + 4)
        // TIFF base inside MPF is payloadFileStart + 4
        val app2PayloadStart = out.size() + 4L
        val mpHeaderFileOffset = app2PayloadStart + 4L

        // MPF payload structure:
        // 0..3: "MPF\0"
        // 4..11: TIFF header ("II", 0x002A, ifd0Offset = 8)
        // 12..13: entryCount = 1
        // 14..25: tag 0xB002, type 7, count 32 (2 entries * 16B), valOffset = 26 (from tiffBase)
        // 26..29: nextIFD = 0
        // 30..61: 2 MP entries (entry 0 = primary, entry 1 = Class-2 HD preview)
        val mpfPayloadSize = 62
        val sosAndMainStart = app2PayloadStart + mpfPayloadSize
        val mainBodySize = 20_000
        val mpfPreviewAbsOffset = sosAndMainStart + 4 + mainBodySize + 2 // after SOS(4) + main + EOI(2)
        val mpfRelOffset = (mpfPreviewAbsOffset - mpHeaderFileOffset).toInt()

        val mpfPayload = ByteBuffer.allocate(mpfPayloadSize).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("MPF\u0000".toByteArray(Charsets.US_ASCII))
            // TIFF header (offset 4)
            put("II".toByteArray(Charsets.US_ASCII))
            putShort(0x002A)
            putInt(8)
            // IFD0 at tiffBase + 8 = payload + 12
            putShort(1) // 1 entry
            putShort(0xB002.toShort()) // MP Entry tag
            putShort(7) // UNDEFINED
            putInt(32) // 2 entries * 16 bytes
            putInt(26) // offset from tiffBase -> payload + 30
            putInt(0) // next IFD
            // Entry 0: Primary image
            putInt(0x030000)
            putInt(mainBodySize)
            putInt(0)
            putInt(0)
            // Entry 1: Class-2 HD monitor preview (0x010002)
            putInt(0x010002)
            putInt(mpfPreviewBytes.size)
            putInt(mpfRelOffset)
            putInt(0)
        }.array()
        writeSegment(out, 0xE2, mpfPayload)

        // SOS + main image body + main EOI
        out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x02))
        out.write(ByteArray(mainBodySize) { 0x33 })
        out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))

        assertEquals(mpfPreviewAbsOffset, out.size().toLong())
        out.write(mpfPreviewBytes)

        if (trailingPaddingAfterEoi > 0) {
            out.write(ByteArray(trailingPaddingAfterEoi) { 0x00 })
        }

        return out.toByteArray() to MpfImageRange(
            offset = mpfPreviewAbsOffset,
            size = mpfPreviewBytes.size,
            isClass2Hd = true
        )
    }

    private fun writeSegment(out: ByteArrayOutputStream, marker: Int, payload: ByteArray) {
        val segLen = payload.size + 2
        out.write(0xFF)
        out.write(marker)
        out.write((segLen ushr 8) and 0xFF)
        out.write(segLen and 0xFF)
        out.write(payload)
    }

    private class CountingArrayReader(private val data: ByteArray) : RandomAccessReader {
        val readCalls = AtomicInteger(0)
        override val length: Long = data.size.toLong()
        override fun readAt(offset: Long, buffer: ByteArray, destOffset: Int, count: Int): Int {
            readCalls.incrementAndGet()
            if (offset < 0L || offset >= data.size) return -1
            val avail = minOf(count, (data.size - offset).toInt())
            System.arraycopy(data, offset.toInt(), buffer, destOffset, avail)
            return avail
        }
        override fun close() = Unit
    }

    @Test
    fun parseHeaderWithPrefetch_extractsExifAndMpfInSingleSyscall() {
        val (jpegBytes, expectedMpf) = buildSyntheticSonyMpfJpeg()
        val reader = CountingArrayReader(jpegBytes)

        val meta = OtgIoEngine.parseHeaderWithPrefetch(reader)

        assertEquals(90, meta.orientationDegrees)
        assertNotNull(meta.mpfPreview)
        assertEquals(expectedMpf.offset, meta.mpfPreview!!.offset)
        assertEquals(expectedMpf.size, meta.mpfPreview!!.size)
        assertTrue(meta.mpfPreview!!.isClass2Hd)
        // Must perform ONLY 1 sequential read instead of 20+ 2-byte seeks!
        assertEquals(1, reader.readCalls.get())
    }

    @Test
    fun parseHeaderWithPrefetch_handlesLargeHeaderBeyond128KB() {
        val (jpegBytes, expectedMpf) = buildSyntheticSonyMpfJpeg(paddingBeforeMpfBytes = 150_000)
        val reader = CountingArrayReader(jpegBytes)

        val meta = OtgIoEngine.parseHeaderWithPrefetch(reader)

        assertEquals(90, meta.orientationDegrees)
        assertNotNull(meta.mpfPreview)
        assertEquals(expectedMpf.offset, meta.mpfPreview!!.offset)
        assertEquals(expectedMpf.size, meta.mpfPreview!!.size)
        // Only 2 sequential reads (128KB prefetch + top-up)
        assertEquals(2, reader.readCalls.get())
    }

    @Test
    fun copyStreamToFileAtomic_succeedsOnValidJpegAndTrailingPadding() {
        val (jpegBytes, _) = buildSyntheticSonyMpfJpeg(trailingPaddingAfterEoi = 512)
        val target = File(tempFolder.root, "valid_orig.jpg")

        val progressValues = mutableListOf<Int>()
        val result = OtgIoEngine.copyStreamToFileAtomic(
            input = ByteArrayInputStream(jpegBytes),
            targetFile = target,
            expectedBytes = jpegBytes.size.toLong(),
            verifyJpeg = true,
            onProgress = { progressValues.add(it) }
        )

        assertTrue(result is OtgCopyResult.Success)
        assertEquals(jpegBytes.size.toLong(), (result as OtgCopyResult.Success).bytesCopied)
        assertTrue(target.exists())
        assertEquals(jpegBytes.size.toLong(), target.length())
        assertTrue(OtgIoEngine.isValidJpegFile(target, jpegBytes.size.toLong()))
        assertEquals(100, progressValues.last())
    }

    @Test
    fun copyStreamToFileAtomic_rejectsPrematureEofTruncationAndCleansTmp() {
        val (jpegBytes, _) = buildSyntheticSonyMpfJpeg()
        val truncatedBytes = jpegBytes.copyOf(jpegBytes.size / 3)
        val target = File(tempFolder.root, "truncated.jpg")

        val result = OtgIoEngine.copyStreamToFileAtomic(
            input = ByteArrayInputStream(truncatedBytes),
            targetFile = target,
            expectedBytes = jpegBytes.size.toLong(),
            verifyJpeg = true
        )

        assertTrue(result is OtgCopyResult.Truncated)
        assertEquals(jpegBytes.size.toLong(), (result as OtgCopyResult.Truncated).expectedBytes)
        assertEquals(truncatedBytes.size.toLong(), result.actualBytes)
        assertFalse(target.exists())
        // Zero leftover .tmp files
        assertTrue(tempFolder.root.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun copyStreamToFileAtomic_rejectsMissingEoiCorruptJpeg() {
        val (jpegBytes, _) = buildSyntheticSonyMpfJpeg()
        // Corrupt the final EOI marker
        jpegBytes[jpegBytes.size - 1] = 0x00
        // Also corrupt earlier main EOI just in case it's within 4KB
        for (i in (jpegBytes.size - OtgIoEngine.EOI_TAIL_SCAN_BYTES).coerceAtLeast(0) until jpegBytes.size - 1) {
            if ((jpegBytes[i].toInt() and 0xFF) == 0xFF && (jpegBytes[i + 1].toInt() and 0xFF) == 0xD9) {
                jpegBytes[i + 1] = 0x00
            }
        }
        val target = File(tempFolder.root, "corrupt_eoi.jpg")

        val result = OtgIoEngine.copyStreamToFileAtomic(
            input = ByteArrayInputStream(jpegBytes),
            targetFile = target,
            expectedBytes = jpegBytes.size.toLong(),
            verifyJpeg = true
        )

        assertTrue(result is OtgCopyResult.CorruptJpeg)
        assertFalse(target.exists())
    }

    @Test
    fun copyStreamToFileAtomic_rejectsMissingSoiCorruptJpeg() {
        val (jpegBytes, _) = buildSyntheticSonyMpfJpeg()
        jpegBytes[0] = 0x00
        val target = File(tempFolder.root, "corrupt_soi.jpg")

        val result = OtgIoEngine.copyStreamToFileAtomic(
            input = ByteArrayInputStream(jpegBytes),
            targetFile = target,
            expectedBytes = jpegBytes.size.toLong(),
            verifyJpeg = true
        )

        assertTrue(result is OtgCopyResult.CorruptJpeg)
        assertFalse(target.exists())
    }

    @Test
    fun copyStreamToFileAtomic_cleansUpTmpOnMidStreamCancellation() {
        val largeData = ByteArray(512 * 1024) { 0x11 }.apply {
            this[0] = 0xFF.toByte()
            this[1] = 0xD8.toByte()
            this[size - 2] = 0xFF.toByte()
            this[size - 1] = 0xD9.toByte()
        }
        val target = File(tempFolder.root, "cancelled.jpg")
        var chunks = 0

        var caughtCancel = false
        try {
            OtgIoEngine.copyStreamToFileAtomic(
                input = ByteArrayInputStream(largeData),
                targetFile = target,
                expectedBytes = largeData.size.toLong(),
                verifyJpeg = true,
                checkActive = {
                    if (++chunks >= 3) throw CancellationException("User swiped away")
                }
            )
        } catch (_: CancellationException) {
            caughtCancel = true
        }

        assertTrue(caughtCancel)
        assertFalse(target.exists())
        assertTrue(tempFolder.root.listFiles().orEmpty().none { it.name.endsWith(".tmp") })
    }

    @Test
    fun isValidJpegFile_detectsWrongSizeAndCorruptCache() {
        val (jpegBytes, _) = buildSyntheticSonyMpfJpeg()
        val file = File(tempFolder.root, "cached.jpg")
        file.writeBytes(jpegBytes)

        assertTrue(OtgIoEngine.isValidJpegFile(file, jpegBytes.size.toLong()))
        assertFalse(OtgIoEngine.isValidJpegFile(file, jpegBytes.size.toLong() + 100L))

        // Truncate file in place -> invalid
        file.writeBytes(jpegBytes.copyOf(1024))
        assertFalse(OtgIoEngine.isValidJpegFile(file))
    }

    @Test
    fun singleStreamSemaphoreStressTest_neverExceedsConcurrencyOne() = runBlocking {
        val sem = Semaphore(permits = 1)
        val active = AtomicInteger(0)
        val maxActive = AtomicInteger(0)
        val completed = AtomicInteger(0)

        val jobs = (1..40).map { idx ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val cur = active.incrementAndGet()
                    maxActive.accumulateAndGet(cur, ::maxOf)
                    delay(if (idx % 5 == 0) 6L else 2L)
                    active.decrementAndGet()
                    completed.incrementAndGet()
                }
            }
        }
        jobs.awaitAll()

        assertEquals(40, completed.get())
        assertEquals(1, maxActive.get())
    }

    private fun buildSimpleJpegWithEntropy(
        app1Payload: ByteArray = ByteArray(32) { 0x00 },
        entropyPayload: ByteArray,
        trailingAfterEoi: ByteArray = ByteArray(0)
    ): Pair<ByteArray, Int> {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        writeSegment(out, 0xE1, app1Payload)
        // SOS header (length = 2 -> no extra component bytes for minimal valid marker)
        out.write(byteArrayOf(0xFF.toByte(), 0xDA.toByte(), 0x00, 0x02))
        val sosDataStart = out.size()
        out.write(entropyPayload)
        out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
        if (trailingAfterEoi.isNotEmpty()) {
            out.write(trailingAfterEoi)
        }
        return out.toByteArray() to sosDataStart
    }

    @Test
    fun findLongZeroRun_respectsThresholdBoundary() {
        val belowThreshold = ByteArray(1024) { 0x5A }
        // 511 consecutive 0x00 bytes -> must NOT trigger for threshold=512
        for (i in 100 until 611) belowThreshold[i] = 0x00
        val (jpg511, _) = buildSimpleJpegWithEntropy(entropyPayload = belowThreshold)
        assertEquals(-1, OtgIoEngine.findLongZeroRun(jpg511, jpg511.size, threshold = 512))

        val exactThreshold = ByteArray(1024) { 0x5A }
        // 512 consecutive 0x00 bytes -> must trigger at exact start offset
        for (i in 100 until 612) exactThreshold[i] = 0x00
        val (jpg512, sosStart) = buildSimpleJpegWithEntropy(entropyPayload = exactThreshold)
        assertEquals(sosStart + 100, OtgIoEngine.findLongZeroRun(jpg512, jpg512.size, threshold = 512))
    }

    @Test
    fun findLongZeroRun_ignoresZerosBeforeSosAndAfterEoi() {
        // 2048 consecutive 0x00 inside APP1 header (before SOS) + 2048 zeros after EOI -> must NOT trigger!
        val (jpg, _) = buildSimpleJpegWithEntropy(
            app1Payload = ByteArray(2048) { 0x00 },
            entropyPayload = ByteArray(1024) { 0x4B },
            trailingAfterEoi = ByteArray(2048) { 0x00 }
        )
        assertEquals(-1, OtgIoEngine.findLongZeroRun(jpg, jpg.size, threshold = 512))
    }

    @Test
    fun findLongZeroRun_doesNotFalsePositiveOnFf00ByteStuffing() {
        // 1000 repetitions of FF 00 byte-stuffing
        val stuffed = ByteArray(2000)
        for (i in 0 until 1000) {
            stuffed[i * 2] = 0xFF.toByte()
            stuffed[i * 2 + 1] = 0x00
        }
        val (jpgStuffed, _) = buildSimpleJpegWithEntropy(entropyPayload = stuffed)
        assertEquals(-1, OtgIoEngine.findLongZeroRun(jpgStuffed, jpgStuffed.size, threshold = 512))

        // FF 00 followed by 511 raw zeros -> the 0x00 in FF 00 is stuffed, so raw run is only 511 -> -1
        val stuffedPlus511 = ByteArray(2 + 511 + 10) { 0x33 }
        stuffedPlus511[0] = 0xFF.toByte()
        stuffedPlus511[1] = 0x00
        for (i in 2 until 2 + 511) stuffedPlus511[i] = 0x00
        val (jpg511, _) = buildSimpleJpegWithEntropy(entropyPayload = stuffedPlus511)
        assertEquals(-1, OtgIoEngine.findLongZeroRun(jpg511, jpg511.size, threshold = 512))

        // FF 00 followed by 512 raw zeros -> hits at sosStart + 2
        val stuffedPlus512 = ByteArray(2 + 512 + 10) { 0x33 }
        stuffedPlus512[0] = 0xFF.toByte()
        stuffedPlus512[1] = 0x00
        for (i in 2 until 2 + 512) stuffedPlus512[i] = 0x00
        val (jpg512, sosStart) = buildSimpleJpegWithEntropy(entropyPayload = stuffedPlus512)
        assertEquals(sosStart + 2, OtgIoEngine.findLongZeroRun(jpg512, jpg512.size, threshold = 512))
    }

    @Test
    fun jpegEntropyZeroRunScanner_detectsAcrossChunkBoundariesAndStopsAtEoi() {
        val scanner = OtgIoEngine.JpegEntropyZeroRunScanner(threshold = 512)
        val chunk1 = ByteArray(300) { 0x22 }
        for (i in 100 until 300) chunk1[i] = 0x00 // 200 trailing zeros
        val chunk2 = ByteArray(400) { 0x22 }
        for (i in 0 until 312) chunk2[i] = 0x00 // 312 leading zeros -> 200 + 312 = 512!
        scanner.feed(chunk1, 0, chunk1.size)
        assertEquals(0, scanner.hitCount)
        scanner.feed(chunk2, 0, chunk2.size)
        assertEquals(1, scanner.hitCount)

        // Feed EOI followed by 1024 zeros -> scanner stops at EOI, hitCount stays 1
        val chunk3 = ByteArray(1026) { 0x00 }
        chunk3[0] = 0xFF.toByte()
        chunk3[1] = 0xD9.toByte()
        scanner.feed(chunk3, 0, chunk3.size)
        assertTrue(scanner.reachedEoi)
        assertEquals(1, scanner.hitCount)
    }
}
