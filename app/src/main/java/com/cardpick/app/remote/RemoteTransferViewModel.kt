package com.cardpick.app.remote

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Factory creating a [RemoteCameraClient] for an explicitly authorized [RemoteCameraDevice].
 */
typealias RemoteCameraClientFactory = (RemoteCameraDevice) -> RemoteCameraClient

/**
 * Pure-Kotlin, thread-safe byte-budgeted LRU cache to avoid Android framework dependencies
 * in unit tests and prevent OOM while scrolling large thumbnail grids.
 */
internal class ByteArrayLruCache(val maxBytes: Int) {
    private val lock = Any()
    private val map = LinkedHashMap<String, ByteArray>(16, 0.75f, true)
    private var currentBytes: Int = 0

    fun get(key: String): ByteArray? = synchronized(lock) {
        map[key]
    }

    fun containsKey(key: String): Boolean = synchronized(lock) {
        map.containsKey(key)
    }

    fun put(key: String, bytes: ByteArray): Boolean = synchronized(lock) {
        if (maxBytes <= 0 || bytes.size > maxBytes) {
            return false
        }
        val previous = map.remove(key)
        if (previous != null) {
            currentBytes -= previous.size
        }
        map[key] = bytes
        currentBytes += bytes.size
        val iterator = map.entries.iterator()
        while (currentBytes > maxBytes && iterator.hasNext()) {
            val eldest = iterator.next()
            currentBytes -= eldest.value.size
            iterator.remove()
        }
        true
    }

    fun remove(key: String): ByteArray? = synchronized(lock) {
        val removed = map.remove(key)
        if (removed != null) {
            currentBytes -= removed.size
        }
        removed
    }

    fun clear() = synchronized(lock) {
        map.clear()
        currentBytes = 0
    }

    fun sizeBytes(): Int = synchronized(lock) { currentBytes }

    fun entryCount(): Int = synchronized(lock) { map.size }
}

/**
 * Structured error banner with optional raw hexadecimal PTP code and Chinese user guidance.
 */
data class RemoteErrorBanner(
    val kind: RemoteErrorKind,
    val title: String,
    val guidance: String,
    val codeHex: String? = null,
)

/**
 * Single-JPEG export progress/result state exposed to [RemoteTransferScreen].
 */
sealed interface RemoteExportUiState {
    data object Idle : RemoteExportUiState

    data class Exporting(
        val contentId: Long,
        val fileName: String,
        val bytesDownloaded: Long,
        val totalBytes: Long,
    ) : RemoteExportUiState

    data class Success(
        val contentId: Long,
        val fileName: String,
        val bytesWritten: Long,
        val relativePath: String,
    ) : RemoteExportUiState

    data class Failed(
        val contentId: Long,
        val fileName: String,
        val banner: RemoteErrorBanner,
    ) : RemoteExportUiState
}

/**
 * Immutable UI snapshot for [RemoteTransferScreen].
 */
data class RemoteTransferUiState(
    val detectedDevice: RemoteCameraDevice? = null,
    val sessionState: RemoteSessionState = RemoteSessionState.Idle,
    val liveViewFrame: RemoteLiveViewFrame? = null,
    val liveViewFps: Float = 0f,
    val isUserLiveViewPaused: Boolean = false,
    val isLiveViewPaused: Boolean = false,
    val isTriggeringShutter: Boolean = false,
    val statusMessage: String? = null,
    val errorBanner: RemoteErrorBanner? = null,
    val contents: List<RemoteContentItem> = emptyList(),
    val isLoadingContents: Boolean = false,
    val thumbnailCacheVersion: Int = 0,
    val noThumbnailContentIds: Set<Long> = emptySet(),
    val exportedContentIds: Set<Long> = emptySet(),
    val fullscreenPreviewItem: RemoteContentItem? = null,
    val isLoadingFullscreenPreview: Boolean = false,
    val previewCacheVersion: Int = 0,
    val exportState: RemoteExportUiState = RemoteExportUiState.Idle,
)

/**
 * Maps [RemoteErrorKind] and raw PTP hex codes to actionable user-facing Chinese guidance
 * for Sony Remote Transfer (Mode 2) / `NativeT.mod`.
 */
object RemoteErrorGuide {
    fun buildBanner(
        kind: RemoteErrorKind,
        codeHex: String? = null,
        rawMessage: String? = null,
    ): RemoteErrorBanner {
        val codeSuffix = codeHex?.takeIf { it.isNotBlank() }?.let { "（响应码 $it）" }.orEmpty()
        return when (kind) {
            RemoteErrorKind.MODE2_NOT_ENABLED -> RemoteErrorBanner(
                kind = kind,
                title = "未进入 Mode 2",
                guidance = "请先拔掉 USB 线 → 在相机上打开并关闭一次 MENU → 确认 Mods → Remote T (USB) 为 ON → 再重新连接。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.CATALOG_LIMIT_OR_BUSY -> RemoteErrorBanner(
                kind = kind,
                title = "SD 卡目录读取受限或卡忙",
                guidance = "SD 卡可能超过 NativeT.mod 的 2,048 文件上限（RAW+JPG 算 2 个文件），或存储卡正忙。请稍后刷新重试或减少卡内文件数量。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.DEVICE_BUSY -> RemoteErrorBanner(
                kind = kind,
                title = "相机忙",
                guidance = "相机当前正忙，正在短退避自动重试。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.NO_STORAGE_CARD -> RemoteErrorBanner(
                kind = kind,
                title = "未检测到 SD 卡",
                guidance = "未检测到 SD 卡或存储卡未挂载，请确认相机卡槽已插入可用存储卡后刷新。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.ITEM_INVALIDATED -> RemoteErrorBanner(
                kind = kind,
                title = "文件已失效",
                guidance = "该文件已变更或被删除，正在自动刷新目录。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.NO_THUMBNAIL -> RemoteErrorBanner(
                kind = kind,
                title = "无内嵌缩略图",
                guidance = "该文件没有内嵌缩略图，已显示占位图标。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.PERMISSION_DENIED -> RemoteErrorBanner(
                kind = kind,
                title = "未授予 USB 权限",
                guidance = "未获得相机 USB 访问权限。请再次点击「连接相机」，并在系统弹窗中允许访问。",
                codeHex = codeHex,
            )

            RemoteErrorKind.DEVICE_DISCONNECTED -> RemoteErrorBanner(
                kind = kind,
                title = "相机已断开",
                guidance = "USB 连接已断开，会话资源已释放。请重新插线后再点击连接。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.USB_IO_ERROR -> RemoteErrorBanner(
                kind = kind,
                title = "USB 通信异常",
                guidance = "USB 数据传输失败或超时，请检查数据线与接口接触后重新连接。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.PROTOCOL_ERROR -> RemoteErrorBanner(
                kind = kind,
                title = "协议解析错误",
                guidance = (rawMessage?.takeIf { it.isNotBlank() } ?: "收到异常的 PTP 响应或数据格式，请重试或重新连接。") + codeSuffix,
                codeHex = codeHex,
            )

            RemoteErrorKind.SESSION_CLOSED -> RemoteErrorBanner(
                kind = kind,
                title = "会话已关闭",
                guidance = "Mode 2 会话已关闭，请重新点击连接。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.ACCESS_DENIED -> RemoteErrorBanner(
                kind = kind,
                title = "访问被拒绝",
                guidance = "相机拒绝了当前操作，请确认相机模式与存储卡状态后重试。$codeSuffix",
                codeHex = codeHex,
            )

            RemoteErrorKind.UNSUPPORTED_OPERATION -> RemoteErrorBanner(
                kind = kind,
                title = "当前操作不可用",
                guidance = (rawMessage?.takeIf { it.isNotBlank() } ?: "当前相机或版本不支持此操作。") + codeSuffix,
                codeHex = codeHex,
            )

            RemoteErrorKind.UNKNOWN -> RemoteErrorBanner(
                kind = kind,
                title = "操作失败",
                guidance = (rawMessage?.takeIf { it.isNotBlank() } ?: "发生未知错误，请稍后重试。") + codeSuffix,
                codeHex = codeHex,
            )
        }
    }
}

/**
 * State holder orchestrating passive USB discovery, explicit Mode 2 connection, Live View
 * polling with FPS tracking, shutter trigger, reverse-chronological thumbnail browsing,
 * fullscreen preview, and atomic single-JPEG export.
 */
class RemoteTransferViewModel(
    private val discovery: RemoteCameraDiscovery,
    private val clientFactory: RemoteCameraClientFactory,
    private val exporter: RemotePhotoExporter,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val liveViewIntervalMs: Long = 10L,
    private val liveViewBusyBackoffMs: Long = 20L,
    private val postShutterRefreshDelayMs: Long = 2_500L,
    thumbnailCacheMaxBytes: Int = DEFAULT_THUMBNAIL_CACHE_BYTES,
    previewCacheMaxBytes: Int = DEFAULT_PREVIEW_CACHE_BYTES,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RemoteTransferUiState())
    val uiState: StateFlow<RemoteTransferUiState> = _uiState.asStateFlow()

    private val thumbnailCache = ByteArrayLruCache(thumbnailCacheMaxBytes)
    private val previewCache = ByteArrayLruCache(previewCacheMaxBytes)

    private val stateLock = Any()
    private val frameTimestamps = ArrayDeque<Long>()
    private val pendingThumbnails = ArrayDeque<PendingThumbnailRequest>()
    private var activeThumbnailKey: String? = null
    private var thumbnailWorkerRunning: Boolean = false
    private val exportedPreviewUris = HashMap<Long, String>()

    @Volatile
    private var isGridViewOpen: Boolean = false

    private val closeScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    @Volatile
    private var activeClient: RemoteCameraClient? = null

    @Volatile
    private var pendingCloseJob: Job? = null

    @Volatile
    private var discoveryStarted: Boolean = false

    private var discoveryJob: Job? = null
    private var connectJob: Job? = null
    private var liveViewJob: Job? = null
    private var shutterJob: Job? = null
    private var catalogJob: Job? = null
    private var previewJob: Job? = null
    private var thumbnailWorkerJob: Job? = null
    private var exportJob: Job? = null

    /**
     * Begins passive, read-only USB camera discovery. Never calls `requestPermission()`.
     */
    fun startDiscovery() {
        if (discoveryStarted) return
        discoveryStarted = true
        discovery.start()
        discoveryJob?.cancel()
        discoveryJob = viewModelScope.launch {
            discovery.cameraDevice.collect { device ->
                val previous = _uiState.value.detectedDevice
                _uiState.update { it.copy(detectedDevice = device) }
                if (previous != null && device == null) {
                    handleDeviceDetached()
                }
            }
        }
    }

    /**
     * Stops USB camera discovery and unregisters listeners.
     */
    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        if (discoveryStarted) {
            discoveryStarted = false
            runCatching { discovery.stop() }
        }
    }

    /**
     * Explicitly requests USB permission (if needed) and performs the Mode 2 handshake.
     * This is the ONLY code path allowed to call [RemoteCameraDiscovery.requestPermission].
     */
    fun connect() {
        val device = _uiState.value.detectedDevice ?: discovery.cameraDevice.value
        if (device == null) {
            val banner = RemoteErrorGuide.buildBanner(
                kind = RemoteErrorKind.DEVICE_DISCONNECTED,
                rawMessage = "未检测到 Sony α7C（VID 0x054C / PTP）设备。",
            )
            _uiState.update {
                it.copy(
                    sessionState = RemoteSessionState.Error(
                        kind = banner.kind,
                        message = banner.guidance,
                        recoverable = true,
                    ),
                    errorBanner = banner,
                )
            }
            return
        }

        if (_uiState.value.sessionState is RemoteSessionState.Connecting) return

        cancelSessionOperations()
        closeActiveClient()
        clearTransientMediaState()

        _uiState.update {
            it.copy(
                detectedDevice = device,
                sessionState = RemoteSessionState.Connecting(device = device, stage = "正在请求 USB 权限…"),
                errorBanner = null,
                statusMessage = null,
                exportState = RemoteExportUiState.Idle,
            )
        }

        connectJob = viewModelScope.launch {
            try {
                val granted = if (discovery.hasPermission(device)) {
                    true
                } else {
                    discovery.requestPermission(device)
                }
                if (!granted) {
                    val banner = RemoteErrorGuide.buildBanner(RemoteErrorKind.PERMISSION_DENIED)
                    _uiState.update {
                        it.copy(
                            sessionState = RemoteSessionState.Error(
                                kind = RemoteErrorKind.PERMISSION_DENIED,
                                message = banner.guidance,
                                recoverable = true,
                            ),
                            errorBanner = banner,
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        sessionState = RemoteSessionState.Connecting(device = device, stage = "正在建立 Mode 2 会话…"),
                    )
                }

                val previousClose = pendingCloseJob
                if (previousClose != null) {
                    previousClose.join()
                }
                val client = withContext(ioDispatcher) {
                    clientFactory(device)
                }
                if (!isActive) {
                    withContext(NonCancellable + ioDispatcher) {
                        runCatching { client.close() }
                    }
                    return@launch
                }
                activeClient = client
                val ready = try {
                    client.connect()
                } catch (ce: CancellationException) {
                    closeClientOnIo(client)
                    throw ce
                }
                if (activeClient !== client) {
                    withContext(NonCancellable + ioDispatcher) {
                        runCatching { client.close() }
                    }
                    return@launch
                }

                synchronized(stateLock) {
                    frameTimestamps.clear()
                }
                val paused = _uiState.value.isUserLiveViewPaused ||
                    _uiState.value.fullscreenPreviewItem != null ||
                    isGridViewOpen
                client.setLiveViewPaused(paused)

                _uiState.update {
                    it.copy(
                        sessionState = ready,
                        isLiveViewPaused = paused,
                        errorBanner = null,
                        statusMessage = "已连接 ${ready.modelName.ifBlank { device.displayName }}",
                    )
                }

                startLiveViewLoop(client)
                refreshContents()
            } catch (ce: CancellationException) {
                throw ce
            } catch (re: RemoteException) {
                closeActiveClient()
                val banner = RemoteErrorGuide.buildBanner(re.kind, re.codeHex, re.message)
                _uiState.update {
                    it.copy(
                        sessionState = RemoteSessionState.Error(
                            kind = re.kind,
                            codeHex = re.codeHex,
                            message = banner.guidance,
                            recoverable = re.kind != RemoteErrorKind.DEVICE_DISCONNECTED,
                        ),
                        errorBanner = banner,
                        statusMessage = null,
                    )
                }
            } catch (t: Throwable) {
                closeActiveClient()
                val banner = RemoteErrorGuide.buildBanner(
                    kind = RemoteErrorKind.UNKNOWN,
                    rawMessage = t.message,
                )
                _uiState.update {
                    it.copy(
                        sessionState = RemoteSessionState.Error(
                            kind = RemoteErrorKind.UNKNOWN,
                            message = banner.guidance,
                            recoverable = true,
                        ),
                        errorBanner = banner,
                        statusMessage = null,
                    )
                }
            }
        }
    }

    /**
     * Cancels active operations, closes the USB session safely, and resets to [RemoteSessionState.Idle].
     */
    fun disconnect() {
        isGridViewOpen = false
        cancelSessionOperations()
        closeActiveClient()
        clearTransientMediaState()
        _uiState.update {
            it.copy(
                sessionState = RemoteSessionState.Idle,
                liveViewFrame = null,
                liveViewFps = 0f,
                isUserLiveViewPaused = false,
                isLiveViewPaused = false,
                isTriggeringShutter = false,
                isLoadingContents = false,
                isLoadingFullscreenPreview = false,
                fullscreenPreviewItem = null,
                exportState = RemoteExportUiState.Idle,
                statusMessage = null,
            )
        }
    }

    /**
     * Releases both discovery listeners and active USB session when leaving the screen.
     */
    fun onExitScreen() {
        stopDiscovery()
        disconnect()
    }

    /**
     * Explicitly pauses or resumes Live View polling without losing user preference when
     * opening/closing fullscreen preview or the 3-column photo grid.
     */
    fun setUserLiveViewPaused(paused: Boolean) {
        _uiState.update { state ->
            val effectivePaused = paused || state.fullscreenPreviewItem != null || isGridViewOpen
            activeClient?.setLiveViewPaused(effectivePaused)
            state.copy(
                isUserLiveViewPaused = paused,
                isLiveViewPaused = effectivePaused,
                liveViewFps = if (effectivePaused) 0f else state.liveViewFps,
            )
        }
        if (paused) {
            synchronized(stateLock) {
                frameTimestamps.clear()
            }
        }
    }

    /**
     * Automatically pauses Live View polling while the 3-column photo grid is visible so 100%
     * of the USB PTP channel and UI frame budget go to thumbnail fetching and smooth scrolling.
     * Restores the user's explicit pause preference when leaving the grid.
     */
    fun setGridViewOpen(open: Boolean) {
        if (isGridViewOpen == open) return
        isGridViewOpen = open
        _uiState.update { state ->
            val effectivePaused = state.isUserLiveViewPaused || state.fullscreenPreviewItem != null || open
            activeClient?.setLiveViewPaused(effectivePaused)
            state.copy(
                isLiveViewPaused = effectivePaused,
                liveViewFps = if (effectivePaused) 0f else state.liveViewFps,
            )
        }
        if (open) {
            synchronized(stateLock) {
                frameTimestamps.clear()
            }
        }
    }

    fun toggleLiveViewPaused() {
        setUserLiveViewPaused(!_uiState.value.isUserLiveViewPaused)
    }

    /**
     * Triggers a single shutter capture (`S1 -> S2 -> release`) and refreshes catalog on success.
     */
    fun triggerShutter() {
        val client = activeClient ?: return
        if (_uiState.value.sessionState !is RemoteSessionState.Ready) return
        if (_uiState.value.isTriggeringShutter) return

        _uiState.update {
            it.copy(
                isTriggeringShutter = true,
                statusMessage = "正在拍摄…",
            )
        }

        shutterJob = viewModelScope.launch {
            var captured = false
            try {
                client.triggerShutter()
                if (activeClient !== client) return@launch
                captured = true
                _uiState.update {
                    it.copy(
                        statusMessage = "拍摄完成，等待写卡后刷新目录…",
                        errorBanner = null,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (re: RemoteException) {
                if (activeClient !== client) return@launch
                handleClientError(client, re, fallbackMessage = "快门触发失败")
            } catch (t: Throwable) {
                if (activeClient !== client) return@launch
                _uiState.update {
                    it.copy(
                        errorBanner = RemoteErrorGuide.buildBanner(RemoteErrorKind.UNKNOWN, rawMessage = t.message),
                        statusMessage = null,
                    )
                }
            } finally {
                if (activeClient === client || _uiState.value.isTriggeringShutter) {
                    _uiState.update { it.copy(isTriggeringShutter = false) }
                }
            }

            if (captured && activeClient === client) {
                if (postShutterRefreshDelayMs > 0L) {
                    delay(postShutterRefreshDelayMs)
                }
                if (activeClient === client) {
                    refreshContents()
                }
            }
        }
    }

    /**
     * Fetches the SD card catalog and sorts items strictly descending by `createdLocalMs`.
     */
    fun refreshContents() {
        val client = activeClient ?: return
        if (_uiState.value.sessionState !is RemoteSessionState.Ready) return

        catalogJob?.cancel()
        _uiState.update { it.copy(isLoadingContents = true) }

        catalogJob = viewModelScope.launch {
            try {
                val items = client.listContents()
                    .sortedWith(CONTENT_SORT_ORDER)
                if (activeClient !== client) return@launch
                _uiState.update { state ->
                    val currentIds = items.map { item -> item.contentId }.toSet()
                    val previewItem = state.fullscreenPreviewItem?.let { current ->
                        items.firstOrNull { it.contentId == current.contentId }
                    }
                    state.copy(
                        contents = items,
                        isLoadingContents = false,
                        noThumbnailContentIds = state.noThumbnailContentIds.intersect(currentIds),
                        fullscreenPreviewItem = previewItem,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (re: RemoteException) {
                if (activeClient !== client) return@launch
                _uiState.update { it.copy(isLoadingContents = false) }
                handleClientError(client, re, fallbackMessage = "目录刷新失败")
            } catch (t: Throwable) {
                if (activeClient !== client) return@launch
                _uiState.update {
                    it.copy(
                        isLoadingContents = false,
                        errorBanner = RemoteErrorGuide.buildBanner(RemoteErrorKind.UNKNOWN, rawMessage = t.message),
                    )
                }
            }
        }
    }

    /**
     * Returns cached thumbnail JPEG bytes for [item], or `null` if not yet cached.
     */
    fun getCachedThumbnail(item: RemoteContentItem): ByteArray? {
        val file = item.displayFile ?: return null
        return thumbnailCache.get(mediaCacheKey(item, file, largePreview = false))
    }

    /**
     * Returns `true` when [previewCache] currently holds a locally backfilled HD preview
     * decoded from an exported gallery JPEG for [item].
     */
    fun hasCachedHdPreview(item: RemoteContentItem): Boolean =
        previewCache.containsKey(exportedHdPreviewKey(item.contentId))

    /**
     * Returns cached fullscreen preview JPEG bytes for [item], or `null` if not yet cached.
     *
     * Priority order:
     * 1. Locally backfilled HD preview from an already-exported gallery JPEG (`exported:hd`).
     * 2. For items with a RAW file, the `which = 2` large-preview cache.
     * 3. For pure JPEG (or MP4) items, reuses the `which = 1` thumbnail cache.
     */
    fun getCachedPreview(item: RemoteContentItem): ByteArray? {
        previewCache.get(exportedHdPreviewKey(item.contentId))?.let { return it }
        val target = resolveFullscreenPreviewTarget(item) ?: return null
        val key = mediaCacheKey(item, target.file, largePreview = target.useLargePreview)
        return if (target.useLargePreview) {
            previewCache.get(key)
        } else {
            previewCache.get(key) ?: thumbnailCache.get(key)
        }
    }

    /**
     * Requests an embedded thumbnail for [item] using a LIFO visible-priority single-worker
     * queue so freshly scrolled-in items jump ahead of stale off-screen backlog.
     * `0x2010` (`NO_THUMBNAIL`) records a placeholder silently without surfacing an error banner.
     */
    fun requestThumbnail(item: RemoteContentItem) {
        val client = activeClient ?: return
        if (_uiState.value.sessionState !is RemoteSessionState.Ready) return
        val file = item.displayFile ?: return
        if (item.contentId in _uiState.value.noThumbnailContentIds) return

        val key = mediaCacheKey(item, file, largePreview = false)
        if (thumbnailCache.containsKey(key)) return

        var shouldStartWorker = false
        synchronized(stateLock) {
            if (activeThumbnailKey == key) return
            val existingIndex = pendingThumbnails.indexOfFirst { it.key == key }
            if (existingIndex >= 0) {
                val existing = pendingThumbnails.removeAt(existingIndex)
                pendingThumbnails.addFirst(existing)
            } else {
                pendingThumbnails.addFirst(PendingThumbnailRequest(key = key, item = item, file = file))
                while (pendingThumbnails.size > MAX_PENDING_THUMBNAIL_REQUESTS) {
                    pendingThumbnails.removeLast()
                }
            }
            if (!thumbnailWorkerRunning) {
                thumbnailWorkerRunning = true
                shouldStartWorker = true
            }
        }

        if (shouldStartWorker) {
            startThumbnailWorker(client)
        }
    }

    /**
     * Drops [item] from the pending thumbnail queue when its grid/rail slot leaves the viewport,
     * keeping the USB bus focused on currently visible items without aborting an in-flight USB read.
     */
    fun cancelThumbnail(item: RemoteContentItem) {
        val file = item.displayFile ?: return
        val key = mediaCacheKey(item, file, largePreview = false)
        synchronized(stateLock) {
            val idx = pendingThumbnails.indexOfFirst { it.key == key }
            if (idx >= 0) {
                pendingThumbnails.removeAt(idx)
            }
        }
    }

    private fun startThumbnailWorker(client: RemoteCameraClient) {
        thumbnailWorkerJob = viewModelScope.launch {
            try {
                while (isActive && activeClient === client) {
                    val next = synchronized(stateLock) {
                        val req = pendingThumbnails.removeFirstOrNull()
                        if (req == null) {
                            activeThumbnailKey = null
                            thumbnailWorkerRunning = false
                            null
                        } else {
                            activeThumbnailKey = req.key
                            req
                        }
                    } ?: break

                    try {
                        if (next.item.contentId in _uiState.value.noThumbnailContentIds) continue
                        if (thumbnailCache.containsKey(next.key)) continue

                        val bytes = client.fetchThumbnail(next.item, next.file, useLargePreview = false)
                        if (activeClient !== client) break
                        if (bytes == null || bytes.isEmpty()) {
                            _uiState.update { state ->
                                state.copy(noThumbnailContentIds = state.noThumbnailContentIds + next.item.contentId)
                            }
                        } else {
                            thumbnailCache.put(next.key, bytes)
                            _uiState.update { state ->
                                state.copy(thumbnailCacheVersion = state.thumbnailCacheVersion + 1)
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (re: RemoteException) {
                        if (activeClient !== client) break
                        if (re.kind == RemoteErrorKind.NO_THUMBNAIL) {
                            _uiState.update { state ->
                                state.copy(noThumbnailContentIds = state.noThumbnailContentIds + next.item.contentId)
                            }
                        } else if (re.kind == RemoteErrorKind.ITEM_INVALIDATED) {
                            _uiState.update {
                                it.copy(
                                    statusMessage = RemoteErrorGuide.buildBanner(re.kind, re.codeHex).guidance,
                                )
                            }
                            refreshContents()
                        } else if (isFatalError(re.kind)) {
                            handleClientError(client, re)
                            break
                        }
                    } finally {
                        synchronized(stateLock) {
                            if (activeThumbnailKey == next.key) {
                                activeThumbnailKey = null
                            }
                        }
                    }
                }
            } finally {
                synchronized(stateLock) {
                    activeThumbnailKey = null
                    thumbnailWorkerRunning = false
                }
            }
        }
    }

    /**
     * Opens fullscreen preview for [item], pausing Live View polling while visible.
     *
     * `NativeT.mod` only supports `which = 2` large previews on RAW (`.ARW`, `fileId = 2`) files
     * and returns `0x2010` for JPEG `which = 2` requests. Therefore:
     * - Items containing [RemoteContentItem.primaryRaw] request `which = 2` on `primaryRaw`.
     * - Pure JPEG / other items only request `which = 1` (or reuse the cached thumbnail).
     * - A `null` / `0x2010` result for `which = 2` never pollutes [RemoteTransferUiState.noThumbnailContentIds].
     */
    fun openFullscreenPreview(item: RemoteContentItem) {
        val client = activeClient
        client?.setLiveViewPaused(true)
        synchronized(stateLock) {
            frameTimestamps.clear()
        }

        val target = resolveFullscreenPreviewTarget(item)
        val hasHdPreview = hasCachedHdPreview(item)
        val localExportedUri = if (hasHdPreview) {
            null
        } else {
            synchronized(stateLock) { exportedPreviewUris[item.contentId] }
        }
        val cached = getCachedPreview(item)
        val knownNoThumbnail = target != null &&
            !target.useLargePreview &&
            item.contentId in _uiState.value.noThumbnailContentIds
        val canFetchUsbFallback = client != null &&
            target != null &&
            !knownNoThumbnail &&
            _uiState.value.sessionState is RemoteSessionState.Ready
        val shouldFetchUsbFallback = cached == null && canFetchUsbFallback
        val shouldReloadLocalHd = !hasHdPreview && localExportedUri != null
        val shouldLaunchWork = shouldReloadLocalHd || shouldFetchUsbFallback

        _uiState.update {
            it.copy(
                fullscreenPreviewItem = item,
                isLiveViewPaused = true,
                liveViewFps = 0f,
                isLoadingFullscreenPreview = cached == null && shouldLaunchWork,
            )
        }

        previewJob?.cancel()
        if (!shouldLaunchWork) return

        previewJob = viewModelScope.launch {
            try {
                if (localExportedUri != null) {
                    val localBytes = withContext(ioDispatcher) {
                        decodeExportedPreviewSafely(localExportedUri)
                    }
                    if (localBytes != null) {
                        val stored = storeExportedHdPreview(item, localBytes)
                        if (stored) {
                            _uiState.update { state ->
                                val isStillTarget = state.fullscreenPreviewItem?.contentId == item.contentId
                                state.copy(
                                    isLoadingFullscreenPreview = if (isStillTarget) false else state.isLoadingFullscreenPreview,
                                    noThumbnailContentIds = state.noThumbnailContentIds - item.contentId,
                                    previewCacheVersion = state.previewCacheVersion + 1,
                                )
                            }
                            return@launch
                        }
                    } else {
                        synchronized(stateLock) {
                            if (exportedPreviewUris[item.contentId] == localExportedUri) {
                                exportedPreviewUris.remove(item.contentId)
                            }
                        }
                    }

                    if (!shouldFetchUsbFallback) {
                        _uiState.update { state ->
                            if (state.fullscreenPreviewItem?.contentId != item.contentId) {
                                state
                            } else {
                                state.copy(isLoadingFullscreenPreview = false)
                            }
                        }
                        return@launch
                    }
                }

                if (client == null || target == null || activeClient !== client) return@launch
                val key = mediaCacheKey(item, target.file, largePreview = target.useLargePreview)
                val bytes = client.fetchThumbnail(item, target.file, useLargePreview = target.useLargePreview)
                if (activeClient !== client) return@launch
                if (bytes != null && bytes.isNotEmpty()) {
                    if (target.useLargePreview) {
                        // Never waste LRU budget if an exported HD preview already landed while in-flight.
                        if (!hasCachedHdPreview(item)) {
                            previewCache.put(key, bytes)
                        }
                        _uiState.update { state ->
                            if (state.fullscreenPreviewItem?.contentId != item.contentId) {
                                state
                            } else {
                                state.copy(
                                    isLoadingFullscreenPreview = false,
                                    previewCacheVersion = state.previewCacheVersion + 1,
                                )
                            }
                        }
                    } else {
                        thumbnailCache.put(key, bytes)
                        _uiState.update { state ->
                            if (state.fullscreenPreviewItem?.contentId != item.contentId) {
                                state.copy(
                                    thumbnailCacheVersion = state.thumbnailCacheVersion + 1,
                                    previewCacheVersion = state.previewCacheVersion + 1,
                                )
                            } else {
                                state.copy(
                                    isLoadingFullscreenPreview = false,
                                    thumbnailCacheVersion = state.thumbnailCacheVersion + 1,
                                    previewCacheVersion = state.previewCacheVersion + 1,
                                )
                            }
                        }
                    }
                } else {
                    _uiState.update { state ->
                        val nextNoThumb = if (target.useLargePreview) {
                            state.noThumbnailContentIds
                        } else {
                            state.noThumbnailContentIds + item.contentId
                        }
                        state.copy(
                            isLoadingFullscreenPreview = false,
                            noThumbnailContentIds = nextNoThumb,
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (re: RemoteException) {
                if (activeClient !== client) return@launch
                _uiState.update { it.copy(isLoadingFullscreenPreview = false) }
                if (re.kind == RemoteErrorKind.NO_THUMBNAIL) {
                    if (target != null && !target.useLargePreview) {
                        _uiState.update { state ->
                            state.copy(noThumbnailContentIds = state.noThumbnailContentIds + item.contentId)
                        }
                    }
                } else if (client != null) {
                    handleClientError(client, re)
                }
            } catch (t: Throwable) {
                if (activeClient !== client) return@launch
                _uiState.update {
                    it.copy(
                        isLoadingFullscreenPreview = false,
                        errorBanner = RemoteErrorGuide.buildBanner(RemoteErrorKind.UNKNOWN, rawMessage = t.message),
                    )
                }
            }
        }
    }

    /**
     * Closes fullscreen preview and restores Live View pause state according to [RemoteTransferUiState.isUserLiveViewPaused].
     */
    fun closeFullscreenPreview() {
        previewJob?.cancel()
        previewJob = null
        _uiState.update { state ->
            val effectivePaused = state.isUserLiveViewPaused || isGridViewOpen
            activeClient?.setLiveViewPaused(effectivePaused)
            state.copy(
                fullscreenPreviewItem = null,
                isLoadingFullscreenPreview = false,
                isLiveViewPaused = effectivePaused,
            )
        }
    }

    /**
     * Streams the item's primary JPEG directly into [exporter] (`Pictures/相机导入`).
     */
    fun exportPrimaryJpeg(item: RemoteContentItem) {
        val jpegFile = item.primaryJpeg
        if (jpegFile == null) {
            val fallbackName = item.displayFile?.fileName ?: "ITEM_${item.contentId}"
            val banner = RemoteErrorGuide.buildBanner(
                kind = RemoteErrorKind.UNSUPPORTED_OPERATION,
                rawMessage = "该条目不包含 JPEG 文件，Phase 1 仅支持导出单张 JPG。",
            )
            _uiState.update {
                it.copy(exportState = RemoteExportUiState.Failed(item.contentId, fallbackName, banner))
            }
            return
        }

        val client = activeClient
        if (client == null || _uiState.value.sessionState !is RemoteSessionState.Ready) {
            val banner = RemoteErrorGuide.buildBanner(RemoteErrorKind.SESSION_CLOSED)
            _uiState.update {
                it.copy(
                    exportState = RemoteExportUiState.Failed(item.contentId, jpegFile.fileName, banner),
                    errorBanner = banner,
                )
            }
            return
        }

        exportJob?.cancel()
        _uiState.update {
            it.copy(
                exportState = RemoteExportUiState.Exporting(
                    contentId = item.contentId,
                    fileName = jpegFile.fileName,
                    bytesDownloaded = 0L,
                    totalBytes = jpegFile.sizeBytes,
                ),
                errorBanner = null,
            )
        }

        exportJob = viewModelScope.launch(ioDispatcher) {
            try {
                val result = exporter.exportJpeg(
                    fileName = jpegFile.fileName,
                    expectedSizeBytes = jpegFile.sizeBytes,
                ) { writeChunk ->
                    client.downloadFile(
                        item = item,
                        file = jpegFile,
                        onProgress = { downloaded, total ->
                            _uiState.update { state ->
                                val current = state.exportState
                                if (current is RemoteExportUiState.Exporting && current.contentId == item.contentId) {
                                    state.copy(
                                        exportState = current.copy(
                                            bytesDownloaded = downloaded,
                                            totalBytes = if (total > 0L) total else jpegFile.sizeBytes,
                                        ),
                                    )
                                } else {
                                    state
                                }
                            }
                        },
                        onChunk = writeChunk,
                    )
                }

                if (activeClient !== client) return@launch
                val exportedUri = result.uriString?.takeIf { it.isNotBlank() }
                if (exportedUri != null) {
                    synchronized(stateLock) {
                        exportedPreviewUris[item.contentId] = exportedUri
                    }
                }

                val hdPreviewBytes = if (exportedUri != null) {
                    decodeExportedPreviewSafely(exportedUri)
                } else {
                    null
                }
                if (activeClient !== client) return@launch

                val hdStored = if (hdPreviewBytes != null) {
                    storeExportedHdPreview(item, hdPreviewBytes)
                } else {
                    false
                }

                _uiState.update { state ->
                    val isViewingThis = state.fullscreenPreviewItem?.contentId == item.contentId
                    state.copy(
                        exportedContentIds = state.exportedContentIds + item.contentId,
                        noThumbnailContentIds = if (hdStored) {
                            state.noThumbnailContentIds - item.contentId
                        } else {
                            state.noThumbnailContentIds
                        },
                        isLoadingFullscreenPreview = if (hdStored && isViewingThis) {
                            false
                        } else {
                            state.isLoadingFullscreenPreview
                        },
                        previewCacheVersion = if (hdStored) {
                            state.previewCacheVersion + 1
                        } else {
                            state.previewCacheVersion
                        },
                        exportState = RemoteExportUiState.Success(
                            contentId = item.contentId,
                            fileName = result.displayName,
                            bytesWritten = result.bytesWritten,
                            relativePath = result.relativePath,
                        ),
                        statusMessage = "已导出 ${result.displayName} 至 ${result.relativePath}",
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { state ->
                    if (state.exportState is RemoteExportUiState.Exporting) {
                        state.copy(exportState = RemoteExportUiState.Idle)
                    } else {
                        state
                    }
                }
                throw ce
            } catch (re: RemoteException) {
                if (activeClient !== client) return@launch
                val banner = RemoteErrorGuide.buildBanner(re.kind, re.codeHex, re.message)
                _uiState.update {
                    it.copy(
                        exportState = RemoteExportUiState.Failed(item.contentId, jpegFile.fileName, banner),
                    )
                }
                handleClientError(client, re)
            } catch (ioe: IOException) {
                if (activeClient !== client) return@launch
                val banner = RemoteErrorGuide.buildBanner(
                    kind = RemoteErrorKind.USB_IO_ERROR,
                    rawMessage = ioe.message,
                )
                _uiState.update {
                    it.copy(
                        exportState = RemoteExportUiState.Failed(item.contentId, jpegFile.fileName, banner),
                        errorBanner = banner,
                    )
                }
            } catch (t: Throwable) {
                if (activeClient !== client) return@launch
                val banner = RemoteErrorGuide.buildBanner(
                    kind = RemoteErrorKind.UNKNOWN,
                    rawMessage = t.message,
                )
                _uiState.update {
                    it.copy(
                        exportState = RemoteExportUiState.Failed(item.contentId, jpegFile.fileName, banner),
                        errorBanner = banner,
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
        _uiState.update { state ->
            if (state.exportState is RemoteExportUiState.Exporting) {
                state.copy(exportState = RemoteExportUiState.Idle)
            } else {
                state
            }
        }
    }

    fun clearExportState() {
        _uiState.update { it.copy(exportState = RemoteExportUiState.Idle) }
    }

    fun dismissErrorBanner() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    override fun onCleared() {
        stopDiscovery()
        cancelSessionOperations()
        closeActiveClient()
        clearTransientMediaState()
        val pending = pendingCloseJob
        if (pending != null && !pending.isCompleted) {
            pending.invokeOnCompletion { closeScope.cancel() }
        } else {
            closeScope.cancel()
        }
        super.onCleared()
    }

    private fun startLiveViewLoop(client: RemoteCameraClient) {
        liveViewJob?.cancel()
        liveViewJob = viewModelScope.launch {
            while (isActive && activeClient === client) {
                if (_uiState.value.isLiveViewPaused) {
                    delay(liveViewIntervalMs.coerceAtLeast(16L))
                    continue
                }
                try {
                    val frame = client.fetchLiveViewFrame()
                    if (activeClient !== client) break
                    if (frame != null && frame.jpegBytes.isNotEmpty()) {
                        val fps = recordFrameAndComputeFps(clockMs())
                        _uiState.update { state ->
                            state.copy(
                                liveViewFrame = frame,
                                liveViewFps = fps,
                            )
                        }
                        if (liveViewIntervalMs > 0L) {
                            delay(liveViewIntervalMs)
                        }
                    } else {
                        delay(liveViewBusyBackoffMs.coerceAtLeast(1L))
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (re: RemoteException) {
                    if (activeClient !== client) break
                    when (re.kind) {
                        RemoteErrorKind.DEVICE_BUSY -> {
                            delay(liveViewBusyBackoffMs.coerceAtLeast(1L))
                        }

                        else -> {
                            handleClientError(client, re)
                            if (isFatalError(re.kind)) break
                            delay(liveViewBusyBackoffMs.coerceAtLeast(1L))
                        }
                    }
                } catch (t: Throwable) {
                    if (activeClient !== client) break
                    val banner = RemoteErrorGuide.buildBanner(
                        kind = RemoteErrorKind.UNKNOWN,
                        rawMessage = t.message,
                    )
                    _uiState.update { it.copy(errorBanner = banner) }
                    delay(liveViewBusyBackoffMs.coerceAtLeast(1L))
                }
            }
        }
    }

    private fun recordFrameAndComputeFps(nowMs: Long): Float = synchronized(stateLock) {
        frameTimestamps.addLast(nowMs)
        val cutoff = nowMs - FPS_WINDOW_MS
        while (frameTimestamps.size > 1 && frameTimestamps.first() < cutoff) {
            frameTimestamps.removeFirst()
        }
        val count = frameTimestamps.size
        if (count < 2) {
            0f
        } else {
            val spanMs = nowMs - frameTimestamps.first()
            if (spanMs <= 0L) 0f else ((count - 1) * 1000f) / spanMs.toFloat()
        }
    }

    private fun handleDeviceDetached() {
        val hadActiveOrConnecting = activeClient != null ||
            _uiState.value.sessionState is RemoteSessionState.Connecting ||
            _uiState.value.sessionState is RemoteSessionState.Ready
        cancelSessionOperations()
        closeActiveClient()
        clearTransientMediaState()
        _uiState.update { state ->
            state.copy(
                sessionState = RemoteSessionState.Idle,
                liveViewFrame = null,
                liveViewFps = 0f,
                isLiveViewPaused = state.isUserLiveViewPaused,
                isTriggeringShutter = false,
                isLoadingContents = false,
                isLoadingFullscreenPreview = false,
                fullscreenPreviewItem = null,
                exportState = RemoteExportUiState.Idle,
                statusMessage = null,
                errorBanner = if (hadActiveOrConnecting) {
                    RemoteErrorGuide.buildBanner(RemoteErrorKind.DEVICE_DISCONNECTED)
                } else {
                    state.errorBanner
                },
            )
        }
    }

    private fun handleClientError(
        client: RemoteCameraClient,
        error: RemoteException,
        fallbackMessage: String? = null,
    ) {
        val banner = RemoteErrorGuide.buildBanner(
            kind = error.kind,
            codeHex = error.codeHex,
            rawMessage = error.message.ifBlank { fallbackMessage },
        )
        if (isFatalError(error.kind)) {
            if (activeClient === client) {
                cancelSessionOperations()
                closeActiveClient()
            }
            _uiState.update {
                it.copy(
                    sessionState = RemoteSessionState.Error(
                        kind = error.kind,
                        codeHex = error.codeHex,
                        message = banner.guidance,
                        recoverable = error.kind != RemoteErrorKind.DEVICE_DISCONNECTED,
                    ),
                    liveViewFps = 0f,
                    isTriggeringShutter = false,
                    isLoadingContents = false,
                    isLoadingFullscreenPreview = false,
                    errorBanner = banner,
                    statusMessage = null,
                )
            }
        } else if (error.kind == RemoteErrorKind.ITEM_INVALIDATED) {
            _uiState.update {
                it.copy(
                    errorBanner = banner,
                    statusMessage = null,
                )
            }
            refreshContents()
        } else if (error.kind != RemoteErrorKind.NO_THUMBNAIL) {
            _uiState.update {
                it.copy(
                    errorBanner = banner,
                    statusMessage = null,
                )
            }
        }
    }

    private fun cancelSessionOperations() {
        connectJob?.cancel()
        connectJob = null
        liveViewJob?.cancel()
        liveViewJob = null
        shutterJob?.cancel()
        shutterJob = null
        catalogJob?.cancel()
        catalogJob = null
        previewJob?.cancel()
        previewJob = null
        thumbnailWorkerJob?.cancel()
        thumbnailWorkerJob = null
        exportJob?.cancel()
        exportJob = null

        synchronized(stateLock) {
            pendingThumbnails.clear()
            activeThumbnailKey = null
            thumbnailWorkerRunning = false
            frameTimestamps.clear()
        }
    }

    private fun closeActiveClient() {
        val clientToClose = synchronized(stateLock) {
            val existing = activeClient
            activeClient = null
            existing
        }
        if (clientToClose != null) {
            scheduleCloseOnIo(clientToClose)
        }
    }

    private fun closeClientOnIo(client: RemoteCameraClient) {
        synchronized(stateLock) {
            if (activeClient === client) {
                activeClient = null
            }
        }
        scheduleCloseOnIo(client)
    }

    private fun scheduleCloseOnIo(client: RemoteCameraClient) {
        val previous = pendingCloseJob
        pendingCloseJob = closeScope.launch {
            previous?.join()
            runCatching { client.close() }
        }
    }

    private suspend fun decodeExportedPreviewSafely(uriString: String): ByteArray? = try {
        exporter.decodeExportedPreview(
            uriString = uriString,
            maxLongEdgePx = EXPORTED_PREVIEW_MAX_LONG_EDGE_PX,
        )?.takeIf { it.isNotEmpty() }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }

    private fun storeExportedHdPreview(item: RemoteContentItem, bytes: ByteArray): Boolean {
        val stored = previewCache.put(exportedHdPreviewKey(item.contentId), bytes)
        if (stored) {
            item.primaryRaw?.let { rawFile ->
                previewCache.remove(mediaCacheKey(item, rawFile, largePreview = true))
            }
        }
        return stored
    }

    private fun clearTransientMediaState() {
        thumbnailCache.clear()
        previewCache.clear()
        _uiState.update {
            it.copy(
                contents = emptyList(),
                noThumbnailContentIds = emptySet(),
                thumbnailCacheVersion = it.thumbnailCacheVersion + 1,
                previewCacheVersion = it.previewCacheVersion + 1,
            )
        }
    }

    private data class PreviewTarget(
        val file: RemoteFileEntry,
        val useLargePreview: Boolean,
    )

    private data class PendingThumbnailRequest(
        val key: String,
        val item: RemoteContentItem,
        val file: RemoteFileEntry,
    )

    companion object {
        private const val FPS_WINDOW_MS = 1_000L
        private const val MAX_PENDING_THUMBNAIL_REQUESTS = 24
        const val DEFAULT_THUMBNAIL_CACHE_BYTES: Int = 16 * 1024 * 1024
        const val DEFAULT_PREVIEW_CACHE_BYTES: Int = 24 * 1024 * 1024
        const val EXPORTED_PREVIEW_MAX_LONG_EDGE_PX: Int =
            RemoteGalleryExporter.DEFAULT_PREVIEW_MAX_LONG_EDGE_PX

        private val CONTENT_SORT_ORDER: Comparator<RemoteContentItem> =
            compareByDescending<RemoteContentItem> { it.createdLocalMs }
                .thenByDescending { it.modifiedLocalMs }
                .thenByDescending { it.contentId }

        private fun resolveFullscreenPreviewTarget(item: RemoteContentItem): PreviewTarget? {
            val rawFile = item.primaryRaw
            if (rawFile != null) {
                return PreviewTarget(file = rawFile, useLargePreview = true)
            }
            val display = item.displayFile ?: return null
            return PreviewTarget(file = display, useLargePreview = false)
        }

        private fun mediaCacheKey(
            item: RemoteContentItem,
            file: RemoteFileEntry,
            largePreview: Boolean,
        ): String = "${item.contentId}:${file.fileId}:${if (largePreview) 2 else 1}"

        private fun exportedHdPreviewKey(contentId: Long): String = "$contentId:exported:hd"

        private fun isFatalError(kind: RemoteErrorKind): Boolean = when (kind) {
            RemoteErrorKind.DEVICE_DISCONNECTED,
            RemoteErrorKind.SESSION_CLOSED,
            RemoteErrorKind.USB_IO_ERROR,
            RemoteErrorKind.MODE2_NOT_ENABLED,
            -> true
            else -> false
        }

        /**
         * Creates a [ViewModelProvider.Factory] wired to the real Android USB stack
         * ([RemoteCameraDetector], [AndroidUsbPtpTransport], and [RemoteSessionController]).
         * Default instances are created lazily inside [ViewModelProvider.Factory.create]
         * so Compose recompositions never recreate USB listeners.
         */
        fun factory(
            context: Context,
            discovery: RemoteCameraDiscovery? = null,
            clientFactory: RemoteCameraClientFactory? = null,
            exporter: RemotePhotoExporter? = null,
        ): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(RemoteTransferViewModel::class.java)) {
                        "Unsupported ViewModel class: ${modelClass.name}"
                    }
                    val resolvedDiscovery = discovery ?: RemoteCameraDetector(appContext)
                    val resolvedClientFactory = clientFactory ?: { device ->
                        RemoteSessionController(
                            transport = AndroidUsbPtpTransport.open(appContext, device),
                            device = device,
                            logger = RemoteLog::d,
                        )
                    }
                    val resolvedExporter = exporter ?: RemoteGalleryExporter(appContext)
                    return RemoteTransferViewModel(
                        discovery = resolvedDiscovery,
                        clientFactory = resolvedClientFactory,
                        exporter = resolvedExporter,
                    ) as T
                }
            }
        }
    }
}
