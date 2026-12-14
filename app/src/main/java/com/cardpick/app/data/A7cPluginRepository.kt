package com.cardpick.app.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

enum class PluginAccessChannel(val label: String) {
    NONE("未连接"),
    USB_DIRECT("USB 直连"),
    FILE_SYSTEM("系统挂载"),
    SAF("目录授权")
}

enum class PluginCardConnectionStatus {
    NO_CARD,
    SAF_SUBDIR_NEED_ROOT,
    STANDARD_CARD,
    PLUGIN_CARD
}

data class SmodHeaderInfo(
    val version: Int,
    val codeSize: Int,
    val hookCount: Int,
    val fnv1a32: Long
)

data class ModsQuotaSummary(
    val fileCount: Int,
    val totalBytes: Long
)

data class PluginFileEntry(
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val hasZvLookHeader: Boolean = false,
    val sha256: String = "",
    val isProtectedCore: Boolean = false,
    val isSoftSkin: Boolean = false,
    val isFormatValid: Boolean = true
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
    val totalModsBytes: Long get() = modFiles.sumOf { it.sizeBytes.coerceAtLeast(0L) }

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

    const val SOFT_SKIN_MOD_NAME = "SoftSkinMenu.mod"
    val PROTECTED_CORE_MODS: Set<String> = setOf("MenuTouchFull.mod", "LookPicker.mod")

    // Camera hard limits confirmed by upstream waisiwei17/sony-a7c-open-plugin
    const val MIN_MOD_BYTES = 68
    const val MAX_MOD_BYTES = 614_400 // 600 KiB
    const val MAX_MOD_COUNT = 16
    const val MAX_MODS_TOTAL_BYTES = 614_400L // 600 KiB
    const val MAX_SMOD_HOOK_COUNT = 8
    const val SMOD_HOOK_ENTRY_BYTES = 40

    const val MIN_ZVC_BYTES = 64
    const val MAX_ZVC_BYTES = 524_288 // 512 KiB

    const val SOUND_FRAME_BYTES = 32
    const val MAX_SOUND_BYTES = 29_440 // 0x7300

    const val COLD_BOOT_HINT = "请插回相机并拔电池冷启动以生效"

    val REQUIRED_UPPERCASE_DIRS: List<String> = listOf(CROP_DIR, SOUNDS_DIR, ZVC_DIR)

    private val SMOD_MAGIC = byteArrayOf(
        'S'.code.toByte(),
        'M'.code.toByte(),
        'O'.code.toByte(),
        'D'.code.toByte()
    )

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

    fun isProtectedCoreMod(fileName: String): Boolean {
        return PROTECTED_CORE_MODS.any { it.equals(fileName.trim(), ignoreCase = true) }
    }

    fun isSoftSkinMod(fileName: String): Boolean {
        return fileName.trim().equals(SOFT_SKIN_MOD_NAME, ignoreCase = true)
    }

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

    fun computeFnv1a32(bytes: ByteArray, offset: Int, length: Int): Long {
        var hash = 0x811c9dc5L
        val end = offset + length
        for (i in offset until end) {
            hash = hash xor (bytes[i].toInt() and 0xFF).toLong()
            hash = (hash * 0x01000193L) and 0xFFFFFFFFL
        }
        return hash
    }

    private fun readU32Le(bytes: ByteArray, offset: Int): Long {
        return ((bytes[offset].toInt() and 0xFF).toLong()) or
            ((bytes[offset + 1].toInt() and 0xFF).toLong() shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF).toLong() shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF).toLong() shl 24)
    }

    /**
     * Validates a Sony α7C SMOD v1/v2 `.mod` binary:
     * - Size in [68 B .. 600 KiB]
     * - Magic `SMOD` at 0..3
     * - Version 1 or 2 at 4..7 (uint32 LE)
     * - `code_size > 0` and 4-byte aligned, `hook_count <= 8`
     * - File length >= `68 + hook_count * 40 + code_size`
     * - FNV-1a 32-bit digest of code section matches header `fnv1a_32`
     */
    fun validateSmodContent(bytes: ByteArray, fileName: String = ""): Result<SmodHeaderInfo> {
        val label = if (fileName.isNotBlank()) "「$fileName」" else "该 .mod 文件"
        if (bytes.size < MIN_MOD_BYTES) {
            return Result.failure(IllegalArgumentException("$label 长度不足 68 字节，不是有效的 SMOD 插件"))
        }
        if (bytes.size > MAX_MOD_BYTES) {
            return Result.failure(IllegalArgumentException("$label 体积超过 600 KiB 相机硬上限"))
        }
        for (i in SMOD_MAGIC.indices) {
            if (bytes[i] != SMOD_MAGIC[i]) {
                return Result.failure(IllegalArgumentException("$label 缺少 SMOD 文件头标识"))
            }
        }
        val version = readU32Le(bytes, 4)
        if (version != 1L && version != 2L) {
            return Result.failure(IllegalArgumentException("$label SMOD 版本不受支持（仅支持 v1/v2）"))
        }

        val codeSize: Long
        val hookCount: Long
        val headerFnv: Long
        if (version == 2L) {
            codeSize = readU32Le(bytes, 44)
            headerFnv = readU32Le(bytes, 48)
            hookCount = readU32Le(bytes, 64)
        } else {
            codeSize = readU32Le(bytes, 48)
            hookCount = readU32Le(bytes, 60)
            headerFnv = readU32Le(bytes, 64)
        }

        if (codeSize <= 0L || codeSize % 4L != 0L) {
            return Result.failure(IllegalArgumentException("$label 代码段长度异常（需 > 0 且为 4 字节整数倍）"))
        }
        if (hookCount > MAX_SMOD_HOOK_COUNT.toLong()) {
            return Result.failure(IllegalArgumentException("$label 钩子数量超限（$hookCount > $MAX_SMOD_HOOK_COUNT）"))
        }
        val codeOffset = MIN_MOD_BYTES.toLong() + hookCount * SMOD_HOOK_ENTRY_BYTES.toLong()
        val requiredSize = codeOffset + codeSize
        if (bytes.size.toLong() < requiredSize) {
            return Result.failure(IllegalArgumentException("$label 文件被截断或损坏（实际 ${bytes.size} B < 头部声明 $requiredSize B）"))
        }
        val computedFnv = computeFnv1a32(bytes, codeOffset.toInt(), codeSize.toInt())
        if (computedFnv != headerFnv) {
            return Result.failure(IllegalArgumentException("$label 代码区 FNV-1a 校验失败，文件可能已损坏"))
        }
        return Result.success(
            SmodHeaderInfo(
                version = version.toInt(),
                codeSize = codeSize.toInt(),
                hookCount = hookCount.toInt(),
                fnv1a32 = headerFnv
            )
        )
    }

    /**
     * Simulates resulting `SD:/mods/` state after writing [incomingMods] and optionally removing
     * [deleteNames], enforcing the camera's hard limits: <= 16 files and <= 600 KiB total.
     */
    fun validateModsQuotaAfterChange(
        existingMods: List<Pair<String, Long>>,
        incomingMods: List<Pair<String, Long>>,
        deleteNames: Set<String> = emptySet()
    ): Result<ModsQuotaSummary> {
        val deleteLower = deleteNames.map { it.lowercase() }.toSet()
        val resulting = LinkedHashMap<String, Long>()
        for ((name, size) in existingMods) {
            val lower = name.lowercase()
            if (lower !in deleteLower) {
                resulting[lower] = size.coerceAtLeast(0L)
            }
        }
        for ((name, size) in incomingMods) {
            resulting[name.lowercase()] = size.coerceAtLeast(0L)
        }
        val count = resulting.size
        val total = resulting.values.sum()
        if (count > MAX_MOD_COUNT) {
            return Result.failure(
                IllegalArgumentException("写入后 mods/ 将达 $count 个文件，超过相机 $MAX_MOD_COUNT 个硬上限")
            )
        }
        if (total > MAX_MODS_TOTAL_BYTES) {
            val kb = total / 1024.0
            return Result.failure(
                IllegalArgumentException(
                    String.format("写入后 mods/ 总计 %.1f KiB，超过相机 600 KiB 硬上限", kb)
                )
            )
        }
        return Result.success(ModsQuotaSummary(fileCount = count, totalBytes = total))
    }

    fun validateZvcBinContent(bytes: ByteArray, fileName: String = ""): Result<Unit> {
        val label = if (fileName.isNotBlank()) "「$fileName」" else "该滤镜包"
        if (bytes.size < MIN_ZVC_BYTES) {
            return Result.failure(IllegalArgumentException("$label 过小（需 >= $MIN_ZVC_BYTES B）"))
        }
        if (bytes.size > MAX_ZVC_BYTES) {
            return Result.failure(IllegalArgumentException("$label 超过 512 KiB 滤镜包上限"))
        }
        if (!hasZvLook01Magic(bytes)) {
            return Result.failure(IllegalArgumentException("$label 缺少 ZVLOOK01 滤镜文件头"))
        }
        return Result.success(Unit)
    }

    fun validateSoundBinContent(bytes: ByteArray, fileName: String = ""): Result<Unit> {
        val label = if (fileName.isNotBlank()) "「$fileName」" else "该快门音文件"
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("$label 为空文件"))
        }
        if (bytes.size > MAX_SOUND_BYTES) {
            return Result.failure(IllegalArgumentException("$label 超过 ${MAX_SOUND_BYTES} B（0x7300）快门音上限"))
        }
        if (bytes.size % SOUND_FRAME_BYTES != 0) {
            return Result.failure(IllegalArgumentException("$label 大小不是 32 字节帧的整数倍，不是有效的 24kHz ADPCM 音频"))
        }
        return Result.success(Unit)
    }

    fun validateBinContentForDir(targetDirName: String, bytes: ByteArray, fileName: String = ""): Result<Unit> {
        return if (targetDirName.equals(ZVC_DIR, ignoreCase = true)) {
            validateZvcBinContent(bytes, fileName)
        } else {
            validateSoundBinContent(bytes, fileName)
        }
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
                        "已开启原厂安全模式（A7C_OFF），${A7cPluginProtocol.COLD_BOOT_HINT}"
                    } else {
                        val existing = findChildFileCaseInsensitive(rootDir, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        if (existing != null && existing.exists() && !existing.delete()) {
                            throw IOException("无法删除 A7C_OFF，请检查 SD 卡写保护")
                        }
                        val verify = findChildFileCaseInsensitive(rootDir, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        if (verify != null && verify.exists()) {
                            throw IOException("删除 A7C_OFF 后校验失败")
                        }
                        "已恢复插件模式（已移除 A7C_OFF），${A7cPluginProtocol.COLD_BOOT_HINT}"
                    }
                },
                safAction = { rootDoc ->
                    if (enableSafeMode) {
                        val existing = findDocFileCaseInsensitive(rootDoc, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        val target = existing ?: rootDoc.createFile("application/octet-stream", A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                            ?: throw IOException("无法在 SD 卡根目录创建 A7C_OFF")
                        writeEmptySyncedSaf(target.uri)
                        verifySafWrittenFile(target, A7cPluginProtocol.SAFE_MODE_FLAG_FILE, 0L)
                        "已开启原厂安全模式（A7C_OFF），${A7cPluginProtocol.COLD_BOOT_HINT}"
                    } else {
                        val existing = findDocFileCaseInsensitive(rootDoc, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        if (existing != null && existing.exists() && !existing.delete()) {
                            throw IOException("无法删除 A7C_OFF，请确认已授予写入权限")
                        }
                        val verify = findDocFileCaseInsensitive(rootDoc, A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                        if (verify != null && verify.exists()) {
                            throw IOException("删除 A7C_OFF 后校验失败")
                        }
                        "已恢复插件模式（已移除 A7C_OFF），${A7cPluginProtocol.COLD_BOOT_HINT}"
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
        val modBytes = readUriBytesBounded(sourceUri, A7cPluginProtocol.MAX_MOD_BYTES).getOrElse { err ->
            return@withContext PluginOperationResult(false, err.message ?: "读取 $validName 失败")
        }
        A7cPluginProtocol.validateSmodContent(modBytes, validName).onFailure { err ->
            return@withContext PluginOperationResult(false, err.message ?: "无效的 SMOD 插件文件")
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
                    val existingMods = listModFilesPairs(modsDir)
                    val existing = findChildFileCaseInsensitive(modsDir, validName)
                    if (existing != null && !overwrite) {
                        throw IOException("已存在同名文件：$validName")
                    }
                    A7cPluginProtocol.validateModsQuotaAfterChange(
                        existingMods = existingMods,
                        incomingMods = listOf(validName to modBytes.size.toLong())
                    ).getOrThrow()

                    writeBytesToFileStrict(modsDir, validName, modBytes)
                    val prefix = if (existing != null) "已覆盖更新 $validName" else "已导入 $validName"
                    "$prefix，${A7cPluginProtocol.COLD_BOOT_HINT}"
                },
                safAction = { rootDoc ->
                    val modsDoc = findDocDirCaseInsensitive(rootDoc, A7cPluginProtocol.MODS_DIR)
                        ?: rootDoc.createDirectory(A7cPluginProtocol.MODS_DIR)
                        ?: throw IOException("无法创建 mods/ 目录")
                    val existingMods = listDocModFilesPairs(modsDoc)
                    val existing = findDocFileCaseInsensitive(modsDoc, validName)
                    if (existing != null && !overwrite) {
                        throw IOException("已存在同名文件：$validName")
                    }
                    A7cPluginProtocol.validateModsQuotaAfterChange(
                        existingMods = existingMods,
                        incomingMods = listOf(validName to modBytes.size.toLong())
                    ).getOrThrow()

                    writeBytesToSafStrict(modsDoc, validName, modBytes)
                    val prefix = if (existing != null) "已覆盖更新 $validName" else "已导入 $validName"
                    "$prefix，${A7cPluginProtocol.COLD_BOOT_HINT}"
                }
            )
        }
    }

    /**
     * Atomically backs up current `SD:/mods/` to phone-local storage (if [backupStore] is provided),
     * validates SMOD content & camera 16-file / 600 KiB hard quota, writes all [modFiles], and
     * removes user-confirmed [deleteObsoleteNames] in a single OTG/OS write handoff.
     */
    suspend fun importModBytesBatch(
        modFiles: List<Pair<String, ByteArray>>,
        tagLabel: String,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        deleteObsoleteNames: Set<String> = emptySet(),
        backupStore: A7cModsBackupStore? = null,
        backupVolumeLabel: String = "",
        previousInstalledTag: String? = null
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        if (modFiles.isEmpty()) {
            return@withContext PluginOperationResult(false, "没有可写入的 .mod 文件")
        }
        val validated = mutableListOf<Pair<String, ByteArray>>()
        for ((rawName, bytes) in modFiles) {
            val validName = A7cPluginProtocol.validateModFileName(rawName).getOrElse { err ->
                return@withContext PluginOperationResult(false, err.message ?: "无效插件名：$rawName")
            }
            A7cPluginProtocol.validateSmodContent(bytes, validName).onFailure { err ->
                return@withContext PluginOperationResult(false, err.message ?: "无效插件文件：$validName")
            }
            validated.add(validName to bytes)
        }
        // Hard guard: never delete protected core mods even if passed in
        val safeDeletes = deleteObsoleteNames.filterNot { A7cPluginProtocol.isProtectedCoreMod(it) }.toSet()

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
                    val existingMods = listModFilesPairs(modsDir)
                    A7cPluginProtocol.validateModsQuotaAfterChange(
                        existingMods = existingMods,
                        incomingMods = validated.map { it.first to it.second.size.toLong() },
                        deleteNames = safeDeletes
                    ).getOrThrow()

                    // Backup current mods/ to phone local store before touching SD card
                    if (backupStore != null) {
                        val currentModBytes = readAllModsFromFileDir(modsDir)
                        if (currentModBytes.isNotEmpty()) {
                            backupStore.saveBackupAtomic(
                                volumeLabel = backupVolumeLabel.ifBlank { rootDir.name.ifBlank { "SD 卡" } },
                                previousTag = previousInstalledTag,
                                modEntries = currentModBytes
                            )
                        }
                    }

                    for ((fileName, bytes) in validated) {
                        writeBytesToFileStrict(modsDir, fileName, bytes)
                    }

                    var removedCount = 0
                    for (obsolete in safeDeletes) {
                        val target = findChildFileCaseInsensitive(modsDir, obsolete)
                        if (target != null && target.isFile && target.delete()) {
                            removedCount++
                        }
                    }

                    val cleanSuffix = if (removedCount > 0) "、清理 $removedCount 个旧模块" else ""
                    "已更新至 $tagLabel（写入 ${validated.size} 个 .mod$cleanSuffix），${A7cPluginProtocol.COLD_BOOT_HINT}"
                },
                safAction = { rootDoc ->
                    val modsDoc = findDocDirCaseInsensitive(rootDoc, A7cPluginProtocol.MODS_DIR)
                        ?: rootDoc.createDirectory(A7cPluginProtocol.MODS_DIR)
                        ?: throw IOException("无法创建 mods/ 目录")
                    val existingMods = listDocModFilesPairs(modsDoc)
                    A7cPluginProtocol.validateModsQuotaAfterChange(
                        existingMods = existingMods,
                        incomingMods = validated.map { it.first to it.second.size.toLong() },
                        deleteNames = safeDeletes
                    ).getOrThrow()

                    if (backupStore != null) {
                        val currentModBytes = readAllModsFromSafDir(modsDoc)
                        if (currentModBytes.isNotEmpty()) {
                            backupStore.saveBackupAtomic(
                                volumeLabel = backupVolumeLabel.ifBlank { rootDoc.name.orEmpty().ifBlank { "SD 卡" } },
                                previousTag = previousInstalledTag,
                                modEntries = currentModBytes
                            )
                        }
                    }

                    for ((fileName, bytes) in validated) {
                        writeBytesToSafStrict(modsDoc, fileName, bytes)
                    }

                    var removedCount = 0
                    for (obsolete in safeDeletes) {
                        val target = findDocFileCaseInsensitive(modsDoc, obsolete)
                        if (target != null && target.isFile && target.delete()) {
                            removedCount++
                        }
                    }

                    val cleanSuffix = if (removedCount > 0) "、清理 $removedCount 个旧模块" else ""
                    "已更新至 $tagLabel（写入 ${validated.size} 个 .mod$cleanSuffix），${A7cPluginProtocol.COLD_BOOT_HINT}"
                }
            )
        }
    }

    /**
     * Restores `SD:/mods/` from a phone-local backup snapshot, removing newer extra `.mod` files
     * not present in the backup (never deleting protected core mods unless overwritten by backup).
     */
    suspend fun restoreModsFromBackup(
        backupFiles: List<Pair<String, ByteArray>>,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        if (backupFiles.isEmpty()) {
            return@withContext PluginOperationResult(false, "手机端备份为空，无法回滚")
        }
        val validated = mutableListOf<Pair<String, ByteArray>>()
        for ((rawName, bytes) in backupFiles) {
            val validName = A7cPluginProtocol.validateModFileName(rawName).getOrElse { err ->
                return@withContext PluginOperationResult(false, err.message ?: "备份文件异常：$rawName")
            }
            A7cPluginProtocol.validateSmodContent(bytes, validName).onFailure { err ->
                return@withContext PluginOperationResult(false, "备份校验失败：${err.message}")
            }
            validated.add(validName to bytes)
        }
        val targetNamesLower = validated.map { it.first.lowercase() }.toSet()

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
                    val existingMods = listModFilesPairs(modsDir)
                    val toRemove = existingMods.map { it.first }
                        .filter { it.lowercase() !in targetNamesLower && !A7cPluginProtocol.isProtectedCoreMod(it) }
                        .toSet()

                    A7cPluginProtocol.validateModsQuotaAfterChange(
                        existingMods = existingMods,
                        incomingMods = validated.map { it.first to it.second.size.toLong() },
                        deleteNames = toRemove
                    ).getOrThrow()

                    for ((fileName, bytes) in validated) {
                        writeBytesToFileStrict(modsDir, fileName, bytes)
                    }
                    for (extra in toRemove) {
                        findChildFileCaseInsensitive(modsDir, extra)?.delete()
                    }
                    "已回滚至上一版备份（恢复 ${validated.size} 个 .mod），${A7cPluginProtocol.COLD_BOOT_HINT}"
                },
                safAction = { rootDoc ->
                    val modsDoc = findDocDirCaseInsensitive(rootDoc, A7cPluginProtocol.MODS_DIR)
                        ?: rootDoc.createDirectory(A7cPluginProtocol.MODS_DIR)
                        ?: throw IOException("无法创建 mods/ 目录")
                    val existingMods = listDocModFilesPairs(modsDoc)
                    val toRemove = existingMods.map { it.first }
                        .filter { it.lowercase() !in targetNamesLower && !A7cPluginProtocol.isProtectedCoreMod(it) }
                        .toSet()

                    A7cPluginProtocol.validateModsQuotaAfterChange(
                        existingMods = existingMods,
                        incomingMods = validated.map { it.first to it.second.size.toLong() },
                        deleteNames = toRemove
                    ).getOrThrow()

                    for ((fileName, bytes) in validated) {
                        writeBytesToSafStrict(modsDoc, fileName, bytes)
                    }
                    for (extra in toRemove) {
                        findDocFileCaseInsensitive(modsDoc, extra)?.delete()
                    }
                    "已回滚至上一版备份（恢复 ${validated.size} 个 .mod），${A7cPluginProtocol.COLD_BOOT_HINT}"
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
        if (A7cPluginProtocol.isProtectedCoreMod(fileName)) {
            return@withContext PluginOperationResult(
                success = false,
                message = "「$fileName」为核心基础模块，受保护不允许删除"
            )
        }
        OtgThumbnailLoader.withHighPriorityOtg {
            deleteFromSubdirLocked(
                subDirName = A7cPluginProtocol.MODS_DIR,
                fileName = fileName,
                appendColdBootHint = true,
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
        val maxLimit = if (targetDirName.equals(A7cPluginProtocol.ZVC_DIR, ignoreCase = true)) {
            A7cPluginProtocol.MAX_ZVC_BYTES
        } else {
            A7cPluginProtocol.MAX_SOUND_BYTES
        }
        val binBytes = readUriBytesBounded(sourceUri, maxLimit).getOrElse { err ->
            return@withContext PluginOperationResult(false, err.message ?: "读取 $validName 失败")
        }
        A7cPluginProtocol.validateBinContentForDir(targetDirName, binBytes, validName).onFailure { err ->
            return@withContext PluginOperationResult(false, err.message ?: "文件内容不符合规范")
        }

        importBinBytesBatch(
            targetDirName = targetDirName,
            binFiles = listOf(validName to binBytes),
            overwrite = overwrite,
            isUsbDirectActive = isUsbDirectActive,
            autoDir = autoDir,
            treeUri = treeUri,
            folderName = folderName
        )
    }

    suspend fun importBinUrisBatch(
        targetDirName: String,
        sourceEntries: List<Pair<Uri, String>>,
        overwrite: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        if (sourceEntries.isEmpty()) {
            return@withContext PluginOperationResult(false, "未选择任何 .bin 文件")
        }
        val maxLimit = if (targetDirName.equals(A7cPluginProtocol.ZVC_DIR, ignoreCase = true)) {
            A7cPluginProtocol.MAX_ZVC_BYTES
        } else {
            A7cPluginProtocol.MAX_SOUND_BYTES
        }
        val prepared = ArrayList<Pair<String, ByteArray>>(sourceEntries.size)
        for ((uri, rawName) in sourceEntries) {
            val validName = A7cPluginProtocol.validateBinImportFileName(rawName).getOrElse { err ->
                return@withContext PluginOperationResult(false, err.message ?: "无效文件名：$rawName")
            }
            val bytes = readUriBytesBounded(uri, maxLimit).getOrElse { err ->
                return@withContext PluginOperationResult(false, err.message ?: "读取 $validName 失败")
            }
            A7cPluginProtocol.validateBinContentForDir(targetDirName, bytes, validName).onFailure { err ->
                return@withContext PluginOperationResult(false, err.message ?: "文件校验失败：$validName")
            }
            prepared.add(validName to bytes)
        }
        importBinBytesBatch(
            targetDirName = targetDirName,
            binFiles = prepared,
            overwrite = overwrite,
            isUsbDirectActive = isUsbDirectActive,
            autoDir = autoDir,
            treeUri = treeUri,
            folderName = folderName
        )
    }

    suspend fun importBinBytesBatch(
        targetDirName: String,
        binFiles: List<Pair<String, ByteArray>>,
        overwrite: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        if (binFiles.isEmpty()) {
            return@withContext PluginOperationResult(false, "没有可写入的 .bin 文件")
        }
        val validated = ArrayList<Pair<String, ByteArray>>(binFiles.size)
        for ((rawName, bytes) in binFiles) {
            val validName = A7cPluginProtocol.validateBinImportFileName(rawName).getOrElse { err ->
                return@withContext PluginOperationResult(false, err.message ?: "无效的 .bin 文件名：$rawName")
            }
            A7cPluginProtocol.validateBinContentForDir(targetDirName, bytes, validName).onFailure { err ->
                return@withContext PluginOperationResult(false, err.message ?: "文件校验失败：$validName")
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
                    val subDir = findChildDirCaseInsensitive(rootDir, targetDirName)
                        ?: File(rootDir, targetDirName).also {
                            if (!it.mkdirs() && !it.isDirectory) {
                                throw IOException("自动创建目录 $targetDirName/ 失败")
                            }
                        }
                    if (!overwrite) {
                        for ((fileName, _) in validated) {
                            if (findChildFileCaseInsensitive(subDir, fileName) != null) {
                                throw IOException("已存在同名文件：$fileName")
                            }
                        }
                    }
                    var overwrittenCount = 0
                    for ((fileName, bytes) in validated) {
                        if (findChildFileCaseInsensitive(subDir, fileName) != null) overwrittenCount++
                        writeBytesToFileStrict(subDir, fileName, bytes)
                    }
                    formatBinBatchSuccessMessage(validated.size, validated.first().first, overwrittenCount, targetDirName)
                },
                safAction = { rootDoc ->
                    val subDoc = findDocDirCaseInsensitive(rootDoc, targetDirName)
                        ?: rootDoc.createDirectory(targetDirName)
                        ?: throw IOException("自动创建目录 $targetDirName/ 失败")
                    if (!overwrite) {
                        for ((fileName, _) in validated) {
                            if (findDocFileCaseInsensitive(subDoc, fileName) != null) {
                                throw IOException("已存在同名文件：$fileName")
                            }
                        }
                    }
                    var overwrittenCount = 0
                    for ((fileName, bytes) in validated) {
                        if (findDocFileCaseInsensitive(subDoc, fileName) != null) overwrittenCount++
                        writeBytesToSafStrict(subDoc, fileName, bytes)
                    }
                    formatBinBatchSuccessMessage(validated.size, validated.first().first, overwrittenCount, targetDirName)
                }
            )
        }
    }

    suspend fun deleteBinFilesBatch(
        targetDirName: String,
        fileNames: List<String>,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        if (fileNames.isEmpty()) {
            return@withContext PluginOperationResult(false, "未指定待删除文件")
        }
        OtgThumbnailLoader.withHighPriorityOtg {
            executeWriteLocked(
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                fileAction = { rootDir ->
                    val subDir = findChildDirCaseInsensitive(rootDir, targetDirName)
                        ?: throw IOException("未找到目录 $targetDirName/")
                    var deleted = 0
                    for (name in fileNames) {
                        val target = findChildFileCaseInsensitive(subDir, name)
                        if (target != null && target.delete()) {
                            deleted++
                        }
                    }
                    if (deleted == 0) {
                        throw IOException("未找到可删除的文件")
                    }
                    val label = if (deleted == 1) "已卸载 ${fileNames.first()}" else "已卸载 $deleted 个文件"
                    "$label，${A7cPluginProtocol.COLD_BOOT_HINT}"
                },
                safAction = { rootDoc ->
                    val subDoc = findDocDirCaseInsensitive(rootDoc, targetDirName)
                        ?: throw IOException("未找到目录 $targetDirName/")
                    var deleted = 0
                    for (name in fileNames) {
                        val target = findDocFileCaseInsensitive(subDoc, name)
                        if (target != null && target.delete()) {
                            deleted++
                        }
                    }
                    if (deleted == 0) {
                        throw IOException("未找到可删除的文件")
                    }
                    val label = if (deleted == 1) "已卸载 ${fileNames.first()}" else "已卸载 $deleted 个文件"
                    "$label，${A7cPluginProtocol.COLD_BOOT_HINT}"
                }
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
                    "已重命名为 $normalizedNew，${A7cPluginProtocol.COLD_BOOT_HINT}"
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
                    "已重命名为 $normalizedNew，${A7cPluginProtocol.COLD_BOOT_HINT}"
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
                appendColdBootHint = true,
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName
            )
        }
    }

    // ── Internal locked helpers ──────────────────────────────────────────────────────────

    private fun formatBinBatchSuccessMessage(
        count: Int,
        firstName: String,
        overwrittenCount: Int,
        targetDirName: String
    ): String {
        val core = when {
            count == 1 && overwrittenCount > 0 -> "已覆盖更新 $targetDirName/$firstName"
            count == 1 -> "已导入 $targetDirName/$firstName"
            overwrittenCount > 0 -> "已写入 $count 个文件到 $targetDirName/（含覆盖 $overwrittenCount 个）"
            else -> "已批量导入 $count 个文件到 $targetDirName/"
        }
        return "$core，${A7cPluginProtocol.COLD_BOOT_HINT}"
    }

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

        val cleanVolumeLabel = session.displayLabel
            .substringBefore(" · USB")
            .trim()
            .ifBlank { "SD 卡" }

        if (!A7cPluginProtocol.hasModsDirectory(rootDirNames)) {
            return A7cPluginCardSnapshot(
                connectionStatus = PluginCardConnectionStatus.STANDARD_CARD,
                channel = PluginAccessChannel.USB_DIRECT,
                volumeLabel = cleanVolumeLabel
            )
        }

        val modsNode = rootEntries.firstOrNull { it.isDirectory && it.name.equals(A7cPluginProtocol.MODS_DIR, ignoreCase = true) }
        val zvcNode = rootEntries.firstOrNull { it.isDirectory && it.name.equals(A7cPluginProtocol.ZVC_DIR, ignoreCase = true) }
        val soundsNode = rootEntries.firstOrNull { it.isDirectory && it.name.equals(A7cPluginProtocol.SOUNDS_DIR, ignoreCase = true) }

        val modFiles = modsNode?.let { dir ->
            runCatching { fs.listNodeChildren(dir) }.getOrDefault(emptyList())
                .filter { !it.isDirectory && !it.name.startsWith(".") && it.name.lowercase().endsWith(".mod") }
                .map { node ->
                    val bytes = if (node.sizeBytes in 1L..A7cPluginProtocol.MAX_MOD_BYTES.toLong()) {
                        runCatching {
                            fs.openInputStream(node, strictVerify = false).use { it.readBytes() }
                        }.getOrNull()
                    } else null
                    buildModEntry(
                        name = node.name,
                        sizeBytes = node.sizeBytes.coerceAtLeast(0L),
                        lastModifiedMillis = node.lastModifiedMillis,
                        bytes = bytes
                    )
                }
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
                    val size = node.sizeBytes.coerceAtLeast(0L)
                    PluginFileEntry(
                        name = node.name,
                        sizeBytes = size,
                        lastModifiedMillis = node.lastModifiedMillis,
                        hasZvLookHeader = magicOk,
                        isFormatValid = magicOk && size in A7cPluginProtocol.MIN_ZVC_BYTES.toLong()..A7cPluginProtocol.MAX_ZVC_BYTES.toLong()
                    )
                }
                .sortedBy { it.name.lowercase() }
        }.orEmpty()

        val soundFiles = soundsNode?.let { dir ->
            runCatching { fs.listNodeChildren(dir) }.getOrDefault(emptyList())
                .filter { !it.isDirectory && !it.name.startsWith(".") && it.name.lowercase().endsWith(".bin") }
                .map { node ->
                    val size = node.sizeBytes.coerceAtLeast(0L)
                    PluginFileEntry(
                        name = node.name,
                        sizeBytes = size,
                        lastModifiedMillis = node.lastModifiedMillis,
                        isFormatValid = size in 1L..A7cPluginProtocol.MAX_SOUND_BYTES.toLong() &&
                            size % A7cPluginProtocol.SOUND_FRAME_BYTES == 0L
                    )
                }
                .sortedBy { it.name.lowercase() }
        }.orEmpty()

        return A7cPluginCardSnapshot(
            connectionStatus = PluginCardConnectionStatus.PLUGIN_CARD,
            channel = PluginAccessChannel.USB_DIRECT,
            volumeLabel = cleanVolumeLabel,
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
            .map { f ->
                val size = f.length().coerceAtLeast(0L)
                val bytes = if (size in 1L..A7cPluginProtocol.MAX_MOD_BYTES.toLong()) {
                    runCatching { f.readBytes() }.getOrNull()
                } else null
                buildModEntry(
                    name = f.name,
                    sizeBytes = size,
                    lastModifiedMillis = f.lastModified(),
                    bytes = bytes
                )
            }
            .sortedBy { it.name.lowercase() }

        val zvcFiles = zvcDir?.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && it.name.lowercase().endsWith(".bin") }
            .map { f ->
                val size = f.length().coerceAtLeast(0L)
                val magicOk = if (size >= 8L) {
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
                    sizeBytes = size,
                    lastModifiedMillis = f.lastModified(),
                    hasZvLookHeader = magicOk,
                    isFormatValid = magicOk && size in A7cPluginProtocol.MIN_ZVC_BYTES.toLong()..A7cPluginProtocol.MAX_ZVC_BYTES.toLong()
                )
            }
            .sortedBy { it.name.lowercase() }

        val soundFiles = soundsDir?.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && it.name.lowercase().endsWith(".bin") }
            .map { f ->
                val size = f.length().coerceAtLeast(0L)
                PluginFileEntry(
                    name = f.name,
                    sizeBytes = size,
                    lastModifiedMillis = f.lastModified(),
                    isFormatValid = size in 1L..A7cPluginProtocol.MAX_SOUND_BYTES.toLong() &&
                        size % A7cPluginProtocol.SOUND_FRAME_BYTES == 0L
                )
            }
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
                val name = doc.name.orEmpty()
                val size = doc.length().coerceAtLeast(0L)
                val bytes = if (size in 1L..A7cPluginProtocol.MAX_MOD_BYTES.toLong()) {
                    runCatching {
                        context.contentResolver.openInputStream(doc.uri)?.use { it.readBytes() }
                    }.getOrNull()
                } else null
                buildModEntry(
                    name = name,
                    sizeBytes = size,
                    lastModifiedMillis = doc.lastModified(),
                    bytes = bytes
                )
            }
            .sortedBy { it.name.lowercase() }

        val zvcFiles = zvcDoc?.listFiles().orEmpty()
            .filter { doc ->
                val n = doc.name
                doc.isFile && n != null && !n.startsWith(".") && n.lowercase().endsWith(".bin")
            }
            .map { doc ->
                val size = doc.length().coerceAtLeast(0L)
                val magicOk = if (size >= 8L) {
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
                    sizeBytes = size,
                    lastModifiedMillis = doc.lastModified(),
                    hasZvLookHeader = magicOk,
                    isFormatValid = magicOk && size in A7cPluginProtocol.MIN_ZVC_BYTES.toLong()..A7cPluginProtocol.MAX_ZVC_BYTES.toLong()
                )
            }
            .sortedBy { it.name.lowercase() }

        val soundFiles = soundsDoc?.listFiles().orEmpty()
            .filter { doc ->
                val n = doc.name
                doc.isFile && n != null && !n.startsWith(".") && n.lowercase().endsWith(".bin")
            }
            .map { doc ->
                val size = doc.length().coerceAtLeast(0L)
                PluginFileEntry(
                    name = doc.name.orEmpty(),
                    sizeBytes = size,
                    lastModifiedMillis = doc.lastModified(),
                    isFormatValid = size in 1L..A7cPluginProtocol.MAX_SOUND_BYTES.toLong() &&
                        size % A7cPluginProtocol.SOUND_FRAME_BYTES == 0L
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

    private fun buildModEntry(
        name: String,
        sizeBytes: Long,
        lastModifiedMillis: Long,
        bytes: ByteArray?
    ): PluginFileEntry {
        val sha = if (bytes != null && bytes.isNotEmpty()) sha256Hex(bytes) else ""
        val valid = if (bytes != null) {
            A7cPluginProtocol.validateSmodContent(bytes, name).isSuccess
        } else {
            sizeBytes in A7cPluginProtocol.MIN_MOD_BYTES.toLong()..A7cPluginProtocol.MAX_MOD_BYTES.toLong()
        }
        return PluginFileEntry(
            name = name,
            sizeBytes = sizeBytes,
            lastModifiedMillis = lastModifiedMillis,
            sha256 = sha,
            isProtectedCore = A7cPluginProtocol.isProtectedCoreMod(name),
            isSoftSkin = A7cPluginProtocol.isSoftSkinMod(name),
            isFormatValid = valid
        )
    }

    private suspend fun deleteFromSubdirLocked(
        subDirName: String,
        fileName: String,
        appendColdBootHint: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): PluginOperationResult {
        val suffix = if (appendColdBootHint) "，${A7cPluginProtocol.COLD_BOOT_HINT}" else ""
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
                "已删除 $fileName$suffix"
            },
            safAction = { rootDoc ->
                val subDoc = findDocDirCaseInsensitive(rootDoc, subDirName)
                    ?: throw IOException("未找到目录 $subDirName/")
                val target = findDocFileCaseInsensitive(subDoc, fileName)
                    ?: throw IOException("未找到文件 $fileName")
                if (!target.delete()) {
                    throw IOException("删除失败，请确认已授予写入权限")
                }
                "已删除 $fileName$suffix"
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

    private fun readUriBytesBounded(uri: Uri, maxBytes: Int): Result<ByteArray> = runCatching {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("无法读取所选文件")
        input.use { src ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = src.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw IOException("文件体积超过限制（上限 ${maxBytes / 1024} KiB）")
                }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }

    private fun writeBytesToFileStrict(parentDir: File, fileName: String, bytes: ByteArray) {
        val existing = findChildFileCaseInsensitive(parentDir, fileName)
        val target = if (existing != null && existing.name == fileName) {
            existing
        } else {
            if (existing != null && !existing.delete()) {
                throw IOException("无法覆盖旧文件：$fileName")
            }
            File(parentDir, fileName)
        }
        FileOutputStream(target, false).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        if (bytes.isEmpty() || !target.exists() || target.length() != bytes.size.toLong()) {
            throw IOException("写入 $fileName 后长度校验失败")
        }
    }

    private fun writeBytesToSafStrict(parentDoc: DocumentFile, fileName: String, bytes: ByteArray) {
        val existing = findDocFileCaseInsensitive(parentDoc, fileName)
        if (existing != null && !existing.delete()) {
            throw IOException("无法覆盖旧文件：$fileName")
        }
        val created = parentDoc.createFile("application/octet-stream", fileName)
            ?: throw IOException("无法创建目标文件：$fileName")
        writeBytesToSafSynced(bytes, created.uri)
        verifySafWrittenFile(created, fileName, bytes.size.toLong())
    }

    /**
     * Verifies SAF written file length and guards against Android SAF providers that silently
     * append an extra `.bin` suffix (e.g. `AspectCrop.mod.bin`).
     */
    private fun verifySafWrittenFile(created: DocumentFile, expectedName: String, expectedSize: Long) {
        val actualName = created.name
        if (actualName != null && !actualName.equals(expectedName, ignoreCase = true)) {
            val fixed = runCatching { created.renameTo(expectedName) }.getOrDefault(false)
            if (!fixed) {
                runCatching { created.delete() }
                throw IOException("系统自动追加了异常后缀（$actualName），已中止写入以避免相机识别失败")
            }
        }
        val actualLength = created.length()
        if (!created.exists() || actualLength != expectedSize) {
            runCatching { created.delete() }
            throw IOException("写入 $expectedName 后长度校验失败（实际 $actualLength B / 预期 $expectedSize B）")
        }
    }

    private fun listModFilesPairs(modsDir: File): List<Pair<String, Long>> {
        return modsDir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && it.name.lowercase().endsWith(".mod") }
            .map { it.name to it.length().coerceAtLeast(0L) }
    }

    private fun listDocModFilesPairs(modsDoc: DocumentFile): List<Pair<String, Long>> {
        return modsDoc.listFiles()
            .filter { doc ->
                val n = doc.name
                doc.isFile && n != null && !n.startsWith(".") && n.lowercase().endsWith(".mod")
            }
            .map { doc -> doc.name.orEmpty() to doc.length().coerceAtLeast(0L) }
    }

    private fun readAllModsFromFileDir(modsDir: File): List<Pair<String, ByteArray>> {
        return modsDir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.startsWith(".") && it.name.lowercase().endsWith(".mod") }
            .sortedBy { it.name.lowercase() }
            .mapNotNull { file ->
                if (file.length() in 1L..A7cPluginProtocol.MAX_MOD_BYTES.toLong()) {
                    runCatching { file.name to file.readBytes() }.getOrNull()
                } else null
            }
    }

    private fun readAllModsFromSafDir(modsDoc: DocumentFile): List<Pair<String, ByteArray>> {
        return modsDoc.listFiles()
            .filter { doc ->
                val n = doc.name
                doc.isFile && n != null && !n.startsWith(".") && n.lowercase().endsWith(".mod")
            }
            .sortedBy { it.name.orEmpty().lowercase() }
            .mapNotNull { doc ->
                val n = doc.name ?: return@mapNotNull null
                if (doc.length() in 1L..A7cPluginProtocol.MAX_MOD_BYTES.toLong()) {
                    runCatching {
                        context.contentResolver.openInputStream(doc.uri)?.use { n to it.readBytes() }
                    }.getOrNull()
                } else null
            }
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

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    private fun readFullyUpTo(input: InputStream, buf: ByteArray): Int {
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
