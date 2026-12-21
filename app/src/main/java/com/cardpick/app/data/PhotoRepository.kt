package com.cardpick.app.data

import com.cardpick.app.R

import androidx.annotation.VisibleForTesting

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileInputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

data class RelatedFile(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val isRaw: Boolean
)

data class SdCropVariant(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long
) {
    /**
     * Distinct gallery filename (e.g. `DSC01234_CROP.JPG`) so both original and cropped
     * versions can coexist cleanly in `Pictures/相机导入`.
     */
    fun exportDisplayName(): String = buildCropExportDisplayName(name)

    /** Matches the `DISPLAY_NAME|SIZE` format used by [PhotoRepository.syncImportedKeysWithGallery]. */
    val importedKey: String get() = "${exportDisplayName()}|${sizeBytes}"
}

data class SdPhoto(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val imported: Boolean,
    val relatedFiles: List<RelatedFile> = emptyList(),
    val parentDirUri: Uri? = null,
    val rating: Int = 0,
    val flag: PhotoFlag = PhotoFlag.NONE,
    val croppedVariant: SdCropVariant? = null,
    val cropImported: Boolean = false,
    val isStandaloneCrop: Boolean = false
) {
    val key: String get() = if (isStandaloneCrop) "crop|${name}|${sizeBytes}" else "${name}|${sizeBytes}"

    val hasRaw: Boolean get() = relatedFiles.any { it.isRaw }

    val hasCrop: Boolean get() = croppedVariant != null

    /**
     * Synthesizes a display [SdPhoto] pointing at the `SD:/CROP/` JPEG so [ZoomablePhotoView]
     * and [PhotoExifSheet] can decode, zoom, and inspect EXIF of the lossless cropped image directly.
     */
    fun toCroppedDisplayPhoto(): SdPhoto {
        val crop = croppedVariant ?: return this
        return SdPhoto(
            uri = crop.uri,
            name = crop.name,
            sizeBytes = crop.sizeBytes,
            lastModified = crop.lastModified,
            imported = cropImported,
            relatedFiles = emptyList(),
            parentDirUri = null,
            rating = rating,
            flag = flag,
            croppedVariant = null,
            cropImported = cropImported,
            isStandaloneCrop = true
        )
    }

    val primaryRawExt: String?
        get() = relatedFiles.firstOrNull { it.isRaw }
            ?.name
            ?.substringAfterLast('.', "")
            ?.uppercase()
            ?.takeIf { it.isNotEmpty() }

    val totalBytesWithRelated: Long
        get() = sizeBytes + relatedFiles.sumOf { it.sizeBytes } + (croppedVariant?.sizeBytes ?: 0L)

    val localDate: LocalDate
        get() = if (lastModified > 0L) {
            Instant.ofEpochMilli(lastModified).atZone(ZoneId.systemDefault()).toLocalDate()
        } else {
            LocalDate.now()
        }
}

data class PhotoDateGroup(
    val date: LocalDate,
    val label: String,
    val photos: List<SdPhoto>
)

data class DetectedCard(
    val rootDir: File,
    val scanDir: File,
    val label: String
)

data class ImportResult(
    val successCount: Int,
    val failedCount: Int,
    val cropSuccessCount: Int = 0
)

data class DeleteResult(
    val deletedPhotos: Int,
    val deletedRawFiles: Int,
    val deletedSidecarFiles: Int,
    val deletedCropFiles: Int = 0,
    val failedPhotos: Int,
    val freedBytes: Long,
    val deletedKeys: Set<String>,
    val skippedProtectedPhotos: Int = 0
)

data class XmpSyncResult(
    val succeededKeys: Set<String>,
    val failedCount: Int
) {
    val okCount: Int get() = succeededKeys.size
}

data class SystemPendingXmpFlushResult(
    val succeededKeys: Set<String>,
    val updatedXmpFiles: Map<String, RelatedFile>,
    val failedCount: Int
)

data class DirectCommitResult(
    val xmpResult: XmpSyncResult,
    val deleteResult: DeleteResult
)

class PhotoRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("cardpick_prefs", Context.MODE_PRIVATE)
    private val xmpStore = XmpRatingStore(context)

    @Volatile
    private var pendingHandoffAnchor: UsbDirectHandoffAnchor? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun postProgress(onProgress: (Int, Int) -> Unit, done: Int, total: Int) {
        mainHandler.post { onProgress(done, total) }
    }

    fun saveLocalEvaluationImmediate(photoKey: String, eval: PhotoEvaluation) {
        xmpStore.saveLocalEvaluation(photoKey, eval)
    }

    companion object {
        private const val KEY_IMPORTED_SET = "imported_photo_keys"
        private const val KEY_LAST_TREE_URI = "last_tree_uri"
        private const val ALBUM_SUBDIR = "相机导入"

        private val RAW_EXTENSIONS = setOf(
            "arw", "srf", "sr2",       // Sony
            "cr2", "cr3", "crw",       // Canon
            "nef", "nrw",              // Nikon
            "raf",                     // Fujifilm
            "orf",                     // Olympus / OM System
            "rw2",                     // Panasonic
            "dng",                     // Leica / Adobe / Generic RAW
            "pef", "srw", "rwl",       // Pentax / Samsung / Leica
            "3fr", "fff", "iiq",       // Hasselblad / Phase One
            "mrw", "x3f"               // Minolta / Sigma
        )

        private val SIDECAR_EXTENSIONS = setOf(
            "xmp", "xml", "thm",       // Metadata / Rating / Thumbnail sidecars
            "hif", "heif", "heic",     // Sony HEIF paired stills
            "dop", "pp3", "aae",       // DxO / RawTherapee / Apple edit sidecars
            "ctg", "cos", "on1", "lrf" // Camera / Editor companion files
        )
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    fun getLastTreeUri(): Uri? {
        val raw = prefs.getString(KEY_LAST_TREE_URI, null) ?: return null
        val uri = Uri.parse(raw)
        val hasPerm = context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
        return if (hasPerm) uri else null
    }

    fun saveLastTreeUri(uri: Uri) {
        prefs.edit().putString(KEY_LAST_TREE_URI, uri.toString()).apply()
    }

    fun getImportedKeys(): Set<String> {
        return prefs.getStringSet(KEY_IMPORTED_SET, emptySet())?.toSet() ?: emptySet()
    }

    /**
     * Reconciles stored imported keys against actual live files in Pictures/相机导入
     * (via both direct filesystem and MediaStore, excluding trashed/pending items).
     * When the user deletes an imported photo from the phone gallery, its imported badge disappears automatically.
     */
    suspend fun syncImportedKeysWithGallery(): Set<String> = withContext(Dispatchers.IO) {
        val exactKeys = HashSet<String>()
        val namesLower = HashSet<String>()
        var verified = false

        // 1. Fast direct directory check when All Files Access is granted
        if (hasAllFilesAccess()) {
            runCatching {
                val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val albumDir = File(picturesDir, ALBUM_SUBDIR)
                verified = true
                if (albumDir.exists() && albumDir.isDirectory) {
                    albumDir.listFiles()?.forEach { file ->
                        val name = file.name
                        if (file.isFile && !name.startsWith(".") && file.length() > 0L) {
                            exactKeys.add("${name}|${file.length()}")
                            namesLower.add(name.lowercase())
                        }
                    }
                }
            }
        }

        // 2. MediaStore query (works even without All Files Access for photos created by this app)
        runCatching {
            val resolver = context.contentResolver
            val projection = buildList {
                add(MediaStore.Images.Media.DISPLAY_NAME)
                add(MediaStore.Images.Media.SIZE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.Images.Media.IS_PENDING)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    add(MediaStore.Images.Media.IS_TRASHED)
                }
            }.toTypedArray()

            val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?"
            } else {
                null
            }
            val selectionArgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                arrayOf("${Environment.DIRECTORY_PICTURES}/$ALBUM_SUBDIR%")
            } else {
                null
            }

            resolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                null
            )?.use { cursor ->
                verified = true
                val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.IS_PENDING)
                } else -1
                val trashedCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Images.Media.IS_TRASHED)
                } else -1

                while (cursor.moveToNext()) {
                    if (pendingCol >= 0 && cursor.getInt(pendingCol) != 0) continue
                    if (trashedCol >= 0 && cursor.getInt(trashedCol) != 0) continue
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (!name.isNullOrBlank() && !name.startsWith(".") && size > 0L) {
                        exactKeys.add("${name}|${size}")
                        namesLower.add(name.lowercase())
                    }
                }
            }
        }

        val stored = getImportedKeys()
        if (!verified) return@withContext stored

        val reconciled = HashSet<String>(exactKeys)
        for (key in stored) {
            val keyName = key.substringBefore('|').lowercase()
            if (key in exactKeys || keyName in namesLower) {
                reconciled.add(key)
            }
        }
        if (reconciled != stored) {
            prefs.edit().putStringSet(KEY_IMPORTED_SET, reconciled).apply()
        }
        reconciled
    }

    private fun markImported(keys: Collection<String>) {
        val updated = getImportedKeys().toMutableSet()
        updated.addAll(keys)
        prefs.edit().putStringSet(KEY_IMPORTED_SET, updated).apply()
    }

    private fun unmarkImported(keys: Collection<String>) {
        if (keys.isEmpty()) return
        val updated = getImportedKeys().toMutableSet()
        if (updated.removeAll(keys.toSet())) {
            prefs.edit().putStringSet(KEY_IMPORTED_SET, updated).apply()
        }
    }

    fun getFolderDisplayName(treeUri: Uri): String {
        val doc = DocumentFile.fromTreeUri(context, treeUri)
        return doc?.name ?: "SD 卡"
    }

    fun detectRemovableCard(): DetectedCard? {
        if (!hasAllFilesAccess()) return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            val volumes = sm?.storageVolumes.orEmpty()
            for (vol in volumes) {
                if (vol.isRemovable && vol.state == Environment.MEDIA_MOUNTED) {
                    val dir = vol.directory
                    if (dir != null && dir.exists() && dir.canRead()) {
                        val dcim = File(dir, "DCIM")
                        val target = if (dcim.exists() && dcim.isDirectory && dcim.canRead()) dcim else dir
                        val rawLabel = vol.getDescription(context)?.trim().orEmpty()
                        val label = rawLabel.takeIf {
                            it.isNotEmpty() &&
                                !it.equals("disk", ignoreCase = true) &&
                                !it.equals("NO NAME", ignoreCase = true) &&
                                !it.matches(Regex("^[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}$"))
                        } ?: "SD 卡"
                        return DetectedCard(rootDir = dir, scanDir = target, label = label)
                    }
                }
            }
        }

        val storageRoot = File("/storage")
        val skip = setOf("emulated", "self", "enc_emulated")
        val candidates = storageRoot.listFiles()?.filter {
            it.isDirectory && it.name !in skip && !it.name.startsWith(".") && it.canRead()
        }.orEmpty()

        for (dir in candidates) {
            val dcim = File(dir, "DCIM")
            val target = if (dcim.exists() && dcim.isDirectory && dcim.canRead()) dcim else dir
            return DetectedCard(rootDir = dir, scanDir = target, label = "SD 卡")
        }

        return null
    }

    fun getPendingCardSyncKeys(): Set<String> = xmpStore.getPendingCardSyncKeys()

    fun markPendingCardSync(photoKey: String, volumeId: String? = null) =
        xmpStore.markPendingCardSync(photoKey, volumeId)

    fun clearPendingCardSync(photoKeys: Collection<String>, volumeId: String? = null) =
        xmpStore.clearPendingCardSync(photoKeys, volumeId)

    private fun resolveInitialEvaluation(
        key: String,
        related: List<RelatedFile>,
        pendingSyncKeys: Set<String>
    ): PhotoEvaluation {
        if (key in pendingSyncKeys) {
            return xmpStore.getLocalEvaluation(key) ?: PhotoEvaluation()
        }
        val xmpFile = related.firstOrNull { it.name.lowercase().endsWith(".xmp") }
        if (xmpFile != null) {
            val parsed = xmpStore.readEvaluationFromXmp(xmpFile.uri)
            if (parsed != null) return parsed
        }
        return xmpStore.getLocalEvaluation(key) ?: PhotoEvaluation()
    }

    suspend fun scanUsbDirectSession(session: UsbDirectSession): List<SdPhoto> = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            val fs = session.fileSystem
            val importedKeys = syncImportedKeysWithGallery()
            val pendingSyncKeys = xmpStore.getPendingCardSyncKeysForVolume(session.volumeId)
            val found = mutableListOf<SdPhoto>()
            session.nodesByRelPath.clear()

            val rootChildren = runCatching { fs.listRoot() }.getOrDefault(emptyList())
            for (rootEntry in rootChildren) {
                val n = rootEntry.name
                if (!n.startsWith(".") && !FatFsAtomicOperations.isInternalArtifactName(n)) {
                    session.registerNode(rootEntry)
                }
            }
            val dcimDir = rootChildren.firstOrNull { it.isDirectory && it.name.equals("DCIM", ignoreCase = true) }
            val cropDir = rootChildren.firstOrNull {
                it.isDirectory && it.name.equals(A7cPluginProtocol.CROP_DIR, ignoreCase = true)
            }

            val cropCandidates = mutableListOf<SdCropVariant>()
            if (cropDir != null) {
                session.registerNode(cropDir)
                val cropChildren = runCatching { fs.listNodeChildren(cropDir) }.getOrDefault(emptyList())
                for (child in cropChildren) {
                    if (child.isDirectory || child.name.startsWith(".") ||
                        FatFsAtomicOperations.isInternalArtifactName(child.name) ||
                        !isJpgFile(child.name) || child.sizeBytes <= 0L
                    ) {
                        continue
                    }
                    session.registerNode(child)
                    cropCandidates.add(
                        SdCropVariant(
                            uri = session.buildUri(child.relativePath),
                            name = child.name,
                            sizeBytes = child.sizeBytes,
                            lastModified = child.lastModifiedMillis
                        )
                    )
                }
            }

            fun collectDirectory(children: List<UsbFsNode>, parentRelPath: String, depth: Int, maxDepth: Int) {
                val subDirs = mutableListOf<UsbFsNode>()
                val jpgNodes = mutableListOf<UsbFsNode>()
                val relatedByStem = HashMap<String, MutableList<RelatedFile>>()

                for (child in children) {
                    if (Thread.currentThread().isInterrupted) throw CancellationException()
                    val name = child.name
                    if (name.startsWith(".") || FatFsAtomicOperations.isInternalArtifactName(name)) continue
                    session.registerNode(child)
                    if (child.isDirectory) {
                        if (depth == 0 && parentRelPath.isEmpty() && name.equals(A7cPluginProtocol.CROP_DIR, ignoreCase = true)) {
                            continue
                        }
                        if (depth < maxDepth) subDirs.add(child)
                    } else {
                        if (isJpgFile(name)) {
                            if (child.sizeBytes > 0L) jpgNodes.add(child)
                        } else {
                            val parsed = parseRelatedCandidate(name)
                            if (parsed != null) {
                                val (stemLower, isRaw) = parsed
                                relatedByStem.getOrPut(stemLower) { mutableListOf() }.add(
                                    RelatedFile(
                                        uri = session.buildUri(child.relativePath),
                                        name = name,
                                        sizeBytes = child.sizeBytes.coerceAtLeast(0L),
                                        isRaw = isRaw
                                    )
                                )
                            }
                        }
                    }
                }

                val parentUri = if (parentRelPath.isNotEmpty()) session.buildUri(parentRelPath) else null
                for (jpg in jpgNodes) {
                    val name = jpg.name
                    val size = jpg.sizeBytes
                    val stemLower = extractBaseStemLower(name)
                    val related = relatedByStem[stemLower].orEmpty()
                    val key = "${name}|${size}"
                    // Prefer local CardPick rating if pending sync or already rated in read-only direct mode;
                    // otherwise parse any existing Lightroom/Bridge .xmp on the card directly over USB!
                    val eval = if (key in pendingSyncKeys) {
                        xmpStore.getLocalEvaluation(key) ?: PhotoEvaluation()
                    } else {
                        val localEval = xmpStore.getLocalEvaluation(key)
                        localEval ?: run {
                            val xmpFile = related.firstOrNull { it.name.lowercase().endsWith(".xmp") }
                            if (xmpFile != null) xmpStore.readEvaluationFromXmp(xmpFile.uri) else null
                        } ?: PhotoEvaluation()
                    }

                    found.add(
                        SdPhoto(
                            uri = session.buildUri(jpg.relativePath),
                            name = name,
                            sizeBytes = size,
                            lastModified = jpg.lastModifiedMillis,
                            imported = key in importedKeys,
                            relatedFiles = related,
                            parentDirUri = parentUri,
                            rating = eval.rating,
                            flag = eval.flag
                        )
                    )
                }

                for (sub in subDirs) {
                    val subChildren = runCatching { fs.listNodeChildren(sub) }.getOrDefault(emptyList())
                    collectDirectory(subChildren, sub.relativePath, depth + 1, maxDepth)
                }
            }

            if (dcimDir != null) {
                session.registerNode(dcimDir)
                val dcimChildren = runCatching { fs.listNodeChildren(dcimDir) }.getOrDefault(emptyList())
                collectDirectory(dcimChildren, dcimDir.relativePath, depth = 0, maxDepth = 4)
            } else {
                collectDirectory(rootChildren, "", depth = 0, maxDepth = 3)
            }

            val merged = attachCropVariants(found, cropCandidates, importedKeys).toMutableList()
            merged.sortWith(
                compareByDescending<SdPhoto> { it.lastModified }
                    .thenByDescending { it.name }
            )
            merged
        }
    }

    /**
     * Safely syncs local ratings/flags to Adobe .xmp sidecars on the SD card while in
     * USB Direct-Drive mode by temporarily handing off to the OS kernel exFAT driver,
     * writing all .xmp files cleanly, and re-claiming USB Direct-Drive immediately after.
     */
    private fun resolveDirectXmpRelPath(photo: SdPhoto): String? {
        val existingRel = photo.relatedFiles
            .firstOrNull { it.name.lowercase().endsWith(".xmp") }
            ?.let { UsbDirectDriveManager.extractRelativePath(it.uri) }
        if (!existingRel.isNullOrBlank()) return existingRel
        val jpgRel = UsbDirectDriveManager.extractRelativePath(photo.uri) ?: return null
        val slash = jpgRel.lastIndexOf('/')
        val dirPrefix = if (slash >= 0) jpgRel.substring(0, slash + 1) else ""
        val fileName = if (slash >= 0) jpgRel.substring(slash + 1) else jpgRel
        val stem = fileName.substringBeforeLast('.', fileName)
        return "$dirPrefix$stem.xmp"
    }

    /**
     * Writes a single photo's `.xmp` evaluation directly via [UsbDirectWriteEngine] using
     * Write-Verify-Swap (~30 ms, zero vold handoff / zero popup).
     */
    suspend fun writeDirectXmpEvaluation(
        photo: SdPhoto,
        eval: PhotoEvaluation,
        session: UsbDirectSession
    ): XmpWriteResult {
        return writeDirectXmpBatch(listOf(photo to eval), session)[photo.key]
            ?: XmpWriteResult(false, error = "直连写入 .xmp 失败")
    }

    /**
     * Writes a micro-batch of `.xmp` evaluations in a single FatFs mount + sync transaction
     * with incremental parent-directory refresh (OPT-1 + OPT-2).
     */
    suspend fun writeDirectXmpBatch(
        items: List<Pair<SdPhoto, PhotoEvaluation>>,
        session: UsbDirectSession,
        shouldClearPendingSync: (String) -> Boolean = { true }
    ): Map<String, XmpWriteResult> = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext emptyMap()
        val resolved = LinkedHashMap<String, Triple<SdPhoto, PhotoEvaluation, String>>()
        val results = LinkedHashMap<String, XmpWriteResult>()
        val dirtyDirs = LinkedHashSet<String>()

        for ((photo, eval) in items) {
            val xmpRelPath = resolveDirectXmpRelPath(photo)
            if (xmpRelPath == null) {
                results[photo.key] = XmpWriteResult(false, error = "无法解析直连路径")
            } else {
                resolved[photo.key] = Triple(photo, eval, xmpRelPath)
                val parentDir = xmpRelPath.substringBeforeLast('/', "")
                dirtyDirs.add(parentDir)
            }
        }
        if (resolved.isEmpty()) return@withContext results

        val succeededKeys = mutableListOf<String>()
        try {
            UsbDirectWriteEngine.withWriteTransaction(
                session = session,
                tag = if (resolved.size == 1) "xmp-single" else "xmp-microbatch(${resolved.size})",
                runStandardRecovery = true,
                dirtyParentDirs = dirtyDirs
            ) { vol ->
                for ((key, triple) in resolved) {
                    val (_, eval, xmpRelPath) = triple
                    val targetPath = "/$xmpRelPath"
                    val existsOnCard = vol.exists(targetPath)
                    if (!existsOnCard && eval.rating == 0 && eval.flag == PhotoFlag.NONE) {
                        succeededKeys.add(key)
                        results[key] = XmpWriteResult(success = true, xmpFile = null)
                    } else {
                        val existingXml = if (existsOnCard) {
                            runCatching { String(vol.readBytes(targetPath, 512 * 1024), Charsets.UTF_8) }.getOrNull()
                        } else {
                            null
                        }
                        val newXml = xmpStore.buildUpdatedXmpXml(existingXml, eval)
                        val xmlBytes = newXml.toByteArray(Charsets.UTF_8)
                        FatFsAtomicOperations.atomicWriteFile(vol, targetPath, xmlBytes, recoverParentFirst = false)
                        succeededKeys.add(key)
                        results[key] = XmpWriteResult(
                            success = true,
                            xmpFile = RelatedFile(
                                uri = session.buildUri(xmpRelPath),
                                name = xmpRelPath.substringAfterLast('/'),
                                sizeBytes = xmlBytes.size.toLong(),
                                isRaw = false
                            )
                        )
                    }
                }
                vol.sync()
            }
            if (succeededKeys.isNotEmpty()) {
                val clearable = succeededKeys.filter(shouldClearPendingSync)
                if (clearable.isNotEmpty()) {
                    xmpStore.clearPendingCardSync(clearable, volumeId = session.volumeId)
                }
            }
        } catch (wp: UsbWriteProtectedException) {
            val err = wp.message ?: "SD 卡已开启写保护"
            for (key in resolved.keys) {
                if (key !in results) results[key] = XmpWriteResult(false, error = err)
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            val err = t.message?.take(60) ?: "直连写入 .xmp 失败"
            for (key in resolved.keys) {
                if (key !in results) results[key] = XmpWriteResult(false, error = err)
            }
        }
        results
    }

    suspend fun syncRatingsToCardViaHandoff(
        photos: List<SdPhoto>,
        extraSyncKeys: Set<String> = emptySet(),
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): XmpSyncResult = withContext(Dispatchers.IO) {
        val rated = photos.filter { it.rating > 0 || it.flag != PhotoFlag.NONE || it.key in extraSyncKeys }
        if (rated.isEmpty()) return@withContext XmpSyncResult(emptySet(), 0)

        val targetVolumeId = resolveVolumeIdForPhotos(rated)
        val succeededKeys = mutableSetOf<String>()
        var failCount = 0

        OtgThumbnailLoader.withHighPriorityOtg {
            val wasDirect = rated.any { UsbDirectDriveManager.isDirectUri(it.uri) }
            if (!wasDirect) {
                rated.forEachIndexed { idx, p ->
                    val res = xmpStore.writeEvaluationToXmp(p, PhotoEvaluation(p.rating, p.flag))
                    if (res.success) succeededKeys.add(p.key) else failCount++
                    withContext(Dispatchers.Main) { onProgress(idx + 1, rated.size) }
                }
                return@withHighPriorityOtg
            }

            val activeSession = UsbDirectDriveManager.getActiveSession()
            if (UsbDirectWriteEngine.shouldUseDirectWrite(activeSession, writeMode)) {
                val xmpDirtyDirs = LinkedHashSet<String>()
                for (p in rated) {
                    resolveDirectXmpRelPath(p)?.let { xmpDirtyDirs.add(it.substringBeforeLast('/', "")) }
                }
                try {
                    UsbDirectWriteEngine.withWriteTransaction(
                        session = activeSession!!,
                        tag = "xmp-batch",
                        runStandardRecovery = true,
                        acquireOtgPermit = false,
                        dirtyParentDirs = xmpDirtyDirs.takeIf { it.isNotEmpty() }
                    ) { vol ->
                        rated.forEachIndexed { idx, photo ->
                            val xmpRel = resolveDirectXmpRelPath(photo)
                            if (xmpRel == null) {
                                failCount++
                            } else {
                                val targetPath = "/$xmpRel"
                                val existsOnCard = vol.exists(targetPath)
                                if (!existsOnCard && photo.rating == 0 && photo.flag == PhotoFlag.NONE) {
                                    succeededKeys.add(photo.key)
                                } else {
                                    val existingXml = if (existsOnCard) {
                                        runCatching { String(vol.readBytes(targetPath, 512 * 1024), Charsets.UTF_8) }.getOrNull()
                                    } else null
                                    val xmlBytes = xmpStore.buildUpdatedXmpXml(
                                        existingXml,
                                        PhotoEvaluation(photo.rating, photo.flag)
                                    ).toByteArray(Charsets.UTF_8)
                                    FatFsAtomicOperations.atomicWriteFile(vol, targetPath, xmlBytes, recoverParentFirst = false)
                                    succeededKeys.add(photo.key)
                                }
                            }
                            postProgress(onProgress, idx + 1, rated.size)
                        }
                    }
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    failCount = (rated.size - succeededKeys.size).coerceAtLeast(1)
                }
                return@withHighPriorityOtg
            }

            val card = try {
                handoffToSystemMountForWrite()
            } catch (t: Throwable) {
                withContext(NonCancellable) { reclaimDirectAfterWrite() }
                throw t
            }
            try {
                if (card == null) {
                    failCount = rated.size
                } else {
                    rated.forEachIndexed { idx, photo ->
                        val relPath = UsbDirectDriveManager.extractRelativePath(photo.uri)
                        if (relPath == null) {
                            failCount++
                        } else {
                            val jpgFile = File(card.rootDir, relPath)
                            val existingXmpRel = photo.relatedFiles
                                .firstOrNull { it.name.lowercase().endsWith(".xmp") }
                                ?.let { UsbDirectDriveManager.extractRelativePath(it.uri) }
                            val existingXmpFile = existingXmpRel?.let { File(card.rootDir, it) }
                            val res = xmpStore.writeEvaluationToXmpFile(
                                jpgFile = jpgFile,
                                existingXmpFile = existingXmpFile,
                                eval = PhotoEvaluation(photo.rating, photo.flag)
                            )
                            if (res.success) succeededKeys.add(photo.key) else failCount++
                        }
                        withContext(Dispatchers.Main) { onProgress(idx + 1, rated.size) }
                    }
                }
            } finally {
                withContext(NonCancellable) { reclaimDirectAfterWrite() }
            }
        }
        if (succeededKeys.isNotEmpty()) {
            xmpStore.clearPendingCardSync(succeededKeys, volumeId = targetVolumeId ?: resolveVolumeIdForPhotos(rated))
        }
        XmpSyncResult(succeededKeys = succeededKeys, failedCount = failCount)
    }

    /**
     * Flushes any pending direct-mode XMP evaluations directly over system file:// mount
     * with zero handoff overhead (called automatically when switching from direct mode to system mount).
     */
    suspend fun flushPendingXmpInSystemMode(
        photos: List<SdPhoto>,
        pendingKeys: Set<String>
    ): SystemPendingXmpFlushResult = withContext(Dispatchers.IO) {
        val targets = photos.filter { it.key in pendingKeys && !UsbDirectDriveManager.isDirectUri(it.uri) }
        if (targets.isEmpty()) return@withContext SystemPendingXmpFlushResult(emptySet(), emptyMap(), 0)

        val succeeded = mutableSetOf<String>()
        val updatedXmp = mutableMapOf<String, RelatedFile>()
        var failed = 0

        OtgThumbnailLoader.withHighPriorityOtg {
            for (photo in targets) {
                val res = xmpStore.writeEvaluationToXmp(photo, PhotoEvaluation(photo.rating, photo.flag))
                if (res.success) {
                    succeeded.add(photo.key)
                    res.xmpFile?.let { updatedXmp[photo.key] = it }
                } else {
                    failed++
                }
            }
        }
        if (succeeded.isNotEmpty()) {
            xmpStore.clearPendingCardSync(succeeded, volumeId = resolveVolumeIdForPhotos(targets))
        }
        SystemPendingXmpFlushResult(
            succeededKeys = succeeded,
            updatedXmpFiles = updatedXmp,
            failedCount = failed
        )
    }

    /**
     * Unified USB Direct-Drive commit: performs a SINGLE [handoffToSystemMountForWrite] to write
     * all pending `.xmp` sidecars first and then delete all staged photos (plus optional RAW/crop/sidecar
     * companions), reclaiming USB Direct-Drive immediately in `finally`.
     */
    suspend fun commitPendingChangesViaHandoff(
        xmpPhotos: List<SdPhoto>,
        deletePhotos: List<SdPhoto>,
        deleteRelated: Boolean = true,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): DirectCommitResult = withContext(Dispatchers.IO) {
        val deleteKeySet = deletePhotos.mapTo(HashSet(deletePhotos.size)) { it.key }
        val effectiveXmpPhotos = xmpPhotos.filterNot { it.key in deleteKeySet }
        val totalOps = effectiveXmpPhotos.size + deletePhotos.size
        if (totalOps == 0) {
            return@withContext DirectCommitResult(
                xmpResult = XmpSyncResult(emptySet(), 0),
                deleteResult = DeleteResult(0, 0, 0, 0, 0, 0L, emptySet())
            )
        }

        val targetVolumeId = resolveVolumeIdForPhotos(effectiveXmpPhotos.ifEmpty { deletePhotos })
        val xmpSucceededKeys = mutableSetOf<String>()
        var xmpFailCount = 0

        var deletedPhotos = 0
        var deletedRawFiles = 0
        var deletedSidecarFiles = 0
        var deletedCropFiles = 0
        var failedPhotos = 0
        var skippedProtectedPhotos = 0
        var freedBytes = 0L
        val deletedKeys = mutableSetOf<String>()
        val keysToUnmark = mutableSetOf<String>()
        var doneOps = 0

        OtgThumbnailLoader.withHighPriorityOtg {
            val isDirect = effectiveXmpPhotos.any { UsbDirectDriveManager.isDirectUri(it.uri) } ||
                deletePhotos.any { UsbDirectDriveManager.isDirectUri(it.uri) }

            if (!isDirect) {
                for (p in effectiveXmpPhotos) {
                    val res = xmpStore.writeEvaluationToXmp(p, PhotoEvaluation(p.rating, p.flag))
                    if (res.success) xmpSucceededKeys.add(p.key) else xmpFailCount++
                    doneOps++
                    withContext(Dispatchers.Main) { onProgress(doneOps, totalOps) }
                }
                for (photo in deletePhotos) {
                    if (isPhotoWriteProtectedOnOs(photo, deleteRelated)) {
                        skippedProtectedPhotos++
                        doneOps++
                        withContext(Dispatchers.Main) { onProgress(doneOps, totalOps) }
                        continue
                    }
                    val jpgDeleted = deleteSingleUri(photo.uri)
                    if (jpgDeleted) {
                        deletedPhotos++
                        freedBytes += photo.sizeBytes
                        deletedKeys.add(photo.key)
                        keysToUnmark.add(photo.key)
                        if (deleteRelated) {
                            for (related in photo.relatedFiles) {
                                if (!isUriWriteProtectedOnOs(related.uri) && deleteSingleUri(related.uri)) {
                                    freedBytes += related.sizeBytes
                                    if (related.isRaw) deletedRawFiles++ else deletedSidecarFiles++
                                }
                            }
                            photo.croppedVariant?.let { crop ->
                                if (!isUriWriteProtectedOnOs(crop.uri) && deleteSingleUri(crop.uri)) {
                                    freedBytes += crop.sizeBytes
                                    deletedCropFiles++
                                    keysToUnmark.add(crop.importedKey)
                                    OtgThumbnailLoader.evictPhotoCache(context, photo.toCroppedDisplayPhoto())
                                }
                            }
                        }
                        OtgThumbnailLoader.evictPhotoCache(context, photo)
                    } else {
                        failedPhotos++
                    }
                    doneOps++
                    withContext(Dispatchers.Main) { onProgress(doneOps, totalOps) }
                }
                return@withHighPriorityOtg
            }

            val activeSession = UsbDirectDriveManager.getActiveSession()
            if (UsbDirectWriteEngine.shouldUseDirectWrite(activeSession, writeMode)) {
                val commitDirtyDirs = LinkedHashSet<String>()
                for (p in effectiveXmpPhotos) {
                    resolveDirectXmpRelPath(p)?.let { commitDirtyDirs.add(it.substringBeforeLast('/', "")) }
                }
                for (p in deletePhotos) {
                    UsbDirectDriveManager.extractRelativePath(p.uri)?.let {
                        commitDirtyDirs.add(it.substringBeforeLast('/', ""))
                    }
                    if (deleteRelated) {
                        for (r in p.relatedFiles) {
                            UsbDirectDriveManager.extractRelativePath(r.uri)?.let {
                                commitDirtyDirs.add(it.substringBeforeLast('/', ""))
                            }
                        }
                        p.croppedVariant?.let { c ->
                            UsbDirectDriveManager.extractRelativePath(c.uri)?.let {
                                commitDirtyDirs.add(it.substringBeforeLast('/', ""))
                            }
                        }
                    }
                }
                try {
                    UsbDirectWriteEngine.withWriteTransaction(
                        session = activeSession!!,
                        tag = "commit-direct",
                        runStandardRecovery = true,
                        acquireOtgPermit = false,
                        dirtyParentDirs = commitDirtyDirs.takeIf { it.isNotEmpty() }
                    ) { vol ->
                        for (photo in effectiveXmpPhotos) {
                            val xmpRel = resolveDirectXmpRelPath(photo)
                            if (xmpRel == null) {
                                xmpFailCount++
                            } else {
                                val targetPath = "/$xmpRel"
                                val existsOnCard = vol.exists(targetPath)
                                if (!existsOnCard && photo.rating == 0 && photo.flag == PhotoFlag.NONE) {
                                    xmpSucceededKeys.add(photo.key)
                                } else {
                                    val existingXml = if (existsOnCard) {
                                        runCatching { String(vol.readBytes(targetPath, 512 * 1024), Charsets.UTF_8) }.getOrNull()
                                    } else null
                                    val xmlBytes = xmpStore.buildUpdatedXmpXml(
                                        existingXml,
                                        PhotoEvaluation(photo.rating, photo.flag)
                                    ).toByteArray(Charsets.UTF_8)
                                    FatFsAtomicOperations.atomicWriteFile(vol, targetPath, xmlBytes, recoverParentFirst = false)
                                    xmpSucceededKeys.add(photo.key)
                                }
                            }
                            doneOps++
                            postProgress(onProgress, doneOps, totalOps)
                        }

                        for (photo in deletePhotos) {
                            val relPath = UsbDirectDriveManager.extractRelativePath(photo.uri)
                            if (relPath != null) {
                                val jpgTarget = "/$relPath"
                                val jpgProtected = vol.stat(jpgTarget)?.isReadOnly == true
                                val rawProtected = if (deleteRelated) {
                                    photo.relatedFiles.any { r ->
                                        r.isRaw && UsbDirectDriveManager.extractRelativePath(r.uri)
                                            ?.let { vol.stat("/$it")?.isReadOnly } == true
                                    }
                                } else {
                                    false
                                }
                                if (jpgProtected || rawProtected) {
                                    skippedProtectedPhotos++
                                } else {
                                    val jpgRemoved = vol.unlinkIfExists(jpgTarget)
                                    if (jpgRemoved) {
                                        deletedPhotos++
                                        freedBytes += photo.sizeBytes
                                        deletedKeys.add(photo.key)
                                        keysToUnmark.add(photo.key)
                                        if (deleteRelated) {
                                            for (related in photo.relatedFiles) {
                                                val relSub = UsbDirectDriveManager.extractRelativePath(related.uri)
                                                if (relSub != null) {
                                                    val removedSub = runCatching {
                                                        vol.unlinkIfExists("/$relSub")
                                                    }.getOrDefault(false)
                                                    if (removedSub) {
                                                        freedBytes += related.sizeBytes
                                                        if (related.isRaw) deletedRawFiles++ else deletedSidecarFiles++
                                                    }
                                                }
                                            }
                                            photo.croppedVariant?.let { crop ->
                                                val cropRel = UsbDirectDriveManager.extractRelativePath(crop.uri)
                                                if (cropRel != null) {
                                                    val removedCrop = runCatching {
                                                        vol.unlinkIfExists("/$cropRel")
                                                    }.getOrDefault(false)
                                                    if (removedCrop) {
                                                        freedBytes += crop.sizeBytes
                                                        deletedCropFiles++
                                                        keysToUnmark.add(crop.importedKey)
                                                        OtgThumbnailLoader.evictPhotoCache(context, photo.toCroppedDisplayPhoto())
                                                    }
                                                }
                                            }
                                        }
                                        OtgThumbnailLoader.evictPhotoCache(context, photo)
                                    } else {
                                        failedPhotos++
                                    }
                                }
                            } else {
                                failedPhotos++
                            }
                            doneOps++
                            postProgress(onProgress, doneOps, totalOps)
                        }
                        vol.sync()
                    }
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    xmpFailCount = (effectiveXmpPhotos.size - xmpSucceededKeys.size).coerceAtLeast(xmpFailCount)
                    failedPhotos = (deletePhotos.size - deletedPhotos - skippedProtectedPhotos).coerceAtLeast(failedPhotos)
                }
                return@withHighPriorityOtg
            }

            try {
                val card = handoffToSystemMountForWrite()
                if (card == null) {
                    xmpFailCount = effectiveXmpPhotos.size
                    failedPhotos = deletePhotos.size
                } else {
                    // 1. Write all pending .xmp sidecars first
                    for (photo in effectiveXmpPhotos) {
                        val relPath = UsbDirectDriveManager.extractRelativePath(photo.uri)
                        if (relPath == null) {
                            xmpFailCount++
                        } else {
                            val jpgFile = File(card.rootDir, relPath)
                            val existingXmpRel = photo.relatedFiles
                                .firstOrNull { it.name.lowercase().endsWith(".xmp") }
                                ?.let { UsbDirectDriveManager.extractRelativePath(it.uri) }
                            val existingXmpFile = existingXmpRel?.let { File(card.rootDir, it) }
                            val res = xmpStore.writeEvaluationToXmpFile(
                                jpgFile = jpgFile,
                                existingXmpFile = existingXmpFile,
                                eval = PhotoEvaluation(photo.rating, photo.flag)
                            )
                            if (res.success) xmpSucceededKeys.add(photo.key) else xmpFailCount++
                        }
                        doneOps++
                        withContext(Dispatchers.Main) { onProgress(doneOps, totalOps) }
                    }

                    // 2. Delete all staged photos + companions in the same mount window
                    for (photo in deletePhotos) {
                        val relPath = UsbDirectDriveManager.extractRelativePath(photo.uri)
                        val jpgFile = relPath?.let { File(card.rootDir, it) }
                        val dirWritable = jpgFile?.parentFile?.canWrite() ?: card.rootDir.canWrite()
                        val jpgReadOnly = dirWritable && jpgFile != null && jpgFile.exists() && !jpgFile.canWrite()
                        val rawReadOnly = dirWritable && deleteRelated && photo.relatedFiles.any { r ->
                            if (!r.isRaw) return@any false
                            val rf = UsbDirectDriveManager.extractRelativePath(r.uri)?.let { File(card.rootDir, it) }
                            rf != null && rf.exists() && !rf.canWrite()
                        }
                        if (jpgReadOnly || rawReadOnly) {
                            skippedProtectedPhotos++
                            doneOps++
                            withContext(Dispatchers.Main) { onProgress(doneOps, totalOps) }
                            continue
                        }
                        val jpgDeleted = jpgFile != null && (!jpgFile.exists() || jpgFile.delete())
                        if (jpgDeleted) {
                            deletedPhotos++
                            freedBytes += photo.sizeBytes
                            deletedKeys.add(photo.key)
                            keysToUnmark.add(photo.key)
                            if (deleteRelated) {
                                for (related in photo.relatedFiles) {
                                    val relSub = UsbDirectDriveManager.extractRelativePath(related.uri)
                                    val relFile = relSub?.let { File(card.rootDir, it) }
                                    if (relFile != null && !isFileWriteProtectedForDeletion(relFile) && (!relFile.exists() || relFile.delete())) {
                                        freedBytes += related.sizeBytes
                                        if (related.isRaw) deletedRawFiles++ else deletedSidecarFiles++
                                    }
                                }
                                photo.croppedVariant?.let { crop ->
                                    val cropRel = UsbDirectDriveManager.extractRelativePath(crop.uri)
                                    val cropFile = cropRel?.let { File(card.rootDir, it) }
                                    if (cropFile != null && !isFileWriteProtectedForDeletion(cropFile) && (!cropFile.exists() || cropFile.delete())) {
                                        freedBytes += crop.sizeBytes
                                        deletedCropFiles++
                                        keysToUnmark.add(crop.importedKey)
                                        OtgThumbnailLoader.evictPhotoCache(context, photo.toCroppedDisplayPhoto())
                                    }
                                }
                            }
                            OtgThumbnailLoader.evictPhotoCache(context, photo)
                        } else {
                            failedPhotos++
                        }
                        doneOps++
                        withContext(Dispatchers.Main) { onProgress(doneOps, totalOps) }
                    }
                }
            } finally {
                withContext(NonCancellable) { reclaimDirectAfterWrite() }
            }
        }

        if (xmpSucceededKeys.isNotEmpty()) {
            xmpStore.clearPendingCardSync(
                xmpSucceededKeys,
                volumeId = targetVolumeId ?: resolveVolumeIdForPhotos(effectiveXmpPhotos)
            )
        }
        if (deletedKeys.isNotEmpty()) {
            unmarkImported(keysToUnmark)
            xmpStore.removeLocalEvaluations(deletedKeys)
            xmpStore.clearPendingCardSync(
                deletedKeys,
                volumeId = targetVolumeId ?: resolveVolumeIdForPhotos(deletePhotos)
            )
        }

        DirectCommitResult(
            xmpResult = XmpSyncResult(succeededKeys = xmpSucceededKeys, failedCount = xmpFailCount),
            deleteResult = DeleteResult(
                deletedPhotos = deletedPhotos,
                deletedRawFiles = deletedRawFiles,
                deletedSidecarFiles = deletedSidecarFiles,
                deletedCropFiles = deletedCropFiles,
                failedPhotos = failedPhotos,
                freedBytes = freedBytes,
                deletedKeys = deletedKeys,
                skippedProtectedPhotos = skippedProtectedPhotos
            )
        )
    }

    internal suspend fun handoffToSystemMountForWrite(): DetectedCard? {
        if (!hasAllFilesAccess()) return null
        pendingHandoffAnchor = UsbDirectDriveManager.captureHandoffAnchor()
        UsbDirectDriveManager.setInternalTransition(true)
        UsbDirectDriveManager.releaseSessionSafely("safe-write-handoff")

        val timeoutMs = 4_500L
        val deadline = SystemClock.elapsedRealtime() + timeoutMs

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            if (sm != null) {
                val mountSignal = CompletableDeferred<Unit>()
                val executor = Executors.newSingleThreadExecutor()
                val callback = object : StorageManager.StorageVolumeCallback() {
                    override fun onStateChanged(volume: StorageVolume) {
                        if (volume.isRemovable && volume.state == Environment.MEDIA_MOUNTED) {
                            mountSignal.complete(Unit)
                        }
                    }
                }
                val registered = runCatching {
                    sm.registerStorageVolumeCallback(executor, callback)
                    true
                }.getOrDefault(false)

                try {
                    while (SystemClock.elapsedRealtime() < deadline) {
                        currentCoroutineContext().ensureActive()
                        val card = detectRemovableCard()
                        if (card != null && card.rootDir.exists() && card.rootDir.canWrite()) {
                            return card
                        }
                        val remaining = (deadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                        if (remaining <= 0L) break
                        if (registered && !mountSignal.isCompleted) {
                            withTimeoutOrNull(minOf(remaining, 250L)) { mountSignal.await() }
                        } else {
                            delay(minOf(remaining, 120L))
                        }
                    }
                } finally {
                    if (registered) {
                        runCatching { sm.unregisterStorageVolumeCallback(callback) }
                    }
                    executor.shutdownNow()
                }
                return null
            }
        }

        // Fallback polling for API 29
        while (SystemClock.elapsedRealtime() < deadline) {
            currentCoroutineContext().ensureActive()
            delay(200L)
            val card = detectRemovableCard()
            if (card != null && card.rootDir.exists() && card.rootDir.canWrite()) {
                return card
            }
        }
        return null
    }

    internal suspend fun reclaimDirectAfterWrite() = withContext(NonCancellable) {
        try {
            // Brief settle wait using StorageVolumeCallback (wakes early on unmount, short 180ms cap)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                if (sm != null) {
                    val unmountSignal = CompletableDeferred<Unit>()
                    val executor = Executors.newSingleThreadExecutor()
                    val callback = object : StorageManager.StorageVolumeCallback() {
                        override fun onStateChanged(volume: StorageVolume) {
                            if (volume.isRemovable && volume.state != Environment.MEDIA_MOUNTED) {
                                unmountSignal.complete(Unit)
                            }
                        }
                    }
                    val registered = runCatching {
                        sm.registerStorageVolumeCallback(executor, callback)
                        true
                    }.getOrDefault(false)
                    try {
                        if (registered) {
                            withTimeoutOrNull(180L) { unmountSignal.await() }
                        } else {
                            delay(150L)
                        }
                    } finally {
                        if (registered) {
                            runCatching { sm.unregisterStorageVolumeCallback(callback) }
                        }
                        executor.shutdownNow()
                    }
                } else {
                    delay(150L)
                }
            } else {
                delay(150L)
            }
            val anchor = pendingHandoffAnchor
            pendingHandoffAnchor = null
            val res = UsbDirectDriveManager.mountOrReuse(
                context = context,
                requestPermissionIfNeeded = false,
                preserveSessionAnchor = anchor
            )
            if (res is UsbMountResult.Mounted) {
                UsbDirectDriveManager.refreshNodeIndex(res.session)
            }
        } finally {
            pendingHandoffAnchor = null
            UsbDirectDriveManager.setInternalTransition(false)
        }
    }

    suspend fun scanJpgFiles(scanDir: File): List<SdPhoto> = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            if (!scanDir.exists() || !scanDir.canRead()) return@withHighPriorityOtg emptyList()

            val importedKeys = syncImportedKeysWithGallery()
            val volumeRoot = A7cPluginProtocol.resolveFileVolumeRoot(scanDir)
            val pendingSyncKeys = xmpStore.getPendingCardSyncKeysForVolume(
                extractVolumeIdFromMountPath(volumeRoot.absolutePath)
            )
            val found = mutableListOf<SdPhoto>()
            val cropDir = volumeRoot.listFiles()?.firstOrNull {
                it.isDirectory && it.name.equals(A7cPluginProtocol.CROP_DIR, ignoreCase = true)
            }
            val cropCandidates = cropDir?.listFiles().orEmpty()
                .filter { it.isFile && !it.name.startsWith(".") && isJpgFile(it.name) && it.length() > 0L }
                .map { f ->
                    SdCropVariant(
                        uri = Uri.fromFile(f),
                        name = f.name,
                        sizeBytes = f.length(),
                        lastModified = f.lastModified()
                    )
                }

            val scanCtx = currentCoroutineContext()
            fun walk(dir: File, depth: Int) {
                scanCtx.ensureActive()
                if (depth > 4) return
                val children = dir.listFiles() ?: return

                val subDirs = mutableListOf<File>()
                val jpgFiles = mutableListOf<File>()
                val relatedByStem = HashMap<String, MutableList<RelatedFile>>()

                for (child in children) {
                    scanCtx.ensureActive()
                    val name = child.name
                    if (name.startsWith(".")) continue
                    if (child.isDirectory) {
                        if (cropDir != null && child.absolutePath.equals(cropDir.absolutePath, ignoreCase = true)) {
                            continue
                        }
                        subDirs.add(child)
                    } else if (child.isFile) {
                        if (isJpgFile(name)) {
                            if (child.length() > 0L) jpgFiles.add(child)
                        } else {
                            val parsed = parseRelatedCandidate(name)
                            if (parsed != null) {
                                val (stemLower, isRaw) = parsed
                                relatedByStem.getOrPut(stemLower) { mutableListOf() }.add(
                                    RelatedFile(
                                        uri = Uri.fromFile(child),
                                        name = name,
                                        sizeBytes = child.length().coerceAtLeast(0L),
                                        isRaw = isRaw
                                    )
                                )
                            }
                        }
                    }
                }

                val dirUri = Uri.fromFile(dir)
                for (jpg in jpgFiles) {
                    val name = jpg.name
                    val size = jpg.length()
                    val stemLower = extractBaseStemLower(name)
                    val related = relatedByStem[stemLower].orEmpty()
                    val key = "${name}|${size}"
                    val eval = resolveInitialEvaluation(key, related, pendingSyncKeys)
                    found.add(
                        SdPhoto(
                            uri = Uri.fromFile(jpg),
                            name = name,
                            sizeBytes = size,
                            lastModified = jpg.lastModified(),
                            imported = key in importedKeys,
                            relatedFiles = related,
                            parentDirUri = dirUri,
                            rating = eval.rating,
                            flag = eval.flag
                        )
                    )
                }

                for (sub in subDirs) {
                    walk(sub, depth + 1)
                }
            }

            walk(scanDir, 0)
            val merged = attachCropVariants(found, cropCandidates, importedKeys).toMutableList()
            merged.sortWith(
                compareByDescending<SdPhoto> { it.lastModified }
                    .thenByDescending { it.name }
            )
            merged
        }
    }

    suspend fun scanJpgPhotos(treeUri: Uri): List<SdPhoto> = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withHighPriorityOtg emptyList()
            if (!root.exists() || !root.canRead()) return@withHighPriorityOtg emptyList()

            val importedKeys = syncImportedKeysWithGallery()
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            val pendingSyncKeys = xmpStore.getPendingCardSyncKeysForVolume(
                extractVolumeIdFromSafDocId(rootDocId)
            )
            val found = mutableListOf<SdPhoto>()
            val rootChildrenFast = if (rootDocId != null) querySafChildrenFast(treeUri, rootDocId) else null

            if (rootChildrenFast != null) {
                var fastSubdirFailed = false
                val cropDirEntry = rootChildrenFast.firstOrNull {
                    it.isDirectory && it.name.equals(A7cPluginProtocol.CROP_DIR, ignoreCase = true)
                }
                val cropCandidates = if (cropDirEntry != null) {
                    val cropChildrenFast = querySafChildrenFast(treeUri, cropDirEntry.docId)
                    if (cropChildrenFast == null) {
                        fastSubdirFailed = true
                        emptyList()
                    } else {
                        cropChildrenFast.mapNotNull { entry ->
                            if (entry.isDirectory || entry.name.startsWith(".") || !isJpgFile(entry.name)) return@mapNotNull null
                            if (entry.sizeBytes <= 0L) return@mapNotNull null
                            SdCropVariant(
                                uri = entry.uri,
                                name = entry.name,
                                sizeBytes = entry.sizeBytes,
                                lastModified = entry.lastModified
                            )
                        }
                    }
                } else {
                    emptyList()
                }

                val scanCtxFast = currentCoroutineContext()
                fun walkFast(dirDocId: String, dirUri: Uri, preloadedChildren: List<SafChildEntry>?, depth: Int) {
                    scanCtxFast.ensureActive()
                    if (depth > 3 || fastSubdirFailed) return
                    val children = preloadedChildren ?: querySafChildrenFast(treeUri, dirDocId) ?: run {
                        fastSubdirFailed = true
                        return
                    }
                    val subDirs = mutableListOf<SafChildEntry>()
                    val jpgEntries = mutableListOf<SafChildEntry>()
                    val relatedByStem = HashMap<String, MutableList<RelatedFile>>()

                    for (child in children) {
                        scanCtxFast.ensureActive()
                        if (child.name.startsWith(".")) continue
                        if (child.isDirectory) {
                            if (depth == 0 && child.name.equals(A7cPluginProtocol.CROP_DIR, ignoreCase = true)) {
                                continue
                            }
                            subDirs.add(child)
                        } else if (isJpgFile(child.name)) {
                            jpgEntries.add(child)
                        } else {
                            val parsed = parseRelatedCandidate(child.name)
                            if (parsed != null) {
                                val (stemLower, isRaw) = parsed
                                relatedByStem.getOrPut(stemLower) { mutableListOf() }.add(
                                    RelatedFile(
                                        uri = child.uri,
                                        name = child.name,
                                        sizeBytes = child.sizeBytes.coerceAtLeast(0L),
                                        isRaw = isRaw
                                    )
                                )
                            }
                        }
                    }

                    for (entry in jpgEntries) {
                        val stemLower = extractBaseStemLower(entry.name)
                        val related = relatedByStem[stemLower].orEmpty()
                        val key = "${entry.name}|${entry.sizeBytes}"
                        val eval = resolveInitialEvaluation(key, related, pendingSyncKeys)
                        found.add(
                            SdPhoto(
                                uri = entry.uri,
                                name = entry.name,
                                sizeBytes = entry.sizeBytes,
                                lastModified = entry.lastModified,
                                imported = key in importedKeys,
                                relatedFiles = related,
                                parentDirUri = dirUri,
                                rating = eval.rating,
                                flag = eval.flag
                            )
                        )
                    }
                    for (sub in subDirs) {
                        walkFast(sub.docId, sub.uri, null, depth + 1)
                        if (fastSubdirFailed) return
                    }
                }

                val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId!!)
                walkFast(rootDocId, rootDocUri, rootChildrenFast, 0)
                if (!fastSubdirFailed) {
                    val merged = attachCropVariants(found, cropCandidates, importedKeys).toMutableList()
                    merged.sortWith(
                        compareByDescending<SdPhoto> { it.lastModified }
                            .thenByDescending { it.name }
                    )
                    return@withHighPriorityOtg merged
                }
                found.clear()
            }

            val cropDocDir = root.listFiles().firstOrNull {
                it.isDirectory && it.name.equals(A7cPluginProtocol.CROP_DIR, ignoreCase = true)
            }
            val cropCandidates = cropDocDir?.listFiles().orEmpty()
                .mapNotNull { doc ->
                    val name = doc.name ?: return@mapNotNull null
                    if (!doc.isFile || name.startsWith(".") || !isJpgFile(name)) return@mapNotNull null
                    val size = doc.length()
                    if (size <= 0L) return@mapNotNull null
                    SdCropVariant(
                        uri = doc.uri,
                        name = name,
                        sizeBytes = size,
                        lastModified = doc.lastModified()
                    )
                }

            val scanCtxDoc = currentCoroutineContext()
            fun walk(dir: DocumentFile, depth: Int) {
                scanCtxDoc.ensureActive()
                if (depth > 3) return
                val children = dir.listFiles()

                val subDirs = mutableListOf<DocumentFile>()
                val jpgDocs = mutableListOf<Pair<DocumentFile, String>>()
                val relatedByStem = HashMap<String, MutableList<RelatedFile>>()

                for (child in children) {
                    scanCtxDoc.ensureActive()
                    val name = child.name ?: continue
                    if (name.startsWith(".")) continue
                    if (child.isDirectory) {
                        if (depth == 0 && name.equals(A7cPluginProtocol.CROP_DIR, ignoreCase = true)) {
                            continue
                        }
                        subDirs.add(child)
                    } else if (child.isFile) {
                        if (isJpgFile(name)) {
                            jpgDocs.add(child to name)
                        } else {
                            val parsed = parseRelatedCandidate(name)
                            if (parsed != null) {
                                val (stemLower, isRaw) = parsed
                                relatedByStem.getOrPut(stemLower) { mutableListOf() }.add(
                                    RelatedFile(
                                        uri = child.uri,
                                        name = name,
                                        sizeBytes = child.length().coerceAtLeast(0L),
                                        isRaw = isRaw
                                    )
                                )
                            }
                        }
                    }
                }

                val dirUri = dir.uri
                for ((doc, name) in jpgDocs) {
                    val size = doc.length()
                    val stemLower = extractBaseStemLower(name)
                    val related = relatedByStem[stemLower].orEmpty()
                    val key = "${name}|${size}"
                    val eval = resolveInitialEvaluation(key, related, pendingSyncKeys)
                    found.add(
                        SdPhoto(
                            uri = doc.uri,
                            name = name,
                            sizeBytes = size,
                            lastModified = doc.lastModified(),
                            imported = key in importedKeys,
                            relatedFiles = related,
                            parentDirUri = dirUri,
                            rating = eval.rating,
                            flag = eval.flag
                        )
                    )
                }

                for (sub in subDirs) {
                    walk(sub, depth + 1)
                }
            }

            walk(root, 0)
            val merged = attachCropVariants(found, cropCandidates, importedKeys).toMutableList()
            merged.sortWith(
                compareByDescending<SdPhoto> { it.lastModified }
                    .thenByDescending { it.name }
            )
            merged
        }
    }

    suspend fun savePhotoEvaluation(
        photo: SdPhoto,
        eval: PhotoEvaluation,
        syncToXmp: Boolean
    ): XmpWriteResult = withContext(Dispatchers.IO) {
        xmpStore.saveLocalEvaluation(photo.key, eval)
        if (!syncToXmp) {
            return@withContext XmpWriteResult(success = true)
        }
        OtgThumbnailLoader.withHighPriorityOtg {
            xmpStore.writeEvaluationToXmp(photo, eval)
        }
    }

    private fun isJpgFile(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg")
    }

    private fun extractBaseStemLower(fileName: String): String {
        val lower = fileName.lowercase()
        val dotIdx = lower.lastIndexOf('.')
        return if (dotIdx > 0) lower.substring(0, dotIdx) else lower
    }

    /**
     * Classifies a non-JPG sibling file in the same folder.
     * Returns (stemLower, isRaw) if it is a camera RAW or related sidecar file,
     * including double-extension sidecars such as DSC01234.JPG.xmp / DSC01234.ARW.xmp.
     */
    private fun parseRelatedCandidate(fileName: String): Pair<String, Boolean>? {
        val lower = fileName.lowercase()
        val dotIdx = lower.lastIndexOf('.')
        if (dotIdx <= 0 || dotIdx == lower.lastIndex) return null
        val ext = lower.substring(dotIdx + 1)
        val base = lower.substring(0, dotIdx)

        if (ext in RAW_EXTENSIONS) {
            return base to true
        }
        if (ext in SIDECAR_EXTENSIONS) {
            val innerDot = base.lastIndexOf('.')
            if (innerDot > 0) {
                val innerExt = base.substring(innerDot + 1)
                if (innerExt == "jpg" || innerExt == "jpeg" || innerExt in RAW_EXTENSIONS || innerExt in SIDECAR_EXTENSIONS) {
                    return base.substring(0, innerDot) to false
                }
            }
            return base to false
        }
        return null
    }

    suspend fun importPhotosToGallery(
        photos: List<SdPhoto>,
        includeCroppedVariants: Boolean = true,
        onProgress: (completed: Int, total: Int) -> Unit
    ): ImportResult = withContext(Dispatchers.IO) {
        data class ImportTask(
            val sourceUri: Uri,
            val displayName: String,
            val expectedBytes: Long,
            val importedKey: String,
            val cacheLookupPhoto: SdPhoto,
            val isCropVariant: Boolean
        )

        val tasks = buildList {
            for (photo in photos) {
                val displayName = if (photo.isStandaloneCrop) {
                    SdCropVariant(photo.uri, photo.name, photo.sizeBytes, photo.lastModified).exportDisplayName()
                } else {
                    photo.name
                }
                val importKey = if (photo.isStandaloneCrop) {
                    "${displayName}|${photo.sizeBytes}"
                } else {
                    photo.key
                }
                add(
                    ImportTask(
                        sourceUri = photo.uri,
                        displayName = displayName,
                        expectedBytes = photo.sizeBytes,
                        importedKey = importKey,
                        cacheLookupPhoto = photo,
                        isCropVariant = photo.isStandaloneCrop
                    )
                )
                val crop = photo.croppedVariant
                if (includeCroppedVariants && crop != null && !photo.isStandaloneCrop) {
                    add(
                        ImportTask(
                            sourceUri = crop.uri,
                            displayName = crop.exportDisplayName(),
                            expectedBytes = crop.sizeBytes,
                            importedKey = crop.importedKey,
                            cacheLookupPhoto = photo.toCroppedDisplayPhoto(),
                            isCropVariant = true
                        )
                    )
                }
            }
        }

        var success = 0
        var cropSuccess = 0
        var failed = 0
        val newlyImported = mutableListOf<String>()
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_PICTURES}/$ALBUM_SUBDIR"
        val retryDelays = OtgIoEngine.THUMB_RETRY_DELAYS_MS

        // Pause background grid thumbnails so single-stream OTG copy has exclusive bandwidth
        OtgThumbnailLoader.withHighPriorityOtg {
            val ctx = currentCoroutineContext()
            tasks.forEachIndexed { index, task ->
                ctx.ensureActive()
                var importedOk = false

                // Fast path: reuse already-verified local original cache with zero OTG I/O
                val cachedLocal = OtgThumbnailLoader.getVerifiedOriginalCacheFile(context, task.cacheLookupPhoto)

                for (attempt in 0..retryDelays.size) {
                    ctx.ensureActive()
                    var destUri: Uri? = null
                    try {
                        val values = ContentValues().apply {
                            put(MediaStore.Images.Media.DISPLAY_NAME, task.displayName)
                            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }

                        destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                            ?: throw IllegalStateException("无法创建相册条目")

                        val inputStream = if (cachedLocal != null && attempt == 0) {
                            FileInputStream(cachedLocal)
                        } else {
                            OtgThumbnailLoader.openStreamStatic(context, task.sourceUri, strictVerify = true)
                        } ?: throw IllegalStateException("无法打开源文件流")

                        val copyBufSize = if (cachedLocal == null && UsbDirectDriveManager.isDirectUri(task.sourceUri)) {
                            UsbBotBlockDevice.OPTIMAL_SCSI_READ_BYTES
                        } else {
                            OtgIoEngine.STREAM_BUFFER_BYTES
                        }
                        val copyResult = inputStream.use { input ->
                            resolver.openOutputStream(destUri)?.use { output ->
                                OtgIoEngine.copyStreamVerified(
                                    input = input,
                                    output = output,
                                    expectedBytes = task.expectedBytes,
                                    verifyJpeg = true,
                                    bufferSize = copyBufSize,
                                    checkActive = { ctx.ensureActive() }
                                )
                            } ?: throw IllegalStateException("无法打开目标写入流")
                        }

                        if (copyResult !is OtgCopyResult.Success) {
                            throw IllegalStateException("文件校验未通过: $copyResult")
                        }

                        val finalizeValues = ContentValues().apply {
                            put(MediaStore.Images.Media.IS_PENDING, 0)
                        }
                        resolver.update(destUri, finalizeValues, null, null)
                        importedOk = true
                        break
                    } catch (ce: CancellationException) {
                        destUri?.let { runCatching { resolver.delete(it, null, null) } }
                        throw ce
                    } catch (_: Exception) {
                        destUri?.let { runCatching { resolver.delete(it, null, null) } }
                        if (attempt < retryDelays.size) {
                            delay(retryDelays[attempt])
                        }
                    }
                }

                if (importedOk) {
                    if (task.isCropVariant) {
                        cropSuccess++
                    } else {
                        success++
                    }
                    newlyImported.add(task.importedKey)
                } else {
                    failed++
                }

                withContext(Dispatchers.Main) {
                    onProgress(index + 1, tasks.size)
                }
            }
        }

        if (newlyImported.isNotEmpty()) {
            markImported(newlyImported)
        }
        ImportResult(successCount = success, failedCount = failed, cropSuccessCount = cropSuccess)
    }

    suspend fun importSingleCropToGallery(
        photo: SdPhoto,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): ImportResult {
        val displayCrop = photo.toCroppedDisplayPhoto()
        return importPhotosToGallery(
            photos = listOf(displayCrop),
            includeCroppedVariants = false,
            onProgress = onProgress
        )
    }

    /**
     * Permanently deletes the selected JPG photos from the SD card, optionally along with
     * their paired RAW (e.g. .ARW) and related sidecar files (e.g. .XMP, .XML, .THM, .HIF).
     */
    suspend fun deletePhotosFromCard(
        photos: List<SdPhoto>,
        deleteRelatedFiles: Boolean = true,
        writeMode: UsbDirectWriteMode = UsbDirectWriteMode.HANDOFF_ONLY,
        onProgress: (completed: Int, total: Int) -> Unit
    ): DeleteResult = withContext(Dispatchers.IO) {
        val targetVolumeId = resolveVolumeIdForPhotos(photos)
        var deletedPhotos = 0
        var deletedRawFiles = 0
        var deletedSidecarFiles = 0
        var deletedCropFiles = 0
        var failedPhotos = 0
        var skippedProtectedPhotos = 0
        var freedBytes = 0L
        val deletedKeys = mutableSetOf<String>()
        val keysToUnmark = mutableSetOf<String>()

        OtgThumbnailLoader.withHighPriorityOtg {
            val isDirectMode = photos.any { UsbDirectDriveManager.isDirectUri(it.uri) }
            if (isDirectMode) {
                val activeSession = UsbDirectDriveManager.getActiveSession()
                if (UsbDirectWriteEngine.shouldUseDirectWrite(activeSession, writeMode)) {
                    val deleteDirtyDirs = LinkedHashSet<String>()
                    for (p in photos) {
                        UsbDirectDriveManager.extractRelativePath(p.uri)?.let {
                            deleteDirtyDirs.add(it.substringBeforeLast('/', ""))
                        }
                        if (deleteRelatedFiles) {
                            for (r in p.relatedFiles) {
                                UsbDirectDriveManager.extractRelativePath(r.uri)?.let {
                                    deleteDirtyDirs.add(it.substringBeforeLast('/', ""))
                                }
                            }
                            p.croppedVariant?.let { c ->
                                UsbDirectDriveManager.extractRelativePath(c.uri)?.let {
                                    deleteDirtyDirs.add(it.substringBeforeLast('/', ""))
                                }
                            }
                        }
                    }
                    try {
                        UsbDirectWriteEngine.withWriteTransaction(
                            session = activeSession!!,
                            tag = "delete-direct",
                            acquireOtgPermit = false,
                            dirtyParentDirs = deleteDirtyDirs.takeIf { it.isNotEmpty() }
                        ) { vol ->
                            photos.forEachIndexed { index, photo ->
                                val relPath = UsbDirectDriveManager.extractRelativePath(photo.uri)
                                if (relPath != null) {
                                    val jpgTarget = "/$relPath"
                                    val jpgProtected = vol.stat(jpgTarget)?.isReadOnly == true
                                    val rawProtected = if (deleteRelatedFiles) {
                                        photo.relatedFiles.any { r ->
                                            r.isRaw && UsbDirectDriveManager.extractRelativePath(r.uri)
                                                ?.let { vol.stat("/$it")?.isReadOnly } == true
                                        }
                                    } else {
                                        false
                                    }
                                    if (jpgProtected || rawProtected) {
                                        skippedProtectedPhotos++
                                    } else {
                                        val jpgRemoved = vol.unlinkIfExists(jpgTarget)
                                        if (jpgRemoved) {
                                            deletedPhotos++
                                            freedBytes += photo.sizeBytes
                                            deletedKeys.add(photo.key)
                                            keysToUnmark.add(photo.key)
                                            if (deleteRelatedFiles) {
                                                for (related in photo.relatedFiles) {
                                                    val relSub = UsbDirectDriveManager.extractRelativePath(related.uri)
                                                    if (relSub != null) {
                                                        val removedSub = runCatching {
                                                            vol.unlinkIfExists("/$relSub")
                                                        }.getOrDefault(false)
                                                        if (removedSub) {
                                                            freedBytes += related.sizeBytes
                                                            if (related.isRaw) deletedRawFiles++ else deletedSidecarFiles++
                                                        }
                                                    }
                                                }
                                                photo.croppedVariant?.let { crop ->
                                                    val cropRel = UsbDirectDriveManager.extractRelativePath(crop.uri)
                                                    if (cropRel != null) {
                                                        val removedCrop = runCatching {
                                                            vol.unlinkIfExists("/$cropRel")
                                                        }.getOrDefault(false)
                                                        if (removedCrop) {
                                                            freedBytes += crop.sizeBytes
                                                            deletedCropFiles++
                                                            keysToUnmark.add(crop.importedKey)
                                                            OtgThumbnailLoader.evictPhotoCache(context, photo.toCroppedDisplayPhoto())
                                                        }
                                                    }
                                                }
                                            }
                                            OtgThumbnailLoader.evictPhotoCache(context, photo)
                                        } else {
                                            failedPhotos++
                                        }
                                    }
                                } else {
                                    failedPhotos++
                                }
                                postProgress(onProgress, index + 1, photos.size)
                            }
                            vol.sync()
                        }
                    } catch (t: Throwable) {
                        if (t is CancellationException) throw t
                        failedPhotos = (photos.size - deletedPhotos - skippedProtectedPhotos).coerceAtLeast(1)
                    }
                    return@withHighPriorityOtg
                }

                try {
                    val card = handoffToSystemMountForWrite()
                    if (card == null) {
                        failedPhotos = photos.size
                    } else {
                        photos.forEachIndexed { index, photo ->
                            val relPath = UsbDirectDriveManager.extractRelativePath(photo.uri)
                            val jpgFile = relPath?.let { File(card.rootDir, it) }
                            val dirWritable = jpgFile?.parentFile?.canWrite() ?: card.rootDir.canWrite()
                            val jpgReadOnly = dirWritable && jpgFile != null && jpgFile.exists() && !jpgFile.canWrite()
                            val rawReadOnly = dirWritable && deleteRelatedFiles && photo.relatedFiles.any { r ->
                                if (!r.isRaw) return@any false
                                val rf = UsbDirectDriveManager.extractRelativePath(r.uri)?.let { File(card.rootDir, it) }
                                rf != null && rf.exists() && !rf.canWrite()
                            }
                            if (jpgReadOnly || rawReadOnly) {
                                skippedProtectedPhotos++
                                withContext(Dispatchers.Main) {
                                    onProgress(index + 1, photos.size)
                                }
                                return@forEachIndexed
                            }
                            val jpgDeleted = jpgFile != null && (!jpgFile.exists() || jpgFile.delete())
                            if (jpgDeleted) {
                                deletedPhotos++
                                freedBytes += photo.sizeBytes
                                deletedKeys.add(photo.key)
                                keysToUnmark.add(photo.key)
                                if (deleteRelatedFiles) {
                                    for (related in photo.relatedFiles) {
                                        val relSub = UsbDirectDriveManager.extractRelativePath(related.uri)
                                        val relFile = relSub?.let { File(card.rootDir, it) }
                                        if (relFile != null && !isFileWriteProtectedForDeletion(relFile) && (!relFile.exists() || relFile.delete())) {
                                            freedBytes += related.sizeBytes
                                            if (related.isRaw) deletedRawFiles++ else deletedSidecarFiles++
                                        }
                                    }
                                    photo.croppedVariant?.let { crop ->
                                        val cropRel = UsbDirectDriveManager.extractRelativePath(crop.uri)
                                        val cropFile = cropRel?.let { File(card.rootDir, it) }
                                        if (cropFile != null && !isFileWriteProtectedForDeletion(cropFile) && (!cropFile.exists() || cropFile.delete())) {
                                            freedBytes += crop.sizeBytes
                                            deletedCropFiles++
                                            keysToUnmark.add(crop.importedKey)
                                            OtgThumbnailLoader.evictPhotoCache(context, photo.toCroppedDisplayPhoto())
                                        }
                                    }
                                }
                                OtgThumbnailLoader.evictPhotoCache(context, photo)
                            } else {
                                failedPhotos++
                            }
                            withContext(Dispatchers.Main) {
                                onProgress(index + 1, photos.size)
                            }
                        }
                    }
                } finally {
                    withContext(NonCancellable) { reclaimDirectAfterWrite() }
                }
            } else {
                photos.forEachIndexed { index, photo ->
                    if (isPhotoWriteProtectedOnOs(photo, deleteRelatedFiles)) {
                        skippedProtectedPhotos++
                        withContext(Dispatchers.Main) {
                            onProgress(index + 1, photos.size)
                        }
                        return@forEachIndexed
                    }
                    val jpgDeleted = deleteSingleUri(photo.uri)
                    if (jpgDeleted) {
                        deletedPhotos++
                        freedBytes += photo.sizeBytes
                        deletedKeys.add(photo.key)
                        keysToUnmark.add(photo.key)

                        if (deleteRelatedFiles) {
                            for (related in photo.relatedFiles) {
                                if (!isUriWriteProtectedOnOs(related.uri) && deleteSingleUri(related.uri)) {
                                    freedBytes += related.sizeBytes
                                    if (related.isRaw) {
                                        deletedRawFiles++
                                    } else {
                                        deletedSidecarFiles++
                                    }
                                }
                            }
                            photo.croppedVariant?.let { crop ->
                                if (!isUriWriteProtectedOnOs(crop.uri) && deleteSingleUri(crop.uri)) {
                                    freedBytes += crop.sizeBytes
                                    deletedCropFiles++
                                    keysToUnmark.add(crop.importedKey)
                                    OtgThumbnailLoader.evictPhotoCache(context, photo.toCroppedDisplayPhoto())
                                }
                            }
                        }
                        OtgThumbnailLoader.evictPhotoCache(context, photo)
                    } else {
                        failedPhotos++
                    }

                    withContext(Dispatchers.Main) {
                        onProgress(index + 1, photos.size)
                    }
                }
            }
        }

        if (deletedKeys.isNotEmpty()) {
            val deleteVolId = targetVolumeId ?: resolveVolumeIdForPhotos(photos)
            unmarkImported(keysToUnmark)
            xmpStore.removeLocalEvaluations(deletedKeys)
            xmpStore.clearPendingCardSync(deletedKeys, volumeId = deleteVolId)
        }

        DeleteResult(
            deletedPhotos = deletedPhotos,
            deletedRawFiles = deletedRawFiles,
            deletedSidecarFiles = deletedSidecarFiles,
            deletedCropFiles = deletedCropFiles,
            failedPhotos = failedPhotos,
            freedBytes = freedBytes,
            deletedKeys = deletedKeys,
            skippedProtectedPhotos = skippedProtectedPhotos
        )
    }

    suspend fun hasSonyAvfInfoInDir(scanDir: File): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val volumeRoot = A7cPluginProtocol.resolveFileVolumeRoot(scanDir)
            volumeRoot.listFiles().orEmpty().any {
                it.isDirectory && it.name.equals("AVF_INFO", ignoreCase = true)
            }
        }.getOrDefault(false)
    }

    suspend fun hasSonyAvfInfoInTree(treeUri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val fast = querySafChildrenFast(treeUri, rootDocId)
            if (fast != null) {
                return@runCatching fast.any { it.isDirectory && it.name.equals("AVF_INFO", ignoreCase = true) }
            }
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@runCatching false
            root.listFiles().any { it.isDirectory && it.name.equals("AVF_INFO", ignoreCase = true) }
        }.getOrDefault(false)
    }

    private fun resolveVolumeIdForPhotos(photos: List<SdPhoto>): String? {
        val sample = photos.firstOrNull() ?: return null
        if (UsbDirectDriveManager.isDirectUri(sample.uri)) {
            return UsbDirectDriveManager.getActiveSession()?.volumeId
        }
        if (sample.uri.scheme == "file") {
            return extractVolumeIdFromMountPath(sample.uri.path)
        }
        val docId = runCatching { DocumentsContract.getDocumentId(sample.uri) }.getOrNull()
            ?: sample.parentDirUri?.let { runCatching { DocumentsContract.getTreeDocumentId(it) }.getOrNull() }
        return extractVolumeIdFromSafDocId(docId)
    }

    private fun isPhotoWriteProtectedOnOs(photo: SdPhoto, deleteRelated: Boolean): Boolean {
        if (isUriWriteProtectedOnOs(photo.uri)) return true
        if (deleteRelated) {
            if (photo.relatedFiles.any { it.isRaw && isUriWriteProtectedOnOs(it.uri) }) {
                return true
            }
        }
        return false
    }

    private fun isUriWriteProtectedOnOs(uri: Uri): Boolean {
        return try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return false
                isFileWriteProtectedForDeletion(File(path))
            } else {
                // On Android ExternalStorageProvider, a FAT AM_RDO file inside a writable folder
                // advertises FLAG_SUPPORTS_DELETE without FLAG_SUPPORTS_WRITE.
                context.contentResolver.query(
                    uri,
                    arrayOf(DocumentsContract.Document.COLUMN_FLAGS),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val flags = cursor.getInt(0)
                        val canDelete = (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0
                        val canWrite = (flags and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
                        return canDelete && !canWrite
                    }
                }
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private data class SafChildEntry(
        val docId: String,
        val uri: Uri,
        val name: String,
        val isDirectory: Boolean,
        val sizeBytes: Long,
        val lastModified: Long
    )

    /**
     * OPT-4: Single-query SAF directory listing via DocumentsContract projection,
     * avoiding N*4 per-file Binder IPC round-trips incurred by DocumentFile.listFiles().
     * Returns null on provider failure so caller transparently falls back to DocumentFile.
     */
    private fun querySafChildrenFast(treeUri: Uri, parentDocId: String): List<SafChildEntry>? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        return try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                if (idIdx < 0 || nameIdx < 0) return null
                val out = ArrayList<SafChildEntry>(cursor.count.coerceAtLeast(0))
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: continue
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                    val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    out.add(
                        SafChildEntry(
                            docId = docId,
                            uri = docUri,
                            name = name,
                            isDirectory = isDir,
                            sizeBytes = size,
                            lastModified = mod
                        )
                    )
                }
                out
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun deleteSingleUri(uri: Uri): Boolean {
        return try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return false
                val file = File(path)
                if (isFileWriteProtectedForDeletion(file)) return false
                !file.exists() || file.delete()
            } else {
                val doc = DocumentFile.fromSingleUri(context, uri)
                if (doc != null && doc.exists()) {
                    doc.delete()
                } else {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                }
            }
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Returns true when [file] exists as a read-only file (`AM_RDO` / `r--r--r--`) inside a writable
 * parent directory. Linux/Android VFS `unlink()` only checks parent directory permissions and
 * would otherwise delete camera-protected photos unless explicitly guarded.
 */
internal fun isFileWriteProtectedForDeletion(file: File): Boolean {
    val parentWritable = file.parentFile?.canWrite() == true
    return parentWritable && file.exists() && !file.canWrite()
}

fun buildCropExportDisplayName(fileName: String): String {
    val dot = fileName.lastIndexOf('.')
    return if (dot > 0) {
        "${fileName.substring(0, dot)}_CROP${fileName.substring(dot)}"
    } else {
        "${fileName}_CROP.JPG"
    }
}

/**
 * Pure Kotlin stem-matching helper for `AspectCrop.mod` (`SD:/CROP/DSCxxxxx.JPG` -> `DCIM/.../DSCxxxxx.JPG`).
 * Returns `(matchedPhotoNameToCropName, orphanCropNames)`.
 */
@VisibleForTesting
fun matchCropFileNamesByStem(
    photoNames: List<String>,
    cropNames: List<String>
): Pair<Map<String, String>, List<String>> {
    if (cropNames.isEmpty()) return emptyMap<String, String>() to emptyList()
    val cropByStem = LinkedHashMap<String, String>()
    for (cropName in cropNames) {
        val lower = cropName.lowercase()
        val dot = lower.lastIndexOf('.')
        val stem = if (dot > 0) lower.substring(0, dot) else lower
        cropByStem[stem] = cropName
    }
    val matchedStems = HashSet<String>()
    val matched = LinkedHashMap<String, String>()
    for (photoName in photoNames) {
        val lower = photoName.lowercase()
        val dot = lower.lastIndexOf('.')
        val stem = if (dot > 0) lower.substring(0, dot) else lower
        val cropName = cropByStem[stem]
        if (cropName != null) {
            matchedStems.add(stem)
            matched[photoName] = cropName
        }
    }
    val orphans = cropByStem.filterKeys { it !in matchedStems }.values.toList()
    return matched to orphans
}

/**
 * Associates `SD:/CROP/DSCxxxxx.JPG` lossless cropped files produced by `AspectCrop.mod`
 * with their matching `DCIM/` original [SdPhoto] by case-insensitive filename stem.
 * Any orphan cropped photo whose original was deleted on camera is preserved as a standalone entry.
 */
fun attachCropVariants(
    photos: List<SdPhoto>,
    cropCandidates: List<SdCropVariant>,
    importedKeys: Set<String>
): List<SdPhoto> {
    if (cropCandidates.isEmpty()) return photos
    val cropByStem = LinkedHashMap<String, SdCropVariant>()
    for (crop in cropCandidates) {
        val lower = crop.name.lowercase()
        val dot = lower.lastIndexOf('.')
        val stem = if (dot > 0) lower.substring(0, dot) else lower
        cropByStem[stem] = crop
    }
    val matchedStems = HashSet<String>()
    val result = ArrayList<SdPhoto>(photos.size + cropCandidates.size)
    for (photo in photos) {
        val lower = photo.name.lowercase()
        val dot = lower.lastIndexOf('.')
        val stem = if (dot > 0) lower.substring(0, dot) else lower
        val crop = cropByStem[stem]
        if (crop != null) {
            matchedStems.add(stem)
            val cropImported = crop.importedKey in importedKeys
            result.add(photo.copy(croppedVariant = crop, cropImported = cropImported))
        } else {
            result.add(photo)
        }
    }
    for ((stem, crop) in cropByStem) {
        if (stem !in matchedStems) {
            val isImp = crop.importedKey in importedKeys || "${crop.name}|${crop.sizeBytes}" in importedKeys
            result.add(
                SdPhoto(
                    uri = crop.uri,
                    name = crop.name,
                    sizeBytes = crop.sizeBytes,
                    lastModified = crop.lastModified,
                    imported = isImp,
                    croppedVariant = null,
                    cropImported = isImp,
                    isStandaloneCrop = true
                )
            )
        }
    }
    return result
}

fun groupPhotosByDate(photos: List<SdPhoto>): List<PhotoDateGroup> {
    if (photos.isEmpty()) return emptyList()
    val today = LocalDate.now()
    val yesterday = today.minusDays(1)
    val isZh = AppStrings.isZh()
    val sameYearFmt = if (isZh) DateTimeFormatter.ofPattern("M月d日") else DateTimeFormatter.ofPattern("MMM d", java.util.Locale.ENGLISH)
    val fullFmt = if (isZh) DateTimeFormatter.ofPattern("yyyy年M月d日") else DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.ENGLISH)

    return photos.groupBy { it.localDate }
        .entries
        .sortedByDescending { it.key }
        .map { (date, list) ->
            val label = when {
                date == today -> AppStrings.get(R.string.common_today, "今天")
                date == yesterday -> AppStrings.get(R.string.common_yesterday, "昨天")
                date.year == today.year -> date.format(sameYearFmt)
                else -> date.format(fullFmt)
            }
            PhotoDateGroup(date = date, label = label, photos = list)
        }
}
