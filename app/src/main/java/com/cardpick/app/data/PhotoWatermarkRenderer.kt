package com.cardpick.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import androidx.exifinterface.media.ExifInterface
import com.cardpick.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Export-side Gaussian contour shadow parameters (shared between text and brand logo).
 */
data class WatermarkExportShadowParams(
    val alpha: Int,
    val offsetX: Float,
    val offsetY: Float,
    val blurRadius: Float
)

/**
 * Compose-side shadow parameters (dp / alpha) shared between `BrandLogoMark` and adjacent `Text`.
 */
data class WatermarkComposeShadowParams(
    val alpha: Float,
    val api29FallbackAlpha: Float,
    val offsetYDp: Float,
    val blurRadiusDp: Float,
    val textBlurRadiusDp: Float
)

/**
 * Shared visual policy for dual-end watermark rendering (Compose preview + offline export).
 * Pure Kotlin (no Android framework calls) so all rules and clamping bounds are JVM unit-testable.
 */
object WatermarkRenderPolicy {
    // Standard overlay shadow (FLOATING_CENTER, DUAL_CORNER): subtle on normal photos, holds white legibility on bright skies
    internal const val OVERLAY_SHADOW_ALPHA_INT = 118       // ~0.463 (spec 0.42..0.50 / 107..128)
    internal const val OVERLAY_SHADOW_ALPHA_FLOAT = 0.46f
    internal const val OVERLAY_API29_FALLBACK_ALPHA = 0.16f // spec 0.14..0.18
    internal const val OVERLAY_OFFSET_Y_RATIO = 0.06f       // spec 0.05..0.07 * textSize
    internal const val OVERLAY_OFFSET_Y_MIN_PX = 1f
    internal const val OVERLAY_OFFSET_Y_MAX_PX = 8f
    internal const val OVERLAY_BLUR_RATIO = 0.18f
    internal const val OVERLAY_BLUR_MIN_PX = 2f
    internal const val OVERLAY_BLUR_MAX_PX = 22f

    // Lighter shadow for AMBIENT_FRAME (blurred backdrop already provides separation)
    internal const val AMBIENT_SHADOW_ALPHA_INT = 74        // ~0.290 (spec 0.26..0.32 / 66..82)
    internal const val AMBIENT_SHADOW_ALPHA_FLOAT = 0.29f
    internal const val AMBIENT_API29_FALLBACK_ALPHA = 0.14f // spec 0.14..0.18
    internal const val AMBIENT_OFFSET_Y_RATIO = 0.055f
    internal const val AMBIENT_OFFSET_Y_MIN_PX = 1f
    internal const val AMBIENT_OFFSET_Y_MAX_PX = 6f
    internal const val AMBIENT_BLUR_RATIO = 0.16f
    internal const val AMBIENT_BLUR_MIN_PX = 2f
    internal const val AMBIENT_BLUR_MAX_PX = 18f

    // AMBIENT_FRAME atmosphere constants (shared across Compose full-screen, settings preview, and export)
    const val AMBIENT_SATURATION_BOOST = 1.22f              // spec 1.20..1.25
    const val AMBIENT_SCRIM_TOP_ALPHA = 0.16f               // spec 0.14..0.20
    const val AMBIENT_SCRIM_MID_ALPHA = 0.18f               // spec 0.14..0.20
    const val AMBIENT_SCRIM_MID_STOP = 0.68f
    const val AMBIENT_SCRIM_BOTTOM_ALPHA = 0.35f            // spec 0.32..0.38
    const val AMBIENT_PHOTO_BORDER_ALPHA = 0.14f            // spec 0.12..0.16
    const val AMBIENT_PHOTO_BORDER_DP = 0.75f               // spec 0.5..1.0 dp

    fun shouldShowBrandMark(brand: LookBrand, style: WatermarkStyle): Boolean = when (style) {
        WatermarkStyle.OFF -> false
        WatermarkStyle.MINIMAL_PILL,
        WatermarkStyle.FLOATING_CENTER,
        WatermarkStyle.DUAL_CORNER,
        WatermarkStyle.AMBIENT_FRAME,
        WatermarkStyle.GALLERY_FRAME -> brand != LookBrand.GENERIC
    }

    fun shouldShowBrandDivider(brand: LookBrand, style: WatermarkStyle): Boolean = when (style) {
        WatermarkStyle.DUAL_CORNER,
        WatermarkStyle.MINIMAL_PILL -> shouldShowBrandMark(brand, style)
        else -> false
    }

    fun exportShadowFor(style: WatermarkStyle, textSizePx: Float): WatermarkExportShadowParams? {
        val safeTextSize = textSizePx.coerceAtLeast(1f)
        return when (style) {
            WatermarkStyle.FLOATING_CENTER,
            WatermarkStyle.DUAL_CORNER -> WatermarkExportShadowParams(
                alpha = OVERLAY_SHADOW_ALPHA_INT,
                offsetX = 0f,
                offsetY = (safeTextSize * OVERLAY_OFFSET_Y_RATIO).coerceIn(OVERLAY_OFFSET_Y_MIN_PX, OVERLAY_OFFSET_Y_MAX_PX),
                blurRadius = (safeTextSize * OVERLAY_BLUR_RATIO).coerceIn(OVERLAY_BLUR_MIN_PX, OVERLAY_BLUR_MAX_PX)
            )
            WatermarkStyle.AMBIENT_FRAME -> WatermarkExportShadowParams(
                alpha = AMBIENT_SHADOW_ALPHA_INT,
                offsetX = 0f,
                offsetY = (safeTextSize * AMBIENT_OFFSET_Y_RATIO).coerceIn(AMBIENT_OFFSET_Y_MIN_PX, AMBIENT_OFFSET_Y_MAX_PX),
                blurRadius = (safeTextSize * AMBIENT_BLUR_RATIO).coerceIn(AMBIENT_BLUR_MIN_PX, AMBIENT_BLUR_MAX_PX)
            )
            WatermarkStyle.GALLERY_FRAME,
            WatermarkStyle.MINIMAL_PILL,
            WatermarkStyle.OFF -> null
        }
    }

    fun composeShadowFor(style: WatermarkStyle): WatermarkComposeShadowParams? = when (style) {
        WatermarkStyle.FLOATING_CENTER,
        WatermarkStyle.DUAL_CORNER -> WatermarkComposeShadowParams(
            alpha = OVERLAY_SHADOW_ALPHA_FLOAT,
            api29FallbackAlpha = OVERLAY_API29_FALLBACK_ALPHA,
            offsetYDp = 0.75f,
            blurRadiusDp = 2.0f,
            textBlurRadiusDp = 2.5f
        )
        WatermarkStyle.AMBIENT_FRAME -> WatermarkComposeShadowParams(
            alpha = AMBIENT_SHADOW_ALPHA_FLOAT,
            api29FallbackAlpha = AMBIENT_API29_FALLBACK_ALPHA,
            offsetYDp = 0.6f,
            blurRadiusDp = 1.8f,
            textBlurRadiusDp = 2.2f
        )
        WatermarkStyle.GALLERY_FRAME,
        WatermarkStyle.MINIMAL_PILL,
        WatermarkStyle.OFF -> null
    }

    fun ambientPhotoBorderWidthPx(shortEdgePx: Float): Float =
        (shortEdgePx * 0.0018f).coerceIn(1f, 5f)
}

/**
 * Maps [LookBrand] to its high-resolution transparent PNG asset in `res/drawable-nodpi/`.
 */
@DrawableRes
fun LookBrand.logoDrawableResOrNull(): Int? = when (this) {
    LookBrand.SONY -> R.drawable.brand_logo_sony
    LookBrand.FUJIFILM -> R.drawable.brand_logo_fujifilm
    LookBrand.RICOH -> R.drawable.brand_logo_ricoh
    LookBrand.KODAK -> R.drawable.brand_logo_kodak
    LookBrand.HASSELBLAD -> R.drawable.brand_logo_hasselblad
    LookBrand.ARRI -> R.drawable.brand_logo_arri
    LookBrand.LEICA -> R.drawable.brand_logo_leica
    LookBrand.NIKON -> R.drawable.brand_logo_nikon
    LookBrand.CANON -> R.drawable.brand_logo_canon
    LookBrand.OLYMPUS -> R.drawable.brand_logo_olympus
    LookBrand.GENERIC -> null
}

/**
 * Unified watermark metadata shared between full-screen live preview and bitmap export.
 */
data class WatermarkDisplayInfo(
    val brand: LookBrand,
    val title: String,
    val isFilterMatch: Boolean,
    val focalLength: String? = null,
    val aperture: String? = null,
    val shutter: String? = null,
    val iso: String? = null,
    val dateTimeText: String? = null,
    val lookMatch: A7cLookMatch? = null
) {
    val compactExifParts: List<String>
        get() = listOfNotNull(
            focalLength,
            aperture?.uppercase(Locale.US),
            shutter,
            iso
        )

    val galleryExifParts: List<String>
        get() = listOfNotNull(
            focalLength?.let { "FL $it" },
            aperture?.let { "Aperture $it" },
            shutter?.let { "Shutter ${it.removeSuffix("s")}" },
            iso
        )
}

object WatermarkInfoBuilder {
    private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm", Locale.US)

    fun build(
        lookMatch: A7cLookMatch?,
        metadata: PhotoMetadata?,
        fallbackLastModifiedMillis: Long = 0L,
        lookNameLanguage: WatermarkLookNameLanguage = WatermarkLookNameLanguage.ENGLISH
    ): WatermarkDisplayInfo {
        val (brand, title, isFilter) = if (lookMatch != null) {
            Triple(lookMatch.brand, lookMatch.resolveWatermarkTitle(lookNameLanguage), true)
        } else {
            val (camBrand, camModel) = LookBrand.resolveForCamera(
                make = metadata?.cameraMake,
                model = metadata?.cameraModel
            )
            Triple(camBrand, camModel, false)
        }

        val shortFocal = metadata?.focalLengthMm?.let { fl ->
            if (abs(fl - fl.roundToInt()) < 0.05) "${fl.roundToInt()}mm"
            else String.format(Locale.US, "%.1fmm", fl)
        } ?: metadata?.focalLength35mm?.takeIf { it > 0 }?.let { "${it}mm" }

        val aperture = metadata?.formattedAperture
        val shutter = metadata?.exposureTimeFormatted?.trim()?.takeIf { it.isNotEmpty() }
        val iso = metadata?.iso?.takeIf { it > 0 }?.let { "ISO$it" }

        val dateTimeText = formatExifDateTime(metadata?.dateTimeOriginal)
            ?: fallbackLastModifiedMillis.takeIf { it > 0L }?.let { ms ->
                runCatching {
                    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DATE_FMT)
                }.getOrNull()
            }

        return WatermarkDisplayInfo(
            brand = brand,
            title = title,
            isFilterMatch = isFilter,
            focalLength = shortFocal,
            aperture = aperture,
            shutter = shutter,
            iso = iso,
            dateTimeText = dateTimeText,
            lookMatch = lookMatch
        )
    }

    fun buildSettingsPreviewSample(
        lookNameLanguage: WatermarkLookNameLanguage = WatermarkLookNameLanguage.ENGLISH
    ): WatermarkDisplayInfo {
        val spec = BuiltinLookCatalog.findBySlot(9)
        val sampleEntry = A7cLookLogEntry(
            tsLocal = "2026-12-21T16:30:00",
            wallClockEpochSeconds = 0L,
            event = A7cLookEventType.APPLY,
            pack = "builtin",
            slot = spec?.slot ?: 9,
            lookName = spec?.chineseName ?: "Classic Chrome",
            strength = 100,
            contrast = 0,
            highlights = 0,
            shadows = 0,
            fade = 0,
            saturation = 0
        )
        val sampleMatch = A7cLookMatch(
            entry = sampleEntry,
            elapsedSeconds = 0L,
            matchedByExif = true
        )
        return WatermarkDisplayInfo(
            brand = sampleMatch.brand,
            title = sampleMatch.resolveWatermarkTitle(lookNameLanguage),
            isFilterMatch = true,
            focalLength = "52mm",
            aperture = "f/1.8",
            shutter = "1/160s",
            iso = "ISO 100",
            dateTimeText = "2026.12.21",
            lookMatch = sampleMatch
        )
    }

    private fun formatExifDateTime(raw: String?): String? {
        val norm = A7cLookLogParser.normalizeExifDateTime(raw) ?: return null
        // YYYY-MM-DDTHH:MM:SS -> YYYY.MM.DD HH:MM
        if (norm.length < 16) return null
        return norm.substring(0, 10).replace('-', '.') + " " + norm.substring(11, 16)
    }
}

data class WatermarkExportResult(
    val successCount: Int,
    val failedCount: Int,
    val originalImportedCount: Int = 0
)

/**
 * Full-resolution / 4K watermark renderer and MediaStore exporter with EXIF preservation.
 */
object PhotoWatermarkRenderer {

    private const val MAX_SAFE_LONG_EDGE_PX = 6400
    private const val FALLBACK_OOM_LONG_EDGE_PX = 3840
    private const val MAX_SOURCE_IMAGE_BYTES = 80 * 1024 * 1024 // 80 MiB heap guard against malformed/huge files
    private const val JPEG_QUALITY = 95

    private val EXIF_TAGS_TO_COPY = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_LENS_SPECIFICATION,
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_APERTURE_VALUE,
        ExifInterface.TAG_EXPOSURE_TIME,
        ExifInterface.TAG_SHUTTER_SPEED_VALUE,
        ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
        ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
        ExifInterface.TAG_EXPOSURE_PROGRAM,
        ExifInterface.TAG_METERING_MODE,
        ExifInterface.TAG_WHITE_BALANCE,
        ExifInterface.TAG_FLASH,
        ExifInterface.TAG_COLOR_SPACE,
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP
    )

    /**
     * Renders [style] onto [source] and returns an ARGB_8888 bitmap.
     * When [allowInPlace] is true, overlay templates may mutate and return [source] directly
     * to avoid duplicating full-resolution pixel buffers.
     * Caller owns recycling of the returned bitmap (and [source] if distinct).
     */
    fun renderWatermarkedBitmap(
        context: Context,
        source: Bitmap,
        style: WatermarkStyle,
        info: WatermarkDisplayInfo,
        allowInPlace: Boolean = false
    ): Bitmap {
        return when (style) {
            WatermarkStyle.FLOATING_CENTER -> renderFloatingCenter(context, source, info, allowInPlace)
            WatermarkStyle.GALLERY_FRAME -> renderGalleryFrame(context, source, info)
            WatermarkStyle.DUAL_CORNER -> renderDualCorner(context, source, info, allowInPlace)
            WatermarkStyle.AMBIENT_FRAME -> renderAmbientFrame(context, source, info)
            WatermarkStyle.MINIMAL_PILL, WatermarkStyle.OFF -> {
                if (allowInPlace && source.isMutable) source
                else source.copy(Bitmap.Config.ARGB_8888, false)
            }
        }
    }

    /**
     * Loads a photo from SD card (USB Direct / File / SAF), renders watermark, writes 95% JPEG to
     * MediaStore with original EXIF preserved.
     */
    suspend fun exportPhotoWithWatermark(
        context: Context,
        photo: SdPhoto,
        style: WatermarkStyle,
        lookMatch: A7cLookMatch?,
        metadataHint: PhotoMetadata?,
        exportMode: WatermarkExportMode,
        resolution: WatermarkExportResolution,
        lookNameLanguage: WatermarkLookNameLanguage = WatermarkLookNameLanguage.ENGLISH
    ): Boolean = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        var sourceTempFile: File? = null
        var tempFile: File? = null
        try {
            sourceTempFile = File.createTempFile("cardpick_src_", ".jpg", context.cacheDir)
            val header = copyOriginalToTempFile(context, photo.uri, sourceTempFile, checkActive = { ctx.ensureActive() })
                ?: return@withContext false
            ctx.ensureActive()
            val (headerBuf, headerLen) = header

            // Parse EXIF directly from the temp file to avoid holding multi-megabyte JPEG copies in JVM heap
            val srcExif = runCatching { ExifInterface(sourceTempFile.absolutePath) }.getOrNull()
            val effectiveMetadata = metadataHint ?: runCatching {
                SonyMetadataParser.parseFromJpegHeaderBuffer(headerBuf, headerLen)
            }.getOrNull()

            val effectiveLook = lookMatch ?: run {
                val snapshot = A7cLookLogStore.getCachedSnapshot()
                if (snapshot != null && !snapshot.isEmpty) {
                    A7cLookLogParser.matchByExifDateTime(snapshot.entries, effectiveMetadata?.dateTimeOriginal)
                } else {
                    null
                }
            }
            val info = WatermarkInfoBuilder.build(
                lookMatch = effectiveLook,
                metadata = effectiveMetadata,
                fallbackLastModifiedMillis = photo.lastModified,
                lookNameLanguage = lookNameLanguage
            )

            val requestedMaxEdge = resolution.maxLongEdgePx ?: MAX_SAFE_LONG_EDGE_PX
            val edgeAttempts = if (requestedMaxEdge > FALLBACK_OOM_LONG_EDGE_PX) {
                intArrayOf(requestedMaxEdge, FALLBACK_OOM_LONG_EDGE_PX)
            } else {
                intArrayOf(requestedMaxEdge)
            }

            tempFile = File.createTempFile("cardpick_wm_", ".jpg", context.cacheDir)
            var compressed = false
            for (attemptIdx in edgeAttempts.indices) {
                ctx.ensureActive()
                val maxEdge = edgeAttempts[attemptIdx]
                var decoded: Bitmap? = null
                var rendered: Bitmap? = null
                try {
                    decoded = decodeUprightBitmap(sourceTempFile, srcExif, maxEdge)
                        ?: return@withContext false
                    ctx.ensureActive()
                    rendered = renderWatermarkedBitmap(
                        context = context,
                        source = decoded,
                        style = style,
                        info = info,
                        allowInPlace = true
                    )
                    if (rendered !== decoded && !decoded.isRecycled) {
                        decoded.recycle()
                    }
                    decoded = null
                    ctx.ensureActive()
                    FileOutputStream(tempFile).use { fos ->
                        compressed = rendered.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
                    }
                    // Release the large rendered bitmap immediately after JPEG encoding completes
                    if (!rendered.isRecycled) rendered.recycle()
                    rendered = null
                    break
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: OutOfMemoryError) {
                    if (decoded != null && !decoded.isRecycled) decoded.recycle()
                    decoded = null
                    if (rendered != null && !rendered.isRecycled) rendered.recycle()
                    rendered = null
                    if (attemptIdx == edgeAttempts.lastIndex) {
                        return@withContext false
                    }
                    System.gc()
                } finally {
                    if (decoded != null && !decoded.isRecycled) decoded.recycle()
                    if (rendered != null && !rendered.isRecycled) rendered.recycle()
                }
            }

            // Source temp file is no longer needed once decoding and compression are done
            runCatching { sourceTempFile.delete() }
            sourceTempFile = null

            if (!compressed) return@withContext false
            ctx.ensureActive()

            // Copy EXIF tags into temp JPEG before publishing to MediaStore
            if (srcExif != null) {
                runCatching {
                    val dstExif = ExifInterface(tempFile.absolutePath)
                    for (tag in EXIF_TAGS_TO_COPY) {
                        val value = srcExif.getAttribute(tag)
                        if (value != null) {
                            dstExif.setAttribute(tag, value)
                        }
                    }
                    dstExif.setAttribute(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL.toString()
                    )
                    dstExif.setAttribute(ExifInterface.TAG_SOFTWARE, "CardPick Watermark")
                    dstExif.saveAttributes()
                }
            }

            val stem = photo.name.substringBeforeLast('.', photo.name)
            val wmDisplayName = "${stem}_WM.jpg"
            val relativePath = if (exportMode == WatermarkExportMode.WATERMARK_SUBFOLDER) {
                "${Environment.DIRECTORY_DCIM}/CardPick/Watermark/"
            } else {
                "${Environment.DIRECTORY_DCIM}/CardPick/"
            }

            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, wmDisplayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val resolver = context.contentResolver
            val destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext false
            try {
                resolver.openOutputStream(destUri)?.use { out ->
                    tempFile.inputStream().use { inp ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            ctx.ensureActive()
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                    }
                } ?: throw IllegalStateException("Cannot open MediaStore output stream")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    resolver.update(destUri, ready, null, null)
                }
                true
            } catch (ce: CancellationException) {
                runCatching { resolver.delete(destUri, null, null) }
                throw ce
            } catch (t: Throwable) {
                runCatching { resolver.delete(destUri, null, null) }
                false
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: OutOfMemoryError) {
            false
        } finally {
            if (sourceTempFile != null) runCatching { sourceTempFile.delete() }
            if (tempFile != null) runCatching { tempFile.delete() }
        }
    }

    /**
     * Streams the source photo into [destFile] with a bounded size limit and early JPEG SOI check,
     * returning up to the first 256 KiB header bytes for Sony metadata parsing without buffering
     * the entire image in JVM heap.
     */
    private fun copyOriginalToTempFile(
        context: Context,
        uri: Uri,
        destFile: File,
        checkActive: () -> Unit = {}
    ): Pair<ByteArray, Int>? {
        return try {
            val stream: InputStream = if (UsbDirectDriveManager.isDirectUri(uri)) {
                UsbDirectDriveManager.openInputStream(uri, strictVerify = true)
                    ?: return null
            } else {
                context.contentResolver.openInputStream(uri) ?: return null
            }
            stream.use { inp ->
                FileOutputStream(destFile).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    val headerBuf = ByteArray(256 * 1024)
                    var headerLen = 0
                    var total = 0
                    var soiVerified = false
                    while (true) {
                        checkActive()
                        val n = inp.read(buf)
                        if (n <= 0) break
                        if (headerLen < headerBuf.size) {
                            val copyLen = minOf(n, headerBuf.size - headerLen)
                            System.arraycopy(buf, 0, headerBuf, headerLen, copyLen)
                            headerLen += copyLen
                        }
                        if (!soiVerified && headerLen >= 2) {
                            if (headerBuf[0] != 0xFF.toByte() || headerBuf[1] != 0xD8.toByte()) {
                                return null
                            }
                            soiVerified = true
                        }
                        total += n
                        if (total > MAX_SOURCE_IMAGE_BYTES) return null
                        fos.write(buf, 0, n)
                    }
                    if (!soiVerified || total < 4) return null
                    headerBuf to headerLen
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
    }

    private fun decodeUprightBitmap(
        sourceFile: File,
        exif: ExifInterface?,
        maxLongEdgePx: Int
    ): Bitmap? {
        val path = sourceFile.absolutePath
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) return null

        var sampleSize = 1
        val longEdge = max(rawW, rawH)
        while (longEdge / sampleSize > (maxLongEdgePx * 1.25f).roundToInt()) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        var bmp = BitmapFactory.decodeFile(path, decodeOpts) ?: return null

        // Combine EXIF orientation and exact downscale into a single Matrix allocation to halve peak RAM
        val orientation = exif?.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        ) ?: ExifInterface.ORIENTATION_NORMAL
        val matrix = Matrix()
        var needsTransform = false
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> { matrix.postRotate(90f); needsTransform = true }
            ExifInterface.ORIENTATION_ROTATE_180 -> { matrix.postRotate(180f); needsTransform = true }
            ExifInterface.ORIENTATION_ROTATE_270 -> { matrix.postRotate(270f); needsTransform = true }
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> { matrix.postScale(-1f, 1f); needsTransform = true }
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> { matrix.postScale(1f, -1f); needsTransform = true }
        }
        val curLong = max(bmp.width, bmp.height)
        if (curLong > maxLongEdgePx) {
            val scale = maxLongEdgePx.toFloat() / curLong.toFloat()
            matrix.postScale(scale, scale)
            needsTransform = true
        }
        if (needsTransform) {
            val transformed = try {
                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
            } catch (oom: OutOfMemoryError) {
                if (!bmp.isRecycled) bmp.recycle()
                throw oom
            }
            if (transformed !== bmp) bmp.recycle()
            bmp = transformed
        }
        return bmp
    }

    // =========================================================================
    // Template 1: Floating Center (Pocket 3 style)
    // =========================================================================
    private fun renderFloatingCenter(
        context: Context,
        source: Bitmap,
        info: WatermarkDisplayInfo,
        allowInPlace: Boolean = false
    ): Bitmap {
        val w = source.width
        val h = source.height
        val out = if (allowInPlace && source.isMutable) source else source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val shortEdge = min(w, h).toFloat()

        val textSize = (shortEdge * 0.032f).coerceIn(22f, 140f)
        val shadow = WatermarkRenderPolicy.exportShadowFor(WatermarkStyle.FLOATING_CENTER, textSize)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.textSize = textSize
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            letterSpacing = 0.16f
            if (shadow != null) {
                setShadowLayer(shadow.blurRadius, shadow.offsetX, shadow.offsetY, Color.argb(shadow.alpha, 0, 0, 0))
            }
        }

        val titleUpper = info.title.uppercase(Locale.US)
        val titleBounds = Rect()
        textPaint.getTextBounds(titleUpper, 0, titleUpper.length, titleBounds)
        val titleW = textPaint.measureText(titleUpper)
        val capH = titleBounds.height().toFloat().coerceAtLeast(textSize * 0.72f)

        val showBrand = WatermarkRenderPolicy.shouldShowBrandMark(info.brand, WatermarkStyle.FLOATING_CENTER)
        val logoBmp = if (showBrand) loadBrandBitmap(context, info.brand) else null
        try {
            val logoTargetH = capH * 1.12f * info.brand.opticalScale
            val logoTargetW = if (logoBmp != null) logoTargetH * logoBmp.width / logoBmp.height.toFloat() else 0f
            val gap = if (logoBmp != null) textSize * 0.52f else 0f

            val totalW = logoTargetW + gap + titleW
            val startX = (w - totalW) * 0.5f
            val centerY = h - shortEdge * 0.055f

            if (logoBmp != null) {
                drawBrandLogo(
                    canvas = canvas,
                    logo = logoBmp,
                    brand = info.brand,
                    left = startX,
                    centerY = centerY,
                    targetH = logoTargetH,
                    tintColor = Color.WHITE,
                    shadow = shadow
                )
            }

            // Visually center uppercase text on centerY using exact ink bounds
            val textBaseline = centerY - (titleBounds.top + titleBounds.bottom) * 0.5f
            canvas.drawText(titleUpper, startX + logoTargetW + gap, textBaseline, textPaint)
        } finally {
            if (logoBmp != null && !logoBmp.isRecycled) logoBmp.recycle()
        }
        return out
    }

    // =========================================================================
    // Template 2: Gallery White Frame (Olympus classic white mat)
    // =========================================================================
    private fun renderGalleryFrame(
        context: Context,
        source: Bitmap,
        info: WatermarkDisplayInfo
    ): Bitmap {
        val w = source.width
        val h = source.height
        val shortEdge = min(w, h).toFloat()

        val sidePad = (shortEdge * 0.068f).roundToInt()
        val topPad = (shortEdge * 0.135f).roundToInt()
        val bottomPad = (shortEdge * 0.185f).roundToInt()

        val outW = w + sidePad * 2
        val outH = h + topPad + bottomPad
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.rgb(252, 252, 252))

        // Draw photo
        canvas.drawBitmap(source, sidePad.toFloat(), topPad.toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))

        // Top centered brand logo (dark ink for monochrome brands, native color for Kodak/Leica).
        // For GENERIC (no logo), leave equal-height pure white margin without fallback text.
        val showBrand = WatermarkRenderPolicy.shouldShowBrandMark(info.brand, WatermarkStyle.GALLERY_FRAME)
        val logoBmp = if (showBrand) loadBrandBitmap(context, info.brand) else null
        val topLogoCenterY = topPad * 0.52f
        if (logoBmp != null) {
            try {
                val baseLogoH = (topPad * 0.30f).coerceIn(24f, 150f)
                val targetH = baseLogoH * info.brand.opticalScale
                val targetW = targetH * logoBmp.width / logoBmp.height.toFloat()
                drawBrandLogo(
                    canvas = canvas,
                    logo = logoBmp,
                    brand = info.brand,
                    left = (outW - targetW) * 0.5f,
                    centerY = topLogoCenterY,
                    targetH = targetH,
                    tintColor = Color.rgb(22, 24, 29),
                    shadow = null
                )
            } finally {
                if (!logoBmp.isRecycled) logoBmp.recycle()
            }
        }

        // Bottom gallery editorial italic serif title (Lora Italic -> native full-height lining digits)
        val serifTypeface = runCatching {
            ResourcesCompat.getFont(context, R.font.gallery_serif_italic)
        }.getOrNull() ?: Typeface.create(Typeface.SERIF, Typeface.ITALIC)

        val titleSize = (bottomPad * 0.255f).coerceIn(28f, 170f)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 22, 27)
            textSize = titleSize
            typeface = serifTypeface
            letterSpacing = 0.03f
            fontFeatureSettings = "lnum"
            textAlign = Paint.Align.CENTER
        }
        val titleY = topPad + h + bottomPad * 0.44f
        canvas.drawText(info.title, outW * 0.5f, titleY, titlePaint)

        // Bottom EXIF line
        val exifLine = info.galleryExifParts.joinToString("    ")
        if (exifLine.isNotEmpty()) {
            val exifPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(109, 115, 128)
                textSize = (bottomPad * 0.118f).coerceIn(16f, 80f)
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                letterSpacing = 0.06f
                textAlign = Paint.Align.CENTER
            }
            val exifY = topPad + h + bottomPad * 0.72f
            canvas.drawText(exifLine, outW * 0.5f, exifY, exifPaint)
        }
        return out
    }

    // =========================================================================
    // Template 3: Dual Corner (Xiaomi Leica style — NO dark scrim)
    // =========================================================================
    private fun renderDualCorner(
        context: Context,
        source: Bitmap,
        info: WatermarkDisplayInfo,
        allowInPlace: Boolean = false
    ): Bitmap {
        val w = source.width
        val h = source.height
        val out = if (allowInPlace && source.isMutable) source else source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val shortEdge = min(w, h).toFloat()

        val marginX = shortEdge * 0.044f
        val marginBottom = shortEdge * 0.038f

        val mainTextSize = (shortEdge * 0.026f).coerceIn(20f, 116f)
        val subTextSize = (shortEdge * 0.020f).coerceIn(16f, 92f)
        val lineGap = mainTextSize * 0.48f

        val mainShadow = WatermarkRenderPolicy.exportShadowFor(WatermarkStyle.DUAL_CORNER, mainTextSize)
        val subShadow = WatermarkRenderPolicy.exportShadowFor(WatermarkStyle.DUAL_CORNER, subTextSize)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = mainTextSize
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.04f
            if (mainShadow != null) {
                setShadowLayer(mainShadow.blurRadius, mainShadow.offsetX, mainShadow.offsetY, Color.argb(mainShadow.alpha, 0, 0, 0))
            }
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(232, 255, 255, 255)
            textSize = subTextSize
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            letterSpacing = 0.04f
            if (subShadow != null) {
                setShadowLayer(subShadow.blurRadius, subShadow.offsetX, subShadow.offsetY, Color.argb(subShadow.alpha, 0, 0, 0))
            }
        }

        val subBaseline = h - marginBottom
        val mainCenterY = subBaseline - subTextSize - lineGap

        // Left line 1: Brand logo | Title (uppercase to match live Compose overlay)
        var cursorX = marginX
        val titleUpper = info.title.uppercase(Locale.US)
        val titleBounds = Rect()
        titlePaint.getTextBounds(titleUpper, 0, titleUpper.length, titleBounds)
        val capH = titleBounds.height().toFloat().coerceAtLeast(mainTextSize * 0.72f)

        val showBrand = WatermarkRenderPolicy.shouldShowBrandMark(info.brand, WatermarkStyle.DUAL_CORNER)
        val logoBmp = if (showBrand) loadBrandBitmap(context, info.brand) else null
        if (logoBmp != null) {
            try {
                val targetH = capH * 1.12f * info.brand.opticalScale
                val targetW = targetH * logoBmp.width / logoBmp.height.toFloat()
                drawBrandLogo(
                    canvas = canvas,
                    logo = logoBmp,
                    brand = info.brand,
                    left = cursorX,
                    centerY = mainCenterY,
                    targetH = targetH,
                    tintColor = Color.WHITE,
                    shadow = mainShadow
                )
                cursorX += targetW + mainTextSize * 0.42f
            } finally {
                if (!logoBmp.isRecycled) logoBmp.recycle()
            }

            if (WatermarkRenderPolicy.shouldShowBrandDivider(info.brand, WatermarkStyle.DUAL_CORNER)) {
                // Crisp thin vertical divider
                val divPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(175, 255, 255, 255)
                    strokeWidth = (mainTextSize * 0.06f).coerceAtLeast(1.5f)
                }
                val divHalf = capH * 0.56f
                canvas.drawLine(cursorX, mainCenterY - divHalf, cursorX, mainCenterY + divHalf, divPaint)
                cursorX += mainTextSize * 0.42f
            }
        }

        val titleBaseline = mainCenterY - (titleBounds.top + titleBounds.bottom) * 0.5f
        canvas.drawText(titleUpper, cursorX, titleBaseline, titlePaint)

        // Left line 2: EXIF params
        val exifText = info.compactExifParts.joinToString("  ")
        if (exifText.isNotEmpty()) {
            canvas.drawText(exifText, marginX, subBaseline, subPaint)
        }

        // Right corner: shooting timestamp
        val dateText = info.dateTimeText
        if (!dateText.isNullOrEmpty()) {
            val rightPaint = Paint(subPaint).apply { textAlign = Paint.Align.RIGHT }
            canvas.drawText(dateText, w - marginX, subBaseline, rightPaint)
        }

        return out
    }

    // =========================================================================
    // Template 4: Ambient Blur Frame (Gaussian-blurred frame + rounded photo + single-line caption)
    // =========================================================================
    private fun renderAmbientFrame(
        context: Context,
        source: Bitmap,
        info: WatermarkDisplayInfo
    ): Bitmap {
        val w = source.width
        val h = source.height
        val shortEdge = min(w, h).toFloat()

        val sidePad = (shortEdge * 0.088f).roundToInt()
        val topPad = (shortEdge * 0.088f).roundToInt()
        val bottomPad = (shortEdge * 0.145f).roundToInt()

        val outW = w + sidePad * 2
        val outH = h + topPad + bottomPad
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // 1. Blurred ambient backdrop with gentle saturation boost (draw small blurred bitmap stretched directly to avoid ~145MB peak copy)
        val blurredSmall = createFastBlurredBackdrop(source, outW, outH)
        try {
            val backdropPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                val satMatrix = ColorMatrix().apply { setSaturation(WatermarkRenderPolicy.AMBIENT_SATURATION_BOOST) }
                colorFilter = ColorMatrixColorFilter(satMatrix)
            }
            canvas.drawBitmap(
                blurredSmall,
                null,
                Rect(0, 0, outW, outH),
                backdropPaint
            )
        } finally {
            if (!blurredSmall.isRecycled) blurredSmall.recycle()
        }
        // Translucent vertical gradient scrim: airy around photo, gently deeper behind bottom caption
        val scrimPaint = Paint().apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                outH.toFloat(),
                intArrayOf(
                    Color.argb((WatermarkRenderPolicy.AMBIENT_SCRIM_TOP_ALPHA * 255f).roundToInt(), 11, 13, 18),
                    Color.argb((WatermarkRenderPolicy.AMBIENT_SCRIM_MID_ALPHA * 255f).roundToInt(), 11, 13, 18),
                    Color.argb((WatermarkRenderPolicy.AMBIENT_SCRIM_BOTTOM_ALPHA * 255f).roundToInt(), 11, 13, 18)
                ),
                floatArrayOf(0f, WatermarkRenderPolicy.AMBIENT_SCRIM_MID_STOP, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), scrimPaint)

        // 2. Rounded photo with soft elevation shadow + hairline frosted-glass highlight border
        val photoRect = RectF(
            sidePad.toFloat(),
            topPad.toFloat(),
            (sidePad + w).toFloat(),
            (topPad + h).toFloat()
        )
        val cornerRadius = shortEdge * 0.022f
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(115, 0, 0, 0)
            setShadowLayer(shortEdge * 0.032f, 0f, shortEdge * 0.014f, Color.argb(150, 0, 0, 0))
        }
        canvas.drawRoundRect(photoRect, cornerRadius, cornerRadius, shadowPaint)

        canvas.save()
        val clipPath = Path().apply { addRoundRect(photoRect, cornerRadius, cornerRadius, Path.Direction.CW) }
        canvas.clipPath(clipPath)
        canvas.drawBitmap(source, photoRect.left, photoRect.top, Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restore()

        val borderWidth = WatermarkRenderPolicy.ambientPhotoBorderWidthPx(shortEdge)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = borderWidth
            color = Color.argb((WatermarkRenderPolicy.AMBIENT_PHOTO_BORDER_ALPHA * 255f).roundToInt(), 255, 255, 255)
        }
        val borderRect = RectF(photoRect).apply { inset(borderWidth * 0.5f, borderWidth * 0.5f) }
        canvas.drawRoundRect(borderRect, cornerRadius, cornerRadius, borderPaint)

        // 3. Single-line centered bottom caption: [Brand Logo] [Title]  [EXIF]
        val captionCenterY = topPad + h + bottomPad * 0.52f
        var titleSize = (bottomPad * 0.24f).coerceIn(22f, 118f)
        var exifSize = titleSize * 0.86f
        val maxCaptionW = outW * 0.88f

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.04f
        }
        val exifPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(218, 255, 255, 255)
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            letterSpacing = 0.04f
        }

        val exifStr = info.compactExifParts.joinToString("  ")
        val showBrand = WatermarkRenderPolicy.shouldShowBrandMark(info.brand, WatermarkStyle.AMBIENT_FRAME)
        val logoBmp = if (showBrand) loadBrandBitmap(context, info.brand) else null
        try {
            // Auto-fit single line so it never wraps or overflows
            var logoH = 0f
            var logoW = 0f
            var gap1 = 0f
            var gap2 = 0f
            var totalW = 0f
            val titleBounds = Rect()

            repeat(4) {
                titlePaint.textSize = titleSize
                exifPaint.textSize = exifSize
                titlePaint.getTextBounds(info.title, 0, info.title.length, titleBounds)
                val capH = titleBounds.height().toFloat().coerceAtLeast(titleSize * 0.72f)
                logoH = capH * 1.12f * info.brand.opticalScale
                logoW = if (logoBmp != null) logoH * logoBmp.width / logoBmp.height.toFloat() else 0f
                gap1 = if (logoBmp != null) titleSize * 0.48f else 0f
                gap2 = if (exifStr.isNotEmpty()) titleSize * 0.78f else 0f
                totalW = logoW + gap1 + titlePaint.measureText(info.title) + gap2 + exifPaint.measureText(exifStr)
                if (totalW > maxCaptionW && totalW > 0f) {
                    val shrink = maxCaptionW / totalW * 0.96f
                    titleSize *= shrink
                    exifSize *= shrink
                }
            }

            // Apply unified light ambient shadow after final auto-fit text sizes are settled
            val titleShadow = WatermarkRenderPolicy.exportShadowFor(WatermarkStyle.AMBIENT_FRAME, titleSize)
            val exifShadow = WatermarkRenderPolicy.exportShadowFor(WatermarkStyle.AMBIENT_FRAME, exifSize)
            if (titleShadow != null) {
                titlePaint.setShadowLayer(
                    titleShadow.blurRadius,
                    titleShadow.offsetX,
                    titleShadow.offsetY,
                    Color.argb(titleShadow.alpha, 0, 0, 0)
                )
            }
            if (exifShadow != null) {
                exifPaint.setShadowLayer(
                    exifShadow.blurRadius,
                    exifShadow.offsetX,
                    exifShadow.offsetY,
                    Color.argb(exifShadow.alpha, 0, 0, 0)
                )
            }

            var cursorX = (outW - totalW) * 0.5f
            if (logoBmp != null) {
                drawBrandLogo(
                    canvas = canvas,
                    logo = logoBmp,
                    brand = info.brand,
                    left = cursorX,
                    centerY = captionCenterY,
                    targetH = logoH,
                    tintColor = Color.WHITE,
                    shadow = titleShadow
                )
                cursorX += logoW + gap1
            }

            val titleBaseline = captionCenterY - (titleBounds.top + titleBounds.bottom) * 0.5f
            canvas.drawText(info.title, cursorX, titleBaseline, titlePaint)
            cursorX += titlePaint.measureText(info.title) + gap2

            if (exifStr.isNotEmpty()) {
                val exifBounds = Rect()
                exifPaint.getTextBounds(exifStr, 0, exifStr.length, exifBounds)
                val exifBaseline = captionCenterY - (exifBounds.top + exifBounds.bottom) * 0.5f
                canvas.drawText(exifStr, cursorX, exifBaseline, exifPaint)
            }
        } finally {
            if (logoBmp != null && !logoBmp.isRecycled) logoBmp.recycle()
        }

        return out
    }

    private fun loadBrandBitmap(context: Context, brand: LookBrand): Bitmap? {
        val resId = brand.logoDrawableResOrNull() ?: return null
        return runCatching {
            BitmapFactory.decodeResource(context.resources, resId)
        }.getOrNull()
    }

    private fun drawBrandLogo(
        canvas: Canvas,
        logo: Bitmap,
        brand: LookBrand,
        left: Float,
        centerY: Float,
        targetH: Float,
        tintColor: Int,
        shadow: WatermarkExportShadowParams?
    ) {
        val targetW = targetH * logo.width / logo.height.toFloat()
        val dst = RectF(left, centerY - targetH * 0.5f, left + targetW, centerY + targetH * 0.5f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (!brand.hasFixedColors) {
            paint.colorFilter = PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_IN)
        }
        if (shadow != null && shadow.blurRadius > 0f && shadow.alpha > 0) {
            // Soft Gaussian contour shadow via extractAlpha + BlurMaskFilter (works for both monochrome and fixed-color logos with automatic outer padding)
            val scaledW = targetW.roundToInt().coerceAtLeast(1)
            val scaledH = targetH.roundToInt().coerceAtLeast(1)
            val scaledLogo = Bitmap.createScaledBitmap(logo, scaledW, scaledH, true)
            var shadowAlphaBmp: Bitmap? = null
            try {
                val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    maskFilter = BlurMaskFilter(shadow.blurRadius, BlurMaskFilter.Blur.NORMAL)
                }
                val offsetXY = IntArray(2)
                shadowAlphaBmp = scaledLogo.extractAlpha(blurPaint, offsetXY)
                val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    color = Color.argb(shadow.alpha, 0, 0, 0)
                }
                canvas.drawBitmap(
                    shadowAlphaBmp,
                    dst.left + offsetXY[0] + shadow.offsetX,
                    dst.top + offsetXY[1] + shadow.offsetY,
                    shadowPaint
                )
            } finally {
                if (shadowAlphaBmp != null && !shadowAlphaBmp.isRecycled) shadowAlphaBmp.recycle()
                if (scaledLogo !== logo && !scaledLogo.isRecycled) scaledLogo.recycle()
            }
        }
        canvas.drawBitmap(logo, null, dst, paint)
    }

    /**
     * Fast multi-pass downscaled box blur for ambient frame backdrop (smooth, OOM-safe, works API 29+).
     */
    private fun createFastBlurredBackdrop(source: Bitmap, outW: Int, outH: Int): Bitmap {
        val smallW = 72
        val smallH = (72f * outH / outW.toFloat()).roundToInt().coerceIn(48, 128)
        val small = Bitmap.createScaledBitmap(source, smallW, smallH, true)
        val pixels = IntArray(smallW * smallH)
        try {
            small.getPixels(pixels, 0, smallW, 0, 0, smallW, smallH)
        } finally {
            if (small !== source && !small.isRecycled) small.recycle()
        }
        val temp = IntArray(pixels.size)

        // 3 passes of box blur approximates a silky Gaussian blur
        val radius = 6
        repeat(3) {
            boxBlurHorizontal(pixels, temp, smallW, smallH, radius)
            boxBlurVertical(temp, pixels, smallW, smallH, radius)
        }
        val blurredSmall = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888)
        blurredSmall.setPixels(pixels, 0, smallW, 0, 0, smallW, smallH)
        return blurredSmall
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = src[row + i.coerceIn(0, w - 1)]
                sr += (p ushr 16) and 0xFF
                sg += (p ushr 8) and 0xFF
                sb += p and 0xFF
            }
            for (x in 0 until w) {
                dst[row + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = src[row + (x + r + 1).coerceIn(0, w - 1)]
                val rem = src[row + (x - r).coerceIn(0, w - 1)]
                sr += ((add ushr 16) and 0xFF) - ((rem ushr 16) and 0xFF)
                sg += ((add ushr 8) and 0xFF) - ((rem ushr 8) and 0xFF)
                sb += (add and 0xFF) - (rem and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        for (x in 0 until w) {
            var sr = 0; var sg = 0; var sb = 0
            for (i in -r..r) {
                val p = src[i.coerceIn(0, h - 1) * w + x]
                sr += (p ushr 16) and 0xFF
                sg += (p ushr 8) and 0xFF
                sb += p and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val add = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                val rem = src[(y - r).coerceIn(0, h - 1) * w + x]
                sr += ((add ushr 16) and 0xFF) - ((rem ushr 16) and 0xFF)
                sg += ((add ushr 8) and 0xFF) - ((rem ushr 8) and 0xFF)
                sb += (add and 0xFF) - (rem and 0xFF)
            }
        }
    }
}
