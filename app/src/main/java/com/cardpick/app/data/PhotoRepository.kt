package com.cardpick.app.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class RelatedFile(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val isRaw: Boolean
)

data class SdPhoto(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val imported: Boolean,
    val relatedFiles: List<RelatedFile> = emptyList(),
    val parentDirUri: Uri? = null,
    val rating: Int = 0,
    val flag: PhotoFlag = PhotoFlag.NONE
) {
    val key: String get() = "${name}|${sizeBytes}"

    val hasRaw: Boolean get() = relatedFiles.any { it.isRaw }

    val primaryRawExt: String?
        get() = relatedFiles.firstOrNull { it.isRaw }
            ?.name
            ?.substringAfterLast('.', "")
            ?.uppercase()
            ?.takeIf { it.isNotEmpty() }

    val totalBytesWithRelated: Long
        get() = sizeBytes + relatedFiles.sumOf { it.sizeBytes }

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
    val failedCount: Int
)

data class DeleteResult(
    val deletedPhotos: Int,
    val deletedRawFiles: Int,
    val deletedSidecarFiles: Int,
    val failedPhotos: Int,
    val freedBytes: Long,
    val deletedKeys: Set<String>
)

class PhotoRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("cardpick_prefs", Context.MODE_PRIVATE)
    private val xmpStore = XmpRatingStore(context)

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
                        val label = vol.getDescription(context).takeIf { !it.isNullOrBlank() } ?: dir.name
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

    private fun resolveInitialEvaluation(key: String, related: List<RelatedFile>): PhotoEvaluation {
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
            val found = mutableListOf<SdPhoto>()
            session.nodesByRelPath.clear()

            val rootChildren = runCatching { fs.listRoot() }.getOrDefault(emptyList())
            val dcimDir = rootChildren.firstOrNull { it.isDirectory && it.name.equals("DCIM", ignoreCase = true) }

            fun collectDirectory(children: List<UsbFsNode>, parentRelPath: String, depth: Int, maxDepth: Int) {
                val subDirs = mutableListOf<UsbFsNode>()
                val jpgNodes = mutableListOf<UsbFsNode>()
                val relatedByStem = HashMap<String, MutableList<RelatedFile>>()

                for (child in children) {
                    val name = child.name
                    if (name.startsWith(".")) continue
                    session.registerNode(child)
                    if (child.isDirectory) {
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
                    // Prefer local CardPick rating if user already rated in read-only direct mode;
                    // otherwise parse any existing Lightroom/Bridge .xmp on the card directly over USB!
                    val localEval = xmpStore.getLocalEvaluation(key)
                    val eval = localEval ?: run {
                        val xmpFile = related.firstOrNull { it.name.lowercase().endsWith(".xmp") }
                        if (xmpFile != null) xmpStore.readEvaluationFromXmp(xmpFile.uri) else null
                    } ?: PhotoEvaluation()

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

            found.sortWith(
                compareByDescending<SdPhoto> { it.lastModified }
                    .thenByDescending { it.name }
            )
            found
        }
    }

    /**
     * Safely syncs local ratings/flags to Adobe .xmp sidecars on the SD card while in
     * USB Direct-Drive mode by temporarily handing off to the OS kernel exFAT driver,
     * writing all .xmp files cleanly, and re-claiming USB Direct-Drive immediately after.
     */
    suspend fun syncRatingsToCardViaHandoff(
        photos: List<SdPhoto>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val rated = photos.filter { it.rating > 0 || it.flag != PhotoFlag.NONE }
        if (rated.isEmpty()) return@withContext (0 to 0)

        var okCount = 0
        var failCount = 0

        OtgThumbnailLoader.withHighPriorityOtg {
            val wasDirect = rated.any { UsbDirectDriveManager.isDirectUri(it.uri) }
            if (!wasDirect) {
                rated.forEachIndexed { idx, p ->
                    val res = xmpStore.writeEvaluationToXmp(p, PhotoEvaluation(p.rating, p.flag))
                    if (res.success) okCount++ else failCount++
                    withContext(Dispatchers.Main) { onProgress(idx + 1, rated.size) }
                }
                return@withHighPriorityOtg
            }

            val card = handoffToSystemMountForWrite()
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
                            if (res.success) okCount++ else failCount++
                        }
                        withContext(Dispatchers.Main) { onProgress(idx + 1, rated.size) }
                    }
                }
            } finally {
                reclaimDirectAfterWrite()
            }
        }
        okCount to failCount
    }

    internal suspend fun handoffToSystemMountForWrite(): DetectedCard? {
        if (!hasAllFilesAccess()) return null
        UsbDirectDriveManager.releaseSession("safe-write-handoff")
        // Wait up to 4.5s for Android vold to mount the card cleanly (Xiaomi 15 takes ~1.1s)
        for (attempt in 0 until 18) {
            delay(250L)
            val card = detectRemovableCard()
            if (card != null && card.rootDir.exists() && card.rootDir.canWrite()) {
                return card
            }
        }
        return null
    }

    internal suspend fun reclaimDirectAfterWrite() {
        delay(200L)
        val res = UsbDirectDriveManager.mountOrReuse(context, requestPermissionIfNeeded = false)
        if (res is UsbMountResult.Mounted) {
            UsbDirectDriveManager.refreshNodeIndex(res.session)
        }
    }

    suspend fun scanJpgFiles(scanDir: File): List<SdPhoto> = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            if (!scanDir.exists() || !scanDir.canRead()) return@withHighPriorityOtg emptyList()

            val importedKeys = syncImportedKeysWithGallery()
            val found = mutableListOf<SdPhoto>()

            fun walk(dir: File, depth: Int) {
                if (depth > 4) return
                val children = dir.listFiles() ?: return

                val subDirs = mutableListOf<File>()
                val jpgFiles = mutableListOf<File>()
                val relatedByStem = HashMap<String, MutableList<RelatedFile>>()

                for (child in children) {
                    val name = child.name
                    if (name.startsWith(".")) continue
                    if (child.isDirectory) {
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
                    val eval = resolveInitialEvaluation(key, related)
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
            found.sortWith(
                compareByDescending<SdPhoto> { it.lastModified }
                    .thenByDescending { it.name }
            )
            found
        }
    }

    suspend fun scanJpgPhotos(treeUri: Uri): List<SdPhoto> = withContext(Dispatchers.IO) {
        OtgThumbnailLoader.withHighPriorityOtg {
            val root = DocumentFile.fromTreeUri(context, treeUri) ?: return@withHighPriorityOtg emptyList()
            if (!root.exists() || !root.canRead()) return@withHighPriorityOtg emptyList()

            val importedKeys = syncImportedKeysWithGallery()
            val found = mutableListOf<SdPhoto>()

            fun walk(dir: DocumentFile, depth: Int) {
                if (depth > 3) return
                val children = dir.listFiles()

                val subDirs = mutableListOf<DocumentFile>()
                val jpgDocs = mutableListOf<Pair<DocumentFile, String>>()
                val relatedByStem = HashMap<String, MutableList<RelatedFile>>()

                for (child in children) {
                    val name = child.name ?: continue
                    if (name.startsWith(".")) continue
                    if (child.isDirectory) {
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
                    val eval = resolveInitialEvaluation(key, related)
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
            found.sortWith(
                compareByDescending<SdPhoto> { it.lastModified }
                    .thenByDescending { it.name }
            )
            found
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
        onProgress: (completed: Int, total: Int) -> Unit
    ): ImportResult = withContext(Dispatchers.IO) {
        var success = 0
        var failed = 0
        val newlyImported = mutableListOf<String>()
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_PICTURES}/$ALBUM_SUBDIR"
        val retryDelays = OtgIoEngine.THUMB_RETRY_DELAYS_MS

        // Pause background grid thumbnails so single-stream OTG copy has exclusive bandwidth
        OtgThumbnailLoader.withHighPriorityOtg {
            val ctx = currentCoroutineContext()
            photos.forEachIndexed { index, photo ->
                ctx.ensureActive()
                var importedOk = false

                // Fast path: reuse already-verified local original cache with zero OTG I/O
                val cachedLocal = OtgThumbnailLoader.getVerifiedOriginalCacheFile(context, photo)

                for (attempt in 0..retryDelays.size) {
                    ctx.ensureActive()
                    var destUri: Uri? = null
                    try {
                        val values = ContentValues().apply {
                            put(MediaStore.Images.Media.DISPLAY_NAME, photo.name)
                            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                            put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }

                        destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                            ?: throw IllegalStateException("无法创建相册条目")

                        val inputStream = if (cachedLocal != null && attempt == 0) {
                            FileInputStream(cachedLocal)
                        } else {
                            OtgThumbnailLoader.openStreamStatic(context, photo.uri, strictVerify = true)
                        } ?: throw IllegalStateException("无法打开源文件流")

                        val copyBufSize = if (cachedLocal == null && UsbDirectDriveManager.isDirectUri(photo.uri)) {
                            UsbBotBlockDevice.OPTIMAL_SCSI_READ_BYTES
                        } else {
                            OtgIoEngine.STREAM_BUFFER_BYTES
                        }
                        val copyResult = inputStream.use { input ->
                            resolver.openOutputStream(destUri)?.use { output ->
                                OtgIoEngine.copyStreamVerified(
                                    input = input,
                                    output = output,
                                    expectedBytes = photo.sizeBytes,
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
                    success++
                    newlyImported.add(photo.key)
                } else {
                    failed++
                }

                withContext(Dispatchers.Main) {
                    onProgress(index + 1, photos.size)
                }
            }
        }

        if (newlyImported.isNotEmpty()) {
            markImported(newlyImported)
        }
        ImportResult(successCount = success, failedCount = failed)
    }

    /**
     * Permanently deletes the selected JPG photos from the SD card, optionally along with
     * their paired RAW (e.g. .ARW) and related sidecar files (e.g. .XMP, .XML, .THM, .HIF).
     */
    suspend fun deletePhotosFromCard(
        photos: List<SdPhoto>,
        deleteRelatedFiles: Boolean = true,
        onProgress: (completed: Int, total: Int) -> Unit
    ): DeleteResult = withContext(Dispatchers.IO) {
        var deletedPhotos = 0
        var deletedRawFiles = 0
        var deletedSidecarFiles = 0
        var failedPhotos = 0
        var freedBytes = 0L
        val deletedKeys = mutableSetOf<String>()

        OtgThumbnailLoader.withHighPriorityOtg {
            val isDirectMode = photos.any { UsbDirectDriveManager.isDirectUri(it.uri) }
            if (isDirectMode) {
                val card = handoffToSystemMountForWrite()
                try {
                    if (card == null) {
                        failedPhotos = photos.size
                    } else {
                        photos.forEachIndexed { index, photo ->
                            val relPath = UsbDirectDriveManager.extractRelativePath(photo.uri)
                            val jpgFile = relPath?.let { File(card.rootDir, it) }
                            val jpgDeleted = jpgFile != null && (!jpgFile.exists() || jpgFile.delete())
                            if (jpgDeleted) {
                                deletedPhotos++
                                freedBytes += photo.sizeBytes
                                deletedKeys.add(photo.key)
                                if (deleteRelatedFiles) {
                                    for (related in photo.relatedFiles) {
                                        val relSub = UsbDirectDriveManager.extractRelativePath(related.uri)
                                        val relFile = relSub?.let { File(card.rootDir, it) }
                                        if (relFile != null && (!relFile.exists() || relFile.delete())) {
                                            freedBytes += related.sizeBytes
                                            if (related.isRaw) deletedRawFiles++ else deletedSidecarFiles++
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
                    reclaimDirectAfterWrite()
                }
            } else {
                photos.forEachIndexed { index, photo ->
                    val jpgDeleted = deleteSingleUri(photo.uri)
                    if (jpgDeleted) {
                        deletedPhotos++
                        freedBytes += photo.sizeBytes
                        deletedKeys.add(photo.key)

                        if (deleteRelatedFiles) {
                            for (related in photo.relatedFiles) {
                                if (deleteSingleUri(related.uri)) {
                                    freedBytes += related.sizeBytes
                                    if (related.isRaw) {
                                        deletedRawFiles++
                                    } else {
                                        deletedSidecarFiles++
                                    }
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
            unmarkImported(deletedKeys)
            xmpStore.removeLocalEvaluations(deletedKeys)
        }

        DeleteResult(
            deletedPhotos = deletedPhotos,
            deletedRawFiles = deletedRawFiles,
            deletedSidecarFiles = deletedSidecarFiles,
            failedPhotos = failedPhotos,
            freedBytes = freedBytes,
            deletedKeys = deletedKeys
        )
    }

    private fun deleteSingleUri(uri: Uri): Boolean {
        return try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return false
                val file = File(path)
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

fun groupPhotosByDate(photos: List<SdPhoto>): List<PhotoDateGroup> {
    if (photos.isEmpty()) return emptyList()
    val today = LocalDate.now()
    val yesterday = today.minusDays(1)
    val sameYearFmt = DateTimeFormatter.ofPattern("M月d日")
    val fullFmt = DateTimeFormatter.ofPattern("yyyy年M月d日")

    return photos.groupBy { it.localDate }
        .entries
        .sortedByDescending { it.key }
        .map { (date, list) ->
            val label = when {
                date == today -> "今天"
                date == yesterday -> "昨天"
                date.year == today.year -> date.format(sameYearFmt)
                else -> date.format(fullFmt)
            }
            PhotoDateGroup(date = date, label = label, photos = list)
        }
}
