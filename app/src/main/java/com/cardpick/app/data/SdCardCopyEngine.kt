package com.cardpick.app.data

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.documentfile.provider.DocumentFile
import com.cardpick.app.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

enum class SdCopyConflictStrategy {
    AUTO_NUMBER,
    OVERWRITE,
    SKIP
}

data class SdCopyOptions(
    val includeRaw: Boolean = true,
    val includeXmp: Boolean = false,
    val conflictStrategy: SdCopyConflictStrategy = SdCopyConflictStrategy.AUTO_NUMBER
)

enum class SdCopyItemKind {
    PRIMARY_JPG,
    RAW,
    XMP
}

data class SdCopyFileItem(
    val sourceUri: Uri?,
    val originalFileName: String,
    val sizeBytes: Long,
    val kind: SdCopyItemKind
)

data class SdCopyPhotoGroup(
    val photoKey: String,
    val primaryFileName: String,
    val primaryStem: String,
    val items: List<SdCopyFileItem>
)

data class SdCopySelectionSummary(
    val photoCount: Int,
    val rawPhotoCount: Int,
    val rawFileCount: Int,
    val xmpFileCount: Int,
    val rejectedPhotoCount: Int,
    val plannedFileCount: Int,
    val plannedTotalBytes: Long
)

sealed interface SdCopyTargetCheck {
    data object Checking : SdCopyTargetCheck
    data object BlockedNoCard : SdCopyTargetCheck
    data class BlockedSafSubdir(val grantedName: String) : SdCopyTargetCheck
    data object BlockedReadOnly : SdCopyTargetCheck
    data class BlockedUsbUnavailable(val reason: String) : SdCopyTargetCheck
    data class ReadyFile(
        val volumeRoot: File,
        val availableBytes: Long,
        val safetyReserveBytes: Long = SdCardCopyEngine.SAFETY_RESERVE_BYTES
    ) : SdCopyTargetCheck

    data class ReadySaf(
        val treeUri: Uri,
        val availableBytes: Long?,
        val safetyReserveBytes: Long = SdCardCopyEngine.SAFETY_RESERVE_BYTES
    ) : SdCopyTargetCheck

    data class ReadyUsbDirect(
        val sessionId: Long,
        val availableBytes: Long?,
        val safetyReserveBytes: Long = SdCardCopyEngine.SAFETY_RESERVE_BYTES
    ) : SdCopyTargetCheck
}

data class SdSpaceCheckResult(
    val sufficient: Boolean,
    val requiredWithReserveBytes: Long,
    val availableBytes: Long?,
    val deficitBytes: Long
)

enum class SdCopyFileActionKind {
    WRITE_NEW,
    OVERWRITE,
    SKIP_IDENTICAL,
    SKIP_CONFLICT
}

data class SdPlannedFileAction(
    val item: SdCopyFileItem,
    val targetFileName: String,
    val kind: SdCopyFileActionKind
)

data class SdPlannedGroupActions(
    val group: SdCopyPhotoGroup,
    val targetStem: String,
    val actions: List<SdPlannedFileAction>
)

data class SdCopyResult(
    val copiedPhotos: Int = 0,
    val skippedPhotos: Int = 0,
    val failedPhotos: Int = 0,
    val copiedFiles: Int = 0,
    val skippedFiles: Int = 0,
    val failedFiles: Int = 0,
    val cancelled: Boolean = false,
    val outOfSpace: Boolean = false,
    val errorMessage: String? = null
)

data class SdCopyRelatedDescriptor(
    val uri: Uri?,
    val name: String,
    val sizeBytes: Long,
    val isRaw: Boolean
)

data class SdCopyPhotoDescriptor(
    val key: String,
    val uri: Uri?,
    val name: String,
    val sizeBytes: Long,
    val flag: PhotoFlag = PhotoFlag.NONE,
    val relatedFiles: List<SdCopyRelatedDescriptor> = emptyList(),
    val hasCroppedVariant: Boolean = false
)

/**
 * Pure copy planning, conflict resolution, free-space guard, and system-mount streaming
 * copy engine for copying picked photos into `SD:/CardPick_Picked/`.
 *
 * Strictly isolated from `DCIM/`, `AVF_INFO/`, `PRIVATE/`, `mods/`, `ZVC/`, and `CROP/`.
 * Does NOT touch USB Direct / FatFs redline layers and NEVER triggers USB handoff.
 */
object SdCardCopyEngine {

    const val PICKED_FOLDER_NAME = "CardPick_Picked"
    const val PICKED_FOLDER_DISPLAY = "SD:/CardPick_Picked/"
    const val SAFETY_RESERVE_BYTES = 64L * 1024L * 1024L // 64 MiB
    const val COPY_BUFFER_BYTES = OtgIoEngine.STREAM_BUFFER_BYTES // 64 KiB
    const val TMP_SUFFIX = FatFsAtomicOperations.TMP_SUFFIX // ._cp_tmp.part
    const val BAK_SUFFIX = FatFsAtomicOperations.BAK_SUFFIX // ._cp_bak.part

    /**
     * Returns true when [dirName] matches the dedicated output folder (`CardPick_Picked`,
     * case-insensitive) so SD card photo scanners always skip it and never import duplicates.
     */
    fun isIgnoredPickedOutputDirName(dirName: String): Boolean {
        return dirName.equals(PICKED_FOLDER_NAME, ignoreCase = true)
    }

    /**
     * Extracts the primary filename stem (everything before the last `.`, or the full name).
     */
    fun extractStem(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }

    /**
     * Extracts the extension suffix of [fileName] relative to [primaryStem], preserving
     * compound extensions such as `.ARW.xmp` or `.JPG.xmp` so auto-numbered groups stay paired.
     */
    fun extractSuffixRelativeToStem(fileName: String, primaryStem: String): String {
        if (primaryStem.isNotEmpty() &&
            fileName.length > primaryStem.length &&
            fileName.startsWith(primaryStem, ignoreCase = true) &&
            fileName[primaryStem.length] == '.'
        ) {
            return fileName.substring(primaryStem.length)
        }
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(dot) else ""
    }

    /**
     * Expands selected [photos] into per-photo copy groups according to [options].
     * - Always includes each photo's primary JPG.
     * - Includes paired RAW (`isRaw == true`) only when [SdCopyOptions.includeRaw] is true.
     * - Includes paired `.xmp` sidecar only when [SdCopyOptions.includeXmp] is true.
     * - NEVER includes `SD:/CROP/` secondary crop variants (`croppedVariant`).
     */
    fun buildPhotoGroups(
        photos: List<SdPhoto>,
        options: SdCopyOptions
    ): List<SdCopyPhotoGroup> {
        return buildPhotoGroupsFromDescriptors(photos.map { it.toCopyDescriptor() }, options)
    }

    fun buildPhotoGroupsFromDescriptors(
        photos: List<SdCopyPhotoDescriptor>,
        options: SdCopyOptions
    ): List<SdCopyPhotoGroup> {
        return photos.map { photo ->
            val primaryStem = extractStem(photo.name)
            val items = buildList {
                add(
                    SdCopyFileItem(
                        sourceUri = photo.uri,
                        originalFileName = photo.name,
                        sizeBytes = photo.sizeBytes.coerceAtLeast(0L),
                        kind = SdCopyItemKind.PRIMARY_JPG
                    )
                )
                if (options.includeRaw) {
                    photo.relatedFiles
                        .filter { it.isRaw }
                        .forEach { raw ->
                            add(
                                SdCopyFileItem(
                                    sourceUri = raw.uri,
                                    originalFileName = raw.name,
                                    sizeBytes = raw.sizeBytes.coerceAtLeast(0L),
                                    kind = SdCopyItemKind.RAW
                                )
                            )
                        }
                }
                if (options.includeXmp) {
                    photo.relatedFiles
                        .filter { !it.isRaw && it.name.endsWith(".xmp", ignoreCase = true) }
                        .forEach { xmp ->
                            add(
                                SdCopyFileItem(
                                    sourceUri = xmp.uri,
                                    originalFileName = xmp.name,
                                    sizeBytes = xmp.sizeBytes.coerceAtLeast(0L),
                                    kind = SdCopyItemKind.XMP
                                )
                            )
                        }
                }
            }
            SdCopyPhotoGroup(
                photoKey = photo.key,
                primaryFileName = photo.name,
                primaryStem = primaryStem,
                items = items
            )
        }
    }

    /**
     * Computes live counts and byte totals for the confirmation sheet, reacting immediately
     * when the user toggles RAW or XMP switches.
     */
    fun summarizeSelection(
        photos: List<SdPhoto>,
        options: SdCopyOptions
    ): SdCopySelectionSummary {
        return summarizeDescriptors(photos.map { it.toCopyDescriptor() }, options)
    }

    fun summarizeDescriptors(
        photos: List<SdCopyPhotoDescriptor>,
        options: SdCopyOptions
    ): SdCopySelectionSummary {
        var rawPhotoCount = 0
        var rawFileCount = 0
        var xmpFileCount = 0
        var rejectedPhotoCount = 0

        for (photo in photos) {
            if (photo.flag == PhotoFlag.REJECTED) rejectedPhotoCount++
            val raws = photo.relatedFiles.count { it.isRaw }
            if (raws > 0) {
                rawPhotoCount++
                rawFileCount += raws
            }
            xmpFileCount += photo.relatedFiles.count {
                !it.isRaw && it.name.endsWith(".xmp", ignoreCase = true)
            }
        }

        val groups = buildPhotoGroupsFromDescriptors(photos, options)
        var plannedFileCount = 0
        var plannedTotalBytes = 0L
        for (group in groups) {
            plannedFileCount += group.items.size
            for (item in group.items) {
                plannedTotalBytes += item.sizeBytes
            }
        }

        return SdCopySelectionSummary(
            photoCount = photos.size,
            rawPhotoCount = rawPhotoCount,
            rawFileCount = rawFileCount,
            xmpFileCount = xmpFileCount,
            rejectedPhotoCount = rejectedPhotoCount,
            plannedFileCount = plannedFileCount,
            plannedTotalBytes = plannedTotalBytes
        )
    }

    private fun SdPhoto.toCopyDescriptor(): SdCopyPhotoDescriptor {
        return SdCopyPhotoDescriptor(
            key = key,
            uri = uri,
            name = name,
            sizeBytes = sizeBytes,
            flag = flag,
            relatedFiles = relatedFiles.map { rel ->
                SdCopyRelatedDescriptor(
                    uri = rel.uri,
                    name = rel.name,
                    sizeBytes = rel.sizeBytes,
                    isRaw = rel.isRaw
                )
            },
            hasCroppedVariant = croppedVariant != null
        )
    }

    /**
     * Evaluates whether [availableBytes] satisfies `plannedBytes + safetyReserveBytes` (64 MiB).
     * When [availableBytes] is null (SAF provider unable to report free space), returns
     * `sufficient = true` so execution proceeds with runtime ENOSPC protection.
     */
    fun evaluateFreeSpace(
        plannedBytes: Long,
        availableBytes: Long?,
        safetyReserveBytes: Long = SAFETY_RESERVE_BYTES
    ): SdSpaceCheckResult {
        val safePlanned = plannedBytes.coerceAtLeast(0L)
        val safeReserve = safetyReserveBytes.coerceAtLeast(0L)
        val requiredWithReserve = safePlanned + safeReserve
        if (availableBytes == null) {
            return SdSpaceCheckResult(
                sufficient = true,
                requiredWithReserveBytes = requiredWithReserve,
                availableBytes = null,
                deficitBytes = 0L
            )
        }
        val safeAvail = availableBytes.coerceAtLeast(0L)
        val deficit = (requiredWithReserve - safeAvail).coerceAtLeast(0L)
        return SdSpaceCheckResult(
            sufficient = safeAvail >= requiredWithReserve,
            requiredWithReserveBytes = requiredWithReserve,
            availableBytes = safeAvail,
            deficitBytes = deficit
        )
    }

    /**
     * Resolves target filenames and per-file actions for a single [group] against the mutable
     * [existingFilesLower] index (`lowercase filename -> sizeBytes`), mutating [existingFilesLower]
     * to reserve any newly written/overwritten entries for subsequent groups in the same batch.
     *
     * Rules:
     * 1. Identical name + identical size -> ALWAYS [SdCopyFileActionKind.SKIP_IDENTICAL].
     * 2. Same name + different size:
     *    - [SdCopyConflictStrategy.AUTO_NUMBER]: finds the lowest `_1`, `_2`, ... stem where no
     *      item in the group collides with a different-size file, assigning ALL files in the
     *      group (JPG, RAW, `.xmp`) the exact same numbered prefix so pairs never diverge.
     *    - [SdCopyConflictStrategy.OVERWRITE]: skips identical-size items, overwrites colliding
     *      different-size items, writes missing items.
     *    - [SdCopyConflictStrategy.SKIP]: skips colliding items (and skips sibling items if the
     *      primary JPG collided, avoiding orphaned RAW/XMP paired with a different photo).
     */
    fun resolveGroupPlan(
        group: SdCopyPhotoGroup,
        strategy: SdCopyConflictStrategy,
        existingFilesLower: MutableMap<String, Long>
    ): SdPlannedGroupActions {
        val baseStem = group.primaryStem
        val suffixes = group.items.map { extractSuffixRelativeToStem(it.originalFileName, baseStem) }

        fun candidateNameFor(stem: String, index: Int): String {
            return if (stem == baseStem) {
                group.items[index].originalFileName
            } else {
                "$stem${suffixes[index]}"
            }
        }

        fun hasDifferentSizeCollision(stem: String): Boolean {
            return group.items.indices.any { i ->
                val nameLower = candidateNameFor(stem, i).lowercase()
                val existingSize = existingFilesLower[nameLower]
                existingSize != null && existingSize != group.items[i].sizeBytes
            }
        }

        if (!hasDifferentSizeCollision(baseStem)) {
            val actions = group.items.mapIndexed { i, item ->
                val targetName = candidateNameFor(baseStem, i)
                val key = targetName.lowercase()
                if (existingFilesLower[key] == item.sizeBytes) {
                    SdPlannedFileAction(item, targetName, SdCopyFileActionKind.SKIP_IDENTICAL)
                } else {
                    existingFilesLower[key] = item.sizeBytes
                    SdPlannedFileAction(item, targetName, SdCopyFileActionKind.WRITE_NEW)
                }
            }
            return SdPlannedGroupActions(group = group, targetStem = baseStem, actions = actions)
        }

        return when (strategy) {
            SdCopyConflictStrategy.OVERWRITE -> {
                val actions = group.items.mapIndexed { i, item ->
                    val targetName = candidateNameFor(baseStem, i)
                    val key = targetName.lowercase()
                    val existingSize = existingFilesLower[key]
                    when {
                        existingSize == item.sizeBytes -> {
                            SdPlannedFileAction(item, targetName, SdCopyFileActionKind.SKIP_IDENTICAL)
                        }
                        existingSize != null -> {
                            existingFilesLower[key] = item.sizeBytes
                            SdPlannedFileAction(item, targetName, SdCopyFileActionKind.OVERWRITE)
                        }
                        else -> {
                            existingFilesLower[key] = item.sizeBytes
                            SdPlannedFileAction(item, targetName, SdCopyFileActionKind.WRITE_NEW)
                        }
                    }
                }
                SdPlannedGroupActions(group = group, targetStem = baseStem, actions = actions)
            }

            SdCopyConflictStrategy.SKIP -> {
                val primaryKey = group.items.firstOrNull()?.originalFileName?.lowercase()
                val primaryExisting = primaryKey?.let { existingFilesLower[it] }
                val primaryCollided = group.items.firstOrNull()?.let { p ->
                    primaryExisting != null && primaryExisting != p.sizeBytes
                } == true

                val actions = group.items.mapIndexed { i, item ->
                    val targetName = candidateNameFor(baseStem, i)
                    val key = targetName.lowercase()
                    val existingSize = existingFilesLower[key]
                    when {
                        existingSize == item.sizeBytes -> {
                            SdPlannedFileAction(item, targetName, SdCopyFileActionKind.SKIP_IDENTICAL)
                        }
                        existingSize != null || primaryCollided -> {
                            SdPlannedFileAction(item, targetName, SdCopyFileActionKind.SKIP_CONFLICT)
                        }
                        else -> {
                            existingFilesLower[key] = item.sizeBytes
                            SdPlannedFileAction(item, targetName, SdCopyFileActionKind.WRITE_NEW)
                        }
                    }
                }
                SdPlannedGroupActions(group = group, targetStem = baseStem, actions = actions)
            }

            SdCopyConflictStrategy.AUTO_NUMBER -> {
                var counter = 1
                var chosenStem = "${baseStem}_$counter"
                while (hasDifferentSizeCollision(chosenStem) && counter < 9999) {
                    counter++
                    chosenStem = "${baseStem}_$counter"
                }
                val actions = group.items.mapIndexed { i, item ->
                    val targetName = candidateNameFor(chosenStem, i)
                    val key = targetName.lowercase()
                    if (existingFilesLower[key] == item.sizeBytes) {
                        SdPlannedFileAction(item, targetName, SdCopyFileActionKind.SKIP_IDENTICAL)
                    } else {
                        existingFilesLower[key] = item.sizeBytes
                        SdPlannedFileAction(item, targetName, SdCopyFileActionKind.WRITE_NEW)
                    }
                }
                SdPlannedGroupActions(group = group, targetStem = chosenStem, actions = actions)
            }
        }
    }

    /**
     * Deletes any orphaned `._cp_tmp.part` or `._cp_bak.part` files inside [targetDir].
     * Returns the count of deleted temporary artifacts.
     */
    fun cleanupTempArtifactsInFileDir(targetDir: File): Int {
        if (!targetDir.exists() || !targetDir.isDirectory) return 0
        var cleaned = 0
        targetDir.listFiles().orEmpty().forEach { child ->
            if (child.isFile && isTempArtifactName(child.name)) {
                if (runCatching { child.delete() }.getOrDefault(false)) {
                    cleaned++
                }
            }
        }
        return cleaned
    }

    fun isTempArtifactName(name: String): Boolean {
        return name.endsWith(TMP_SUFFIX, ignoreCase = true) ||
            name.endsWith("$TMP_SUFFIX.bin", ignoreCase = true) ||
            name.endsWith(BAK_SUFFIX, ignoreCase = true) ||
            name.endsWith("$BAK_SUFFIX.bin", ignoreCase = true)
    }

    /**
     * Pure helper for checking whether an exception represents disk full (`ENOSPC`).
     */
    fun isOutOfSpaceError(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is ErrnoException && cur.errno == OsConstants.ENOSPC) return true
            if (cur is FatFsException && cur.fresult == FatFsNativeBridge.FR_DISK_FULL) return true
            val msg = cur.message.orEmpty()
            if (msg.contains("ENOSPC", ignoreCase = true) ||
                msg.contains("No space left", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    /**
     * Read-only adapter around [PartitionWindowBlockDevice] used strictly for asynchronous
     * `f_getfree` space preflight without issuing any disk writes, cache syncs, or FS remounts.
     */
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

    /**
     * Inspects current mount state and resolves [SdCopyTargetCheck].
     * For USB Direct, performs an async read-only FatFs `f_getfree` query on `Dispatchers.IO`
     * without triggering any writes, SCSI sync, or UI grid remount/flicker.
     */
    suspend fun inspectTarget(
        context: Context,
        isUsbDirectActive: Boolean,
        enableUsbDirectDrive: Boolean,
        autoDir: File?,
        treeUri: Uri?,
        folderName: String
    ): SdCopyTargetCheck = withContext(Dispatchers.IO) {
        if (isUsbDirectActive || enableUsbDirectDrive) {
            val session = UsbDirectDriveManager.getActiveSession()
            if (session == null || session.blockDevice.isClosed) {
                return@withContext SdCopyTargetCheck.BlockedNoCard
            }
            if (session.blockDevice.is32BitLbaSaturated) {
                return@withContext SdCopyTargetCheck.BlockedUsbUnavailable(
                    AppStrings.get(R.string.usb_err_over_2tb, "暂不支持超过 2 TB 的存储设备直连写入")
                )
            }
            if (!FatFsNativeBridge.isAvailable()) {
                return@withContext SdCopyTargetCheck.BlockedUsbUnavailable(
                    AppStrings.get(R.string.usb_err_engine_missing, "直连写入引擎未加载")
                )
            }
            return@withContext queryUsbDirectTargetCheck(session)
        }

        if (autoDir != null) {
            val volumeRoot = A7cPluginProtocol.resolveFileVolumeRoot(autoDir)
            if (!volumeRoot.exists() || !volumeRoot.isDirectory) {
                return@withContext SdCopyTargetCheck.BlockedNoCard
            }
            if (!volumeRoot.canWrite()) {
                return@withContext SdCopyTargetCheck.BlockedReadOnly
            }
            val avail = queryFileAvailableBytes(volumeRoot)
            return@withContext SdCopyTargetCheck.ReadyFile(
                volumeRoot = volumeRoot,
                availableBytes = avail
            )
        }

        if (treeUri != null) {
            val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            if (rootDoc == null || !rootDoc.exists()) {
                return@withContext SdCopyTargetCheck.BlockedNoCard
            }
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            val grantedName = rootDoc.name ?: folderName.ifBlank { "SD" }
            if (!A7cPluginProtocol.isSafTreeLikelyVolumeRoot(docId, grantedName)) {
                return@withContext SdCopyTargetCheck.BlockedSafSubdir(grantedName = grantedName)
            }
            if (!rootDoc.canWrite()) {
                return@withContext SdCopyTargetCheck.BlockedReadOnly
            }
            val avail = querySafAvailableBytesBestEffort(context, rootDoc.uri)
            return@withContext SdCopyTargetCheck.ReadySaf(
                treeUri = treeUri,
                availableBytes = avail
            )
        }

        SdCopyTargetCheck.BlockedNoCard
    }

    fun queryFileAvailableBytes(dir: File): Long {
        val statBytes = runCatching { StatFs(dir.absolutePath).availableBytes }.getOrNull()
        if (statBytes != null && statBytes >= 0L) return statBytes
        return dir.usableSpace.coerceAtLeast(0L)
    }

    private fun querySafAvailableBytesBestEffort(context: Context, uri: Uri): Long? {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val st = Os.fstatvfs(pfd.fileDescriptor)
                if (st.f_blocks <= 0L || st.f_frsize <= 0L) null else st.f_bavail * st.f_frsize
            }
        }.getOrNull()
    }

    private suspend fun queryUsbDirectTargetCheck(session: UsbDirectSession): SdCopyTargetCheck {
        return OtgThumbnailLoader.withHighPriorityOtg {
            UsbDirectDriveManager.ioMutex.withLock {
                withContext(Dispatchers.IO) {
                    if (session.blockDevice.isClosed) {
                        return@withContext SdCopyTargetCheck.BlockedNoCard
                    }
                    val fs = session.fileSystem
                    val window = PartitionWindowBlockDevice(
                        delegate = session.blockDevice,
                        partitionStartLba = fs.partitionStartLba,
                        partitionSectorCount = fs.partitionSectorCount
                    )
                    if (window.queryWriteProtected()) {
                        return@withContext SdCopyTargetCheck.BlockedReadOnly
                    }
                    val availBytes = runCatching {
                        val readOnlyWindow = ReadOnlyPartitionBlockDevice(window)
                        FatFsNativeBridge.withMountedVolume(
                            blockDevice = readOnlyWindow,
                            precheckedWriteProtected = true
                        ) { vol ->
                            vol.freeBytes()
                        }
                    }.getOrNull()
                    SdCopyTargetCheck.ReadyUsbDirect(
                        sessionId = session.sessionId,
                        availableBytes = availBytes
                    )
                }
            }
        }
    }

    /**
     * Executes atomic streaming copy of [photos] into `SD:/CardPick_Picked/` under system mount
     * or USB Direct (single FatFs transaction with native 64 KiB dual-handle streaming copy).
     * Supports cooperative cancellation at 64 KiB chunk boundaries and cleans up any partial
     * temporary files immediately upon cancellation or error.
     */
    suspend fun copyPhotosToSd(
        context: Context,
        target: SdCopyTargetCheck,
        photos: List<SdPhoto>,
        options: SdCopyOptions,
        isCancelled: () -> Boolean = { false },
        onProgress: (completedFiles: Int, totalFiles: Int) -> Unit
    ): SdCopyResult = withContext(Dispatchers.IO) {
        if (photos.isEmpty()) return@withContext SdCopyResult()
        val groups = buildPhotoGroups(photos, options)
        val totalFiles = groups.sumOf { it.items.size }

        OtgThumbnailLoader.withHighPriorityOtg {
            when (target) {
                is SdCopyTargetCheck.ReadyUsbDirect -> {
                    copyViaUsbDirect(
                        sessionId = target.sessionId,
                        groups = groups,
                        options = options,
                        totalFiles = totalFiles,
                        isCancelled = isCancelled,
                        onProgress = onProgress
                    )
                }

                is SdCopyTargetCheck.ReadyFile -> {
                    copyViaFileRoot(
                        context = context,
                        volumeRoot = target.volumeRoot,
                        groups = groups,
                        options = options,
                        totalFiles = totalFiles,
                        isCancelled = isCancelled,
                        onProgress = onProgress
                    )
                }

                is SdCopyTargetCheck.ReadySaf -> {
                    copyViaSafRoot(
                        context = context,
                        treeUri = target.treeUri,
                        groups = groups,
                        options = options,
                        totalFiles = totalFiles,
                        isCancelled = isCancelled,
                        onProgress = onProgress
                    )
                }

                is SdCopyTargetCheck.BlockedUsbUnavailable -> SdCopyResult(
                    failedPhotos = photos.size,
                    errorMessage = target.reason
                )

                is SdCopyTargetCheck.BlockedSafSubdir -> SdCopyResult(
                    failedPhotos = photos.size,
                    errorMessage = AppStrings.get(
                        R.string.sd_copy_blocked_saf_subdir,
                        "需重新授权 SD 卡根目录"
                    )
                )

                SdCopyTargetCheck.BlockedReadOnly -> SdCopyResult(
                    failedPhotos = photos.size,
                    errorMessage = AppStrings.get(
                        R.string.sd_copy_blocked_readonly,
                        "SD 卡当前无写入权限，请检查写保护开关"
                    )
                )

                SdCopyTargetCheck.BlockedNoCard,
                SdCopyTargetCheck.Checking -> SdCopyResult(
                    failedPhotos = photos.size,
                    errorMessage = AppStrings.get(
                        R.string.plugin_val_no_writable_card,
                        "未检测到可写入的 SD 卡"
                    )
                )
            }
        }
    }

    /**
     * Pure JVM-testable single-transaction FatFs streaming copy runner.
     * Exercises `/CardPick_Picked` ensureDir, orphaned temp recovery, existing-file scan,
     * auto-skip/auto-number conflict resolution, strict 64 MiB reserve check, per-file byte budget
     * guard, 64 KiB dual-handle streaming copy, chunk-boundary cancellation, and final `sync()`.
     */
    internal fun executeFatFsCopyBatch(
        vol: FatFsVolumeOps,
        groups: List<SdCopyPhotoGroup>,
        options: SdCopyOptions,
        totalFiles: Int,
        resolveSourcePath: (SdCopyFileItem) -> String?,
        isCancelled: () -> Boolean = { false },
        onProgress: (completedFiles: Int, totalFiles: Int) -> Unit,
        onFileByteProgress: ((fileName: String, bytesCopied: Long, totalBytes: Long) -> Unit)? = null
    ): SdCopyResult {
        if (groups.isEmpty()) return SdCopyResult()
        val pickedDir = FatFsAtomicOperations.PICKED_DIR_PATH
        var touchedDisk = false

        val dirStat = vol.stat(pickedDir)
        if (dirStat == null) {
            vol.ensureDir(pickedDir)
            touchedDisk = true
        } else if (!dirStat.isDirectory) {
            return SdCopyResult(
                failedPhotos = groups.size,
                failedFiles = totalFiles,
                errorMessage = "同名文件阻塞目录创建 ($pickedDir)"
            )
        }

        // Clean any historical orphaned temp / backup artifacts before scanning existing entries
        val recovery = FatFsAtomicOperations.recoverDirectory(vol, pickedDir)
        if (recovery.totalActions > 0) {
            touchedDisk = true
        }

        val existingLower = HashMap<String, Long>()
        vol.listDir(pickedDir).forEach { entry ->
            if (!entry.isDirectory && !FatFsAtomicOperations.isInternalArtifactName(entry.name)) {
                existingLower[entry.name.lowercase()] = entry.sizeBytes.coerceAtLeast(0L)
            }
        }

        val plannedGroups = groups.map { group ->
            resolveGroupPlan(group, options.conflictStrategy, existingLower)
        }

        val bytesToActuallyWrite = plannedGroups.sumOf { plan ->
            plan.actions.sumOf { act ->
                when (act.kind) {
                    SdCopyFileActionKind.WRITE_NEW,
                    SdCopyFileActionKind.OVERWRITE -> act.item.sizeBytes
                    SdCopyFileActionKind.SKIP_IDENTICAL,
                    SdCopyFileActionKind.SKIP_CONFLICT -> 0L
                }
            }
        }

        var remainingFreeBudget = Long.MAX_VALUE
        if (bytesToActuallyWrite > 0L) {
            val liveFree = vol.freeBytes()
            val spaceCheck = evaluateFreeSpace(bytesToActuallyWrite, liveFree, SAFETY_RESERVE_BYTES)
            if (!spaceCheck.sufficient) {
                return SdCopyResult(
                    failedPhotos = groups.size,
                    failedFiles = totalFiles,
                    outOfSpace = true
                )
            }
            remainingFreeBudget = liveFree
        }

        var copiedPhotos = 0
        var skippedPhotos = 0
        var failedPhotos = 0
        var copiedFiles = 0
        var skippedFiles = 0
        var failedFiles = 0
        var processedFiles = 0
        var cancelled = false
        var outOfSpace = false
        var writeProtectedAbort = false
        var lastError: String? = null

        for (plan in plannedGroups) {
            if (isCancelled()) {
                cancelled = true
                break
            }
            var groupWritten = 0
            var groupFailed = 0

            for (action in plan.actions) {
                if (isCancelled()) {
                    cancelled = true
                    break
                }
                when (action.kind) {
                    SdCopyFileActionKind.SKIP_IDENTICAL,
                    SdCopyFileActionKind.SKIP_CONFLICT -> {
                        skippedFiles++
                        processedFiles++
                        onProgress(processedFiles, totalFiles)
                    }

                    SdCopyFileActionKind.WRITE_NEW,
                    SdCopyFileActionKind.OVERWRITE -> {
                        val srcPath = resolveSourcePath(action.item)
                        if (srcPath.isNullOrBlank()) {
                            lastError = "无法解析源文件路径：${action.item.originalFileName}"
                            groupFailed++
                            failedFiles++
                            processedFiles++
                            onProgress(processedFiles, totalFiles)
                            continue
                        }

                        val srcStat = vol.stat(srcPath)
                        if (srcStat == null || srcStat.isDirectory) {
                            lastError = "源文件不存在：${action.item.originalFileName}"
                            groupFailed++
                            failedFiles++
                            processedFiles++
                            onProgress(processedFiles, totalFiles)
                            continue
                        }

                        val neededBytes = maxOf(srcStat.sizeBytes, action.item.sizeBytes)
                        if (remainingFreeBudget < neededBytes + SAFETY_RESERVE_BYTES) {
                            outOfSpace = true
                            groupFailed++
                            failedFiles++
                            break
                        }

                        val targetPath = "$pickedDir/${action.targetFileName}"
                        val bakPath = FatFsAtomicOperations.backupPathFor(targetPath)
                        var stagedBackup = false
                        val cb = object : FatFsStreamCopyCallback {
                            override fun isCancelled(): Boolean = isCancelled()
                            override fun onProgress(bytesCopied: Long, totalBytes: Long) {
                                onFileByteProgress?.invoke(action.targetFileName, bytesCopied, totalBytes)
                            }
                        }

                        val copyAttempt = runCatching {
                            if (action.kind == SdCopyFileActionKind.OVERWRITE && vol.exists(targetPath)) {
                                FatFsAtomicOperations.forceUnlinkInternalArtifact(vol, bakPath)
                                vol.rename(targetPath, bakPath)
                                stagedBackup = true
                            }
                            val res = FatFsAtomicOperations.atomicCopyFileStreaming(
                                vol = vol,
                                srcPath = srcPath,
                                targetPath = targetPath,
                                verifyJpeg = action.item.kind == SdCopyItemKind.PRIMARY_JPG,
                                callback = cb
                            )
                            if (res.cancelled) {
                                if (stagedBackup) {
                                    runCatching {
                                        if (!vol.exists(targetPath) && vol.exists(bakPath)) {
                                            vol.rename(bakPath, targetPath)
                                        }
                                    }
                                }
                            } else if (stagedBackup) {
                                runCatching { FatFsAtomicOperations.forceUnlinkInternalArtifact(vol, bakPath) }
                            }
                            res
                        }

                        copyAttempt.fold(
                            onSuccess = { res ->
                                if (res.cancelled) {
                                    cancelled = true
                                } else {
                                    touchedDisk = true
                                    remainingFreeBudget = (remainingFreeBudget - res.bytesCopied).coerceAtLeast(0L)
                                    groupWritten++
                                    copiedFiles++
                                    processedFiles++
                                    onProgress(processedFiles, totalFiles)
                                }
                            },
                            onFailure = { err ->
                                if (stagedBackup) {
                                    runCatching {
                                        if (!vol.exists(targetPath) && vol.exists(bakPath)) {
                                            vol.rename(bakPath, targetPath)
                                        }
                                    }
                                }
                                if (err is UsbWriteProtectedException) {
                                    lastError = err.message
                                    writeProtectedAbort = true
                                } else if (isOutOfSpaceError(err)) {
                                    outOfSpace = true
                                } else {
                                    lastError = err.message
                                }
                                groupFailed++
                                failedFiles++
                                processedFiles++
                                onProgress(processedFiles, totalFiles)
                            }
                        )

                        if (cancelled || outOfSpace || writeProtectedAbort) break
                    }
                }
            }

            if (cancelled) {
                break
            }

            when {
                groupFailed > 0 -> failedPhotos++
                groupWritten > 0 -> copiedPhotos++
                else -> skippedPhotos++
            }

            if (outOfSpace || writeProtectedAbort) {
                val remainingPhotos = (groups.size - copiedPhotos - skippedPhotos - failedPhotos)
                    .coerceAtLeast(0)
                failedPhotos += remainingPhotos
                break
            }
        }

        if (touchedDisk && !writeProtectedAbort) {
            runCatching { vol.sync() }
        }

        return SdCopyResult(
            copiedPhotos = copiedPhotos,
            skippedPhotos = skippedPhotos,
            failedPhotos = failedPhotos,
            copiedFiles = copiedFiles,
            skippedFiles = skippedFiles,
            failedFiles = failedFiles,
            cancelled = cancelled,
            outOfSpace = outOfSpace,
            errorMessage = lastError
        )
    }

    private suspend fun copyViaUsbDirect(
        sessionId: Long,
        groups: List<SdCopyPhotoGroup>,
        options: SdCopyOptions,
        totalFiles: Int,
        isCancelled: () -> Boolean,
        onProgress: (completedFiles: Int, totalFiles: Int) -> Unit
    ): SdCopyResult {
        val session = UsbDirectDriveManager.getActiveSession()
        if (session == null || session.sessionId != sessionId || session.blockDevice.isClosed) {
            return SdCopyResult(
                failedPhotos = groups.size,
                failedFiles = totalFiles,
                errorMessage = AppStrings.get(R.string.usb_err_session_closed, "USB 直连会话已关闭")
            )
        }
        if (!UsbDirectWriteEngine.shouldUseDirectWrite(session, UsbDirectWriteMode.ALL_VERIFIED)) {
            return SdCopyResult(
                failedPhotos = groups.size,
                failedFiles = totalFiles,
                errorMessage = AppStrings.get(R.string.usb_err_engine_missing, "直连写入引擎未加载")
            )
        }

        return try {
            UsbDirectWriteEngine.withWriteTransaction(
                session = session,
                tag = "copy-picked(${groups.size})",
                runStandardRecovery = true,
                acquireOtgPermit = false,
                dirtyParentDirs = setOf("", PICKED_FOLDER_NAME)
            ) { vol ->
                executeFatFsCopyBatch(
                    vol = vol,
                    groups = groups,
                    options = options,
                    totalFiles = totalFiles,
                    resolveSourcePath = { item ->
                        val uri = item.sourceUri ?: return@executeFatFsCopyBatch null
                        if (uri.scheme != UsbDirectDriveManager.URI_SCHEME ||
                            uri.authority != session.sessionId.toString()
                        ) {
                            return@executeFatFsCopyBatch null
                        }
                        val rel = UsbDirectDriveManager.extractRelativePath(uri)
                            ?: return@executeFatFsCopyBatch null
                        "/$rel"
                    },
                    isCancelled = isCancelled,
                    onProgress = onProgress
                )
            }
        } catch (wp: UsbWriteProtectedException) {
            SdCopyResult(
                failedPhotos = groups.size,
                failedFiles = totalFiles,
                errorMessage = wp.message ?: AppStrings.get(
                    R.string.sd_copy_blocked_readonly,
                    "SD 卡当前无写入权限，请检查物理写保护开关或权限"
                )
            )
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            SdCopyResult(
                failedPhotos = groups.size,
                failedFiles = totalFiles,
                outOfSpace = isOutOfSpaceError(t),
                errorMessage = t.message
            )
        }
    }

    /**
     * Pure JVM-testable `file://` copy runner accepting an injectable [openSourceStream] lambda
     * so unit tests can directly exercise streaming copy, 64 MiB reserve checks, temp cleanup,
     * auto-numbering, and mid-stream cancellation without Android framework mocks.
     */
    internal suspend fun executeFileCopyBatch(
        volumeRoot: File,
        groups: List<SdCopyPhotoGroup>,
        options: SdCopyOptions,
        totalFiles: Int,
        queryAvailableBytes: (File) -> Long = ::queryFileAvailableBytes,
        openSourceStream: (SdCopyFileItem) -> InputStream?,
        isCancelled: () -> Boolean = { false },
        onProgress: suspend (completedFiles: Int, totalFiles: Int) -> Unit
    ): SdCopyResult {
        val ctx = currentCoroutineContext()
        val checkActive = {
            if (isCancelled()) throw CancellationException("User cancelled")
            ctx.ensureActive()
        }
        val existingPickedDir = volumeRoot.listFiles()?.firstOrNull {
            it.isDirectory && isIgnoredPickedOutputDirName(it.name)
        }
        val targetDir = existingPickedDir ?: File(volumeRoot, PICKED_FOLDER_NAME)
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return SdCopyResult(
                failedPhotos = groups.size,
                failedFiles = totalFiles,
                errorMessage = "无法创建目录 $PICKED_FOLDER_DISPLAY"
            )
        }

        // Clean any historical orphaned temp files before scanning existing entries
        cleanupTempArtifactsInFileDir(targetDir)

        val existingLower = HashMap<String, Long>()
        targetDir.listFiles().orEmpty().forEach { child ->
            if (child.isFile && !isTempArtifactName(child.name)) {
                existingLower[child.name.lowercase()] = child.length().coerceAtLeast(0L)
            }
        }

        val plannedGroups = groups.map { group ->
            resolveGroupPlan(group, options.conflictStrategy, existingLower)
        }

        val bytesToActuallyWrite = plannedGroups.sumOf { plan ->
            plan.actions.sumOf { act ->
                when (act.kind) {
                    SdCopyFileActionKind.WRITE_NEW,
                    SdCopyFileActionKind.OVERWRITE -> act.item.sizeBytes
                    SdCopyFileActionKind.SKIP_IDENTICAL,
                    SdCopyFileActionKind.SKIP_CONFLICT -> 0L
                }
            }
        }
        if (bytesToActuallyWrite > 0L) {
            val avail = queryAvailableBytes(volumeRoot)
            val spaceCheck = evaluateFreeSpace(bytesToActuallyWrite, avail, SAFETY_RESERVE_BYTES)
            if (!spaceCheck.sufficient) {
                return SdCopyResult(
                    failedPhotos = groups.size,
                    failedFiles = totalFiles,
                    outOfSpace = true
                )
            }
        }

        var copiedPhotos = 0
        var skippedPhotos = 0
        var failedPhotos = 0
        var copiedFiles = 0
        var skippedFiles = 0
        var failedFiles = 0
        var processedFiles = 0
        var outOfSpace = false
        var lastError: String? = null

        try {
            for (plan in plannedGroups) {
                checkActive()
                var groupWritten = 0
                var groupFailed = 0

                for (action in plan.actions) {
                    checkActive()
                    when (action.kind) {
                        SdCopyFileActionKind.SKIP_IDENTICAL,
                        SdCopyFileActionKind.SKIP_CONFLICT -> {
                            skippedFiles++
                            processedFiles++
                            onProgress(processedFiles, totalFiles)
                        }

                        SdCopyFileActionKind.WRITE_NEW,
                        SdCopyFileActionKind.OVERWRITE -> {
                            val liveAvail = queryAvailableBytes(volumeRoot)
                            if (liveAvail < action.item.sizeBytes + SAFETY_RESERVE_BYTES) {
                                outOfSpace = true
                                groupFailed++
                                failedFiles++
                                break
                            }

                            val targetFile = File(targetDir, action.targetFileName)
                            val ok = copySingleFileAtomically(
                                item = action.item,
                                targetFile = targetFile,
                                overwrite = action.kind == SdCopyFileActionKind.OVERWRITE,
                                openSourceStream = openSourceStream,
                                checkActive = checkActive
                            ).fold(
                                onSuccess = { true },
                                onFailure = { err ->
                                    if (err is CancellationException) throw err
                                    if (isOutOfSpaceError(err)) {
                                        outOfSpace = true
                                    } else {
                                        lastError = err.message
                                    }
                                    false
                                }
                            )

                            if (ok) {
                                groupWritten++
                                copiedFiles++
                            } else {
                                groupFailed++
                                failedFiles++
                            }
                            processedFiles++
                            onProgress(processedFiles, totalFiles)
                            if (outOfSpace) break
                        }
                    }
                }

                when {
                    groupFailed > 0 -> failedPhotos++
                    groupWritten > 0 -> copiedPhotos++
                    else -> skippedPhotos++
                }

                if (outOfSpace) {
                    val remainingPhotos = (groups.size - copiedPhotos - skippedPhotos - failedPhotos)
                        .coerceAtLeast(0)
                    failedPhotos += remainingPhotos
                    break
                }
            }
        } catch (_: CancellationException) {
            cleanupTempArtifactsInFileDir(targetDir)
            return SdCopyResult(
                copiedPhotos = copiedPhotos,
                skippedPhotos = skippedPhotos,
                failedPhotos = failedPhotos,
                copiedFiles = copiedFiles,
                skippedFiles = skippedFiles,
                failedFiles = failedFiles,
                cancelled = true
            )
        }

        return SdCopyResult(
            copiedPhotos = copiedPhotos,
            skippedPhotos = skippedPhotos,
            failedPhotos = failedPhotos,
            copiedFiles = copiedFiles,
            skippedFiles = skippedFiles,
            failedFiles = failedFiles,
            cancelled = false,
            outOfSpace = outOfSpace,
            errorMessage = lastError
        )
    }

    private fun copySingleFileAtomically(
        item: SdCopyFileItem,
        targetFile: File,
        overwrite: Boolean,
        openSourceStream: (SdCopyFileItem) -> InputStream?,
        checkActive: () -> Unit
    ): Result<Unit> {
        val parent = targetFile.parentFile ?: return Result.failure(IOException("无效目标目录"))
        val tmpFile = File(parent, "${targetFile.name}$TMP_SUFFIX")
        val bakFile = File(parent, "${targetFile.name}$BAK_SUFFIX")
        if (tmpFile.exists()) runCatching { tmpFile.delete() }

        try {
            val input = openSourceStream(item)
                ?: return Result.failure(IOException("无法打开源文件：${item.originalFileName}"))

            val copyResult = input.use { src ->
                FileOutputStream(tmpFile, false).use { out ->
                    val res = OtgIoEngine.copyStreamVerified(
                        input = src,
                        output = out,
                        expectedBytes = item.sizeBytes,
                        verifyJpeg = item.kind == SdCopyItemKind.PRIMARY_JPG,
                        bufferSize = COPY_BUFFER_BYTES,
                        checkActive = checkActive
                    )
                    if (res is OtgCopyResult.Success) {
                        out.flush()
                        runCatching { out.fd.sync() }
                    }
                    res
                }
            }

            if (copyResult !is OtgCopyResult.Success) {
                runCatching { tmpFile.delete() }
                return Result.failure(IOException("文件校验未通过：${item.originalFileName}"))
            }
            if (!tmpFile.exists() || (item.sizeBytes > 0L && tmpFile.length() != item.sizeBytes)) {
                runCatching { tmpFile.delete() }
                return Result.failure(IOException("落盘字节数校验失败：${item.originalFileName}"))
            }

            var backedUp = false
            if (targetFile.exists()) {
                if (!overwrite) {
                    runCatching { tmpFile.delete() }
                    return Result.failure(IOException("目标文件已存在：${targetFile.name}"))
                }
                if (bakFile.exists()) runCatching { bakFile.delete() }
                if (targetFile.renameTo(bakFile)) {
                    backedUp = true
                } else if (!targetFile.delete()) {
                    runCatching { tmpFile.delete() }
                    return Result.failure(IOException("无法覆盖旧文件：${targetFile.name}"))
                }
            }

            if (!tmpFile.renameTo(targetFile)) {
                runCatching { tmpFile.delete() }
                if (backedUp && bakFile.exists() && !targetFile.exists()) {
                    runCatching { bakFile.renameTo(targetFile) }
                }
                return Result.failure(IOException("提交目标文件失败：${targetFile.name}"))
            }

            if (backedUp && bakFile.exists()) {
                runCatching { bakFile.delete() }
            }
            return Result.success(Unit)
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            if (t is CancellationException) throw t
            return Result.failure(t)
        }
    }

    private suspend fun copyViaFileRoot(
        context: Context,
        volumeRoot: File,
        groups: List<SdCopyPhotoGroup>,
        options: SdCopyOptions,
        totalFiles: Int,
        isCancelled: () -> Boolean,
        onProgress: (completedFiles: Int, totalFiles: Int) -> Unit
    ): SdCopyResult {
        return executeFileCopyBatch(
            volumeRoot = volumeRoot,
            groups = groups,
            options = options,
            totalFiles = totalFiles,
            openSourceStream = { item -> openItemStream(context, item) },
            isCancelled = isCancelled,
            onProgress = { done, total ->
                withContext(Dispatchers.Main) {
                    onProgress(done, total)
                }
            }
        )
    }

    private suspend fun copyViaSafRoot(
        context: Context,
        treeUri: Uri,
        groups: List<SdCopyPhotoGroup>,
        options: SdCopyOptions,
        totalFiles: Int,
        isCancelled: () -> Boolean,
        onProgress: (completedFiles: Int, totalFiles: Int) -> Unit
    ): SdCopyResult {
        val ctx = currentCoroutineContext()
        val checkActive = {
            if (isCancelled()) throw CancellationException("User cancelled")
            ctx.ensureActive()
        }
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri)
            ?: return SdCopyResult(
                failedPhotos = groups.size,
                failedFiles = totalFiles,
                errorMessage = AppStrings.get(R.string.plugin_val_no_writable_card, "未检测到可写入的 SD 卡")
            )

        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        val grantedName = rootDoc.name.orEmpty()
        if (!A7cPluginProtocol.isSafTreeLikelyVolumeRoot(docId, grantedName)) {
            return SdCopyResult(
                failedPhotos = groups.size,
                failedFiles = totalFiles,
                errorMessage = AppStrings.get(R.string.sd_copy_blocked_saf_subdir, "需重新授权 SD 卡根目录")
            )
        }

        val targetDirDoc = rootDoc.listFiles().firstOrNull {
            it.isDirectory && isIgnoredPickedOutputDirName(it.name.orEmpty())
        } ?: rootDoc.createDirectory(PICKED_FOLDER_NAME)
            ?: return SdCopyResult(
                failedPhotos = groups.size,
                failedFiles = totalFiles,
                errorMessage = "无法在 SD 卡根目录创建 $PICKED_FOLDER_NAME"
            )

        // Clean stale temp docs and build existing file index
        val existingLower = HashMap<String, Long>()
        val existingDocByLower = HashMap<String, DocumentFile>()
        targetDirDoc.listFiles().forEach { child ->
            val name = child.name ?: return@forEach
            if (child.isFile) {
                if (isTempArtifactName(name)) {
                    runCatching { child.delete() }
                } else {
                    val key = name.lowercase()
                    existingLower[key] = child.length().coerceAtLeast(0L)
                    existingDocByLower[key] = child
                }
            }
        }

        val plannedGroups = groups.map { group ->
            resolveGroupPlan(group, options.conflictStrategy, existingLower)
        }

        val bytesToActuallyWrite = plannedGroups.sumOf { plan ->
            plan.actions.sumOf { act ->
                when (act.kind) {
                    SdCopyFileActionKind.WRITE_NEW,
                    SdCopyFileActionKind.OVERWRITE -> act.item.sizeBytes
                    SdCopyFileActionKind.SKIP_IDENTICAL,
                    SdCopyFileActionKind.SKIP_CONFLICT -> 0L
                }
            }
        }
        if (bytesToActuallyWrite > 0L) {
            val avail = querySafAvailableBytesBestEffort(context, rootDoc.uri)
            val spaceCheck = evaluateFreeSpace(bytesToActuallyWrite, avail, SAFETY_RESERVE_BYTES)
            if (!spaceCheck.sufficient) {
                return SdCopyResult(
                    failedPhotos = groups.size,
                    failedFiles = totalFiles,
                    outOfSpace = true
                )
            }
        }

        var copiedPhotos = 0
        var skippedPhotos = 0
        var failedPhotos = 0
        var copiedFiles = 0
        var skippedFiles = 0
        var failedFiles = 0
        var processedFiles = 0
        var outOfSpace = false
        var lastError: String? = null

        try {
            for (plan in plannedGroups) {
                checkActive()
                var groupWritten = 0
                var groupFailed = 0

                for (action in plan.actions) {
                    checkActive()
                    when (action.kind) {
                        SdCopyFileActionKind.SKIP_IDENTICAL,
                        SdCopyFileActionKind.SKIP_CONFLICT -> {
                            skippedFiles++
                            processedFiles++
                            withContext(Dispatchers.Main) { onProgress(processedFiles, totalFiles) }
                        }

                        SdCopyFileActionKind.WRITE_NEW,
                        SdCopyFileActionKind.OVERWRITE -> {
                            val key = action.targetFileName.lowercase()
                            val existingDoc = existingDocByLower[key]
                            val writeRes = copySingleFileToSaf(
                                context = context,
                                parentDoc = targetDirDoc,
                                item = action.item,
                                targetName = action.targetFileName,
                                existingDoc = if (action.kind == SdCopyFileActionKind.OVERWRITE) existingDoc else null,
                                checkActive = checkActive
                            )

                            val ok = writeRes.fold(
                                onSuccess = { createdDoc ->
                                    existingDocByLower[key] = createdDoc
                                    true
                                },
                                onFailure = { err ->
                                    if (err is CancellationException) throw err
                                    if (isOutOfSpaceError(err)) {
                                        outOfSpace = true
                                    } else {
                                        lastError = err.message
                                    }
                                    false
                                }
                            )

                            if (ok) {
                                groupWritten++
                                copiedFiles++
                            } else {
                                groupFailed++
                                failedFiles++
                            }
                            processedFiles++
                            withContext(Dispatchers.Main) { onProgress(processedFiles, totalFiles) }
                            if (outOfSpace) break
                        }
                    }
                }

                when {
                    groupFailed > 0 -> failedPhotos++
                    groupWritten > 0 -> copiedPhotos++
                    else -> skippedPhotos++
                }

                if (outOfSpace) {
                    val remainingPhotos = (groups.size - copiedPhotos - skippedPhotos - failedPhotos)
                        .coerceAtLeast(0)
                    failedPhotos += remainingPhotos
                    break
                }
            }
        } catch (_: CancellationException) {
            return SdCopyResult(
                copiedPhotos = copiedPhotos,
                skippedPhotos = skippedPhotos,
                failedPhotos = failedPhotos,
                copiedFiles = copiedFiles,
                skippedFiles = skippedFiles,
                failedFiles = failedFiles,
                cancelled = true
            )
        }

        return SdCopyResult(
            copiedPhotos = copiedPhotos,
            skippedPhotos = skippedPhotos,
            failedPhotos = failedPhotos,
            copiedFiles = copiedFiles,
            skippedFiles = skippedFiles,
            failedFiles = failedFiles,
            cancelled = false,
            outOfSpace = outOfSpace,
            errorMessage = lastError
        )
    }

    /**
     * Streams a single file to a SAF [parentDoc], guarding against Android `ExternalStorageProvider`
     * silently appending extra extensions (e.g. `.bin` or `.jpg`) and cleaning up partial documents
     * immediately on error or cancellation.
     */
    private fun copySingleFileToSaf(
        context: Context,
        parentDoc: DocumentFile,
        item: SdCopyFileItem,
        targetName: String,
        existingDoc: DocumentFile?,
        checkActive: () -> Unit
    ): Result<DocumentFile> {
        val mimeType = when (item.kind) {
            SdCopyItemKind.PRIMARY_JPG -> "image/jpeg"
            SdCopyItemKind.RAW,
            SdCopyItemKind.XMP -> "application/octet-stream"
        }

        // Prefer writing to a temp name then renaming when SAF provider supports renameDocument;
        // if overwriting an existing doc and rename fails, delete existing before direct creation.
        val tmpName = "$targetName$TMP_SUFFIX"
        var createdDoc: DocumentFile? = null
        var stagedBackup: DocumentFile? = null
        val existingName = existingDoc?.name ?: targetName

        try {
            // Try temp-file flow first so interrupted copies never leave a half-written JPG/ARW
            val tmpDoc = parentDoc.createFile("application/octet-stream", tmpName)
            if (tmpDoc != null) {
                createdDoc = tmpDoc
                streamItemToSafDoc(context, item, tmpDoc, checkActive)

                var canCommitRename = true
                if (existingDoc != null) {
                    val bakName = "$targetName$BAK_SUFFIX"
                    val staged = runCatching { existingDoc.renameTo(bakName) }.getOrDefault(false)
                    if (staged) {
                        stagedBackup = existingDoc
                    } else {
                        canCommitRename = false
                    }
                }

                if (canCommitRename) {
                    val renamed = runCatching { tmpDoc.renameTo(targetName) }.getOrDefault(false)
                    val afterName = if (renamed) tmpDoc.name else null
                    val nameExact = renamed && (afterName == null || afterName.equals(targetName, ignoreCase = true))
                    if (nameExact) {
                        stagedBackup?.let { runCatching { it.delete() } }
                        return Result.success(tmpDoc)
                    }
                    stagedBackup?.let { bak -> runCatching { bak.renameTo(existingName) } }
                    stagedBackup = null
                }
                runCatching { tmpDoc.delete() }
                createdDoc = null
            }

            // Fallback for SAF providers without renameDocument support
            if (existingDoc != null && !existingDoc.delete()) {
                return Result.failure(IOException("无法覆盖旧文件：$targetName"))
            }
            val directDoc = createExactNameSafFile(parentDoc, mimeType, targetName)
                ?: return Result.failure(IOException("无法创建目标文件：$targetName"))
            createdDoc = directDoc
            streamItemToSafDoc(context, item, directDoc, checkActive)
            return Result.success(directDoc)
        } catch (t: Throwable) {
            createdDoc?.let { runCatching { it.delete() } }
            stagedBackup?.let { bak -> runCatching { bak.renameTo(existingName) } }
            if (t is CancellationException) throw t
            return Result.failure(t)
        }
    }

    private fun createExactNameSafFile(
        parentDoc: DocumentFile,
        mimeType: String,
        expectedName: String
    ): DocumentFile? {
        val created = parentDoc.createFile(mimeType, expectedName) ?: return null
        val actualName = created.name
        if (actualName == null || actualName.equals(expectedName, ignoreCase = true)) {
            return created
        }
        val fixed = runCatching { created.renameTo(expectedName) }.getOrDefault(false)
        val afterRename = if (fixed) created.name else null
        if (fixed && (afterRename == null || afterRename.equals(expectedName, ignoreCase = true))) {
            return created
        }
        runCatching { created.delete() }
        throw IOException("系统自动追加了异常后缀（${afterRename ?: actualName}），已中止写入")
    }

    private fun streamItemToSafDoc(
        context: Context,
        item: SdCopyFileItem,
        destDoc: DocumentFile,
        checkActive: () -> Unit
    ) {
        val input = openItemStream(context, item)
            ?: throw IOException("无法打开源文件：${item.originalFileName}")

        val pfd = runCatching { context.contentResolver.openFileDescriptor(destDoc.uri, "wt") }.getOrNull()
        val copyResult = if (pfd != null) {
            input.use { src ->
                pfd.use { descriptor ->
                    FileOutputStream(descriptor.fileDescriptor).use { out ->
                        val res = OtgIoEngine.copyStreamVerified(
                            input = src,
                            output = out,
                            expectedBytes = item.sizeBytes,
                            verifyJpeg = item.kind == SdCopyItemKind.PRIMARY_JPG,
                            bufferSize = COPY_BUFFER_BYTES,
                            checkActive = checkActive
                        )
                        if (res is OtgCopyResult.Success) {
                            out.flush()
                            runCatching { descriptor.fileDescriptor.sync() }
                        }
                        res
                    }
                }
            }
        } else {
            input.use { src ->
                val out = context.contentResolver.openOutputStream(destDoc.uri, "wt")
                    ?: throw IOException("无法打开目标写入流：${destDoc.name}")
                out.use { dst ->
                    OtgIoEngine.copyStreamVerified(
                        input = src,
                        output = dst,
                        expectedBytes = item.sizeBytes,
                        verifyJpeg = item.kind == SdCopyItemKind.PRIMARY_JPG,
                        bufferSize = COPY_BUFFER_BYTES,
                        checkActive = checkActive
                    )
                }
            }
        }

        if (copyResult !is OtgCopyResult.Success) {
            throw IOException("文件校验未通过：${item.originalFileName}")
        }
        if (item.sizeBytes > 0L) {
            val actualLen = destDoc.length()
            if (actualLen > 0L && actualLen != item.sizeBytes) {
                throw IOException("落盘字节数校验失败：${item.originalFileName}")
            }
        }
    }

    private fun openItemStream(context: Context, item: SdCopyFileItem): InputStream? {
        val uri = item.sourceUri ?: return null
        return if (uri.scheme == "file") {
            val path = uri.path ?: return null
            FileInputStream(File(path))
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }
}
