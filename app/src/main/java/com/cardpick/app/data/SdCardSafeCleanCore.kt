package com.cardpick.app.data

import java.io.File
import java.nio.file.Files
import java.util.Locale

/**
 * Pure-Kotlin (zero Android imports) storage classification, read-only pre-scan,
 * and safe whitelist-based logical clean core.
 *
 * Compiled verbatim in Android/JVM unit tests AND Docker `tools/fs-write-gate` Gate 5.
 * Strictly forbids `f_mkfs` or touching plugin whitelist / root system hidden entries.
 */
enum class SdRootEntryPolicy {
    PLUGIN_PROTECTED,
    CROP_CLEAR_CONTENTS_ONLY,
    SYSTEM_SKIPPED,
    PICKED_DIR,
    NORMAL_DELETABLE
}

data class StorageBucketStats(
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val lockedFileCount: Int = 0,
    val lockedBytes: Long = 0L
) {
    operator fun plus(other: StorageBucketStats): StorageBucketStats {
        return StorageBucketStats(
            fileCount = fileCount + other.fileCount,
            totalBytes = totalBytes + other.totalBytes,
            lockedFileCount = lockedFileCount + other.lockedFileCount,
            lockedBytes = lockedBytes + other.lockedBytes
        )
    }

    fun addFile(sizeBytes: Long, isLocked: Boolean): StorageBucketStats {
        val safeSize = sizeBytes.coerceAtLeast(0L)
        return copy(
            fileCount = fileCount + 1,
            totalBytes = totalBytes + safeSize,
            lockedFileCount = if (isLocked) lockedFileCount + 1 else lockedFileCount,
            lockedBytes = if (isLocked) lockedBytes + safeSize else lockedBytes
        )
    }
}

data class SdStorageScanResult(
    val isPluginCard: Boolean,
    val totalCapacityBytes: Long?,
    val availableBytes: Long?,
    val isWriteProtected: Boolean = false,
    val mediaBucket: StorageBucketStats = StorageBucketStats(),
    val pickedBucket: StorageBucketStats = StorageBucketStats(),
    val pluginBucket: StorageBucketStats = StorageBucketStats(),
    val systemBucket: StorageBucketStats = StorageBucketStats(),
    val presentProtectedItems: List<String> = emptyList(),
    val hasCropDir: Boolean = false,
    val deletableDirCount: Int = 0
) {
    val usedCapacityBytes: Long?
        get() = if (totalCapacityBytes != null && availableBytes != null) {
            (totalCapacityBytes - availableBytes).coerceAtLeast(0L)
        } else {
            null
        }

    val scannedTotalBytes: Long
        get() = mediaBucket.totalBytes + pickedBucket.totalBytes + pluginBucket.totalBytes + systemBucket.totalBytes

    val filesystemOverheadBytes: Long
        get() {
            val used = usedCapacityBytes ?: return 0L
            return (used - scannedTotalBytes).coerceAtLeast(0L)
        }

    val systemOtherDisplayBytes: Long
        get() = systemBucket.totalBytes + filesystemOverheadBytes

    val totalLockedFileCount: Int
        get() = mediaBucket.lockedFileCount + pickedBucket.lockedFileCount

    val totalLockedBytes: Long
        get() = mediaBucket.lockedBytes + pickedBucket.lockedBytes

    fun effectiveDeletableFileCount(deleteLockedFiles: Boolean): Int {
        val total = mediaBucket.fileCount + pickedBucket.fileCount
        return if (deleteLockedFiles) total else (total - totalLockedFileCount).coerceAtLeast(0)
    }

    fun effectiveDeletableBytes(deleteLockedFiles: Boolean): Long {
        val total = mediaBucket.totalBytes + pickedBucket.totalBytes
        return if (deleteLockedFiles) total else (total - totalLockedBytes).coerceAtLeast(0L)
    }
}

enum class SdSafeCleanStage {
    PREPARING,
    CLEANING,
    SYNCING,
    CANCELLING
}

data class SdSafeCleanProgress(
    val deletedFiles: Int,
    val totalFiles: Int,
    val freedBytes: Long,
    val currentRootName: String,
    val stage: SdSafeCleanStage
)

data class SdSafeCleanResult(
    val deletedFiles: Int = 0,
    val deletedDirs: Int = 0,
    val freedBytes: Long = 0L,
    val skippedLockedFiles: Int = 0,
    val skippedLockedBytes: Long = 0L,
    val failedFiles: Int = 0,
    val cancelled: Boolean = false,
    val errorMessage: String? = null,
    val syncCount: Int = 0,
    val deletedRelativePaths: Set<String> = emptySet()
)

object SdCardSafeCleanCore {

    const val DEFAULT_SYNC_INTERVAL_ITEMS = 200
    const val MAX_TRAVERSAL_DEPTH = 32
    const val PICKED_DIR_NAME = "CardPick_Picked"
    const val CROP_DIR_NAME = "CROP"

    val PLUGIN_PROTECTED_DIRS: Set<String> = setOf("mods", "ZVC", "SOUNDS")
    val PLUGIN_PROTECTED_FILES: Set<String> = setOf("A7C_OFF", "A7C_OFF.TXT")

    val SYSTEM_SKIPPED_ROOT_EXACT: Set<String> = setOf(
        "System Volume Information",
        "LOST.DIR",
        "Android",
        ".android_secure",
        ".Trashes",
        ".Spotlight-V100",
        ".fseventsd",
        ".TemporaryItems",
        "\$RECYCLE.BIN"
    )

    fun isSystemSkippedRootName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.startsWith(".Trash", ignoreCase = true)) return true
        return SYSTEM_SKIPPED_ROOT_EXACT.any { it.equals(trimmed, ignoreCase = true) }
    }

    fun classifyRootEntry(
        name: String,
        isDirectory: Boolean,
        isPluginCard: Boolean
    ): SdRootEntryPolicy {
        if (isSystemSkippedRootName(name)) {
            return SdRootEntryPolicy.SYSTEM_SKIPPED
        }
        if (isPluginCard) {
            if (isDirectory && PLUGIN_PROTECTED_DIRS.any { it.equals(name, ignoreCase = true) }) {
                return SdRootEntryPolicy.PLUGIN_PROTECTED
            }
            if (!isDirectory && PLUGIN_PROTECTED_FILES.any { it.equals(name, ignoreCase = true) }) {
                return SdRootEntryPolicy.PLUGIN_PROTECTED
            }
            if (isDirectory && name.equals(CROP_DIR_NAME, ignoreCase = true)) {
                return SdRootEntryPolicy.CROP_CLEAR_CONTENTS_ONLY
            }
        }
        if (isDirectory && name.equals(PICKED_DIR_NAME, ignoreCase = true)) {
            return SdRootEntryPolicy.PICKED_DIR
        }
        return SdRootEntryPolicy.NORMAL_DELETABLE
    }

    fun formatStorageSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    /**
     * Matches Android/Linux VFS read-only check (`PhotoRepository.isFileWriteProtectedForDeletion`).
     */
    fun isFileLockedForSafeClean(file: File): Boolean {
        val parentWritable = file.parentFile?.canWrite() == true
        return parentWritable && file.exists() && file.isFile && !file.canWrite()
    }

    /**
     * Strictly read-only pre-scan over [FatFsVolumeOps].
     * Never writes, unlinks, modifies attributes, or calls sync.
     */
    fun scanFatFsVolume(
        vol: FatFsVolumeOps,
        isPluginCard: Boolean,
        totalCapacityBytes: Long?,
        isWriteProtected: Boolean = false,
        isCancelled: () -> Boolean = { false }
    ): SdStorageScanResult {
        val rawFree = runCatching { vol.freeBytes().coerceAtLeast(0L) }.getOrNull()
        val availableBytes = if (rawFree != null && totalCapacityBytes != null) {
            rawFree.coerceAtMost(totalCapacityBytes.coerceAtLeast(0L))
        } else {
            rawFree
        }

        var media = StorageBucketStats()
        var picked = StorageBucketStats()
        var plugin = StorageBucketStats()
        var system = StorageBucketStats()
        var hasCropDir = false
        var deletableDirCount = 0
        val protectedLabels = mutableListOf<String>()

        fun walkInto(
            path: String,
            depth: Int,
            countDirsAsDeletable: Boolean,
            onFile: (sizeBytes: Long, isReadOnly: Boolean) -> Unit
        ) {
            if (depth > MAX_TRAVERSAL_DEPTH || isCancelled()) return
            val entries = runCatching { vol.listDir(path) }.getOrDefault(emptyList())
            for (entry in entries) {
                if (isCancelled()) return
                if (entry.name == "." || entry.name == "..") continue
                val childPath = if (path == "/") "/${entry.name}" else "$path/${entry.name}"
                if (entry.isDirectory) {
                    if (countDirsAsDeletable) deletableDirCount++
                    walkInto(childPath, depth + 1, countDirsAsDeletable, onFile)
                } else {
                    onFile(entry.sizeBytes, entry.isReadOnly)
                }
            }
        }

        val rootEntries = vol.listDir("/")
        for (entry in rootEntries) {
            if (isCancelled()) break
            if (entry.name == "." || entry.name == "..") continue
            val policy = classifyRootEntry(entry.name, entry.isDirectory, isPluginCard)
            val entryPath = "/${entry.name}"
            when (policy) {
                SdRootEntryPolicy.PLUGIN_PROTECTED -> {
                    protectedLabels.add(if (entry.isDirectory) "${entry.name}/" else entry.name)
                    if (entry.isDirectory) {
                        walkInto(entryPath, 1, countDirsAsDeletable = false) { sz, rdo ->
                            plugin = plugin.addFile(sz, rdo)
                        }
                    } else {
                        plugin = plugin.addFile(entry.sizeBytes, entry.isReadOnly)
                    }
                }

                SdRootEntryPolicy.CROP_CLEAR_CONTENTS_ONLY -> {
                    hasCropDir = true
                    walkInto(entryPath, 1, countDirsAsDeletable = true) { sz, rdo ->
                        media = media.addFile(sz, rdo)
                    }
                }

                SdRootEntryPolicy.SYSTEM_SKIPPED -> {
                    if (entry.isDirectory) {
                        walkInto(entryPath, 1, countDirsAsDeletable = false) { sz, rdo ->
                            system = system.addFile(sz, rdo)
                        }
                    } else {
                        system = system.addFile(entry.sizeBytes, entry.isReadOnly)
                    }
                }

                SdRootEntryPolicy.PICKED_DIR -> {
                    deletableDirCount++
                    walkInto(entryPath, 1, countDirsAsDeletable = true) { sz, rdo ->
                        picked = picked.addFile(sz, rdo)
                    }
                }

                SdRootEntryPolicy.NORMAL_DELETABLE -> {
                    if (entry.isDirectory) {
                        deletableDirCount++
                        walkInto(entryPath, 1, countDirsAsDeletable = true) { sz, rdo ->
                            media = media.addFile(sz, rdo)
                        }
                    } else {
                        media = media.addFile(entry.sizeBytes, entry.isReadOnly)
                    }
                }
            }
        }

        return SdStorageScanResult(
            isPluginCard = isPluginCard,
            totalCapacityBytes = totalCapacityBytes?.takeIf { it > 0L },
            availableBytes = availableBytes,
            isWriteProtected = isWriteProtected,
            mediaBucket = media,
            pickedBucket = picked,
            pluginBucket = plugin,
            systemBucket = system,
            presentProtectedItems = protectedLabels,
            hasCropDir = hasCropDir,
            deletableDirCount = deletableDirCount
        )
    }

    /**
     * Bottom-up recursive whitelist safe-clean over [FatFsVolumeOps].
     *
     * Sync invariant: NEVER calls `vol.sync()` per individual file. Instead syncs every
     * [syncIntervalItems] items, after each top-level entry, and always once before exit/cancel.
     */
    fun executeFatFsSafeClean(
        vol: FatFsVolumeOps,
        isPluginCard: Boolean,
        deleteLockedFiles: Boolean,
        expectedTotalFiles: Int = 0,
        syncIntervalItems: Int = DEFAULT_SYNC_INTERVAL_ITEMS,
        isCancelled: () -> Boolean = { false },
        onProgress: (SdSafeCleanProgress) -> Unit = {}
    ): SdSafeCleanResult {
        val safeSyncInterval = syncIntervalItems.coerceAtLeast(1)
        var deletedFiles = 0
        var deletedDirs = 0
        var freedBytes = 0L
        var skippedLockedFiles = 0
        var skippedLockedBytes = 0L
        var failedFiles = 0
        var cancelled = false
        var errorMessage: String? = null
        var syncCount = 0
        var itemsSinceSync = 0
        val deletedRelPaths = HashSet<String>()

        fun emitProgress(rootName: String, stage: SdSafeCleanStage) {
            val total = maxOf(expectedTotalFiles, deletedFiles)
            onProgress(
                SdSafeCleanProgress(
                    deletedFiles = deletedFiles,
                    totalFiles = total,
                    freedBytes = freedBytes,
                    currentRootName = rootName,
                    stage = stage
                )
            )
        }

        fun maybePeriodicSync(rootName: String) {
            if (itemsSinceSync >= safeSyncInterval) {
                emitProgress(rootName, SdSafeCleanStage.SYNCING)
                vol.sync()
                syncCount++
                itemsSinceSync = 0
            }
        }

        fun cleanDirRecursive(
            dirPath: String,
            dirIsReadOnly: Boolean,
            keepSelfDir: Boolean,
            rootLabel: String,
            depth: Int
        ): Boolean {
            if (depth > MAX_TRAVERSAL_DEPTH) return true
            if (isCancelled()) {
                cancelled = true
                return true
            }

            val entries = try {
                vol.listDir(dirPath)
            } catch (t: Throwable) {
                failedFiles++
                if (errorMessage == null) errorMessage = t.message
                return true
            }

            var hasRetainedChild = false
            val subDirs = ArrayList<FatFsDirEntry>()
            val files = ArrayList<FatFsDirEntry>()
            for (e in entries) {
                if (e.name == "." || e.name == "..") continue
                if (e.isDirectory) subDirs.add(e) else files.add(e)
            }

            // Bottom-up: recurse into subdirectories first
            for (sub in subDirs) {
                if (isCancelled()) {
                    cancelled = true
                    hasRetainedChild = true
                    break
                }
                val childPath = if (dirPath == "/") "/${sub.name}" else "$dirPath/${sub.name}"
                val childRetained = cleanDirRecursive(
                    dirPath = childPath,
                    dirIsReadOnly = sub.isReadOnly,
                    keepSelfDir = false,
                    rootLabel = rootLabel,
                    depth = depth + 1
                )
                if (childRetained) hasRetainedChild = true
            }

            // Then delete regular files in this directory
            for (file in files) {
                if (isCancelled()) {
                    cancelled = true
                    hasRetainedChild = true
                    break
                }
                val childPath = if (dirPath == "/") "/${file.name}" else "$dirPath/${file.name}"
                if (file.isReadOnly && !deleteLockedFiles) {
                    skippedLockedFiles++
                    skippedLockedBytes += file.sizeBytes.coerceAtLeast(0L)
                    hasRetainedChild = true
                    continue
                }
                try {
                    if (file.isReadOnly && deleteLockedFiles) {
                        vol.clearReadOnly(childPath)
                    }
                    vol.unlink(childPath)
                    deletedFiles++
                    freedBytes += file.sizeBytes.coerceAtLeast(0L)
                    itemsSinceSync++
                    deletedRelPaths.add(childPath.removePrefix("/"))
                    emitProgress(rootLabel, SdSafeCleanStage.CLEANING)
                    maybePeriodicSync(rootLabel)
                } catch (t: Throwable) {
                    failedFiles++
                    hasRetainedChild = true
                    if (errorMessage == null) errorMessage = t.message
                }
            }

            if (cancelled) {
                return true
            }

            if (!keepSelfDir && !hasRetainedChild) {
                if (dirIsReadOnly && !deleteLockedFiles) {
                    return true
                }
                return try {
                    if (dirIsReadOnly && deleteLockedFiles) {
                        vol.clearReadOnly(dirPath)
                    }
                    vol.unlink(dirPath)
                    deletedDirs++
                    itemsSinceSync++
                    false
                } catch (t: Throwable) {
                    failedFiles++
                    if (errorMessage == null) errorMessage = t.message
                    true
                }
            }
            return true
        }

        try {
            emitProgress("", SdSafeCleanStage.PREPARING)
            val rootEntries = vol.listDir("/")

            for (entry in rootEntries) {
                if (isCancelled()) {
                    cancelled = true
                    break
                }
                if (entry.name == "." || entry.name == "..") continue
                val policy = classifyRootEntry(entry.name, entry.isDirectory, isPluginCard)
                if (policy == SdRootEntryPolicy.PLUGIN_PROTECTED || policy == SdRootEntryPolicy.SYSTEM_SKIPPED) {
                    continue
                }

                val entryPath = "/${entry.name}"
                when (policy) {
                    SdRootEntryPolicy.CROP_CLEAR_CONTENTS_ONLY -> {
                        cleanDirRecursive(
                            dirPath = entryPath,
                            dirIsReadOnly = entry.isReadOnly,
                            keepSelfDir = true,
                            rootLabel = entry.name,
                            depth = 1
                        )
                    }

                    SdRootEntryPolicy.PICKED_DIR,
                    SdRootEntryPolicy.NORMAL_DELETABLE -> {
                        if (entry.isDirectory) {
                            cleanDirRecursive(
                                dirPath = entryPath,
                                dirIsReadOnly = entry.isReadOnly,
                                keepSelfDir = false,
                                rootLabel = entry.name,
                                depth = 1
                            )
                        } else {
                            if (entry.isReadOnly && !deleteLockedFiles) {
                                skippedLockedFiles++
                                skippedLockedBytes += entry.sizeBytes.coerceAtLeast(0L)
                            } else {
                                try {
                                    if (entry.isReadOnly && deleteLockedFiles) {
                                        vol.clearReadOnly(entryPath)
                                    }
                                    vol.unlink(entryPath)
                                    deletedFiles++
                                    freedBytes += entry.sizeBytes.coerceAtLeast(0L)
                                    itemsSinceSync++
                                    deletedRelPaths.add(entry.name)
                                    emitProgress(entry.name, SdSafeCleanStage.CLEANING)
                                } catch (t: Throwable) {
                                    failedFiles++
                                    if (errorMessage == null) errorMessage = t.message
                                }
                            }
                        }
                    }

                    SdRootEntryPolicy.PLUGIN_PROTECTED,
                    SdRootEntryPolicy.SYSTEM_SKIPPED -> Unit
                }

                if (!cancelled && itemsSinceSync > 0) {
                    emitProgress(entry.name, SdSafeCleanStage.SYNCING)
                    vol.sync()
                    syncCount++
                    itemsSinceSync = 0
                }
            }
        } catch (t: Throwable) {
            failedFiles++
            if (errorMessage == null) errorMessage = t.message
        } finally {
            if (itemsSinceSync > 0 || (deletedFiles > 0 && syncCount == 0)) {
                runCatching {
                    emitProgress(
                        "",
                        if (cancelled) SdSafeCleanStage.CANCELLING else SdSafeCleanStage.SYNCING
                    )
                    vol.sync()
                    syncCount++
                    itemsSinceSync = 0
                }.onFailure { err ->
                    if (errorMessage == null) errorMessage = err.message
                }
            }
        }

        return SdSafeCleanResult(
            deletedFiles = deletedFiles,
            deletedDirs = deletedDirs,
            freedBytes = freedBytes,
            skippedLockedFiles = skippedLockedFiles,
            skippedLockedBytes = skippedLockedBytes,
            failedFiles = failedFiles,
            cancelled = cancelled,
            errorMessage = errorMessage,
            syncCount = syncCount,
            deletedRelativePaths = deletedRelPaths
        )
    }

    /**
     * Strictly read-only pre-scan over a mounted `java.io.File` SD volume root.
     */
    fun scanFileVolume(
        volumeRoot: File,
        isPluginCard: Boolean,
        totalCapacityBytes: Long?,
        availableBytes: Long?,
        isWriteProtected: Boolean = !volumeRoot.canWrite(),
        isCancelled: () -> Boolean = { false }
    ): SdStorageScanResult {
        var media = StorageBucketStats()
        var picked = StorageBucketStats()
        var plugin = StorageBucketStats()
        var system = StorageBucketStats()
        var hasCropDir = false
        var deletableDirCount = 0
        val protectedLabels = mutableListOf<String>()

        fun isSymlink(file: File): Boolean {
            return runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)
        }

        fun walkInto(
            dir: File,
            depth: Int,
            countDirsAsDeletable: Boolean,
            onFile: (sizeBytes: Long, isLocked: Boolean) -> Unit
        ) {
            if (depth > MAX_TRAVERSAL_DEPTH || isCancelled()) return
            val children = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (child in children) {
                if (isCancelled()) return
                if (isSymlink(child)) continue
                if (child.isDirectory) {
                    if (countDirsAsDeletable) deletableDirCount++
                    walkInto(child, depth + 1, countDirsAsDeletable, onFile)
                } else if (child.isFile) {
                    val locked = isFileLockedForSafeClean(child)
                    onFile(child.length(), locked)
                }
            }
        }

        val rootChildren = runCatching { volumeRoot.listFiles() }.getOrNull().orEmpty()
        for (child in rootChildren) {
            if (isCancelled()) break
            if (isSymlink(child)) continue
            val isDir = child.isDirectory
            val policy = classifyRootEntry(child.name, isDir, isPluginCard)
            when (policy) {
                SdRootEntryPolicy.PLUGIN_PROTECTED -> {
                    protectedLabels.add(if (isDir) "${child.name}/" else child.name)
                    if (isDir) {
                        walkInto(child, 1, countDirsAsDeletable = false) { sz, lck ->
                            plugin = plugin.addFile(sz, lck)
                        }
                    } else if (child.isFile) {
                        plugin = plugin.addFile(child.length(), isFileLockedForSafeClean(child))
                    }
                }

                SdRootEntryPolicy.CROP_CLEAR_CONTENTS_ONLY -> {
                    hasCropDir = true
                    walkInto(child, 1, countDirsAsDeletable = true) { sz, lck ->
                        media = media.addFile(sz, lck)
                    }
                }

                SdRootEntryPolicy.SYSTEM_SKIPPED -> {
                    if (isDir) {
                        walkInto(child, 1, countDirsAsDeletable = false) { sz, lck ->
                            system = system.addFile(sz, lck)
                        }
                    } else if (child.isFile) {
                        system = system.addFile(child.length(), isFileLockedForSafeClean(child))
                    }
                }

                SdRootEntryPolicy.PICKED_DIR -> {
                    deletableDirCount++
                    walkInto(child, 1, countDirsAsDeletable = true) { sz, lck ->
                        picked = picked.addFile(sz, lck)
                    }
                }

                SdRootEntryPolicy.NORMAL_DELETABLE -> {
                    if (isDir) {
                        deletableDirCount++
                        walkInto(child, 1, countDirsAsDeletable = true) { sz, lck ->
                            media = media.addFile(sz, lck)
                        }
                    } else if (child.isFile) {
                        media = media.addFile(child.length(), isFileLockedForSafeClean(child))
                    }
                }
            }
        }

        return SdStorageScanResult(
            isPluginCard = isPluginCard,
            totalCapacityBytes = totalCapacityBytes?.takeIf { it > 0L },
            availableBytes = availableBytes?.coerceAtLeast(0L),
            isWriteProtected = isWriteProtected,
            mediaBucket = media,
            pickedBucket = picked,
            pluginBucket = plugin,
            systemBucket = system,
            presentProtectedItems = protectedLabels,
            hasCropDir = hasCropDir,
            deletableDirCount = deletableDirCount
        )
    }

    /**
     * Bottom-up recursive whitelist safe-clean over a mounted `java.io.File` SD volume root.
     */
    fun executeFileSafeClean(
        volumeRoot: File,
        isPluginCard: Boolean,
        deleteLockedFiles: Boolean,
        expectedTotalFiles: Int = 0,
        isCancelled: () -> Boolean = { false },
        onProgress: (SdSafeCleanProgress) -> Unit = {}
    ): SdSafeCleanResult {
        var deletedFiles = 0
        var deletedDirs = 0
        var freedBytes = 0L
        var skippedLockedFiles = 0
        var skippedLockedBytes = 0L
        var failedFiles = 0
        var cancelled = false
        var errorMessage: String? = null
        val deletedRelPaths = HashSet<String>()

        fun emitProgress(rootName: String, stage: SdSafeCleanStage) {
            onProgress(
                SdSafeCleanProgress(
                    deletedFiles = deletedFiles,
                    totalFiles = maxOf(expectedTotalFiles, deletedFiles),
                    freedBytes = freedBytes,
                    currentRootName = rootName,
                    stage = stage
                )
            )
        }

        fun deleteFileAllowingUnlock(file: File): Boolean {
            if (!file.exists()) return true
            if (file.delete()) return true
            if (deleteLockedFiles) {
                runCatching { file.setWritable(true) }
                return file.delete()
            }
            return false
        }

        fun isSymlink(file: File): Boolean {
            return runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)
        }

        fun cleanDirRecursive(
            dir: File,
            relPath: String,
            keepSelfDir: Boolean,
            rootLabel: String,
            depth: Int
        ): Boolean {
            if (depth > MAX_TRAVERSAL_DEPTH) return true
            if (isCancelled()) {
                cancelled = true
                return true
            }

            val children = runCatching { dir.listFiles() }.getOrNull() ?: run {
                failedFiles++
                return true
            }

            var hasRetainedChild = false
            val subDirs = ArrayList<File>()
            val files = ArrayList<File>()
            for (c in children) {
                if (isSymlink(c)) {
                    hasRetainedChild = true
                    continue
                }
                if (c.isDirectory) subDirs.add(c) else files.add(c)
            }

            for (sub in subDirs) {
                if (isCancelled()) {
                    cancelled = true
                    hasRetainedChild = true
                    break
                }
                val childRel = if (relPath.isEmpty()) sub.name else "$relPath/${sub.name}"
                val retained = cleanDirRecursive(
                    dir = sub,
                    relPath = childRel,
                    keepSelfDir = false,
                    rootLabel = rootLabel,
                    depth = depth + 1
                )
                if (retained) hasRetainedChild = true
            }

            for (file in files) {
                if (isCancelled()) {
                    cancelled = true
                    hasRetainedChild = true
                    break
                }
                val fileSize = file.length().coerceAtLeast(0L)
                val locked = isFileLockedForSafeClean(file)
                if (locked && !deleteLockedFiles) {
                    skippedLockedFiles++
                    skippedLockedBytes += fileSize
                    hasRetainedChild = true
                    continue
                }
                val ok = runCatching { deleteFileAllowingUnlock(file) }.getOrDefault(false)
                if (ok) {
                    deletedFiles++
                    freedBytes += fileSize
                    val childRel = if (relPath.isEmpty()) file.name else "$relPath/${file.name}"
                    deletedRelPaths.add(childRel)
                    emitProgress(rootLabel, SdSafeCleanStage.CLEANING)
                } else {
                    failedFiles++
                    hasRetainedChild = true
                }
            }

            if (cancelled) return true

            if (!keepSelfDir && !hasRetainedChild) {
                val ok = runCatching { deleteFileAllowingUnlock(dir) }.getOrDefault(false)
                return if (ok) {
                    deletedDirs++
                    false
                } else {
                    failedFiles++
                    true
                }
            }
            return true
        }

        emitProgress("", SdSafeCleanStage.PREPARING)
        val rootChildren = runCatching { volumeRoot.listFiles() }.getOrNull().orEmpty()
        for (child in rootChildren) {
            if (isCancelled()) {
                cancelled = true
                break
            }
            if (isSymlink(child)) continue
            val isDir = child.isDirectory
            val policy = classifyRootEntry(child.name, isDir, isPluginCard)
            if (policy == SdRootEntryPolicy.PLUGIN_PROTECTED || policy == SdRootEntryPolicy.SYSTEM_SKIPPED) {
                continue
            }

            when (policy) {
                SdRootEntryPolicy.CROP_CLEAR_CONTENTS_ONLY -> {
                    cleanDirRecursive(
                        dir = child,
                        relPath = child.name,
                        keepSelfDir = true,
                        rootLabel = child.name,
                        depth = 1
                    )
                }

                SdRootEntryPolicy.PICKED_DIR,
                SdRootEntryPolicy.NORMAL_DELETABLE -> {
                    if (isDir) {
                        cleanDirRecursive(
                            dir = child,
                            relPath = child.name,
                            keepSelfDir = false,
                            rootLabel = child.name,
                            depth = 1
                        )
                    } else if (child.isFile) {
                        val fileSize = child.length().coerceAtLeast(0L)
                        val locked = isFileLockedForSafeClean(child)
                        if (locked && !deleteLockedFiles) {
                            skippedLockedFiles++
                            skippedLockedBytes += fileSize
                        } else {
                            val ok = runCatching { deleteFileAllowingUnlock(child) }.getOrDefault(false)
                            if (ok) {
                                deletedFiles++
                                freedBytes += fileSize
                                deletedRelPaths.add(child.name)
                                emitProgress(child.name, SdSafeCleanStage.CLEANING)
                            } else {
                                failedFiles++
                            }
                        }
                    }
                }

                SdRootEntryPolicy.PLUGIN_PROTECTED,
                SdRootEntryPolicy.SYSTEM_SKIPPED -> Unit
            }
        }

        return SdSafeCleanResult(
            deletedFiles = deletedFiles,
            deletedDirs = deletedDirs,
            freedBytes = freedBytes,
            skippedLockedFiles = skippedLockedFiles,
            skippedLockedBytes = skippedLockedBytes,
            failedFiles = failedFiles,
            cancelled = cancelled,
            errorMessage = errorMessage,
            syncCount = 0,
            deletedRelativePaths = deletedRelPaths
        )
    }
}
