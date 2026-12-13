package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class SonyMetadataParserTest {

    @Test
    fun parseFullSonyA7cJpegHeader_extractsExifMakerNoteAndGps() {
        val jpeg = buildSyntheticSonyJpeg(
            isLe = true,
            orientation = 1,
            make = "SONY",
            model = "ILCE-7C",
            lens = "FE 35mm F1.8",
            dateTime = "2026:12:12 18:30:45",
            focalNum = 350, focalDen = 10,
            focal35 = 35,
            fNum = 18, fDen = 10,
            expNum = 1, expDen = 1000,
            iso = 400,
            evNum = -3, evDen = 10,
            width = 6000, height = 4000,
            metering = 5,
            focusLoc = intArrayOf(6000, 4000, 2100, 1400),
            focusFrame = intArrayOf(300, 300),
            facesDetected = 1,
            sonyWb = 0x10,
            colorTempK = 5600,
            wbShiftAb = 2,
            wbShiftGm = -1,
            creativeStyle = "Portrait",
            pictureProfile = "PP8",
            focusMode = 2,
            afAreaMode = 4,
            gpsLatRef = "N",
            gpsLatDms = listOf(30L to 1L, 16L to 1L, 2676L to 100L),
            gpsLonRef = "E",
            gpsLonDms = listOf(120L to 1L, 9L to 1L, 1836L to 100L),
            gpsAltRef = 0,
            gpsAlt = 425L to 10L
        )

        val meta = SonyMetadataParser.parseFromJpegHeaderBuffer(jpeg, jpeg.size)
        assertNotNull(meta)
        meta!!

        // Standard EXIF
        assertEquals("2026-12-12 18:30:45", meta.formattedDateTime)
        assertEquals("SONY ILCE-7C", meta.formattedCameraName)
        assertEquals("FE 35mm F1.8", meta.lensModel)
        assertEquals("35mm", meta.formattedFocalLength)
        assertEquals("f/1.8", meta.formattedAperture)
        assertEquals("1/1000s", meta.exposureTimeFormatted)
        assertEquals(400, meta.iso)
        assertEquals("-0.3 EV", meta.formattedEv)
        assertEquals(6000, meta.displayWidth)
        assertEquals(4000, meta.displayHeight)
        assertEquals("6000 × 4000 (24.0 MP)", meta.formattedResolution)
        assertEquals("多重测光", meta.meteringMode)

        // Sony MakerNote FocusLocation + Face/Eye AF
        val fp = meta.focusPoint
        assertNotNull(fp)
        fp!!
        assertEquals(2100f / 6000f, fp.normX, 0.001f)
        assertEquals(1400f / 4000f, fp.normY, 0.001f)
        assertEquals(300f / 6000f, fp.normWidth, 0.001f)
        assertEquals(300f / 4000f, fp.normHeight, 0.001f)
        assertTrue(fp.isFaceOrEye)
        assertEquals("人眼/人脸对焦", fp.label)

        // Sony Color & Focus
        assertEquals("日光", meta.whiteBalanceMode)
        assertEquals(5600, meta.colorTemperatureK)
        assertEquals(2, meta.wbShiftAb)
        assertEquals(-1, meta.wbShiftGm)
        assertEquals("A2 · M1", meta.formattedWbShift)
        assertEquals("肖像 (Portrait)", meta.creativeStyle)
        assertEquals("PP8", meta.pictureProfile)
        assertEquals("AF-C 连续对焦", meta.focusMode)
        assertEquals("自由点", meta.afAreaMode)

        // GPS
        val gps = meta.gps
        assertNotNull(gps)
        gps!!
        assertEquals(30.2741, gps.latitude, 0.0002)
        assertEquals(120.1551, gps.longitude, 0.0002)
        assertEquals(42.5, gps.altitudeMeters!!, 0.05)
        assertTrue(gps.formatCoordinates().contains("N"))
        assertTrue(gps.formatCoordinates().contains("E"))
    }

    @Test
    fun parseOrientation90And270_rotatesFocusCoordinatesAndDisplayDimensions() {
        // Orientation 6 = 90° CW: raw (0.25, 0.20) -> display (1 - 0.20, 0.25) = (0.80, 0.25)
        val jpeg90 = buildSyntheticSonyJpeg(
            isLe = true,
            orientation = 6,
            width = 6000,
            height = 4000,
            focusLoc = intArrayOf(6000, 4000, 1500, 800),
            focusFrame = intArrayOf(300, 200)
        )
        val meta90 = SonyMetadataParser.parseFromJpegHeaderBuffer(jpeg90)!!
        assertEquals(90, meta90.orientationDegrees)
        assertEquals(4000, meta90.displayWidth)
        assertEquals(6000, meta90.displayHeight)
        assertEquals(0.80f, meta90.focusPoint!!.normX, 0.001f)
        assertEquals(0.25f, meta90.focusPoint!!.normY, 0.001f)
        // Frame dimensions swap on 90° rotation
        assertEquals(200f / 4000f, meta90.focusPoint!!.normWidth, 0.001f)
        assertEquals(300f / 6000f, meta90.focusPoint!!.normHeight, 0.001f)

        // Orientation 8 = 270° CW: raw (0.25, 0.20) -> display (0.20, 1 - 0.25) = (0.20, 0.75)
        val jpeg270 = buildSyntheticSonyJpeg(
            isLe = false, // Also test Big-Endian TIFF!
            orientation = 8,
            width = 6000,
            height = 4000,
            focusLoc = intArrayOf(6000, 4000, 1500, 800)
        )
        val meta270 = SonyMetadataParser.parseFromJpegHeaderBuffer(jpeg270)!!
        assertEquals(270, meta270.orientationDegrees)
        assertEquals(0.20f, meta270.focusPoint!!.normX, 0.001f)
        assertEquals(0.75f, meta270.focusPoint!!.normY, 0.001f)
    }

    @Test
    fun parseSouthernWesternGpsAndNegativeWbShift_formatsCorrectly() {
        val jpeg = buildSyntheticSonyJpeg(
            isLe = true,
            wbShiftAb = -3,
            wbShiftGm = 2,
            focalNum = 280, focalDen = 10,
            focal35 = 42,
            gpsLatRef = "S",
            gpsLatDms = listOf(33L to 1L, 52L to 1L, 768L to 100L),
            gpsLonRef = "W",
            gpsLonDms = listOf(151L to 1L, 12L to 1L, 3348L to 100L),
            gpsAltRef = 1,
            gpsAlt = 15L to 1L
        )
        val meta = SonyMetadataParser.parseFromJpegHeaderBuffer(jpeg)!!
        assertEquals("B3 · G2", meta.formattedWbShift)
        assertEquals("28mm (等效 42mm)", meta.formattedFocalLength)
        val gps = meta.gps!!
        assertTrue(gps.latitude < -33.86 && gps.latitude > -33.88)
        assertTrue(gps.longitude < -151.20 && gps.longitude > -151.22)
        assertEquals(-15.0, gps.altitudeMeters!!, 0.01)
    }

    @Test
    fun parseHeaderWithPrefetch_readsOnceAndPopulatesPhotoMetadata() {
        val jpeg = buildSyntheticSonyJpeg(
            isLe = true,
            make = "SONY",
            model = "ILCE-7C",
            iso = 800,
            focusLoc = intArrayOf(6000, 4000, 3000, 2000)
        )
        var readCalls = 0
        val reader = object : RandomAccessReader {
            override val length: Long = jpeg.size.toLong()
            override fun readAt(offset: Long, buffer: ByteArray, destOffset: Int, count: Int): Int {
                readCalls++
                if (offset >= jpeg.size) return 0
                val avail = minOf(count, jpeg.size - offset.toInt())
                System.arraycopy(jpeg, offset.toInt(), buffer, destOffset, avail)
                return avail
            }
            override fun close() = Unit
        }

        val headerMeta = OtgIoEngine.parseHeaderWithPrefetch(reader)
        assertEquals(1, readCalls) // Strictly 1 sequential read, zero extra seeks!
        assertNotNull(headerMeta.photoMetadata)
        assertEquals(800, headerMeta.photoMetadata!!.iso)
        assertEquals(0.5f, headerMeta.photoMetadata!!.focusPoint!!.normX, 0.001f)
        assertEquals(0.5f, headerMeta.photoMetadata!!.focusPoint!!.normY, 0.001f)
    }

    @Test
    fun parseFaultTolerance_handlesCorruptTruncatedAndNonJpegGracefully() {
        assertNull(SonyMetadataParser.parseFromJpegHeaderBuffer(ByteArray(0)))
        assertNull(SonyMetadataParser.parseFromJpegHeaderBuffer(byteArrayOf(0x00, 0x01, 0x02, 0x03)))

        // Valid SOI + truncated APP1 Exif header
        val truncated = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(),
            0xFF.toByte(), 0xE1.toByte(),
            0x00, 0x20,
            'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0,
            'I'.code.toByte(), 'I'.code.toByte(), 0x2A, 0x00
        )
        assertNull(SonyMetadataParser.parseFromJpegHeaderBuffer(truncated))

        // Invalid GPS (0, 0) should be rejected
        val badGpsJpeg = buildSyntheticSonyJpeg(
            isLe = true,
            gpsLatRef = "N",
            gpsLatDms = listOf(0L to 1L, 0L to 1L, 0L to 1L),
            gpsLonRef = "E",
            gpsLonDms = listOf(0L to 1L, 0L to 1L, 0L to 1L)
        )
        val meta = SonyMetadataParser.parseFromJpegHeaderBuffer(badGpsJpeg)!!
        assertNull(meta.gps)
        assertFalse(meta.hasSonyColorOrFocusDetails && meta.gps != null)
    }

    @Test
    fun parseSonyA7cEyeAfTags_detectsAfTrackingTag202aAndShotInfo() {
        // 1. AFTracking (0x2021) = 1 (Face/Eye tracking)
        val jpegAfTrack = buildSyntheticSonyJpeg(
            isLe = true,
            focusLoc = intArrayOf(6000, 4000, 2200, 1300),
            afTracking = 1
        )
        val m1 = SonyMetadataParser.parseFromJpegHeaderBuffer(jpegAfTrack)!!
        assertTrue(m1.focusPoint!!.isFaceOrEye)
        assertEquals("人眼/人脸对焦", m1.focusPoint!!.label)

        // 2. Tag202a (0x202A) FacesDetected = 2 (int16s)
        val jpeg202a = buildSyntheticSonyJpeg(
            isLe = true,
            focusLoc = intArrayOf(6000, 4000, 2200, 1300),
            tag202aFaces = 2
        )
        val m2 = SonyMetadataParser.parseFromJpegHeaderBuffer(jpeg202a)!!
        assertTrue(m2.focusPoint!!.isFaceOrEye)

        // 3. ShotInfo (0x3000) byte offset 0x30 FacesDetected = 1
        val jpegShot = buildSyntheticSonyJpeg(
            isLe = true,
            focusLoc = intArrayOf(6000, 4000, 2200, 1300),
            shotInfoFaces = 1
        )
        val m3 = SonyMetadataParser.parseFromJpegHeaderBuffer(jpegShot)!!
        assertTrue(m3.focusPoint!!.isFaceOrEye)

        // 4. Tag202a FacesDetected = -1 (n/a) must NOT trigger Eye AF
        val jpegNoFace = buildSyntheticSonyJpeg(
            isLe = true,
            focusLoc = intArrayOf(6000, 4000, 2200, 1300),
            tag202aFaces = -1
        )
        val m4 = SonyMetadataParser.parseFromJpegHeaderBuffer(jpegNoFace)!!
        assertFalse(m4.focusPoint!!.isFaceOrEye)
    }

    // ---- Synthetic EXIF / Sony MakerNote / GPS JPEG builder for deterministic JVM tests ----

    private data class IfdEntrySpec(
        val tag: Int,
        val type: Int,
        val count: Int,
        val inlineValue: Long = 0L,
        val externalBytes: ByteArray? = null
    )

    private fun buildSyntheticSonyJpeg(
        isLe: Boolean = true,
        orientation: Int = 1,
        make: String = "SONY",
        model: String = "ILCE-7C",
        lens: String? = null,
        dateTime: String? = null,
        focalNum: Long = 350,
        focalDen: Long = 10,
        focal35: Int? = null,
        fNum: Long = 28,
        fDen: Long = 10,
        expNum: Long = 1,
        expDen: Long = 250,
        iso: Int = 100,
        evNum: Int = 0,
        evDen: Int = 10,
        width: Int = 6000,
        height: Int = 4000,
        metering: Int? = null,
        focusLoc: IntArray? = null,
        focusFrame: IntArray? = null,
        facesDetected: Int = 0,
        afTracking: Int? = null,
        tag202aFaces: Int? = null,
        shotInfoFaces: Int? = null,
        sonyWb: Int? = null,
        colorTempK: Int? = null,
        wbShiftAb: Int? = null,
        wbShiftGm: Int? = null,
        creativeStyle: String? = null,
        pictureProfile: String? = null,
        focusMode: Int? = null,
        afAreaMode: Int? = null,
        gpsLatRef: String? = null,
        gpsLatDms: List<Pair<Long, Long>>? = null,
        gpsLonRef: String? = null,
        gpsLonDms: List<Pair<Long, Long>>? = null,
        gpsAltRef: Int? = null,
        gpsAlt: Pair<Long, Long>? = null
    ): ByteArray {
        val tiff = ByteArrayOutputStream()

        fun writeU16(out: ByteArrayOutputStream, v: Int) {
            if (isLe) {
                out.write(v and 0xFF)
                out.write((v ushr 8) and 0xFF)
            } else {
                out.write((v ushr 8) and 0xFF)
                out.write(v and 0xFF)
            }
        }

        fun writeU32(out: ByteArrayOutputStream, v: Long) {
            if (isLe) {
                out.write((v and 0xFF).toInt())
                out.write(((v ushr 8) and 0xFF).toInt())
                out.write(((v ushr 16) and 0xFF).toInt())
                out.write(((v ushr 24) and 0xFF).toInt())
            } else {
                out.write(((v ushr 24) and 0xFF).toInt())
                out.write(((v ushr 16) and 0xFF).toInt())
                out.write(((v ushr 8) and 0xFF).toInt())
                out.write((v and 0xFF).toInt())
            }
        }

        fun packAscii(s: String): ByteArray = (s + "\u0000").toByteArray(Charsets.US_ASCII)

        fun packURational(num: Long, den: Long): ByteArray {
            val b = ByteArrayOutputStream()
            writeU32(b, num)
            writeU32(b, den)
            return b.toByteArray()
        }

        fun packSRational(num: Int, den: Int): ByteArray {
            val b = ByteArrayOutputStream()
            writeU32(b, num.toLong() and 0xFFFFFFFFL)
            writeU32(b, den.toLong() and 0xFFFFFFFFL)
            return b.toByteArray()
        }

        fun packShorts(arr: IntArray): ByteArray {
            val b = ByteArrayOutputStream()
            arr.forEach { writeU16(b, it) }
            return b.toByteArray()
        }

        fun packSignedLongs(arr: IntArray): ByteArray {
            val b = ByteArrayOutputStream()
            arr.forEach { writeU32(b, it.toLong() and 0xFFFFFFFFL) }
            return b.toByteArray()
        }

        fun packDms(dms: List<Pair<Long, Long>>): ByteArray {
            val b = ByteArrayOutputStream()
            dms.forEach { (n, d) ->
                writeU32(b, n)
                writeU32(b, d)
            }
            return b.toByteArray()
        }

        fun packInlineShort(v: Int): Long {
            return if (isLe) (v and 0xFFFF).toLong() else ((v and 0xFFFF).toLong() shl 16)
        }

        fun packInlineAscii(s: String): Long {
            val bytes = packAscii(s)
            var v = 0L
            for (i in 0 until minOf(4, bytes.size)) {
                val b = (bytes[i].toInt() and 0xFF).toLong()
                v = if (isLe) (v or (b shl (i * 8))) else (v or (b shl ((3 - i) * 8)))
            }
            return v
        }

        // Helper that writes an IFD at current tiff.size(), followed immediately by its external payloads
        fun appendIfd(entries: List<IfdEntrySpec>): Int {
            val ifdStart = tiff.size()
            val ifdTableBytes = 2 + entries.size * 12 + 4
            var nextDataOffset = ifdStart + ifdTableBytes

            val externalBlobs = mutableListOf<ByteArray>()
            val resolvedOffsets = IntArray(entries.size)
            for (i in entries.indices) {
                val ext = entries[i].externalBytes
                if (ext != null && ext.size > 4) {
                    resolvedOffsets[i] = nextDataOffset
                    externalBlobs.add(ext)
                    nextDataOffset += ext.size
                }
            }

            writeU16(tiff, entries.size)
            for (i in entries.indices) {
                val e = entries[i]
                writeU16(tiff, e.tag)
                writeU16(tiff, e.type)
                writeU32(tiff, e.count.toLong())
                if (e.externalBytes != null && e.externalBytes.size > 4) {
                    writeU32(tiff, resolvedOffsets[i].toLong())
                } else if (e.externalBytes != null) {
                    val padded = ByteArray(4)
                    System.arraycopy(e.externalBytes, 0, padded, 0, e.externalBytes.size)
                    tiff.write(padded)
                } else {
                    writeU32(tiff, e.inlineValue)
                }
            }
            writeU32(tiff, 0L) // next IFD = 0
            externalBlobs.forEach { tiff.write(it) }
            return ifdStart
        }

        // TIFF Header (8 bytes)
        if (isLe) {
            tiff.write('I'.code); tiff.write('I'.code)
        } else {
            tiff.write('M'.code); tiff.write('M'.code)
        }
        writeU16(tiff, 0x002A)
        writeU32(tiff, 8L) // IFD0 starts right at offset 8

        // Reserve placeholder space for IFD0? Easier: place IFD0 pointer at fixed offset after sub-IFDs!
        // Let's rebuild with IFD0 at the end and patch bytes 4..7!
        val tiffWithBackpatch = ByteArrayOutputStream()
        if (isLe) {
            tiffWithBackpatch.write('I'.code); tiffWithBackpatch.write('I'.code)
        } else {
            tiffWithBackpatch.write('M'.code); tiffWithBackpatch.write('M'.code)
        }
        writeU16(tiffWithBackpatch, 0x002A)
        writeU32(tiffWithBackpatch, 0L) // will patch with ifd0Offset

        // Use tiffWithBackpatch as the main buffer
        fun appendIfdTo(target: ByteArrayOutputStream, entries: List<IfdEntrySpec>): Int {
            val ifdStart = target.size()
            val ifdTableBytes = 2 + entries.size * 12 + 4
            var nextDataOffset = ifdStart + ifdTableBytes
            val externalBlobs = mutableListOf<ByteArray>()
            val resolvedOffsets = IntArray(entries.size)
            for (i in entries.indices) {
                val ext = entries[i].externalBytes
                if (ext != null && ext.size > 4) {
                    resolvedOffsets[i] = nextDataOffset
                    externalBlobs.add(ext)
                    nextDataOffset += ext.size
                }
            }
            writeU16(target, entries.size)
            for (i in entries.indices) {
                val e = entries[i]
                writeU16(target, e.tag)
                writeU16(target, e.type)
                writeU32(target, e.count.toLong())
                if (e.externalBytes != null && e.externalBytes.size > 4) {
                    writeU32(target, resolvedOffsets[i].toLong())
                } else if (e.externalBytes != null) {
                    val padded = ByteArray(4)
                    System.arraycopy(e.externalBytes, 0, padded, 0, e.externalBytes.size)
                    target.write(padded)
                } else {
                    writeU32(target, e.inlineValue)
                }
            }
            writeU32(target, 0L)
            externalBlobs.forEach { target.write(it) }
            return ifdStart
        }

        // 1. Sony MakerNote blob ("SONY DSC \0\0\0" + IFD with TIFF-relative offsets)
        val mnEntries = mutableListOf<IfdEntrySpec>()
        sonyWb?.let { mnEntries.add(IfdEntrySpec(0x0115, 4, 1, it.toLong())) }
        if (wbShiftAb != null && wbShiftGm != null) {
            mnEntries.add(IfdEntrySpec(0x2016, 9, 2, externalBytes = packSignedLongs(intArrayOf(wbShiftAb, wbShiftGm))))
        }
        focusMode?.let { mnEntries.add(IfdEntrySpec(0x201B, 3, 1, packInlineShort(it))) }
        afTracking?.let { mnEntries.add(IfdEntrySpec(0x2021, 1, 1, externalBytes = byteArrayOf(it.toByte()))) }
        tag202aFaces?.let { faces ->
            val b = ByteArrayOutputStream()
            writeU16(b, faces and 0xFFFF)
            repeat(10) { b.write(0) }
            mnEntries.add(IfdEntrySpec(0x202A, 7, b.size(), externalBytes = b.toByteArray()))
        }
        shotInfoFaces?.let { faces ->
            val b = ByteArray(0x40)
            if (isLe) {
                b[0x30] = (faces and 0xFF).toByte()
                b[0x31] = ((faces ushr 8) and 0xFF).toByte()
            } else {
                b[0x30] = ((faces ushr 8) and 0xFF).toByte()
                b[0x31] = (faces and 0xFF).toByte()
            }
            mnEntries.add(IfdEntrySpec(0x3000, 7, b.size, externalBytes = b))
        }
        focusLoc?.let {
            mnEntries.add(IfdEntrySpec(0x2027, 3, it.size, externalBytes = packShorts(it)))
        }
        focusFrame?.let {
            mnEntries.add(IfdEntrySpec(0x2037, 3, it.size, externalBytes = packShorts(it)))
        }
        pictureProfile?.let {
            val bytes = packAscii(it)
            mnEntries.add(IfdEntrySpec(0x202A, 2, bytes.size, externalBytes = bytes))
        }
        creativeStyle?.let {
            val bytes = packAscii(it)
            mnEntries.add(IfdEntrySpec(0xB020, 2, bytes.size, externalBytes = bytes))
        }
        colorTempK?.let { mnEntries.add(IfdEntrySpec(0xB021, 4, 1, it.toLong())) }
        afAreaMode?.let { mnEntries.add(IfdEntrySpec(0xB043, 3, 1, packInlineShort(it))) }
        if (facesDetected > 0) {
            mnEntries.add(IfdEntrySpec(0xB052, 4, 1, facesDetected.toLong()))
        }

        val mnStart = tiffWithBackpatch.size()
        if (mnEntries.isNotEmpty()) {
            tiffWithBackpatch.write("SONY DSC \u0000\u0000\u0000".toByteArray(Charsets.US_ASCII))
            appendIfdTo(tiffWithBackpatch, mnEntries)
        }
        val mnLen = tiffWithBackpatch.size() - mnStart

        // 2. ExifIFD
        val exifEntries = mutableListOf<IfdEntrySpec>()
        exifEntries.add(IfdEntrySpec(0x829A, 5, 1, externalBytes = packURational(expNum, expDen)))
        exifEntries.add(IfdEntrySpec(0x829D, 5, 1, externalBytes = packURational(fNum, fDen)))
        exifEntries.add(IfdEntrySpec(0x8827, 3, 1, packInlineShort(iso)))
        dateTime?.let {
            val bytes = packAscii(it)
            exifEntries.add(IfdEntrySpec(0x9003, 2, bytes.size, externalBytes = bytes))
        }
        exifEntries.add(IfdEntrySpec(0x9204, 10, 1, externalBytes = packSRational(evNum, evDen)))
        metering?.let { exifEntries.add(IfdEntrySpec(0x9207, 3, 1, packInlineShort(it))) }
        exifEntries.add(IfdEntrySpec(0x920A, 5, 1, externalBytes = packURational(focalNum, focalDen)))
        if (mnLen > 0) {
            exifEntries.add(IfdEntrySpec(0x927C, 7, mnLen, inlineValue = mnStart.toLong()))
        }
        exifEntries.add(IfdEntrySpec(0xA002, 4, 1, width.toLong()))
        exifEntries.add(IfdEntrySpec(0xA003, 4, 1, height.toLong()))
        focal35?.let { exifEntries.add(IfdEntrySpec(0xA405, 3, 1, packInlineShort(it))) }
        lens?.let {
            val bytes = packAscii(it)
            exifEntries.add(IfdEntrySpec(0xA434, 2, bytes.size, externalBytes = bytes))
        }
        val exifIfdOffset = appendIfdTo(tiffWithBackpatch, exifEntries)

        // 3. GPS IFD (optional)
        var gpsIfdOffset = -1
        if (gpsLatRef != null && gpsLatDms != null && gpsLonRef != null && gpsLonDms != null) {
            val gpsEntries = mutableListOf<IfdEntrySpec>()
            gpsEntries.add(IfdEntrySpec(0x0001, 2, 2, inlineValue = packInlineAscii(gpsLatRef)))
            gpsEntries.add(IfdEntrySpec(0x0002, 5, 3, externalBytes = packDms(gpsLatDms)))
            gpsEntries.add(IfdEntrySpec(0x0003, 2, 2, inlineValue = packInlineAscii(gpsLonRef)))
            gpsEntries.add(IfdEntrySpec(0x0004, 5, 3, externalBytes = packDms(gpsLonDms)))
            gpsAltRef?.let { gpsEntries.add(IfdEntrySpec(0x0005, 1, 1, inlineValue = if (isLe) it.toLong() else (it.toLong() shl 24))) }
            gpsAlt?.let { gpsEntries.add(IfdEntrySpec(0x0006, 5, 1, externalBytes = packURational(it.first, it.second))) }
            gpsIfdOffset = appendIfdTo(tiffWithBackpatch, gpsEntries)
        }

        // 4. IFD0
        val ifd0Entries = mutableListOf<IfdEntrySpec>()
        val makeBytes = packAscii(make)
        ifd0Entries.add(IfdEntrySpec(0x010F, 2, makeBytes.size, externalBytes = makeBytes))
        val modelBytes = packAscii(model)
        ifd0Entries.add(IfdEntrySpec(0x0110, 2, modelBytes.size, externalBytes = modelBytes))
        ifd0Entries.add(IfdEntrySpec(0x0112, 3, 1, packInlineShort(orientation)))
        ifd0Entries.add(IfdEntrySpec(0x8769, 4, 1, exifIfdOffset.toLong()))
        if (gpsIfdOffset > 0) {
            ifd0Entries.add(IfdEntrySpec(0x8825, 4, 1, gpsIfdOffset.toLong()))
        }
        val ifd0Offset = appendIfdTo(tiffWithBackpatch, ifd0Entries)

        val tiffBytes = tiffWithBackpatch.toByteArray()
        // Backpatch IFD0 offset at bytes 4..7
        if (isLe) {
            tiffBytes[4] = (ifd0Offset and 0xFF).toByte()
            tiffBytes[5] = ((ifd0Offset ushr 8) and 0xFF).toByte()
            tiffBytes[6] = ((ifd0Offset ushr 16) and 0xFF).toByte()
            tiffBytes[7] = ((ifd0Offset ushr 24) and 0xFF).toByte()
        } else {
            tiffBytes[4] = ((ifd0Offset ushr 24) and 0xFF).toByte()
            tiffBytes[5] = ((ifd0Offset ushr 16) and 0xFF).toByte()
            tiffBytes[6] = ((ifd0Offset ushr 8) and 0xFF).toByte()
            tiffBytes[7] = (ifd0Offset and 0xFF).toByte()
        }

        // Wrap inside JPEG SOI + APP1 ("Exif\0\0" + tiffBytes) + SOS + EOI
        val jpeg = ByteArrayOutputStream()
        jpeg.write(0xFF); jpeg.write(0xD8) // SOI
        val app1PayloadLen = 6 + tiffBytes.size
        val segLen = app1PayloadLen + 2
        jpeg.write(0xFF); jpeg.write(0xE1) // APP1
        jpeg.write((segLen ushr 8) and 0xFF); jpeg.write(segLen and 0xFF)
        jpeg.write("Exif\u0000\u0000".toByteArray(Charsets.US_ASCII))
        jpeg.write(tiffBytes)
        jpeg.write(0xFF); jpeg.write(0xDA) // SOS
        jpeg.write(0x00); jpeg.write(0x02)
        jpeg.write(0xFF); jpeg.write(0xD9) // EOI
        return jpeg.toByteArray()
    }
}
