package com.cardpick.app.data

import android.content.Context
import com.cardpick.app.R
import android.net.Uri
import android.os.Environment
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

data class AssetLibraryItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val filePath: String? = null,
    val contentUri: Uri? = null,
    val isFormatValid: Boolean = true,
    val formatNote: String = ""
)

data class AssetLibraryScanResult(
    val targetDirName: String,
    val isBound: Boolean,
    val isUsingCustomSaf: Boolean,
    val displayPath: String,
    val items: List<AssetLibraryItem> = emptyList(),
    val statusHint: String = ""
)

/**
 * Manages the phone-side local asset library for Sony α7C `ZVC/` LUT packs and `SOUNDS/` shutter sounds.
 *
 * Dual-path design:
 * 1. If the user explicitly bound a SAF tree via `OpenDocumentTree`, uses that persisted tree
 *    (auto-resolving `ZVC/` or `SOUNDS/` subdirectories, or falling back to a flat `.bin` directory).
 * 2. Otherwise, when All Files Access (`MANAGE_EXTERNAL_STORAGE`) is granted, automatically creates
 *    and scans `/storage/emulated/0/Documents/CardPick/ZVC` and `.../SOUNDS` out-of-the-box.
 */
class A7cAssetLibraryStore(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS_NAME = "cardpick_a7c_asset_library"
        private const val KEY_LIBRARY_TREE_URI = "asset_library_tree_uri"
        const val DEFAULT_ROOT_FOLDER = "CardPick"

        internal fun readBoundedFileBytes(
            file: File,
            displayName: String = file.name,
            maxBytes: Int = A7cPluginProtocol.MAX_ZVC_BYTES
        ): ByteArray {
            if (file.length() > maxBytes.toLong()) {
                throw IOException("素材文件过大（超过 ${maxBytes / 1024} KiB 上限）：$displayName")
            }
            return file.inputStream().use { readBoundedStreamBytes(it, displayName, maxBytes) }
        }

        internal fun readBoundedStreamBytes(
            input: InputStream,
            displayName: String,
            maxBytes: Int = A7cPluginProtocol.MAX_ZVC_BYTES
        ): ByteArray {
            return try {
                A7cPluginUpdater.readBoundedBytes(input, maxBytes)
            } catch (e: A7cPluginUpdater.PayloadTooLargeException) {
                throw IOException("素材文件过大（超过 ${maxBytes / 1024} KiB 上限）：$displayName", e)
            } catch (e: IOException) {
                throw IOException("读取素材文件失败（$displayName）：${e.message ?: "I/O 错误"}", e)
            }
        }
    }

    fun getBoundTreeUri(): Uri? {
        val raw = prefs.getString(KEY_LIBRARY_TREE_URI, null) ?: return null
        val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
        val hasPerm = context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
        return if (hasPerm) uri else null
    }

    fun saveBoundTreeUri(uri: Uri) {
        prefs.edit().putString(KEY_LIBRARY_TREE_URI, uri.toString()).apply()
    }

    fun clearBoundTreeUri() {
        prefs.edit().remove(KEY_LIBRARY_TREE_URI).apply()
    }

    fun resolveDefaultRootDir(): File {
        val docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        return File(docsDir, DEFAULT_ROOT_FOLDER)
    }

    suspend fun scanCategory(
        targetDirName: String,
        hasAllFilesAccess: Boolean
    ): AssetLibraryScanResult = withContext(Dispatchers.IO) {
        val normalizedDir = if (targetDirName.equals(A7cPluginProtocol.ZVC_DIR, ignoreCase = true)) {
            A7cPluginProtocol.ZVC_DIR
        } else {
            A7cPluginProtocol.SOUNDS_DIR
        }

        // 1. User-bound SAF tree takes priority if present
        val safUri = getBoundTreeUri()
        if (safUri != null) {
            val rootDoc = DocumentFile.fromTreeUri(context, safUri)
            if (rootDoc != null && rootDoc.exists() && rootDoc.canRead()) {
                return@withContext scanSafLibrary(rootDoc, normalizedDir)
            }
        }

        // 2. Out-of-the-box public Documents/CardPick/{ZVC,SOUNDS} when All Files Access is granted
        if (hasAllFilesAccess) {
            return@withContext scanDirectDocumentsLibrary(normalizedDir)
        }

        // 3. Not bound yet and no All Files Access
        AssetLibraryScanResult(
            targetDirName = normalizedDir,
            isBound = false,
            isUsingCustomSaf = false,
            displayPath = "Documents/CardPick/$normalizedDir/",
            items = emptyList(),
            statusHint = AppStrings.get(R.string.asset_lib_hint_bind, "请选择或绑定手机本地素材目录（推荐 Documents/CardPick/），即可多选批量写入 SD 卡")
        )
    }

    suspend fun readItemsBytes(items: List<AssetLibraryItem>): Result<List<Pair<String, ByteArray>>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val out = ArrayList<Pair<String, ByteArray>>(items.size)
                for (item in items) {
                    val bytes = when {
                        item.filePath != null -> {
                            val f = File(item.filePath)
                            if (!f.isFile || !f.canRead()) {
                                throw IOException("无法读取素材文件：${item.name}")
                            }
                            readBoundedFileBytes(f, item.name)
                        }
                        item.contentUri != null -> {
                            val input = context.contentResolver.openInputStream(item.contentUri)
                                ?: throw IOException("无法打开素材文件：${item.name}")
                            input.use { readBoundedStreamBytes(it, item.name) }
                        }
                        else -> throw IOException("无效的素材路径：${item.name}")
                    }
                    out.add(item.name to bytes)
                }
                out
            }
        }

    private fun scanDirectDocumentsLibrary(normalizedDir: String): AssetLibraryScanResult {
        val rootDir = resolveDefaultRootDir()
        val zvcDir = File(rootDir, A7cPluginProtocol.ZVC_DIR)
        val soundsDir = File(rootDir, A7cPluginProtocol.SOUNDS_DIR)
        runCatching {
            if (!rootDir.exists()) rootDir.mkdirs()
            if (!zvcDir.exists()) zvcDir.mkdirs()
            if (!soundsDir.exists()) soundsDir.mkdirs()
        }
        val targetDir = if (normalizedDir == A7cPluginProtocol.ZVC_DIR) zvcDir else soundsDir
        val files = targetDir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && it.name.lowercase().endsWith(".bin") }
            .sortedBy { it.name.lowercase() }

        val items = files.map { f ->
            val validation = validateFileQuick(normalizedDir, f.length()) {
                readHeader8FromFile(f)
            }
            AssetLibraryItem(
                id = "file:${f.absolutePath}",
                name = f.name,
                sizeBytes = f.length().coerceAtLeast(0L),
                lastModifiedMillis = f.lastModified(),
                filePath = f.absolutePath,
                isFormatValid = validation.first,
                formatNote = validation.second
            )
        }
        return AssetLibraryScanResult(
            targetDirName = normalizedDir,
            isBound = true,
            isUsingCustomSaf = false,
            displayPath = "Documents/CardPick/$normalizedDir/",
            items = items,
            statusHint = if (items.isEmpty()) {
                AppStrings.get(R.string.asset_lib_hint_put, "将 .bin 放入手机 Documents/CardPick/%1\$s/ 后点刷新即可批量导入", normalizedDir)
            } else {
                ""
            }
        )
    }

    private fun scanSafLibrary(rootDoc: DocumentFile, normalizedDir: String): AssetLibraryScanResult {
        val rootName = rootDoc.name.orEmpty().ifBlank { AppStrings.get(R.string.plugin_btn_library, "素材库") }
        val children = rootDoc.listFiles()

        // Prefer matching ZVC/ or SOUNDS/ subfolder; create automatically if user chose a CardPick root
        val existingSubDir = children.firstOrNull {
            it.isDirectory && it.name.equals(normalizedDir, ignoreCase = true)
        }
        val rootHasDirectBins = children.any {
            it.isFile && it.name?.lowercase()?.endsWith(".bin") == true
        }
        val targetDoc = when {
            existingSubDir != null -> existingSubDir
            rootName.equals(normalizedDir, ignoreCase = true) || rootHasDirectBins -> rootDoc
            rootDoc.canWrite() -> {
                // Ensure ZVC/ and SOUNDS/ exist under a bound root like Documents/CardPick
                val created = runCatching { rootDoc.createDirectory(normalizedDir) }.getOrNull()
                created ?: rootDoc
            }
            else -> rootDoc
        }

        val displayPath = if (targetDoc == rootDoc) {
            "$rootName/"
        } else {
            "$rootName/${targetDoc.name ?: normalizedDir}/"
        }

        val items = targetDoc.listFiles()
            .filter { doc ->
                val n = doc.name
                doc.isFile && n != null && !n.startsWith(".") && n.lowercase().endsWith(".bin")
            }
            .sortedBy { it.name.orEmpty().lowercase() }
            .map { doc ->
                val name = doc.name.orEmpty()
                val size = doc.length().coerceAtLeast(0L)
                val validation = validateFileQuick(normalizedDir, size) {
                    readHeader8FromUri(doc.uri)
                }
                AssetLibraryItem(
                    id = "uri:${doc.uri}",
                    name = name,
                    sizeBytes = size,
                    lastModifiedMillis = doc.lastModified(),
                    contentUri = doc.uri,
                    isFormatValid = validation.first,
                    formatNote = validation.second
                )
            }

        return AssetLibraryScanResult(
            targetDirName = normalizedDir,
            isBound = true,
            isUsingCustomSaf = true,
            displayPath = displayPath,
            items = items,
            statusHint = if (items.isEmpty()) {
                AppStrings.get(R.string.asset_lib_hint_empty, "当前目录 %1\$s 下暂无 .bin 文件", displayPath)
            } else {
                ""
            }
        )
    }

    private fun validateFileQuick(
        targetDirName: String,
        sizeBytes: Long,
        readHeader8: () -> ByteArray?
    ): Pair<Boolean, String> {
        return if (targetDirName == A7cPluginProtocol.ZVC_DIR) {
            when {
                sizeBytes < A7cPluginProtocol.MIN_ZVC_BYTES ->
                    false to AppStrings.get(R.string.asset_lib_err_small, "文件过小")
                sizeBytes > A7cPluginProtocol.MAX_ZVC_BYTES ->
                    false to AppStrings.get(R.string.asset_lib_err_512k, "超过 512 KB 限制")
                else -> {
                    val hdr = readHeader8()
                    if (hdr != null && A7cPluginProtocol.hasZvLook01Magic(hdr)) {
                        true to "ZVLOOK01"
                    } else {
                        false to AppStrings.get(R.string.asset_lib_err_header, "缺少 ZVLOOK01 文件头")
                    }
                }
            }
        } else {
            when {
                sizeBytes <= 0L -> false to AppStrings.get(R.string.asset_lib_err_empty, "空文件")
                sizeBytes > A7cPluginProtocol.MAX_SOUND_BYTES ->
                    false to AppStrings.get(R.string.asset_lib_err_sound_max, "超过体积上限")
                sizeBytes % A7cPluginProtocol.SOUND_FRAME_BYTES != 0L ->
                    false to AppStrings.get(R.string.asset_lib_err_sound_frame, "格式不正确")
                else -> true to "24kHz ADPCM"
            }
        }
    }

    private fun readHeader8FromFile(file: File): ByteArray? = runCatching {
        FileInputStream(file).use { input ->
            val buf = ByteArray(8)
            var off = 0
            while (off < 8) {
                val n = input.read(buf, off, 8 - off)
                if (n <= 0) break
                off += n
            }
            if (off == 8) buf else null
        }
    }.getOrNull()

    private fun readHeader8FromUri(uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(8)
            var off = 0
            while (off < 8) {
                val n = input.read(buf, off, 8 - off)
                if (n <= 0) break
                off += n
            }
            if (off == 8) buf else null
        }
    }.getOrNull()
}
