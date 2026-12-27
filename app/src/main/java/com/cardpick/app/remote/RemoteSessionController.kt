package com.cardpick.app.remote

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Thread-safe, strictly serialized controller implementing [RemoteCameraClient] on top of
 * [SonyRemoteProtocol] and [PtpTransport].
 *
 * Guarantees:
 * - Every PTP transaction is guarded by a single [Mutex] so concurrent callers never re-enter
 *   the underlying transport.
 * - Priority operations ([listContents], [fetchThumbnail], [downloadFile], [triggerShutter])
 *   automatically suspend Live View polling and restore it on completion or failure without
 *   overriding an explicit caller pause set via [setLiveViewPaused].
 * - [triggerShutter] always attempts to release `S2` and then `S1` in a `NonCancellable`
 *   `finally` block even when pressing fails or the caller coroutine is cancelled.
 * - [close] is idempotent, attempts a best-effort `0x1003 CloseSession`, and always closes the
 *   underlying [transport].
 */
class RemoteSessionController(
    private val transport: PtpTransport,
    private val device: RemoteCameraDevice? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val sessionId: Int = 1,
    private val downloadChunkSizeBytes: Int = SonyPtpCodes.DEFAULT_DOWNLOAD_CHUNK_BYTES,
    private val liveViewMaxBusyRetries: Int = 3,
    private val liveViewBusyBackoffMs: Long = 16L,
    private val shutterFocusDelayMs: Long = 250L,
    private val shutterHoldDurationMs: Long = 120L,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val delayFn: suspend (Long) -> Unit = { ms -> delay(ms) },
    private val logger: (String) -> Unit = {},
) : RemoteCameraClient {
    private val protocol = SonyRemoteProtocol(transport, logger = logger)
    private val transportMutex = Mutex()
    private val explicitlyPaused = AtomicBoolean(false)
    private val autoPauseDepth = AtomicInteger(0)
    private val sessionOpened = AtomicBoolean(false)
    private val isClosed = AtomicBoolean(false)

    private val _sessionState = MutableStateFlow<RemoteSessionState>(RemoteSessionState.Idle)
    override val sessionState: StateFlow<RemoteSessionState> = _sessionState.asStateFlow()

    /** `true` when Live View is paused either explicitly or by an active priority transaction. */
    val isLiveViewPaused: Boolean
        get() = explicitlyPaused.get() || autoPauseDepth.get() > 0

    override suspend fun connect(): RemoteSessionState.Ready {
        ensureNotClosed()
        return transportMutex.withLock {
            ensureNotClosed()
            _sessionState.value = RemoteSessionState.Connecting(
                device = device,
                stage = "正在建立 Mode 2 会话…",
            )
            try {
                val result = withContext(ioDispatcher) {
                    protocol.openMode2Session(
                        sessionId = sessionId,
                        onSessionOpened = { sessionOpened.set(true) },
                    )
                }
                val ready = RemoteSessionState.Ready(
                    device = device,
                    modelName = result.modelName,
                    firmwareVersion = result.firmwareVersion,
                    contentsTransferSupported = result.contentsTransferSupported,
                )
                _sessionState.value = ready
                ready
            } catch (e: Throwable) {
                val mapped = e as? RemoteException
                    ?: RemoteException(
                        kind = RemoteErrorKind.UNKNOWN,
                        message = e.message ?: "Mode 2 握手失败",
                        cause = e,
                    )
                _sessionState.value = RemoteSessionState.Error(
                    kind = mapped.kind,
                    codeHex = mapped.codeHex,
                    message = mapped.message,
                    recoverable = mapped.kind != RemoteErrorKind.DEVICE_DISCONNECTED,
                )
                logger("[CTRL] connect failed kind=${mapped.kind} code=${mapped.codeHex ?: "none"} msg=${mapped.message}")
                throw e
            }
        }
    }

    override suspend fun fetchLiveViewFrame(): RemoteLiveViewFrame? {
        if (isClosed.get() || isLiveViewPaused) return null
        val maxAttempts = liveViewMaxBusyRetries.coerceAtLeast(0) + 1
        for (attempt in 0 until maxAttempts) {
            if (isClosed.get() || isLiveViewPaused) return null
            val frame = try {
                transportMutex.withLock {
                    if (isClosed.get() || isLiveViewPaused) return null
                    withContext(ioDispatcher) {
                        protocol.getLiveViewFrame(clockMs = clockMs)
                    }
                }
            } catch (e: RemoteException) {
                if (e.kind == RemoteErrorKind.DEVICE_BUSY) {
                    if (attempt + 1 < maxAttempts) {
                        delayFn(liveViewBusyBackoffMs)
                        continue
                    }
                    return null
                }
                throw e
            }
            if (frame != null) {
                return frame
            }
            if (attempt + 1 < maxAttempts) {
                delayFn(liveViewBusyBackoffMs)
            }
        }
        return null
    }

    override fun setLiveViewPaused(paused: Boolean) {
        explicitlyPaused.set(paused)
    }

    override suspend fun triggerShutter() {
        ensureNotClosed()
        withAutoPausedLiveView {
            transportMutex.withLock {
                ensureNotClosed()
                var primaryError: Throwable? = null
                var releaseError: Throwable? = null
                try {
                    logger("[CTRL] shutter start (focus=${shutterFocusDelayMs}ms hold=${shutterHoldDurationMs}ms)")
                    withContext(ioDispatcher) {
                        protocol.setControlProperty(SonyPtpCodes.PROP_SHUTTER_S1, SonyPtpCodes.SHUTTER_DOWN)
                    }
                    if (shutterFocusDelayMs > 0L) {
                        delayFn(shutterFocusDelayMs)
                    }
                    withContext(ioDispatcher) {
                        protocol.setControlProperty(SonyPtpCodes.PROP_SHUTTER_S2, SonyPtpCodes.SHUTTER_DOWN)
                    }
                    delayFn(shutterHoldDurationMs)
                } catch (e: Throwable) {
                    primaryError = e
                    logger("[CTRL] shutter press error: ${e.message ?: e::class.java.simpleName}")
                } finally {
                    withContext(NonCancellable + ioDispatcher) {
                        try {
                            protocol.setControlProperty(SonyPtpCodes.PROP_SHUTTER_S2, SonyPtpCodes.SHUTTER_UP)
                        } catch (e: Throwable) {
                            releaseError = e
                        }
                        try {
                            protocol.setControlProperty(SonyPtpCodes.PROP_SHUTTER_S1, SonyPtpCodes.SHUTTER_UP)
                        } catch (e: Throwable) {
                            if (releaseError == null) {
                                releaseError = e
                            } else {
                                releaseError?.addSuppressed(e)
                            }
                        }
                    }
                }
                if (primaryError != null) {
                    if (releaseError != null) {
                        primaryError.addSuppressed(releaseError)
                    }
                    throw primaryError
                }
                if (releaseError != null) {
                    logger("[CTRL] shutter release error: ${releaseError?.message ?: releaseError?.javaClass?.simpleName}")
                    throw releaseError
                }
                logger("[CTRL] shutter done (S2/S1 released)")
            }
        }
    }

    override suspend fun listContents(): List<RemoteContentItem> {
        ensureNotClosed()
        return withAutoPausedLiveView {
            transportMutex.withLock {
                ensureNotClosed()
                withContext(ioDispatcher) {
                    protocol.listContents(slot = SonyPtpCodes.RT_SLOT_1, useLocal = true)
                }
            }
        }
    }

    override suspend fun fetchThumbnail(
        item: RemoteContentItem,
        file: RemoteFileEntry,
        useLargePreview: Boolean,
    ): ByteArray? {
        ensureNotClosed()
        val which = if (useLargePreview) {
            SonyPtpCodes.RT_PREVIEW_LARGE
        } else {
            SonyPtpCodes.RT_PREVIEW_THUMBNAIL
        }
        return withAutoPausedLiveView {
            transportMutex.withLock {
                ensureNotClosed()
                withContext(ioDispatcher) {
                    protocol.getPreview(
                        contentId = item.contentId,
                        fileId = file.fileId,
                        which = which,
                    )
                }
            }
        }
    }

    override suspend fun downloadFile(
        item: RemoteContentItem,
        file: RemoteFileEntry,
        onProgress: (bytesDownloaded: Long, totalBytes: Long) -> Unit,
        onChunk: (buffer: ByteArray, offset: Int, length: Int) -> Unit,
    ) {
        ensureNotClosed()
        withAutoPausedLiveView {
            transportMutex.withLock {
                ensureNotClosed()
                withContext(ioDispatcher) {
                    protocol.downloadFile(
                        item = item,
                        file = file,
                        chunkSizeBytes = downloadChunkSizeBytes,
                        onProgress = onProgress,
                        onChunk = onChunk,
                    )
                }
            }
        }
    }

    /**
     * Suspending disconnect helper that waits for the transport mutex before sending
     * `0x1003 CloseSession` and closing the transport.
     */
    suspend fun disconnect() {
        if (!isClosed.compareAndSet(false, true)) return
        logger("[CTRL] disconnect()")
        _sessionState.value = RemoteSessionState.Idle
        transportMutex.withLock {
            withContext(NonCancellable + ioDispatcher) {
                try {
                    if (sessionOpened.getAndSet(false)) {
                        protocol.closeSessionBestEffort()
                    }
                } finally {
                    closeTransportSafely()
                }
            }
        }
    }

    /**
     * Idempotent close: sends best-effort `0x1003 CloseSession` when the mutex can be acquired
     * immediately, then always closes [transport]. If a transfer is currently blocked inside the
     * mutex, closes [transport] directly so the blocked USB call aborts without deadlocking.
     */
    override fun close() {
        if (!isClosed.compareAndSet(false, true)) return
        logger("[CTRL] close()")
        _sessionState.value = RemoteSessionState.Idle
        if (transportMutex.tryLock()) {
            try {
                if (sessionOpened.getAndSet(false)) {
                    protocol.closeSessionBestEffort()
                }
            } finally {
                try {
                    closeTransportSafely()
                } finally {
                    transportMutex.unlock()
                }
            }
        } else {
            sessionOpened.set(false)
            closeTransportSafely()
        }
    }

    private fun closeTransportSafely() {
        try {
            transport.close()
        } catch (_: Throwable) {
            // Best-effort cleanup.
        }
    }

    private suspend inline fun <T> withAutoPausedLiveView(block: () -> T): T {
        autoPauseDepth.incrementAndGet()
        try {
            return block()
        } finally {
            autoPauseDepth.decrementAndGet()
        }
    }

    private fun ensureNotClosed() {
        if (isClosed.get()) {
            throw RemoteException(
                kind = RemoteErrorKind.SESSION_CLOSED,
                message = "会话已关闭，请重新连接相机。",
            )
        }
    }
}
