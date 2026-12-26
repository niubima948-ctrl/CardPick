package com.cardpick.app.data

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import android.system.Os
import androidx.documentfile.provider.DocumentFile
import com.cardpick.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Dual-mode Android coordinator for SD card storage pre-scan and safe whitelist-based clean.
 *
 * - USB Direct: read-only FatFs pre-scan (zero writes, zero sync, zero UI grid remount),
 *   and single write transaction via [UsbDirectWriteEngine.withWriteTransaction] with periodic sync.
 * - System Mount (`file://`): `StatFs` capacity + [SdCardSafeCleanCore.scanFileVolume] /
 *   [SdCardSafeCleanCore.executeFileSafeClean].
 * - System Mount (`SAF`): `DocumentsContract` roots capacity (fallback `Os.fstatvfs`),
 *   single-query child projection with `COLUMN_FLAGS` (`AM_RDO` parity), and bottom-up file-by-file delete.
 */
object SdCardStorageCleanEngine {

    private class ReadOnlyPartitionBlockDevice(
        private val delegate: WritableRawBlockDevice
    ) : WritableRawBlockDevice {
        override val blockSize: Int get() = delegate.blockSize
        override val blockCount: Long get() = delegate.blockCount
        override fun queryWriteProtected(): Boolean = true
        override fun readSectors(lba: Long, sectorCount: Int, dest: ByteArray, destOffset: Int): Boolean =
            delegate.readSectors(lba, sectorCount, dest, destOffset)
        override fun readSectorsVerified(lba: Long, sectorCount: Int, dest: ByteArray, destOffset: Int): Boolean =
            delegate.readSectorsVerified(lba, sectorCount, dest, destOffset)
        override fun writeSectorsVerified(lba: Long, sectorCount: Int, src: ByteArray, srcOffset: Int): Boolean = false
        override fun flushCache(): Boolean = true
        override fun close() = Unit
    }

    private data class SafEntry(
        val docId: String,
        val uri: Uri,
        val name: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val isReadOnly: Boolean
    )

    suspend fun scanStorage(
        context: Context,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        isPluginCard: Boolean,
        isCancelled: () -> Boolean = { false }
    ): Result<SdStorageScanResult> = withContext(Dispatchers.IO) {
        runCatching {
            when {
                isUsbDirectActive -> scanViaUsbDirect(isPluginCard, isCancelled)
                autoDir != null -> scanViaFileRoot(autoDir, isPluginCard, isCancelled)
                treeUri != null -> scanViaSafRoot(context, treeUri, folderName, isPluginCard, isCancelled)
                else -> throw IllegalStateException(
                    AppStrings.get(R.string.plugin_val_no_writable_card, "未检测到可写入的 SD 卡")
                )
            }
        }
    }

    suspend fun executeSafeClean(
        context: Context,
        isUsbDirectActive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String,
        isPluginCard: Boolean,
        deleteLockedFiles: Boolean,
        expectedTotalFiles: Int,
        isCancelled: () -> Boolean,
        onProgress: (SdSafeCleanProgress) -> Unit
    ): SdSafeCleanResult = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            when {
                isUsbDirectActive -> cleanViaUsbDirect(
                    isPluginCard = isPluginCard,
                    deleteLockedFiles = deleteLockedFiles,
                    expectedTotalFiles = expectedTotalFiles,
                    isCancelled = isCancelled,
                    onProgress = onProgress
                )

                autoDir != null -> {
                    val volumeRoot = A7cPluginProtocol.resolveFileVolumeRoot(autoDir)
                    if (!volumeRoot.exists() || !volumeRoot.isDirectory) {
                        SdSafeCleanResult(
                            failedFiles = 1,
                            errorMessage = AppStrings.get(R.string.plugin_val_no_writable_card, "未检测到可写入的 SD 卡")
                        )
                    } else if (!volumeRoot.canWrite()) {
                        SdSafeCleanResult(
                            failedFiles = 1,
                            errorMessage = AppStrings.get(R.string.sd_copy_blocked_readonly, "SD 卡当前无写入权限，请检查写保护开关")
                        )
                    } else {
                        SdCardSafeCleanCore.executeFileSafeClean(
                            volumeRoot = volumeRoot,
                            isPluginCard = isPluginCard,
                            deleteLockedFiles = deleteLockedFiles,
                            expectedTotalFiles = expectedTotalFiles,
                            isCancelled = isCancelled,
                            onProgress = onProgress
                        )
                    }
                }

                treeUri != null -> cleanViaSafRoot(
                    context = context,
                    treeUri = treeUri,
                    folderName = folderName,
                    isPluginCard = isPluginCard,
                    deleteLockedFiles = deleteLockedFiles,
                    expectedTotalFiles = expectedTotalFiles,
                    isCancelled = isCancelled,
                    onProgress = onProgress
                )

                else -> SdSafeCleanResult(
                    failedFiles = 1,
                    errorMessage = AppStrings.get(R.string.plugin_val_no_writable_card, "未检测到可写入的 SD 卡")
                )
            }
        }
    }

    private suspend fun scanViaUsbDirect(
        isPluginCard: Boolean,
        isCancelled: () -> Boolean
    ): SdStorageScanResult {
        return OtgThumbnailLoader.withHighPriorityOtg {
            UsbDirectDriveManager.ioMutex.withLock {
                val session = UsbDirectDriveManager.getActiveSession()
                    ?: throw IllegalStateException(
                        AppStrings.get(R.string.usb_err_session_closed, "USB 直连会话已关闭")
                    )
                if (session.blockDevice.isClosed) {
                    throw IllegalStateException(
                        AppStrings.get(R.string.usb_err_session_closed, "USB 直连会话已关闭")
                    )
                }
                if (session.blockDevice.is32BitLbaSaturated) {
                    throw IllegalStateException(
                        AppStrings.get(R.string.usb_err_over_2tb, "暂不支持超过 2 TB 的存储设备直连写入")
                    )
                }
                if (!FatFsNativeBridge.isAvailable()) {
                    throw IllegalStateException(
                        AppStrings.get(R.string.usb_err_engine_missing, "直连写入引擎未加载")
                    )
                }
                val fs = session.fileSystem
                val window = PartitionWindowBlockDevice(
                    delegate = session.blockDevice,
                    partitionStartLba = fs.partitionStartLba,
                    partitionSectorCount = fs.partitionSectorCount
                )
                val isWp = window.queryWriteProtected()
                val totalCapacityBytes = (fs.partitionSectorCount * session.blockDevice.blockSize.toLong())
                    .takeIf { it > 0L }
                val readOnlyWindow = ReadOnlyPartitionBlockDevice(window)
                FatFsNativeBridge.withMountedVolume(
                    blockDevice = readOnlyWindow,
                    precheckedWriteProtected = true
                ) { vol ->
                    SdCardSafeCleanCore.scanFatFsVolume(
                        vol = vol,
                        isPluginCard = isPluginCard,
                        totalCapacityBytes = totalCapacityBytes,
                        isWriteProtected = isWp,
                        isCancelled = isCancelled
                    )
                }
            }
        }
    }

    private suspend fun cleanViaUsbDirect(
        isPluginCard: Boolean,
        deleteLockedFiles: Boolean,
        expectedTotalFiles: Int,
        isCancelled: () -> Boolean,
        onProgress: (SdSafeCleanProgress) -> Unit
    ): SdSafeCleanResult {
        val session = UsbDirectDriveManager.getActiveSession()
            ?: return SdSafeCleanResult(
                failedFiles = 1,
                errorMessage = AppStrings.get(R.string.usb_err_session_closed, "USB 直连会话已关闭")
            )
        return try {
            UsbDirectWriteEngine.withWriteTransaction(
                session = session,
                tag = "safe-card-clean",
                runStandardRecovery = false,
                acquireOtgPermit = false,
                dirtyParentDirs = null
            ) { vol ->
                SdCardSafeCleanCore.executeFatFsSafeClean(
                    vol = vol,
                    isPluginCard = isPluginCard,
                    deleteLockedFiles = deleteLockedFiles,
                    expectedTotalFiles = expectedTotalFiles,
                    syncIntervalItems = SdCardSafeCleanCore.DEFAULT_SYNC_INTERVAL_ITEMS,
                    isCancelled = isCancelled,
                    onProgress = onProgress
                )
            }
        } catch (t: Throwable) {
            SdSafeCleanResult(
                failedFiles = 1,
                errorMessage = t.message ?: t.javaClass.simpleName
            )
        }
    }

    private fun scanViaFileRoot(
        autoDir: File,
        isPluginCard: Boolean,
        isCancelled: () -> Boolean
    ): SdStorageScanResult {
        val volumeRoot = A7cPluginProtocol.resolveFileVolumeRoot(autoDir)
        if (!volumeRoot.exists() || !volumeRoot.isDirectory) {
            throw IllegalStateException(
                AppStrings.get(R.string.plugin_val_no_writable_card, "未检测到可写入的 SD 卡")
            )
        }
        val statFs = runCatching { StatFs(volumeRoot.absolutePath) }.getOrNull()
        val totalBytes = statFs?.totalBytes?.takeIf { it > 0L }
            ?: volumeRoot.totalSpace.takeIf { it > 0L }
        val availBytes = statFs?.availableBytes?.takeIf { it >= 0L }
            ?: volumeRoot.usableSpace.takeIf { it >= 0L }
        return SdCardSafeCleanCore.scanFileVolume(
            volumeRoot = volumeRoot,
            isPluginCard = isPluginCard,
            totalCapacityBytes = totalBytes,
            availableBytes = availBytes,
            isWriteProtected = !volumeRoot.canWrite(),
            isCancelled = isCancelled
        )
    }

    private fun scanViaSafRoot(
        context: Context,
        treeUri: Uri,
        folderName: String,
        isPluginCard: Boolean,
        isCancelled: () -> Boolean
    ): SdStorageScanResult {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException(
                AppStrings.get(R.string.plugin_val_no_writable_card, "未检测到可写入的 SD 卡")
            )
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        val grantedName = rootDoc.name ?: folderName.ifBlank { "SD" }
        if (!A7cPluginProtocol.isSafTreeLikelyVolumeRoot(rootDocId, grantedName) || rootDocId.isNullOrBlank()) {
            throw IllegalStateException(
                AppStrings.get(R.string.sd_copy_blocked_saf_subdir, "需重新授权 SD 卡根目录")
            )
        }

        val (totalBytes, availBytes) = querySafCapacityBestEffort(context, treeUri, rootDocId, rootDoc.uri)

        var media = StorageBucketStats()
        var picked = StorageBucketStats()
        var plugin = StorageBucketStats()
        var system = StorageBucketStats()
        var hasCropDir = false
        var deletableDirCount = 0
        val protectedLabels = mutableListOf<String>()

        fun walkInto(
            parentDocId: String,
            depth: Int,
            countDirsAsDeletable: Boolean,
            onFile: (sizeBytes: Long, isReadOnly: Boolean) -> Unit
        ) {
            if (depth > SdCardSafeCleanCore.MAX_TRAVERSAL_DEPTH || isCancelled()) return
            val entries = querySafChildren(context, treeUri, parentDocId)
            for (entry in entries) {
                if (isCancelled()) return
                if (entry.isDirectory) {
                    if (countDirsAsDeletable) deletableDirCount++
                    walkInto(entry.docId, depth + 1, countDirsAsDeletable, onFile)
                } else {
                    onFile(entry.sizeBytes, entry.isReadOnly)
                }
            }
        }

        val rootEntries = querySafChildren(context, treeUri, rootDocId)
        for (entry in rootEntries) {
            if (isCancelled()) break
            val policy = SdCardSafeCleanCore.classifyRootEntry(entry.name, entry.isDirectory, isPluginCard)
            when (policy) {
                SdRootEntryPolicy.PLUGIN_PROTECTED -> {
                    protectedLabels.add(if (entry.isDirectory) "${entry.name}/" else entry.name)
                    if (entry.isDirectory) {
                        walkInto(entry.docId, 1, countDirsAsDeletable = false) { sz, rdo ->
                            plugin = plugin.addFile(sz, rdo)
                        }
                    } else {
                        plugin = plugin.addFile(entry.sizeBytes, entry.isReadOnly)
                    }
                }

                SdRootEntryPolicy.CROP_CLEAR_CONTENTS_ONLY -> {
                    hasCropDir = true
                    walkInto(entry.docId, 1, countDirsAsDeletable = true) { sz, rdo ->
                        media = media.addFile(sz, rdo)
                    }
                }

                SdRootEntryPolicy.SYSTEM_SKIPPED -> {
                    if (entry.isDirectory) {
                        walkInto(entry.docId, 1, countDirsAsDeletable = false) { sz, rdo ->
                            system = system.addFile(sz, rdo)
                        }
                    } else {
                        system = system.addFile(entry.sizeBytes, entry.isReadOnly)
                    }
                }

                SdRootEntryPolicy.PICKED_DIR -> {
                    deletableDirCount++
                    walkInto(entry.docId, 1, countDirsAsDeletable = true) { sz, rdo ->
                        picked = picked.addFile(sz, rdo)
                    }
                }

                SdRootEntryPolicy.NORMAL_DELETABLE -> {
                    if (entry.isDirectory) {
                        deletableDirCount++
                        walkInto(entry.docId, 1, countDirsAsDeletable = true) { sz, rdo ->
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
            totalCapacityBytes = totalBytes?.takeIf { it > 0L },
            availableBytes = availBytes?.takeIf { it >= 0L },
            isWriteProtected = !rootDoc.canWrite(),
            mediaBucket = media,
            pickedBucket = picked,
            pluginBucket = plugin,
            systemBucket = system,
            presentProtectedItems = protectedLabels,
            hasCropDir = hasCropDir,
            deletableDirCount = deletableDirCount
        )
    }

    private fun cleanViaSafRoot(
        context: Context,
        treeUri: Uri,
        folderName: String,
        isPluginCard: Boolean,
        deleteLockedFiles: Boolean,
        expectedTotalFiles: Int,
        isCancelled: () -> Boolean,
        onProgress: (SdSafeCleanProgress) -> Unit
    ): SdSafeCleanResult {
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: return SdSafeCleanResult(
                failedFiles = 1,
                errorMessage = AppStrings.get(R.string.plugin_val_no_writable_card, "未检测到可写入的 SD 卡")
            )
        val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        val grantedName = rootDoc.name ?: folderName.ifBlank { "SD" }
        if (!A7cPluginProtocol.isSafTreeLikelyVolumeRoot(rootDocId, grantedName) || rootDocId.isNullOrBlank()) {
            return SdSafeCleanResult(
                failedFiles = 1,
                errorMessage = AppStrings.get(R.string.sd_copy_blocked_saf_subdir, "需重新授权 SD 卡根目录")
            )
        }
        if (!rootDoc.canWrite()) {
            return SdSafeCleanResult(
                failedFiles = 1,
                errorMessage = AppStrings.get(R.string.sd_copy_blocked_readonly, "SD 卡当前无写入权限，请检查写保护开关")
            )
        }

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

        fun deleteSafDocument(uri: Uri): Boolean {
            return try {
                if (DocumentsContract.deleteDocument(context.contentResolver, uri)) {
                    true
                } else {
                    DocumentFile.fromSingleUri(context, uri)?.delete() == true
                }
            } catch (t: Throwable) {
                if (errorMessage == null) errorMessage = t.message
                false
            }
        }

        fun cleanDirRecursive(
            dir: SafEntry,
            relPath: String,
            keepSelfDir: Boolean,
            rootLabel: String,
            depth: Int
        ): Boolean {
            if (depth > SdCardSafeCleanCore.MAX_TRAVERSAL_DEPTH) return true
            if (isCancelled()) {
                cancelled = true
                return true
            }
            val children = querySafChildren(context, treeUri, dir.docId)
            var hasRetainedChild = false
            val subDirs = ArrayList<SafEntry>()
            val files = ArrayList<SafEntry>()
            for (c in children) {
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
                if (file.isReadOnly && !deleteLockedFiles) {
                    skippedLockedFiles++
                    skippedLockedBytes += file.sizeBytes
                    hasRetainedChild = true
                    continue
                }
                if (deleteSafDocument(file.uri)) {
                    deletedFiles++
                    freedBytes += file.sizeBytes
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
                return if (deleteSafDocument(dir.uri)) {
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
        val rootEntries = querySafChildren(context, treeUri, rootDocId)
        for (entry in rootEntries) {
            if (isCancelled()) {
                cancelled = true
                break
            }
            val policy = SdCardSafeCleanCore.classifyRootEntry(entry.name, entry.isDirectory, isPluginCard)
            if (policy == SdRootEntryPolicy.PLUGIN_PROTECTED || policy == SdRootEntryPolicy.SYSTEM_SKIPPED) {
                continue
            }

            when (policy) {
                SdRootEntryPolicy.CROP_CLEAR_CONTENTS_ONLY -> {
                    cleanDirRecursive(
                        dir = entry,
                        relPath = entry.name,
                        keepSelfDir = true,
                        rootLabel = entry.name,
                        depth = 1
                    )
                }

                SdRootEntryPolicy.PICKED_DIR,
                SdRootEntryPolicy.NORMAL_DELETABLE -> {
                    if (entry.isDirectory) {
                        cleanDirRecursive(
                            dir = entry,
                            relPath = entry.name,
                            keepSelfDir = false,
                            rootLabel = entry.name,
                            depth = 1
                        )
                    } else {
                        if (entry.isReadOnly && !deleteLockedFiles) {
                            skippedLockedFiles++
                            skippedLockedBytes += entry.sizeBytes
                        } else if (deleteSafDocument(entry.uri)) {
                            deletedFiles++
                            freedBytes += entry.sizeBytes
                            deletedRelPaths.add(entry.name)
                            emitProgress(entry.name, SdSafeCleanStage.CLEANING)
                        } else {
                            failedFiles++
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

    /**
     * Queries real total & available bytes for a SAF tree root without fabricating values.
     * Strategy:
     * 1. `DocumentsContract.buildRootsUri(authority)` matching the volume rootId.
     * 2. Fallback: `Os.fstatvfs(fd)` on the root document FD.
     * Returns `(null, null)` if neither source reports valid capacity.
     */
    private fun querySafCapacityBestEffort(
        context: Context,
        treeUri: Uri,
        rootDocId: String,
        rootDocUri: Uri
    ): Pair<Long?, Long?> {
        val authority = treeUri.authority
        val volumeRootId = rootDocId.substringBefore(':').trim()
        if (!authority.isNullOrBlank() && volumeRootId.isNotEmpty()) {
            val fromRoots = runCatching {
                val rootsUri = DocumentsContract.buildRootsUri(authority)
                val projection = arrayOf(
                    DocumentsContract.Root.COLUMN_ROOT_ID,
                    DocumentsContract.Root.COLUMN_CAPACITY_BYTES,
                    DocumentsContract.Root.COLUMN_AVAILABLE_BYTES
                )
                context.contentResolver.query(rootsUri, projection, null, null, null)?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_ROOT_ID)
                    val capIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_CAPACITY_BYTES)
                    val availIdx = cursor.getColumnIndex(DocumentsContract.Root.COLUMN_AVAILABLE_BYTES)
                    while (cursor.moveToNext()) {
                        val id = if (idIdx >= 0) cursor.getString(idIdx) else null
                        if (id != null && id.equals(volumeRootId, ignoreCase = true)) {
                            val cap = if (capIdx >= 0 && !cursor.isNull(capIdx)) {
                                cursor.getLong(capIdx).takeIf { it > 0L }
                            } else {
                                null
                            }
                            val avail = if (availIdx >= 0 && !cursor.isNull(availIdx)) {
                                cursor.getLong(availIdx).takeIf { it >= 0L }
                            } else {
                                null
                            }
                            return@use cap to avail
                        }
                    }
                    null
                }
            }.getOrNull()
            if (fromRoots != null && (fromRoots.first != null || fromRoots.second != null)) {
                return fromRoots
            }
        }

        val fromStatVfs = runCatching {
            context.contentResolver.openFileDescriptor(rootDocUri, "r")?.use { pfd ->
                val st = Os.fstatvfs(pfd.fileDescriptor)
                if (st.f_frsize <= 0L) return@use null
                val cap = if (st.f_blocks > 0L) (st.f_blocks * st.f_frsize).takeIf { it > 0L } else null
                val avail = if (st.f_bavail >= 0L) (st.f_bavail * st.f_frsize).takeIf { it >= 0L } else null
                cap to avail
            }
        }.getOrNull()
        return fromStatVfs ?: (null to null)
    }

    private fun querySafChildren(
        context: Context,
        treeUri: Uri,
        parentDocId: String
    ): List<SafEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_FLAGS
        )
        val fast = runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val flagsIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_FLAGS)
                if (idIdx < 0 || nameIdx < 0) return@use null
                val out = ArrayList<SafEntry>(cursor.count.coerceAtLeast(0))
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    val flags = if (flagsIdx >= 0 && !cursor.isNull(flagsIdx)) cursor.getInt(flagsIdx) else 0
                    val canDelete = (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0
                    val canWrite = (flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
                    val isReadOnly = !isDir && canDelete && !canWrite
                    out.add(
                        SafEntry(
                            docId = docId,
                            uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId),
                            name = name,
                            isDirectory = isDir,
                            sizeBytes = size,
                            isReadOnly = isReadOnly
                        )
                    )
                }
                out
            }
        }.getOrNull()
        if (fast != null) return fast

        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val parentDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?.let { if (parentDocId == DocumentsContract.getTreeDocumentId(treeUri)) it else DocumentFile.fromSingleUri(context, parentUri) }
            ?: return emptyList()
        return runCatching {
            parentDoc.listFiles().mapNotNull { doc ->
                val name = doc.name ?: return@mapNotNull null
                val docId = runCatching { DocumentsContract.getDocumentId(doc.uri) }.getOrNull() ?: return@mapNotNull null
                val isDir = doc.isDirectory
                val isReadOnly = !isDir && doc.exists() && !doc.canWrite()
                SafEntry(
                    docId = docId,
                    uri = doc.uri,
                    name = name,
                    isDirectory = isDir,
                    sizeBytes = doc.length().coerceAtLeast(0L),
                    isReadOnly = isReadOnly
                )
            }
        }.getOrDefault(emptyList())
    }
}
