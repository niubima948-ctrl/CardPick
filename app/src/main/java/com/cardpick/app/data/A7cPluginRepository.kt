package com.cardpick.app.data

import android.content.Context
import androidx.annotation.StringRes
import com.cardpick.app.R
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

enum class PluginAccessChannel(@StringRes val labelRes: Int, private val fallbackLabel: String) {
    NONE(R.string.plugin_channel_none, "未连接"),
    USB_DIRECT(R.string.plugin_channel_usb_direct, "USB 直连"),
    FILE_SYSTEM(R.string.plugin_channel_fs, "系统挂载"),
    SAF(R.string.plugin_channel_saf, "目录授权");

    val label: String get() = AppStrings.get(labelRes, fallbackLabel)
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
    val volumeId: String? = null,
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
    const val OPENGATE_MOD_NAME = "OpenGate32.mod"
    const val NATIVE_T_MOD_NAME = "NativeT.mod"
    const val FORBIDDEN_OPENGATE_CHECK_MOD_NAME = "OpenGateCheck.mod"
    val PROTECTED_CORE_MODS: Set<String> = setOf("MenuTouchFull.mod", "LookPicker.mod")
    val EXPERIMENTAL_MOD_NAMES: Set<String> = setOf(OPENGATE_MOD_NAME, SOFT_SKIN_MOD_NAME, NATIVE_T_MOD_NAME)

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

    fun coldBootHint(): String = AppStrings.get(R.string.plugin_cold_boot_hint, COLD_BOOT_HINT)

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

    fun isOpenGateMod(fileName: String): Boolean {
        return fileName.trim().equals(OPENGATE_MOD_NAME, ignoreCase = true)
    }

    fun isNativeTMod(fileName: String): Boolean {
        return fileName.trim().equals(NATIVE_T_MOD_NAME, ignoreCase = true)
    }

    fun isForbiddenOpenGateCheckMod(fileName: String): Boolean {
        return fileName.trim().equals(FORBIDDEN_OPENGATE_CHECK_MOD_NAME, ignoreCase = true)
    }

    fun isExperimentalMod(fileName: String): Boolean {
        val trimmed = fileName.trim()
        return EXPERIMENTAL_MOD_NAMES.any { it.equals(trimmed, ignoreCase = true) }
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
        val label = if (fileName.isNotBlank()) fileName else ".mod"
        if (bytes.size < MIN_MOD_BYTES) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_incomplete, "%1\$s 长度不足 68 字节，不是有效的 SMOD 插件", label)))
        }
        if (bytes.size > MAX_MOD_BYTES) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_too_large, "%1\$s 体积超过 600 KiB 相机硬上限", label)))
        }
        for (i in SMOD_MAGIC.indices) {
            if (bytes[i] != SMOD_MAGIC[i]) {
                return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_bad_header, "%1\$s 缺少 SMOD 文件头标识", label)))
            }
        }
        val version = readU32Le(bytes, 4)
        if (version != 1L && version != 2L) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_bad_ver, "%1\$s SMOD 版本不受支持（仅支持 v1/v2）", label)))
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
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_bad_code, "%1\$s 代码段长度异常（需 > 0 且为 4 字节整数倍）", label)))
        }
        if (hookCount > MAX_SMOD_HOOK_COUNT.toLong()) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_too_many_hooks, "%1\$s 钩子数量超限（上限 %2\$d）", label, MAX_SMOD_HOOK_COUNT)))
        }
        val codeOffset = MIN_MOD_BYTES.toLong() + hookCount * SMOD_HOOK_ENTRY_BYTES.toLong()
        val requiredSize = codeOffset + codeSize
        if (bytes.size.toLong() < requiredSize) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_truncated, "%1\$s 文件被截断或损坏", label)))
        }
        val computedFnv = computeFnv1a32(bytes, codeOffset.toInt(), codeSize.toInt())
        if (computedFnv != headerFnv) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_bad_hash, "%1\$s 代码区 FNV-1a 校验失败，文件可能已损坏", label)))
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
                IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_count_limit, "写入后 mods/ 将达 %1\$d 个文件，超过相机 %2\$d 个硬上限", count, MAX_MOD_COUNT))
            )
        }
        if (total > MAX_MODS_TOTAL_BYTES) {
            val kbStr = String.format(java.util.Locale.US, "%.1f", total / 1024.0)
            return Result.failure(
                IllegalArgumentException(
                    AppStrings.get(R.string.plugin_val_mod_size_limit, "写入后 mods/ 总计 %1\$s KiB，超过相机 600 KiB 硬上限", kbStr)
                )
            )
        }
        return Result.success(ModsQuotaSummary(fileCount = count, totalBytes = total))
    }

    fun validateZvcBinContent(bytes: ByteArray, fileName: String = ""): Result<Unit> {
        val label = if (fileName.isNotBlank()) fileName else ".bin"
        if (bytes.size < MIN_ZVC_BYTES) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_zvc_small, "%1\$s 过小", label)))
        }
        if (bytes.size > MAX_ZVC_BYTES) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_zvc_large, "%1\$s 超过 512 KiB 滤镜包上限", label)))
        }
        if (!hasZvLook01Magic(bytes)) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_zvc_header, "%1\$s 缺少 ZVLOOK01 滤镜文件头", label)))
        }
        return Result.success(Unit)
    }

    fun validateSoundBinContent(bytes: ByteArray, fileName: String = ""): Result<Unit> {
        val label = if (fileName.isNotBlank()) fileName else ".bin"
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_sound_empty, "%1\$s 为空文件", label)))
        }
        if (bytes.size > MAX_SOUND_BYTES) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_sound_large, "%1\$s 超过快门音上限", label)))
        }
        if (bytes.size % SOUND_FRAME_BYTES != 0) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_sound_format, "%1\$s 不是有效的 24kHz ADPCM 音频", label)))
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
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_name_empty, "文件名不能为空")))
        }
        if (!trimmed.lowercase().endsWith(".mod")) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_mod_ext, "仅支持导入 .mod 插件文件")))
        }
        if (isForbiddenOpenGateCheckMod(trimmed)) {
            return Result.failure(
                IllegalArgumentException(
                    AppStrings.get(
                        R.string.plugin_val_forbidden_opengate_check,
                        "禁止混入 OpenGateCheck.mod，请勿写入该测试文件"
                    )
                )
            )
        }
        val stem = trimmed.dropLast(4)
        if (stem.isEmpty() || !isValidFatFileNameSegment(trimmed)) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_name_illegal, "文件名包含非法字符")))
        }
        return Result.success(trimmed)
    }

    fun validateBinImportFileName(rawName: String): Result<String> {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_name_empty, "文件名不能为空")))
        }
        if (!trimmed.lowercase().endsWith(".bin")) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_bin_ext, "仅支持导入 .bin 文件")))
        }
        val stem = trimmed.dropLast(4)
        if (stem.isEmpty() || !isValidFatFileNameSegment(trimmed)) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_name_illegal, "文件名包含非法字符")))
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
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_name_empty, "请输入文件名")))
        }
        val normalized = if (trimmed.lowercase().endsWith(".bin")) {
            trimmed.dropLast(4) + ".bin"
        } else {
            "$trimmed.bin"
        }
        val stem = normalized.dropLast(4).trim()
        if (stem.isEmpty()) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_name_empty, "文件名不能为空")))
        }
        val finalName = "$stem.bin"
        if (!isValidFatFileNameSegment(finalName)) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_name_illegal, "文件名包含非法字符")))
        }
        val conflict = existingNames.any { existing ->
            existing.equals(finalName, ignoreCase = true) &&
                (currentName == null || !existing.equals(currentName, ignoreCase = true))
        }
        if (conflict) {
            return Result.failure(IllegalArgumentException(AppStrings.get(R.string.plugin_val_name_duplicate, "已存在同名文件：%1\$s", finalName)))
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
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            executeWriteLocked(
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                writeMode = writeMode,
                dirtyParentDirs = setOf("")
            ) { tree ->
                if (enableSafeMode) {
                    tree.writeRootEmptyFile(A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                    AppStrings.get(R.string.plugin_op_safe_enabled, "已开启原厂安全模式（A7C_OFF），%1\$s", A7cPluginProtocol.coldBootHint())
                } else {
                    if (tree.rootFileExists(A7cPluginProtocol.SAFE_MODE_FLAG_FILE) &&
                        !tree.deleteRootFile(A7cPluginProtocol.SAFE_MODE_FLAG_FILE)
                    ) {
                        throw IOException(AppStrings.get(R.string.plugin_val_write_failed, "无法删除 A7C_OFF，请检查 SD 卡写保护或写入权限"))
                    }
                    if (tree.rootFileExists(A7cPluginProtocol.SAFE_MODE_FLAG_FILE)) {
                        throw IOException(AppStrings.get(R.string.plugin_val_write_failed, "删除 A7C_OFF 后校验失败"))
                    }
                    AppStrings.get(R.string.plugin_op_safe_disabled, "已恢复插件模式，%1\$s", A7cPluginProtocol.coldBootHint())
                }
            }
        }
    }

    suspend fun createMissingDirectories(
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            executeWriteLocked(
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                writeMode = writeMode,
                dirtyParentDirs = setOf("") + A7cPluginProtocol.REQUIRED_UPPERCASE_DIRS
            ) { tree ->
                val created = mutableListOf<String>()
                for (dirName in A7cPluginProtocol.REQUIRED_UPPERCASE_DIRS) {
                    if (tree.findDirCaseInsensitive(dirName) == null) {
                        tree.ensureDir(dirName)
                        created.add("$dirName/")
                    }
                }
                if (created.isEmpty()) AppStrings.get(R.string.plugin_op_dirs_already_ok, "目录已完整") else AppStrings.get(R.string.plugin_op_dirs_created, "已创建 %1\$s", created.joinToString(if (AppStrings.isZh()) "、" else ", "))
            }
        }
    }

    suspend fun importModFile(
        sourceUri: Uri,
        rawFileName: String,
        overwrite: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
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
                writeMode = writeMode,
                dirtyParentDirs = setOf("", A7cPluginProtocol.MODS_DIR)
            ) { tree ->
                val modsDirName = tree.ensureDir(A7cPluginProtocol.MODS_DIR)
                val existingMods = tree.listFiles(modsDirName)
                    .filter { it.first.lowercase().endsWith(".mod") }
                val existing = tree.findFileCaseInsensitive(modsDirName, validName)
                if (existing != null && !overwrite) {
                    throw IOException("已存在同名文件：$validName")
                }
                A7cPluginProtocol.validateModsQuotaAfterChange(
                    existingMods = existingMods,
                    incomingMods = listOf(validName to modBytes.size.toLong())
                ).getOrThrow()

                tree.writeFileStrict(modsDirName, validName, modBytes)
                val prefix = if (existing != null) AppStrings.get(R.string.plugin_op_overwrote, "已更新 %1\$s", validName) else AppStrings.get(R.string.plugin_op_imported, "已导入 %1\$s", validName)
                "$prefix. ${A7cPluginProtocol.coldBootHint()}"
            }
        }
    }

    /**
     * Atomically backs up current `SD:/mods/` to phone-local storage (if [backupStore] is provided),
     * validates SMOD content & camera 16-file / 600 KiB hard quota, writes all [modFiles], and
     * removes user-confirmed [deleteObsoleteNames] in a single direct FatFs transaction or OS handoff.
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
        previousInstalledTag: String? = null,
        backupFirmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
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
        val safeDeletes = deleteObsoleteNames.filterNot { A7cPluginProtocol.isProtectedCoreMod(it) }.toSet()

        OtgThumbnailLoader.withHighPriorityOtg {
            executeWriteLocked(
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                writeMode = writeMode,
                dirtyParentDirs = setOf("", A7cPluginProtocol.MODS_DIR)
            ) { tree ->
                val modsDirName = tree.ensureDir(A7cPluginProtocol.MODS_DIR)
                val existingMods = tree.listFiles(modsDirName)
                    .filter { it.first.lowercase().endsWith(".mod") }
                A7cPluginProtocol.validateModsQuotaAfterChange(
                    existingMods = existingMods,
                    incomingMods = validated.map { it.first to it.second.size.toLong() },
                    deleteNames = safeDeletes
                ).getOrThrow()

                // Backup current mods/ to phone local store before touching SD card
                if (backupStore != null) {
                    val currentModBytes = existingMods
                        .sortedBy { it.first.lowercase() }
                        .mapNotNull { (name, size) ->
                            if (size in 1L..A7cPluginProtocol.MAX_MOD_BYTES.toLong()) {
                                tree.readFileBytes(modsDirName, name, A7cPluginProtocol.MAX_MOD_BYTES)
                                    ?.let { name to it }
                            } else null
                        }
                    if (currentModBytes.isNotEmpty()) {
                        backupStore.saveBackupAtomic(
                            volumeLabel = backupVolumeLabel.ifBlank { tree.volumeLabelFallback },
                            previousTag = previousInstalledTag,
                            modEntries = currentModBytes,
                            volumeId = tree.volumeId,
                            firmwareChannel = backupFirmwareChannel
                        )
                    }
                }

                val validatedLower = validated.map { it.first.lowercase() }.toSet()
                val obsoleteToStage = safeDeletes.filter { it.lowercase() !in validatedLower }
                val existingByLower = existingMods.associateBy { it.first.lowercase() }
                val originalSnapshots = mutableMapOf<String, Pair<String, ByteArray>>()
                for ((fileName, _) in validated) {
                    val existingEntry = existingByLower[fileName.lowercase()] ?: continue
                    val origBytes = tree.readFileBytes(
                        modsDirName,
                        existingEntry.first,
                        A7cPluginProtocol.MAX_MOD_BYTES
                    )
                    if (origBytes != null) {
                        originalSnapshots[fileName.lowercase()] = existingEntry.first to origBytes
                    }
                }
                // Skip writing modules whose content is already byte-identical on SD card
                val modsToWrite = validated.filter { (fileName, bytes) ->
                    val orig = originalSnapshots[fileName.lowercase()]
                    orig == null || !orig.second.contentEquals(bytes)
                }
                val stagedObsolete = mutableListOf<Pair<String, String>>()
                val writtenMods = mutableListOf<String>()
                try {
                    for (obsolete in obsoleteToStage) {
                        tree.stageObsoleteModForRemoval(modsDirName, obsolete)?.let {
                            stagedObsolete.add(it)
                        }
                    }
                    for ((fileName, bytes) in modsToWrite) {
                        tree.writeFileStrict(modsDirName, fileName, bytes)
                        writtenMods.add(fileName)
                    }
                } catch (t: Throwable) {
                    var rollbackFailures = 0
                    for (writtenName in writtenMods.asReversed()) {
                        val lower = writtenName.lowercase()
                        val snapshot = originalSnapshots[lower]
                        val ok = when {
                            snapshot != null -> runCatching {
                                tree.writeFileStrict(modsDirName, snapshot.first, snapshot.second)
                            }.isSuccess
                            shouldDeleteWrittenModOnRollback(
                                writtenName = writtenName,
                                hadPreExistingFileOnCard = lower in existingByLower
                            ) -> runCatching {
                                tree.deleteFile(modsDirName, writtenName)
                            }.isSuccess
                            else -> false
                        }
                        if (!ok) rollbackFailures++
                    }
                    for ((origName, bakName) in stagedObsolete.asReversed()) {
                        val ok = runCatching { tree.restoreStagedMod(modsDirName, origName, bakName) }.isSuccess
                        if (!ok) rollbackFailures++
                    }
                    val rollbackHint = if (rollbackFailures == 0) {
                        "（已自动回滚本批次改动）"
                    } else {
                        "（回滚时有 $rollbackFailures 项未能恢复，请立即检查 SD 卡 mods/ 目录）"
                    }
                    throw IOException("${t.message ?: "批量写入插件失败"}$rollbackHint", t)
                }

                var removedCount = 0
                for ((_, bakName) in stagedObsolete) {
                    if (tree.finalizeRemoveStagedMod(modsDirName, bakName)) {
                        removedCount++
                    }
                }

                val cleanSuffix = if (removedCount > 0) AppStrings.get(R.string.plugin_op_cleaned_suffix, "、清理 %1\$d 个旧模块", removedCount) else ""
                val writtenCount = writtenMods.size
                if (writtenCount == 0 && removedCount == 0) {
                    AppStrings.get(R.string.plugin_op_already_identical, "SD 卡上的 %1\$s 模块均已是最新，无需重复写入", tagLabel)
                } else {
                    AppStrings.get(R.string.plugin_op_updated_release, "已更新至 %1\$s（写入 %2\$d 个 .mod%3\$s），%4\$s", tagLabel, writtenCount, cleanSuffix, A7cPluginProtocol.coldBootHint())
                }
            }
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
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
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
                writeMode = writeMode,
                dirtyParentDirs = setOf("", A7cPluginProtocol.MODS_DIR)
            ) { tree ->
                val modsDirName = tree.ensureDir(A7cPluginProtocol.MODS_DIR)
                val existingMods = tree.listFiles(modsDirName)
                    .filter { it.first.lowercase().endsWith(".mod") }
                val toRemove = existingMods.map { it.first }
                    .filter { it.lowercase() !in targetNamesLower && !A7cPluginProtocol.isProtectedCoreMod(it) }
                    .toSet()

                A7cPluginProtocol.validateModsQuotaAfterChange(
                    existingMods = existingMods,
                    incomingMods = validated.map { it.first to it.second.size.toLong() },
                    deleteNames = toRemove
                ).getOrThrow()

                val existingByLower = existingMods.associateBy { it.first.lowercase() }
                val originalSnapshots = mutableMapOf<String, Pair<String, ByteArray>>()
                for ((fileName, _) in validated) {
                    val existingEntry = existingByLower[fileName.lowercase()] ?: continue
                    val origBytes = tree.readFileBytes(
                        modsDirName,
                        existingEntry.first,
                        A7cPluginProtocol.MAX_MOD_BYTES
                    )
                    if (origBytes != null) {
                        originalSnapshots[fileName.lowercase()] = existingEntry.first to origBytes
                    }
                }
                val stagedExtras = mutableListOf<Pair<String, String>>()
                val writtenMods = mutableListOf<String>()
                try {
                    for (extra in toRemove) {
                        tree.stageObsoleteModForRemoval(modsDirName, extra)?.let {
                            stagedExtras.add(it)
                        }
                    }
                    for ((fileName, bytes) in validated) {
                        tree.writeFileStrict(modsDirName, fileName, bytes)
                        writtenMods.add(fileName)
                    }
                } catch (t: Throwable) {
                    var rollbackFailures = 0
                    for (writtenName in writtenMods.asReversed()) {
                        val lower = writtenName.lowercase()
                        val snapshot = originalSnapshots[lower]
                        val ok = when {
                            snapshot != null -> runCatching {
                                tree.writeFileStrict(modsDirName, snapshot.first, snapshot.second)
                            }.isSuccess
                            shouldDeleteWrittenModOnRollback(
                                writtenName = writtenName,
                                hadPreExistingFileOnCard = lower in existingByLower
                            ) -> runCatching {
                                tree.deleteFile(modsDirName, writtenName)
                            }.isSuccess
                            else -> false
                        }
                        if (!ok) rollbackFailures++
                    }
                    for ((origName, bakName) in stagedExtras.asReversed()) {
                        val ok = runCatching { tree.restoreStagedMod(modsDirName, origName, bakName) }.isSuccess
                        if (!ok) rollbackFailures++
                    }
                    val rollbackHint = if (rollbackFailures == 0) {
                        "（已自动回滚本次恢复改动）"
                    } else {
                        "（回滚时有 $rollbackFailures 项未能恢复，请立即检查 SD 卡 mods/ 目录）"
                    }
                    throw IOException("${t.message ?: "恢复插件备份失败"}$rollbackHint", t)
                }
                for ((_, bakName) in stagedExtras) {
                    tree.finalizeRemoveStagedMod(modsDirName, bakName)
                }
                AppStrings.get(R.string.plugin_op_rolled_back, "已回滚至上一版备份（恢复 %1\$d 个 .mod），%2\$s", validated.size, A7cPluginProtocol.coldBootHint())
            }
        }
    }

    suspend fun deleteModFile(
        fileName: String,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        if (A7cPluginProtocol.isProtectedCoreMod(fileName)) {
            return@withContext PluginOperationResult(
                success = false,
                message = AppStrings.get(R.string.plugin_core_protected_msg, "「%1\$s」为核心基础模块，不可删除", fileName)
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
                folderName = folderName,
                writeMode = writeMode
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
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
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
            folderName = folderName,
            writeMode = writeMode
        )
    }

    suspend fun importBinUrisBatch(
        targetDirName: String,
        sourceEntries: List<Pair<Uri, String>>,
        overwrite: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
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
            folderName = folderName,
            writeMode = writeMode
        )
    }

    suspend fun importBinBytesBatch(
        targetDirName: String,
        binFiles: List<Pair<String, ByteArray>>,
        overwrite: Boolean,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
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
                writeMode = writeMode,
                dirtyParentDirs = setOf("", targetDirName)
            ) { tree ->
                val actualDir = tree.ensureDir(targetDirName)
                if (!overwrite) {
                    for ((fileName, _) in validated) {
                        if (tree.findFileCaseInsensitive(actualDir, fileName) != null) {
                            throw IOException("已存在同名文件：$fileName")
                        }
                    }
                }
                var overwrittenCount = 0
                for ((fileName, bytes) in validated) {
                    if (tree.findFileCaseInsensitive(actualDir, fileName) != null) overwrittenCount++
                    tree.writeFileStrict(actualDir, fileName, bytes)
                }
                formatBinBatchSuccessMessage(validated.size, validated.first().first, overwrittenCount, targetDirName)
            }
        }
    }

    suspend fun deleteBinFilesBatch(
        targetDirName: String,
        fileNames: List<String>,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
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
                writeMode = writeMode,
                dirtyParentDirs = setOf("", targetDirName)
            ) { tree ->
                val actualDir = tree.findDirCaseInsensitive(targetDirName)
                    ?: throw IOException("未找到目录 $targetDirName/")
                var deleted = 0
                for (name in fileNames) {
                    if (tree.deleteFile(actualDir, name)) {
                        deleted++
                    }
                }
                if (deleted == 0) {
                    throw IOException("未找到可删除的文件")
                }
                val label = if (deleted == 1) AppStrings.get(R.string.plugin_op_uninstalled_one, "已卸载 %1\$s", fileNames.first()) else AppStrings.get(R.string.plugin_op_uninstalled_many, "已卸载 %1\$d 个文件", deleted)
                "$label. ${A7cPluginProtocol.coldBootHint()}"
            }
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
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        val normalizedNew = A7cPluginProtocol.normalizeBinRename(
            rawInput = newNameInput,
            existingNames = existingNames,
            currentName = oldName
        ).getOrElse { err ->
            return@withContext PluginOperationResult(false, err.message ?: "文件名无效")
        }
        if (normalizedNew == oldName) {
            return@withContext PluginOperationResult(true, AppStrings.get(R.string.plugin_op_name_unchanged, "文件名未变更"))
        }
        OtgThumbnailLoader.withHighPriorityOtg {
            executeWriteLocked(
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                writeMode = writeMode,
                dirtyParentDirs = setOf("", targetDirName)
            ) { tree ->
                val actualDir = tree.findDirCaseInsensitive(targetDirName)
                    ?: throw IOException("未找到目录 $targetDirName/")
                tree.renameFile(actualDir, oldName, normalizedNew)
                AppStrings.get(R.string.plugin_op_renamed, "已重命名为 %1\$s，%2\$s", normalizedNew, A7cPluginProtocol.coldBootHint())
            }
        }
    }

    suspend fun deleteBinFile(
        targetDirName: String,
        fileName: String,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
    ): PluginOperationResult = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            deleteFromSubdirLocked(
                subDirName = targetDirName,
                fileName = fileName,
                appendColdBootHint = true,
                isUsbDirectActive = isUsbDirectActive,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName,
                writeMode = writeMode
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
            count == 1 && overwrittenCount > 0 -> AppStrings.get(R.string.plugin_op_asset_overwrote, "已更新 %1\$s/%2\$s", targetDirName, firstName)
            count == 1 -> AppStrings.get(R.string.plugin_op_asset_imported, "已导入 %1\$s/%2\$s", targetDirName, firstName)
            overwrittenCount > 0 -> AppStrings.get(R.string.plugin_op_asset_batch_overwrote, "已写入 %1\$d 个文件到 %2\$s/（含覆盖 %3\$d 个）", count, targetDirName, overwrittenCount)
            else -> AppStrings.get(R.string.plugin_op_asset_batch_imported, "已批量导入 %1\$d 个文件到 %2\$s/", count, targetDirName)
        }
        return "$core. ${A7cPluginProtocol.coldBootHint()}"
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
                volumeLabel = cleanVolumeLabel,
                volumeId = session.volumeId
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
            volumeId = session.volumeId,
            isSafeModeEnabled = A7cPluginProtocol.hasSafeModeFlag(rootFileNames),
            missingRequiredDirs = A7cPluginProtocol.findMissingRequiredDirs(rootDirNames),
            modFiles = modFiles,
            zvcFiles = zvcFiles,
            soundFiles = soundFiles
        )
    }

    private fun inspectFileRoot(rootDir: File, label: String): A7cPluginCardSnapshot {
        val volId = extractVolumeIdFromMountPath(rootDir.absolutePath)
        val children = rootDir.listFiles().orEmpty()
        val rootDirNames = children.filter { it.isDirectory }.map { it.name }
        val rootFileNames = children.filter { it.isFile }.map { it.name }

        if (!A7cPluginProtocol.hasModsDirectory(rootDirNames)) {
            return A7cPluginCardSnapshot(
                connectionStatus = PluginCardConnectionStatus.STANDARD_CARD,
                channel = PluginAccessChannel.FILE_SYSTEM,
                volumeLabel = label,
                volumeId = volId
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
            volumeId = volId,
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
        val safVolId = extractVolumeIdFromSafDocId(docId)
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
                volumeId = safVolId,
                safGrantedName = displayName
            )
        }

        if (!hasMods) {
            return A7cPluginCardSnapshot(
                connectionStatus = PluginCardConnectionStatus.STANDARD_CARD,
                channel = PluginAccessChannel.SAF,
                volumeLabel = displayName,
                volumeId = safVolId,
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
            volumeId = safVolId,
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
        val sha = if (bytes != null && bytes.isNotEmpty()) A7cPluginUpdateParser.sha256Hex(bytes) else ""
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
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY
    ): PluginOperationResult {
        val suffix = if (appendColdBootHint) (if (AppStrings.isZh()) "，${A7cPluginProtocol.coldBootHint()}" else ". ${A7cPluginProtocol.coldBootHint()}") else ""
        return executeWriteLocked(
            isUsbDirectActive = isUsbDirectActive,
            autoDir = autoDir,
            treeUri = treeUri,
            folderName = folderName,
            writeMode = writeMode,
            dirtyParentDirs = setOf("", subDirName)
        ) { tree ->
            val actualDir = tree.findDirCaseInsensitive(subDirName)
                ?: throw IOException("未找到目录 $subDirName/")
            if (tree.findFileCaseInsensitive(actualDir, fileName) == null) {
                throw IOException("未找到文件 $fileName")
            }
            if (!tree.deleteFile(actualDir, fileName)) {
                throw IOException(AppStrings.get(R.string.plugin_val_write_failed, "删除失败，请检查 SD 卡写保护或写入权限"))
            }
            AppStrings.get(R.string.plugin_op_deleted, "已删除 %1\$s%2\$s", fileName, suffix)
        }
    }

    /**
     * Unified three-channel SD card root mutator shared by direct FatFs writes, `file://` mounts,
     * and SAF trees so every Sony α7C plugin safety invariant runs identically across all channels.
     */
    private interface CardTreeMutator {
        val volumeLabelFallback: String
        val volumeId: String?
        fun findDirCaseInsensitive(name: String): String?
        fun ensureDir(name: String): String
        fun listFiles(dirName: String): List<Pair<String, Long>>
        fun findFileCaseInsensitive(dirName: String, fileName: String): String?
        fun readFileBytes(dirName: String, fileName: String, maxBytes: Int): ByteArray?
        fun writeFileStrict(dirName: String, fileName: String, bytes: ByteArray)
        fun deleteFile(dirName: String, fileName: String): Boolean
        fun renameFile(dirName: String, oldName: String, newName: String)
        fun stageObsoleteModForRemoval(dirName: String, fileName: String): Pair<String, String>?
        fun restoreStagedMod(dirName: String, origName: String, bakName: String)
        fun finalizeRemoveStagedMod(dirName: String, bakName: String): Boolean
        fun writeRootEmptyFile(fileName: String)
        fun deleteRootFile(fileName: String): Boolean
        fun rootFileExists(fileName: String): Boolean
    }

    private inner class DirectFatFsTreeMutator(
        private val vol: FatFsVolumeHandle,
        override val volumeLabelFallback: String,
        override val volumeId: String?
    ) : CardTreeMutator {
        override fun findDirCaseInsensitive(name: String): String? {
            return vol.listDir("/").firstOrNull { it.isDirectory && it.name.equals(name, ignoreCase = true) }?.name
        }

        override fun ensureDir(name: String): String {
            findDirCaseInsensitive(name)?.let { return it }
            vol.ensureDir("/$name")
            return name
        }

        override fun listFiles(dirName: String): List<Pair<String, Long>> {
            val st = vol.stat("/$dirName") ?: return emptyList()
            if (!st.isDirectory) return emptyList()
            return vol.listDir("/$dirName")
                .filter { !it.isDirectory && !it.name.startsWith(".") && !FatFsAtomicOperations.isInternalArtifactName(it.name) }
                .map { it.name to it.sizeBytes.coerceAtLeast(0L) }
        }

        override fun findFileCaseInsensitive(dirName: String, fileName: String): String? {
            return vol.listDir("/$dirName")
                .firstOrNull { !it.isDirectory && it.name.equals(fileName, ignoreCase = true) }
                ?.name
        }

        override fun readFileBytes(dirName: String, fileName: String, maxBytes: Int): ByteArray? {
            val actual = findFileCaseInsensitive(dirName, fileName) ?: return null
            return runCatching { vol.readBytes("/$dirName/$actual", maxBytes) }.getOrNull()
        }

        override fun writeFileStrict(dirName: String, fileName: String, bytes: ByteArray) {
            val targetPath = "/$dirName/$fileName"
            FatFsAtomicOperations.atomicWriteFile(
                vol = vol,
                targetPath = targetPath,
                bytes = bytes,
                ensureParentDir = true,
                recoverParentFirst = false
            )
            // Extra SMOD FNV-1a verification on the committed file before obsolete cleanup
            if (fileName.lowercase().endsWith(".mod")) {
                val readBack = vol.readBytes(targetPath, A7cPluginProtocol.MAX_MOD_BYTES + 4096)
                if (!readBack.contentEquals(bytes)) {
                    throw IOException("直写 $fileName 校验失败：落盘字节与源数据不一致")
                }
                A7cPluginProtocol.validateSmodContent(readBack, fileName).getOrThrow()
            }
        }

        override fun deleteFile(dirName: String, fileName: String): Boolean {
            val actual = findFileCaseInsensitive(dirName, fileName) ?: return false
            val removed = vol.unlinkIfExists("/$dirName/$actual")
            vol.sync()
            return removed
        }

        override fun renameFile(dirName: String, oldName: String, newName: String) {
            val actualOld = findFileCaseInsensitive(dirName, oldName)
                ?: throw IOException("未找到文件 $oldName")
            val existingNew = findFileCaseInsensitive(dirName, newName)
            if (existingNew != null && !existingNew.equals(actualOld, ignoreCase = true)) {
                throw IOException("已存在同名文件：$newName")
            }
            if (existingNew != null && existingNew.equals(actualOld, ignoreCase = true)) {
                // Case-only rename on FAT/exFAT: hop via non-sensitive temp name
                val tmpPath = FatFsAtomicOperations.tempPathFor("/$dirName/$newName")
                FatFsAtomicOperations.forceUnlinkInternalArtifact(vol, tmpPath)
                vol.rename("/$dirName/$actualOld", tmpPath)
                try {
                    vol.rename(tmpPath, "/$dirName/$newName")
                } catch (t: Throwable) {
                    runCatching { vol.rename(tmpPath, "/$dirName/$actualOld") }
                    throw t
                }
                vol.sync()
                return
            }
            FatFsAtomicOperations.renameSafe(
                vol = vol,
                oldPath = "/$dirName/$actualOld",
                newPath = "/$dirName/$newName",
                overwrite = false
            )
        }

        override fun stageObsoleteModForRemoval(dirName: String, fileName: String): Pair<String, String>? {
            val actual = findFileCaseInsensitive(dirName, fileName) ?: return null
            val bakName = "$actual${FatFsAtomicOperations.BAK_SUFFIX}"
            val oldPath = "/$dirName/$actual"
            val bakPath = "/$dirName/$bakName"
            FatFsAtomicOperations.forceUnlinkInternalArtifact(vol, bakPath)
            vol.rename(oldPath, bakPath)
            return actual to bakName
        }

        override fun restoreStagedMod(dirName: String, origName: String, bakName: String) {
            val bakPath = "/$dirName/$bakName"
            val origPath = "/$dirName/$origName"
            if (vol.exists(bakPath) && !vol.exists(origPath)) {
                vol.rename(bakPath, origPath)
                vol.sync()
            }
        }

        override fun finalizeRemoveStagedMod(dirName: String, bakName: String): Boolean {
            val removed = FatFsAtomicOperations.forceUnlinkInternalArtifact(vol, "/$dirName/$bakName")
            vol.sync()
            return removed
        }

        override fun writeRootEmptyFile(fileName: String) {
            val existing = vol.listDir("/").firstOrNull { !it.isDirectory && it.name.equals(fileName, ignoreCase = true) }?.name
            val path = "/${existing ?: fileName}"
            FatFsAtomicOperations.atomicWriteFile(
                vol = vol,
                targetPath = path,
                bytes = ByteArray(0),
                ensureParentDir = false,
                recoverParentFirst = false
            )
            val st = vol.stat(path)
            if (st == null || st.isDirectory || st.sizeBytes != 0L) {
                throw IOException("写入 $fileName 后校验失败")
            }
        }

        override fun deleteRootFile(fileName: String): Boolean {
            val existing = vol.listDir("/").firstOrNull { !it.isDirectory && it.name.equals(fileName, ignoreCase = true) }?.name
                ?: return true
            val removed = vol.unlinkIfExists("/$existing")
            vol.sync()
            return removed
        }

        override fun rootFileExists(fileName: String): Boolean {
            return vol.listDir("/").any { !it.isDirectory && it.name.equals(fileName, ignoreCase = true) }
        }
    }

    private inner class JavaFileTreeMutator(
        private val rootDir: File
    ) : CardTreeMutator {
        override val volumeLabelFallback: String
            get() = rootDir.name.ifBlank { "SD 卡" }
        override val volumeId: String?
            get() = extractVolumeIdFromMountPath(rootDir.absolutePath)

        override fun findDirCaseInsensitive(name: String): String? {
            return findChildDirCaseInsensitive(rootDir, name)?.name
        }

        override fun ensureDir(name: String): String {
            findChildDirCaseInsensitive(rootDir, name)?.let { return it.name }
            val dir = File(rootDir, name)
            if (!dir.mkdirs() && !dir.isDirectory) {
                throw IOException("无法创建目录 $name/")
            }
            return dir.name
        }

        override fun listFiles(dirName: String): List<Pair<String, Long>> {
            val dir = findChildDirCaseInsensitive(rootDir, dirName) ?: return emptyList()
            return dir.listFiles().orEmpty()
                .filter { it.isFile && !it.name.startsWith(".") && !FatFsAtomicOperations.isInternalArtifactName(it.name) }
                .map { it.name to it.length().coerceAtLeast(0L) }
        }

        override fun findFileCaseInsensitive(dirName: String, fileName: String): String? {
            val dir = findChildDirCaseInsensitive(rootDir, dirName) ?: return null
            return findChildFileCaseInsensitive(dir, fileName)?.name
        }

        override fun readFileBytes(dirName: String, fileName: String, maxBytes: Int): ByteArray? {
            val dir = findChildDirCaseInsensitive(rootDir, dirName) ?: return null
            val file = findChildFileCaseInsensitive(dir, fileName) ?: return null
            if (file.length() !in 1L..maxBytes.toLong()) return null
            return runCatching { file.readBytes() }.getOrNull()
        }

        override fun writeFileStrict(dirName: String, fileName: String, bytes: ByteArray) {
            val dir = findChildDirCaseInsensitive(rootDir, dirName) ?: File(rootDir, dirName).also { it.mkdirs() }
            atomicWriteFileStrict(dir, fileName, bytes)
        }

        override fun deleteFile(dirName: String, fileName: String): Boolean {
            val dir = findChildDirCaseInsensitive(rootDir, dirName) ?: return false
            val target = findChildFileCaseInsensitive(dir, fileName) ?: return false
            return target.isFile && target.delete()
        }

        override fun renameFile(dirName: String, oldName: String, newName: String) {
            val dir = findChildDirCaseInsensitive(rootDir, dirName)
                ?: throw IOException("未找到目录 $dirName/")
            val src = findChildFileCaseInsensitive(dir, oldName)
                ?: throw IOException("未找到文件 $oldName")
            val dst = File(dir, newName)
            if (dst.exists() && !src.canonicalPath.equals(dst.canonicalPath, ignoreCase = true)) {
                throw IOException("已存在同名文件：$newName")
            }
            if (!src.renameTo(dst)) {
                throw IOException("重命名失败，请检查 SD 卡写保护")
            }
        }

        override fun stageObsoleteModForRemoval(dirName: String, fileName: String): Pair<String, String>? {
            val dir = findChildDirCaseInsensitive(rootDir, dirName) ?: return null
            val src = findChildFileCaseInsensitive(dir, fileName) ?: return null
            val bakName = "${src.name}${FatFsAtomicOperations.BAK_SUFFIX}"
            val bakFile = File(dir, bakName)
            if (bakFile.exists()) bakFile.delete()
            if (!src.renameTo(bakFile)) {
                throw IOException("无法暂存旧模块 ${src.name}")
            }
            return src.name to bakName
        }

        override fun restoreStagedMod(dirName: String, origName: String, bakName: String) {
            val dir = findChildDirCaseInsensitive(rootDir, dirName) ?: return
            val bakFile = File(dir, bakName)
            val origFile = File(dir, origName)
            if (bakFile.exists() && !origFile.exists()) {
                bakFile.renameTo(origFile)
            }
        }

        override fun finalizeRemoveStagedMod(dirName: String, bakName: String): Boolean {
            val dir = findChildDirCaseInsensitive(rootDir, dirName) ?: return false
            val bakFile = File(dir, bakName)
            return !bakFile.exists() || bakFile.delete()
        }

        override fun writeRootEmptyFile(fileName: String) {
            val target = findChildFileCaseInsensitive(rootDir, fileName) ?: File(rootDir, fileName)
            FileOutputStream(target, false).use { out ->
                out.flush()
                out.fd.sync()
            }
            if (!target.exists() || target.length() != 0L) {
                throw IOException("写入 $fileName 后校验失败")
            }
        }

        override fun deleteRootFile(fileName: String): Boolean {
            val existing = findChildFileCaseInsensitive(rootDir, fileName) ?: return true
            return !existing.exists() || existing.delete()
        }

        override fun rootFileExists(fileName: String): Boolean {
            return findChildFileCaseInsensitive(rootDir, fileName)?.exists() == true
        }
    }

    private inner class SafTreeMutator(
        private val rootDoc: DocumentFile,
        override val volumeId: String?
    ) : CardTreeMutator {
        override val volumeLabelFallback: String
            get() = rootDoc.name.orEmpty().ifBlank { "SD 卡" }

        override fun findDirCaseInsensitive(name: String): String? {
            return findDocDirCaseInsensitive(rootDoc, name)?.name
        }

        override fun ensureDir(name: String): String {
            findDocDirCaseInsensitive(rootDoc, name)?.name?.let { return it }
            val created = rootDoc.createDirectory(name)
                ?: throw IOException("无法创建目录 $name/")
            return created.name ?: name
        }

        override fun listFiles(dirName: String): List<Pair<String, Long>> {
            val dir = findDocDirCaseInsensitive(rootDoc, dirName) ?: return emptyList()
            return dir.listFiles()
                .filter { doc ->
                    val n = doc.name
                    doc.isFile && n != null && !n.startsWith(".") && !FatFsAtomicOperations.isInternalArtifactName(n)
                }
                .map { doc -> doc.name.orEmpty() to doc.length().coerceAtLeast(0L) }
        }

        override fun findFileCaseInsensitive(dirName: String, fileName: String): String? {
            val dir = findDocDirCaseInsensitive(rootDoc, dirName) ?: return null
            return findDocFileCaseInsensitive(dir, fileName)?.name
        }

        override fun readFileBytes(dirName: String, fileName: String, maxBytes: Int): ByteArray? {
            val dir = findDocDirCaseInsensitive(rootDoc, dirName) ?: return null
            val doc = findDocFileCaseInsensitive(dir, fileName) ?: return null
            if (doc.length() !in 1L..maxBytes.toLong()) return null
            return runCatching {
                context.contentResolver.openInputStream(doc.uri)?.use { it.readBytes() }
            }.getOrNull()
        }

        override fun writeFileStrict(dirName: String, fileName: String, bytes: ByteArray) {
            val dir = findDocDirCaseInsensitive(rootDoc, dirName)
                ?: rootDoc.createDirectory(dirName)
                ?: throw IOException("无法创建目录 $dirName/")
            writeBytesToSafStrict(dir, fileName, bytes)
        }

        override fun deleteFile(dirName: String, fileName: String): Boolean {
            val dir = findDocDirCaseInsensitive(rootDoc, dirName) ?: return false
            val target = findDocFileCaseInsensitive(dir, fileName) ?: return false
            return target.isFile && target.delete()
        }

        override fun renameFile(dirName: String, oldName: String, newName: String) {
            val dir = findDocDirCaseInsensitive(rootDoc, dirName)
                ?: throw IOException("未找到目录 $dirName/")
            val src = findDocFileCaseInsensitive(dir, oldName)
                ?: throw IOException("未找到文件 $oldName")
            if (!src.renameTo(newName)) {
                throw IOException("重命名失败，请确认已授予写入权限")
            }
        }

        override fun stageObsoleteModForRemoval(dirName: String, fileName: String): Pair<String, String>? {
            val dir = findDocDirCaseInsensitive(rootDoc, dirName) ?: return null
            val src = findDocFileCaseInsensitive(dir, fileName) ?: return null
            val origName = src.name ?: fileName
            val bakName = "$origName${FatFsAtomicOperations.BAK_SUFFIX}"
            findDocFileCaseInsensitive(dir, bakName)?.delete()
            if (!src.renameTo(bakName)) {
                throw IOException("无法暂存旧模块 $origName")
            }
            return origName to bakName
        }

        override fun restoreStagedMod(dirName: String, origName: String, bakName: String) {
            val dir = findDocDirCaseInsensitive(rootDoc, dirName) ?: return
            val bakDoc = findDocFileCaseInsensitive(dir, bakName) ?: return
            if (findDocFileCaseInsensitive(dir, origName) == null) {
                bakDoc.renameTo(origName)
            }
        }

        override fun finalizeRemoveStagedMod(dirName: String, bakName: String): Boolean {
            val dir = findDocDirCaseInsensitive(rootDoc, dirName) ?: return false
            val bakDoc = findDocFileCaseInsensitive(dir, bakName) ?: return false
            return !bakDoc.exists() || bakDoc.delete()
        }

        override fun writeRootEmptyFile(fileName: String) {
            val existing = findDocFileCaseInsensitive(rootDoc, fileName)
            val target = existing ?: rootDoc.createFile("application/octet-stream", fileName)
                ?: throw IOException("无法在 SD 卡根目录创建 $fileName")
            writeBytesToSafSynced(ByteArray(0), target.uri)
            verifySafWrittenFile(target, fileName, ByteArray(0), isMod = false)
        }

        override fun deleteRootFile(fileName: String): Boolean {
            val existing = findDocFileCaseInsensitive(rootDoc, fileName) ?: return true
            return !existing.exists() || existing.delete()
        }

        override fun rootFileExists(fileName: String): Boolean {
            return findDocFileCaseInsensitive(rootDoc, fileName)?.exists() == true
        }
    }

    private suspend fun executeWriteLocked(
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY,
        dirtyParentDirs: Set<String> = setOf(
            "",
            A7cPluginProtocol.MODS_DIR,
            A7cPluginProtocol.ZVC_DIR,
            A7cPluginProtocol.SOUNDS_DIR
        ),
        action: (CardTreeMutator) -> String
    ): PluginOperationResult {
        // 1. USB Direct-Drive: direct FatFs Write-Verify-Swap if policy allows, else Safe Write Handoff
        if (isUsbDirectActive) {
            val activeSession = UsbDirectDriveManager.getActiveSession()
            if (UsbDirectWriteEngine.shouldUseDirectWrite(activeSession, writeMode)) {
                val baseResult = try {
                    val cleanLabel = activeSession!!.displayLabel
                        .substringBefore(" · USB")
                        .trim()
                        .ifBlank { "SD 卡" }
                    val msg = UsbDirectWriteEngine.withWriteTransaction(
                        session = activeSession,
                        tag = "a7c-plugin",
                        runStandardRecovery = true,
                        acquireOtgPermit = false,
                        dirtyParentDirs = dirtyParentDirs
                    ) { vol ->
                        action(DirectFatFsTreeMutator(vol, cleanLabel, activeSession.volumeId))
                    }
                    PluginOperationResult(success = true, message = msg)
                } catch (wp: UsbWriteProtectedException) {
                    PluginOperationResult(false, wp.message ?: AppStrings.get(R.string.plugin_val_write_protect, "SD 卡处于写保护状态"))
                } catch (e: Exception) {
                    PluginOperationResult(false, e.message ?: AppStrings.get(R.string.plugin_val_write_failed, "写入 SD 卡失败"))
                }
                val refreshed = inspectCardLocked(
                    isUsbDirectActive = true,
                    autoDir = autoDir,
                    treeUri = treeUri,
                    folderName = folderName
                )
                return baseResult.copy(snapshot = refreshed)
            }

            if (!photoRepository.hasAllFilesAccess()) {
                return PluginOperationResult(
                    success = false,
                    message = AppStrings.get(R.string.plugin_val_handoff_perm, "USB 直连写入需开启文件访问权限，或在设置中开启校验直写")
                )
            }
            val card = photoRepository.handoffToSystemMountForWrite()
            val baseResult = try {
                if (card == null) {
                    PluginOperationResult(
                        success = false,
                        message = AppStrings.get(R.string.plugin_val_handoff_timeout, "交接系统挂载超时，请检查 SD 卡写保护开关")
                    )
                } else {
                    try {
                        val msg = action(JavaFileTreeMutator(card.rootDir))
                        PluginOperationResult(success = true, message = msg)
                    } catch (e: Exception) {
                        PluginOperationResult(false, e.message ?: AppStrings.get(R.string.plugin_val_write_failed, "写入 SD 卡失败"))
                    }
                }
            } finally {
                photoRepository.reclaimDirectAfterWrite()
            }
            val refreshed = inspectCardLocked(
                isUsbDirectActive = true,
                autoDir = autoDir,
                treeUri = treeUri,
                folderName = folderName
            )
            return baseResult.copy(snapshot = refreshed)
        }

        // 2. Direct file:// removable storage
        val fileRoot = resolveDirectFileRoot(autoDir)
        if (fileRoot != null && fileRoot.exists() && fileRoot.canWrite()) {
            val result = try {
                val msg = action(JavaFileTreeMutator(fileRoot))
                PluginOperationResult(success = true, message = msg)
            } catch (e: Exception) {
                PluginOperationResult(false, e.message ?: AppStrings.get(R.string.plugin_val_write_failed, "写入 SD 卡失败"))
            }
            val refreshed = inspectCardLocked(false, autoDir, treeUri, folderName)
            return result.copy(snapshot = refreshed)
        }

        // 3. SAF treeUri
        if (treeUri != null) {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            if (rootDoc == null || !rootDoc.exists() || !rootDoc.canWrite()) {
                return PluginOperationResult(false, AppStrings.get(R.string.plugin_val_no_write_perm, "当前目录无写入权限，请重新授权 SD 卡根目录"))
            }
            val safVolId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
                .getOrNull()
                ?.let { extractVolumeIdFromSafDocId(it) }
            val result = try {
                val msg = action(SafTreeMutator(rootDoc, safVolId))
                PluginOperationResult(success = true, message = msg)
            } catch (e: Exception) {
                PluginOperationResult(false, e.message ?: AppStrings.get(R.string.plugin_val_write_failed, "写入 SD 卡失败"))
            }
            val refreshed = inspectCardLocked(false, autoDir, treeUri, folderName)
            return result.copy(snapshot = refreshed)
        }

        return PluginOperationResult(false, AppStrings.get(R.string.plugin_val_no_writable_card, "未检测到可写入的 SD 卡"))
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


    private fun writeBytesToSafStrict(parentDoc: DocumentFile, fileName: String, bytes: ByteArray) {
        if (bytes.isEmpty()) {
            throw IOException("禁止写入空文件：$fileName")
        }
        val isMod = fileName.lowercase().endsWith(".mod")
        val existing = findDocFileCaseInsensitive(parentDoc, fileName)
        val existingName = existing?.name ?: fileName
        val maxBackupBytes = if (isMod) A7cPluginProtocol.MAX_MOD_BYTES else 8 * 1024 * 1024
        val existingBackupBytes = if (existing != null && existing.length() in 1L..maxBackupBytes.toLong()) {
            runCatching { readSafBytesStrict(existing.uri, maxBackupBytes) }.getOrNull()
        } else {
            null
        }

        // Prefer 4-step atomic Write-Verify-Swap via non-.mod temp/backup names
        val tmpName = "$fileName${FatFsAtomicOperations.TMP_SUFFIX}"
        val bakName = "$fileName${FatFsAtomicOperations.BAK_SUFFIX}"
        findDocFileCaseInsensitive(parentDoc, tmpName)?.let { runCatching { it.delete() } }
        val tmpDoc = parentDoc.createFile("application/octet-stream", tmpName)
        if (tmpDoc != null) {
            var stagedBak: DocumentFile? = null
            try {
                writeBytesToSafSynced(bytes, tmpDoc.uri)
                verifySafWrittenBytes(tmpDoc.uri, fileName, bytes, isMod)

                var renamePathAvailable = true
                if (existing != null) {
                    findDocFileCaseInsensitive(parentDoc, bakName)?.let { runCatching { it.delete() } }
                    val stagedOk = runCatching { existing.renameTo(bakName) }.getOrDefault(false)
                    if (stagedOk) {
                        stagedBak = findDocFileCaseInsensitive(parentDoc, bakName) ?: existing
                    } else {
                        renamePathAvailable = false
                    }
                }

                if (renamePathAvailable) {
                    val committed = runCatching { tmpDoc.renameTo(fileName) }.getOrDefault(false)
                    if (committed) {
                        verifySafWrittenFile(tmpDoc, fileName, bytes, isMod)
                        stagedBak?.let { runCatching { it.delete() } }
                        return
                    }
                    // Rename of temp -> final failed: restore staged backup before falling back
                    stagedBak?.let { bak ->
                        runCatching { bak.renameTo(existingName) }
                    }
                    stagedBak = null
                }
                runCatching { tmpDoc.delete() }
            } catch (t: Throwable) {
                runCatching { tmpDoc.delete() }
                if (stagedBak != null) {
                    runCatching { stagedBak.renameTo(existingName) }
                }
                throw t
            }
        }

        // Fallback for SAF providers that do not support DocumentsContract.renameDocument:
        // check free space when available, write directly, read back full bytes, and restore on failure.
        checkSafFreeSpaceBestEffort(parentDoc, bytes.size.toLong())
        val latestExisting = findDocFileCaseInsensitive(parentDoc, fileName)
        if (latestExisting != null && !latestExisting.delete()) {
            throw IOException("无法覆盖旧文件：$fileName")
        }
        var created: DocumentFile? = null
        try {
            created = parentDoc.createFile("application/octet-stream", fileName)
                ?: throw IOException("无法创建目标文件：$fileName")
            writeBytesToSafSynced(bytes, created.uri)
            verifySafWrittenFile(created, fileName, bytes, isMod)
        } catch (t: Throwable) {
            created?.let { runCatching { it.delete() } }
            if (existingBackupBytes != null) {
                runCatching {
                    val restored = parentDoc.createFile("application/octet-stream", existingName)
                    if (restored != null) {
                        writeBytesToSafSynced(existingBackupBytes, restored.uri)
                        verifySafWrittenFile(restored, existingName, existingBackupBytes, isMod)
                    }
                }
            }
            throw t
        }
    }

    private fun checkSafFreeSpaceBestEffort(parentDoc: DocumentFile, requiredBytes: Long) {
        runSafFreeSpaceCheckBestEffort(requiredBytes) {
            context.contentResolver.openFileDescriptor(parentDoc.uri, "r")?.use { pfd ->
                val st = android.system.Os.fstatvfs(pfd.fileDescriptor)
                // Ignore unpopulated statvfs structs (f_blocks == 0 or f_frsize == 0)
                if (st.f_blocks <= 0L || st.f_frsize <= 0L) null else st.f_bavail * st.f_frsize
            }
        }
    }

    private fun readSafBytesStrict(uri: Uri, maxBytes: Int): ByteArray {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("回读校验失败：无法打开目标文件")
        return input.use { src ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = src.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw IOException("回读校验失败：文件长度异常超过上限")
                }
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }

    private fun verifySafWrittenBytes(uri: Uri, expectedName: String, expectedBytes: ByteArray, isMod: Boolean) {
        val readBack = readSafBytesStrict(uri, expectedBytes.size + 4096)
        if (!readBack.contentEquals(expectedBytes)) {
            throw IOException("写入 $expectedName 后回读校验失败：落盘字节与源数据不一致")
        }
        if (isMod) {
            A7cPluginProtocol.validateSmodContent(readBack, expectedName).getOrThrow()
        }
    }

    /**
     * Verifies SAF written file name, length, full byte content (and SMOD FNV-1a for `.mod`),
     * guarding against Android SAF providers that silently append an extra `.bin` suffix.
     */
    private fun verifySafWrittenFile(
        created: DocumentFile,
        expectedName: String,
        expectedBytes: ByteArray,
        isMod: Boolean
    ) {
        val actualName = created.name
        if (actualName != null && !actualName.equals(expectedName, ignoreCase = true)) {
            val fixed = runCatching { created.renameTo(expectedName) }.getOrDefault(false)
            val afterRenameName = if (fixed) created.name else null
            val nameOk = fixed && (afterRenameName == null || afterRenameName.equals(expectedName, ignoreCase = true))
            if (!nameOk) {
                runCatching { created.delete() }
                throw IOException("系统自动追加了异常后缀（${afterRenameName ?: actualName}），已中止写入以避免相机识别失败")
            }
        }
        val actualLength = created.length()
        if (!created.exists() || actualLength != expectedBytes.size.toLong()) {
            runCatching { created.delete() }
            throw IOException("写入 $expectedName 后长度校验失败（实际 $actualLength B / 预期 ${expectedBytes.size} B）")
        }
        try {
            verifySafWrittenBytes(created.uri, expectedName, expectedBytes, isMod)
        } catch (t: Throwable) {
            runCatching { created.delete() }
            throw t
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

/**
 * 4-step atomic Write-Verify-Swap for `file://` SD card mounts:
 * 1. Write to non-`.mod` temp file (`<name>._cp_tmp.part`) with `fd.sync()`.
 * 2. Read back full bytes and verify exact equality (plus SMOD FNV-1a for `.mod`).
 * 3. Move existing target to `<name>._cp_bak.part`, then rename temp to final target.
 * 4. Verify committed target and clean up backup; on any failure, restore backup and clean temp.
 */
internal fun atomicWriteFileStrict(
    parentDir: File,
    fileName: String,
    bytes: ByteArray,
    writeTempOverride: ((File, ByteArray) -> Unit)? = null
) {
    if (bytes.isEmpty()) {
        throw IOException("禁止写入空文件：$fileName")
    }
    if (!parentDir.exists() && !parentDir.mkdirs()) {
        throw IOException("无法创建目标目录：${parentDir.name}")
    }
    val isMod = fileName.lowercase().endsWith(".mod")
    val tmpFile = File(parentDir, "$fileName${FatFsAtomicOperations.TMP_SUFFIX}")
    val bakFile = File(parentDir, "$fileName${FatFsAtomicOperations.BAK_SUFFIX}")
    if (tmpFile.exists()) {
        tmpFile.delete()
    }

    // Step 1: write temp file with fsync
    try {
        if (writeTempOverride != null) {
            writeTempOverride(tmpFile, bytes)
        } else {
            FileOutputStream(tmpFile, false).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
        }
    } catch (t: Throwable) {
        runCatching { tmpFile.delete() }
        throw IOException("写入临时文件失败（$fileName）：${t.message ?: "I/O 错误"}", t)
    }

    // Step 2: full read-back verification (+ SMOD FNV-1a for .mod)
    try {
        if (!tmpFile.exists() || tmpFile.length() != bytes.size.toLong()) {
            throw IOException("写入 $fileName 临时文件后长度校验失败")
        }
        val readBack = tmpFile.readBytes()
        if (!readBack.contentEquals(bytes)) {
            throw IOException("写入 $fileName 后回读校验失败：落盘字节与源数据不一致")
        }
        if (isMod) {
            A7cPluginProtocol.validateSmodContent(readBack, fileName).getOrThrow()
        }
    } catch (t: Throwable) {
        runCatching { tmpFile.delete() }
        throw t
    }

    // Step 3: stage existing target to backup, then commit temp -> target
    val existing = parentDir.listFiles()?.firstOrNull { it.isFile && it.name.equals(fileName, ignoreCase = true) }
    val existingOrigPath = existing?.let { File(parentDir, it.name) }
    var backedUp = false
    if (existing != null) {
        if (bakFile.exists() && !bakFile.delete()) {
            runCatching { tmpFile.delete() }
            throw IOException("无法清理旧备份临时文件：$fileName")
        }
        if (!existing.renameTo(bakFile)) {
            runCatching { tmpFile.delete() }
            throw IOException("无法暂存旧文件以执行原子替换：$fileName")
        }
        backedUp = true
    }

    val target = File(parentDir, fileName)
    if (!tmpFile.renameTo(target)) {
        runCatching { tmpFile.delete() }
        if (backedUp && bakFile.exists() && existingOrigPath != null) {
            runCatching { bakFile.renameTo(existingOrigPath) }
        }
        throw IOException("无法原子提交目标文件：$fileName")
    }

    // Step 4: verify committed target, rollback from backup if corrupted
    val committedOk = runCatching {
        if (!target.exists() || target.length() != bytes.size.toLong()) return@runCatching false
        if (isMod) {
            val committedBytes = target.readBytes()
            committedBytes.contentEquals(bytes) &&
                A7cPluginProtocol.validateSmodContent(committedBytes, fileName).isSuccess
        } else {
            true
        }
    }.getOrDefault(false)

    if (!committedOk) {
        runCatching { target.delete() }
        if (backedUp && bakFile.exists() && existingOrigPath != null) {
            runCatching { bakFile.renameTo(existingOrigPath) }
        }
        throw IOException("提交 $fileName 后最终校验失败，已回滚旧文件")
    }

    if (backedUp && bakFile.exists()) {
        runCatching { bakFile.delete() }
    }
}

/**
 * Dedicated exception thrown only when SAF `fstatvfs` confirms available bytes are strictly less
 * than the required payload size. Provider-level `FileNotFoundException` or
 * `UnsupportedOperationException` on directory URIs must NOT trigger this exception.
 */
internal class InsufficientSafSpaceException(message: String) : IOException(message)

/**
 * Best-effort SAF free-space preflight used on fallback direct-write paths.
 * Rethrows ONLY [InsufficientSafSpaceException] when [queryAvailableBytes] confirms
 * `avail in 0L until requiredBytes`; all other provider exceptions (e.g. `FileNotFoundException`
 * on directory URIs from Android `ExternalStorageProvider`) are ignored.
 */
internal fun runSafFreeSpaceCheckBestEffort(
    requiredBytes: Long,
    queryAvailableBytes: () -> Long?
) {
    if (requiredBytes <= 0L) return
    val avail = try {
        queryAvailableBytes()
    } catch (e: InsufficientSafSpaceException) {
        throw e
    } catch (_: Throwable) {
        null
    }
    if (avail != null && avail in 0L until requiredBytes) {
        throw InsufficientSafSpaceException("SD 卡可用空间不足，无法安全写入目标文件")
    }
}

/**
 * Guards batch-write rollback against ever deleting a pre-existing `.mod` (when its prior bytes
 * could not be snapshotted) or any protected core `.mod` (`MenuTouchFull.mod` / `LookPicker.mod`).
 */
internal fun shouldDeleteWrittenModOnRollback(
    writtenName: String,
    hadPreExistingFileOnCard: Boolean
): Boolean {
    if (hadPreExistingFileOnCard) return false
    if (A7cPluginProtocol.isProtectedCoreMod(writtenName)) return false
    return true
}
