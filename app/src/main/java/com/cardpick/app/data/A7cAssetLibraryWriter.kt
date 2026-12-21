package com.cardpick.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.cardpick.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

enum class AssetLibraryWriteChannel {
    SAF_TREE,
    DIRECT_FILE,
    MEDIA_STORE
}

data class AssetLibraryWriteResult(
    val fileName: String,
    val displayPath: String,
    val channel: AssetLibraryWriteChannel,
    val overwritten: Boolean,
    val byteCount: Int
)

/**
 * Zero-redline writer for saving converted shutter sound `.bin` files into the phone's
 * local asset library (`SOUNDS/`) without modifying [A7cAssetLibraryStore].
 *
 * Three-path strategy:
 * 1. If the user has bound a SAF tree (`store.getBoundTreeUri() != null`), resolves/creates
 *    `SOUNDS/` under it and writes or overwrites `<fileName>`.
 * 2. Else if `Documents/CardPick/SOUNDS/` is directly writable, performs an atomic temp-file swap.
 * 3. Else under Android 10+ Scoped Storage, writes via `MediaStore.Files` to
 *    `Documents/CardPick/SOUNDS/`.
 */
class A7cAssetLibraryWriter(
    private val context: Context,
    private val store: A7cAssetLibraryStore
) {

    companion object {
        const val MEDIA_STORE_RELATIVE_PATH =
            "Documents/${A7cAssetLibraryStore.DEFAULT_ROOT_FOLDER}/${A7cPluginProtocol.SOUNDS_DIR}/"
        private const val BIN_MIME_TYPE = "application/octet-stream"

        /**
         * Pure-Kotlin validation shared by JVM tests and runtime writer entry points.
         */
        fun validateSoundBinPayload(rawFileName: String, binBytes: ByteArray): Result<String> {
            val normalized = A7cShutterSoundCodec.validateAndNormalizeSoundFileName(rawFileName)
                .getOrElse { return Result.failure(it) }
            A7cPluginProtocol.validateBinContentForDir(
                targetDirName = A7cPluginProtocol.SOUNDS_DIR,
                bytes = binBytes,
                fileName = normalized
            ).onFailure { return Result.failure(it) }
            return Result.success(normalized)
        }

        /**
         * Writes [bytes] into `[targetDir]/[fileName]` via a hidden temp file + `fsync` + rename,
         * backing up and rolling back any existing case-insensitive target if swap fails.
         * Returns `true` if an existing file was overwritten.
         */
        fun writeFileAtomically(
            targetDir: File,
            fileName: String,
            bytes: ByteArray
        ): Boolean {
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                throw IOException("Failed to create directory: ${targetDir.absolutePath}")
            }
            val stamp = System.nanoTime()
            val tmpFile = File(targetDir, ".${fileName}.${stamp}.tmp")
            val bakFile = File(targetDir, ".${fileName}.${stamp}.bak")
            val targetFile = File(targetDir, fileName)

            val existing = targetDir.listFiles().orEmpty().firstOrNull {
                it.isFile && it.name.equals(fileName, ignoreCase = true)
            }
            val existingOrig = existing?.let { File(targetDir, it.name) }
            var backedUp = false

            try {
                FileOutputStream(tmpFile).use { fos ->
                    fos.write(bytes)
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }

                if (existingOrig != null && existingOrig.exists()) {
                    if (bakFile.exists()) bakFile.delete()
                    if (!existingOrig.renameTo(bakFile)) {
                        throw IOException("Failed to stage existing file for overwrite: ${existingOrig.name}")
                    }
                    backedUp = true
                }

                if (!tmpFile.renameTo(targetFile)) {
                    throw IOException("Failed to commit temp file to $fileName")
                }

                if (backedUp && bakFile.exists()) {
                    runCatching { bakFile.delete() }
                }
                return existingOrig != null
            } catch (t: Throwable) {
                runCatching { tmpFile.delete() }
                if (backedUp && bakFile.exists() && existingOrig != null && !existingOrig.exists()) {
                    runCatching { bakFile.renameTo(existingOrig) }
                }
                throw t
            }
        }
    }

    suspend fun writeSoundBin(
        rawFileName: String,
        binBytes: ByteArray
    ): Result<AssetLibraryWriteResult> = withContext(Dispatchers.IO) {
        val fileName = validateSoundBinPayload(rawFileName, binBytes)
            .getOrElse { return@withContext Result.failure(it) }

        // Path 1: User-bound SAF tree takes priority
        val safUri = store.getBoundTreeUri()
        if (safUri != null) {
            return@withContext writeViaSafTree(safUri, fileName, binBytes)
        }

        // Path 2: Direct atomic write to Documents/CardPick/SOUNDS/
        val directResult = runCatching {
            val soundsDir = File(store.resolveDefaultRootDir(), A7cPluginProtocol.SOUNDS_DIR)
            if (!soundsDir.exists()) soundsDir.mkdirs()
            if (!soundsDir.exists() || !soundsDir.isDirectory || !soundsDir.canWrite()) {
                return@runCatching null
            }
            val overwritten = writeFileAtomically(soundsDir, fileName, binBytes)
            AssetLibraryWriteResult(
                fileName = fileName,
                displayPath = MEDIA_STORE_RELATIVE_PATH,
                channel = AssetLibraryWriteChannel.DIRECT_FILE,
                overwritten = overwritten,
                byteCount = binBytes.size
            )
        }.getOrNull()

        if (directResult != null) {
            return@withContext Result.success(directResult)
        }

        // Path 3: Android 10+ Scoped Storage MediaStore.Files
        writeViaMediaStore(fileName, binBytes)
    }

    private fun writeViaSafTree(
        safUri: Uri,
        fileName: String,
        binBytes: ByteArray
    ): Result<AssetLibraryWriteResult> {
        val hasWritePerm = context.contentResolver.persistedUriPermissions.any {
            it.uri == safUri && it.isWritePermission
        }
        val rootDoc = DocumentFile.fromTreeUri(context, safUri)
        if (!hasWritePerm || rootDoc == null || !rootDoc.exists() || !rootDoc.canWrite()) {
            return Result.failure(
                IOException(
                    AppStrings.get(
                        R.string.sound_studio_lib_err_saf_readonly,
                        "Bound library folder is read-only. Re-bind it with write permission."
                    )
                )
            )
        }

        val rootName = rootDoc.name.orEmpty().ifBlank {
            AppStrings.get(R.string.plugin_btn_library, "Library")
        }
        val targetDoc = if (rootName.equals(A7cPluginProtocol.SOUNDS_DIR, ignoreCase = true)) {
            rootDoc
        } else {
            rootDoc.listFiles().firstOrNull {
                it.isDirectory && it.name.equals(A7cPluginProtocol.SOUNDS_DIR, ignoreCase = true)
            } ?: runCatching { rootDoc.createDirectory(A7cPluginProtocol.SOUNDS_DIR) }.getOrNull()
        } ?: return Result.failure(
            IOException(
                AppStrings.get(
                    R.string.sound_studio_lib_err_saf_write,
                    "Failed to write to the bound library folder."
                )
            )
        )

        val displayPath = if (targetDoc == rootDoc) {
            "$rootName/"
        } else {
            "$rootName/${targetDoc.name ?: A7cPluginProtocol.SOUNDS_DIR}/"
        }

        val existing = targetDoc.listFiles().firstOrNull {
            it.isFile && it.name.equals(fileName, ignoreCase = true)
        }

        return try {
            val overwritten = existing != null
            if (existing != null) {
                val wroteInPlace = runCatching {
                    val out = context.contentResolver.openOutputStream(existing.uri, "wt")
                        ?: throw IOException("openOutputStream returned null")
                    out.use {
                        it.write(binBytes)
                        it.flush()
                    }
                }.isSuccess
                if (!wroteInPlace) {
                    if (!existing.delete()) {
                        throw IOException("Failed to replace existing file $fileName")
                    }
                    val created = targetDoc.createFile(BIN_MIME_TYPE, fileName)
                        ?: throw IOException("Failed to recreate $fileName")
                    val out = context.contentResolver.openOutputStream(created.uri, "wt")
                        ?: context.contentResolver.openOutputStream(created.uri)
                        ?: throw IOException("openOutputStream returned null")
                    out.use {
                        it.write(binBytes)
                        it.flush()
                    }
                }
            } else {
                val created = targetDoc.createFile(BIN_MIME_TYPE, fileName)
                    ?: throw IOException("Failed to create $fileName")
                val out = context.contentResolver.openOutputStream(created.uri, "wt")
                    ?: context.contentResolver.openOutputStream(created.uri)
                    ?: throw IOException("openOutputStream returned null")
                out.use {
                    it.write(binBytes)
                    it.flush()
                }
            }

            Result.success(
                AssetLibraryWriteResult(
                    fileName = fileName,
                    displayPath = displayPath,
                    channel = AssetLibraryWriteChannel.SAF_TREE,
                    overwritten = overwritten,
                    byteCount = binBytes.size
                )
            )
        } catch (t: Throwable) {
            Result.failure(
                IOException(
                    AppStrings.get(
                        R.string.sound_studio_lib_err_saf_write,
                        "Failed to write to the bound library folder."
                    ),
                    t
                )
            )
        }
    }

    private fun writeViaMediaStore(
        fileName: String,
        binBytes: ByteArray
    ): Result<AssetLibraryWriteResult> {
        val resolver = context.contentResolver
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val relPathWithSlash = "${Environment.DIRECTORY_DOCUMENTS}/${A7cAssetLibraryStore.DEFAULT_ROOT_FOLDER}/${A7cPluginProtocol.SOUNDS_DIR}/"
        val relPathNoSlash = relPathWithSlash.trimEnd('/')

        var existingUri: Uri? = null
        runCatching {
            val projection = arrayOf(MediaStore.MediaColumns._ID)
            val selection = "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                "(${MediaStore.MediaColumns.RELATIVE_PATH} = ? OR ${MediaStore.MediaColumns.RELATIVE_PATH} = ?)"
            val args = arrayOf(fileName, relPathWithSlash, relPathNoSlash)
            resolver.query(collection, projection, selection, args, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(0)
                    existingUri = ContentUris.withAppendedId(collection, id)
                }
            }
        }

        val targetExisting = existingUri
        if (targetExisting != null) {
            return try {
                val out = resolver.openOutputStream(targetExisting, "wt")
                    ?: throw IOException("openOutputStream returned null")
                out.use {
                    it.write(binBytes)
                    it.flush()
                }
                Result.success(
                    AssetLibraryWriteResult(
                        fileName = fileName,
                        displayPath = MEDIA_STORE_RELATIVE_PATH,
                        channel = AssetLibraryWriteChannel.MEDIA_STORE,
                        overwritten = true,
                        byteCount = binBytes.size
                    )
                )
            } catch (se: SecurityException) {
                Result.failure(
                    IOException(
                        AppStrings.get(
                            R.string.sound_studio_lib_err_scoped_denied,
                            "Cannot overwrite this file under Scoped Storage. Please bind the library folder in Library settings."
                        ),
                        se
                    )
                )
            } catch (t: Throwable) {
                Result.failure(
                    IOException(
                        AppStrings.get(
                            R.string.sound_studio_lib_err_io,
                            "Failed to save sound file: %1\$s",
                            t.message ?: t.javaClass.simpleName
                        ),
                        t
                    )
                )
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, BIN_MIME_TYPE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPathWithSlash)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        var insertedUri: Uri? = null
        return try {
            insertedUri = resolver.insert(collection, values)
                ?: throw IOException("MediaStore insert returned null")
            val out = resolver.openOutputStream(insertedUri, "wt")
                ?: resolver.openOutputStream(insertedUri)
                ?: throw IOException("openOutputStream returned null")
            out.use {
                it.write(binBytes)
                it.flush()
            }
            val doneValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(insertedUri, doneValues, null, null)
            Result.success(
                AssetLibraryWriteResult(
                    fileName = fileName,
                    displayPath = MEDIA_STORE_RELATIVE_PATH,
                    channel = AssetLibraryWriteChannel.MEDIA_STORE,
                    overwritten = false,
                    byteCount = binBytes.size
                )
            )
        } catch (se: SecurityException) {
            if (insertedUri != null) runCatching { resolver.delete(insertedUri, null, null) }
            Result.failure(
                IOException(
                    AppStrings.get(
                        R.string.sound_studio_lib_err_scoped_denied,
                        "Cannot overwrite this file under Scoped Storage. Please bind the library folder in Library settings."
                    ),
                    se
                )
            )
        } catch (t: Throwable) {
            if (insertedUri != null) runCatching { resolver.delete(insertedUri, null, null) }
            Result.failure(
                IOException(
                    AppStrings.get(
                        R.string.sound_studio_lib_err_io,
                        "Failed to save sound file: %1\$s",
                        t.message ?: t.javaClass.simpleName
                    ),
                    t
                )
            )
        }
    }
}
