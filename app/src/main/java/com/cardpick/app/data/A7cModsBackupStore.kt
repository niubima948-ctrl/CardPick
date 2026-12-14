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
    val totalBytes: Long
) {
    val fileCount: Int get() = fileNames.size
}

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

        internal fun saveBackupAtomicToDir(
            backupRoot: File,
            volumeLabel: String,
            previousTag: String?,
            modEntries: List<Pair<String, ByteArray>>,
            nowMillis: Long = System.currentTimeMillis()
        ): A7cModsBackupMeta {
            if (modEntries.isEmpty()) {
                throw IOException("当前 SD:/mods/ 为空，无需备份")
            }
            val key = sanitizeVolumeKey(volumeLabel)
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
                }
                val metaFile = File(tmpDir, META_FILE_NAME)
                FileOutputStream(metaFile, false).use { out ->
                    props.store(out, "CardPick A7C mods backup")
                    out.flush()
                    out.fd.sync()
                }

                if (targetDir.exists()) {
                    if (!targetDir.renameTo(oldDir)) {
                        targetDir.deleteRecursively()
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
                totalBytes = totalBytes
            )
        }

        internal fun loadBackupMetaFromDir(backupRoot: File, volumeLabel: String): A7cModsBackupMeta? {
            val key = sanitizeVolumeKey(volumeLabel)
            val dir = File(backupRoot, key)
            val metaFile = File(dir, META_FILE_NAME)
            val filesDir = File(dir, FILES_SUBDIR)
            if (!metaFile.isFile || !filesDir.isDirectory) return null

            return runCatching {
                val props = Properties()
                metaFile.inputStream().use { props.load(it) }
                val actualFiles = filesDir.listFiles().orEmpty()
                    .filter { it.isFile && it.name.lowercase().endsWith(".mod") }
                    .sortedBy { it.name.lowercase() }
                if (actualFiles.isEmpty()) return null
                A7cModsBackupMeta(
                    volumeKey = props.getProperty("volumeKey", key),
                    volumeLabel = props.getProperty("volumeLabel", volumeLabel.ifBlank { "SD 卡" }),
                    createdAtMillis = props.getProperty("createdAtMillis", "0").toLongOrNull() ?: 0L,
                    previousTag = props.getProperty("previousTag", "").takeIf { it.isNotBlank() },
                    fileNames = actualFiles.map { it.name },
                    totalBytes = actualFiles.sumOf { it.length().coerceAtLeast(0L) }
                )
            }.getOrNull()
        }

        internal fun loadBackupFilesFromDir(backupRoot: File, volumeLabel: String): List<Pair<String, ByteArray>> {
            val key = sanitizeVolumeKey(volumeLabel)
            val filesDir = File(File(backupRoot, key), FILES_SUBDIR)
            if (!filesDir.isDirectory) return emptyList()
            return filesDir.listFiles().orEmpty()
                .filter { it.isFile && it.name.lowercase().endsWith(".mod") }
                .sortedBy { it.name.lowercase() }
                .mapNotNull { file ->
                    runCatching { file.name to file.readBytes() }.getOrNull()
                }
        }
    }

    fun getLastInstalledTag(volumeLabel: String): String? {
        val key = KEY_TAG_PREFIX + sanitizeVolumeKey(volumeLabel)
        return prefs.getString(key, null)?.takeIf { it.isNotBlank() }
    }

    fun recordInstalledTag(volumeLabel: String, tag: String) {
        val key = KEY_TAG_PREFIX + sanitizeVolumeKey(volumeLabel)
        prefs.edit().putString(key, tag.trim()).apply()
    }

    fun saveBackupAtomic(
        volumeLabel: String,
        previousTag: String?,
        modEntries: List<Pair<String, ByteArray>>
    ): A7cModsBackupMeta {
        return saveBackupAtomicToDir(
            backupRoot = backupRootDir,
            volumeLabel = volumeLabel,
            previousTag = previousTag,
            modEntries = modEntries
        )
    }

    fun loadBackupMeta(volumeLabel: String): A7cModsBackupMeta? {
        return loadBackupMetaFromDir(backupRootDir, volumeLabel)
    }

    fun loadBackupFiles(volumeLabel: String): List<Pair<String, ByteArray>> {
        return loadBackupFilesFromDir(backupRootDir, volumeLabel)
    }
}
