package com.cardpick.app.data

import com.cardpick.app.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class FocusPointInfo(
    val normX: Float,
    val normY: Float,
    val normWidth: Float = 0f,
    val normHeight: Float = 0f,
    val isFaceOrEye: Boolean = false,
    val label: String? = null
)

data class GpsLocationInfo(
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double? = null
) {
    fun formatCoordinates(): String {
        val latDir = if (latitude >= 0.0) "N" else "S"
        val lonDir = if (longitude >= 0.0) "E" else "W"
        return String.format(
            Locale.US,
            "%.5f° %s, %.5f° %s",
            abs(latitude),
            latDir,
            abs(longitude),
            lonDir
        )
    }

    fun formatDecimalPair(): String {
        return String.format(Locale.US, "%.6f, %.6f", latitude, longitude)
    }
}

data class PhotoMetadata(
    val dateTimeOriginal: String? = null,
    val cameraMake: String? = null,
    val cameraModel: String? = null,
    val lensModel: String? = null,
    val focalLengthMm: Double? = null,
    val focalLength35mm: Int? = null,
    val fNumber: Double? = null,
    val exposureTimeSec: Double? = null,
    val exposureTimeFormatted: String? = null,
    val iso: Int? = null,
    val exposureBiasEv: Double? = null,
    val imageWidth: Int = 0,
    val imageHeight: Int = 0,
    val orientationDegrees: Int = 0,
    val meteringMode: String? = null,

    val focusPoint: FocusPointInfo? = null,
    val focusMode: String? = null,
    val afAreaMode: String? = null,
    val whiteBalanceMode: String? = null,
    val colorTemperatureK: Int? = null,
    val wbShiftAb: Int? = null,
    val wbShiftGm: Int? = null,
    val creativeStyle: String? = null,
    val pictureProfile: String? = null,
    val isContinuousBurst: Boolean? = null,
    val burstSequenceNumber: Int? = null,

    val gps: GpsLocationInfo? = null
) {
    val displayWidth: Int
        get() = if (orientationDegrees == 90 || orientationDegrees == 270) imageHeight else imageWidth

    val displayHeight: Int
        get() = if (orientationDegrees == 90 || orientationDegrees == 270) imageWidth else imageHeight

    val formattedFocalLength: String?
        get() {
            val fl = focalLengthMm ?: return focalLength35mm?.let { "${it}mm" }
            val main = if (abs(fl - fl.roundToInt()) < 0.05) {
                "${fl.roundToInt()}mm"
            } else {
                String.format(Locale.US, "%.1fmm", fl)
            }
            val eq = focalLength35mm
            return if (eq != null && eq > 0 && abs(eq - fl.roundToInt()) >= 2) {
                AppStrings.get(R.string.meta_focal_equiv, "$main (等效 ${eq}mm)", main, eq)
            } else {
                main
            }
        }

    val formattedAperture: String?
        get() = fNumber?.takeIf { it > 0.0 }?.let { f ->
            if (abs(f - f.roundToInt()) < 0.05 && f >= 8.0) {
                "f/${f.roundToInt()}"
            } else {
                String.format(Locale.US, "f/%.1f", f)
            }
        }

    val formattedEv: String?
        get() = exposureBiasEv?.let { ev ->
            when {
                abs(ev) < 0.05 -> "0.0 EV"
                ev > 0.0 -> String.format(Locale.US, "+%.1f EV", ev)
                else -> String.format(Locale.US, "%.1f EV", ev)
            }
        }

    val formattedWbShift: String?
        get() {
            if (wbShiftAb == null && wbShiftGm == null) return null
            val abStr = when {
                wbShiftAb == null || wbShiftAb == 0 -> "A-B 0"
                wbShiftAb > 0 -> "A$wbShiftAb"
                else -> "B${-wbShiftAb}"
            }
            val gmStr = when {
                wbShiftGm == null || wbShiftGm == 0 -> "G-M 0"
                wbShiftGm > 0 -> "G$wbShiftGm"
                else -> "M${-wbShiftGm}"
            }
            return "$abStr · $gmStr"
        }

    val formattedDateTime: String?
        get() = dateTimeOriginal?.let { raw ->
            // Convert EXIF "YYYY:MM:DD HH:MM:SS" -> "YYYY-MM-DD HH:MM:SS"
            if (raw.length >= 10 && raw[4] == ':' && raw[7] == ':') {
                raw.substring(0, 4) + "-" + raw.substring(5, 7) + "-" + raw.substring(8)
            } else {
                raw
            }
        }

    val formattedResolution: String?
        get() {
            val w = displayWidth
            val h = displayHeight
            if (w <= 0 || h <= 0) return null
            val mp = (w.toLong() * h.toLong()) / 1_000_000.0
            return if (mp >= 0.5) {
                String.format(Locale.US, "%d × %d (%.1f MP)", w, h, mp)
            } else {
                "$w × $h"
            }
        }

    val formattedCameraName: String?
        get() {
            val make = cameraMake?.trim().orEmpty()
            val model = cameraModel?.trim().orEmpty()
            return when {
                model.isBlank() && make.isBlank() -> null
                model.isBlank() -> make
                make.isBlank() -> model
                model.startsWith(make, ignoreCase = true) -> model
                else -> "$make $model"
            }
        }

    val hasSonyColorOrFocusDetails: Boolean
        get() = whiteBalanceMode != null ||
            colorTemperatureK != null ||
            formattedWbShift != null ||
            creativeStyle != null ||
            pictureProfile != null ||
            meteringMode != null ||
            focusMode != null ||
            afAreaMode != null
}

/**
 * Pure-Kotlin, zero-allocation-friendly metadata parser operating strictly on the already-prefetched
 * 128KB sequential JPEG header buffer (no random OTG seeks).
 *
 * Parses in a single pass:
 * 1. Standard EXIF (DateTimeOriginal, Make/Model, LensModel, FocalLength + 35mm eq, FNumber,
 *    ExposureTime, ISO, EV, Resolution, Orientation, MeteringMode)
 * 2. Sony ILCE/A7C MakerNote (FocusLocation -> orientation-normalized focus coordinates,
 *    FocusFrameSize, FacesDetected, FocusMode, AFAreaMode, WhiteBalance, ColorTemperature K,
 *    A-B / G-M WB shift, CreativeStyle, PictureProfile)
 * 3. EXIF GPS IFD (Latitude, Longitude, Altitude)
 */
object SonyMetadataParser {

    private val SONY_MN_PREFIX = "SONY DSC \u0000\u0000\u0000".toByteArray(Charsets.US_ASCII)

    fun parseFromJpegHeaderBuffer(buf: ByteArray, validLen: Int = buf.size): PhotoMetadata? {
        val len = validLen.coerceAtMost(buf.size)
        if (len < 4 || !OtgIoEngine.hasJpegSoi(buf, len)) return null

        var pos = 2
        var exifMeta: PhotoMetadata? = null
        var sofWidth = 0
        var sofHeight = 0

        while (pos + 4 <= len) {
            val b0 = buf[pos].toInt() and 0xFF
            if (b0 != 0xFF) {
                pos++
                continue
            }
            var marker = buf[pos + 1].toInt() and 0xFF
            pos += 2
            while (marker == 0xFF && pos < len) {
                marker = buf[pos].toInt() and 0xFF
                pos++
            }
            if (marker == 0xDA || marker == 0xD9) break
            if (marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) continue
            if (pos + 2 > len) break

            val segLen = ((buf[pos].toInt() and 0xFF) shl 8) or (buf[pos + 1].toInt() and 0xFF)
            if (segLen < 2) break
            val payloadStart = pos + 2
            val payloadLen = segLen - 2
            if (payloadStart + payloadLen > len) break

            when (marker) {
                0xE1 -> {
                    if (exifMeta == null && payloadLen >= 14 && isExifHeader(buf, payloadStart)) {
                        exifMeta = runCatching {
                            parseExifPayload(buf, payloadStart, payloadLen)
                        }.getOrNull()
                    }
                }
                0xC0, 0xC1, 0xC2 -> {
                    if (sofWidth == 0 && payloadLen >= 5) {
                        sofHeight = readU16(buf, payloadStart + 1, false)
                        sofWidth = readU16(buf, payloadStart + 3, false)
                    }
                }
            }

            pos = payloadStart + payloadLen
            if (exifMeta != null && (exifMeta.imageWidth > 0 || sofWidth > 0)) {
                // Keep scanning only if we still need SOF dimensions
                if (exifMeta.imageWidth > 0 && exifMeta.imageHeight > 0) break
            }
        }

        val result = exifMeta ?: return if (sofWidth > 0 && sofHeight > 0) {
            PhotoMetadata(imageWidth = sofWidth, imageHeight = sofHeight)
        } else {
            null
        }

        return if (result.imageWidth <= 0 || result.imageHeight <= 0) {
            if (sofWidth > 0 && sofHeight > 0) {
                result.copy(imageWidth = sofWidth, imageHeight = sofHeight)
            } else {
                result
            }
        } else {
            result
        }
    }

    internal fun parseExifPayload(buf: ByteArray, start: Int, len: Int): PhotoMetadata? {
        if (len < 16 || !isExifHeader(buf, start)) return null
        val tiffBase = start + 6
        val limit = (start + len).coerceAtMost(buf.size)
        if (tiffBase + 8 > limit) return null

        val isLe = when {
            buf[tiffBase] == 'I'.code.toByte() && buf[tiffBase + 1] == 'I'.code.toByte() -> true
            buf[tiffBase] == 'M'.code.toByte() && buf[tiffBase + 1] == 'M'.code.toByte() -> false
            else -> return null
        }
        if (readU16(buf, tiffBase + 2, isLe) != 0x002A) return null
        val ifd0Rel = readU32(buf, tiffBase + 4, isLe)
        if (ifd0Rel < 8L || ifd0Rel > (limit - tiffBase).toLong()) return null

        var cameraMake: String? = null
        var cameraModel: String? = null
        var orientationDegrees = 0
        var ifd0DateTime: String? = null
        var exifIfdRel = -1
        var gpsIfdRel = -1

        // Parse IFD0
        forEachIfdEntry(buf, tiffBase, tiffBase + ifd0Rel.toInt(), limit, isLe) { tag, type, count, ep ->
            when (tag) {
                0x010F -> cameraMake = readAscii(buf, tiffBase, limit, type, count, ep, isLe)
                0x0110 -> cameraModel = readAscii(buf, tiffBase, limit, type, count, ep, isLe)
                0x0112 -> orientationDegrees = mapOrientation(readU16(buf, ep + 8, isLe))
                0x0132 -> ifd0DateTime = readAscii(buf, tiffBase, limit, type, count, ep, isLe)
                0x8769 -> {
                    val off = readU32(buf, ep + 8, isLe)
                    if (off in 8L..(limit - tiffBase).toLong()) exifIfdRel = off.toInt()
                }
                0x8825 -> {
                    val off = readU32(buf, ep + 8, isLe)
                    if (off in 8L..(limit - tiffBase).toLong()) gpsIfdRel = off.toInt()
                }
            }
        }

        var dateTimeOriginal: String? = null
        var lensModel: String? = null
        var focalLengthMm: Double? = null
        var focalLength35mm: Int? = null
        var fNumber: Double? = null
        var exposureTimeSec: Double? = null
        var exposureTimeFormatted: String? = null
        var iso: Int? = null
        var exposureBiasEv: Double? = null
        var imageWidth = 0
        var imageHeight = 0
        var meteringMode: String? = null
        var exifWhiteBalance: String? = null
        var makerNoteOffset = -1
        var makerNoteLen = 0

        // Parse ExifIFD
        if (exifIfdRel > 0) {
            forEachIfdEntry(buf, tiffBase, tiffBase + exifIfdRel, limit, isLe) { tag, type, count, ep ->
                when (tag) {
                    0x829A -> {
                        val rat = readURationalPair(buf, tiffBase, limit, ep, isLe)
                        if (rat != null && rat.first > 0L && rat.second > 0L) {
                            exposureTimeSec = rat.first.toDouble() / rat.second.toDouble()
                            exposureTimeFormatted = formatExposureTime(rat.first, rat.second)
                        }
                    }
                    0x829D -> {
                        val v = readURational(buf, tiffBase, limit, ep, isLe)
                        if (v != null && v > 0.0 && v < 128.0) fNumber = v
                    }
                    0x8827 -> {
                        val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                        if (v != null && v > 0) iso = v
                    }
                    0x8833 -> {
                        if (iso == null) {
                            val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                            if (v != null && v > 0) iso = v
                        }
                    }
                    0x9003 -> dateTimeOriginal = readAscii(buf, tiffBase, limit, type, count, ep, isLe)
                    0x9204 -> {
                        val v = readSRational(buf, tiffBase, limit, ep, isLe)
                        if (v != null && abs(v) <= 12.0) exposureBiasEv = v
                    }
                    0x9207 -> {
                        val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                        meteringMode = mapMeteringMode(v)
                    }
                    0x920A -> {
                        val v = readURational(buf, tiffBase, limit, ep, isLe)
                        if (v != null && v > 0.0 && v < 5000.0) focalLengthMm = v
                    }
                    0xA002 -> {
                        val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                        if (v != null && v > 0) imageWidth = v
                    }
                    0xA003 -> {
                        val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                        if (v != null && v > 0) imageHeight = v
                    }
                    0xA403 -> {
                        val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                        exifWhiteBalance = when (v) {
                            0 -> AppStrings.get(R.string.meta_wb_auto, "自动")
                            1 -> AppStrings.get(R.string.meta_wb_manual, "手动")
                            else -> null
                        }
                    }
                    0xA405 -> {
                        val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                        if (v != null && v > 0) focalLength35mm = v
                    }
                    0xA434 -> lensModel = readAscii(buf, tiffBase, limit, type, count, ep, isLe)
                    0x927C -> {
                        if (count > 12) {
                            val rel = readU32(buf, ep + 8, isLe)
                            val absOff = tiffBase + rel.toInt()
                            if (rel > 0L && absOff >= tiffBase && absOff < limit) {
                                makerNoteOffset = absOff
                                makerNoteLen = count.coerceAtMost(limit - absOff)
                            }
                        }
                    }
                }
            }
        }

        // Parse Sony MakerNote
        var focusPoint: FocusPointInfo? = null
        var focusMode: String? = null
        var afAreaMode: String? = null
        var sonyWbMode: String? = null
        var colorTempK: Int? = null
        var wbShiftAb: Int? = null
        var wbShiftGm: Int? = null
        var creativeStyle: String? = null
        var pictureProfile: String? = null
        var isContinuousBurst: Boolean? = null
        var burstSequenceNumber: Int? = null

        val isSony = cameraMake?.contains("SONY", ignoreCase = true) == true ||
            (makerNoteOffset > 0 && hasSonyMakerNotePrefix(buf, makerNoteOffset, makerNoteLen))

        if (isSony && makerNoteOffset > 0 && makerNoteLen >= 14) {
            val mn = parseSonyMakerNote(
                buf = buf,
                tiffBase = tiffBase,
                mnStart = makerNoteOffset,
                mnLen = makerNoteLen,
                limit = limit,
                isLe = isLe,
                orientationDegrees = orientationDegrees
            )
            focusPoint = mn.focusPoint
            focusMode = mn.focusMode
            afAreaMode = mn.afAreaMode
            sonyWbMode = mn.whiteBalanceMode
            colorTempK = mn.colorTemperatureK
            wbShiftAb = mn.wbShiftAb
            wbShiftGm = mn.wbShiftGm
            creativeStyle = mn.creativeStyle
            pictureProfile = mn.pictureProfile
            isContinuousBurst = mn.isContinuousBurst
            burstSequenceNumber = mn.burstSequenceNumber
            if (imageWidth <= 0 && mn.rawFocusImgW > 0) imageWidth = mn.rawFocusImgW
            if (imageHeight <= 0 && mn.rawFocusImgH > 0) imageHeight = mn.rawFocusImgH
        }

        // Parse GPS IFD
        val gps = if (gpsIfdRel > 0) {
            parseGpsIfd(buf, tiffBase, tiffBase + gpsIfdRel, limit, isLe)
        } else {
            null
        }

        return PhotoMetadata(
            dateTimeOriginal = dateTimeOriginal ?: ifd0DateTime,
            cameraMake = cameraMake,
            cameraModel = cameraModel,
            lensModel = lensModel,
            focalLengthMm = focalLengthMm,
            focalLength35mm = focalLength35mm,
            fNumber = fNumber,
            exposureTimeSec = exposureTimeSec,
            exposureTimeFormatted = exposureTimeFormatted,
            iso = iso,
            exposureBiasEv = exposureBiasEv,
            imageWidth = imageWidth,
            imageHeight = imageHeight,
            orientationDegrees = orientationDegrees,
            meteringMode = meteringMode,
            focusPoint = focusPoint,
            focusMode = focusMode,
            afAreaMode = afAreaMode,
            whiteBalanceMode = sonyWbMode ?: exifWhiteBalance,
            colorTemperatureK = colorTempK,
            wbShiftAb = wbShiftAb,
            wbShiftGm = wbShiftGm,
            creativeStyle = creativeStyle,
            pictureProfile = pictureProfile,
            isContinuousBurst = isContinuousBurst,
            burstSequenceNumber = burstSequenceNumber,
            gps = gps
        )
    }

    private data class SonyMakerNoteData(
        val focusPoint: FocusPointInfo? = null,
        val rawFocusImgW: Int = 0,
        val rawFocusImgH: Int = 0,
        val focusMode: String? = null,
        val afAreaMode: String? = null,
        val whiteBalanceMode: String? = null,
        val colorTemperatureK: Int? = null,
        val wbShiftAb: Int? = null,
        val wbShiftGm: Int? = null,
        val creativeStyle: String? = null,
        val pictureProfile: String? = null,
        val isContinuousBurst: Boolean? = null,
        val burstSequenceNumber: Int? = null
    )

    private fun parseSonyMakerNote(
        buf: ByteArray,
        tiffBase: Int,
        mnStart: Int,
        mnLen: Int,
        limit: Int,
        isLe: Boolean,
        orientationDegrees: Int
    ): SonyMakerNoteData {
        val ifdStart = if (hasSonyMakerNotePrefix(buf, mnStart, mnLen)) {
            mnStart + SONY_MN_PREFIX.size
        } else {
            mnStart
        }
        if (ifdStart + 2 > limit) return SonyMakerNoteData()

        var rawFocusW = 0
        var rawFocusH = 0
        var rawFocusX = -1
        var rawFocusY = -1
        var rawFrameW = 0
        var rawFrameH = 0
        var facesDetected = 0
        var afTrackingFace = false
        var focusMode: String? = null
        var afAreaMode: String? = null
        var wbMode: String? = null
        var colorTempK: Int? = null
        var wbShiftAb: Int? = null
        var wbShiftGm: Int? = null
        var colorCompFilter: Int? = null
        var creativeStyle: String? = null
        var pictureProfile: String? = null
        var afPointLabel: String? = null
        var releaseMode: Int? = null
        var sequenceNumber: Int? = null

        forEachIfdEntry(buf, tiffBase, ifdStart, limit, isLe) { tag, type, count, ep ->
            when (tag) {
                0x0115 -> {
                    val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    wbMode = mapSonyWhiteBalance(v)
                }
                0x2016 -> {
                    // WBShiftAB_GM: 2 signed ints/shorts [AB, GM]
                    val pair = readSignedIntArray(buf, tiffBase, limit, type, count, ep, isLe, maxCount = 2)
                    if (pair != null && pair.size >= 2) {
                        if (pair[0] in -20..20 && pair[1] in -20..20) {
                            wbShiftAb = pair[0]
                            wbShiftGm = pair[1]
                        }
                    }
                }
                0x201B -> {
                    val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    focusMode = mapSonyFocusMode(v) ?: focusMode
                }
                0x201D, 0x201E -> {
                    val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    if (afPointLabel == null && v != null && v > 0) {
                        afPointLabel = "AF #$v"
                    }
                }
                0x2021 -> {
                    // Sony AFTracking (int8u): 0 = Off, 1 = Face/Eye tracking, 2 = Lock-On AF
                    val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    if (v == 1) afTrackingFace = true
                }
                0x2027, 0x204A -> {
                    // Sony FocusLocation (0x2027) / FocusLocation2 (0x204A): [imgW, imgH, focusX, focusY]
                    if (tag == 0x2027 || rawFocusW == 0) {
                        val arr = readUnsignedIntArray(buf, tiffBase, limit, type, count, ep, isLe, maxCount = 8)
                        if (arr != null && arr.size >= 4) {
                            val w = arr[0]
                            val h = arr[1]
                            val fx = arr[2]
                            val fy = arr[3]
                            if (w in 100..20000 && h in 100..20000 && fx in 0..w && fy in 0..h) {
                                rawFocusW = w
                                rawFocusH = h
                                rawFocusX = fx
                                rawFocusY = fy
                                if (arr.size >= 6 && arr[4] in 10..w && arr[5] in 10..h) {
                                    rawFrameW = arr[4]
                                    rawFrameH = arr[5]
                                }
                            }
                        }
                    }
                }
                0x202A -> {
                    // Sony Tag202a: index 0 is FacesDetected (int16s, -1 = n/a, 1..16 = faces detected)
                    if (type == 2) {
                        val pp = readAscii(buf, tiffBase, limit, type, count, ep, isLe)
                        if (!pp.isNullOrBlank() && !pp.equals("Off", ignoreCase = true)) {
                            pictureProfile = pp
                        }
                    } else {
                        val block = resolveTagDataRange(buf, tiffBase, limit, type, count, ep, isLe)
                        if (block != null && block.second >= 2) {
                            val faces = readS16(buf, block.first, isLe)
                            if (faces in 1..16) {
                                facesDetected = maxOf(facesDetected, faces)
                            }
                        }
                    }
                }
                0x2037 -> {
                    // Sony FocusFrameSize: [frameW, frameH]
                    if (rawFrameW == 0) {
                        val arr = readUnsignedIntArray(buf, tiffBase, limit, type, count, ep, isLe, maxCount = 2)
                        if (arr != null && arr.size >= 2 && arr[0] > 0 && arr[1] > 0) {
                            rawFrameW = arr[0]
                            rawFrameH = arr[1]
                        }
                    }
                }
                0x3000 -> {
                    // Sony ShotInfo: byte offset 0x30 is FacesDetected (uint16)
                    val block = resolveTagDataRange(buf, tiffBase, limit, type, count, ep, isLe)
                    if (block != null && block.second >= 0x32) {
                        val faces = readU16(buf, block.first + 0x30, isLe)
                        if (faces in 1..16) {
                            facesDetected = maxOf(facesDetected, faces)
                        }
                    }
                }
                0xB020 -> {
                    val raw = readAscii(buf, tiffBase, limit, type, count, ep, isLe)
                    creativeStyle = mapSonyCreativeStyle(raw)
                }
                0xB021 -> {
                    val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    if (v != null && v in 1500..25000) colorTempK = v
                }
                0xB022 -> {
                    val v = readSignedIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    if (v != null && v in -20..20) colorCompFilter = v
                }
                0xB042 -> {
                    if (focusMode == null) {
                        val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                        focusMode = mapSonyFocusMode(v)
                    }
                }
                0xB043 -> {
                    val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    afAreaMode = mapSonyAfAreaMode(v)
                    if (v == 15) afTrackingFace = true
                }
                0xB049 -> {
                    // Sony ReleaseMode (0=Normal/Single, 2=Continuous, 5/6=Bracketing)
                    val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    if (v != null && v != 65535) releaseMode = v
                }
                0xB04A -> {
                    // Sony SequenceNumber (0=Single, >=1=Continuous frame index)
                    val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    if (v != null && v in 0..9999) sequenceNumber = v
                }
                0xB052 -> {
                    val v = readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
                    if (v != null && v in 1..16) facesDetected = maxOf(facesDetected, v)
                }
            }
        }

        // Official Sony MakerNote tags (ExifTool Sony.pm):
        // 0xB049 ReleaseMode: 0=Normal(Single), 2=Continuous, 5/6/8=Bracketing, 65535=n/a
        // 0xB04A SequenceNumber: 0=Single, 1..N=Continuous burst frame index, 65535=n/a
        val resolvedIsBurst: Boolean? = when {
            sequenceNumber != null && sequenceNumber!! > 0 -> true
            releaseMode == 2 -> true
            releaseMode == 0 || sequenceNumber == 0 -> false
            else -> null
        }
        val resolvedBurstSeq: Int? = if (resolvedIsBurst == true) {
            sequenceNumber?.takeIf { it > 0 }
        } else {
            null
        }

        val resolvedGm = wbShiftGm ?: colorCompFilter

        val focusPoint = if (rawFocusW > 0 && rawFocusH > 0 && rawFocusX >= 0 && rawFocusY >= 0) {
            val rawNx = (rawFocusX.toFloat() / rawFocusW.toFloat()).coerceIn(0f, 1f)
            val rawNy = (rawFocusY.toFloat() / rawFocusH.toFloat()).coerceIn(0f, 1f)
            val (dispNx, dispNy) = rotateNormalizedPoint(rawNx, rawNy, orientationDegrees)

            val rawNw = if (rawFrameW > 0) (rawFrameW.toFloat() / rawFocusW.toFloat()).coerceIn(0f, 0.5f) else 0f
            val rawNh = if (rawFrameH > 0) (rawFrameH.toFloat() / rawFocusH.toFloat()).coerceIn(0f, 0.5f) else 0f
            val (dispNw, dispNh) = if (orientationDegrees == 90 || orientationDegrees == 270) {
                rawNh to rawNw
            } else {
                rawNw to rawNh
            }

            val isFaceOrEye = afTrackingFace || facesDetected > 0
            FocusPointInfo(
                normX = dispNx,
                normY = dispNy,
                normWidth = dispNw,
                normHeight = dispNh,
                isFaceOrEye = isFaceOrEye,
                label = when {
                    isFaceOrEye -> AppStrings.get(R.string.meta_af_face_eye, "人眼/人脸对焦")
                    afAreaMode != null -> afAreaMode
                    else -> afPointLabel
                }
            )
        } else {
            null
        }

        return SonyMakerNoteData(
            focusPoint = focusPoint,
            rawFocusImgW = rawFocusW,
            rawFocusImgH = rawFocusH,
            focusMode = focusMode,
            afAreaMode = afAreaMode,
            whiteBalanceMode = wbMode,
            colorTemperatureK = colorTempK,
            wbShiftAb = wbShiftAb,
            wbShiftGm = resolvedGm,
            creativeStyle = creativeStyle,
            pictureProfile = pictureProfile,
            isContinuousBurst = resolvedIsBurst,
            burstSequenceNumber = resolvedBurstSeq
        )
    }

    private fun parseGpsIfd(
        buf: ByteArray,
        tiffBase: Int,
        ifdStart: Int,
        limit: Int,
        isLe: Boolean
    ): GpsLocationInfo? {
        var latRef: String? = null
        var lonRef: String? = null
        var latDeg: Double? = null
        var lonDeg: Double? = null
        var altRef = 0
        var altMeters: Double? = null

        forEachIfdEntry(buf, tiffBase, ifdStart, limit, isLe) { tag, type, count, ep ->
            when (tag) {
                0x0001 -> latRef = readAscii(buf, tiffBase, limit, type, count, ep, isLe)?.uppercase(Locale.US)
                0x0002 -> latDeg = readGpsDms(buf, tiffBase, limit, count, ep, isLe)
                0x0003 -> lonRef = readAscii(buf, tiffBase, limit, type, count, ep, isLe)?.uppercase(Locale.US)
                0x0004 -> lonDeg = readGpsDms(buf, tiffBase, limit, count, ep, isLe)
                0x0005 -> {
                    altRef = buf[ep + 8].toInt() and 0xFF
                }
                0x0006 -> {
                    altMeters = readURational(buf, tiffBase, limit, ep, isLe)
                }
            }
        }

        val rawLat = latDeg ?: return null
        val rawLon = lonDeg ?: return null
        if (rawLat.isNaN() || rawLon.isNaN() || rawLat.isInfinite() || rawLon.isInfinite()) return null
        if (rawLat < 0.0 || rawLat > 90.0 || rawLon < 0.0 || rawLon > 180.0) return null
        if (latRef.isNullOrBlank() || lonRef.isNullOrBlank()) return null

        val signedLat = if (latRef == "S") -rawLat else rawLat
        val signedLon = if (lonRef == "W") -rawLon else rawLon
        if (abs(signedLat) < 1e-6 && abs(signedLon) < 1e-6) return null

        val signedAlt = altMeters?.let { if (altRef == 1) -it else it }
        return GpsLocationInfo(
            latitude = signedLat,
            longitude = signedLon,
            altitudeMeters = signedAlt
        )
    }

    /**
     * Transforms raw sensor normalized coordinates [0..1] to display-oriented coordinates
     * matching EXIF clockwise rotation (0°, 90°, 180°, 270°).
     */
    internal fun rotateNormalizedPoint(nx: Float, ny: Float, orientationDegrees: Int): Pair<Float, Float> {
        return when (orientationDegrees) {
            90 -> (1f - ny).coerceIn(0f, 1f) to nx.coerceIn(0f, 1f)
            180 -> (1f - nx).coerceIn(0f, 1f) to (1f - ny).coerceIn(0f, 1f)
            270 -> ny.coerceIn(0f, 1f) to (1f - nx).coerceIn(0f, 1f)
            else -> nx.coerceIn(0f, 1f) to ny.coerceIn(0f, 1f)
        }
    }

    internal fun formatExposureTime(numerator: Long, denominator: Long): String {
        if (numerator <= 0L || denominator <= 0L) return ""
        val sec = numerator.toDouble() / denominator.toDouble()
        return when {
            sec >= 1.0 -> {
                if (abs(sec - sec.roundToInt()) < 0.05) {
                    "${sec.roundToInt()}s"
                } else {
                    String.format(Locale.US, "%.1fs", sec)
                }
            }
            sec >= 0.4 -> String.format(Locale.US, "%.1fs", sec)
            else -> {
                val inv = (denominator.toDouble() / numerator.toDouble()).roundToInt().coerceAtLeast(1)
                "1/${inv}s"
            }
        }
    }

    private fun isExifHeader(buf: ByteArray, start: Int): Boolean {
        return start + 6 <= buf.size &&
            buf[start] == 'E'.code.toByte() &&
            buf[start + 1] == 'x'.code.toByte() &&
            buf[start + 2] == 'i'.code.toByte() &&
            buf[start + 3] == 'f'.code.toByte() &&
            buf[start + 4].toInt() == 0 &&
            buf[start + 5].toInt() == 0
    }

    private fun hasSonyMakerNotePrefix(buf: ByteArray, start: Int, len: Int): Boolean {
        if (len < SONY_MN_PREFIX.size || start + SONY_MN_PREFIX.size > buf.size) return false
        for (i in SONY_MN_PREFIX.indices) {
            if (buf[start + i] != SONY_MN_PREFIX[i]) return false
        }
        return true
    }

    private inline fun forEachIfdEntry(
        buf: ByteArray,
        tiffBase: Int,
        ifdPos: Int,
        limit: Int,
        isLe: Boolean,
        block: (tag: Int, type: Int, count: Int, entryPos: Int) -> Unit
    ) {
        if (ifdPos < tiffBase || ifdPos + 2 > limit) return
        val count = readU16(buf, ifdPos, isLe).coerceAtMost(512)
        for (i in 0 until count) {
            val ep = ifdPos + 2 + i * 12
            if (ep + 12 > limit) break
            val tag = readU16(buf, ep, isLe)
            val type = readU16(buf, ep + 2, isLe)
            val valCount = readU32(buf, ep + 4, isLe).coerceAtMost(65536L).toInt()
            block(tag, type, valCount, ep)
        }
    }

    private fun readAscii(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        type: Int,
        count: Int,
        ep: Int,
        isLe: Boolean
    ): String? {
        if (type != 2 && type != 7) return null
        if (count <= 0) return null
        val dataStart = if (count <= 4) {
            ep + 8
        } else {
            val rel = readU32(buf, ep + 8, isLe)
            if (rel > (limit - tiffBase).toLong()) return null
            tiffBase + rel.toInt()
        }
        if (dataStart < tiffBase || dataStart >= limit) return null
        val avail = count.coerceAtMost(limit - dataStart)
        var end = dataStart
        while (end < dataStart + avail && buf[end].toInt() != 0) {
            end++
        }
        if (end <= dataStart) return null
        return String(buf, dataStart, end - dataStart, Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
    }

    private fun readURationalPair(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        ep: Int,
        isLe: Boolean
    ): Pair<Long, Long>? {
        val rel = readU32(buf, ep + 8, isLe)
        val pos = tiffBase + rel.toInt()
        if (pos < tiffBase || pos + 8 > limit) return null
        val num = readU32(buf, pos, isLe)
        val den = readU32(buf, pos + 4, isLe)
        if (den == 0L) return null
        return num to den
    }

    private fun readURational(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        ep: Int,
        isLe: Boolean
    ): Double? {
        val pair = readURationalPair(buf, tiffBase, limit, ep, isLe) ?: return null
        return pair.first.toDouble() / pair.second.toDouble()
    }

    private fun readSRational(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        ep: Int,
        isLe: Boolean
    ): Double? {
        val rel = readU32(buf, ep + 8, isLe)
        val pos = tiffBase + rel.toInt()
        if (pos < tiffBase || pos + 8 > limit) return null
        val num = readS32(buf, pos, isLe)
        val den = readS32(buf, pos + 4, isLe)
        if (den == 0) return null
        return num.toDouble() / den.toDouble()
    }

    private fun readGpsDms(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        count: Int,
        ep: Int,
        isLe: Boolean
    ): Double? {
        if (count < 3) return null
        val rel = readU32(buf, ep + 8, isLe)
        val pos = tiffBase + rel.toInt()
        if (pos < tiffBase || pos + 24 > limit) return null
        val dNum = readU32(buf, pos, isLe)
        val dDen = readU32(buf, pos + 4, isLe)
        val mNum = readU32(buf, pos + 8, isLe)
        val mDen = readU32(buf, pos + 12, isLe)
        val sNum = readU32(buf, pos + 16, isLe)
        val sDen = readU32(buf, pos + 20, isLe)
        if (dDen == 0L || mDen == 0L || sDen == 0L) return null
        val deg = dNum.toDouble() / dDen.toDouble()
        val min = mNum.toDouble() / mDen.toDouble()
        val sec = sNum.toDouble() / sDen.toDouble()
        return deg + min / 60.0 + sec / 3600.0
    }

    private fun resolveTagDataRange(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        type: Int,
        count: Int,
        ep: Int,
        isLe: Boolean
    ): Pair<Int, Int>? {
        if (count <= 0) return null
        val elemSize = when (type) {
            1, 2, 6, 7 -> 1
            3, 8 -> 2
            4, 9, 11 -> 4
            5, 10, 12 -> 8
            else -> return null
        }
        val totalBytes = count.toLong() * elemSize.toLong()
        if (totalBytes <= 0L || totalBytes > 65536L) return null
        val byteLen = totalBytes.toInt()
        val dataStart = if (byteLen <= 4) {
            ep + 8
        } else {
            val rel = readU32(buf, ep + 8, isLe)
            if (rel > (limit - tiffBase).toLong()) return null
            tiffBase + rel.toInt()
        }
        if (dataStart < tiffBase || dataStart >= limit) return null
        val avail = byteLen.coerceAtMost(limit - dataStart)
        return dataStart to avail
    }

    private fun readIntScalar(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        type: Int,
        count: Int,
        ep: Int,
        isLe: Boolean
    ): Int? {
        if (count <= 0) return null
        return when (type) {
            1 -> buf[ep + 8].toInt() and 0xFF
            3 -> {
                if (count <= 2) {
                    readU16(buf, ep + 8, isLe)
                } else {
                    val pos = tiffBase + readU32(buf, ep + 8, isLe).toInt()
                    if (pos in tiffBase..(limit - 2)) readU16(buf, pos, isLe) else null
                }
            }
            4 -> {
                if (count == 1) {
                    readU32(buf, ep + 8, isLe).toInt()
                } else {
                    val pos = tiffBase + readU32(buf, ep + 8, isLe).toInt()
                    if (pos in tiffBase..(limit - 4)) readU32(buf, pos, isLe).toInt() else null
                }
            }
            8 -> readS16(buf, ep + 8, isLe)
            9 -> readS32(buf, ep + 8, isLe)
            else -> null
        }
    }

    private fun readSignedIntScalar(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        type: Int,
        count: Int,
        ep: Int,
        isLe: Boolean
    ): Int? {
        if (count <= 0) return null
        return when (type) {
            3, 8 -> readS16(buf, ep + 8, isLe)
            4, 9 -> readS32(buf, ep + 8, isLe)
            else -> readIntScalar(buf, tiffBase, limit, type, count, ep, isLe)
        }
    }

    private fun readUnsignedIntArray(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        type: Int,
        count: Int,
        ep: Int,
        isLe: Boolean,
        maxCount: Int
    ): IntArray? {
        val n = count.coerceAtMost(maxCount)
        if (n <= 0) return null
        val elemSize = when (type) {
            3, 8 -> 2
            4, 9 -> 4
            else -> return null
        }
        val totalBytes = count * elemSize
        val dataStart = if (totalBytes <= 4) {
            ep + 8
        } else {
            val rel = readU32(buf, ep + 8, isLe)
            if (rel > (limit - tiffBase).toLong()) return null
            tiffBase + rel.toInt()
        }
        if (dataStart < tiffBase || dataStart + n * elemSize > limit) return null
        return IntArray(n) { i ->
            val p = dataStart + i * elemSize
            if (elemSize == 2) readU16(buf, p, isLe) else readU32(buf, p, isLe).toInt()
        }
    }

    private fun readSignedIntArray(
        buf: ByteArray,
        tiffBase: Int,
        limit: Int,
        type: Int,
        count: Int,
        ep: Int,
        isLe: Boolean,
        maxCount: Int
    ): IntArray? {
        val n = count.coerceAtMost(maxCount)
        if (n <= 0) return null
        val elemSize = when (type) {
            3, 8 -> 2
            4, 9 -> 4
            else -> return null
        }
        val totalBytes = count * elemSize
        val dataStart = if (totalBytes <= 4) {
            ep + 8
        } else {
            val rel = readU32(buf, ep + 8, isLe)
            if (rel > (limit - tiffBase).toLong()) return null
            tiffBase + rel.toInt()
        }
        if (dataStart < tiffBase || dataStart + n * elemSize > limit) return null
        return IntArray(n) { i ->
            val p = dataStart + i * elemSize
            if (elemSize == 2) readS16(buf, p, isLe) else readS32(buf, p, isLe)
        }
    }

    private fun mapOrientation(orient: Int): Int = when (orient) {
        3 -> 180
        6 -> 90
        8 -> 270
        else -> 0
    }

    private fun mapMeteringMode(code: Int?): String? = when (code) {
        1 -> AppStrings.get(R.string.meta_meter_average, "平均测光")
        2 -> AppStrings.get(R.string.meta_meter_center, "中央重点测光")
        3 -> AppStrings.get(R.string.meta_meter_spot, "点测光")
        4 -> AppStrings.get(R.string.meta_meter_multispot, "多点测光")
        5 -> AppStrings.get(R.string.meta_meter_multi, "多重测光")
        6 -> AppStrings.get(R.string.meta_meter_partial, "局部测光")
        else -> null
    }

    private fun mapSonyWhiteBalance(code: Int?): String? = when (code) {
        0x00 -> AppStrings.get(R.string.meta_wb_auto, "自动")
        0x01 -> AppStrings.get(R.string.meta_wb_ctemp, "色温 / 滤光片")
        0x10 -> AppStrings.get(R.string.meta_wb_daylight, "日光")
        0x11 -> AppStrings.get(R.string.meta_wb_shade, "阴影")
        0x12 -> AppStrings.get(R.string.meta_wb_cloudy, "阴天")
        0x13 -> AppStrings.get(R.string.meta_wb_incandescent, "白炽灯")
        0x14 -> AppStrings.get(R.string.meta_wb_fluor_warm, "荧光灯 · 暖白")
        0x15 -> AppStrings.get(R.string.meta_wb_fluor_cool, "荧光灯 · 冷白")
        0x16 -> AppStrings.get(R.string.meta_wb_fluor_daywhite, "荧光灯 · 日白")
        0x17 -> AppStrings.get(R.string.meta_wb_fluor_daylight, "荧光灯 · 日光")
        0x20 -> AppStrings.get(R.string.meta_wb_flash, "闪光灯")
        0x23 -> AppStrings.get(R.string.meta_wb_underwater, "水下自动")
        0x30 -> AppStrings.get(R.string.meta_wb_custom_1, "自定义 1")
        0x31 -> AppStrings.get(R.string.meta_wb_custom_2, "自定义 2")
        0x32 -> AppStrings.get(R.string.meta_wb_custom_3, "自定义 3")
        0x40 -> AppStrings.get(R.string.meta_wb_custom_setup, "自定义设置")
        else -> null
    }

    private fun mapSonyFocusMode(code: Int?): String? = when (code) {
        0 -> AppStrings.get(R.string.meta_focus_mf, "MF 手动对焦")
        1 -> AppStrings.get(R.string.meta_focus_afs, "AF-S 单次对焦")
        2 -> AppStrings.get(R.string.meta_focus_afc, "AF-C 连续对焦")
        3 -> AppStrings.get(R.string.meta_focus_afa, "AF-A 自动切换")
        4, 6 -> AppStrings.get(R.string.meta_focus_dmf, "DMF 直接手动")
        else -> null
    }

    private fun mapSonyAfAreaMode(code: Int?): String? = when (code) {
        0 -> AppStrings.get(R.string.meta_af_default, "默认")
        1 -> AppStrings.get(R.string.meta_af_wide, "广域")
        2 -> AppStrings.get(R.string.meta_af_zone, "区")
        3 -> AppStrings.get(R.string.meta_af_center, "中间")
        4 -> AppStrings.get(R.string.meta_af_flexible_spot, "自由点")
        5 -> AppStrings.get(R.string.meta_af_expand_spot, "扩展自由点")
        6 -> AppStrings.get(R.string.meta_af_tracking, "追踪")
        14 -> AppStrings.get(R.string.meta_af_tracking_wide, "追踪 · 广域")
        15 -> AppStrings.get(R.string.meta_af_tracking_zone, "追踪 · 区")
        16 -> AppStrings.get(R.string.meta_af_tracking_spot, "追踪 · 自由点")
        else -> null
    }

    private fun mapSonyCreativeStyle(raw: String?): String? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when (s.lowercase(Locale.US)) {
            "standard" -> AppStrings.get(R.string.meta_cs_standard, "标准 (Standard)")
            "vivid" -> AppStrings.get(R.string.meta_cs_vivid, "鲜明 (Vivid)")
            "neutral" -> AppStrings.get(R.string.meta_cs_neutral, "中性 (Neutral)")
            "clear" -> AppStrings.get(R.string.meta_cs_clear, "清澈 (Clear)")
            "deep" -> AppStrings.get(R.string.meta_cs_deep, "深色 (Deep)")
            "light" -> AppStrings.get(R.string.meta_cs_light, "轻淡 (Light)")
            "portrait" -> AppStrings.get(R.string.meta_cs_portrait, "肖像 (Portrait)")
            "landscape" -> AppStrings.get(R.string.meta_cs_landscape, "风景 (Landscape)")
            "sunset" -> AppStrings.get(R.string.meta_cs_sunset, "落日 (Sunset)")
            "night" -> AppStrings.get(R.string.meta_cs_night, "夜景 (Night)")
            "autumnleaves" -> AppStrings.get(R.string.meta_cs_autumn, "红叶 (Autumn)")
            "b&w", "bw" -> AppStrings.get(R.string.meta_cs_bw, "黑白 (B&W)")
            "sepia", "se" -> AppStrings.get(R.string.meta_cs_sepia, "棕褐色 (Sepia)")
            "st" -> AppStrings.get(R.string.meta_cs_st, "ST 标准")
            "pt" -> AppStrings.get(R.string.meta_cs_pt, "PT 肖像")
            "nt" -> AppStrings.get(R.string.meta_cs_nt, "NT 中性")
            "vv" -> AppStrings.get(R.string.meta_cs_vv, "VV 鲜明")
            "vv2" -> AppStrings.get(R.string.meta_cs_vv2, "VV2 鲜明 2")
            "fl" -> AppStrings.get(R.string.meta_cs_fl, "FL 胶片")
            "in" -> AppStrings.get(R.string.meta_cs_in, "IN 瞬间")
            "sh" -> AppStrings.get(R.string.meta_cs_sh, "SH 柔和日光")
            else -> s
        }
    }

    private fun readU16(buf: ByteArray, offset: Int, isLe: Boolean): Int {
        val b0 = buf[offset].toInt() and 0xFF
        val b1 = buf[offset + 1].toInt() and 0xFF
        return if (isLe) (b1 shl 8) or b0 else (b0 shl 8) or b1
    }

    private fun readS16(buf: ByteArray, offset: Int, isLe: Boolean): Int {
        return readU16(buf, offset, isLe).toShort().toInt()
    }

    private fun readU32(buf: ByteArray, offset: Int, isLe: Boolean): Long {
        val b0 = (buf[offset].toInt() and 0xFF).toLong()
        val b1 = (buf[offset + 1].toInt() and 0xFF).toLong()
        val b2 = (buf[offset + 2].toInt() and 0xFF).toLong()
        val b3 = (buf[offset + 3].toInt() and 0xFF).toLong()
        return if (isLe) {
            (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
        } else {
            (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }
    }

    private fun readS32(buf: ByteArray, offset: Int, isLe: Boolean): Int {
        return readU32(buf, offset, isLe).toInt()
    }
}
