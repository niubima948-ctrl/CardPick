package com.cardpick.app.remote

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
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

    companion object {
        /** Matches `PhotoRepository.ALBUM_SUBDIR` so remote exports land in the same album. */
        const val ALBUM_SUBDIR: String = "相机导入"

        /** Relative `MediaStore` path matching `Pictures/相机导入`. */
        const val ALBUM_RELATIVE_PATH: String = "Pictures/$ALBUM_SUBDIR"

        private val ILLEGAL_FILE_NAME_CHARS = Regex("[\\\\/:*?\"<>|\\x00-\\x1F]")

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
