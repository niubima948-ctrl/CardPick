package com.cardpick.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * 3-channel strictly read-only loader and in-memory cache for `SD:/ZVC/LOOK_LOG.TSV`
 * (`a7c_look_log_v1`).
 *
 * Channels supported (case-insensitive path matching):
 * 1. USB Direct (`UsbDirectDriveManager` active session -> `UsbFileSystem`, guarded by `ioMutex`)
 * 2. Direct filesystem (`File` root directory)
 * 3. SAF (`DocumentFile` tree URI)
 *
 * Caching strategy:
 * - Keyed by `volumeKey`, validated against `(fileSize, fileModifiedMillis)`.
 * - Shared across photo filtering, full-screen watermark/EXIF display, and `A7cPluginRepository`.
 * - Strictly read-only: never writes to the SD card or touches `DCIM/`.
 */
object A7cLookLogStore {

    private const val ZVC_DIR_NAME = "ZVC"
    private const val LOG_FILE_NAME = "LOOK_LOG.TSV"

    private val cacheByVolume = ConcurrentHashMap<String, A7cLookLogSnapshot>()

    @Volatile
    private var lastLoadedVolumeKey: String? = null

    fun getCachedSnapshot(volumeKey: String? = lastLoadedVolumeKey): A7cLookLogSnapshot? {
        val key = volumeKey ?: return null
        return cacheByVolume[key]
    }

    fun invalidate(volumeKey: String? = null) {
        if (volumeKey == null) {
            cacheByVolume.clear()
            lastLoadedVolumeKey = null
        } else {
            cacheByVolume.remove(volumeKey)
            if (lastLoadedVolumeKey == volumeKey) {
                lastLoadedVolumeKey = null
            }
        }
    }

    /**
     * Loads `SD:/ZVC/LOOK_LOG.TSV` from whichever storage channel is active.
     * Returns `null` on transient I/O errors or a closed/superseded USB session so callers
     * can preserve their existing UI snapshot instead of clearing it.
     */
    suspend fun loadForActiveCard(
        context: Context,
        cardRootDir: File? = null,
        safTreeUri: Uri? = null,
        forceRefresh: Boolean = false
    ): A7cLookLogSnapshot? = withContext(Dispatchers.IO) {
        // Channel 1: USB Direct (preferred when session is active)
        val usbSession = UsbDirectDriveManager.getActiveSession()
        if (usbSession != null) {
            val loaded = loadFromUsbDirect(usbSession, forceRefresh) ?: return@withContext null
            lastLoadedVolumeKey = loaded.volumeKey
            return@withContext loaded
        }

        // Channel 2: Direct filesystem root
        if (cardRootDir != null && cardRootDir.exists() && cardRootDir.isDirectory) {
            val loaded = loadFromJavaFile(cardRootDir, forceRefresh)
            lastLoadedVolumeKey = loaded.volumeKey
            return@withContext loaded
        }

        // Channel 3: SAF tree URI
        if (safTreeUri != null) {
            val loaded = loadFromSaf(context, safTreeUri, forceRefresh)
            lastLoadedVolumeKey = loaded.volumeKey
            return@withContext loaded
        }

        lastLoadedVolumeKey = null
        A7cLookLogSnapshot(
            volumeKey = "none",
            fileSize = 0L,
            fileModifiedMillis = 0L,
            entries = emptyList()
        )
    }

    private suspend fun loadFromUsbDirect(
        session: UsbDirectSession,
        forceRefresh: Boolean
    ): A7cLookLogSnapshot? = UsbDirectDriveManager.ioMutex.withLock {
        val volumeKey = "usbdirect:${session.volumeId}"
        if (session.blockDevice.isClosed || UsbDirectDriveManager.getActiveSession() !== session) {
            return@withLock null
        }
        val fs = session.fileSystem
        // Read directly from USB root -> ZVC/ -> LOOK_LOG.TSV (case-insensitive),
        // because session.nodesByRelPath only indexes DCIM/ media files.
        val rootEntries = runCatching { fs.listRoot() }.getOrElse {
            // Do not cache transient I/O errors or overwrite existing UI snapshot
            return@withLock null
        }
        val zvcNode = rootEntries.firstOrNull {
            it.isDirectory && it.name.equals(ZVC_DIR_NAME, ignoreCase = true)
        }
        val logNode = if (zvcNode != null) {
            val zvcEntries = runCatching { fs.listNodeChildren(zvcNode) }.getOrElse {
                return@withLock null
            }
            zvcEntries.firstOrNull { !it.isDirectory && it.name.equals(LOG_FILE_NAME, ignoreCase = true) }
        } else {
            null
        }
        if (logNode == null || logNode.sizeBytes <= 0L) {
            val empty = A7cLookLogSnapshot(volumeKey, 0L, 0L, emptyList())
            cacheByVolume[volumeKey] = empty
            return@withLock empty
        }

        if (!forceRefresh) {
            val cached = cacheByVolume[volumeKey]
            if (cached != null &&
                cached.fileSize == logNode.sizeBytes &&
                cached.fileModifiedMillis == logNode.lastModifiedMillis
            ) {
                return@withLock cached
            }
        }

        val text = runCatching {
            fs.openInputStream(logNode, strictVerify = false).use { input ->
                readBoundedUtf8(input, A7cLookLogParser.MAX_LOG_FILE_BYTES)
            }
        }.getOrElse {
            return@withLock null
        }

        val snapshot = A7cLookLogSnapshot(
            volumeKey = volumeKey,
            fileSize = logNode.sizeBytes,
            fileModifiedMillis = logNode.lastModifiedMillis,
            entries = A7cLookLogParser.parseTsv(text)
        )
        cacheByVolume[volumeKey] = snapshot
        snapshot
    }

    private fun loadFromJavaFile(
        rootDir: File,
        forceRefresh: Boolean
    ): A7cLookLogSnapshot {
        val canonical = runCatching { rootDir.canonicalPath }.getOrDefault(rootDir.absolutePath)
        val volumeKey = "file:$canonical"
        val zvcDir = rootDir.listFiles()?.firstOrNull {
            it.isDirectory && it.name.equals(ZVC_DIR_NAME, ignoreCase = true)
        }
        val logFile = zvcDir?.listFiles()?.firstOrNull {
            it.isFile && it.name.equals(LOG_FILE_NAME, ignoreCase = true)
        }
        if (logFile == null || !logFile.canRead() || logFile.length() <= 0L) {
            val empty = A7cLookLogSnapshot(volumeKey, 0L, 0L, emptyList())
            cacheByVolume[volumeKey] = empty
            return empty
        }

        val size = logFile.length()
        val mtime = logFile.lastModified()
        if (!forceRefresh) {
            val cached = cacheByVolume[volumeKey]
            if (cached != null && cached.fileSize == size && cached.fileModifiedMillis == mtime) {
                return cached
            }
        }

        val text = runCatching {
            logFile.inputStream().use { input ->
                readBoundedUtf8(input, A7cLookLogParser.MAX_LOG_FILE_BYTES)
            }
        }.getOrNull().orEmpty()

        val snapshot = A7cLookLogSnapshot(
            volumeKey = volumeKey,
            fileSize = size,
            fileModifiedMillis = mtime,
            entries = A7cLookLogParser.parseTsv(text)
        )
        cacheByVolume[volumeKey] = snapshot
        return snapshot
    }

    private fun loadFromSaf(
        context: Context,
        treeUri: Uri,
        forceRefresh: Boolean
    ): A7cLookLogSnapshot {
        val volumeKey = "saf:$treeUri"
        val rootDoc = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
        val zvcDoc = rootDoc?.listFiles()?.firstOrNull {
            it.isDirectory && it.name.equals(ZVC_DIR_NAME, ignoreCase = true)
        }
        val logDoc = zvcDoc?.listFiles()?.firstOrNull {
            it.isFile && it.name.equals(LOG_FILE_NAME, ignoreCase = true)
        }
        if (logDoc == null || !logDoc.canRead() || logDoc.length() <= 0L) {
            val empty = A7cLookLogSnapshot(volumeKey, 0L, 0L, emptyList())
            cacheByVolume[volumeKey] = empty
            return empty
        }

        val size = logDoc.length()
        val mtime = logDoc.lastModified()
        if (!forceRefresh) {
            val cached = cacheByVolume[volumeKey]
            if (cached != null && cached.fileSize == size && cached.fileModifiedMillis == mtime) {
                return cached
            }
        }

        val text = runCatching {
            context.contentResolver.openInputStream(logDoc.uri)?.use { input ->
                readBoundedUtf8(input, A7cLookLogParser.MAX_LOG_FILE_BYTES)
            }
        }.getOrNull().orEmpty()

        val snapshot = A7cLookLogSnapshot(
            volumeKey = volumeKey,
            fileSize = size,
            fileModifiedMillis = mtime,
            entries = A7cLookLogParser.parseTsv(text)
        )
        cacheByVolume[volumeKey] = snapshot
        return snapshot
    }

    private fun readBoundedUtf8(input: InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
        val buffer = ByteArray(8192)
        var remaining = maxBytes
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (read <= 0) break
            out.write(buffer, 0, read)
            remaining -= read
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }
}
