package com.cardpick.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

enum class PluginAccessChannel(val label: String) {
    NONE("未连接"),
    USB_DIRECT("USB 直驱"),
    FILE_SYSTEM("系统挂载"),
    SAF("系统目录授权")
}

enum class PluginCardConnectionStatus {
    NO_CARD,
    SAF_SUBDIR_NEED_ROOT,
    STANDARD_CARD,
    PLUGIN_CARD
}

data class PluginFileEntry(
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val hasZvLookHeader: Boolean = false
)

data class A7cPluginCardSnapshot(
    val connectionStatus: PluginCardConnectionStatus,
    val channel: PluginAccessChannel,
    val volumeLabel: String = "",
    val isSafeModeEnabled: Boolean = false,
    val missingRequiredDirs: List<String> = emptyList(),
    val modFiles: List<PluginFileEntry> = emptyList(),
    val zvcFiles: List<PluginFileEntry> = emptyList(),
    val soundFiles: List<PluginFileEntry> = emptyList(),
    val safGrantedName: String? = null
) {
    companion object {
        val NoCard = A7cPluginCardSnapshot(
            connectionStatus = PluginCardConnectionStatus.NO_CARD,
            channel = PluginAccessChannel.NONE
        )
    }
}

data class PluginOperationResult(
    val success: Boolean,
    val message: String,
    val snapshot: A7cPluginCardSnapshot? = null
)

/**
 * Pure protocol & validation helpers for Sony α7C FW 2.00 SD card plugins
 * (`waisiwei17/sony-a7c-open-plugin`). Strictly decoupled from Android framework APIs
 * so all rules are directly verifiable by JVM unit tests.
 */
object A7cPluginProtocol {

    const val MODS_DIR = "mods"
    const val CROP_DIR = "CROP"
    const val SOUNDS_DIR = "SOUNDS"
    const val ZVC_DIR = "ZVC"
    const val SAFE_MODE_FLAG_FILE = "A7C_OFF"

    val REQUIRED_UPPERCASE_DIRS: List<String> = listOf(CROP_DIR, SOUNDS_DIR, ZVC_DIR)

    private val ZVLOOK01_MAGIC = byteArrayOf(
        'Z'.code.toByte(),
        'V'.code.toByte(),
        'L'.code.toByte(),
        'O'.code.toByte(),
        'O'.code.toByte(),
        'K'.code.toByte(),
        '0'.code.toByte(),
        '1'.code.toByte()
    )

    private val ILLEGAL_FAT_CHARS = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')
    private val CAMERA_SUBDIR_REGEX = Regex("^\\d{3}[A-Za-z0-9_]{5}$")

    /**
     * Resolves the SD card volume root directory from a photo scan directory such as
     * `/storage/XXXX-XXXX/DCIM` or `/storage/XXXX-XXXX/DCIM/100MSDCF`.
     */
    fun resolveFileVolumeRoot(scanDir: File): File {
        if (scanDir.name.equals("DCIM", ignoreCase = true)) {
            return scanDir.parentFile ?: scanDir
        }
        val parent = scanDir.parentFile
        if (parent != null && parent.name.equals("DCIM", ignoreCase = true)) {
            return parent.parentFile ?: parent
        }
        return scanDir
    }

    /**
     * Determines whether a SAF tree grant points to the SD card volume root rather than
     * a subdirectory (such as `DCIM` or `DCIM/100MSDCF`).
     */
    fun isSafTreeLikelyVolumeRoot(treeDocumentId: String?, displayName: String?): Boolean {
        val docId = treeDocumentId?.trim()
        if (!docId.isNullOrEmpty()) {
            val colonIdx = docId.indexOf(':')
            if (colonIdx >= 0) {
                val subPath = docId.substring(colonIdx + 1).trim('/')
                return subPath.isEmpty()
            }
        }
        val name = displayName?.trim().orEmpty()
        if (name.equals("DCIM", ignoreCase = true) || CAMERA_SUBDIR_REGEX.matches(name)) {
            return false
        }
        return true
    }

    fun hasModsDirectory(rootDirNames: Collection<String>): Boolean {
        return rootDirNames.any { it.equals(MODS_DIR, ignoreCase = true) }
    }

    fun hasSafeModeFlag(rootFileNames: Collection<String>): Boolean {
        return rootFileNames.any { it.equals(SAFE_MODE_FLAG_FILE, ignoreCase = true) }
    }

    fun findMissingRequiredDirs(rootDirNames: Collection<String>): List<String> {
        return REQUIRED_UPPERCASE_DIRS.filter { req ->
            rootDirNames.none { it.equals(req, ignoreCase = true) }
        }
    }

    fun hasZvLook01Magic(headerBytes: ByteArray): Boolean {
        if (headerBytes.size < ZVLOOK01_MAGIC.size) return false
        for (i in ZVLOOK01_MAGIC.indices) {
            if (headerBytes[i] != ZVLOOK01_MAGIC[i]) return false
        }
        return true
    }

    fun isValidFatFileNameSegment(name: String): Boolean {
        if (name.isEmpty() || name.length > 128) return false
        if (name == "." || name == "..") return false
        if (name.endsWith('.') || name.endsWith(' ')) return false
        return name.none { ch -> ch.code < 0x20 || ch in ILLEGAL_FAT_CHARS }
    }

    fun validateModFileName(rawName: String): Result<String> {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("文件名不能为空"))
        }
        if (!trimmed.lowercase().endsWith(".mod")) {
            return Result.failure(IllegalArgumentException("仅支持导入 .mod 插件文件"))
        }
        val stem = trimmed.dropLast(4)
        if (stem.isEmpty() || !isValidFatFileNameSegment(trimmed)) {
            return Result.failure(IllegalArgumentException("文件名包含非法字符"))
        }
        return Result.success(trimmed)
    }

    fun validateBinImportFileName(rawName: String): Result<String> {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("文件名不能为空"))
        }
        if (!trimmed.lowercase().endsWith(".bin")) {
            return Result.failure(IllegalArgumentException("仅支持导入 .bin 文件"))
        }
        val stem = trimmed.dropLast(4)
        if (stem.isEmpty() || !isValidFatFileNameSegment(trimmed)) {
            return Result.failure(IllegalArgumentException("文件名包含非法字符"))
        }
        return Result.success(trimmed)
    }

    /**
     * Normalizes a user-entered rename string for `.bin` files in `ZVC/` or `SOUNDS/`:
     * - Automatically preserves/appends `.bin` suffix
     * - Rejects empty stems, illegal FAT/exFAT characters, and case-insensitive duplicates
     */
    fun normalizeBinRename(
        rawInput: String,
        existingNames: Collection<String>,
        currentName: String? = null
    ): Result<String> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("请输入文件名"))
        }
        val normalized = if (trimmed.lowercase().endsWith(".bin")) {
            trimmed.dropLast(4) + ".bin"
        } else {
            "$trimmed.bin"
        }
        val stem = normalized.dropLast(4).trim()
        if (stem.isEmpty()) {
            return Result.failure(IllegalArgumentException("文件名不能为空"))
        }
        val finalName = "$stem.bin"
        if (!isValidFatFileNameSegment(finalName)) {
            return Result.failure(IllegalArgumentException("文件名不能包含 \\ / : * ? \" < > | 等字符"))
        }
        val conflict = existingNames.any { existing ->
            existing.equals(finalName, ignoreCase = true) &&
                (currentName == null || !existing.equals(currentName, ignoreCase = true))
        }
        if (conflict) {
            return Result.failure(IllegalArgumentException("已存在同名文件：$finalName"))
        }
        return Result.success(finalName)
    }
}

/**
 * Three-channel (`usbdirect://`, `file://`, SAF) SD card root repository for Sony α7C plugins.
 *
 * Concurrency & filesystem safety:
 * - All card operations run inside [OtgThumbnailLoader.withHighPriorityOtg] so single-concurrency
 *   OTG channel safety is strictly preserved.
 * - Reads in `usbdirect://` mode use the active read-only user-space exFAT/FAT32 session directly.
 * - Writes/creates/renames/deletes in `usbdirect://` mode use Safe Write Handoff to OS mount,
 *   calling `flush()` + `fd.sync()` before reclaiming USB Direct-Drive.
 */
class A7cPluginRepository(
    private val context: Context,
    private val photoRepository: PhotoRepository
) {

    fun resolveDisplayNameFromUri(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        }
        return DocumentFile.fromSingleUri(context, uri)?.name
            ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    suspend fun inspectCard(
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): A7cPluginCardSnapshot = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            inspectCardLocked(isUsbDirectActive, autoDir, treeUri, folderName)
        }
    }

    suspend fun setSafeMode(
        enableSafeMode: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            executeWriteLocked(
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                fileAction = { rootDir ->
                    if (enableSafeMode) {
                        val target = findChildFileCaseInsensitive(rootDir, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                            ?: File(rootDir, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        FileOutputStream(target, false).use { out ->
                            out.flush()
                            out.fd.sync()
                        }
                        if (!target.exists() || target.length() != 0L) {
                            throw IOException("写入 A7C_OFF 后校验失败")
                        }
                        "已切换至原厂安全模式（已写入 A7C_OFF）"
                    } else {
                        val existing = findChildFileCaseInsensitive(rootDir, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        if (existing != null && existing.exists() && !existing.delete()) {
                            throw IOException("无法删除 A7C_OFF，请检查 SD 卡写保护")
                        }
                        val verify = findChildFileCaseInsensitive(rootDir, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        if (verify != null && verify.exists()) {
                            throw IOException("删除 A7C_OFF 后校验失败")
                        }
                        "已恢复插件启用模式（已移除 A7C_OFF）"
                    }
                },
                safAction = { rootDoc ->
                    if (enableSafeMode) {
                        val existing = findDocFileCaseInsensitive(rootDoc, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        val target = existing ?: rootDoc.createFile("application/octet-stream", A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                            ?: throw IOException("无法在 SD 卡根目录创建 A7C_OFF")
                        writeEmptySyncedSaf(target.uri)
                        val verified = findDocFileCaseInsensitive(rootDoc, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        if (verified == null || !verified.exists()) {
                            throw IOException("写入 A7C_OFF 后校验失败")
                        }
                        "已切换至原厂安全模式（已写入 A7C_OFF）"
                    } else {
                        val existing = findDocFileCaseInsensitive(rootDoc, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        if (existing != null && existing.exists() && !existing.delete()) {
                            throw IOException("无法删除 A7C_OFF，请确认已授予写入权限")
                        }
                        val verify = findDocFileCaseInsensitive(rootDoc, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        if (verify != null && verify.exists()) {
                            throw IOException("删除 A7C_OFF 后校验失败")
                        }
                        "已恢复插件启用模式（已移除 A7C_OFF）"
                    }
                }
            )
        }
    }

    suspend fun createMissingDirectories(
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            executeWriteLocked(
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                fileAction = { rootDir ->
                    val created = mutableListOf<String>()
                    for (dirName in A7cPluginProtocol.REQUIRED_UPPERCASE_DIRS) {
                        val existing = findChildDirCaseInsensitive(rootDir, dirName)
                        if (existing == null) {
                            val dir = File(rootDir, dirName)
                            if (!dir.mkdirs() && !dir.isDirectory) {
                                throw IOException("创建目录 $dirName/ 失败")
                            }
                            created.add("$dirName/")
                        }
                    }
                    if (created.isEmpty()) "目录已完整" else "已创建 ${created.joinToString("、")}"
                },
                safAction = { rootDoc ->
                    val created = mutableListOf<String>()
                    for (dirName in A7cPluginProtocol.REQUIRED_UPPERCASE_DIRS) {
                        val existing = findDocDirCaseInsensitive(rootDoc, dirName)
                        if (existing == null) {
                            rootDoc.createDirectory(dirName)
                                ?: throw IOException("创建目录 $dirName/ 失败")
                            created.add("$dirName/")
                        }
                    }
                    if (created.isEmpty()) "目录已完整" else "已创建 ${created.joinToString("、")}"
                }
            )
        }
    }

    suspend fun importModFile(
        sourceUri: Uri,
        rawFileName: String,
        overwrite: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        val validName = A7cPluginProtocol.validateModFileName(rawFileName).getOrElse { err ->
            return@withContext PluginOperationResult(false, err.message ?: "无效的 .mod 文件")
        }
        OtgThumbnailLoader.withHighPriorityOtg {
            importIntoSubdirLocked(
                subDirName = A7cPluginProtocol.MODS_DIR,
                sourceUri = sourceUri,
                targetFileName = validName,
                overwrite = overwrite,
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName
            )
        }
    }

    /**
     * Atomically writes a batch of `.mod` byte arrays into `SD:/mods/` in a single OTG/OS write
     * handoff, flushing and syncing every file before reclaiming USB Direct-Drive.
     */
    suspend fun importModBytesBatch(
        modFiles: List<Pair<String, ByteArray>>,
        tagLabel: String,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        if (modFiles.isEmpty()) {
            return@withContext PluginOperationResult(false, "没有可写入的 .mod 文件")
        }
        val validated = mutableListOf<Pair<String, ByteArray>>()
        for ((rawName, bytes) in modFiles) {
            val validName = A7cPluginProtocol.validateModFileName(rawName).getOrElse { err ->
                return@withContext PluginOperationResult(false, err.message ?: "无效插件名：$rawName")
            }
            validated.add(validName to bytes)
        }
        OtgThumbnailLoader.withHighPriorityOtg {
            executeWriteLocked(
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                fileAction = { rootDir ->
                    val modsDir = findChildDirCaseInsensitive(rootDir, A7cPluginProtocol.MODS_DIR)
                        ?: File(rootDir, A7cPluginProtocol.MODS_DIR).also {
                            if (!it.mkdirs() && !it.isDirectory) {
                                throw IOException("无法创建 mods/ 目录")
                            }
                        }
                    for ((fileName, bytes) in validated) {
                        val existing = findChildFileCaseInsensitive(modsDir, fileName)
                        val target = if (existing != null && existing.name == fileName) {
                            existing
                        } else {
                            if (existing != null && !existing.delete()) {
                                throw IOException("无法覆盖旧文件：$fileName")
                            }
                            File(modsDir, fileName)
                        }
                        FileOutputStream(target, false).use { out ->
                            out.write(bytes)
                            out.flush()
                            out.fd.sync()
                        }
                        if (!target.exists() || target.length() != bytes.size.toLong()) {
                            throw IOException("写入 $fileName 后长度校验失败")
                        }
                    }
                    "已更新至 $tagLabel（写入 ${validated.size} 个 .mod）"
                },
                safAction = { rootDoc ->
                    val modsDoc = findDocDirCaseInsensitive(rootDoc, A7cPluginProtocol.MODS_DIR)
                        ?: rootDoc.createDirectory(A7cPluginProtocol.MODS_DIR)
                        ?: throw IOException("无法创建 mods/ 目录")
                    for ((fileName, bytes) in validated) {
                        val existing = findDocFileCaseInsensitive(modsDoc, fileName)
                        if (existing != null && !existing.delete()) {
                            throw IOException("无法覆盖旧文件：$fileName")
                        }
                        val created = modsDoc.createFile("application/octet-stream", fileName)
                            ?: throw IOException("无法创建目标文件：$fileName")
                        writeBytesToSafSynced(bytes, created.uri)
                    }
                    "已更新至 $tagLabel（写入 ${validated.size} 个 .mod）"
                }
            )
        }
    }

    suspend fun deleteModFile(
        fileName: String,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            deleteFromSubdirLocked(
                subDirName = A7cPluginProtocol.MODS_DIR,
                fileName = fileName,
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName
            )
        }
    }

    suspend fun importBinFile(
        targetDirName: String,
        sourceUri: Uri,
        rawFileName: String,
        overwrite: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        val validName = A7cPluginProtocol.validateBinImportFileName(rawFileName).getOrElse { err ->
            return@withContext PluginOperationResult(false, err.message ?: "无效的 .bin 文件")
        }
        OtgThumbnailLoader.withHighPriorityOtg {
            importIntoSubdirLocked(
                subDirName = targetDirName,
                sourceUri = sourceUri,
                targetFileName = validName,
                overwrite = overwrite,
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName
            )
        }
    }

    suspend fun renameBinFile(
        targetDirName: String,
        oldName: String,
        newNameInput: String,
        existingNames: List<String>,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        val normalizedNew = A7cPluginProtocol.normalizeBinRename(
            rawInput = newNameInput,
            existingNames = existingNames,
            currentName = oldName
        ).getOrElse { err ->
            return@withContext PluginOperationResult(false, err.message ?: "文件名无效")
        }
        if (normalizedNew == oldName) {
            return@withContext PluginOperationResult(true, "文件名未变更")
        }
        OtgThumbnailLoader.withHighPriorityOtg {
            executeWriteLocked(
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                fileAction = { rootDir ->
                    val dir = findChildDirCaseInsensitive(rootDir, targetDirName)
                        ?: throw IOException("未找到目录 $targetDirName/")
                    val src = findChildFileCaseInsensitive(dir, oldName)
                        ?: throw IOException("未找到文件 $oldName")
                    val dst = File(dir, normalizedNew)
                    if (dst.exists() && !src.canonicalPath.equals(dst.canonicalPath, ignoreCase = true)) {
                        throw IOException("已存在同名文件：$normalizedNew")
                    }
                    if (!src.renameTo(dst)) {
                        throw IOException("重命名失败，请检查 SD 卡写保护")
                    }
                    "已重命名为 $normalizedNew"
                },
                safAction = { rootDoc ->
                    val dir = findDocDirCaseInsensitive(rootDoc, targetDirName)
                        ?: throw IOException("未找到目录 $targetDirName/")
                    val src = findDocFileCaseInsensitive(dir, oldName)
                        ?: throw IOException("未找到文件 $oldName")
                    val renamed = src.renameTo(normalizedNew)
                    if (!renamed) {
                        throw IOException("重命名失败，请确认已授予写入权限")
                    }
                    "已重命名为 $normalizedNew"
                }
            )
        }
    }

    suspend fun deleteBinFile(
        targetDirName: String,
        fileName: String,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            deleteFromSubdirLocked(
                subDirName = targetDirName,
                fileName = fileName,
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName
            )
        }
    }

    // ── Internal locked helpers ──────────────────────────────────────────────────────────

    private fun inspectCardLocked(
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): A7cPluginCardSnapshot {
        // 1. USB Direct-Drive read-only fast path (zero remount)
        if (isUsbDirectActive) {
            val session = UsbDirectDriveManager.getActiveSession()
            if (session != null) {
                return inspectUsbDirectSession(session)
            }
        }

        // 2. Direct file:// removable storage
        val fileRoot = resolveDirectFileRoot(autoDir)
        if (fileRoot != null && fileRoot.exists() && fileRoot.canRead()) {
            val label = folderName.ifBlank { fileRoot.name.ifBlank { "SD 卡" } }
            return inspectFileRoot(fileRoot, label)
        }

        // 3. SAF treeUri
        if (treeUri != null) {
            return inspectSafTree(treeUri, folderName)
        }

        return A7cPluginCardSnapshot.NoCard
    }

    private fun resolveDirectFileRoot(autoDir: File?): File? {
        if (autoDir != null && autoDir.exists() && autoDir.canRead()) {
            return A7cPluginProtocol.resolveFileVolumeRoot(autoDir)
        }
        return photoRepository.detectRemovableCard()?.rootDir
    }

    private fun inspectUsbDirectSession(session: UsbDirectSession): A7cPluginCardSnapshot {
        val fs = session.fileSystem
        val rootEntries = runCatching { fs.listRoot() }.getOrDefault(emptyList())
        val rootDirNames = rootEntries.filter { it.isDirectory }.map { it.name }
        val rootFileNames = rootEntries.filter { !it.isDirectory }.map { it.name }

        if (!A7cPluginProtocol.hasModsDirectory(rootDirNames)) {
            return A7cPluginCardSnapshot(
                connectionStatus = PluginCardConnectionStatus.STANDARD_CARD,
                channel = PluginAccessChannel.USB_DIRECT,
                volumeLabel = session.displayLabel
            )
        }

        val modsNode = rootEntries.firstOrNull { it.isDirectory && it.name.equals(A7cPluginProtocol.MODS_DIR, ignoreCase = true) }
        val zvcNode = rootEntries.firstOrNull { it.isDirectory && it.name.equals(A7cPluginProtocol.ZVC_DIR, ignoreCase = true) }
        val soundsNode = rootEntries.firstOrNull { it.isDirectory && it.name.equals(A7cPluginProtocol.SOUNDS_DIR, ignoreCase = true) }

        val modFiles = modsNode?.let { dir ->
            runCatching { fs.listNodeChildren(dir) }.getOrDefault(emptyList())
                .filter { !it.isDirectory && !it.name.startsWith(".") && it.name.lowercase().endsWith(".mod") }
                .map { PluginFileEntry(it.name, it.sizeBytes.coerceAtLeast(0L), it.lastModifiedMillis) }
                .sortedBy { it.name.lowercase() }
        }.orEmpty()

        val zvcFiles = zvcNode?.let { dir ->
            runCatching { fs.listNodeChildren(dir) }.getOrDefault(emptyList())
                .filter { !it.isDirectory && !it.name.startsWith(".") && it.name.lowercase().endsWith(".bin") }
                .map { node ->
                    val magicOk = if (node.sizeBytes >= 8L) {
                        runCatching {
                            fs.openInputStream(node, strictVerify = false).use { input ->
                                val buf = ByteArray(8)
                                val read = readFullyUpTo(input, buf)
                                read >= 8 && A7cPluginProtocol.hasZvLook01Magic(buf)
                            }
                        }.getOrDefault(false)
                    } else {
                        false
                    }
                    PluginFileEntry(
                        name = node.name,
                        sizeBytes = node.sizeBytes.coerceAtLeast(0L),
                        lastModifiedMillis = node.lastModifiedMillis,
                        hasZvLookHeader = magicOk
                    )
                }
                .sortedBy { it.name.lowercase() }
        }.orEmpty()

        val soundFiles = soundsNode?.let { dir ->
            runCatching { fs.listNodeChildren(dir) }.getOrDefault(emptyList())
                .filter { !it.isDirectory && !it.name.startsWith(".") && it.name.lowercase().endsWith(".bin") }
                .map { PluginFileEntry(it.name, it.sizeBytes.coerceAtLeast(0L), it.lastModifiedMillis) }
                .sortedBy { it.name.lowercase() }
        }.orEmpty()

        return A7cPluginCardSnapshot(
            connectionStatus = PluginCardConnectionStatus.PLUGIN_CARD,
            channel = PluginAccessChannel.USB_DIRECT,
            volumeLabel = session.displayLabel,
            isSafeModeEnabled = A7cPluginProtocol.hasSafeModeFlag(rootFileNames),
            missingRequiredDirs = A7cPluginProtocol.findMissingRequiredDirs(rootDirNames),
            modFiles = modFiles,
            zvcFiles = zvcFiles,
            soundFiles = soundFiles
        )
    }

    private fun inspectFileRoot(rootDir: File, label: String): A7cPluginCardSnapshot {
        val children = rootDir.listFiles().orEmpty()
        val rootDirNames = children.filter { it.isDirectory }.map { it.name }
        val rootFileNames = children.filter { it.isFile }.map { it.name }

        if (!A7cPluginProtocol.hasModsDirectory(rootDirNames)) {
            return A7cPluginCardSnapshot(
                connectionStatus = PluginCardConnectionStatus.STANDARD_CARD,
                channel = PluginAccessChannel.FILE_SYSTEM,
                volumeLabel = label
            )
        }

        val modsDir = findChildDirCaseInsensitive(rootDir, A7cPluginProtocol.MODS_DIR)
        val zvcDir = findChildDirCaseInsensitive(rootDir, A7cPluginProtocol.ZVC_DIR)
        val soundsDir = findChildDirCaseInsensitive(rootDir, A7cPluginProtocol.SOUNDS_DIR)

        val modFiles = modsDir?.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && it.name.lowercase().endsWith(".mod") }
            .map { PluginFileEntry(it.name, it.length().coerceAtLeast(0L), it.lastModified()) }
            .sortedBy { it.name.lowercase() }

        val zvcFiles = zvcDir?.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && it.name.lowercase().endsWith(".bin") }
            .map { f ->
                val magicOk = if (f.length() >= 8L) {
                    runCatching {
                        FileInputStream(f).use { input ->
                            val buf = ByteArray(8)
                            val read = readFullyUpTo(input, buf)
                            read >= 8 && A7cPluginProtocol.hasZvLook01Magic(buf)
                        }
                    }.getOrDefault(false)
                } else {
                    false
                }
                PluginFileEntry(
                    name = f.name,
                    sizeBytes = f.length().coerceAtLeast(0L),
                    lastModifiedMillis = f.lastModified(),
                    hasZvLookHeader = magicOk
                )
            }
            .sortedBy { it.name.lowercase() }

        val soundFiles = soundsDir?.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && it.name.lowercase().endsWith(".bin") }
            .map { PluginFileEntry(it.name, it.length().coerceAtLeast(0L), it.lastModified()) }
            .sortedBy { it.name.lowercase() }

        return A7cPluginCardSnapshot(
            connectionStatus = PluginCardConnectionStatus.PLUGIN_CARD,
            channel = PluginAccessChannel.FILE_SYSTEM,
            volumeLabel = label,
            isSafeModeEnabled = A7cPluginProtocol.hasSafeModeFlag(rootFileNames),
            missingRequiredDirs = A7cPluginProtocol.findMissingRequiredDirs(rootDirNames),
            modFiles = modFiles,
            zvcFiles = zvcFiles,
            soundFiles = soundFiles
        )
    }

    private fun inspectSafTree(treeUri: Uri, folderName: String): A7cPluginCardSnapshot {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
        if (rootDoc == null || !rootDoc.exists() || !rootDoc.canRead()) {
            return A7cPluginCardSnapshot.NoCard
        }

        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        val displayName = rootDoc.name ?: folderName.ifBlank { "SD 卡" }
        val children = rootDoc.listFiles()
        val rootDirNames = children.filter { it.isDirectory }.mapNotNull { it.name }
        val rootFileNames = children.filter { it.isFile }.mapNotNull { it.name }

        val hasMods = A7cPluginProtocol.hasModsDirectory(rootDirNames)
        if (!hasMods && !A7cPluginProtocol.isSafTreeLikelyVolumeRoot(docId, displayName)) {
            return A7cPluginCardSnapshot(
                connectionStatus = PluginCardConnectionStatus.SAF_SUBDIR_NEED_ROOT,
                channel = PluginAccessChannel.SAF,
                volumeLabel = displayName,
                safGrantedName = displayName
            )
        }

        if (!hasMods) {
            return A7cPluginCardSnapshot(
                connectionStatus = PluginCardConnectionStatus.STANDARD_CARD,
                channel = PluginAccessChannel.SAF,
                volumeLabel = displayName,
                safGrantedName = displayName
            )
        }

        val modsDoc = findDocDirCaseInsensitive(rootDoc, A7cPluginProtocol.MODS_DIR)
        val zvcDoc = findDocDirCaseInsensitive(rootDoc, A7cPluginProtocol.ZVC_DIR)
        val soundsDoc = findDocDirCaseInsensitive(rootDoc, A7cPluginProtocol.SOUNDS_DIR)

        val modFiles = modsDoc?.listFiles().orEmpty()
            .filter { doc ->
                val n = doc.name
                doc.isFile && n != null && !n.startsWith(".") && n.lowercase().endsWith(".mod")
            }
            .map { doc ->
                PluginFileEntry(
                    name = doc.name.orEmpty(),
                    sizeBytes = doc.length().coerceAtLeast(0L),
                    lastModifiedMillis = doc.lastModified()
                )
            }
            .sortedBy { it.name.lowercase() }

        val zvcFiles = zvcDoc?.listFiles().orEmpty()
            .filter { doc ->
                val n = doc.name
                doc.isFile && n != null && !n.startsWith(".") && n.lowercase().endsWith(".bin")
            }
            .map { doc ->
                val magicOk = if (doc.length() >= 8L) {
                    runCatching {
                        context.contentResolver.openInputStream(doc.uri)?.use { input ->
                            val buf = ByteArray(8)
                            val read = readFullyUpTo(input, buf)
                            read >= 8 && A7cPluginProtocol.hasZvLook01Magic(buf)
                        } ?: false
                    }.getOrDefault(false)
                } else {
                    false
                }
                PluginFileEntry(
                    name = doc.name.orEmpty(),
                    sizeBytes = doc.length().coerceAtLeast(0L),
                    lastModifiedMillis = doc.lastModified(),
                    hasZvLookHeader = magicOk
                )
            }
            .sortedBy { it.name.lowercase() }

        val soundFiles = soundsDoc?.listFiles().orEmpty()
            .filter { doc ->
                val n = doc.name
                doc.isFile && n != null && !n.startsWith(".") && n.lowercase().endsWith(".bin")
            }
            .map { doc ->
                PluginFileEntry(
                    name = doc.name.orEmpty(),
                    sizeBytes = doc.length().coerceAtLeast(0L),
                    lastModifiedMillis = doc.lastModified()
                )
            }
            .sortedBy { it.name.lowercase() }

        return A7cPluginCardSnapshot(
            connectionStatus = PluginCardConnectionStatus.PLUGIN_CARD,
            channel = PluginAccessChannel.SAF,
            volumeLabel = displayName,
            isSafeModeEnabled = A7cPluginProtocol.hasSafeModeFlag(rootFileNames),
            missingRequiredDirs = A7cPluginProtocol.findMissingRequiredDirs(rootDirNames),
            modFiles = modFiles,
            zvcFiles = zvcFiles,
            soundFiles = soundFiles,
            safGrantedName = displayName
        )
    }

    private suspend fun importIntoSubdirLocked(
        subDirName: String,
        sourceUri: Uri,
        targetFileName: String,
        overwrite: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult {
        return executeWriteLocked(
            isUsbDirectActive = isUsbDirectActive,
            autoDir = autoDir,
            treeUri = treeUri,
            folderName = folderName,
            fileAction = { rootDir ->
                val subDir = findChildDirCaseInsensitive(rootDir, subDirName) ?: File(rootDir, subDirName).also {
                    if (!it.mkdirs() && !it.isDirectory) {
                        throw IOException("自动创建目录 $subDirName/ 失败")
                    }
                }
                val existing = findChildFileCaseInsensitive(subDir, targetFileName)
                if (existing != null && !overwrite) {
                    throw IOException("已存在同名文件：$targetFileName")
                }
                val targetFile = if (existing != null && existing.name == targetFileName) {
                    existing
                } else {
                    if (existing != null && !existing.delete()) {
                        throw IOException("无法覆盖旧文件：$targetFileName")
                    }
                    File(subDir, targetFileName)
                }
                val copied = copyUriToFileSynced(sourceUri, targetFile)
                if (copied <= 0L && !targetFile.exists()) {
                    throw IOException("写入文件失败")
                }
                if (existing != null) "已覆盖更新 $targetFileName" else "已导入 $targetFileName"
            },
            safAction = { rootDoc ->
                val subDoc = findDocDirCaseInsensitive(rootDoc, subDirName)
                    ?: rootDoc.createDirectory(subDirName)
                    ?: throw IOException("自动创建目录 $subDirName/ 失败")
                val existing = findDocFileCaseInsensitive(subDoc, targetFileName)
                if (existing != null && !overwrite) {
                    throw IOException("已存在同名文件：$targetFileName")
                }
                if (existing != null && !existing.delete()) {
                    throw IOException("无法覆盖旧文件：$targetFileName")
                }
                val created = subDoc.createFile("application/octet-stream", targetFileName)
                    ?: throw IOException("无法创建目标文件：$targetFileName")
                copyUriToSafSynced(sourceUri, created.uri)
                if (existing != null) "已覆盖更新 $targetFileName" else "已导入 $targetFileName"
            }
        )
    }

    private suspend fun deleteFromSubdirLocked(
        subDirName: String,
        fileName: String,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult {
        return executeWriteLocked(
            isUsbDirectActive = isUsbDirectActive,
            autoDir = autoDir,
            treeUri = treeUri,
            folderName = folderName,
            fileAction = { rootDir ->
                val subDir = findChildDirCaseInsensitive(rootDir, subDirName)
                    ?: throw IOException("未找到目录 $subDirName/")
                val target = findChildFileCaseInsensitive(subDir, fileName)
                    ?: throw IOException("未找到文件 $fileName")
                if (!target.delete()) {
                    throw IOException("删除失败，请检查 SD 卡写保护")
                }
                "已删除 $fileName"
            },
            safAction = { rootDoc ->
                val subDoc = findDocDirCaseInsensitive(rootDoc, subDirName)
                    ?: throw IOException("未找到目录 $subDirName/")
                val target = findDocFileCaseInsensitive(subDoc, fileName)
                    ?: throw IOException("未找到文件 $fileName")
                if (!target.delete()) {
                    throw IOException("删除失败，请确认已授予写入权限")
                }
                "已删除 $fileName"
            }
        )
    }

    private suspend fun executeWriteLocked(
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        fileAction: (File) -> String,
        safAction: (DocumentFile) -> String
    ): PluginOperationResult {
        // 1. USB Direct-Drive -> Safe Write Handoff to OS mount -> reclaim USB Direct-Drive
        if (isUsbDirectActive) {
            if (!photoRepository.hasAllFilesAccess()) {
                return PluginOperationResult(
                    success = false,
                    message = "USB 直驱写入需先开启「全部文件访问权限」，或改用手动授权根目录"
                )
            }
            val card = photoRepository.handoffToSystemMountForWrite()
            return try {
                if (card == null) {
                    PluginOperationResult(
                        success = false,
                        message = "安全交接系统挂载超时，请确认 SD 卡未开启写保护"
                    )
                } else {
                    val msg = try {
                        fileAction(card.rootDir)
                    } catch (e: Exception) {
                        return PluginOperationResult(false, e.message ?: "写入 SD 卡失败")
                    }
                    PluginOperationResult(success = true, message = msg)
                }
            } finally {
                photoRepository.reclaimDirectAfterWrite()
            }.let { baseResult ->
                val refreshed = inspectCardLocked(
                    isUsbDirectActive = true,
                    autoDir = autoDir,
                    treeUri = treeUri,
                    folderName = folderName
                )
                baseResult.copy(snapshot = refreshed)
            }
        }

        // 2. Direct file:// removable storage
        val fileRoot = resolveDirectFileRoot(autoDir)
        if (fileRoot != null && fileRoot.exists() && fileRoot.canWrite()) {
            val result = try {
                val msg = fileAction(fileRoot)
                PluginOperationResult(success = true, message = msg)
            } catch (e: Exception) {
                PluginOperationResult(false, e.message ?: "写入 SD 卡失败")
            }
            val refreshed = inspectCardLocked(false, autoDir, treeUri, folderName)
            return result.copy(snapshot = refreshed)
        }

        // 3. SAF treeUri
        if (treeUri != null) {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            if (rootDoc == null || !rootDoc.exists() || !rootDoc.canWrite()) {
                return PluginOperationResult(false, "当前目录无写入权限，请重新授权 SD 卡根目录")
            }
            val result = try {
                val msg = safAction(rootDoc)
                PluginOperationResult(success = true, message = msg)
            } catch (e: Exception) {
                PluginOperationResult(false, e.message ?: "写入 SD 卡失败")
            }
            val refreshed = inspectCardLocked(false, autoDir, treeUri, folderName)
            return result.copy(snapshot = refreshed)
        }

        return PluginOperationResult(false, "未检测到可写入的 SD 卡")
    }

    private fun copyUriToFileSynced(sourceUri: Uri, targetFile: File): Long {
        val input = context.contentResolver.openInputStream(sourceUri)
            ?: throw IOException("无法读取所选文件")
        var total = 0L
        input.use { src ->
            FileOutputStream(targetFile, false).use { out ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = src.read(buffer)
                    if (n <= 0) break
                    out.write(buffer, 0, n)
                    total += n
                }
                out.flush()
                out.fd.sync()
            }
        }
        return total
    }

    private fun copyUriToSafSynced(sourceUri: Uri, targetUri: Uri): Long {
        val input = context.contentResolver.openInputStream(sourceUri)
            ?: throw IOException("无法读取所选文件")
        var total = 0L
        input.use { src ->
            val pfd = runCatching { context.contentResolver.openFileDescriptor(targetUri, "wt") }.getOrNull()
            if (pfd != null) {
                pfd.use { descriptor ->
                    FileOutputStream(descriptor.fileDescriptor).use { out ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = src.read(buffer)
                            if (n <= 0) break
                            out.write(buffer, 0, n)
                            total += n
                        }
                        out.flush()
                        runCatching { descriptor.fileDescriptor.sync() }
                    }
                }
            } else {
                val out = context.contentResolver.openOutputStream(targetUri, "wt")
                    ?: throw IOException("无法打开目标文件写入流")
                out.use { dst ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val n = src.read(buffer)
                        if (n <= 0) break
                        dst.write(buffer, 0, n)
                        total += n
                    }
                    dst.flush()
                }
            }
        }
        return total
    }

    private fun writeBytesToSafSynced(bytes: ByteArray, targetUri: Uri) {
        val pfd = runCatching { context.contentResolver.openFileDescriptor(targetUri, "wt") }.getOrNull()
        if (pfd != null) {
            pfd.use { descriptor ->
                FileOutputStream(descriptor.fileDescriptor).use { out ->
                    out.write(bytes)
                    out.flush()
                    runCatching { descriptor.fileDescriptor.sync() }
                }
            }
        } else {
            val out = context.contentResolver.openOutputStream(targetUri, "wt")
                ?: throw IOException("无法打开目标文件写入流")
            out.use { dst ->
                dst.write(bytes)
                dst.flush()
            }
        }
    }

    private fun writeEmptySyncedSaf(targetUri: Uri) {
        val pfd = runCatching { context.contentResolver.openFileDescriptor(targetUri, "wt") }.getOrNull()
        if (pfd != null) {
            pfd.use { descriptor ->
                FileOutputStream(descriptor.fileDescriptor).use { out ->
                    out.flush()
                    runCatching { descriptor.fileDescriptor.sync() }
                }
            }
        } else {
            val out = context.contentResolver.openOutputStream(targetUri, "wt")
                ?: throw IOException("无法打开目标文件写入流")
            out.use { it.flush() }
        }
    }

    private fun readFullyUpTo(input: java.io.InputStream, buf: ByteArray): Int {
        var offset = 0
        while (offset < buf.size) {
            val n = input.read(buf, offset, buf.size - offset)
            if (n <= 0) break
            offset += n
        }
        return offset
    }

    private fun findChildDirCaseInsensitive(parent: File, name: String): File? {
        return parent.listFiles()?.firstOrNull { it.isDirectory && it.name.equals(name, ignoreCase = true) }
    }

    private fun findChildFileCaseInsensitive(parent: File, name: String): File? {
        return parent.listFiles()?.firstOrNull { it.isFile && it.name.equals(name, ignoreCase = true) }
    }

    private fun findDocDirCaseInsensitive(parent: DocumentFile, name: String): DocumentFile? {
        return parent.listFiles().firstOrNull { it.isDirectory && it.name.equals(name, ignoreCase = true) }
    }

    private fun findDocFileCaseInsensitive(parent: DocumentFile, name: String): DocumentFile? {
        return parent.listFiles().firstOrNull { it.isFile && it.name.equals(name, ignoreCase = true) }
    }
}
