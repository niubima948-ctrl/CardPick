package com.cardpick.app.data

import com.cardpick.app.R

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max

enum class OtgImageQuality {
    GRID_THUMB,      // ~720px crisp grid thumbnail (extracted from Sony MPF 1616x1080)
    FULL_PREVIEW,    // Full Sony MPF HD preview (1616x1080) for instant full-screen display
    FULL_ORIGINAL    // Fast 3000px base decode from locally cached original (paired with 1:1 region decoder)
}

sealed class OriginalLoadResult {
    data class Success(val file: File) : OriginalLoadResult()
    data class Failed(val reason: String) : OriginalLoadResult()
}

data class OtgReadAnomalyEvent(
    val uri: Uri,
    val fileName: String,
    val kind: String
)

data class OtgThumbRequest(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val quality: OtgImageQuality = OtgImageQuality.GRID_THUMB
) {
    constructor(photo: SdPhoto, quality: OtgImageQuality = OtgImageQuality.GRID_THUMB) : this(
        uri = photo.uri,
        name = photo.name,
        sizeBytes = photo.sizeBytes,
        lastModified = photo.lastModified,
        quality = quality
    )

    val cacheKey: String
        get() = A7cPluginUpdateParser.sha256Hex("${name}|${sizeBytes}|${lastModified}".toByteArray(Charsets.UTF_8))
}

object OtgThumbnailLoader {

    private const val LEGACY_CACHE_DIR = "otg_thumbs"
    private const val LEGACY_ORIG_CACHE_DIR = "otg_orig_v1"
    private const val LEGACY_ORIG_CACHE_DIR_V2 = "otg_orig_v2"
    private const val LEGACY_ORIG_CACHE_DIR_V3 = "otg_orig_v3"
    private const val GRID_CACHE_DIR = "otg_thumbs_v2"
    private const val PREVIEW_CACHE_DIR = "otg_preview_v2"
    private const val ORIGINAL_CACHE_DIR = "otg_orig_v4"

    private const val MAX_GRID_DIM = 720
    private const val MAX_PREVIEW_DIM = 1800
    // Fast 1/2 IDCT base layer (~3000x2000 for 24MP A7C); 1:1 6000x4000 detail is handled by BitmapRegionDecoder
    private const val MAX_ORIGINAL_BASE_DIM = 3000

    private const val MAX_GRID_CACHE_BYTES = 150L * 1024L * 1024L
    private const val MAX_PREVIEW_CACHE_BYTES = 200L * 1024L * 1024L
    private const val MAX_ORIGINAL_CACHE_BYTES = 280L * 1024L * 1024L

    // Strictly serialize all OTG reads & writes (max 1 concurrent stream) to prevent Xiaomi OTG/FUSE stalls.
    // 3-tier priority: urgentWaiters (FULL_PREVIEW / Import / Delete / Scan / XMP) > originalWaiters > GRID_THUMB
    private val otgSemaphore = Semaphore(permits = 1)
    private val urgentWaiters = AtomicInteger(0)
    private val originalWaiters = AtomicInteger(0)
    private val cleanupStarted = AtomicBoolean(false)
    private val metadataCache = LruCache<String, PhotoMetadata>(512)
    private val _anomalyEvents = MutableSharedFlow<OtgReadAnomalyEvent>(extraBufferCapacity = 16)
    val anomalyEvents: SharedFlow<OtgReadAnomalyEvent> = _anomalyEvents.asSharedFlow()

    private fun emitFileAnomaly(uri: Uri, fileName: String, kind: String) {
        if (uri.scheme == "file") {
            _anomalyEvents.tryEmit(OtgReadAnomalyEvent(uri = uri, fileName = fileName, kind = kind))
        }
    }

    @Volatile
    private var cachedImageLoader: ImageLoader? = null

    fun getImageLoader(context: Context): ImageLoader {
        val appCtx = context.applicationContext
        scheduleLegacyCleanupOnce(appCtx)
        val existing = cachedImageLoader
        if (existing != null) return existing
        return synchronized(this) {
            cachedImageLoader ?: ImageLoader.Builder(appCtx)
                .components {
                    add(OtgThumbKeyer())
                    add(OtgThumbFetcher.Factory(appCtx))
                }
                .crossfade(true)
                .build()
                .also { cachedImageLoader = it }
        }
    }

    suspend fun <T> withHighPriorityOtg(block: suspend () -> T): T {
        urgentWaiters.incrementAndGet()
        return try {
            otgSemaphore.withPermit {
                currentCoroutineContext().ensureActive()
                block()
            }
        } finally {
            urgentWaiters.decrementAndGet()
        }
    }

    private suspend fun <T> withOriginalPriorityOtg(block: suspend () -> T): T {
        originalWaiters.incrementAndGet()
        return try {
            while (urgentWaiters.get() > 0) {
                currentCoroutineContext().ensureActive()
                delay(25L)
            }
            otgSemaphore.withPermit {
                currentCoroutineContext().ensureActive()
                block()
            }
        } finally {
            originalWaiters.decrementAndGet()
        }
    }

    /**
     * Returns the locally cached original JPG if it already exists and passes exact size + JPEG
     * SOI/EOI integrity checks. Used by importPhotosToGallery() to achieve zero-OTG instant import.
     */
    fun getCachedMetadata(photo: SdPhoto): PhotoMetadata? {
        val key = OtgThumbRequest(photo, OtgImageQuality.FULL_PREVIEW).cacheKey
        return metadataCache.get(key)
    }

    /**
     * Returns a locally cached preview JPEG file (preferring 1616x1080 MPF preview, falling back
     * to grid thumbnail or verified original) for zero-OTG histogram computation.
     */
    fun getCachedPreviewFile(context: Context, photo: SdPhoto): File? {
        val appCtx = context.applicationContext
        val cacheKey = OtgThumbRequest(photo, OtgImageQuality.FULL_PREVIEW).cacheKey
        val preview = File(File(appCtx.cacheDir, PREVIEW_CACHE_DIR), "$cacheKey.jpg")
        if (OtgIoEngine.isValidJpegFile(preview)) return preview
        val thumb = File(File(appCtx.cacheDir, GRID_CACHE_DIR), "$cacheKey.jpg")
        if (OtgIoEngine.isValidJpegFile(thumb)) return thumb
        val orig = originalCacheFile(appCtx, cacheKey)
        if (OtgIoEngine.isValidJpegFile(orig, photo.sizeBytes)) return orig
        return null
    }

    /**
     * Loads PhotoMetadata using:
     * 1. In-memory LRU cache (0ms, populated automatically during 128KB MPF prefetch)
     * 2. Local cached original JPG 128KB header (0 OTG I/O)
     * 3. Single 128KB sequential OTG read over the unified single-concurrency queue
     *    (compatible with usbdirect://, file://, and SAF content://).
     */
    suspend fun loadPhotoMetadata(context: Context, photo: SdPhoto): PhotoMetadata? = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val cacheKey = OtgThumbRequest(photo, OtgImageQuality.FULL_PREVIEW).cacheKey
        metadataCache.get(cacheKey)?.let { return@withContext it }

        // Fast local path: read first 128KB from cached original if available (zero OTG I/O)
        val localOrig = originalCacheFile(appCtx, cacheKey)
        if (OtgIoEngine.isValidJpegFile(localOrig, photo.sizeBytes)) {
            val parsed = runCatching {
                RafReader(RandomAccessFile(localOrig, "r")).use { reader ->
                    val readLen = minOf(reader.length, OtgIoEngine.HEADER_PREFETCH_BYTES.toLong()).toInt()
                    if (readLen >= 4) {
                        val buf = ByteArray(readLen)
                        val n = reader.readAt(0L, buf, 0, readLen)
                        if (n >= 4) SonyMetadataParser.parseFromJpegHeaderBuffer(buf, n) else null
                    } else null
                }
            }.getOrNull()
            if (parsed != null) {
                metadataCache.put(cacheKey, parsed)
                return@withContext parsed
            }
        }

        // Single sequential 128KB header read through high-priority OTG queue
        withHighPriorityOtg {
            metadataCache.get(cacheKey)?.let { return@withHighPriorityOtg it }
            val parsed = runCatching {
                openRandomAccessStatic(appCtx, photo.uri)?.use { reader ->
                    val len = reader.length
                    val readLen = if (len > 0L) {
                        minOf(len, OtgIoEngine.HEADER_PREFETCH_BYTES.toLong()).toInt()
                    } else {
                        OtgIoEngine.HEADER_PREFETCH_BYTES
                    }
                    if (readLen >= 4) {
                        val buf = ByteArray(readLen)
                        val n = reader.readAt(0L, buf, 0, readLen)
                        if (n >= 4) SonyMetadataParser.parseFromJpegHeaderBuffer(buf, n) else null
                    } else null
                }
            }.getOrNull()
            if (parsed != null) {
                metadataCache.put(cacheKey, parsed)
            }
            parsed
        }
    }

    internal fun openRandomAccessStatic(context: Context, uri: Uri): RandomAccessReader? {
        return when {
            UsbDirectDriveManager.isDirectUri(uri) -> UsbDirectDriveManager.openRandomAccess(uri)
            uri.scheme == "file" -> {
                val path = uri.path ?: return null
                val file = File(path)
                if (!file.exists() || !file.canRead()) return null
                RafReader(RandomAccessFile(file, "r"))
            }
            else -> {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
                try {
                    val fis = FileInputStream(pfd.fileDescriptor)
                    ChannelReader(
                        closeable = AutoCloseable {
                            runCatching { fis.close() }
                            runCatching { pfd.close() }
                        },
                        channel = fis.channel
                    )
                } catch (_: Throwable) {
                    runCatching { pfd.close() }
                    null
                }
            }
        }
    }

    fun getVerifiedOriginalCacheFile(context: Context, photo: SdPhoto): File? {
        val appCtx = context.applicationContext
        val req = OtgThumbRequest(photo, OtgImageQuality.FULL_ORIGINAL)
        val file = originalCacheFile(appCtx, req.cacheKey)
        return if (OtgIoEngine.isValidJpegFile(file, photo.sizeBytes)) {
            file.setLastModified(System.currentTimeMillis())
            file
        } else {
            null
        }
    }

    /**
     * Checks whether a given file on SD card is already present in local `otg_orig_v4` cache,
     * used by [SystemOtgHealthChecker] to prefer uncached samples and avoid OS/app cache skew.
     */
    fun isOriginalFileCached(context: Context, file: File): Boolean {
        val appCtx = context.applicationContext
        val req = OtgThumbRequest(
            uri = Uri.fromFile(file),
            name = file.name,
            sizeBytes = file.length(),
            lastModified = file.lastModified(),
            quality = OtgImageQuality.FULL_ORIGINAL
        )
        val cached = File(File(appCtx.cacheDir, ORIGINAL_CACHE_DIR), "${req.cacheKey}.jpg")
        return cached.exists() && cached.length() == file.length()
    }

    /**
     * Copies the full original JPG once over the single-stream OTG queue into a local LRU cache
     * with strict byte-count and JPEG SOI/EOI verification.
     * NEVER falls back to unguarded direct SD-card reads so OTG single-concurrency is 100% preserved.
     */
    suspend fun ensureOriginalCached(
        context: Context,
        photo: SdPhoto,
        onProgress: (percent: Int) -> Unit = {}
    ): OriginalLoadResult = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val req = OtgThumbRequest(photo, OtgImageQuality.FULL_ORIGINAL)
        val targetFile = originalCacheFile(appCtx, req.cacheKey)

        fun isValidCached(f: File): Boolean {
            if (OtgIoEngine.isValidJpegFile(f, photo.sizeBytes)) return true
            if (f.exists()) runCatching { f.delete() }
            return false
        }

        if (isValidCached(targetFile)) {
            targetFile.setLastModified(System.currentTimeMillis())
            withContext(Dispatchers.Main) { onProgress(100) }
            return@withContext OriginalLoadResult.Success(targetFile)
        }

        var lastError: String? = null
        val copiedFile = withOriginalPriorityOtg {
            currentCoroutineContext().ensureActive()
            if (isValidCached(targetFile)) {
                targetFile.setLastModified(System.currentTimeMillis())
                return@withOriginalPriorityOtg targetFile
            }
            val ctx = currentCoroutineContext()
            val retryDelays = OtgIoEngine.ORIGINAL_RETRY_DELAYS_MS
            for (attempt in 0..retryDelays.size) {
                ctx.ensureActive()
                try {
                    val result = copyOriginalToCacheLocked(
                        context = appCtx,
                        uri = req.uri,
                        expectedBytes = photo.sizeBytes,
                        targetFile = targetFile,
                        checkActive = { ctx.ensureActive() },
                        onProgress = { pct -> onProgress(pct) }
                    )
                    when (result) {
                        is OtgCopyResult.Success -> {
                            if (OtgIoEngine.isValidJpegFile(targetFile, photo.sizeBytes)) {
                                return@withOriginalPriorityOtg targetFile
                            }
                            runCatching { targetFile.delete() }
                            lastError = AppStrings.get(R.string.io_err_original_verify, "原图校验未通过，请重试")
                        }
                        is OtgCopyResult.Truncated -> {
                            lastError = AppStrings.get(R.string.io_err_read_interrupted, "读取中断 (%1\$d%%)", (result.actualBytes * 100 / result.expectedBytes.coerceAtLeast(1L)).toInt())
                            OtgDiagnostics.log("ORIG", "${photo.name} try#$attempt TRUNC ${result.actualBytes}/${result.expectedBytes} | ${OtgDiagnostics.probeUriHealth(appCtx, req.uri)}")
                            emitFileAnomaly(req.uri, photo.name, "TRUNC")
                        }
                        is OtgCopyResult.CorruptJpeg -> {
                            lastError = result.detail
                            OtgDiagnostics.log("ORIG", "${photo.name} try#$attempt CORRUPT ${result.detail} | ${OtgDiagnostics.probeUriHealth(appCtx, req.uri)}")
                            emitFileAnomaly(req.uri, photo.name, "CORRUPT")
                        }
                        OtgCopyResult.Empty -> {
                            lastError = AppStrings.get(R.string.io_err_empty_stream, "无法打开文件流")
                            OtgDiagnostics.log("ORIG", "${photo.name} try#$attempt EMPTY | ${OtgDiagnostics.probeUriHealth(appCtx, req.uri)}")
                            emitFileAnomaly(req.uri, photo.name, "EMPTY")
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    lastError = t.message?.take(60) ?: t.javaClass.simpleName
                    OtgDiagnostics.log("ORIG", "${photo.name} try#$attempt ERR ${t.javaClass.simpleName}: ${t.message} | ${OtgDiagnostics.probeUriHealth(appCtx, req.uri)}")
                    emitFileAnomaly(req.uri, photo.name, "ERR")
                }
                if (attempt < retryDelays.size) {
                    delay(retryDelays[attempt])
                }
            }
            null
        }

        if (copiedFile != null) {
            return@withContext OriginalLoadResult.Success(copiedFile)
        }

        OriginalLoadResult.Failed(lastError ?: AppStrings.get(R.string.io_err_retry, "原图读取中断，点击重试"))
    }

    /**
     * Decodes a crisp ~3000px base bitmap from a locally cached original JPG using fast
     * libjpeg-turbo power-of-2 IDCT subsampling (no 96MB 24MP allocation or GC pause).
     */
    fun decodeFastBaseBitmap(file: File): Bitmap? {
        if (!OtgIoEngine.isValidJpegFile(file)) return null
        val orientationDegrees = runCatching {
            ExifInterface(file.absolutePath).rotationDegrees
        }.getOrDefault(0)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = calculateInSampleSizeStatic(bounds.outWidth, bounds.outHeight, MAX_ORIGINAL_BASE_DIM)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
        return rotateOnlyIfNeeded(bmp, orientationDegrees)
    }

    fun evictPhotoCache(context: Context, photo: SdPhoto) {
        val appCtx = context.applicationContext
        val cacheKey = OtgThumbRequest(photo, OtgImageQuality.GRID_THUMB).cacheKey
        metadataCache.remove(cacheKey)
        listOf(GRID_CACHE_DIR, PREVIEW_CACHE_DIR, ORIGINAL_CACHE_DIR).forEach { dirName ->
            val file = File(File(appCtx.cacheDir, dirName), "$cacheKey.jpg")
            runCatching { if (file.exists()) file.delete() }
        }
        val memCache = cachedImageLoader?.memoryCache
        if (memCache != null) {
            OtgImageQuality.entries.forEach { q ->
                runCatching {
                    memCache.remove(coil.memory.MemoryCache.Key("otg_${q.name.lowercase()}_$cacheKey"))
                }
            }
        }
    }

    suspend fun calculateCacheSizeBytes(context: Context): Long = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        var total = 0L
        listOf(GRID_CACHE_DIR, PREVIEW_CACHE_DIR, ORIGINAL_CACHE_DIR, LEGACY_CACHE_DIR).forEach { dirName ->
            val dir = File(appCtx.cacheDir, dirName)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    if (f.isFile) total += f.length().coerceAtLeast(0L)
                }
            }
        }
        total
    }

    suspend fun clearAllCaches(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        listOf(GRID_CACHE_DIR, PREVIEW_CACHE_DIR, ORIGINAL_CACHE_DIR, LEGACY_CACHE_DIR).forEach { dirName ->
            val dir = File(appCtx.cacheDir, dirName)
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { f ->
                    runCatching { f.delete() }
                }
            }
        }
        metadataCache.evictAll()
        runCatching { cachedImageLoader?.memoryCache?.clear() }
    }

    private fun originalCacheFile(context: Context, cacheKey: String): File {
        val dir = File(context.cacheDir, ORIGINAL_CACHE_DIR).apply { mkdirs() }
        return File(dir, "$cacheKey.jpg")
    }

    internal fun openStreamStatic(context: Context, uri: Uri, strictVerify: Boolean = false): InputStream? {
        return when {
            UsbDirectDriveManager.isDirectUri(uri) -> UsbDirectDriveManager.openInputStream(uri, strictVerify = strictVerify)
            uri.scheme == "file" -> {
                val path = uri.path ?: return null
                val f = File(path)
                if (!f.exists() || !f.canRead()) return null
                FileInputStream(f)
            }
            else -> {
                val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
                if (pfd != null) {
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd)
                } else {
                    context.contentResolver.openInputStream(uri)
                }
            }
        }
    }

    private fun copyOriginalToCacheLocked(
        context: Context,
        uri: Uri,
        targetFile: File,
        expectedBytes: Long = 0L,
        checkActive: () -> Unit = {},
        onProgress: (percent: Int) -> Unit = {}
    ): OtgCopyResult {
        val stream = openStreamStatic(context, uri, strictVerify = true) ?: return OtgCopyResult.Empty
        val bufSize = if (UsbDirectDriveManager.isDirectUri(uri)) {
            UsbBotBlockDevice.OPTIMAL_SCSI_READ_BYTES
        } else {
            OtgIoEngine.STREAM_BUFFER_BYTES
        }
        val result = stream.use { input ->
            OtgIoEngine.copyStreamToFileAtomic(
                input = input,
                targetFile = targetFile,
                expectedBytes = expectedBytes,
                verifyJpeg = true,
                bufferSize = bufSize,
                checkActive = checkActive,
                onProgress = onProgress
            )
        }
        if (result is OtgCopyResult.Success) {
            targetFile.parentFile?.let { trimCacheDir(it, MAX_ORIGINAL_CACHE_BYTES) }
        }
        return result
    }

    private fun calculateInSampleSizeStatic(width: Int, height: Int, targetMaxDim: Int): Int {
        var inSampleSize = 1
        val maxDim = max(width, height)
        while (maxDim / (inSampleSize * 2) >= targetMaxDim) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun rotateOnlyIfNeeded(src: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return src
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        if (rotated !== src) {
            src.recycle()
        }
        return rotated
    }

    private suspend fun <T> withPriorityOtg(isHighPriority: Boolean, block: suspend () -> T): T {
        if (isHighPriority) {
            return withHighPriorityOtg(block)
        }
        // Yield to full-screen preview, original loading, scan, delete, or export before entering OTG queue
        while (urgentWaiters.get() > 0 || originalWaiters.get() > 0) {
            currentCoroutineContext().ensureActive()
            delay(50L)
        }
        return otgSemaphore.withPermit {
            currentCoroutineContext().ensureActive()
            block()
        }
    }

    private fun scheduleLegacyCleanupOnce(context: Context) {
        if (!cleanupStarted.compareAndSet(false, true)) return
        Thread {
            runCatching {
                val legacy = File(context.cacheDir, LEGACY_CACHE_DIR)
                if (legacy.exists()) {
                    legacy.deleteRecursively()
                }
                val legacyOrig = File(context.cacheDir, LEGACY_ORIG_CACHE_DIR)
                if (legacyOrig.exists()) {
                    legacyOrig.deleteRecursively()
                }
                val legacyOrig2 = File(context.cacheDir, LEGACY_ORIG_CACHE_DIR_V2)
                if (legacyOrig2.exists()) {
                    legacyOrig2.deleteRecursively()
                }
                val legacyOrig3 = File(context.cacheDir, LEGACY_ORIG_CACHE_DIR_V3)
                if (legacyOrig3.exists()) {
                    legacyOrig3.deleteRecursively()
                }
                trimCacheDir(File(context.cacheDir, GRID_CACHE_DIR), MAX_GRID_CACHE_BYTES)
                trimCacheDir(File(context.cacheDir, PREVIEW_CACHE_DIR), MAX_PREVIEW_CACHE_BYTES)
                trimCacheDir(File(context.cacheDir, ORIGINAL_CACHE_DIR), MAX_ORIGINAL_CACHE_BYTES)
            }
        }.apply {
            isDaemon = true
            start()
        }
    }

    private fun trimCacheDir(dir: File, maxBytes: Long) {
        if (!dir.exists() || !dir.isDirectory) return
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        val sortedOldestFirst = files.sortedBy { it.lastModified() }
        val target = (maxBytes * 0.75).toLong()
        for (f in sortedOldestFirst) {
            if (total <= target) break
            val len = f.length()
            if (f.delete()) {
                total -= len
            }
        }
    }

    private class OtgThumbKeyer : Keyer<OtgThumbRequest> {
        override fun key(data: OtgThumbRequest, options: Options): String {
            return "otg_${data.quality.name.lowercase()}_${data.cacheKey}"
        }
    }

    private class RafReader(private val raf: RandomAccessFile) : RandomAccessReader {
        override val length: Long = raf.length()
        override fun readAt(offset: Long, buffer: ByteArray, destOffset: Int, count: Int): Int {
            if (offset < 0L || offset >= length) return -1
            raf.seek(offset)
            var total = 0
            while (total < count) {
                val n = raf.read(buffer, destOffset + total, count - total)
                if (n <= 0) break
                total += n
            }
            return total
        }
        override fun close() = raf.close()
    }

    private class ChannelReader(
        private val closeable: AutoCloseable,
        private val channel: FileChannel
    ) : RandomAccessReader {
        override val length: Long = runCatching { channel.size() }.getOrDefault(-1L)
        override fun readAt(offset: Long, buffer: ByteArray, destOffset: Int, count: Int): Int {
            if (offset < 0L || (length > 0L && offset >= length)) return -1
            val bb = ByteBuffer.wrap(buffer, destOffset, count)
            var pos = offset
            var total = 0
            while (total < count) {
                val n = channel.read(bb, pos)
                if (n <= 0) break
                pos += n
                total += n
            }
            return total
        }
        override fun close() = closeable.close()
    }

    private class OtgThumbFetcher(
        private val context: Context,
        private val data: OtgThumbRequest
    ) : Fetcher {

        class Factory(private val context: Context) : Fetcher.Factory<OtgThumbRequest> {
            override fun create(data: OtgThumbRequest, options: Options, imageLoader: ImageLoader): Fetcher {
                return OtgThumbFetcher(context, data)
            }
        }

        private fun cacheFileFor(quality: OtgImageQuality): File? {
            return when (quality) {
                OtgImageQuality.GRID_THUMB -> {
                    val dir = File(context.cacheDir, GRID_CACHE_DIR).apply { mkdirs() }
                    File(dir, "${data.cacheKey}.jpg")
                }
                OtgImageQuality.FULL_PREVIEW -> {
                    val dir = File(context.cacheDir, PREVIEW_CACHE_DIR).apply { mkdirs() }
                    File(dir, "${data.cacheKey}.jpg")
                }
                OtgImageQuality.FULL_ORIGINAL -> null
            }
        }

        override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
            val cacheFile = cacheFileFor(data.quality)

            // 1. Fast path: hit local disk cache without touching OTG
            if (cacheFile != null && OtgIoEngine.isValidJpegFile(cacheFile)) {
                val cachedBitmap = BitmapFactory.decodeFile(cacheFile.absolutePath)
                if (cachedBitmap != null) {
                    return@withContext DrawableResult(
                        drawable = BitmapDrawable(context.resources, cachedBitmap),
                        isSampled = data.quality != OtgImageQuality.FULL_ORIGINAL,
                        dataSource = DataSource.DISK
                    )
                } else {
                    runCatching { cacheFile.delete() }
                }
            } else if (cacheFile != null && cacheFile.exists()) {
                runCatching { cacheFile.delete() }
            }

            // 2. Fast local fallback: if the verified original JPG is already cached on phone,
            // decode locally with ZERO OTG I/O!
            val origCache = originalCacheFile(context, data.cacheKey)
            if (OtgIoEngine.isValidJpegFile(origCache, data.sizeBytes)) {
                val bmp = when (data.quality) {
                    OtgImageQuality.GRID_THUMB -> decodeSampledFromLocalFile(origCache, MAX_GRID_DIM)
                    OtgImageQuality.FULL_PREVIEW -> decodeSampledFromLocalFile(origCache, MAX_PREVIEW_DIM)
                    OtgImageQuality.FULL_ORIGINAL -> decodeFastBaseBitmap(origCache)
                }
                if (bmp != null) {
                    origCache.setLastModified(System.currentTimeMillis())
                    if (cacheFile != null) {
                        val jpegQuality = if (data.quality == OtgImageQuality.FULL_PREVIEW) 90 else 86
                        saveToDiskCache(bmp, cacheFile, jpegQuality)
                    }
                    return@withContext DrawableResult(
                        drawable = BitmapDrawable(context.resources, bmp),
                        isSampled = data.quality != OtgImageQuality.FULL_ORIGINAL,
                        dataSource = DataSource.DISK
                    )
                }
            }

            // 3. Queued OTG read with strict Semaphore(1) + priority preemption + exponential backoff retry
            val isHighPriority = data.quality != OtgImageQuality.GRID_THUMB
            val retryDelays = if (data.quality == OtgImageQuality.FULL_ORIGINAL) {
                OtgIoEngine.ORIGINAL_RETRY_DELAYS_MS
            } else {
                OtgIoEngine.THUMB_RETRY_DELAYS_MS
            }
            withPriorityOtg(isHighPriority) {
                val ctx = currentCoroutineContext()
                ctx.ensureActive()

                if (cacheFile != null && OtgIoEngine.isValidJpegFile(cacheFile)) {
                    val cachedBitmap = BitmapFactory.decodeFile(cacheFile.absolutePath)
                    if (cachedBitmap != null) {
                        return@withPriorityOtg DrawableResult(
                            drawable = BitmapDrawable(context.resources, cachedBitmap),
                            isSampled = data.quality != OtgImageQuality.FULL_ORIGINAL,
                            dataSource = DataSource.DISK
                        )
                    }
                }

                var decoded: Bitmap? = null
                for (attempt in 0..retryDelays.size) {
                    ctx.ensureActive()
                    try {
                        decoded = when (data.quality) {
                            OtgImageQuality.GRID_THUMB -> loadMpfOrSampled(data.uri, MAX_GRID_DIM) { ctx.ensureActive() }
                            OtgImageQuality.FULL_PREVIEW -> loadMpfOrSampled(data.uri, MAX_PREVIEW_DIM) { ctx.ensureActive() }
                            OtgImageQuality.FULL_ORIGINAL -> loadFullOriginalLocked(data.uri, data.cacheKey) { ctx.ensureActive() }
                        }
                        if (decoded != null) break
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        OtgDiagnostics.log(data.quality.name, "${data.name} try#$attempt ERR ${t.javaClass.simpleName}: ${t.message} | ${OtgDiagnostics.probeUriHealth(context, data.uri)}")
                        if (data.quality == OtgImageQuality.FULL_ORIGINAL) {
                            emitFileAnomaly(data.uri, data.name, "ERR")
                        }
                    }
                    if (attempt < retryDelays.size) {
                        delay(retryDelays[attempt])
                    }
                }

                val bitmap = decoded ?: return@withPriorityOtg null
                if (cacheFile != null) {
                    val jpegQuality = if (data.quality == OtgImageQuality.FULL_PREVIEW) 90 else 86
                    saveToDiskCache(bitmap, cacheFile, jpegQuality)
                }

                DrawableResult(
                    drawable = BitmapDrawable(context.resources, bitmap),
                    isSampled = data.quality != OtgImageQuality.FULL_ORIGINAL,
                    dataSource = DataSource.DISK
                )
            }
        }

        private fun loadMpfOrSampled(
            uri: Uri,
            targetMaxDim: Int,
            checkActive: () -> Unit
        ): Bitmap? {
            var orientationDegrees = 0

            // Step 1: Single-read 128KB sequential header prefetch + single-read Sony/CIPA MPF HD preview (~250KB)
            val mpfBitmap = runCatching {
                OtgThumbnailLoader.openRandomAccessStatic(context, uri)?.use { reader ->
                    checkActive()
                    val meta = OtgIoEngine.parseHeaderWithPrefetch(reader)
                    meta.photoMetadata?.let { metadataCache.put(data.cacheKey, it) }
                    orientationDegrees = meta.orientationDegrees
                    val mpf = meta.mpfPreview ?: return@use null
                    checkActive()

                    val bytes = ByteArray(mpf.size)
                    val read = reader.readAt(mpf.offset, bytes, 0, mpf.size)
                    // Require complete, valid JPEG framing for the embedded MPF preview
                    if (read != mpf.size ||
                        read < 1024 ||
                        !OtgIoEngine.hasJpegSoi(bytes, read) ||
                        !OtgIoEngine.hasJpegEoi(bytes, read)
                    ) {
                        return@use null
                    }

                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, read, bounds)
                    if (max(bounds.outWidth, bounds.outHeight) < 400) {
                        return@use null
                    }

                    val mpfOwnOrient = runCatching {
                        ExifInterface(ByteArrayInputStream(bytes, 0, read)).rotationDegrees
                    }.getOrDefault(0)
                    val finalDegrees = if (mpfOwnOrient != 0) mpfOwnOrient else orientationDegrees

                    val sampleSize = calculateInSampleSizeStatic(bounds.outWidth, bounds.outHeight, targetMaxDim)
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = if (targetMaxDim <= MAX_GRID_DIM) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                    }
                    val bmp = BitmapFactory.decodeByteArray(bytes, 0, read, opts) ?: return@use null
                    rotateAndConstrain(bmp, finalDegrees, targetMaxDim)
                }
            }.getOrNull()

            if (mpfBitmap != null) {
                return mpfBitmap
            }

            checkActive()

            // Step 2: Non-MPF JPG fallback (Canon/Nikon/Fujifilm/edited JPG):
            // Stream ONCE into local original cache with full integrity verification, then decode locally.
            // Cuts OTG stream opens from 3x down to 1x AND warms the original cache for instant zoom!
            val origCache = originalCacheFile(context, data.cacheKey)
            val cachedOk = OtgIoEngine.isValidJpegFile(origCache, data.sizeBytes) || (
                copyOriginalToCacheLocked(
                    context = context,
                    uri = uri,
                    targetFile = origCache,
                    expectedBytes = data.sizeBytes,
                    checkActive = checkActive
                ) is OtgCopyResult.Success && OtgIoEngine.isValidJpegFile(origCache, data.sizeBytes)
            )
            if (cachedOk) {
                val localDecoded = decodeSampledFromLocalFile(origCache, targetMaxDim, orientationDegrees)
                if (localDecoded != null) {
                    return localDecoded
                }
            }

            return null
        }

        private fun loadFullOriginalLocked(
            uri: Uri,
            cacheKey: String,
            checkActive: () -> Unit
        ): Bitmap? {
            val origCache = originalCacheFile(context, cacheKey)
            if (!OtgIoEngine.isValidJpegFile(origCache, data.sizeBytes)) {
                val res = copyOriginalToCacheLocked(
                    context = context,
                    uri = uri,
                    targetFile = origCache,
                    expectedBytes = data.sizeBytes,
                    checkActive = checkActive
                )
                if (res !is OtgCopyResult.Success) return null
            }
            return decodeFastBaseBitmap(origCache)
        }

        private fun decodeSampledFromLocalFile(
            file: File,
            targetMaxDim: Int,
            knownOrientation: Int = 0
        ): Bitmap? {
            if (!file.exists() || file.length() <= 0L) return null
            val orientationDegrees = if (knownOrientation != 0) {
                knownOrientation
            } else {
                runCatching { ExifInterface(file.absolutePath).rotationDegrees }.getOrDefault(0)
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val sampleSize = calculateInSampleSizeStatic(bounds.outWidth, bounds.outHeight, targetMaxDim)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = if (targetMaxDim <= MAX_GRID_DIM) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
            }

            val sampled = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
            return rotateAndConstrain(sampled, orientationDegrees, targetMaxDim)
        }

        private fun rotateAndConstrain(src: Bitmap, degrees: Int, targetMaxDim: Int): Bitmap {
            val w = src.width
            val h = src.height
            val maxDim = max(w, h)
            val scale = if (maxDim > targetMaxDim) targetMaxDim.toFloat() / maxDim else 1f
            if (degrees == 0 && scale >= 1f) return src

            val matrix = Matrix()
            if (scale < 1f) matrix.postScale(scale, scale)
            if (degrees != 0) matrix.postRotate(degrees.toFloat())

            val transformed = Bitmap.createBitmap(src, 0, 0, w, h, matrix, true)
            if (transformed !== src) {
                src.recycle()
            }
            return transformed
        }

        private fun saveToDiskCache(bitmap: Bitmap, cacheFile: File, quality: Int) {
            val tmpFile = File(cacheFile.parentFile, "${cacheFile.name}.${System.nanoTime()}.tmp")
            runCatching {
                FileOutputStream(tmpFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    out.flush()
                }
                if (OtgIoEngine.isValidJpegFile(tmpFile)) {
                    if (cacheFile.exists()) cacheFile.delete()
                    if (!tmpFile.renameTo(cacheFile)) {
                        tmpFile.copyTo(cacheFile, overwrite = true)
                        tmpFile.delete()
                    }
                } else {
                    tmpFile.delete()
                }
            }.onFailure {
                runCatching { tmpFile.delete() }
            }
        }
    }
}
