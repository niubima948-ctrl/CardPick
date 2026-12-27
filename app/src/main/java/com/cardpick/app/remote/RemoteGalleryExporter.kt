package com.cardpick.app.remote

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Metadata describing a JPEG file atomically exported to the device gallery.
 */
data class RemoteExportResult(
    val displayName: String,
    val bytesWritten: Long,
    val relativePath: String,
    val uriString: String? = null,
)

/**
 * Abstraction over gallery export so [RemoteTransferViewModel] can be unit-tested on pure JVM.
 */
interface RemotePhotoExporter {
    suspend fun exportJpeg(
        fileName: String,
        expectedSizeBytes: Long,
        writer: suspend (writeChunk: (buffer: ByteArray, offset: Int, length: Int) -> Unit) -> Unit,
    ): RemoteExportResult

    /**
     * Decodes and downsamples a previously exported gallery JPEG at [uriString] into an
     * EXIF-oriented JPEG byte array bounded by [maxLongEdgePx], or returns `null` if
     * decoding fails or the underlying media entry is no longer accessible.
     */
    suspend fun decodeExportedPreview(
        uriString: String,
        maxLongEdgePx: Int = RemoteGalleryExporter.DEFAULT_PREVIEW_MAX_LONG_EDGE_PX,
    ): ByteArray? = null
}

/**
 * Atomically exports streamed JPEG bytes into `Pictures/相机导入` via `MediaStore.Images.Media`
 * using `IS_PENDING=1 -> stream write -> verify -> IS_PENDING=0`, deleting the pending row on
 * any error or cancellation.
 */
class RemoteGalleryExporter(
    private val context: Context,
) : RemotePhotoExporter {

    override suspend fun exportJpeg(
        fileName: String,
        expectedSizeBytes: Long,
        writer: suspend (writeChunk: (buffer: ByteArray, offset: Int, length: Int) -> Unit) -> Unit,
    ): RemoteExportResult = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val safeName = sanitizeJpegFileName(fileName)
        val relativePath = "${Environment.DIRECTORY_PICTURES}/$ALBUM_SUBDIR"

        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val destUri: Uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法在相册中创建媒体条目：$safeName")

        var finalized = false
        try {
            var bytesWritten = 0L
            var soi0 = -1
            var soi1 = -1

            val outputStream = resolver.openOutputStream(destUri)
                ?: throw IOException("无法打开相册输出流：$safeName")

            outputStream.use { output ->
                writer { buffer, offset, length ->
                    if (length <= 0) return@writer
                    if (soi0 < 0) {
                        soi0 = buffer[offset].toInt() and 0xFF
                        if (length >= 2) {
                            soi1 = buffer[offset + 1].toInt() and 0xFF
                        }
                    } else if (soi1 < 0) {
                        soi1 = buffer[offset].toInt() and 0xFF
                    }
                    output.write(buffer, offset, length)
                    bytesWritten += length.toLong()
                }
                output.flush()
            }

            if (bytesWritten <= 0L) {
                throw IOException("导出的 JPEG 数据为空：$safeName")
            }
            if (expectedSizeBytes > 0L && bytesWritten != expectedSizeBytes) {
                throw IOException("导出的文件大小不一致：预期 $expectedSizeBytes 字节，实际 $bytesWritten 字节")
            }
            if (bytesWritten < 2L || soi0 != 0xFF || soi1 != 0xD8) {
                throw IOException("导出的文件不是有效的 JPEG（缺少 SOI 标记）：$safeName")
            }

            val finalizeValues = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            val updated = resolver.update(destUri, finalizeValues, null, null)
            if (updated <= 0) {
                throw IOException("无法提交相册条目：$safeName")
            }
            finalized = true

            RemoteExportResult(
                displayName = safeName,
                bytesWritten = bytesWritten,
                relativePath = relativePath,
                uriString = destUri.toString(),
            )
        } catch (ce: CancellationException) {
            if (!finalized) {
                withContext(NonCancellable) {
                    runCatching { resolver.delete(destUri, null, null) }
                }
            }
            throw ce
        } catch (t: Throwable) {
            if (!finalized) {
                withContext(NonCancellable) {
                    runCatching { resolver.delete(destUri, null, null) }
                }
            }
            throw t
        }
    }

    override suspend fun decodeExportedPreview(
        uriString: String,
        maxLongEdgePx: Int,
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (uriString.isBlank() || maxLongEdgePx <= 0) return@withContext null
        var decoded: Bitmap? = null
        var transformed: Bitmap? = null
        try {
            val resolver = context.contentResolver
            val uri = Uri.parse(uriString)

            val orientation = runCatching {
                resolver.openInputStream(uri)?.use { stream ->
                    ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            val boundsStreamOpened = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
                true
            } ?: false

            if (!boundsStreamOpened || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                RemoteLog.d(
                    "Exported preview bounds decode failed: opened=$boundsStreamOpened " +
                        "w=${bounds.outWidth} h=${bounds.outHeight}",
                )
                return@withContext null
            }

            val sampleSize = calculateDownsampleInSampleSize(
                width = bounds.outWidth,
                height = bounds.outHeight,
                maxLongEdgePx = maxLongEdgePx,
            )
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext null

            val srcW = decoded.width
            val srcH = decoded.height
            if (srcW <= 0 || srcH <= 0) return@withContext null

            val longEdge = maxOf(srcW, srcH)
            val scale = if (longEdge > maxLongEdgePx) {
                maxLongEdgePx.toFloat() / longEdge.toFloat()
            } else {
                1f
            }
            val matrix = buildExifAndScaleMatrix(orientation, scale)
            val outputBitmap = if (!matrix.isIdentity) {
                transformed = Bitmap.createBitmap(decoded, 0, 0, srcW, srcH, matrix, true)
                transformed
            } else {
                decoded
            }

            val out = ByteArrayOutputStream(DEFAULT_PREVIEW_INITIAL_BUFFER_BYTES)
            val ok = outputBitmap.compress(
                Bitmap.CompressFormat.JPEG,
                DEFAULT_PREVIEW_JPEG_QUALITY,
                out,
            )
            if (!ok || out.size() <= 0) {
                null
            } else {
                val resultBytes = out.toByteArray()
                RemoteLog.d(
                    "Exported HD preview ready: ${bounds.outWidth}x${bounds.outHeight} -> " +
                        "${outputBitmap.width}x${outputBitmap.height}, ${resultBytes.size}B, exif=$orientation",
                )
                resultBytes
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            RemoteLog.d("Exported preview downsample skipped: ${t.message ?: t::class.java.simpleName}")
            null
        } finally {
            if (transformed != null && transformed !== decoded && !transformed.isRecycled) {
                transformed.recycle()
            }
            if (decoded != null && !decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    private fun buildExifAndScaleMatrix(orientation: Int, scale: Float): Matrix {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> {
                matrix.postRotate(180f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(-90f)
        }
        if (scale < 0.999f) {
            matrix.postScale(scale, scale)
        }
        return matrix
    }

    companion object {
        /** Matches `PhotoRepository.ALBUM_SUBDIR` so remote exports land in the same album. */
        const val ALBUM_SUBDIR: String = "相机导入"

        /** Relative `MediaStore` path matching `Pictures/相机导入`. */
        const val ALBUM_RELATIVE_PATH: String = "Pictures/$ALBUM_SUBDIR"

        /** Max long-edge dimension (px) for locally backfilled HD preview bytes. */
        const val DEFAULT_PREVIEW_MAX_LONG_EDGE_PX: Int = 2_560

        /** JPEG compression quality (0..100) for locally backfilled HD preview bytes. */
        const val DEFAULT_PREVIEW_JPEG_QUALITY: Int = 88

        private const val DEFAULT_PREVIEW_INITIAL_BUFFER_BYTES: Int = 256 * 1024

        private val ILLEGAL_FILE_NAME_CHARS = Regex("[\\\\/:*?\"<>|\\x00-\\x1F]")

        /**
         * Computes the largest power-of-2 `BitmapFactory.Options.inSampleSize` keeping the
         * decoded long edge at or above [maxLongEdgePx] so subsequent scaling remains sharp.
         */
        internal fun calculateDownsampleInSampleSize(
            width: Int,
            height: Int,
            maxLongEdgePx: Int,
        ): Int {
            if (width <= 0 || height <= 0 || maxLongEdgePx <= 0) return 1
            val longEdge = maxOf(width, height)
            var inSampleSize = 1
            while (longEdge / (inSampleSize * 2) >= maxLongEdgePx) {
                inSampleSize *= 2
            }
            return inSampleSize
        }

        /**
         * Normalizes a camera path or filename into a safe `.JPG`/`.JPEG` display name.
         */
        fun sanitizeJpegFileName(
            rawName: String,
            fallbackTimestampMs: Long = System.currentTimeMillis(),
        ): String {
            val baseName = rawName
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .trim()
                .replace(ILLEGAL_FILE_NAME_CHARS, "_")
                .trim('.', ' ')

            if (baseName.isBlank()) {
                return "IMG_${fallbackTimestampMs}.JPG"
            }

            val lower = baseName.lowercase()
            return if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
                baseName
            } else {
                "$baseName.JPG"
            }
        }
    }
}
