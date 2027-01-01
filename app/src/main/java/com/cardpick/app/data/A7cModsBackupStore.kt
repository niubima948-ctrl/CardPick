package com.cardpick.app.data

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Properties

data class A7cModsBackupMeta(
    val volumeKey: String,
    val volumeLabel: String,
    val createdAtMillis: Long,
    val previousTag: String?,
    val fileNames: List<String>,
    val totalBytes: Long,
    val firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
) {
    val fileCount: Int get() = fileNames.size
}

data class A7cCardChannelConfirmation(
    val channel: A7cFirmwareChannel,
    val signatureHash: String,
    val confirmedAtMillis: Long = 0L
)

/**
 * Pure phone-local backup & per-card installed version tag store for Sony α7C `mods/`.
 * Never writes any hidden metadata file to the SD card so the camera card stays strictly clean.
 */
class A7cModsBackupStore(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val backupRootDir: File
        get() = File(context.filesDir, BACKUP_ROOT_NAME)

    companion object {
        private const val PREFS_NAME = "cardpick_a7c_plugin_meta"
        private const val KEY_TAG_PREFIX = "installed_tag_"
        private const val KEY_CONFIRMED_FW_PREFIX = "confirmed_fw_"
        private const val KEY_CONFIRMED_SIG_PREFIX = "confirmed_sig_"
        private const val KEY_CONFIRMED_AT_PREFIX = "confirmed_at_"
        private const val BACKUP_ROOT_NAME = "a7c_mods_backup"
        private const val META_FILE_NAME = "backup_meta.properties"
        private const val FILES_SUBDIR = "mods"

        fun sanitizeVolumeKey(volumeLabel: String): String {
            val trimmed = volumeLabel.trim()
            if (trimmed.isEmpty()) return "default_card"
            val sb = StringBuilder(trimmed.length)
            for (ch in trimmed) {
                if (ch.isLetterOrDigit() || ch == '_' || ch == '-') {
                    sb.append(ch.lowercaseChar())
                } else {
                    sb.append('_')
                }
            }
            return sb.toString().trim('_').ifEmpty { "default_card" }.take(64)
        }

        fun resolveBackupVolumeKey(
            volumeLabel: String,
            volumeId: String? = null,
            firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
        ): String {
            val cleanId = volumeId?.trim()?.takeIf { it.isNotEmpty() }
            val baseKey = if (cleanId != null) {
                "id_${sanitizeVolumeKey(cleanId)}".take(56)
            } else {
                sanitizeVolumeKey(volumeLabel).take(56)
            }
            return (firmwareChannel.backupNamespacePrefix + baseKey).take(64)
        }

        internal fun saveBackupAtomicToDir(
            backupRoot: File,
            volumeLabel: String,
            previousTag: String?,
            modEntries: List<Pair<String, ByteArray>>,
            nowMillis: Long = System.currentTimeMillis(),
            volumeId: String? = null,
            firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
        ): A7cModsBackupMeta {
            if (modEntries.isEmpty()) {
                throw IOException("当前 SD:/mods/ 为空，无需备份")
            }
            val key = resolveBackupVolumeKey(volumeLabel, volumeId, firmwareChannel)
            if (!backupRoot.exists() && !backupRoot.mkdirs() && !backupRoot.isDirectory) {
                throw IOException("无法创建手机端备份目录")
            }
            val targetDir = File(backupRoot, key)
            val tmpDir = File(backupRoot, "${key}.tmp_${nowMillis}")
            val oldDir = File(backupRoot, "${key}.old_${nowMillis}")
            if (tmpDir.exists()) tmpDir.deleteRecursively()
            if (oldDir.exists()) oldDir.deleteRecursively()

            val tmpFilesDir = File(tmpDir, FILES_SUBDIR)
            if (!tmpFilesDir.mkdirs() && !tmpFilesDir.isDirectory) {
                throw IOException("无法创建备份临时目录")
            }

            var totalBytes = 0L
            val savedNames = mutableListOf<String>()
            try {
                for ((name, bytes) in modEntries.sortedBy { it.first.lowercase() }) {
                    val validName = A7cPluginProtocol.validateModFileName(name).getOrNull() ?: continue
                    val dst = File(tmpFilesDir, validName)
                    FileOutputStream(dst, false).use { out ->
                        out.write(bytes)
                        out.flush()
                        out.fd.sync()
                    }
                    if (!dst.exists() || dst.length() != bytes.size.toLong()) {
                        throw IOException("备份文件 $validName 写入校验失败")
                    }
                    savedNames.add(validName)
                    totalBytes += bytes.size.toLong()
                }
                if (savedNames.isEmpty()) {
                    throw IOException("未找到可备份的有效 .mod 文件")
                }

                val props = Properties().apply {
                    setProperty("volumeKey", key)
                    setProperty("volumeLabel", volumeLabel.ifBlank { "SD 卡" })
                    setProperty("createdAtMillis", nowMillis.toString())
                    setProperty("previousTag", previousTag.orEmpty())
                    setProperty("fileNames", savedNames.joinToString("\n"))
                    setProperty("totalBytes", totalBytes.toString())
                    setProperty("firmwareChannel", firmwareChannel.name)
                }
                val metaFile = File(tmpDir, META_FILE_NAME)
                FileOutputStream(metaFile, false).use { out ->
                    props.store(out, "CardPick A7C mods backup")
                    out.flush()
                    out.fd.sync()
                }

                if (targetDir.exists()) {
                    if (!targetDir.renameTo(oldDir)) {
                        throw IOException("无法暂存旧版手机端备份，已中止更新以保留原有备份")
                    }
                }
                if (!tmpDir.renameTo(targetDir)) {
                    // Roll back swap if rename failed
                    if (oldDir.exists() && !targetDir.exists()) {
                        oldDir.renameTo(targetDir)
                    }
                    throw IOException("提交手机端备份快照失败")
                }
                if (oldDir.exists()) oldDir.deleteRecursively()
            } catch (e: Exception) {
                tmpDir.deleteRecursively()
                throw e
            }

            return A7cModsBackupMeta(
                volumeKey = key,
                volumeLabel = volumeLabel.ifBlank { "SD 卡" },
                createdAtMillis = nowMillis,
                previousTag = previousTag?.takeIf { it.isNotBlank() },
                fileNames = savedNames,
                totalBytes = totalBytes,
                firmwareChannel = firmwareChannel
            )
        }

        internal fun loadBackupMetaFromDir(
            backupRoot: File,
            volumeLabel: String,
            volumeId: String? = null,
            firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
        ): A7cModsBackupMeta? {
            val candidateKeys = buildList {
                val primary = resolveBackupVolumeKey(volumeLabel, volumeId, firmwareChannel)
                add(primary)
                if (firmwareChannel == A7cFirmwareChannel.FW_200) {
                    val legacy = sanitizeVolumeKey(volumeLabel)
                    if (legacy != primary) add(legacy)
                } else {
                    val labelOnly = (firmwareChannel.backupNamespacePrefix + sanitizeVolumeKey(volumeLabel).take(56)).take(64)
                    if (labelOnly != primary) add(labelOnly)
                }
            }
            for (key in candidateKeys) {
                val dir = File(backupRoot, key)
                val metaFile = File(dir, META_FILE_NAME)
                val filesDir = File(dir, FILES_SUBDIR)
                if (!metaFile.isFile || !filesDir.isDirectory) continue

                val parsed = runCatching {
                    val props = Properties()
                    metaFile.inputStream().use { props.load(it) }
                    val storedChannel = A7cFirmwareChannel.fromStoredName(props.getProperty("firmwareChannel"))
                        ?: A7cFirmwareChannel.FW_200
                    // Strict cross-firmware guard: never load another firmware's backup
                    if (storedChannel != firmwareChannel) return@runCatching null
                    val actualFiles = filesDir.listFiles().orEmpty()
                        .filter { it.isFile && it.name.lowercase().endsWith(".mod") }
                        .sortedBy { it.name.lowercase() }
                    if (actualFiles.isEmpty()) return@runCatching null
                    A7cModsBackupMeta(
                        volumeKey = props.getProperty("volumeKey", key),
                        volumeLabel = props.getProperty("volumeLabel", volumeLabel.ifBlank { "SD 卡" }),
                        createdAtMillis = props.getProperty("createdAtMillis", "0").toLongOrNull() ?: 0L,
                        previousTag = props.getProperty("previousTag", "").takeIf { it.isNotBlank() },
                        fileNames = actualFiles.map { it.name },
                        totalBytes = actualFiles.sumOf { it.length().coerceAtLeast(0L) },
                        firmwareChannel = storedChannel
                    )
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return null
        }

        internal fun loadBackupFilesFromDir(
            backupRoot: File,
            volumeLabel: String,
            volumeId: String? = null,
            firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
        ): List<Pair<String, ByteArray>> {
            val meta = loadBackupMetaFromDir(backupRoot, volumeLabel, volumeId, firmwareChannel)
                ?: return emptyList()
            val filesDir = File(File(backupRoot, meta.volumeKey), FILES_SUBDIR)
            if (!filesDir.isDirectory) return emptyList()
            return filesDir.listFiles().orEmpty()
                .filter { it.isFile && it.name.lowercase().endsWith(".mod") }
                .sortedBy { it.name.lowercase() }
                .mapNotNull { file ->
                    runCatching { file.name to file.readBytes() }.getOrNull()
                }
        }
    }

    fun getLastInstalledTag(
        volumeLabel: String,
        volumeId: String? = null,
        firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
    ): String? {
        val primary = KEY_TAG_PREFIX + resolveBackupVolumeKey(volumeLabel, volumeId, firmwareChannel)
        prefs.getString(primary, null)?.takeIf { it.isNotBlank() }?.let { return it }
        if (firmwareChannel == A7cFirmwareChannel.FW_200) {
            val legacy = KEY_TAG_PREFIX + sanitizeVolumeKey(volumeLabel)
            if (legacy != primary) {
                return prefs.getString(legacy, null)?.takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    fun recordInstalledTag(
        volumeLabel: String,
        tag: String,
        volumeId: String? = null,
        firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
    ) {
        val key = KEY_TAG_PREFIX + resolveBackupVolumeKey(volumeLabel, volumeId, firmwareChannel)
        prefs.edit().putString(key, tag.trim()).apply()
    }

    fun getCardChannelConfirmation(
        volumeLabel: String,
        volumeId: String? = null
    ): A7cCardChannelConfirmation? {
        val cardKey = resolveBackupVolumeKey(volumeLabel, volumeId, A7cFirmwareChannel.FW_200)
        val rawChannel = prefs.getString(KEY_CONFIRMED_FW_PREFIX + cardKey, null) ?: return null
        val channel = A7cFirmwareChannel.fromStoredName(rawChannel) ?: return null
        val sig = prefs.getString(KEY_CONFIRMED_SIG_PREFIX + cardKey, "").orEmpty()
        val at = prefs.getLong(KEY_CONFIRMED_AT_PREFIX + cardKey, 0L)
        return A7cCardChannelConfirmation(channel = channel, signatureHash = sig, confirmedAtMillis = at)
    }

    fun saveCardChannelConfirmation(
        volumeLabel: String,
        volumeId: String? = null,
        channel: A7cFirmwareChannel,
        signatureHash: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val cardKey = resolveBackupVolumeKey(volumeLabel, volumeId, A7cFirmwareChannel.FW_200)
        prefs.edit()
            .putString(KEY_CONFIRMED_FW_PREFIX + cardKey, channel.name)
            .putString(KEY_CONFIRMED_SIG_PREFIX + cardKey, signatureHash)
            .putLong(KEY_CONFIRMED_AT_PREFIX + cardKey, nowMillis)
            .apply()
    }

    fun saveBackupAtomic(
        volumeLabel: String,
        previousTag: String?,
        modEntries: List<Pair<String, ByteArray>>,
        volumeId: String? = null,
        firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
    ): A7cModsBackupMeta {
        return saveBackupAtomicToDir(
            backupRoot = backupRootDir,
            volumeLabel = volumeLabel,
            previousTag = previousTag,
            modEntries = modEntries,
            volumeId = volumeId,
            firmwareChannel = firmwareChannel
        )
    }

    fun loadBackupMeta(
        volumeLabel: String,
        volumeId: String? = null,
        firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
    ): A7cModsBackupMeta? {
        return loadBackupMetaFromDir(backupRootDir, volumeLabel, volumeId, firmwareChannel)
    }

    fun loadBackupFiles(
        volumeLabel: String,
        volumeId: String? = null,
        firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200
    ): List<Pair<String, ByteArray>> {
        return loadBackupFilesFromDir(backupRootDir, volumeLabel, volumeId, firmwareChannel)
    }
}
