package com.cardpick.app.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cardpick.app.data.A7cPluginCardSnapshot
import com.cardpick.app.data.A7cPluginProtocol
import com.cardpick.app.data.A7cPluginRepository
import com.cardpick.app.data.A7cPluginUpdater
import com.cardpick.app.data.A7cRemoteRelease
import com.cardpick.app.data.AppSettings
import com.cardpick.app.data.AppSettingsStore
import com.cardpick.app.data.FlagFilter
import com.cardpick.app.data.ImportFilter
import com.cardpick.app.data.OtgDiagnostics
import com.cardpick.app.data.OtgThumbnailLoader
import com.cardpick.app.data.PhotoDateGroup
import com.cardpick.app.data.PhotoEvaluation
import com.cardpick.app.data.PhotoFlag
import com.cardpick.app.data.PhotoRepository
import com.cardpick.app.data.SdPhoto
import com.cardpick.app.data.UsbDirectDriveManager
import com.cardpick.app.data.UsbDirectSession
import com.cardpick.app.data.UsbMountResult
import com.cardpick.app.data.UsbProbeMode
import com.cardpick.app.data.UsbRawProbe
import com.cardpick.app.data.VolumeKeyAction
import com.cardpick.app.data.groupPhotosByDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class CompareFocusSlot {
    TOP,
    BOTTOM
}

sealed interface CompareModeState {
    data object Inactive : CompareModeState
    data class PickingSecond(val anchorPhotoKey: String) : CompareModeState
    data class Active(
        val topPhotoKey: String,
        val bottomPhotoKey: String,
        val focusedSlot: CompareFocusSlot = CompareFocusSlot.TOP
    ) : CompareModeState
}

data class CardPickUiState(
    val hasAllFilesAccess: Boolean = false,
    val isUsbDirectActive: Boolean = false,
    val autoDir: File? = null,
    val treeUri: Uri? = null,
    val folderName: String = "",
    val isScanning: Boolean = false,
    val allPhotos: List<SdPhoto> = emptyList(),
    val selectedKeys: Set<String> = emptySet(),
    val importFilter: ImportFilter = ImportFilter.ALL,
    val flagFilter: FlagFilter = FlagFilter.ALL,
    val selectedStarFilters: Set<Int> = emptySet(),
    val previewPhotoKey: String? = null,
    val compareMode: CompareModeState = CompareModeState.Inactive,
    val showSettings: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val cacheSizeBytes: Long = 0L,
    val isImporting: Boolean = false,
    val importCompleted: Int = 0,
    val importTotal: Int = 0,
    val isDeleting: Boolean = false,
    val deleteCompleted: Int = 0,
    val deleteTotal: Int = 0,
    val isSyncingXmp: Boolean = false,
    val unsyncedXmpKeys: Set<String> = emptySet(),
    val pendingDeletePhotos: List<SdPhoto> = emptyList(),
    val isRunningDiagnostics: Boolean = false,
    val diagProgress: String = "",
    val diagReport: String = "",
    val pluginSnapshot: A7cPluginCardSnapshot = A7cPluginCardSnapshot.NoCard,
    val isLoadingPluginCard: Boolean = false,
    val isPluginBusy: Boolean = false,
    val pluginBusyLabel: String = "",
    val remotePluginRelease: A7cRemoteRelease? = null,
    val isCheckingPluginUpdate: Boolean = false,
    val pluginUpdateError: String? = null,
    val message: String? = null
) {
    val hasSource: Boolean get() = isUsbDirectActive || autoDir != null || treeUri != null
    val isBusy: Boolean get() = isImporting || isDeleting || isSyncingXmp || isPluginBusy
    val hasUnsyncedXmpRatings: Boolean
        get() = isUsbDirectActive &&
            settings.enableRatingTools &&
            settings.syncRatingToXmp &&
            unsyncedXmpKeys.isNotEmpty()
    val unsyncedXmpCount: Int get() = unsyncedXmpKeys.size

    val hasActiveFilters: Boolean
        get() = importFilter != ImportFilter.ALL ||
            (settings.enableRatingTools && (flagFilter != FlagFilter.ALL || selectedStarFilters.isNotEmpty()))

    val visiblePhotos: List<SdPhoto>
        get() = allPhotos.filter { photo ->
            when (importFilter) {
                ImportFilter.ALL -> Unit
                ImportFilter.NOT_IMPORTED -> if (photo.imported) return@filter false
                ImportFilter.IMPORTED -> if (!photo.imported) return@filter false
            }
            if (!settings.enableRatingTools) return@filter true
            when (flagFilter) {
                FlagFilter.ALL -> Unit
                FlagFilter.PICKED -> if (photo.flag != PhotoFlag.PICKED) return@filter false
                FlagFilter.REJECTED -> if (photo.flag != PhotoFlag.REJECTED) return@filter false
            }
            if (selectedStarFilters.isNotEmpty() && photo.rating !in selectedStarFilters) {
                return@filter false
            }
            true
        }

    val groupedPhotos: List<PhotoDateGroup>
        get() = groupPhotosByDate(visiblePhotos)
}

class CardPickViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = PhotoRepository(application.applicationContext)
    private val pluginRepo = A7cPluginRepository(application.applicationContext, repo)
    private val settingsStore = AppSettingsStore(application.applicationContext)

    private val _uiState = MutableStateFlow(CardPickUiState(settings = settingsStore.load()))
    val uiState: StateFlow<CardPickUiState> = _uiState.asStateFlow()

    private val _volumeNavigateEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val volumeNavigateEvents: SharedFlow<Int> = _volumeNavigateEvents.asSharedFlow()

    private var detectJob: Job? = null
    private var usbMountJob: Job? = null
    private var diagJob: Job? = null
    private var pluginRefreshJob: Job? = null
    private var warnedXmpWriteFailure = false
    private var declinedUsbDeviceKey: String? = null
    private var activeUsbDeviceKey: String? = null

    init {
        checkAutoDetect(forceReload = true)
    }

    override fun onCleared() {
        super.onCleared()
        UsbDirectDriveManager.releaseSession("viewmodel-cleared")
    }

    fun handleVolumeKey(direction: Int): Boolean {
        val state = _uiState.value
        if (state.previewPhotoKey == null || state.showSettings || state.compareMode != CompareModeState.Inactive) return false
        if (state.settings.volumeKeyAction != VolumeKeyAction.NAVIGATE) return false
        _volumeNavigateEvents.tryEmit(direction)
        return true
    }

    fun openSettings() {
        _uiState.update { it.copy(showSettings = true) }
        refreshCacheSize()
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun updateSettings(newSettings: AppSettings) {
        val oldUsbDirect = _uiState.value.settings.enableUsbDirectDrive
        settingsStore.save(newSettings)
        _uiState.update { state ->
            state.copy(
                settings = newSettings,
                flagFilter = if (!newSettings.enableRatingTools) FlagFilter.ALL else state.flagFilter,
                selectedStarFilters = if (!newSettings.enableRatingTools) emptySet() else state.selectedStarFilters
            )
        }
        if (oldUsbDirect != newSettings.enableUsbDirectDrive) {
            if (!newSettings.enableUsbDirectDrive) {
                usbMountJob?.cancel()
                UsbDirectDriveManager.releaseSession("user-disabled")
                activeUsbDeviceKey = null
                _uiState.update {
                    it.copy(
                        isUsbDirectActive = false,
                        folderName = if (it.isUsbDirectActive) "" else it.folderName,
                        allPhotos = if (it.isUsbDirectActive) emptyList() else it.allPhotos,
                        selectedKeys = emptySet(),
                        unsyncedXmpKeys = emptySet(),
                        previewPhotoKey = null,
                        compareMode = CompareModeState.Inactive,
                        pluginSnapshot = if (it.isUsbDirectActive) A7cPluginCardSnapshot.NoCard else it.pluginSnapshot,
                        message = "已切换为系统挂载模式，正在等待系统挂载…"
                    )
                }
                detectJob?.cancel()
                detectJob = viewModelScope.launch {
                    for (waitMs in listOf(1200L, 1200L, 1200L)) {
                        delay(waitMs)
                        val card = repo.detectRemovableCard()
                        if (card != null) {
                            loadAutoDirectory(card.scanDir, card.label)
                            return@launch
                        }
                    }
                }
            } else {
                declinedUsbDeviceKey = null
                checkAutoDetect(forceReload = true)
            }
        }
    }

    fun syncRatingsToCardXmp() {
        val state = _uiState.value
        if (state.isBusy) return
        val ratedCount = state.allPhotos.count { it.rating > 0 || it.flag != PhotoFlag.NONE }
        if (ratedCount == 0) {
            showMessage("当前没有已评价的照片需要同步")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingXmp = true) }
            val (ok, fail) = repo.syncRatingsToCardViaHandoff(state.allPhotos)
            _uiState.update {
                val msg = when {
                    ok > 0 && fail == 0 -> "已将 $ok 项评价写回 SD 卡 (.xmp)"
                    ok > 0 -> "已同步 $ok 个 .xmp，失败 $fail 个"
                    else -> "同步 .xmp 失败，请确认已开启「全部文件访问权限」"
                }
                it.copy(
                    isSyncingXmp = false,
                    unsyncedXmpKeys = if (ok > 0 && fail == 0) emptySet() else it.unsyncedXmpKeys,
                    message = msg
                )
            }
        }
    }

    fun toggleRotateLandscapeInPortrait() {
        val current = _uiState.value.settings
        val next = current.copy(rotateLandscapeInPortrait = !current.rotateLandscapeInPortrait)
        updateSettings(next)
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            val size = OtgThumbnailLoader.calculateCacheSizeBytes(getApplication())
            _uiState.update { it.copy(cacheSizeBytes = size) }
        }
    }

    fun clearLocalCache() {
        viewModelScope.launch {
            OtgThumbnailLoader.clearAllCaches(getApplication())
            _uiState.update {
                it.copy(
                    cacheSizeBytes = 0L,
                    message = "已清空本地缓存"
                )
            }
        }
    }

    fun toggleFlagFilter(target: FlagFilter) {
        _uiState.update { state ->
            val nextFlag = if (state.flagFilter == target) FlagFilter.ALL else target
            // Rejected photos have 0 stars; clear star filter automatically when filtering Rejected
            val nextStars = if (nextFlag == FlagFilter.REJECTED) emptySet() else state.selectedStarFilters
            state.copy(
                flagFilter = nextFlag,
                selectedStarFilters = nextStars
            )
        }
    }

    fun toggleStarFilter(star: Int) {
        if (star !in 1..5) return
        _uiState.update { state ->
            val nextStars = if (star in state.selectedStarFilters) {
                state.selectedStarFilters - star
            } else {
                state.selectedStarFilters + star
            }
            val nextFlag = if (nextStars.isNotEmpty() && state.flagFilter == FlagFilter.REJECTED) {
                FlagFilter.ALL
            } else {
                state.flagFilter
            }
            state.copy(
                flagFilter = nextFlag,
                selectedStarFilters = nextStars
            )
        }
    }

    fun setPhotoRating(photo: SdPhoto, targetRating: Int) {
        val nextRating = if (photo.rating == targetRating) 0 else targetRating.coerceIn(0, 5)
        val nextFlag = if (nextRating > 0 && photo.flag == PhotoFlag.REJECTED) PhotoFlag.NONE else photo.flag
        applyEvaluation(photo, PhotoEvaluation(rating = nextRating, flag = nextFlag))
    }

    fun togglePhotoFlag(photo: SdPhoto, targetFlag: PhotoFlag) {
        val nextFlag = if (photo.flag == targetFlag) PhotoFlag.NONE else targetFlag
        val nextRating = if (nextFlag == PhotoFlag.REJECTED) 0 else photo.rating
        applyEvaluation(photo, PhotoEvaluation(rating = nextRating, flag = nextFlag))
    }

    private fun applyEvaluation(photo: SdPhoto, eval: PhotoEvaluation) {
        val syncToXmp = _uiState.value.settings.syncRatingToXmp

        // Optimistic instant UI update
        _uiState.update { state ->
            val nextUnsynced = if (state.isUsbDirectActive && syncToXmp) {
                if (eval.rating > 0 || eval.flag != PhotoFlag.NONE) {
                    state.unsyncedXmpKeys + photo.key
                } else {
                    state.unsyncedXmpKeys - photo.key
                }
            } else {
                state.unsyncedXmpKeys
            }
            state.copy(
                allPhotos = state.allPhotos.map { p ->
                    if (p.key == photo.key) p.copy(rating = eval.rating, flag = eval.flag) else p
                },
                unsyncedXmpKeys = nextUnsynced
            )
        }

        viewModelScope.launch {
            val result = repo.savePhotoEvaluation(photo, eval, syncToXmp)
            if (result.success && result.xmpFile != null) {
                val xmp = result.xmpFile
                _uiState.update { state ->
                    state.copy(
                        allPhotos = state.allPhotos.map { p ->
                            if (p.key == photo.key) {
                                val others = p.relatedFiles.filterNot { it.name.equals(xmp.name, ignoreCase = true) }
                                p.copy(relatedFiles = others + xmp)
                            } else {
                                p
                            }
                        }
                    )
                }
            } else if (!result.success && syncToXmp && !warnedXmpWriteFailure) {
                warnedXmpWriteFailure = true
                _uiState.update {
                    it.copy(message = "评价已保存在本地，写入 SD 卡 .xmp 失败：${result.error ?: "请检查写入权限"}")
                }
            }
        }
    }

    fun checkAutoDetect(forceReload: Boolean = false) {
        val granted = repo.hasAllFilesAccess()
        _uiState.update { it.copy(hasAllFilesAccess = granted) }

        val state = _uiState.value
        if (state.isRunningDiagnostics) return

        // Priority 1: User-space USB Direct-Drive Engine (bypasses Android 17 FUSE/MediaProvider)
        if (state.settings.enableUsbDirectDrive) {
            val usbTarget = UsbDirectDriveManager.findConnectedDevice(getApplication())
            if (usbTarget != null) {
                val active = UsbDirectDriveManager.getActiveSession()
                if (active != null && active.target.deviceKey == usbTarget.deviceKey && state.isUsbDirectActive) {
                    if (forceReload || state.allPhotos.isEmpty()) {
                        loadUsbDirectSession(active)
                    }
                    return
                }
                val allowPermPrompt = forceReload || declinedUsbDeviceKey != usbTarget.deviceKey
                if (allowPermPrompt) {
                    mountAndLoadUsbDirect(requestPermission = true)
                    return
                }
            } else if (state.isUsbDirectActive) {
                UsbDirectDriveManager.releaseSession("device-absent")
                activeUsbDeviceKey = null
                _uiState.update {
                    it.copy(
                        isUsbDirectActive = false,
                        folderName = "",
                        allPhotos = emptyList(),
                        selectedKeys = emptySet(),
                        unsyncedXmpKeys = emptySet(),
                        previewPhotoKey = null,
                        compareMode = CompareModeState.Inactive,
                        pendingDeletePhotos = emptyList(),
                        pluginSnapshot = A7cPluginCardSnapshot.NoCard
                    )
                }
            }
        }

        // Priority 2: OS file:// removable storage (fallback when direct-drive is off / MTP / internal SD)
        if (granted) {
            val card = repo.detectRemovableCard()
            if (card != null) {
                val currentDir = _uiState.value.autoDir
                if (forceReload || currentDir?.absolutePath != card.scanDir.absolutePath || _uiState.value.allPhotos.isEmpty()) {
                    loadAutoDirectory(card.scanDir, card.label)
                }
                return
            } else {
                if (_uiState.value.autoDir != null) {
                    _uiState.update {
                        it.copy(
                            autoDir = null,
                            folderName = "",
                            allPhotos = emptyList(),
                            selectedKeys = emptySet(),
                            previewPhotoKey = null,
                            compareMode = CompareModeState.Inactive,
                            pendingDeletePhotos = emptyList(),
                            pluginSnapshot = A7cPluginCardSnapshot.NoCard
                        )
                    }
                }
            }
        }

        // Priority 3: Persisted SAF tree URI
        if (_uiState.value.treeUri == null && _uiState.value.autoDir == null && !_uiState.value.isUsbDirectActive) {
            val lastUri = repo.getLastTreeUri()
            if (lastUri != null && forceReload) {
                loadTreeDirectory(lastUri)
            }
        }
    }

    private fun mountAndLoadUsbDirect(requestPermission: Boolean) {
        if (usbMountJob?.isActive == true) return
        usbMountJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isScanning = true,
                    folderName = if (it.folderName.isBlank()) "正在连接 USB 直驱…" else it.folderName
                )
            }
            when (val res = UsbDirectDriveManager.mountOrReuse(getApplication(), requestPermissionIfNeeded = requestPermission)) {
                is UsbMountResult.Mounted -> {
                    declinedUsbDeviceKey = null
                    activeUsbDeviceKey = res.session.target.deviceKey
                    loadUsbDirectSession(res.session)
                }
                is UsbMountResult.PermissionDenied -> {
                    declinedUsbDeviceKey = res.target.deviceKey
                    _uiState.update {
                        it.copy(
                            isScanning = false,
                            isUsbDirectActive = false,
                            message = "未授予 USB 直驱权限，已回退系统挂载模式"
                        )
                    }
                    fallbackToSystemMountAfterUsbDecline()
                }
                is UsbMountResult.Failed -> {
                    _uiState.update {
                        it.copy(
                            isScanning = false,
                            isUsbDirectActive = false,
                            message = "USB 直驱连接失败：${res.reason}"
                        )
                    }
                    fallbackToSystemMountAfterUsbDecline()
                }
                UsbMountResult.NoDevice -> {
                    _uiState.update { it.copy(isScanning = false, isUsbDirectActive = false) }
                }
            }
        }
    }

    private fun fallbackToSystemMountAfterUsbDecline() {
        val granted = repo.hasAllFilesAccess()
        if (!granted) return
        detectJob?.cancel()
        detectJob = viewModelScope.launch {
            for (waitMs in listOf(300L, 1000L, 1200L)) {
                val card = repo.detectRemovableCard()
                if (card != null) {
                    loadAutoDirectory(card.scanDir, card.label)
                    return@launch
                }
                delay(waitMs)
            }
        }
    }

    private fun loadUsbDirectSession(session: UsbDirectSession) {
        warnedXmpWriteFailure = false
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUsbDirectActive = true,
                    autoDir = null,
                    treeUri = null,
                    folderName = session.displayLabel,
                    isScanning = true,
                    selectedKeys = emptySet(),
                    unsyncedXmpKeys = emptySet(),
                    previewPhotoKey = null,
                        compareMode = CompareModeState.Inactive,
                    pendingDeletePhotos = emptyList()
                )
            }
            val photos = repo.scanUsbDirectSession(session)
            _uiState.update {
                it.copy(
                    isScanning = false,
                    allPhotos = photos,
                    message = if (photos.isEmpty()) "未找到 JPG" else null
                )
            }
            refreshPluginCard()
        }
    }

    fun onUsbAttached() {
        OtgDiagnostics.log("USB", "收到 USB 设备接入广播")
        declinedUsbDeviceKey = null
        detectJob?.cancel()
        detectJob = viewModelScope.launch {
            delay(350L)
            if (_uiState.value.settings.enableUsbDirectDrive &&
                UsbDirectDriveManager.findConnectedDevice(getApplication()) != null
            ) {
                mountAndLoadUsbDirect(requestPermission = true)
                return@launch
            }
            for (waitMs in listOf(400L, 1000L, 1600L)) {
                delay(waitMs)
                val card = repo.detectRemovableCard()
                if (card != null) {
                    loadAutoDirectory(card.scanDir, card.label)
                    return@launch
                }
            }
            checkAutoDetect(forceReload = false)
        }
    }

    fun onMediaMounted() {
        if (UsbDirectDriveManager.isClaimingOrActive()) return
        OtgDiagnostics.log("USB", "收到系统存储卷挂载广播")
        detectJob?.cancel()
        detectJob = viewModelScope.launch {
            delay(300L)
            if (_uiState.value.settings.enableUsbDirectDrive &&
                UsbDirectDriveManager.findConnectedDevice(getApplication()) != null &&
                declinedUsbDeviceKey == null
            ) {
                mountAndLoadUsbDirect(requestPermission = true)
                return@launch
            }
            val card = repo.detectRemovableCard()
            if (card != null) {
                loadAutoDirectory(card.scanDir, card.label)
            }
        }
    }

    fun onUsbDeviceDetached() {
        OtgDiagnostics.log("USB", "收到 USB 物理拔出广播")
        detectJob?.cancel()
        usbMountJob?.cancel()
        declinedUsbDeviceKey = null
        val stillConnected = UsbDirectDriveManager.findConnectedDevice(getApplication())
        if (stillConnected == null || stillConnected.deviceKey != activeUsbDeviceKey) {
            UsbDirectDriveManager.releaseSession("usb-detached")
            activeUsbDeviceKey = null
            if (_uiState.value.isUsbDirectActive) {
                _uiState.update {
                    it.copy(
                        isUsbDirectActive = false,
                        folderName = "",
                        allPhotos = emptyList(),
                        selectedKeys = emptySet(),
                        unsyncedXmpKeys = emptySet(),
                        previewPhotoKey = null,
                        compareMode = CompareModeState.Inactive,
                        pendingDeletePhotos = emptyList(),
                        pluginSnapshot = A7cPluginCardSnapshot.NoCard
                    )
                }
            }
        }
        checkAutoDetect(forceReload = false)
    }

    fun onSystemMediaRemoved() {
        // Ignore expected MEDIA_UNMOUNTED / BAD_REMOVAL broadcasts caused by our own claimInterface(force=true)
        if (UsbDirectDriveManager.isClaimingOrActive()) return
        OtgDiagnostics.log("USB", "收到系统存储卷移除广播")
        detectJob?.cancel()
        checkAutoDetect(forceReload = false)
    }

    fun onDirectorySelected(uri: Uri) {
        UsbDirectDriveManager.releaseSession("manual-saf-pick")
        activeUsbDeviceKey = null
        repo.saveLastTreeUri(uri)
        loadTreeDirectory(uri)
    }

    fun refresh() {
        declinedUsbDeviceKey = null
        val state = _uiState.value
        if (state.settings.enableUsbDirectDrive &&
            UsbDirectDriveManager.findConnectedDevice(getApplication()) != null
        ) {
            mountAndLoadUsbDirect(requestPermission = true)
            return
        }
        val granted = repo.hasAllFilesAccess()
        if (granted) {
            val card = repo.detectRemovableCard()
            if (card != null) {
                loadAutoDirectory(card.scanDir, card.label)
                return
            }
        }
        val uri = state.treeUri
        if (uri != null) {
            loadTreeDirectory(uri)
        } else {
            checkAutoDetect(forceReload = true)
        }
    }

    private fun loadAutoDirectory(scanDir: File, label: String) {
        warnedXmpWriteFailure = false
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUsbDirectActive = false,
                    autoDir = scanDir,
                    treeUri = null,
                    folderName = label,
                    isScanning = true,
                    selectedKeys = emptySet(),
                    unsyncedXmpKeys = emptySet(),
                    previewPhotoKey = null,
                        compareMode = CompareModeState.Inactive,
                    pendingDeletePhotos = emptyList()
                )
            }
            val photos = repo.scanJpgFiles(scanDir)
            _uiState.update {
                it.copy(
                    isScanning = false,
                    allPhotos = photos,
                    message = if (photos.isEmpty()) "未找到 JPG" else null
                )
            }
            refreshPluginCard()
        }
    }

    private fun loadTreeDirectory(uri: Uri) {
        warnedXmpWriteFailure = false
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUsbDirectActive = false,
                    autoDir = null,
                    treeUri = uri,
                    folderName = repo.getFolderDisplayName(uri),
                    isScanning = true,
                    selectedKeys = emptySet(),
                    unsyncedXmpKeys = emptySet(),
                    previewPhotoKey = null,
                        compareMode = CompareModeState.Inactive,
                    pendingDeletePhotos = emptyList()
                )
            }
            val photos = repo.scanJpgPhotos(uri)
            _uiState.update {
                it.copy(
                    isScanning = false,
                    allPhotos = photos,
                    message = if (photos.isEmpty()) "未找到 JPG" else null
                )
            }
            refreshPluginCard()
        }
    }

    fun toggleSelect(photoKey: String) {
        _uiState.update { state ->
            val next = state.selectedKeys.toMutableSet()
            if (!next.add(photoKey)) {
                next.remove(photoKey)
            }
            state.copy(selectedKeys = next)
        }
    }

    fun toggleSelectGroup(group: PhotoDateGroup) {
        _uiState.update { state ->
            val groupKeys = group.photos.map { it.key }.toSet()
            val allSelected = groupKeys.isNotEmpty() && groupKeys.all { it in state.selectedKeys }
            val next = state.selectedKeys.toMutableSet()
            if (allSelected) {
                next.removeAll(groupKeys)
            } else {
                next.addAll(groupKeys)
            }
            state.copy(selectedKeys = next)
        }
    }

    fun toggleSelectPhotos(photos: List<SdPhoto>) {
        if (photos.isEmpty()) return
        _uiState.update { state ->
            val keys = photos.map { it.key }.toSet()
            val allSelected = keys.all { it in state.selectedKeys }
            val next = state.selectedKeys.toMutableSet()
            if (allSelected) {
                next.removeAll(keys)
            } else {
                next.addAll(keys)
            }
            state.copy(selectedKeys = next)
        }
    }

    fun selectAllVisible() {
        _uiState.update { state ->
            val visibleKeys = state.visiblePhotos.map { it.key }.toSet()
            val allSelected = visibleKeys.isNotEmpty() && visibleKeys.all { it in state.selectedKeys }
            state.copy(selectedKeys = if (allSelected) emptySet() else visibleKeys)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedKeys = emptySet()) }
    }

    fun setImportFilter(filter: ImportFilter) {
        _uiState.update { it.copy(importFilter = filter) }
    }

    fun resetFilters() {
        _uiState.update {
            it.copy(
                importFilter = ImportFilter.ALL,
                flagFilter = FlagFilter.ALL,
                selectedStarFilters = emptySet()
            )
        }
    }

    fun refreshImportedStatus() {
        val currentPhotos = _uiState.value.allPhotos
        if (currentPhotos.isEmpty()) return
        viewModelScope.launch {
            val liveImportedKeys = repo.syncImportedKeysWithGallery()
            _uiState.update { state ->
                var changed = false
                val updated = state.allPhotos.map { p ->
                    val isImp = p.key in liveImportedKeys
                    if (isImp != p.imported) {
                        changed = true
                        p.copy(imported = isImp)
                    } else {
                        p
                    }
                }
                if (changed) state.copy(allPhotos = updated) else state
            }
        }
    }

    fun openPreview(photoKey: String) {
        _uiState.update { it.copy(previewPhotoKey = photoKey) }
    }

    fun closePreview() {
        _uiState.update { it.copy(previewPhotoKey = null) }
    }

    fun startCompareFromPreview(anchorPhotoKey: String) {
        val state = _uiState.value
        if (state.visiblePhotos.size < 2) {
            showMessage("至少需要 2 张照片才能对比")
            return
        }
        _uiState.update {
            it.copy(
                previewPhotoKey = null,
                compareMode = CompareModeState.PickingSecond(anchorPhotoKey = anchorPhotoKey)
            )
        }
    }

    fun cancelComparePicking() {
        _uiState.update { state ->
            val picking = state.compareMode as? CompareModeState.PickingSecond ?: return@update state
            val anchorStillVisible = state.visiblePhotos.any { it.key == picking.anchorPhotoKey }
            state.copy(
                compareMode = CompareModeState.Inactive,
                previewPhotoKey = if (anchorStillVisible) picking.anchorPhotoKey else null
            )
        }
    }

    fun selectCompareSecondPhoto(secondPhotoKey: String) {
        _uiState.update { state ->
            val picking = state.compareMode as? CompareModeState.PickingSecond ?: return@update state
            if (secondPhotoKey == picking.anchorPhotoKey) return@update state
            state.copy(
                previewPhotoKey = null,
                compareMode = CompareModeState.Active(
                    topPhotoKey = picking.anchorPhotoKey,
                    bottomPhotoKey = secondPhotoKey,
                    focusedSlot = CompareFocusSlot.TOP
                )
            )
        }
    }

    fun startComparePair(topPhotoKey: String, bottomPhotoKey: String) {
        if (topPhotoKey == bottomPhotoKey) return
        _uiState.update { state ->
            state.copy(
                previewPhotoKey = null,
                compareMode = CompareModeState.Active(
                    topPhotoKey = topPhotoKey,
                    bottomPhotoKey = bottomPhotoKey,
                    focusedSlot = CompareFocusSlot.TOP
                )
            )
        }
    }

    fun setCompareFocusedSlot(slot: CompareFocusSlot) {
        _uiState.update { state ->
            val active = state.compareMode as? CompareModeState.Active ?: return@update state
            if (active.focusedSlot == slot) return@update state
            state.copy(compareMode = active.copy(focusedSlot = slot))
        }
    }

    fun swapComparePhotos() {
        _uiState.update { state ->
            val active = state.compareMode as? CompareModeState.Active ?: return@update state
            state.copy(
                compareMode = active.copy(
                    topPhotoKey = active.bottomPhotoKey,
                    bottomPhotoKey = active.topPhotoKey,
                    focusedSlot = CompareFocusSlot.TOP
                )
            )
        }
    }

    fun stepCompareBottomPhoto(delta: Int) {
        _uiState.update { state ->
            val active = state.compareMode as? CompareModeState.Active ?: return@update state
            val allVisible = state.visiblePhotos.ifEmpty { state.allPhotos }
            val exifHints = allVisible.mapNotNull { photo ->
                OtgThumbnailLoader.getCachedMetadata(photo)?.let { meta ->
                    photo.key to com.cardpick.app.data.BurstExifHint(
                        isContinuousBurst = meta.isContinuousBurst,
                        sequenceNumber = meta.burstSequenceNumber
                    )
                }
            }.toMap()
            val candidatePool = com.cardpick.app.data.BurstTimeGrouper.resolveCompareCandidatePool(
                allVisiblePhotos = allVisible,
                topPhotoKey = active.topPhotoKey,
                bottomPhotoKey = active.bottomPhotoKey,
                mode = state.settings.burstDetectionMode,
                exifHints = exifHints
            ).photos
            val nextBottomKey = CompareSyncMath.stepCandidateKey(
                photoKeys = candidatePool.map { it.key },
                anchorKey = active.topPhotoKey,
                currentBottomKey = active.bottomPhotoKey,
                delta = delta
            ) ?: return@update state
            if (nextBottomKey == active.bottomPhotoKey) return@update state
            state.copy(
                compareMode = active.copy(
                    bottomPhotoKey = nextBottomKey
                )
            )
        }
    }

    fun exitCompareMode(returnToPhotoKey: String? = null) {
        _uiState.update { state ->
            val targetKey = returnToPhotoKey?.takeIf { key ->
                state.visiblePhotos.any { it.key == key }
            }
            state.copy(
                compareMode = CompareModeState.Inactive,
                previewPhotoKey = targetKey
            )
        }
    }

    fun importSingle(photo: SdPhoto) {
        importList(listOf(photo), clearCurrentSelection = false)
    }

    fun importSelected() {
        val state = _uiState.value
        val targets = state.allPhotos.filter { it.key in state.selectedKeys }
        if (targets.isEmpty()) return
        importList(targets, clearCurrentSelection = true)
    }

    private fun importList(targets: List<SdPhoto>, clearCurrentSelection: Boolean) {
        if (_uiState.value.isBusy || targets.isEmpty()) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImporting = true,
                    importCompleted = 0,
                    importTotal = targets.size
                )
            }
            val result = repo.importPhotosToGallery(targets) { done, total ->
                _uiState.update { it.copy(importCompleted = done, importTotal = total) }
            }
            val importedKeys = repo.syncImportedKeysWithGallery()
            _uiState.update { current ->
                val refreshed = current.allPhotos.map { p ->
                    p.copy(imported = p.key in importedKeys)
                }
                val msg = if (result.failedCount == 0) {
                    "已导入 ${result.successCount} 张"
                } else {
                    "已导入 ${result.successCount} 张，失败 ${result.failedCount} 张"
                }
                current.copy(
                    isImporting = false,
                    allPhotos = refreshed,
                    selectedKeys = if (clearCurrentSelection) emptySet() else current.selectedKeys,
                    message = msg
                )
            }
        }
    }

    fun requestDeleteSelected() {
        val state = _uiState.value
        if (state.isBusy) return
        val targets = state.allPhotos.filter { it.key in state.selectedKeys }
        if (targets.isEmpty()) return
        _uiState.update { it.copy(pendingDeletePhotos = targets) }
    }

    fun requestDeleteSingle(photo: SdPhoto) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(pendingDeletePhotos = listOf(photo)) }
    }

    fun dismissDeleteDialog() {
        _uiState.update { it.copy(pendingDeletePhotos = emptyList()) }
    }

    fun confirmDelete() {
        val state = _uiState.value
        val targets = state.pendingDeletePhotos
        if (state.isBusy || targets.isEmpty()) return
        val deleteRelated = state.settings.linkedDeleteRelated

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingDeletePhotos = emptyList(),
                    isDeleting = true,
                    deleteCompleted = 0,
                    deleteTotal = targets.size
                )
            }

            val result = repo.deletePhotosFromCard(targets, deleteRelatedFiles = deleteRelated) { done, total ->
                _uiState.update { it.copy(deleteCompleted = done, deleteTotal = total) }
            }

            _uiState.update { current ->
                val oldVisible = current.visiblePhotos
                val oldPreviewKey = current.previewPhotoKey
                val oldPreviewIndex = if (oldPreviewKey != null) {
                    oldVisible.indexOfFirst { it.key == oldPreviewKey }
                } else {
                    -1
                }

                val remainingAll = current.allPhotos.filterNot { it.key in result.deletedKeys }
                val updatedState = current.copy(
                    isDeleting = false,
                    allPhotos = remainingAll,
                    selectedKeys = current.selectedKeys - result.deletedKeys,
                    unsyncedXmpKeys = current.unsyncedXmpKeys - result.deletedKeys
                )
                val remainingVisible = updatedState.visiblePhotos

                val (nextCompareMode, compareFallbackPreviewKey) = when (val cm = current.compareMode) {
                    CompareModeState.Inactive -> cm to null
                    is CompareModeState.PickingSecond -> {
                        if (cm.anchorPhotoKey in result.deletedKeys || remainingVisible.size < 2) {
                            CompareModeState.Inactive to null
                        } else {
                            cm to null
                        }
                    }
                    is CompareModeState.Active -> {
                        val topDel = cm.topPhotoKey in result.deletedKeys
                        val botDel = cm.bottomPhotoKey in result.deletedKeys
                        when {
                            !topDel && !botDel -> cm to null
                            topDel && !botDel -> {
                                val survivor = cm.bottomPhotoKey.takeIf { k -> remainingVisible.any { it.key == k } }
                                CompareModeState.Inactive to survivor
                            }
                            !topDel && botDel -> {
                                val survivor = cm.topPhotoKey.takeIf { k -> remainingVisible.any { it.key == k } }
                                CompareModeState.Inactive to survivor
                            }
                            else -> CompareModeState.Inactive to null
                        }
                    }
                }

                val nextPreviewKey = compareFallbackPreviewKey ?: when {
                    oldPreviewKey == null -> null
                    oldPreviewKey !in result.deletedKeys -> oldPreviewKey
                    remainingVisible.isEmpty() -> null
                    oldPreviewIndex >= 0 -> remainingVisible[oldPreviewIndex.coerceAtMost(remainingVisible.lastIndex)].key
                    else -> remainingVisible.first().key
                }

                val msg = buildDeleteMessage(
                    deletedPhotos = result.deletedPhotos,
                    deletedRawFiles = result.deletedRawFiles,
                    deletedSidecarFiles = result.deletedSidecarFiles,
                    failedPhotos = result.failedPhotos,
                    isAutoDirMode = current.autoDir != null || current.isUsbDirectActive
                )

                updatedState.copy(
                    previewPhotoKey = nextPreviewKey,
                    compareMode = nextCompareMode,
                    message = msg
                )
            }
        }
    }

    private fun buildDeleteMessage(
        deletedPhotos: Int,
        deletedRawFiles: Int,
        deletedSidecarFiles: Int,
        failedPhotos: Int,
        isAutoDirMode: Boolean
    ): String {
        if (deletedPhotos == 0 && failedPhotos > 0) {
            return if (isAutoDirMode) {
                "删除失败，请检查 SD 卡写保护或改用「手动选目录」授权"
            } else {
                "删除失败，请重新选择目录并授予写入权限"
            }
        }

        val extras = buildList {
            if (deletedRawFiles > 0) add("$deletedRawFiles 个 RAW")
            if (deletedSidecarFiles > 0) add("$deletedSidecarFiles 个关联文件")
        }

        val successPart = if (extras.isEmpty()) {
            "已删除 $deletedPhotos 张照片"
        } else {
            "已删除 $deletedPhotos 张照片及 ${extras.joinToString("、")}"
        }

        return if (failedPhotos > 0) {
            "$successPart，失败 $failedPhotos 张"
        } else {
            successPart
        }
    }


    fun runOtgDiagnostics() {
        val state = _uiState.value
        if (state.isRunningDiagnostics) return
        diagJob?.cancel()
        diagJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningDiagnostics = true,
                    diagProgress = "正在准备诊断测试…",
                    diagReport = ""
                )
            }
            val report = OtgDiagnostics.runDiagnosticSuite(
                context = getApplication(),
                photos = state.allPhotos,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                onProgress = { msg ->
                    _uiState.update { it.copy(diagProgress = msg) }
                }
            )
            _uiState.update {
                it.copy(
                    isRunningDiagnostics = false,
                    diagProgress = "诊断完成",
                    diagReport = report
                )
            }
        }
    }

    fun runUsbRawProbe(mode: UsbProbeMode) {
        if (_uiState.value.isRunningDiagnostics) return
        diagJob?.cancel()
        // Release active direct-drive session so probe gets exclusive USB access
        val hadDirectSession = _uiState.value.isUsbDirectActive
        if (hadDirectSession) {
            UsbDirectDriveManager.releaseSession("probe-run")
        }
        diagJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningDiagnostics = true,
                    diagProgress = "正在扫描 USB 设备…",
                    diagReport = ""
                )
            }
            try {
                val report = UsbRawProbe.runDirectUsbProbe(
                    context = getApplication(),
                    mode = mode,
                    onProgress = { msg ->
                        _uiState.update { it.copy(diagProgress = msg) }
                    }
                )
                _uiState.update {
                    it.copy(
                        isRunningDiagnostics = false,
                        diagProgress = "压测完成",
                        diagReport = report
                    )
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                _uiState.update {
                    it.copy(
                        isRunningDiagnostics = false,
                        diagProgress = "已停止",
                        diagReport = if (it.diagReport.isBlank()) "已手动停止 USB 直驱压测。" else it.diagReport
                    )
                }
            } finally {
                if (hadDirectSession && _uiState.value.settings.enableUsbDirectDrive) {
                    delay(300L)
                    mountAndLoadUsbDirect(requestPermission = false)
                }
            }
        }
    }

    fun cancelDiagnostics() {
        diagJob?.cancel()
        diagJob = null
        _uiState.update {
            it.copy(
                isRunningDiagnostics = false,
                diagProgress = "已停止"
            )
        }
    }

    fun resolvePickedFileName(uri: Uri): String? = pluginRepo.resolveDisplayNameFromUri(uri)

    fun refreshPluginCard() {
        val state = _uiState.value
        if (state.isRunningDiagnostics) return
        pluginRefreshJob?.cancel()
        pluginRefreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPluginCard = true) }
            val snapshot = pluginRepo.inspectCard(
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
            _uiState.update {
                it.copy(
                    pluginSnapshot = snapshot,
                    isLoadingPluginCard = false
                )
            }
        }
    }

    fun toggleA7cSafeMode(enableSafeMode: Boolean) {
        val state = _uiState.value
        if (state.isBusy) return
        val label = if (enableSafeMode) "正在写入 A7C_OFF…" else "正在移除 A7C_OFF…"
        runPluginWriteOperation(label) {
            pluginRepo.setSafeMode(
                enableSafeMode = enableSafeMode,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
        }
    }

    fun createMissingPluginDirs() {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation("正在创建缺失目录…") {
            pluginRepo.createMissingDirectories(
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
        }
    }

    fun importPluginMod(sourceUri: Uri, rawFileName: String, overwrite: Boolean) {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation("正在写入 $rawFileName…") {
            pluginRepo.importModFile(
                sourceUri = sourceUri,
                rawFileName = rawFileName,
                overwrite = overwrite,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
        }
    }

    fun deletePluginMod(fileName: String) {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation("正在删除 $fileName…") {
            pluginRepo.deleteModFile(
                fileName = fileName,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
        }
    }

    fun importPluginBin(targetDirName: String, sourceUri: Uri, rawFileName: String, overwrite: Boolean) {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation("正在写入 $targetDirName/$rawFileName…") {
            pluginRepo.importBinFile(
                targetDirName = targetDirName,
                sourceUri = sourceUri,
                rawFileName = rawFileName,
                overwrite = overwrite,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
        }
    }

    fun renamePluginBin(targetDirName: String, oldName: String, newNameInput: String) {
        val state = _uiState.value
        if (state.isBusy) return
        val existingNames = if (targetDirName.equals(A7cPluginProtocol.ZVC_DIR, ignoreCase = true)) {
            state.pluginSnapshot.zvcFiles.map { it.name }
        } else {
            state.pluginSnapshot.soundFiles.map { it.name }
        }
        runPluginWriteOperation("正在重命名…") {
            pluginRepo.renameBinFile(
                targetDirName = targetDirName,
                oldName = oldName,
                newNameInput = newNameInput,
                existingNames = existingNames,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
        }
    }

    fun deletePluginBin(targetDirName: String, fileName: String) {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation("正在删除 $fileName…") {
            pluginRepo.deleteBinFile(
                targetDirName = targetDirName,
                fileName = fileName,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
        }
    }

    fun checkA7cPluginUpdate() {
        val state = _uiState.value
        if (state.isCheckingPluginUpdate || state.isPluginBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCheckingPluginUpdate = true,
                    pluginUpdateError = null
                )
            }
            val res = A7cPluginUpdater.fetchLatestRelease(
                customMirrorPrefix = state.settings.githubMirrorPrefix
            )
            res.onSuccess { release ->
                _uiState.update {
                    it.copy(
                        isCheckingPluginUpdate = false,
                        remotePluginRelease = release,
                        pluginUpdateError = null,
                        message = "检测到最新版本 ${release.tagName}（${release.sourceLabel}）"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCheckingPluginUpdate = false,
                        pluginUpdateError = err.message ?: "检查更新失败，请检查网络连接"
                    )
                }
            }
        }
    }

    fun installA7cPluginUpdate(includeOptionalSoftSkin: Boolean) {
        val state = _uiState.value
        val release = state.remotePluginRelease ?: return
        if (state.isBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPluginBusy = true,
                    pluginBusyLabel = "正在通过国内加速下载 ${release.tagName}…",
                    pluginUpdateError = null
                )
            }
            val downloadRes = A7cPluginUpdater.downloadAndVerifyModPackages(
                release = release,
                includeOptionalSoftSkin = includeOptionalSoftSkin,
                customMirrorPrefix = state.settings.githubMirrorPrefix,
                onProgress = { progressMsg ->
                    _uiState.update { it.copy(pluginBusyLabel = progressMsg) }
                }
            )
            val bundle = downloadRes.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isPluginBusy = false,
                        pluginBusyLabel = "",
                        pluginUpdateError = err.message ?: "下载或校验失败",
                        message = err.message ?: "下载或校验失败"
                    )
                }
                return@launch
            }

            _uiState.update {
                it.copy(pluginBusyLabel = "SHA-256 校验通过，正在写入 ${bundle.modFiles.size} 个 .mod 到 SD 卡…")
            }
            val writeRes = pluginRepo.importModBytesBatch(
                modFiles = bundle.modFiles,
                tagLabel = bundle.tagName,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
            _uiState.update { current ->
                current.copy(
                    isPluginBusy = false,
                    pluginBusyLabel = "",
                    pluginSnapshot = writeRes.snapshot ?: current.pluginSnapshot,
                    message = if (writeRes.success) {
                        "${writeRes.message} · ${bundle.sourceLabel}"
                    } else {
                        writeRes.message
                    }
                )
            }
        }
    }

    private fun runPluginWriteOperation(
        busyLabel: String,
        action: suspend () -> com.cardpick.app.data.PluginOperationResult
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPluginBusy = true, pluginBusyLabel = busyLabel) }
            val result = action()
            _uiState.update { current ->
                current.copy(
                    isPluginBusy = false,
                    pluginBusyLabel = "",
                    pluginSnapshot = result.snapshot ?: current.pluginSnapshot,
                    message = result.message
                )
            }
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(message = msg) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
