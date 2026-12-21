package com.cardpick.app.ui

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cardpick.app.R
import com.cardpick.app.data.A7cAssetLibraryStore
import com.cardpick.app.data.A7cAssetLibraryWriter
import com.cardpick.app.data.AssetLibraryWriteResult
import com.cardpick.app.data.AppStrings
import com.cardpick.app.data.A7cLookLogParser
import com.cardpick.app.data.A7cLookLogSnapshot
import com.cardpick.app.data.A7cLookLogStore
import com.cardpick.app.data.A7cLookMatch
import com.cardpick.app.data.A7cModVersionComparison
import com.cardpick.app.data.A7cModsBackupMeta
import com.cardpick.app.data.A7cModsBackupStore
import com.cardpick.app.data.A7cOnlineZvcPack
import com.cardpick.app.data.A7cPluginCardSnapshot
import com.cardpick.app.data.A7cPluginProtocol
import com.cardpick.app.data.A7cPluginRepository
import com.cardpick.app.data.A7cPluginUpdateParser
import com.cardpick.app.data.A7cPluginUpdater
import com.cardpick.app.data.A7cRemoteRelease
import com.cardpick.app.data.ApkVerifyStatus
import com.cardpick.app.data.AppApkDownloadResult
import com.cardpick.app.data.AppReleaseInfo
import com.cardpick.app.data.AppSettings
import com.cardpick.app.data.AppSettingsStore
import com.cardpick.app.data.AppUpdateCheckResult
import com.cardpick.app.data.AppUpdateFileHelper
import com.cardpick.app.data.AppUpdatePolicy
import com.cardpick.app.data.AppUpdater
import com.cardpick.app.data.AssetLibraryItem
import com.cardpick.app.data.AssetLibraryScanResult
import com.cardpick.app.data.FlagFilter
import com.cardpick.app.data.ImportFilter
import com.cardpick.app.data.OtgDiagnostics
import com.cardpick.app.data.OtgFallbackAdvisor
import com.cardpick.app.data.OtgFallbackRecommendation
import com.cardpick.app.data.OtgHealthLevel
import com.cardpick.app.data.OtgHealthMode
import com.cardpick.app.data.OtgHealthRecord
import com.cardpick.app.data.OtgHealthVerdict
import com.cardpick.app.data.OtgThumbnailLoader
import com.cardpick.app.data.PhotoDateGroup
import com.cardpick.app.data.PhotoEvaluation
import com.cardpick.app.data.PhotoFlag
import com.cardpick.app.data.PhotoMetadata
import com.cardpick.app.data.PhotoRepository
import com.cardpick.app.data.PhotoWatermarkRenderer
import com.cardpick.app.data.PortraitQualityScorer
import com.cardpick.app.data.SdPhoto
import com.cardpick.app.data.SystemOtgHealthChecker
import com.cardpick.app.data.UsbDirectDriveManager
import com.cardpick.app.data.UsbDirectSession
import com.cardpick.app.data.UsbDirectWriteEngine
import com.cardpick.app.data.UsbMountResult
import com.cardpick.app.data.UsbProbeMode
import com.cardpick.app.data.UsbRawProbe
import com.cardpick.app.data.VolumeKeyAction
import com.cardpick.app.data.WatermarkExportMode
import com.cardpick.app.data.WatermarkStyle
import com.cardpick.app.data.extractVolumeIdFromMountPath
import com.cardpick.app.data.extractVolumeIdFromSafDocId
import com.cardpick.app.data.groupPhotosByDate
import com.cardpick.app.data.restoreUnsyncedKeys
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class CompareFocusSlot {
    TOP,
    BOTTOM
}

enum class CompareOrigin {
    FROM_PREVIEW,
    FROM_BURST
}

sealed interface CompareModeState {
    data object Inactive : CompareModeState
    data class PickingSecond(val anchorPhotoKey: String) : CompareModeState
    data class Active(
        val topPhotoKey: String,
        val bottomPhotoKey: String,
        val focusedSlot: CompareFocusSlot = CompareFocusSlot.TOP,
        val origin: CompareOrigin = CompareOrigin.FROM_PREVIEW,
        val originBurstGroupId: String? = null,
        val scopedPoolKeys: List<String>? = null
    ) : CompareModeState
}

data class PendingPluginUpdatePlan(
    val tagName: String,
    val selectedOptionalModNames: Set<String>,
    val modulesToUpdate: List<String>,
    val obsoleteExtraMods: List<String>,
    val optionalSoftSkinOnCard: Boolean,
    val willBackupCurrentCount: Int
)

sealed interface OtgHealthUiState {
    data object Idle : OtgHealthUiState
    data class Running(
        val mode: OtgHealthMode,
        val stage: String,
        val percent: Int,
        val label: String
    ) : OtgHealthUiState
    data class Done(
        val verdict: OtgHealthVerdict,
        val switchedFromDirectNote: Boolean = false
    ) : OtgHealthUiState
}

enum class DiagReportKind {
    NONE,
    OTG_BENCHMARK,
    USB_RAW_PROBE
}

enum class AppUpdateSecurityReason {
    MISSING_CHECKSUM,
    CHECKSUM_MISMATCH
}

sealed interface AppUpdateStage {
    data object Idle : AppUpdateStage
    data object Checking : AppUpdateStage
    data class Available(val release: AppReleaseInfo) : AppUpdateStage
    data class Downloading(
        val release: AppReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val sourceLabel: String
    ) : AppUpdateStage
    data class Verifying(val release: AppReleaseInfo) : AppUpdateStage
    data class ReadyToInstall(
        val release: AppReleaseInfo,
        val apkFilePath: String,
        val sourceLabel: String,
        val justGrantedPermission: Boolean = false
    ) : AppUpdateStage
    data class AwaitingInstallPermission(
        val release: AppReleaseInfo,
        val apkFilePath: String,
        val sourceLabel: String
    ) : AppUpdateStage
    data class SecurityBlocked(
        val release: AppReleaseInfo,
        val reason: AppUpdateSecurityReason,
        val detail: String = ""
    ) : AppUpdateStage
    data class Error(
        val message: String,
        val release: AppReleaseInfo? = null,
        val isRateLimited: Boolean = false
    ) : AppUpdateStage
}

data class AppUpdateUiState(
    val stage: AppUpdateStage = AppUpdateStage.Idle,
    val showDialog: Boolean = false,
    val isSilentTrigger: Boolean = false,
    val availableRelease: AppReleaseInfo? = null
) {
    val isChecking: Boolean get() = stage is AppUpdateStage.Checking
    val isDownloading: Boolean
        get() = stage is AppUpdateStage.Downloading || stage is AppUpdateStage.Verifying
    val hasAvailableUpdate: Boolean get() = availableRelease != null
}

data class CardPickUiState(
    val hasAllFilesAccess: Boolean = false,
    val isUsbDirectActive: Boolean = false,
    val hasSonyAvfInfo: Boolean = false,
    val autoDir: File? = null,
    val treeUri: Uri? = null,
    val folderName: String = "",
    val isScanning: Boolean = false,
    val allPhotos: List<SdPhoto> = emptyList(),
    val selectedKeys: Set<String> = emptySet(),
    val importFilter: ImportFilter = ImportFilter.ALL,
    val flagFilter: FlagFilter = FlagFilter.ALL,
    val selectedStarFilters: Set<Int> = emptySet(),
    val lookLogSnapshot: A7cLookLogSnapshot? = null,
    val selectedLookFilter: String? = null,
    val previewPhotoKey: String? = null,
    val compareMode: CompareModeState = CompareModeState.Inactive,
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
    val stagedDeleteKeys: Set<String> = emptySet(),
    val showDirectCommitSheet: Boolean = false,
    val pendingDeletePhotos: List<SdPhoto> = emptyList(),
    val isRunningDiagnostics: Boolean = false,
    val diagProgress: String = "",
    val diagReport: String = "",
    val diagReportKind: DiagReportKind = DiagReportKind.NONE,
    val otgHealthState: OtgHealthUiState = OtgHealthUiState.Idle,
    val lastOtgHealthRecord: OtgHealthRecord? = null,
    val pluginSnapshot: A7cPluginCardSnapshot = A7cPluginCardSnapshot.NoCard,
    val isLoadingPluginCard: Boolean = false,
    val isPluginBusy: Boolean = false,
    val pluginBusyLabel: String = "",
    val remotePluginRelease: A7cRemoteRelease? = null,
    val isCheckingPluginUpdate: Boolean = false,
    val pluginUpdateError: String? = null,
    val pluginLocalRecordedTag: String? = null,
    val pluginBackupMeta: A7cModsBackupMeta? = null,
    val pluginChecksumMirrorConfirmed: Boolean = false,
    val pluginModComparison: A7cModVersionComparison? = null,
    val pluginPendingUpdatePlan: PendingPluginUpdatePlan? = null,
    val assetLibraryScan: AssetLibraryScanResult? = null,
    val isLoadingAssetLibrary: Boolean = false,
    val appUpdateState: AppUpdateUiState = AppUpdateUiState(),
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
    val stagedDeleteCount: Int get() = stagedDeleteKeys.size
    val stagedDeletePhotos: List<SdPhoto>
        get() = if (stagedDeleteKeys.isEmpty()) emptyList() else allPhotos.filter { it.key in stagedDeleteKeys }
    val unstagedRejectedCount: Int
        get() = if (!isUsbDirectActive || !settings.enableRatingTools) {
            0
        } else {
            allPhotos.count { it.flag == PhotoFlag.REJECTED && it.key !in stagedDeleteKeys }
        }
    val effectivePendingXmpCount: Int
        get() = if (isUsbDirectActive && settings.enableRatingTools && settings.syncRatingToXmp) {
            (unsyncedXmpKeys - stagedDeleteKeys).size
        } else {
            0
        }
    val hasPendingDirectCommit: Boolean
        get() = isUsbDirectActive && (effectivePendingXmpCount > 0 || stagedDeleteKeys.isNotEmpty())
    val pendingCommitSummary: String
        get() = when {
            effectivePendingXmpCount > 0 && stagedDeleteCount > 0 ->
                AppStrings.get(
                    R.string.summary_pending_both,
                    "$effectivePendingXmpCount 项评价 · $stagedDeleteCount 张待删",
                    effectivePendingXmpCount,
                    stagedDeleteCount
                )
            effectivePendingXmpCount > 0 ->
                AppStrings.get(R.string.summary_pending_xmp, "$effectivePendingXmpCount 项评价", effectivePendingXmpCount)
            stagedDeleteCount > 0 ->
                AppStrings.get(R.string.summary_pending_del, "$stagedDeleteCount 张待删", stagedDeleteCount)
            else -> ""
        }

    val availableLooks: List<String>
        get() = lookLogSnapshot?.distinctActiveLookNames.orEmpty()

    val hasActiveFilters: Boolean
        get() = importFilter != ImportFilter.ALL ||
            selectedLookFilter != null ||
            (settings.enableRatingTools && (flagFilter != FlagFilter.ALL || selectedStarFilters.isNotEmpty()))

    val visiblePhotos: List<SdPhoto> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        computeVisiblePhotos(
            allPhotos = allPhotos,
            importFilter = importFilter,
            flagFilter = flagFilter,
            selectedStarFilters = selectedStarFilters,
            selectedLookFilter = selectedLookFilter,
            lookLogSnapshot = lookLogSnapshot,
            enableRatingTools = settings.enableRatingTools
        )
    }

    val groupedPhotos: List<PhotoDateGroup> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        groupPhotosByDate(visiblePhotos)
    }
}

internal fun computeVisiblePhotos(
    allPhotos: List<SdPhoto>,
    importFilter: ImportFilter,
    flagFilter: FlagFilter,
    selectedStarFilters: Set<Int>,
    selectedLookFilter: String?,
    lookLogSnapshot: A7cLookLogSnapshot?,
    enableRatingTools: Boolean
): List<SdPhoto> {
    val lookEntries = lookLogSnapshot?.entries.orEmpty()
    val activeLook = selectedLookFilter
    return allPhotos.filter { photo ->
        when (importFilter) {
            ImportFilter.ALL -> Unit
            ImportFilter.NOT_IMPORTED -> if (photo.imported) return@filter false
            ImportFilter.IMPORTED -> if (!photo.imported) return@filter false
        }
        if (activeLook != null) {
            val matched = A7cLookLogParser.matchByLastModifiedMillis(lookEntries, photo.lastModified)
            if (matched == null || !matched.lookName.equals(activeLook, ignoreCase = true)) {
                return@filter false
            }
        }
        if (!enableRatingTools) return@filter true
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
}

class CardPickViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = PhotoRepository(application.applicationContext)
    private val pluginRepo = A7cPluginRepository(application.applicationContext, repo)
    private val pluginBackupStore = A7cModsBackupStore(application.applicationContext)
    private val assetLibraryStore = A7cAssetLibraryStore(application.applicationContext)
    private val assetLibraryWriter = A7cAssetLibraryWriter(application.applicationContext, assetLibraryStore)
    private val settingsStore = AppSettingsStore(application.applicationContext)

    private val _uiState = MutableStateFlow(CardPickUiState(settings = settingsStore.load()))
    val uiState: StateFlow<CardPickUiState> = _uiState.asStateFlow()

    private val _volumeNavigateEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
    val volumeNavigateEvents: SharedFlow<Int> = _volumeNavigateEvents.asSharedFlow()

    private val _fallbackRecommendationEvents = MutableSharedFlow<OtgFallbackRecommendation>(extraBufferCapacity = 2)
    val fallbackRecommendationEvents: SharedFlow<OtgFallbackRecommendation> = _fallbackRecommendationEvents.asSharedFlow()

    private val fallbackAdvisor = OtgFallbackAdvisor()

    private var detectJob: Job? = null
    private var usbMountJob: Job? = null
    private var loadSourceJob: Job? = null
    private var loadGeneration: Long = 0L
    private var fallbackTimeoutJob: Job? = null
    private var diagJob: Job? = null
    private var otgHealthJob: Job? = null
    private var pluginRefreshJob: Job? = null
    private var pluginRefreshGeneration: Long = 0L
    private var lookLogJob: Job? = null
    private val directXmpBatchLock = Any()
    private val pendingDirectXmpKeys = LinkedHashSet<String>()
    private val directXmpEvalRevisions = HashMap<String, Long>()
    private var directXmpRevisionSeq = 0L
    private var directXmpBatchSessionId: Long? = null
    private var directXmpBatchVolumeId: String? = null
    private var directXmpBatchJob: Job? = null
    private var warnedXmpWriteFailure = false
    private var declinedUsbDeviceKey: String? = null
    private var activeUsbDeviceKey: String? = null
    private var lastObservedUsbDeviceKey: String? = null
    private var hadPendingCommitOnBackground: Boolean = false
    private var appUpdateCheckJob: Job? = null
    private var appUpdateDownloadJob: Job? = null
    private var hasAttemptedSilentUpdateCheck: Boolean = false

    init {
        AppStrings.init(application.applicationContext)
        refreshLastOtgHealthRecord()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    AppUpdater.cleanupStaleApksOnStartup(getApplication(), currentAppVersionName())
                }
            }
            delay(1_500L)
            maybeRunSilentAppUpdateCheck()
        }
        viewModelScope.launch {
            OtgThumbnailLoader.anomalyEvents.collect { event ->
                val state = _uiState.value
                if (state.settings.enableUsbDirectDrive || state.otgHealthState is OtgHealthUiState.Running) {
                    return@collect
                }
                val devKey = currentUsbDeviceKeyOrFallback()
                val rec = fallbackAdvisor.onReadAnomaly(
                    deviceKey = devKey,
                    isFileScheme = event.uri.scheme == "file",
                    isDirectDriveEnabled = state.settings.enableUsbDirectDrive,
                    isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                )
                if (rec != null) {
                    emitFallbackRecommendation(rec)
                }
            }
        }
        checkAutoDetect(forceReload = true)
    }

    private fun currentUsbDeviceKeyOrFallback(): String {
        val dev = UsbDirectDriveManager.findConnectedDevice(getApplication())
        if (dev != null) {
            lastObservedUsbDeviceKey = dev.deviceKey
            return dev.deviceKey
        }
        return lastObservedUsbDeviceKey ?: "usb_default"
    }

    private fun resolveCurrentVolumeId(state: CardPickUiState = _uiState.value): String? {
        if (state.isUsbDirectActive) {
            return UsbDirectDriveManager.getActiveSession()?.volumeId
        }
        state.treeUri?.let { uri ->
            val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            extractVolumeIdFromSafDocId(docId)?.let { return it }
        }
        state.autoDir?.let { dir ->
            extractVolumeIdFromMountPath(dir.absolutePath)?.let { return it }
        }
        return null
    }

    private fun emitFallbackRecommendation(rec: OtgFallbackRecommendation) {
        OtgDiagnostics.log("OTG-ADVISOR", "被动兜底推荐开启直驱: reason=${rec.reason} dev=${rec.deviceKey}")
        _fallbackRecommendationEvents.tryEmit(rec)
    }

    fun enableUsbDirectDriveFromRecommendation() {
        val current = _uiState.value.settings
        if (!current.enableUsbDirectDrive) {
            updateSettings(current.copy(enableUsbDirectDrive = true))
        }
    }

    fun onAppBackgrounded() {
        val state = _uiState.value
        hadPendingCommitOnBackground = state.hasPendingDirectCommit
        flushPendingDirectXmpBatchNow()
        if (!state.isBusy) {
            detectJob?.cancel()
            fallbackTimeoutJob?.cancel()
        }
    }

    fun onAppResumed() {
        val state = _uiState.value
        val updateStage = state.appUpdateState.stage
        if (updateStage is AppUpdateStage.AwaitingInstallPermission &&
            AppUpdater.canRequestPackageInstalls(getApplication())
        ) {
            val cached = File(updateStage.apkFilePath)
            val nextStage = if (cached.exists() && cached.isFile && cached.length() > 0L) {
                AppUpdateStage.ReadyToInstall(
                    release = updateStage.release,
                    apkFilePath = updateStage.apkFilePath,
                    sourceLabel = updateStage.sourceLabel,
                    justGrantedPermission = true
                )
            } else {
                AppUpdateStage.Available(updateStage.release)
            }
            _uiState.update { cur ->
                cur.copy(
                    appUpdateState = cur.appUpdateState.copy(
                        stage = nextStage,
                        showDialog = true
                    )
                )
            }
        }
        if (state.isUsbDirectActive && !state.isBusy) {
            val expectedSessionId = UsbDirectDriveManager.getActiveSession()?.sessionId
            if (expectedSessionId != null) {
                viewModelScope.launch {
                    val alive = UsbDirectDriveManager.probeActiveSessionHealth(expectedSessionId)
                    val latest = _uiState.value
                    val activeNow = UsbDirectDriveManager.getActiveSession()
                    val stillSameOrGone = activeNow == null || activeNow.sessionId == expectedSessionId
                    if (!alive && latest.isUsbDirectActive && !latest.isBusy && stillSameOrGone) {
                        onUsbDeviceDetached(forceResetDirectSession = true)
                    }
                }
            }
        }
        if (!hadPendingCommitOnBackground) return
        hadPendingCommitOnBackground = false
        if (state.hasPendingDirectCommit && !state.isBusy) {
            val summary = state.pendingCommitSummary
            if (summary.isNotBlank()) {
                showMessage(AppStrings.get(R.string.snack_uncommitted_changes, "还有 $summary 尚未提交到 SD 卡", summary))
            }
        }
    }

    private fun cancelDirectXmpDebounceJobs(keys: Collection<String>? = null): Set<String> {
        return synchronized(directXmpBatchLock) {
            if (keys == null) {
                val cancelled = pendingDirectXmpKeys.toSet()
                directXmpBatchJob?.cancel()
                directXmpBatchJob = null
                pendingDirectXmpKeys.clear()
                directXmpBatchSessionId = null
                directXmpBatchVolumeId = null
                cancelled
            } else {
                val targetSet = keys.toSet()
                val cancelled = pendingDirectXmpKeys.filterTo(LinkedHashSet()) { it in targetSet }
                pendingDirectXmpKeys.removeAll(targetSet)
                if (pendingDirectXmpKeys.isEmpty()) {
                    directXmpBatchJob?.cancel()
                    directXmpBatchJob = null
                    directXmpBatchSessionId = null
                    directXmpBatchVolumeId = null
                }
                cancelled
            }
        }
    }

    private fun filterKeysNeedingXmpSync(keys: Set<String>, allPhotos: List<SdPhoto>): Set<String> {
        if (keys.isEmpty()) return emptySet()
        val byKey = allPhotos.associateBy { it.key }
        val result = LinkedHashSet<String>()
        for (k in keys) {
            val photo = byKey[k] ?: continue
            val hadExistingXmp = photo.relatedFiles.any { it.name.lowercase().endsWith(".xmp") }
            val eval = PhotoEvaluation(photo.rating, photo.flag)
            if (DirectXmpSyncPolicy.shouldMarkPendingSync(eval, hadExistingXmp)) {
                result.add(k)
            }
        }
        return result
    }

    private fun bumpDirectXmpEvalRevision(photoKey: String): Long {
        return synchronized(directXmpBatchLock) {
            val next = ++directXmpRevisionSeq
            directXmpEvalRevisions[photoKey] = next
            next
        }
    }

    private fun isDirectXmpRevisionUnchanged(photoKey: String, snapshotRevision: Long?): Boolean {
        return synchronized(directXmpBatchLock) {
            snapshotRevision != null &&
                directXmpEvalRevisions[photoKey] == snapshotRevision &&
                photoKey !in pendingDirectXmpKeys
        }
    }

    private fun enqueueDirectXmpWrite(photoKey: String, sessionId: Long, volumeId: String?) {
        synchronized(directXmpBatchLock) {
            if (directXmpBatchSessionId != null && directXmpBatchSessionId != sessionId) {
                pendingDirectXmpKeys.clear()
            }
            directXmpBatchSessionId = sessionId
            directXmpBatchVolumeId = volumeId
            pendingDirectXmpKeys.add(photoKey)
            directXmpBatchJob?.cancel()
            directXmpBatchJob = viewModelScope.launch {
                delay(300L)
                val snapshot = synchronized(directXmpBatchLock) {
                    val keysList = pendingDirectXmpKeys.toList()
                    val snap = DirectXmpBatchSnapshot(
                        keys = keysList,
                        sessionId = directXmpBatchSessionId,
                        volumeId = directXmpBatchVolumeId,
                        revisions = keysList.associateWith { k -> directXmpEvalRevisions[k] ?: 0L }
                    )
                    pendingDirectXmpKeys.clear()
                    directXmpBatchSessionId = null
                    directXmpBatchVolumeId = null
                    directXmpBatchJob = null
                    snap
                }
                if (snapshot.keys.isNotEmpty() && snapshot.sessionId != null) {
                    executeDirectXmpMicroBatch(
                        keys = snapshot.keys,
                        expectedSessionId = snapshot.sessionId,
                        expectedVolumeId = snapshot.volumeId,
                        snapshotRevisions = snapshot.revisions
                    )
                }
            }
        }
    }

    private fun flushPendingDirectXmpBatchNow() {
        val snapshot = synchronized(directXmpBatchLock) {
            directXmpBatchJob?.cancel()
            directXmpBatchJob = null
            val keysList = pendingDirectXmpKeys.toList()
            val snap = DirectXmpBatchSnapshot(
                keys = keysList,
                sessionId = directXmpBatchSessionId,
                volumeId = directXmpBatchVolumeId,
                revisions = keysList.associateWith { k -> directXmpEvalRevisions[k] ?: 0L }
            )
            pendingDirectXmpKeys.clear()
            directXmpBatchSessionId = null
            directXmpBatchVolumeId = null
            snap
        }
        if (snapshot.keys.isNotEmpty() && snapshot.sessionId != null) {
            viewModelScope.launch {
                executeDirectXmpMicroBatch(
                    keys = snapshot.keys,
                    expectedSessionId = snapshot.sessionId,
                    expectedVolumeId = snapshot.volumeId,
                    snapshotRevisions = snapshot.revisions
                )
            }
        }
    }

    private suspend fun executeDirectXmpMicroBatch(
        keys: List<String>,
        expectedSessionId: Long,
        expectedVolumeId: String?,
        snapshotRevisions: Map<String, Long>
    ) {
        val latestState = _uiState.value
        val photoByKey = latestState.allPhotos.associateBy { it.key }
        val items = keys.mapNotNull { key ->
            if (key in latestState.stagedDeleteKeys) return@mapNotNull null
            val latestPhoto = photoByKey[key] ?: return@mapNotNull null
            latestPhoto to PhotoEvaluation(latestPhoto.rating, latestPhoto.flag)
        }
        if (items.isEmpty()) return

        val activeSession = UsbDirectDriveManager.getActiveSession()
        val resultMap = if (activeSession != null && activeSession.sessionId == expectedSessionId) {
            repo.writeDirectXmpBatch(
                items = items,
                session = activeSession,
                shouldClearPendingSync = { key -> isDirectXmpRevisionUnchanged(key, snapshotRevisions[key]) }
            )
        } else {
            items.associate { (p, _) ->
                p.key to com.cardpick.app.data.XmpWriteResult(
                    false,
                    error = AppStrings.get(R.string.usb_err_session_closed, "USB 直连会话已变更")
                )
            }
        }

        val (succeededXmpByKey, failedKeys, firstError) = DirectXmpSyncPolicy.reconcileMicroBatchResults(
            resultMap = resultMap,
            expectedVolumeId = expectedVolumeId,
            markPending = { key, volId -> repo.markPendingCardSync(key, volumeId = volId) }
        )
        val clearableSucceededKeys = synchronized(directXmpBatchLock) {
            DirectXmpSyncPolicy.filterClearableKeys(
                succeededKeys = succeededXmpByKey.keys,
                snapshotRevisions = snapshotRevisions,
                currentRevisions = directXmpEvalRevisions,
                pendingQueueKeys = pendingDirectXmpKeys
            )
        }

        _uiState.update { state ->
            val currentSession = UsbDirectDriveManager.getActiveSession()
            if (!state.isUsbDirectActive || currentSession?.sessionId != expectedSessionId) {
                return@update state
            }
            val updatedPhotos = mergeXmpFilesIntoPhotos(state.allPhotos, succeededXmpByKey)
            val msg = if (failedKeys.isNotEmpty() && !warnedXmpWriteFailure) {
                warnedXmpWriteFailure = true
                val detail = firstError ?: AppStrings.get(R.string.snack_check_write_protect, "请检查写保护")
                AppStrings.get(R.string.snack_xmp_direct_failed, "评价已暂存本地，直连写回 .xmp 失败：$detail", detail)
            } else {
                state.message
            }
            state.copy(
                allPhotos = updatedPhotos,
                unsyncedXmpKeys = (state.unsyncedXmpKeys - clearableSucceededKeys) + failedKeys,
                message = msg
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        cancelDirectXmpDebounceJobs()
        PortraitQualityScorer.release()
        UsbDirectDriveManager.releaseSession("viewmodel-cleared")
    }

    fun handleVolumeKey(direction: Int): Boolean {
        val state = _uiState.value
        if (state.previewPhotoKey == null || state.compareMode != CompareModeState.Inactive) return false
        if (state.settings.volumeKeyAction != VolumeKeyAction.NAVIGATE) return false
        _volumeNavigateEvents.tryEmit(direction)
        return true
    }

    fun updateSettings(newSettings: AppSettings) {
        val oldSettings = _uiState.value.settings
        val oldUsbDirect = oldSettings.enableUsbDirectDrive
        settingsStore.save(newSettings)
        _uiState.update { state ->
            state.copy(
                settings = newSettings,
                flagFilter = if (!newSettings.enableRatingTools) FlagFilter.ALL else state.flagFilter,
                selectedStarFilters = if (!newSettings.enableRatingTools) emptySet() else state.selectedStarFilters
            )
        }
        if (oldSettings.usbDirectWriteMode != newSettings.usbDirectWriteMode) {
            val cancelledKeys = cancelDirectXmpDebounceJobs()
            if (cancelledKeys.isNotEmpty()) {
                _uiState.update { cur ->
                    val preserved = filterKeysNeedingXmpSync(cancelledKeys, cur.allPhotos)
                    if (preserved.isEmpty()) cur else cur.copy(unsyncedXmpKeys = cur.unsyncedXmpKeys + preserved)
                }
            }
        }
        if (oldSettings.enableBurstAutoScoring && !newSettings.enableBurstAutoScoring) {
            PortraitQualityScorer.release()
        }
        if (oldUsbDirect != newSettings.enableUsbDirectDrive) {
            if (!newSettings.enableUsbDirectDrive) {
                cancelDirectXmpDebounceJobs()
                usbMountJob?.cancel()
                loadSourceJob?.cancel()
                loadGeneration++
                activeUsbDeviceKey = null
                val prev = _uiState.getAndUpdate {
                    val clearedStaged = it.stagedDeleteKeys.size
                    val baseMsg = AppStrings.get(R.string.snack_switched_system_mount, "已切换为系统挂载模式，正在等待系统挂载…")
                    val fullMsg = if (clearedStaged > 0) {
                        AppStrings.get(
                            R.string.snack_cleared_staged_and_switched,
                            "已清空 $clearedStaged 张未提交的待删记录；$baseMsg",
                            clearedStaged,
                            baseMsg
                        )
                    } else {
                        baseMsg
                    }
                    resetDirectDriveState(
                        state = it,
                        clearOnlyIfDirect = true,
                        clearPendingDelete = false,
                        nextMessage = fullMsg
                    )
                }
                if (prev.isUsbDirectActive) {
                    lookLogJob?.cancel()
                    A7cLookLogStore.invalidate()
                }
                detectJob?.cancel()
                detectJob = viewModelScope.launch {
                    if (shouldAbortSystemDetectLoop(_uiState.value.settings.enableUsbDirectDrive, false)) {
                        return@launch
                    }
                    UsbDirectDriveManager.releaseSessionSafely("user-disabled")
                    for (waitMs in listOf(1200L, 1200L, 1200L)) {
                        delay(waitMs)
                        if (shouldAbortSystemDetectLoop(
                                enableUsbDirectDrive = _uiState.value.settings.enableUsbDirectDrive,
                                isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                            )
                        ) {
                            return@launch
                        }
                        val card = withContext(Dispatchers.IO) { repo.detectRemovableCard() }
                        if (card != null) {
                            if (shouldAbortSystemDetectLoop(
                                    enableUsbDirectDrive = _uiState.value.settings.enableUsbDirectDrive,
                                    isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                                )
                            ) {
                                return@launch
                            }
                            loadAutoDirectory(card.scanDir, card.label)
                            return@launch
                        }
                    }
                }
            } else {
                declinedUsbDeviceKey = null
                detectJob?.cancel()
                fallbackTimeoutJob?.cancel()
                loadSourceJob?.cancel()
                loadGeneration++
                _uiState.update { cur -> if (cur.isScanning) cur.copy(isScanning = false) else cur }
                checkAutoDetect(forceReload = true)
            }
        }
    }

    fun openDirectCommitSheet() {
        val state = _uiState.value
        if (state.isBusy) return
        _uiState.update { it.copy(showDirectCommitSheet = true) }
    }

    fun dismissDirectCommitSheet() {
        _uiState.update { it.copy(showDirectCommitSheet = false) }
    }

    fun stagePendingDeleteForCommit() {
        val state = _uiState.value
        val targets = state.pendingDeletePhotos
        if (targets.isEmpty()) return
        val newKeys = targets.mapTo(HashSet(targets.size)) { it.key }
        val cancelledDirectXmpKeys = cancelDirectXmpDebounceJobs(newKeys)
        _uiState.update { cur ->
            val merged = cur.stagedDeleteKeys + newKeys
            val preservedUnsynced = filterKeysNeedingXmpSync(cancelledDirectXmpKeys, cur.allPhotos)
            cur.copy(
                pendingDeletePhotos = emptyList(),
                stagedDeleteKeys = merged,
                selectedKeys = cur.selectedKeys - newKeys,
                unsyncedXmpKeys = cur.unsyncedXmpKeys + preservedUnsynced,
                message = AppStrings.get(R.string.snack_added_to_delete_queue, "已加入待提交队列（共 ${merged.size} 张待删）", merged.size)
            )
        }
    }

    fun stageAllRejectedForDelete() {
        val state = _uiState.value
        if (!state.isUsbDirectActive) return
        val rejectedKeys = state.allPhotos
            .filter { it.flag == PhotoFlag.REJECTED && it.key !in state.stagedDeleteKeys }
            .map { it.key }
        if (rejectedKeys.isEmpty()) {
            showMessage(AppStrings.get(R.string.snack_no_unstaged_rejected, "当前没有未加入的弃用照片"))
            return
        }
        val cancelledDirectXmpKeys = cancelDirectXmpDebounceJobs(rejectedKeys)
        _uiState.update { cur ->
            val preservedUnsynced = filterKeysNeedingXmpSync(cancelledDirectXmpKeys, cur.allPhotos)
            cur.copy(
                stagedDeleteKeys = cur.stagedDeleteKeys + rejectedKeys,
                unsyncedXmpKeys = cur.unsyncedXmpKeys + preservedUnsynced,
                message = AppStrings.get(R.string.snack_staged_rejected, "已将 ${rejectedKeys.size} 张弃用照片加入待删", rejectedKeys.size)
            )
        }
    }

    fun unstageDeletePhoto(photoKey: String) {
        _uiState.update { cur ->
            cur.copy(stagedDeleteKeys = cur.stagedDeleteKeys - photoKey)
        }
    }

    fun clearStagedDeletes() {
        _uiState.update { cur ->
            cur.copy(stagedDeleteKeys = emptySet())
        }
    }

    fun commitPendingDirectChanges() {
        val state = _uiState.value
        if (state.isBusy) return
        val cancelledDirectXmpKeys = cancelDirectXmpDebounceJobs()
        val extraUnsynced = filterKeysNeedingXmpSync(cancelledDirectXmpKeys, state.allPhotos)
        val mergedUnsynced = state.unsyncedXmpKeys + extraUnsynced
        val deletePhotos = state.allPhotos.filter { it.key in state.stagedDeleteKeys }
        val deleteKeySet = deletePhotos.mapTo(HashSet(deletePhotos.size)) { it.key }
        val xmpPhotos = if (state.settings.enableRatingTools && state.settings.syncRatingToXmp) {
            state.allPhotos.filter {
                it.key !in deleteKeySet &&
                    (it.key in mergedUnsynced || (deletePhotos.isEmpty() && (it.rating > 0 || it.flag != PhotoFlag.NONE)))
            }
        } else {
            emptyList()
        }
        if (xmpPhotos.isEmpty() && deletePhotos.isEmpty()) {
            _uiState.update { it.copy(showDirectCommitSheet = false) }
            showMessage(AppStrings.get(R.string.snack_no_pending_changes, "当前没有待提交的变更"))
            return
        }
        val deleteRelated = state.settings.linkedDeleteRelated
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    showDirectCommitSheet = false,
                    isSyncingXmp = true,
                    unsyncedXmpKeys = it.unsyncedXmpKeys + extraUnsynced
                )
            }
            try {
                val commitRes = repo.commitPendingChangesViaHandoff(
                    xmpPhotos = xmpPhotos,
                    deletePhotos = deletePhotos,
                    deleteRelated = deleteRelated,
                    writeMode = state.settings.usbDirectWriteMode
                )
                val xmpRes = commitRes.xmpResult
                val delRes = commitRes.deleteResult
                _uiState.update { current ->
                    val oldVisible = current.visiblePhotos
                    val oldPreviewKey = current.previewPhotoKey
                    val oldPreviewIndex = if (oldPreviewKey != null) {
                        oldVisible.indexOfFirst { it.key == oldPreviewKey }
                    } else {
                        -1
                    }
                    val remainingAll = if (delRes.deletedKeys.isNotEmpty()) {
                        current.allPhotos.filterNot { it.key in delRes.deletedKeys }
                    } else {
                        current.allPhotos
                    }
                    val updatedState = current.copy(
                        isSyncingXmp = false,
                        allPhotos = remainingAll,
                        selectedKeys = current.selectedKeys - delRes.deletedKeys,
                        unsyncedXmpKeys = current.unsyncedXmpKeys - xmpRes.succeededKeys - delRes.deletedKeys,
                        stagedDeleteKeys = current.stagedDeleteKeys - delRes.deletedKeys
                    )
                    val remainingVisible = updatedState.visiblePhotos
                    val (nextCompareMode, nextPreviewKey) = settleFocusAfterDeletion(
                        currentCompareMode = current.compareMode,
                        deletedKeys = delRes.deletedKeys,
                        oldPreviewKey = oldPreviewKey,
                        oldPreviewIndex = oldPreviewIndex,
                        remainingVisible = remainingVisible
                    )

                    val parts = buildList {
                        if (xmpRes.okCount > 0) add(AppStrings.get(R.string.commit_res_xmp_ok, "已写回 ${xmpRes.okCount} 项评价", xmpRes.okCount))
                        if (delRes.deletedPhotos > 0) add(AppStrings.get(R.string.commit_res_del_ok, "已删除 ${delRes.deletedPhotos} 张照片", delRes.deletedPhotos))
                        if (delRes.skippedProtectedPhotos > 0) add(AppStrings.get(R.string.commit_res_del_protected, "已跳过 ${delRes.skippedProtectedPhotos} 张相机内加锁保护的照片", delRes.skippedProtectedPhotos))
                        if (xmpRes.failedCount > 0) add(AppStrings.get(R.string.commit_res_xmp_fail, "评价失败 ${xmpRes.failedCount} 项", xmpRes.failedCount))
                        if (delRes.failedPhotos > 0) add(AppStrings.get(R.string.commit_res_del_fail, "删除失败 ${delRes.failedPhotos} 张", delRes.failedPhotos))
                    }
                    val msg = if (parts.isNotEmpty()) {
                        parts.joinToString(AppStrings.get(R.string.common_list_separator, "，"))
                    } else {
                        AppStrings.get(R.string.snack_commit_failed_perm, "提交失败，请检查全部文件权限")
                    }

                    updatedState.copy(
                        previewPhotoKey = nextPreviewKey,
                        compareMode = nextCompareMode,
                        message = msg
                    )
                }
            } finally {
                _uiState.update { cur -> if (cur.isSyncingXmp) cur.copy(isSyncingXmp = false) else cur }
            }
        }
    }

    fun syncRatingsToCardXmp() {
        val state = _uiState.value
        if (state.isBusy) return
        if (state.stagedDeleteKeys.isNotEmpty()) {
            openDirectCommitSheet()
            return
        }
        val cancelledDirectXmpKeys = cancelDirectXmpDebounceJobs()
        val extraUnsynced = filterKeysNeedingXmpSync(cancelledDirectXmpKeys, state.allPhotos)
        val mergedUnsynced = state.unsyncedXmpKeys + extraUnsynced
        val ratedCount = state.allPhotos.count {
            it.rating > 0 || it.flag != PhotoFlag.NONE || it.key in mergedUnsynced
        }
        if (ratedCount == 0) {
            showMessage(AppStrings.get(R.string.snack_no_rated_to_sync, "当前没有已评价的照片需要同步"))
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncingXmp = true,
                    unsyncedXmpKeys = it.unsyncedXmpKeys + extraUnsynced
                )
            }
            try {
                val syncRes = repo.syncRatingsToCardViaHandoff(
                    photos = state.allPhotos,
                    extraSyncKeys = mergedUnsynced,
                    writeMode = state.settings.usbDirectWriteMode
                )
                val ok = syncRes.okCount
                val fail = syncRes.failedCount
                _uiState.update {
                    val msg = when {
                        ok > 0 && fail == 0 -> AppStrings.get(R.string.snack_xmp_synced_ok, "已写回 $ok 项评价 (.xmp)", ok)
                        ok > 0 -> AppStrings.get(R.string.snack_xmp_synced_partial, "已写回 $ok 项，失败 $fail 项", ok, fail)
                        else -> AppStrings.get(R.string.snack_xmp_sync_failed_perm, "写回失败，请检查全部文件权限")
                    }
                    it.copy(
                        isSyncingXmp = false,
                        unsyncedXmpKeys = it.unsyncedXmpKeys - syncRes.succeededKeys,
                        message = msg
                    )
                }
            } finally {
                _uiState.update { cur -> if (cur.isSyncingXmp) cur.copy(isSyncingXmp = false) else cur }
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
            val isDownloadingUpdate = _uiState.value.appUpdateState.isDownloading
            if (!isDownloadingUpdate) {
                withContext(Dispatchers.IO) {
                    AppUpdater.cleanupAllCachedUpdates(getApplication())
                }
            }
            _uiState.update { cur ->
                val nextUpdateState = if (!isDownloadingUpdate) {
                    when (val st = cur.appUpdateState.stage) {
                        is AppUpdateStage.ReadyToInstall ->
                            cur.appUpdateState.copy(stage = AppUpdateStage.Available(st.release))
                        is AppUpdateStage.AwaitingInstallPermission ->
                            cur.appUpdateState.copy(stage = AppUpdateStage.Available(st.release))
                        else -> cur.appUpdateState
                    }
                } else {
                    cur.appUpdateState
                }
                cur.copy(
                    cacheSizeBytes = 0L,
                    appUpdateState = nextUpdateState,
                    message = AppStrings.get(R.string.snack_cache_cleared, "已清空本地缓存")
                )
            }
        }
    }

    private fun currentAppVersionName(): String {
        val app = getApplication<Application>()
        return runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "2.6.1" }
    }

    private fun maybeRunSilentAppUpdateCheck() {
        if (hasAttemptedSilentUpdateCheck) return
        hasAttemptedSilentUpdateCheck = true
        val settings = _uiState.value.settings
        val shouldCheck = AppUpdatePolicy.shouldPerformSilentCheck(
            autoCheckEnabled = settings.autoCheckAppUpdates,
            lastCheckTimeMs = settingsStore.getLastAppUpdateCheckMs(),
            nowMs = System.currentTimeMillis()
        )
        if (!shouldCheck) return
        checkForAppUpdate(manual = false)
    }

    fun checkForAppUpdate(manual: Boolean) {
        val currentState = _uiState.value.appUpdateState
        if (currentState.isChecking || currentState.isDownloading) {
            if (manual && currentState.availableRelease != null) {
                _uiState.update { it.copy(appUpdateState = it.appUpdateState.copy(showDialog = true)) }
            }
            return
        }
        val currentVersion = currentAppVersionName()
        val mirrorPrefix = _uiState.value.settings.githubMirrorPrefix

        appUpdateCheckJob?.cancel()
        if (manual) {
            _uiState.update {
                it.copy(
                    appUpdateState = it.appUpdateState.copy(
                        stage = AppUpdateStage.Checking,
                        isSilentTrigger = false
                    )
                )
            }
        }

        appUpdateCheckJob = viewModelScope.launch {
            val result = AppUpdater.checkForUpdate(
                currentVersion = currentVersion,
                customMirrorPrefix = mirrorPrefix
            )
            val nowMs = System.currentTimeMillis()
            when (result) {
                is AppUpdateCheckResult.UpToDate -> {
                    settingsStore.setLastAppUpdateCheckMs(nowMs)
                    if (manual) {
                        _uiState.update {
                            it.copy(
                                appUpdateState = AppUpdateUiState(
                                    stage = AppUpdateStage.Idle,
                                    showDialog = false,
                                    isSilentTrigger = false,
                                    availableRelease = null
                                ),
                                message = AppStrings.get(
                                    R.string.app_update_up_to_date,
                                    "当前已是最新版本（暂无可用更新）"
                                )
                            )
                        }
                    }
                }
                is AppUpdateCheckResult.RateLimited -> {
                    settingsStore.setLastAppUpdateCheckMs(nowMs)
                    if (manual) {
                        val msg = AppStrings.get(
                            R.string.app_update_err_rate_limited,
                            "GitHub 接口请求过于频繁（HTTP %1\$d），请稍后再试或在高级设置中配置加速源。",
                            result.httpCode
                        )
                        _uiState.update {
                            it.copy(
                                appUpdateState = it.appUpdateState.copy(
                                    stage = AppUpdateStage.Error(
                                        message = msg,
                                        release = null,
                                        isRateLimited = true
                                    ),
                                    showDialog = true,
                                    isSilentTrigger = false
                                )
                            )
                        }
                    }
                }
                is AppUpdateCheckResult.NetworkError -> {
                    if (manual) {
                        val msg = AppStrings.get(
                            R.string.app_update_err_network,
                            "检查更新失败，请检查网络连接或稍后重试。"
                        )
                        _uiState.update {
                            it.copy(
                                appUpdateState = it.appUpdateState.copy(
                                    stage = AppUpdateStage.Error(
                                        message = msg,
                                        release = null,
                                        isRateLimited = false
                                    ),
                                    showDialog = true,
                                    isSilentTrigger = false
                                )
                            )
                        }
                    }
                }
                is AppUpdateCheckResult.UpdateAvailable -> {
                    settingsStore.setLastAppUpdateCheckMs(nowMs)
                    val release = result.release
                    val ignoredTag = settingsStore.getIgnoredAppUpdateTag()
                    val shouldPrompt = AppUpdatePolicy.shouldPromptUpdate(
                        remoteTag = release.tagName,
                        currentVersion = currentVersion,
                        ignoredVersionTag = ignoredTag,
                        isManual = manual
                    )
                    if (!shouldPrompt) {
                        if (!manual) {
                            _uiState.update {
                                it.copy(appUpdateState = AppUpdateUiState())
                            }
                        }
                        return@launch
                    }

                    if (release.resolvedSha256.isNullOrBlank()) {
                        if (!manual) {
                            // Never interrupt users silently for a release missing SHA-256
                            return@launch
                        }
                        _uiState.update {
                            it.copy(
                                appUpdateState = AppUpdateUiState(
                                    stage = AppUpdateStage.SecurityBlocked(
                                        release = release,
                                        reason = AppUpdateSecurityReason.MISSING_CHECKSUM
                                    ),
                                    showDialog = true,
                                    isSilentTrigger = false,
                                    availableRelease = release
                                )
                            )
                        }
                        return@launch
                    }

                    val cachedApk = withContext(Dispatchers.IO) {
                        AppUpdater.findVerifiedCachedApk(getApplication(), release)
                    }
                    val nextStage = if (cachedApk != null) {
                        AppUpdateStage.ReadyToInstall(
                            release = release,
                            apkFilePath = cachedApk.absolutePath,
                            sourceLabel = release.metadataSourceLabel
                        )
                    } else {
                        AppUpdateStage.Available(release)
                    }
                    val latestUi = _uiState.value
                    val canPopDialog = manual || (
                        latestUi.previewPhotoKey == null &&
                            latestUi.compareMode is CompareModeState.Inactive &&
                            !latestUi.isBusy &&
                            latestUi.pendingDeletePhotos.isEmpty()
                        )
                    _uiState.update {
                        it.copy(
                            appUpdateState = AppUpdateUiState(
                                stage = nextStage,
                                showDialog = canPopDialog,
                                isSilentTrigger = !manual,
                                availableRelease = release
                            )
                        )
                    }
                }
            }
        }
    }

    fun openAppUpdateDialog() {
        val current = _uiState.value.appUpdateState
        val release = current.availableRelease
        if (release == null) {
            checkForAppUpdate(manual = true)
            return
        }
        if (current.isDownloading) {
            _uiState.update { it.copy(appUpdateState = current.copy(showDialog = true)) }
            return
        }
        viewModelScope.launch {
            val nextStage = when {
                release.resolvedSha256.isNullOrBlank() -> AppUpdateStage.SecurityBlocked(
                    release = release,
                    reason = AppUpdateSecurityReason.MISSING_CHECKSUM
                )
                else -> {
                    val cached = withContext(Dispatchers.IO) {
                        AppUpdater.findVerifiedCachedApk(getApplication(), release)
                    }
                    if (cached != null) {
                        AppUpdateStage.ReadyToInstall(
                            release = release,
                            apkFilePath = cached.absolutePath,
                            sourceLabel = release.metadataSourceLabel
                        )
                    } else {
                        AppUpdateStage.Available(release)
                    }
                }
            }
            _uiState.update {
                it.copy(
                    appUpdateState = it.appUpdateState.copy(
                        stage = nextStage,
                        showDialog = true,
                        isSilentTrigger = false
                    )
                )
            }
        }
    }

    fun dismissAppUpdateDialog() {
        val current = _uiState.value.appUpdateState
        if (current.isDownloading) return
        _uiState.update {
            it.copy(appUpdateState = current.copy(showDialog = false))
        }
    }

    fun ignoreCurrentAppUpdate() {
        val release = _uiState.value.appUpdateState.availableRelease ?: return
        settingsStore.setIgnoredAppUpdateTag(release.tagName)
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = null
        _uiState.update {
            it.copy(
                appUpdateState = AppUpdateUiState(
                    stage = AppUpdateStage.Idle,
                    showDialog = false,
                    isSilentTrigger = false,
                    availableRelease = null
                )
            )
        }
    }

    fun startAppUpdateDownload() {
        val current = _uiState.value.appUpdateState
        if (current.isDownloading) return
        val release = current.availableRelease ?: when (val st = current.stage) {
            is AppUpdateStage.Available -> st.release
            is AppUpdateStage.Error -> st.release
            else -> null
        } ?: return

        if (release.resolvedSha256.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    appUpdateState = current.copy(
                        stage = AppUpdateStage.SecurityBlocked(
                            release = release,
                            reason = AppUpdateSecurityReason.MISSING_CHECKSUM
                        ),
                        showDialog = true
                    )
                )
            }
            return
        }

        val currentVersion = currentAppVersionName()
        val mirrorPrefix = _uiState.value.settings.githubMirrorPrefix

        _uiState.update {
            it.copy(
                appUpdateState = current.copy(
                    stage = AppUpdateStage.Downloading(
                        release = release,
                        downloadedBytes = 0L,
                        totalBytes = release.apkAsset.sizeBytes,
                        sourceLabel = ""
                    ),
                    showDialog = true,
                    availableRelease = release
                )
            )
        }

        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = viewModelScope.launch {
            val result = AppUpdater.downloadAndVerifyApk(
                context = getApplication(),
                release = release,
                currentVersion = currentVersion,
                customMirrorPrefix = mirrorPrefix,
                onProgress = { downloaded, total, sourceLabel ->
                    _uiState.update { cur ->
                        if (cur.appUpdateState.stage is AppUpdateStage.Downloading) {
                            cur.copy(
                                appUpdateState = cur.appUpdateState.copy(
                                    stage = AppUpdateStage.Downloading(
                                        release = release,
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                        sourceLabel = sourceLabel
                                    )
                                )
                            )
                        } else {
                            cur
                        }
                    }
                }
            )
            when (result) {
                is AppApkDownloadResult.Success -> {
                    _uiState.update { cur ->
                        cur.copy(
                            appUpdateState = cur.appUpdateState.copy(
                                stage = AppUpdateStage.ReadyToInstall(
                                    release = release,
                                    apkFilePath = result.apkFile.absolutePath,
                                    sourceLabel = result.sourceLabel
                                ),
                                showDialog = true,
                                availableRelease = release
                            )
                        )
                    }
                }
                is AppApkDownloadResult.MissingChecksum -> {
                    _uiState.update { cur ->
                        cur.copy(
                            appUpdateState = cur.appUpdateState.copy(
                                stage = AppUpdateStage.SecurityBlocked(
                                    release = release,
                                    reason = AppUpdateSecurityReason.MISSING_CHECKSUM
                                ),
                                showDialog = true
                            )
                        )
                    }
                }
                is AppApkDownloadResult.ChecksumMismatch -> {
                    _uiState.update { cur ->
                        cur.copy(
                            appUpdateState = cur.appUpdateState.copy(
                                stage = AppUpdateStage.SecurityBlocked(
                                    release = release,
                                    reason = AppUpdateSecurityReason.CHECKSUM_MISMATCH,
                                    detail = result.detail
                                ),
                                showDialog = true
                            )
                        )
                    }
                }
                is AppApkDownloadResult.Failed -> {
                    _uiState.update { cur ->
                        cur.copy(
                            appUpdateState = cur.appUpdateState.copy(
                                stage = AppUpdateStage.Error(
                                    message = AppStrings.get(
                                        R.string.app_update_err_download,
                                        "下载失败，请检查网络后重试。"
                                    ),
                                    release = release
                                ),
                                showDialog = true
                            )
                        )
                    }
                }
            }
        }
    }

    fun cancelAppUpdateDownload() {
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = null
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AppUpdater.cleanupAllCachedUpdates(getApplication())
            }
            _uiState.update { cur ->
                val release = cur.appUpdateState.availableRelease
                val nextStage = if (release != null) {
                    AppUpdateStage.Available(release)
                } else {
                    AppUpdateStage.Idle
                }
                cur.copy(
                    appUpdateState = cur.appUpdateState.copy(
                        stage = nextStage,
                        showDialog = release != null
                    )
                )
            }
        }
    }

    fun requestInstallAppUpdate(
        onOpenUnknownSourcesSettings: () -> Unit,
        onLaunchApkInstaller: (File) -> Unit
    ) {
        val stage = _uiState.value.appUpdateState.stage
        val (release, apkPath, sourceLabel) = when (stage) {
            is AppUpdateStage.ReadyToInstall -> Triple(stage.release, stage.apkFilePath, stage.sourceLabel)
            is AppUpdateStage.AwaitingInstallPermission -> {
                if (!AppUpdater.canRequestPackageInstalls(getApplication())) {
                    onOpenUnknownSourcesSettings()
                    return
                }
                Triple(stage.release, stage.apkFilePath, stage.sourceLabel)
            }
            else -> return
        }

        val apkFile = File(apkPath)
        viewModelScope.launch {
            val verifyStatus = withContext(Dispatchers.IO) {
                AppUpdateFileHelper.verifyOrDeleteApk(apkFile, release.resolvedSha256)
            }
            when (verifyStatus) {
                ApkVerifyStatus.VALID -> {
                    if (!AppUpdater.canRequestPackageInstalls(getApplication())) {
                        _uiState.update { cur ->
                            cur.copy(
                                appUpdateState = cur.appUpdateState.copy(
                                    stage = AppUpdateStage.AwaitingInstallPermission(
                                        release = release,
                                        apkFilePath = apkFile.absolutePath,
                                        sourceLabel = sourceLabel
                                    ),
                                    showDialog = true
                                )
                            )
                        }
                    } else {
                        onLaunchApkInstaller(apkFile)
                    }
                }
                ApkVerifyStatus.MISSING_CHECKSUM -> {
                    _uiState.update { cur ->
                        cur.copy(
                            appUpdateState = cur.appUpdateState.copy(
                                stage = AppUpdateStage.SecurityBlocked(
                                    release = release,
                                    reason = AppUpdateSecurityReason.MISSING_CHECKSUM
                                ),
                                showDialog = true
                            )
                        )
                    }
                }
                ApkVerifyStatus.CHECKSUM_MISMATCH -> {
                    _uiState.update { cur ->
                        cur.copy(
                            appUpdateState = cur.appUpdateState.copy(
                                stage = AppUpdateStage.SecurityBlocked(
                                    release = release,
                                    reason = AppUpdateSecurityReason.CHECKSUM_MISMATCH
                                ),
                                showDialog = true
                            )
                        )
                    }
                }
                ApkVerifyStatus.FILE_MISSING -> {
                    _uiState.update { cur ->
                        cur.copy(
                            appUpdateState = cur.appUpdateState.copy(
                                stage = AppUpdateStage.Available(release),
                                showDialog = true
                            )
                        )
                    }
                }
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
        val currentSettings = _uiState.value.settings
        val syncToXmp = currentSettings.syncRatingToXmp

        // Optimistic instant UI update
        val hadExistingXmp = photo.relatedFiles.any { it.name.lowercase().endsWith(".xmp") }
        val isDirectNow = _uiState.value.isUsbDirectActive
        val directSession = if (isDirectNow) UsbDirectDriveManager.getActiveSession() else null
        val useDirectXmpWrite = isDirectNow && syncToXmp &&
            UsbDirectWriteEngine.shouldUseDirectWrite(directSession, currentSettings.usbDirectWriteMode)

        bumpDirectXmpEvalRevision(photo.key)
        val shouldMarkPending = isDirectNow && syncToXmp && !useDirectXmpWrite &&
            DirectXmpSyncPolicy.shouldMarkPendingSync(eval, hadExistingXmp)
        if (isDirectNow && syncToXmp && !useDirectXmpWrite) {
            val currentVolId = directSession?.volumeId ?: resolveCurrentVolumeId()
            if (shouldMarkPending) {
                repo.markPendingCardSync(photo.key, volumeId = currentVolId)
            } else {
                repo.clearPendingCardSync(listOf(photo.key), volumeId = currentVolId)
            }
        }
        _uiState.update { state ->
            val nextUnsynced = if (state.isUsbDirectActive && syncToXmp && !useDirectXmpWrite) {
                if (DirectXmpSyncPolicy.shouldMarkPendingSync(eval, hadExistingXmp)) {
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

        if (useDirectXmpWrite && directSession != null) {
            // OPT-2: Save local backup and mark pending sync synchronously before entering the
            // 300ms micro-batch debounce window, so hot-unplug / mode-switch / process death
            // cannot lose the pending sync marker. Successful writeDirectXmpBatch clears it.
            repo.saveLocalEvaluationImmediate(photo.key, eval)
            DirectXmpSyncPolicy.syncPendingCardSyncForDirectEval(
                photoKey = photo.key,
                eval = eval,
                hadExistingXmp = hadExistingXmp,
                volumeId = directSession.volumeId,
                markPending = { key, volId -> repo.markPendingCardSync(key, volumeId = volId) },
                clearPending = { keys, volId -> repo.clearPendingCardSync(keys, volumeId = volId) }
            )
            enqueueDirectXmpWrite(photo.key, directSession.sessionId, directSession.volumeId)
            return
        }

        viewModelScope.launch {
            val result = repo.savePhotoEvaluation(photo, eval, syncToXmp)
            if (result.success && result.xmpFile != null) {
                val xmp = result.xmpFile
                _uiState.update { state ->
                    state.copy(
                        allPhotos = mergeXmpFilesIntoPhotos(state.allPhotos, mapOf(photo.key to xmp))
                    )
                }
            } else if (!result.success && syncToXmp && !warnedXmpWriteFailure) {
                warnedXmpWriteFailure = true
                val errDetail = result.error ?: AppStrings.get(R.string.snack_check_write_perm, "请检查写入权限")
                _uiState.update {
                    it.copy(message = AppStrings.get(R.string.snack_xmp_local_write_failed, "评价已保存在本地，写入 SD 卡 .xmp 失败：$errDetail", errDetail))
                }
            }
        }
    }

    fun checkAutoDetect(forceReload: Boolean = false) {
        val granted = repo.hasAllFilesAccess()
        _uiState.update { it.copy(hasAllFilesAccess = granted) }

        val state = _uiState.value
        if (state.isRunningDiagnostics || state.otgHealthState is OtgHealthUiState.Running || state.isPluginBusy) return

        // Priority 1: User-space USB Direct-Drive Engine (bypasses Android 17 FUSE/MediaProvider)
        if (state.settings.enableUsbDirectDrive) {
            val usbTarget = UsbDirectDriveManager.findConnectedDevice(getApplication())
            if (usbTarget != null) {
                val active = UsbDirectDriveManager.getActiveSession()
                if (active != null && active.target.deviceKey == usbTarget.deviceKey && state.isUsbDirectActive) {
                    if (forceReload || (state.allPhotos.isEmpty() && !state.isScanning && loadSourceJob?.isActive != true)) {
                        loadUsbDirectSession(active)
                    }
                    return
                }
                val alreadyHasPerm = UsbDirectDriveManager.hasPermission(getApplication(), usbTarget)
                if (alreadyHasPerm) {
                    declinedUsbDeviceKey = null
                }
                val allowPermPrompt = forceReload || alreadyHasPerm || declinedUsbDeviceKey != usbTarget.deviceKey
                if (allowPermPrompt) {
                    mountAndLoadUsbDirect(requestPermission = true)
                    return
                }
            } else if (state.isUsbDirectActive) {
                cancelDirectXmpDebounceJobs()
                loadSourceJob?.cancel()
                loadGeneration++
                lookLogJob?.cancel()
                A7cLookLogStore.invalidate()
                UsbDirectDriveManager.releaseSession("device-absent")
                activeUsbDeviceKey = null
                _uiState.update {
                    val clearedStaged = it.stagedDeleteKeys.size
                    resetDirectDriveState(
                        state = it,
                        nextMessage = if (clearedStaged > 0) {
                            AppStrings.get(R.string.snack_card_removed_cleared, "已拔卡，清空 $clearedStaged 张未提交的待删记录", clearedStaged)
                        } else {
                            it.message
                        }
                    )
                }
            }
        }

        // Priority 2: OS file:// removable storage (fallback when direct-drive is off / MTP / internal SD)
        if (granted) {
            detectJob?.cancel()
            detectJob = viewModelScope.launch {
                val card = withContext(Dispatchers.IO) { repo.detectRemovableCard() }
                if (shouldAbortSystemDetectLoop(
                        enableUsbDirectDrive = _uiState.value.settings.enableUsbDirectDrive,
                        isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                    ) && UsbDirectDriveManager.findConnectedDevice(getApplication()) != null
                ) {
                    return@launch
                }
                if (card != null) {
                    val currentDir = _uiState.value.autoDir
                    if (forceReload ||
                        currentDir?.absolutePath != card.scanDir.absolutePath ||
                        (_uiState.value.allPhotos.isEmpty() && !_uiState.value.isScanning && loadSourceJob?.isActive != true)
                    ) {
                        loadAutoDirectory(card.scanDir, card.label)
                    }
                    return@launch
                } else {
                    if (_uiState.value.autoDir != null) {
                        loadSourceJob?.cancel()
                        loadGeneration++
                        lookLogJob?.cancel()
                        A7cLookLogStore.invalidate()
                        _uiState.update {
                            it.copy(
                                autoDir = null,
                                hasSonyAvfInfo = false,
                                folderName = "",
                                allPhotos = emptyList(),
                                selectedKeys = emptySet(),
                                lookLogSnapshot = null,
                                selectedLookFilter = null,
                                previewPhotoKey = null,
                                compareMode = CompareModeState.Inactive,
                                pendingDeletePhotos = emptyList(),
                                pluginPendingUpdatePlan = null,
                                pluginSnapshot = A7cPluginCardSnapshot.NoCard
                            )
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
            }
            return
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
        detectJob?.cancel()
        fallbackTimeoutJob?.cancel()
        loadSourceJob?.cancel()
        loadGeneration++
        usbMountJob = viewModelScope.launch {
            var handedOffToLoad = false
            _uiState.update {
                it.copy(
                    isScanning = true,
                    folderName = if (it.folderName.isBlank()) AppStrings.get(R.string.status_connecting_usb_direct, "连接 USB 直连…") else it.folderName
                )
            }
            try {
                when (val res = UsbDirectDriveManager.mountOrReuse(getApplication(), requestPermissionIfNeeded = requestPermission)) {
                    is UsbMountResult.Mounted -> {
                        declinedUsbDeviceKey = null
                        activeUsbDeviceKey = res.session.target.deviceKey
                        handedOffToLoad = true
                        loadUsbDirectSession(res.session)
                    }
                    is UsbMountResult.PermissionDenied -> {
                        // Only record user decline when explicitly rejected; timeouts stay retryable on next resume
                        if (!res.timedOut) {
                            declinedUsbDeviceKey = res.target.deviceKey
                        }
                        val deniedMsg = if (res.timedOut) {
                            AppStrings.get(R.string.snack_usb_timeout, "USB 授权超时，已切至系统挂载")
                        } else {
                            AppStrings.get(R.string.snack_usb_denied, "未授 USB 权限，已切至系统挂载")
                        }
                        val prev = _uiState.getAndUpdate {
                            val hasStaleDirect = it.isUsbDirectActive ||
                                it.allPhotos.any { p -> UsbDirectDriveManager.isDirectUri(p.uri) }
                            if (hasStaleDirect) {
                                resetDirectDriveState(
                                    state = it,
                                    clearOnlyIfDirect = false,
                                    nextMessage = deniedMsg
                                ).copy(isScanning = false)
                            } else {
                                it.copy(
                                    isScanning = false,
                                    isUsbDirectActive = false,
                                    message = deniedMsg
                                )
                            }
                        }
                        if (prev.isUsbDirectActive || prev.allPhotos.any { UsbDirectDriveManager.isDirectUri(it.uri) }) {
                            lookLogJob?.cancel()
                            A7cLookLogStore.invalidate()
                        }
                        fallbackToSystemMountAfterUsbDecline()
                    }
                    is UsbMountResult.Failed -> {
                        val failMsg = AppStrings.get(R.string.snack_usb_direct_failed, "USB 直连失败：${res.reason}", res.reason)
                        val prev = _uiState.getAndUpdate {
                            val hasStaleDirect = it.isUsbDirectActive ||
                                it.allPhotos.any { p -> UsbDirectDriveManager.isDirectUri(p.uri) }
                            if (hasStaleDirect) {
                                resetDirectDriveState(
                                    state = it,
                                    clearOnlyIfDirect = false,
                                    nextMessage = failMsg
                                ).copy(isScanning = false)
                            } else {
                                it.copy(
                                    isScanning = false,
                                    isUsbDirectActive = false,
                                    message = failMsg
                                )
                            }
                        }
                        if (prev.isUsbDirectActive || prev.allPhotos.any { UsbDirectDriveManager.isDirectUri(it.uri) }) {
                            lookLogJob?.cancel()
                            A7cLookLogStore.invalidate()
                        }
                        fallbackToSystemMountAfterUsbDecline()
                    }
                    UsbMountResult.NoDevice -> {
                        val prev = _uiState.getAndUpdate {
                            val hasStaleDirect = it.isUsbDirectActive ||
                                it.allPhotos.any { p -> UsbDirectDriveManager.isDirectUri(p.uri) }
                            if (hasStaleDirect) {
                                resetDirectDriveState(
                                    state = it,
                                    clearOnlyIfDirect = false,
                                    nextMessage = it.message
                                ).copy(isScanning = false)
                            } else {
                                it.copy(isScanning = false, isUsbDirectActive = false)
                            }
                        }
                        if (prev.isUsbDirectActive || prev.allPhotos.any { UsbDirectDriveManager.isDirectUri(it.uri) }) {
                            lookLogJob?.cancel()
                            A7cLookLogStore.invalidate()
                        }
                    }
                }
            } finally {
                if (!handedOffToLoad) {
                    _uiState.update { cur -> if (cur.isScanning) cur.copy(isScanning = false) else cur }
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
                if (UsbDirectDriveManager.isClaimingOrActive()) return@launch
                val card = withContext(Dispatchers.IO) { repo.detectRemovableCard() }
                if (card != null) {
                    if (UsbDirectDriveManager.isClaimingOrActive()) return@launch
                    loadAutoDirectory(card.scanDir, card.label)
                    return@launch
                }
                delay(waitMs)
            }
        }
    }

    private fun loadUsbDirectSession(session: UsbDirectSession) {
        cancelDirectXmpDebounceJobs()
        loadSourceJob?.cancel()
        val myGen = ++loadGeneration
        lookLogJob?.cancel()
        A7cLookLogStore.invalidate()
        warnedXmpWriteFailure = false
        loadSourceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUsbDirectActive = true,
                    autoDir = null,
                    treeUri = null,
                    folderName = session.displayLabel,
                    isScanning = true,
                    allPhotos = if (it.isUsbDirectActive) it.allPhotos else emptyList(),
                    selectedKeys = emptySet(),
                    unsyncedXmpKeys = emptySet(),
                    lookLogSnapshot = null,
                    selectedLookFilter = null,
                    previewPhotoKey = null,
                    compareMode = CompareModeState.Inactive,
                    pendingDeletePhotos = emptyList(),
                    pluginPendingUpdatePlan = null
                )
            }
            try {
                val photos = repo.scanUsbDirectSession(session)
                if (loadGeneration != myGen) return@launch
                val scannedKeys = photos.mapTo(HashSet(photos.size)) { it.key }
                val restoredUnsynced = restoreUnsyncedKeys(
                    persisted = repo.getPendingCardSyncKeys(),
                    scannedKeys = scannedKeys,
                    volumeId = session.volumeId
                )
                val hasAvfInfo = session.nodesByRelPath.keys.any {
                    it.equals("AVF_INFO", ignoreCase = true) || it.startsWith("AVF_INFO/", ignoreCase = true)
                }
                if (loadGeneration != myGen) return@launch
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        hasSonyAvfInfo = hasAvfInfo,
                        allPhotos = photos,
                        unsyncedXmpKeys = restoredUnsynced,
                        stagedDeleteKeys = it.stagedDeleteKeys.intersect(scannedKeys),
                        message = if (photos.isEmpty()) AppStrings.get(R.string.snack_no_jpg_found, "未找到 JPG") else null
                    )
                }
                refreshLookLogSilently()
                refreshPluginCard()
            } finally {
                if (loadGeneration == myGen) {
                    _uiState.update { cur -> if (cur.isScanning) cur.copy(isScanning = false) else cur }
                }
            }
        }
    }

    fun onUsbAttached() {
        OtgDiagnostics.log("USB", "收到 USB 设备接入广播")
        declinedUsbDeviceKey = null
        refreshLastOtgHealthRecord()
        val attachedTarget = UsbDirectDriveManager.findConnectedDevice(getApplication())
        val devKey = attachedTarget?.deviceKey ?: currentUsbDeviceKeyOrFallback()
        lastObservedUsbDeviceKey = devKey
        fallbackAdvisor.onUsbAttached(devKey)
        fallbackTimeoutJob?.cancel()

        if (!_uiState.value.settings.enableUsbDirectDrive) {
            val volErr = SystemOtgHealthChecker.getRemovableVolumeErrorState(getApplication())
            if (volErr != null) {
                fallbackAdvisor.onVolumeUnmountable(
                    deviceKey = devKey,
                    hasAllFilesAccess = repo.hasAllFilesAccess(),
                    isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive(),
                    isDirectDriveEnabled = false
                )?.let { emitFallbackRecommendation(it) }
            } else {
                fallbackTimeoutJob = viewModelScope.launch {
                    delay(OtgFallbackAdvisor.MOUNT_TIMEOUT_MS + 100L)
                    if (_uiState.value.settings.enableUsbDirectDrive) return@launch
                    if (UsbDirectDriveManager.findConnectedDevice(getApplication()) == null) return@launch
                    val errState = SystemOtgHealthChecker.getRemovableVolumeErrorState(getApplication())
                    val rec = if (errState != null) {
                        fallbackAdvisor.onVolumeUnmountable(
                            deviceKey = devKey,
                            hasAllFilesAccess = repo.hasAllFilesAccess(),
                            isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive(),
                            isDirectDriveEnabled = false
                        )
                    } else if (withContext(Dispatchers.IO) { repo.detectRemovableCard() } == null) {
                        fallbackAdvisor.onMountTimeoutCheck(
                            deviceKey = devKey,
                            hasAllFilesAccess = repo.hasAllFilesAccess(),
                            isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive(),
                            isDirectDriveEnabled = false
                        )
                    } else {
                        null
                    }
                    if (rec != null) emitFallbackRecommendation(rec)
                }
            }
        }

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
                if (shouldAbortSystemDetectLoop(
                        enableUsbDirectDrive = _uiState.value.settings.enableUsbDirectDrive,
                        isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                    ) && UsbDirectDriveManager.findConnectedDevice(getApplication()) != null
                ) {
                    return@launch
                }
                val card = withContext(Dispatchers.IO) { repo.detectRemovableCard() }
                if (card != null) {
                    fallbackAdvisor.onVolumeMounted(devKey)
                    fallbackTimeoutJob?.cancel()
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
        val devKey = currentUsbDeviceKeyOrFallback()
        fallbackAdvisor.onVolumeMounted(devKey)
        fallbackTimeoutJob?.cancel()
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
            if (shouldAbortSystemDetectLoop(
                    enableUsbDirectDrive = _uiState.value.settings.enableUsbDirectDrive,
                    isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                ) && UsbDirectDriveManager.findConnectedDevice(getApplication()) != null
            ) {
                return@launch
            }
            val card = withContext(Dispatchers.IO) { repo.detectRemovableCard() }
            if (card != null) {
                loadAutoDirectory(card.scanDir, card.label)
            }
        }
    }

    fun onUsbDeviceDetached(forceResetDirectSession: Boolean = false) {
        OtgDiagnostics.log("USB", if (forceResetDirectSession) "直驱探活失联，强制清理直驱状态" else "收到 USB 物理拔出广播")
        detectJob?.cancel()
        usbMountJob?.cancel()
        loadSourceJob?.cancel()
        loadGeneration++
        fallbackTimeoutJob?.cancel()
        declinedUsbDeviceKey = null
        val prevKey = activeUsbDeviceKey ?: lastObservedUsbDeviceKey
        val stillConnected = UsbDirectDriveManager.findConnectedDevice(getApplication())
        if (stillConnected == null) {
            fallbackAdvisor.onUsbDetached(null)
            lastObservedUsbDeviceKey = null
        } else if (prevKey != null && stillConnected.deviceKey != prevKey) {
            fallbackAdvisor.onUsbDetached(prevKey)
            lastObservedUsbDeviceKey = stillConnected.deviceKey
        }
        refreshLastOtgHealthRecord()
        if (forceResetDirectSession || stillConnected == null || stillConnected.deviceKey != activeUsbDeviceKey) {
            cancelDirectXmpDebounceJobs()
            lookLogJob?.cancel()
            A7cLookLogStore.invalidate()
            UsbDirectDriveManager.releaseSession("usb-detached")
            activeUsbDeviceKey = null
            if (_uiState.value.isUsbDirectActive || forceResetDirectSession) {
                _uiState.update {
                    val clearedStaged = it.stagedDeleteKeys.size
                    resetDirectDriveState(
                        state = it,
                        clearOnlyIfDirect = false,
                        nextMessage = if (clearedStaged > 0) {
                            AppStrings.get(R.string.snack_card_removed_cleared, "已拔卡，清空 $clearedStaged 张未提交的待删记录", clearedStaged)
                        } else {
                            it.message
                        }
                    )
                }
            }
        }
        checkAutoDetect(forceReload = false)
    }

    fun onSystemMediaRemoved(isEject: Boolean = false) {
        // Ignore expected MEDIA_UNMOUNTED / BAD_REMOVAL broadcasts caused by our own claimInterface(force=true)
        if (UsbDirectDriveManager.isClaimingOrActive()) return
        OtgDiagnostics.log("USB", "收到系统存储卷移除广播 (eject=$isEject)")
        detectJob?.cancel()
        val devKey = currentUsbDeviceKeyOrFallback()
        if (isEject) {
            fallbackAdvisor.onVolumeEjected(devKey)
        } else if (!_uiState.value.settings.enableUsbDirectDrive) {
            // Brief grace wait so a physical unplug's USB_DEVICE_DETACHED broadcast arrives first
            viewModelScope.launch {
                delay(450L)
                if (_uiState.value.settings.enableUsbDirectDrive) return@launch
                if (UsbDirectDriveManager.isClaimingOrActive()) return@launch
                val usbStillOnline = UsbDirectDriveManager.findConnectedDevice(getApplication()) != null
                if (usbStillOnline) {
                    val rec = fallbackAdvisor.onVolumeRemoved(
                        deviceKey = devKey,
                        usbStillOnline = true,
                        isClaimingOrActive = false,
                        isDirectDriveEnabled = false
                    )
                    if (rec != null) emitFallbackRecommendation(rec)
                }
            }
        }
        checkAutoDetect(forceReload = false)
    }

    fun onDirectorySelected(uri: Uri) {
        cancelDirectXmpDebounceJobs()
        activeUsbDeviceKey = null
        repo.saveLastTreeUri(uri)
        viewModelScope.launch {
            UsbDirectDriveManager.releaseSessionSafely("manual-saf-pick")
            loadTreeDirectory(uri)
        }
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
            detectJob?.cancel()
            detectJob = viewModelScope.launch {
                val card = withContext(Dispatchers.IO) { repo.detectRemovableCard() }
                if (shouldAbortSystemDetectLoop(
                        enableUsbDirectDrive = _uiState.value.settings.enableUsbDirectDrive,
                        isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                    ) && UsbDirectDriveManager.findConnectedDevice(getApplication()) != null
                ) {
                    return@launch
                }
                if (card != null) {
                    loadAutoDirectory(card.scanDir, card.label)
                    return@launch
                }
                val uri = _uiState.value.treeUri
                if (uri != null) {
                    loadTreeDirectory(uri)
                } else {
                    checkAutoDetect(forceReload = true)
                }
            }
            return
        }
        val uri = state.treeUri
        if (uri != null) {
            loadTreeDirectory(uri)
        } else {
            checkAutoDetect(forceReload = true)
        }
    }

    private fun loadAutoDirectory(scanDir: File, label: String) {
        loadSourceJob?.cancel()
        val myGen = ++loadGeneration
        lookLogJob?.cancel()
        A7cLookLogStore.invalidate()
        warnedXmpWriteFailure = false
        loadSourceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUsbDirectActive = false,
                    hasSonyAvfInfo = false,
                    autoDir = scanDir,
                    treeUri = null,
                    folderName = label,
                    isScanning = true,
                    allPhotos = if (it.isUsbDirectActive) emptyList() else it.allPhotos,
                    selectedKeys = emptySet(),
                    unsyncedXmpKeys = emptySet(),
                    stagedDeleteKeys = emptySet(),
                    showDirectCommitSheet = false,
                    lookLogSnapshot = null,
                    selectedLookFilter = null,
                    previewPhotoKey = null,
                    compareMode = CompareModeState.Inactive,
                    pendingDeletePhotos = emptyList(),
                    pluginPendingUpdatePlan = null
                )
            }
            try {
                val photos = repo.scanJpgFiles(scanDir)
                if (loadGeneration != myGen) return@launch
                val hasAvfInfo = repo.hasSonyAvfInfoInDir(scanDir)
                if (!_uiState.value.settings.enableUsbDirectDrive) {
                    val devKey = currentUsbDeviceKeyOrFallback()
                    val stillMounted = withContext(Dispatchers.IO) { repo.detectRemovableCard() != null }
                    fallbackAdvisor.onDirectoryScanned(
                        deviceKey = devKey,
                        volumePath = scanDir.absolutePath,
                        photoCount = photos.size,
                        isVolumeStillMounted = stillMounted,
                        isDirectDriveEnabled = false,
                        isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                    )?.let { emitFallbackRecommendation(it) }
                }
                if (loadGeneration != myGen) return@launch
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        hasSonyAvfInfo = hasAvfInfo,
                        allPhotos = photos,
                        message = if (photos.isEmpty()) AppStrings.get(R.string.snack_no_jpg_found, "未找到 JPG") else null
                    )
                }
                if (photos.isNotEmpty() && _uiState.value.settings.syncRatingToXmp) {
                    val scannedKeys = photos.mapTo(HashSet(photos.size)) { it.key }
                    val currentVolId = extractVolumeIdFromMountPath(scanDir.absolutePath)
                    val pendingToFlush = restoreUnsyncedKeys(repo.getPendingCardSyncKeys(), scannedKeys, volumeId = currentVolId)
                    if (pendingToFlush.isNotEmpty()) {
                        val flushRes = repo.flushPendingXmpInSystemMode(photos, pendingToFlush)
                        if (loadGeneration != myGen) return@launch
                        if (flushRes.succeededKeys.isNotEmpty()) {
                            _uiState.update { cur ->
                                val updatedPhotos = mergeXmpFilesIntoPhotos(cur.allPhotos, flushRes.updatedXmpFiles)
                                cur.copy(
                                    allPhotos = updatedPhotos,
                                    message = AppStrings.get(
                                        R.string.snack_auto_flushed_xmp,
                                        "已自动补写 ${flushRes.succeededKeys.size} 项评价 (.xmp)",
                                        flushRes.succeededKeys.size
                                    )
                                )
                            }
                        }
                    }
                }
                if (loadGeneration != myGen) return@launch
                refreshLookLogSilently()
                refreshPluginCard()
            } finally {
                if (loadGeneration == myGen) {
                    _uiState.update { cur -> if (cur.isScanning) cur.copy(isScanning = false) else cur }
                }
            }
        }
    }

    private fun loadTreeDirectory(uri: Uri) {
        loadSourceJob?.cancel()
        val myGen = ++loadGeneration
        lookLogJob?.cancel()
        A7cLookLogStore.invalidate()
        warnedXmpWriteFailure = false
        loadSourceJob = viewModelScope.launch {
            val resolvedFolderName = withContext(Dispatchers.IO) { repo.getFolderDisplayName(uri) }
            if (loadGeneration != myGen) return@launch
            _uiState.update {
                it.copy(
                    isUsbDirectActive = false,
                    hasSonyAvfInfo = false,
                    autoDir = null,
                    treeUri = uri,
                    folderName = resolvedFolderName,
                    isScanning = true,
                    selectedKeys = emptySet(),
                    unsyncedXmpKeys = emptySet(),
                    stagedDeleteKeys = emptySet(),
                    showDirectCommitSheet = false,
                    lookLogSnapshot = null,
                    selectedLookFilter = null,
                    previewPhotoKey = null,
                    compareMode = CompareModeState.Inactive,
                    pendingDeletePhotos = emptyList(),
                    pluginPendingUpdatePlan = null
                )
            }
            try {
                val photos = repo.scanJpgPhotos(uri)
                if (loadGeneration != myGen) return@launch
                val hasAvfInfo = repo.hasSonyAvfInfoInTree(uri)
                if (loadGeneration != myGen) return@launch
                _uiState.update {
                    it.copy(
                        isScanning = false,
                        hasSonyAvfInfo = hasAvfInfo,
                        allPhotos = photos,
                        message = if (photos.isEmpty()) AppStrings.get(R.string.snack_no_jpg_found, "未找到 JPG") else null
                    )
                }
                refreshLookLogSilently()
                refreshPluginCard()
            } finally {
                if (loadGeneration == myGen) {
                    _uiState.update { cur -> if (cur.isScanning) cur.copy(isScanning = false) else cur }
                }
            }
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

    fun setLookFilter(lookName: String?) {
        _uiState.update { current ->
            val next = if (current.selectedLookFilter == lookName) null else lookName
            current.copy(selectedLookFilter = next)
        }
    }

    fun resetFilters() {
        _uiState.update {
            it.copy(
                importFilter = ImportFilter.ALL,
                flagFilter = FlagFilter.ALL,
                selectedStarFilters = emptySet(),
                selectedLookFilter = null
            )
        }
    }

    fun refreshLookLogSilently(forceRefresh: Boolean = false) {
        lookLogJob?.cancel()
        lookLogJob = viewModelScope.launch {
            val state = _uiState.value
            val expectedUsbSessionId = if (state.isUsbDirectActive) UsbDirectDriveManager.getActiveSession()?.sessionId else null
            val expectedAutoDir = state.autoDir
            val expectedTreeUri = state.treeUri
            val rootDir = expectedAutoDir?.let { dir ->
                if (dir.name.equals("DCIM", ignoreCase = true)) dir.parentFile ?: dir else dir
            }
            val snapshot = A7cLookLogStore.loadForActiveCard(
                context = getApplication<Application>(),
                cardRootDir = rootDir,
                safTreeUri = expectedTreeUri,
                forceRefresh = forceRefresh
            ) ?: return@launch
            _uiState.update { cur ->
                val sameSource = if (expectedUsbSessionId != null) {
                    cur.isUsbDirectActive && UsbDirectDriveManager.getActiveSession()?.sessionId == expectedUsbSessionId
                } else {
                    !cur.isUsbDirectActive && cur.autoDir == expectedAutoDir && cur.treeUri == expectedTreeUri
                }
                if (!sameSource) return@update cur
                val keepLook = cur.selectedLookFilter?.takeIf { sel ->
                    snapshot.distinctActiveLookNames.any { it.equals(sel, ignoreCase = true) }
                }
                cur.copy(
                    lookLogSnapshot = snapshot,
                    selectedLookFilter = keepLook
                )
            }
        }
    }

    fun resolveLookMatch(photo: SdPhoto, metadata: PhotoMetadata? = null): A7cLookMatch? {
        val entries = _uiState.value.lookLogSnapshot?.entries.orEmpty()
        if (entries.isEmpty()) return null
        val exifDt = metadata?.dateTimeOriginal
        if (!exifDt.isNullOrBlank()) {
            return A7cLookLogParser.matchByExifDateTime(entries, exifDt)
        }
        return A7cLookLogParser.matchByLastModifiedMillis(entries, photo.lastModified)
    }

    fun refreshImportedStatus() {
        val currentPhotos = _uiState.value.allPhotos
        if (currentPhotos.isEmpty()) return
        viewModelScope.launch {
            val liveImportedKeys = repo.syncImportedKeysWithGallery()
            _uiState.update { state ->
                val updated = applyLiveImportedKeys(state.allPhotos, liveImportedKeys)
                if (updated != state.allPhotos) state.copy(allPhotos = updated) else state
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
            showMessage(AppStrings.get(R.string.snack_need_2_to_compare, "至少需要 2 张照片才能对比"))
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

    private fun resolveInitialScopedBurstKeys(
        state: CardPickUiState,
        topPhotoKey: String,
        bottomPhotoKey: String
    ): List<String>? {
        val allVisible = state.visiblePhotos.ifEmpty { state.allPhotos }
        val exifHints = allVisible.mapNotNull { photo ->
            OtgThumbnailLoader.getCachedMetadata(photo)?.let { meta ->
                photo.key to com.cardpick.app.data.BurstExifHint(
                    isContinuousBurst = meta.isContinuousBurst,
                    sequenceNumber = meta.burstSequenceNumber
                )
            }
        }.toMap()
        val resolved = com.cardpick.app.data.BurstTimeGrouper.resolveCompareCandidatePool(
            allVisiblePhotos = allVisible,
            topPhotoKey = topPhotoKey,
            bottomPhotoKey = bottomPhotoKey,
            mode = state.settings.burstDetectionMode,
            exifHints = exifHints
        )
        return if (resolved.isBurstScoped && resolved.photos.size >= 2) {
            resolved.photos.map { it.key }
        } else {
            null
        }
    }

    fun selectCompareSecondPhoto(secondPhotoKey: String) {
        _uiState.update { state ->
            val picking = state.compareMode as? CompareModeState.PickingSecond ?: return@update state
            if (secondPhotoKey == picking.anchorPhotoKey) return@update state
            // Lock scope ONCE at entry: only burst-scoped when initial A & B belong to the exact same burst group
            val initialScopedKeys = resolveInitialScopedBurstKeys(
                state = state,
                topPhotoKey = picking.anchorPhotoKey,
                bottomPhotoKey = secondPhotoKey
            )
            state.copy(
                previewPhotoKey = null,
                compareMode = CompareModeState.Active(
                    topPhotoKey = picking.anchorPhotoKey,
                    bottomPhotoKey = secondPhotoKey,
                    focusedSlot = CompareFocusSlot.TOP,
                    origin = CompareOrigin.FROM_PREVIEW,
                    originBurstGroupId = null,
                    scopedPoolKeys = initialScopedKeys
                )
            )
        }
    }

    fun startComparePair(
        topPhotoKey: String,
        bottomPhotoKey: String,
        origin: CompareOrigin = CompareOrigin.FROM_BURST,
        originBurstGroupId: String? = null,
        scopedBurstKeys: List<String>? = null
    ) {
        if (topPhotoKey == bottomPhotoKey) return
        _uiState.update { state ->
            val effectiveScopedKeys = scopedBurstKeys?.takeIf { it.size >= 2 }
                ?: resolveInitialScopedBurstKeys(state, topPhotoKey, bottomPhotoKey)
            state.copy(
                previewPhotoKey = null,
                compareMode = CompareModeState.Active(
                    topPhotoKey = topPhotoKey,
                    bottomPhotoKey = bottomPhotoKey,
                    focusedSlot = CompareFocusSlot.TOP,
                    origin = origin,
                    originBurstGroupId = originBurstGroupId,
                    scopedPoolKeys = effectiveScopedKeys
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
            val visibleKeySet = allVisible.mapTo(HashSet(allVisible.size)) { it.key }
            // Strictly honor the entry-locked scope: burst-only if entered with same-burst pair, otherwise all visible photos
            val candidateKeys = active.scopedPoolKeys
                ?.filter { it in visibleKeySet }
                ?.takeIf { it.size >= 2 }
                ?: allVisible.map { it.key }
            val nextBottomKey = CompareSyncMath.stepCandidateKey(
                photoKeys = candidateKeys,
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
            val active = state.compareMode as? CompareModeState.Active
            val targetKey = if (active?.origin == CompareOrigin.FROM_BURST) {
                null
            } else {
                returnToPhotoKey?.takeIf { key ->
                    state.visiblePhotos.any { it.key == key }
                }
            }
            state.copy(
                compareMode = CompareModeState.Inactive,
                previewPhotoKey = targetKey
            )
        }
    }

    fun importSingle(photo: SdPhoto, importCroppedVariant: Boolean = false) {
        if (importCroppedVariant && photo.hasCrop) {
            importSingleCrop(photo)
        } else {
            importList(listOf(photo), clearCurrentSelection = false, includeCroppedVariants = false)
        }
    }

    private fun importSingleCrop(photo: SdPhoto) {
        if (_uiState.value.isBusy || !photo.hasCrop) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImporting = true,
                    importCompleted = 0,
                    importTotal = 1
                )
            }
            try {
                val result = repo.importSingleCropToGallery(photo) { done, total ->
                    _uiState.update { it.copy(importCompleted = done, importTotal = total) }
                }
                val importedKeys = repo.syncImportedKeysWithGallery()
                _uiState.update { current ->
                    val refreshed = applyLiveImportedKeys(current.allPhotos, importedKeys)
                    val msg = if (result.failedCount == 0 && result.cropSuccessCount > 0) {
                        val cropName = photo.croppedVariant?.exportDisplayName().orEmpty()
                        AppStrings.get(R.string.snack_crop_imported, "已导入裁切图 $cropName", cropName)
                    } else {
                        AppStrings.get(R.string.snack_crop_import_failed, "裁切图导入失败")
                    }
                    current.copy(
                        isImporting = false,
                        allPhotos = refreshed,
                        message = msg
                    )
                }
            } finally {
                _uiState.update { cur -> if (cur.isImporting) cur.copy(isImporting = false) else cur }
            }
        }
    }

    fun importSelected() {
        val state = _uiState.value
        val targets = state.allPhotos.filter { it.key in state.selectedKeys }
        if (targets.isEmpty()) return
        importList(targets, clearCurrentSelection = true, includeCroppedVariants = true)
    }

    fun exportSingleWithWatermark(photo: SdPhoto, style: WatermarkStyle, metadataHint: PhotoMetadata? = null) {
        exportListWithWatermark(
            targets = listOf(photo),
            style = style,
            metadataByKey = if (metadataHint != null) mapOf(photo.key to metadataHint) else emptyMap(),
            clearCurrentSelection = false
        )
    }

    fun exportSelectedWithWatermark(style: WatermarkStyle) {
        val state = _uiState.value
        val targets = state.allPhotos.filter { it.key in state.selectedKeys }
        if (targets.isEmpty()) return
        exportListWithWatermark(
            targets = targets,
            style = style,
            metadataByKey = emptyMap(),
            clearCurrentSelection = true
        )
    }

    private fun exportListWithWatermark(
        targets: List<SdPhoto>,
        style: WatermarkStyle,
        metadataByKey: Map<String, PhotoMetadata>,
        clearCurrentSelection: Boolean
    ) {
        if (_uiState.value.isBusy || targets.isEmpty() || !style.isExportable) return
        val settings = _uiState.value.settings
        val exportMode = settings.watermarkExportMode
        val resolution = settings.watermarkExportResolution
        val lookNameLanguage = settings.watermarkLookNameLanguage
        val alsoImportOriginal = exportMode == WatermarkExportMode.ORIGINAL_AND_WATERMARK
        val totalSteps = targets.size * if (alsoImportOriginal) 2 else 1

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImporting = true,
                    importCompleted = 0,
                    importTotal = totalSteps
                )
            }

            var wmSuccess = 0
            var wmFailed = 0
            var origSuccess = 0
            var completed = 0
            var summaryMsg: String? = null
            var refreshedImportedKeys: Set<String>? = null

            try {
                for (photo in targets) {
                    val meta = metadataByKey[photo.key]
                    val look = resolveLookMatch(photo, meta)
                    val ok = OtgThumbnailLoader.withHighPriorityOtg {
                        PhotoWatermarkRenderer.exportPhotoWithWatermark(
                            context = getApplication<Application>(),
                            photo = photo,
                            style = style,
                            lookMatch = look,
                            metadataHint = meta,
                            exportMode = exportMode,
                            resolution = resolution,
                            lookNameLanguage = lookNameLanguage
                        )
                    }
                    if (ok) wmSuccess++ else wmFailed++
                    completed++
                    _uiState.update { it.copy(importCompleted = completed, importTotal = totalSteps) }

                    if (alsoImportOriginal) {
                        val origRes = repo.importPhotosToGallery(
                            photos = listOf(photo),
                            includeCroppedVariants = false,
                            onProgress = { _, _ -> }
                        )
                        origSuccess += origRes.successCount
                        completed++
                        _uiState.update { it.copy(importCompleted = completed, importTotal = totalSteps) }
                    }
                }

                if (alsoImportOriginal) {
                    refreshedImportedKeys = repo.syncImportedKeysWithGallery()
                }

                summaryMsg = if (targets.size == 1) {
                    if (wmSuccess > 0) {
                        if (alsoImportOriginal && origSuccess > 0) {
                            AppStrings.get(R.string.snack_wm_imported_single_with_orig, "已导入水印图（${style.label}）及原图", style.label)
                        } else {
                            AppStrings.get(R.string.snack_wm_imported_single, "已导入水印图（${style.label}）", style.label)
                        }
                    } else {
                        AppStrings.get(R.string.snack_wm_export_failed, "水印图导出失败")
                    }
                } else {
                    buildString {
                        append(AppStrings.get(R.string.snack_wm_exported_multi, "已导出 $wmSuccess 张水印图（${style.label}）", wmSuccess, style.label))
                        if (alsoImportOriginal && origSuccess > 0) {
                            append(AppStrings.get(R.string.snack_wm_exported_orig_suffix, "，原图 $origSuccess 张", origSuccess))
                        }
                        if (wmFailed > 0) {
                            append(AppStrings.get(R.string.snack_wm_exported_fail_suffix, "，失败 $wmFailed 张", wmFailed))
                        }
                    }
                }
            } finally {
                val importedKeysSnapshot = refreshedImportedKeys
                val msgSnapshot = summaryMsg
                _uiState.update { cur ->
                    val updatedPhotos = if (importedKeysSnapshot != null) {
                        applyLiveImportedKeys(cur.allPhotos, importedKeysSnapshot)
                    } else {
                        cur.allPhotos
                    }
                    cur.copy(
                        isImporting = false,
                        allPhotos = updatedPhotos,
                        selectedKeys = if (clearCurrentSelection && msgSnapshot != null) emptySet() else cur.selectedKeys,
                        message = msgSnapshot ?: cur.message
                    )
                }
            }
        }
    }

    private fun importList(
        targets: List<SdPhoto>,
        clearCurrentSelection: Boolean,
        includeCroppedVariants: Boolean
    ) {
        if (_uiState.value.isBusy || targets.isEmpty()) return
        val estimatedTotal = targets.size + if (includeCroppedVariants) {
            targets.count { it.hasCrop && !it.isStandaloneCrop }
        } else {
            0
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isImporting = true,
                    importCompleted = 0,
                    importTotal = estimatedTotal
                )
            }
            try {
                val result = repo.importPhotosToGallery(
                    photos = targets,
                    includeCroppedVariants = includeCroppedVariants
                ) { done, total ->
                    _uiState.update { it.copy(importCompleted = done, importTotal = total) }
                }
                val importedKeys = repo.syncImportedKeysWithGallery()
                _uiState.update { current ->
                    val refreshed = applyLiveImportedKeys(current.allPhotos, importedKeys)
                    val baseSuccess = if (result.successCount > 0 && result.cropSuccessCount > 0) {
                        AppStrings.get(
                            R.string.snack_imported_with_crops,
                            "已导入 ${result.successCount} 张照片（含 ${result.cropSuccessCount} 张裁切图）",
                            result.successCount,
                            result.cropSuccessCount
                        )
                    } else if (result.cropSuccessCount > 0 && result.successCount == 0) {
                        AppStrings.get(
                            R.string.snack_imported_crops_only,
                            "已导入 ${result.cropSuccessCount} 张裁切图",
                            result.cropSuccessCount
                        )
                    } else {
                        AppStrings.get(R.string.snack_imported_photos, "已导入 ${result.successCount} 张", result.successCount)
                    }
                    val msg = if (result.failedCount == 0) {
                        baseSuccess
                    } else {
                        AppStrings.get(
                            R.string.snack_imported_partial_fail,
                            "$baseSuccess，失败 ${result.failedCount} 张",
                            baseSuccess,
                            result.failedCount
                        )
                    }
                    current.copy(
                        isImporting = false,
                        allPhotos = refreshed,
                        selectedKeys = if (clearCurrentSelection) emptySet() else current.selectedKeys,
                        message = msg
                    )
                }
            } finally {
                _uiState.update { cur -> if (cur.isImporting) cur.copy(isImporting = false) else cur }
            }
        }
    }

    private fun applyLiveImportedKeys(photos: List<SdPhoto>, importedKeys: Set<String>): List<SdPhoto> {
        return photos.map { p ->
            val isImp = if (p.isStandaloneCrop) {
                val cropKey = com.cardpick.app.data.SdCropVariant(p.uri, p.name, p.sizeBytes, p.lastModified).importedKey
                cropKey in importedKeys || "${p.name}|${p.sizeBytes}" in importedKeys
            } else {
                p.key in importedKeys
            }
            val cropImp = p.croppedVariant?.let { it.importedKey in importedKeys } ?: isImp
            if (isImp != p.imported || cropImp != p.cropImported) {
                p.copy(imported = isImp, cropImported = cropImp)
            } else {
                p
            }
        }
    }

    private fun mergeXmpFilesIntoPhotos(
        photos: List<SdPhoto>,
        xmpByPhotoKey: Map<String, com.cardpick.app.data.RelatedFile?>
    ): List<SdPhoto> {
        if (xmpByPhotoKey.isEmpty() || xmpByPhotoKey.values.none { it != null }) return photos
        return photos.map { p ->
            val xmp = xmpByPhotoKey[p.key]
            if (xmp != null) {
                val others = p.relatedFiles.filterNot { it.name.equals(xmp.name, ignoreCase = true) }
                p.copy(relatedFiles = others + xmp)
            } else {
                p
            }
        }
    }

    private fun resetDirectDriveState(
        state: CardPickUiState,
        clearOnlyIfDirect: Boolean = false,
        clearPendingDelete: Boolean = true,
        nextMessage: String? = state.message
    ): CardPickUiState {
        val shouldClear = !clearOnlyIfDirect || state.isUsbDirectActive
        return state.copy(
            isUsbDirectActive = false,
            isScanning = false,
            hasSonyAvfInfo = if (shouldClear) false else state.hasSonyAvfInfo,
            folderName = if (shouldClear) "" else state.folderName,
            allPhotos = if (shouldClear) emptyList() else state.allPhotos,
            selectedKeys = emptySet(),
            unsyncedXmpKeys = emptySet(),
            stagedDeleteKeys = emptySet(),
            showDirectCommitSheet = false,
            lookLogSnapshot = if (shouldClear) null else state.lookLogSnapshot,
            selectedLookFilter = if (shouldClear) null else state.selectedLookFilter,
            previewPhotoKey = null,
            compareMode = CompareModeState.Inactive,
            pendingDeletePhotos = if (clearPendingDelete) emptyList() else state.pendingDeletePhotos,
            pluginPendingUpdatePlan = if (shouldClear) null else state.pluginPendingUpdatePlan,
            pluginSnapshot = if (shouldClear) A7cPluginCardSnapshot.NoCard else state.pluginSnapshot,
            message = nextMessage
        )
    }

    private fun settleFocusAfterDeletion(
        currentCompareMode: CompareModeState,
        deletedKeys: Set<String>,
        oldPreviewKey: String?,
        oldPreviewIndex: Int,
        remainingVisible: List<SdPhoto>
    ): Pair<CompareModeState, String?> {
        val (nextCompareMode, compareFallbackPreviewKey) = when (currentCompareMode) {
            CompareModeState.Inactive -> currentCompareMode to null
            is CompareModeState.PickingSecond -> {
                if (currentCompareMode.anchorPhotoKey in deletedKeys || remainingVisible.size < 2) {
                    CompareModeState.Inactive to null
                } else {
                    currentCompareMode to null
                }
            }
            is CompareModeState.Active -> {
                val topDel = currentCompareMode.topPhotoKey in deletedKeys
                val botDel = currentCompareMode.bottomPhotoKey in deletedKeys
                when {
                    !topDel && !botDel -> currentCompareMode to null
                    topDel && !botDel -> {
                        val survivor = currentCompareMode.bottomPhotoKey.takeIf { k -> remainingVisible.any { it.key == k } }
                        CompareModeState.Inactive to survivor
                    }
                    !topDel && botDel -> {
                        val survivor = currentCompareMode.topPhotoKey.takeIf { k -> remainingVisible.any { it.key == k } }
                        CompareModeState.Inactive to survivor
                    }
                    else -> CompareModeState.Inactive to null
                }
            }
        }
        val nextPreviewKey = compareFallbackPreviewKey ?: when {
            oldPreviewKey == null -> null
            oldPreviewKey !in deletedKeys -> oldPreviewKey
            remainingVisible.isEmpty() -> null
            oldPreviewIndex >= 0 -> remainingVisible[oldPreviewIndex.coerceAtMost(remainingVisible.lastIndex)].key
            else -> remainingVisible.first().key
        }
        return nextCompareMode to nextPreviewKey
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
        val targetKeys = targets.map { it.key }
        val cancelledDirectXmpKeys = cancelDirectXmpDebounceJobs(targetKeys)

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    pendingDeletePhotos = emptyList(),
                    isDeleting = true,
                    deleteCompleted = 0,
                    deleteTotal = targets.size
                )
            }

            try {
                val result = repo.deletePhotosFromCard(
                    photos = targets,
                    deleteRelatedFiles = deleteRelated,
                    writeMode = state.settings.usbDirectWriteMode
                ) { done, total ->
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
                    // Any in-flight direct XMP write cancelled for a photo that survived deletion
                    // (e.g. camera-locked AM_RDO or write failure) remains pending card sync.
                    val survivingCancelledXmp = filterKeysNeedingXmpSync(
                        cancelledDirectXmpKeys - result.deletedKeys,
                        remainingAll
                    )
                    val updatedState = current.copy(
                        isDeleting = false,
                        allPhotos = remainingAll,
                        selectedKeys = current.selectedKeys - result.deletedKeys,
                        unsyncedXmpKeys = (current.unsyncedXmpKeys - result.deletedKeys) + survivingCancelledXmp,
                        stagedDeleteKeys = current.stagedDeleteKeys - result.deletedKeys
                    )
                    val remainingVisible = updatedState.visiblePhotos
                    val (nextCompareMode, nextPreviewKey) = settleFocusAfterDeletion(
                        currentCompareMode = current.compareMode,
                        deletedKeys = result.deletedKeys,
                        oldPreviewKey = oldPreviewKey,
                        oldPreviewIndex = oldPreviewIndex,
                        remainingVisible = remainingVisible
                    )

                    val msg = buildDeleteMessage(
                        deletedPhotos = result.deletedPhotos,
                        deletedRawFiles = result.deletedRawFiles,
                        deletedSidecarFiles = result.deletedSidecarFiles,
                        deletedCropFiles = result.deletedCropFiles,
                        failedPhotos = result.failedPhotos,
                        skippedProtectedPhotos = result.skippedProtectedPhotos,
                        isAutoDirMode = current.autoDir != null || current.isUsbDirectActive
                    )

                    updatedState.copy(
                        previewPhotoKey = nextPreviewKey,
                        compareMode = nextCompareMode,
                        message = msg
                    )
                }
            } finally {
                _uiState.update { cur -> if (cur.isDeleting) cur.copy(isDeleting = false) else cur }
            }
        }
    }

    private fun buildDeleteMessage(
        deletedPhotos: Int,
        deletedRawFiles: Int,
        deletedSidecarFiles: Int,
        deletedCropFiles: Int,
        failedPhotos: Int,
        skippedProtectedPhotos: Int = 0,
        isAutoDirMode: Boolean
    ): String {
        val protectedSuffix = if (skippedProtectedPhotos > 0) {
            AppStrings.get(
                R.string.delete_res_protected_suffix,
                "，已跳过 $skippedProtectedPhotos 张相机内加锁保护的照片",
                skippedProtectedPhotos
            )
        } else {
            ""
        }
        if (deletedPhotos == 0 && skippedProtectedPhotos > 0 && failedPhotos == 0) {
            return AppStrings.get(
                R.string.delete_res_protected_only,
                "已跳过 $skippedProtectedPhotos 张相机内加锁保护的照片",
                skippedProtectedPhotos
            )
        }
        if (deletedPhotos == 0 && failedPhotos > 0) {
            return if (isAutoDirMode) {
                AppStrings.get(
                    R.string.delete_res_fail_direct,
                    "删除失败，请检查 SD 卡写保护或改用「手动选目录」授权$protectedSuffix",
                    protectedSuffix
                )
            } else {
                AppStrings.get(
                    R.string.delete_res_fail_saf,
                    "删除失败，请重新选择目录并授予写入权限$protectedSuffix",
                    protectedSuffix
                )
            }
        }

        val extras = buildList {
            if (deletedRawFiles > 0) add(AppStrings.get(R.string.delete_extra_raw, "$deletedRawFiles 个 RAW", deletedRawFiles))
            if (deletedCropFiles > 0) add(AppStrings.get(R.string.delete_extra_crop, "$deletedCropFiles 张裁切图", deletedCropFiles))
            if (deletedSidecarFiles > 0) add(AppStrings.get(R.string.delete_extra_sidecar, "$deletedSidecarFiles 个关联文件", deletedSidecarFiles))
        }

        val successPart = if (extras.isEmpty()) {
            AppStrings.get(R.string.delete_res_ok, "已删除 $deletedPhotos 张照片", deletedPhotos)
        } else {
            val extraText = extras.joinToString(AppStrings.get(R.string.common_list_separator, "、"))
            AppStrings.get(R.string.delete_res_ok_with_extras, "已删除 $deletedPhotos 张照片及 $extraText", deletedPhotos, extraText)
        }

        return if (failedPhotos > 0) {
            AppStrings.get(
                R.string.delete_res_partial_fail,
                "$successPart，失败 $failedPhotos 张$protectedSuffix",
                successPart,
                failedPhotos,
                protectedSuffix
            )
        } else {
            "$successPart$protectedSuffix"
        }
    }


    fun runOtgDiagnostics() {
        val state = _uiState.value
        if (state.isRunningDiagnostics || state.otgHealthState is OtgHealthUiState.Running) return
        diagJob?.cancel()
        diagJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningDiagnostics = true,
                    diagReportKind = DiagReportKind.OTG_BENCHMARK,
                    diagProgress = AppStrings.get(R.string.diag_preparing, "正在准备诊断测试…"),
                    diagReport = ""
                )
            }
            try {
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
                        diagReportKind = DiagReportKind.OTG_BENCHMARK,
                        diagProgress = AppStrings.get(R.string.diag_done, "诊断完成"),
                        diagReport = report
                    )
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                _uiState.update {
                    it.copy(
                        isRunningDiagnostics = false,
                        diagReportKind = DiagReportKind.OTG_BENCHMARK,
                        diagProgress = AppStrings.get(R.string.diag_stopped, "已停止"),
                        diagReport = if (it.diagReport.isBlank()) {
                            AppStrings.get(R.string.diag_otg_stopped_report, "已手动停止 OTG 读写诊断。")
                        } else {
                            it.diagReport
                        }
                    )
                }
            } finally {
                _uiState.update { cur -> if (cur.isRunningDiagnostics) cur.copy(isRunningDiagnostics = false) else cur }
            }
        }
    }

    fun runUsbRawProbe(mode: UsbProbeMode) {
        if (_uiState.value.isRunningDiagnostics) return
        cancelDirectXmpDebounceJobs()
        diagJob?.cancel()
        // Release active direct-drive session safely so probe gets exclusive USB access
        val hadDirectSession = _uiState.value.isUsbDirectActive
        diagJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRunningDiagnostics = true,
                    diagReportKind = DiagReportKind.USB_RAW_PROBE,
                    diagProgress = AppStrings.get(R.string.diag_scanning_usb, "正在扫描 USB 设备…"),
                    diagReport = ""
                )
            }
            try {
                UsbDirectDriveManager.setInternalTransition(true)
                if (hadDirectSession) {
                    UsbDirectDriveManager.releaseSessionSafely("probe-run")
                }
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
                        diagProgress = AppStrings.get(R.string.diag_stress_done, "压测完成"),
                        diagReport = report
                    )
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                _uiState.update {
                    it.copy(
                        isRunningDiagnostics = false,
                        diagProgress = AppStrings.get(R.string.diag_stopped, "已停止"),
                        diagReport = if (it.diagReport.isBlank()) AppStrings.get(R.string.diag_stress_stopped_report, "已手动停止 USB 直驱压测。") else it.diagReport
                    )
                }
            } finally {
                withContext(NonCancellable) {
                    try {
                        if (hadDirectSession && _uiState.value.settings.enableUsbDirectDrive) {
                            delay(300L)
                            UsbDirectDriveManager.setInternalTransition(false)
                            mountAndLoadUsbDirect(requestPermission = false)
                        }
                    } finally {
                        UsbDirectDriveManager.setInternalTransition(false)
                    }
                    _uiState.update { cur -> if (cur.isRunningDiagnostics) cur.copy(isRunningDiagnostics = false) else cur }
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
                diagProgress = AppStrings.get(R.string.diag_stopped, "已停止")
            )
        }
    }

    fun refreshLastOtgHealthRecord() {
        val target = UsbDirectDriveManager.findConnectedDevice(getApplication())
        val vidPid = target?.let {
            String.format(java.util.Locale.US, "0x%04X:0x%04X", it.device.vendorId, it.device.productId)
        }
        val rec = settingsStore.getOtgHealthRecord(vidPid)
        _uiState.update { it.copy(lastOtgHealthRecord = rec) }
    }

    fun runOtgHealthCheck(mode: OtgHealthMode) {
        if (_uiState.value.otgHealthState is OtgHealthUiState.Running || _uiState.value.isRunningDiagnostics) return
        cancelDirectXmpDebounceJobs()
        otgHealthJob?.cancel()
        val hadDirectSession = _uiState.value.isUsbDirectActive || UsbDirectDriveManager.getActiveSession() != null
        otgHealthJob = viewModelScope.launch {
            try {
                UsbDirectDriveManager.setInternalTransition(true)
                if (hadDirectSession) {
                    UsbDirectDriveManager.releaseSessionSafely("otg-health-check")
                }
                _uiState.update {
                    it.copy(
                        otgHealthState = OtgHealthUiState.Running(
                            mode = mode,
                            stage = "mount",
                            percent = 0,
                            label = if (hadDirectSession) {
                                AppStrings.get(R.string.otg_health_releasing_direct, "正在释放直连并等待系统挂载…")
                            } else {
                                AppStrings.get(R.string.otg_health_preparing, "正在准备检测…")
                            }
                        )
                    )
                }
                val verdict = SystemOtgHealthChecker.runCheck(
                    context = getApplication(),
                    repo = repo,
                    mode = mode,
                    onProgress = { stage, percent, label ->
                        _uiState.update {
                            it.copy(
                                otgHealthState = OtgHealthUiState.Running(
                                    mode = mode,
                                    stage = stage,
                                    percent = percent,
                                    label = label
                                )
                            )
                        }
                    }
                )
                val persistable = verdict.level in setOf(
                    OtgHealthLevel.SEVERE,
                    OtgHealthLevel.MILD,
                    OtgHealthLevel.QUICK_PASS,
                    OtgHealthLevel.GOOD
                )
                if (persistable) {
                    val rec = OtgHealthRecord(
                        timestampMs = System.currentTimeMillis(),
                        usbVidPid = verdict.metrics?.usbVidPid,
                        mode = mode,
                        level = verdict.level
                    )
                    settingsStore.saveOtgHealthRecord(rec)
                }
                val latestRec = settingsStore.getOtgHealthRecord(verdict.metrics?.usbVidPid)
                _uiState.update {
                    it.copy(
                        otgHealthState = OtgHealthUiState.Done(
                            verdict = verdict,
                            switchedFromDirectNote = hadDirectSession
                        ),
                        lastOtgHealthRecord = latestRec ?: it.lastOtgHealthRecord
                    )
                }
            } catch (_: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(otgHealthState = OtgHealthUiState.Idle) }
            } finally {
                withContext(NonCancellable) {
                    try {
                        if (hadDirectSession && _uiState.value.settings.enableUsbDirectDrive) {
                            delay(300L)
                            UsbDirectDriveManager.setInternalTransition(false)
                            mountAndLoadUsbDirect(requestPermission = false)
                        }
                    } finally {
                        UsbDirectDriveManager.setInternalTransition(false)
                    }
                    _uiState.update { cur ->
                        if (cur.otgHealthState is OtgHealthUiState.Running) {
                            cur.copy(otgHealthState = OtgHealthUiState.Idle)
                        } else {
                            cur
                        }
                    }
                }
            }
        }
    }

    fun cancelOtgHealthCheck() {
        otgHealthJob?.cancel()
        otgHealthJob = null
        _uiState.update { it.copy(otgHealthState = OtgHealthUiState.Idle) }
    }

    fun resetOtgHealthState() {
        if (_uiState.value.otgHealthState is OtgHealthUiState.Running) {
            cancelOtgHealthCheck()
        } else {
            _uiState.update { it.copy(otgHealthState = OtgHealthUiState.Idle) }
        }
    }

    fun resolvePickedFileName(uri: Uri): String? = pluginRepo.resolveDisplayNameFromUri(uri)

    fun refreshPluginCard() {
        val state = _uiState.value
        if (state.isRunningDiagnostics || state.otgHealthState is OtgHealthUiState.Running) return
        pluginRefreshJob?.cancel()
        val myGen = ++pluginRefreshGeneration
        pluginRefreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPluginCard = true) }
            try {
                val snapshot = pluginRepo.inspectCard(
                    isUsbDirectActive = state.isUsbDirectActive,
                    autoDir = state.autoDir,
                    treeUri = state.treeUri,
                    folderName = state.folderName
                )
                if (pluginRefreshGeneration != myGen) return@launch
                val volLabel = snapshot.volumeLabel
                val volId = snapshot.volumeId
                val localTag = if (volLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) { pluginBackupStore.getLastInstalledTag(volLabel, volumeId = volId) }
                } else null
                val backupMeta = if (volLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) { pluginBackupStore.loadBackupMeta(volLabel, volumeId = volId) }
                } else null
                if (pluginRefreshGeneration != myGen) return@launch
                _uiState.update { current ->
                    val comp = recomputePluginComparison(snapshot, current.remotePluginRelease)
                    current.copy(
                        pluginSnapshot = snapshot,
                        pluginLocalRecordedTag = localTag,
                        pluginBackupMeta = backupMeta,
                        pluginModComparison = comp,
                        isLoadingPluginCard = false
                    )
                }
            } finally {
                if (pluginRefreshGeneration == myGen) {
                    _uiState.update { cur -> if (cur.isLoadingPluginCard) cur.copy(isLoadingPluginCard = false) else cur }
                }
            }
        }
    }

    private fun recomputePluginComparison(
        snapshot: A7cPluginCardSnapshot,
        release: A7cRemoteRelease?
    ): A7cModVersionComparison? {
        if (release == null || !release.isSdBootPreloaded || release.manifestModSha256.isEmpty()) {
            return null
        }
        return A7cPluginUpdateParser.compareInstalledMods(
            cardMods = snapshot.modFiles,
            remoteModSha256 = release.manifestModSha256,
            includeOptionalSoftSkin = false,
            remoteOptionalModSha256 = release.optionalModEntries.associate { it.fileName to it.sha256 },
            knownOptionalModNames = release.optionalModEntries.map { it.fileName }.toSet()
        )
    }

    fun toggleA7cSafeMode(enableSafeMode: Boolean) {
        val state = _uiState.value
        if (state.isBusy) return
        val label = if (enableSafeMode) {
            AppStrings.get(R.string.plugin_busy_enable_safe, "正在写入 A7C_OFF…")
        } else {
            AppStrings.get(R.string.plugin_busy_disable_safe, "正在移除 A7C_OFF…")
        }
        runPluginWriteOperation(label) {
            pluginRepo.setSafeMode(
                enableSafeMode = enableSafeMode,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
            )
        }
    }

    fun createMissingPluginDirs() {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation(AppStrings.get(R.string.plugin_busy_create_dirs, "正在创建缺失目录…")) {
            pluginRepo.createMissingDirectories(
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
            )
        }
    }

    fun importPluginMod(sourceUri: Uri, rawFileName: String, overwrite: Boolean) {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation(AppStrings.get(R.string.plugin_busy_write_file, "正在校验并写入 $rawFileName…", rawFileName)) {
            pluginRepo.importModFile(
                sourceUri = sourceUri,
                rawFileName = rawFileName,
                overwrite = overwrite,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
            )
        }
    }

    fun deletePluginMod(fileName: String) {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation(AppStrings.get(R.string.plugin_busy_delete_file, "正在删除 $fileName…", fileName)) {
            pluginRepo.deleteModFile(
                fileName = fileName,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
            )
        }
    }

    fun importPluginBin(targetDirName: String, sourceUri: Uri, rawFileName: String, overwrite: Boolean) {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation(
            AppStrings.get(R.string.plugin_busy_write_asset, "正在校验并写入 $targetDirName/$rawFileName…", targetDirName, rawFileName)
        ) {
            pluginRepo.importBinFile(
                targetDirName = targetDirName,
                sourceUri = sourceUri,
                rawFileName = rawFileName,
                overwrite = overwrite,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
            )
        }
    }

    fun importPluginBinsBatch(
        targetDirName: String,
        sourceEntries: List<Pair<Uri, String>>,
        overwrite: Boolean
    ) {
        val state = _uiState.value
        if (state.isBusy || sourceEntries.isEmpty()) return
        runPluginWriteOperation(
            AppStrings.get(R.string.plugin_busy_batch_write, "正在批量校验并写入 ${sourceEntries.size} 个 .bin…", sourceEntries.size)
        ) {
            pluginRepo.importBinUrisBatch(
                targetDirName = targetDirName,
                sourceEntries = sourceEntries,
                overwrite = overwrite,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
            )
        }
    }

    fun loadAssetLibrary(targetDirName: String) {
        val hasAllFiles = _uiState.value.hasAllFilesAccess
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingAssetLibrary = true) }
            val result = assetLibraryStore.scanCategory(targetDirName, hasAllFiles)
            _uiState.update {
                it.copy(
                    assetLibraryScan = result,
                    isLoadingAssetLibrary = false
                )
            }
        }
    }

    fun bindAssetLibraryTree(treeUri: Uri, targetDirName: String) {
        assetLibraryStore.saveBoundTreeUri(treeUri)
        loadAssetLibrary(targetDirName)
    }

    fun resetAssetLibraryToDefault(targetDirName: String) {
        assetLibraryStore.clearBoundTreeUri()
        loadAssetLibrary(targetDirName)
    }

    fun importAssetLibraryItems(
        targetDirName: String,
        items: List<AssetLibraryItem>,
        overwrite: Boolean
    ) {
        val state = _uiState.value
        if (state.isBusy || items.isEmpty()) return
        runPluginWriteOperation(AppStrings.get(R.string.plugin_busy_lib_write, "正在从素材库写入 ${items.size} 个 .bin…", items.size)) {
            val loaded = assetLibraryStore.readItemsBytes(items).getOrElse { err ->
                return@runPluginWriteOperation com.cardpick.app.data.PluginOperationResult(
                    success = false,
                    message = err.message ?: AppStrings.get(R.string.plugin_err_read_lib, "读取素材库文件失败")
                )
            }
            pluginRepo.importBinBytesBatch(
                targetDirName = targetDirName,
                binFiles = loaded,
                overwrite = overwrite,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
            )
        }
    }

    suspend fun saveConvertedSoundToLibrary(
        rawFileName: String,
        binBytes: ByteArray
    ): Result<AssetLibraryWriteResult> {
        val result = assetLibraryWriter.writeSoundBin(rawFileName, binBytes)
        if (result.isSuccess) {
            loadAssetLibrary(A7cPluginProtocol.SOUNDS_DIR)
        }
        return result
    }

    fun writeConvertedSoundToSdCard(
        rawFileName: String,
        binBytes: ByteArray,
        overwrite: Boolean
    ) {
        val state = _uiState.value
        if (state.isBusy) return
        if (state.pluginSnapshot.connectionStatus != com.cardpick.app.data.PluginCardConnectionStatus.PLUGIN_CARD) {
            showMessage(
                AppStrings.get(
                    R.string.sound_studio_sd_unavailable_no_card,
                    "Connect an α7C SD card to write directly to SOUNDS/"
                )
            )
            return
        }
        runPluginWriteOperation(
            AppStrings.get(
                R.string.plugin_busy_write_asset,
                "Writing %1\$s/%2\$s…",
                A7cPluginProtocol.SOUNDS_DIR,
                rawFileName
            )
        ) {
            pluginRepo.importBinBytesBatch(
                targetDirName = A7cPluginProtocol.SOUNDS_DIR,
                binFiles = listOf(rawFileName to binBytes),
                overwrite = overwrite,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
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
        runPluginWriteOperation(AppStrings.get(R.string.plugin_busy_rename, "正在重命名…")) {
            pluginRepo.renameBinFile(
                targetDirName = targetDirName,
                oldName = oldName,
                newNameInput = newNameInput,
                existingNames = existingNames,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
            )
        }
    }

    fun deletePluginBin(targetDirName: String, fileName: String) {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation(AppStrings.get(R.string.plugin_busy_delete_file, "正在删除 $fileName…", fileName)) {
            pluginRepo.deleteBinFile(
                targetDirName = targetDirName,
                fileName = fileName,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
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
                    pluginUpdateError = null,
                    pluginChecksumMirrorConfirmed = false
                )
            }
            val res = A7cPluginUpdater.fetchLatestRelease(
                customMirrorPrefix = state.settings.githubMirrorPrefix,
                preferEnglish = !AppStrings.isZh()
            )
            val baseRelease = res.getOrElse { err ->
                _uiState.update {
                    it.copy(
                        isCheckingPluginUpdate = false,
                        pluginUpdateError = err.message ?: AppStrings.get(R.string.plugin_err_check_update, "检查更新失败，请检查网络")
                    )
                }
                return@launch
            }

            // Trust chain guard: if SHA256SUMS.txt fell back to a third-party mirror, pause for explicit user confirmation
            if (!baseRelease.isChecksumFromOfficialGitHub) {
                _uiState.update { current ->
                    current.copy(
                        isCheckingPluginUpdate = false,
                        remotePluginRelease = baseRelease,
                        pluginChecksumMirrorConfirmed = false,
                        pluginModComparison = null,
                        pluginUpdateError = null,
                        message = AppStrings.get(
                            R.string.plugin_msg_found_mirror,
                            "发现 ${baseRelease.tagName}（校验清单来自镜像，请先确认来源）",
                            baseRelease.tagName
                        )
                    )
                }
                return@launch
            }

            // Official GitHub checksum verified -> automatically preload & cache ~263KB sd-boot.zip for instant SHA-256 diff
            val preloaded = A7cPluginUpdater.preloadAndVerifySdBootPackage(
                release = baseRelease,
                customMirrorPrefix = state.settings.githubMirrorPrefix
            ).getOrElse { baseRelease }

            _uiState.update { current ->
                val comp = recomputePluginComparison(current.pluginSnapshot, preloaded)
                val statusMsg = when {
                    comp?.isUpToDate == true -> AppStrings.get(R.string.plugin_msg_uptodate, "当前 SD 卡已是最新 ${preloaded.tagName}", preloaded.tagName)
                    comp != null -> AppStrings.get(
                        R.string.plugin_msg_updates_found,
                        "发现 ${preloaded.tagName}（可更新 ${comp.modulesToUpdate.size} 个模块）",
                        preloaded.tagName,
                        comp.modulesToUpdate.size
                    )
                    else -> AppStrings.get(R.string.plugin_msg_found_official, "发现 ${preloaded.tagName} · 官方直连校验", preloaded.tagName)
                }
                current.copy(
                    isCheckingPluginUpdate = false,
                    remotePluginRelease = preloaded,
                    pluginChecksumMirrorConfirmed = true,
                    pluginModComparison = comp,
                    pluginUpdateError = null,
                    message = statusMsg
                )
            }
        }
    }

    fun confirmMirrorChecksumAndPreload() {
        val state = _uiState.value
        val release = state.remotePluginRelease ?: return
        if (state.isCheckingPluginUpdate || state.isPluginBusy) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCheckingPluginUpdate = true,
                    pluginChecksumMirrorConfirmed = true,
                    pluginUpdateError = null
                )
            }
            val preloadedRes = A7cPluginUpdater.preloadAndVerifySdBootPackage(
                release = release,
                customMirrorPrefix = state.settings.githubMirrorPrefix
            )
            preloadedRes.onSuccess { preloaded ->
                _uiState.update { current ->
                    val comp = recomputePluginComparison(current.pluginSnapshot, preloaded)
                    val msg = when {
                        comp?.isUpToDate == true -> AppStrings.get(
                            R.string.plugin_msg_verified_uptodate,
                            "校验完成：当前 SD 卡已是最新 ${preloaded.tagName}",
                            preloaded.tagName
                        )
                        comp != null -> AppStrings.get(
                            R.string.plugin_msg_verified_updates,
                            "校验完成：可更新 ${comp.modulesToUpdate.size} 个模块",
                            comp.modulesToUpdate.size
                        )
                        else -> AppStrings.get(R.string.plugin_msg_mirror_trusted, "已确认镜像来源并完成预校验")
                    }
                    current.copy(
                        isCheckingPluginUpdate = false,
                        remotePluginRelease = preloaded,
                        pluginChecksumMirrorConfirmed = true,
                        pluginModComparison = comp,
                        message = msg
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isCheckingPluginUpdate = false,
                        pluginUpdateError = err.message ?: AppStrings.get(R.string.plugin_err_fetch_verify, "拉取并校验升级包失败")
                    )
                }
            }
        }
    }

    fun requestInstallA7cPluginUpdate(selectedOptionalModNames: Set<String>) {
        val state = _uiState.value
        val release = state.remotePluginRelease ?: return
        if (state.isBusy) return
        if (!release.isChecksumFromOfficialGitHub && !state.pluginChecksumMirrorConfirmed) {
            showMessage(AppStrings.get(R.string.plugin_msg_trust_mirror_first, "校验清单来自第三方镜像，请先确认信任该镜像后再更新"))
            return
        }

        val comp = if (release.isSdBootPreloaded && release.manifestModSha256.isNotEmpty()) {
            A7cPluginUpdateParser.compareInstalledMods(
                cardMods = state.pluginSnapshot.modFiles,
                remoteModSha256 = release.manifestModSha256,
                selectedOptionalModNames = selectedOptionalModNames,
                remoteOptionalModSha256 = release.optionalModEntries.associate { it.fileName to it.sha256 },
                knownOptionalModNames = release.optionalModEntries.map { it.fileName }.toSet()
            )
        } else {
            null
        }

        // If obsolete extra .mod files or un-selected SoftSkinMenu.mod exist on card, show summary dialog first
        if (comp != null && (comp.obsoleteExtraMods.isNotEmpty() || comp.optionalSoftSkinOnCard)) {
            _uiState.update {
                it.copy(
                    pluginPendingUpdatePlan = PendingPluginUpdatePlan(
                        tagName = release.tagName,
                        selectedOptionalModNames = selectedOptionalModNames,
                        modulesToUpdate = comp.modulesToUpdate.ifEmpty { comp.targetModNames },
                        obsoleteExtraMods = comp.obsoleteExtraMods,
                        optionalSoftSkinOnCard = comp.optionalSoftSkinOnCard,
                        willBackupCurrentCount = state.pluginSnapshot.modFiles.size
                    )
                )
            }
            return
        }

        executeInstallA7cPluginUpdate(
            selectedOptionalModNames = selectedOptionalModNames,
            deleteObsoleteNames = emptySet()
        )
    }

    fun dismissPendingPluginUpdate() {
        _uiState.update { it.copy(pluginPendingUpdatePlan = null) }
    }

    fun confirmInstallA7cPluginUpdate(deleteObsoleteNames: Set<String>) {
        val plan = _uiState.value.pluginPendingUpdatePlan ?: return
        _uiState.update { it.copy(pluginPendingUpdatePlan = null) }
        executeInstallA7cPluginUpdate(
            selectedOptionalModNames = plan.selectedOptionalModNames,
            deleteObsoleteNames = deleteObsoleteNames
        )
    }

    private fun executeInstallA7cPluginUpdate(
        selectedOptionalModNames: Set<String>,
        deleteObsoleteNames: Set<String>
    ) {
        val state = _uiState.value
        val release = state.remotePluginRelease ?: return
        if (state.isBusy) return
        val cardAnchor = captureCardWriteAnchor(state)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPluginBusy = true,
                    pluginBusyLabel = AppStrings.get(R.string.plugin_busy_prepare_release, "准备 ${release.tagName}…", release.tagName),
                    pluginUpdateError = null
                )
            }
            try {
                val downloadRes = A7cPluginUpdater.downloadAndVerifyModPackages(
                    release = release,
                    selectedOptionalModNames = selectedOptionalModNames,
                    customMirrorPrefix = state.settings.githubMirrorPrefix,
                    onProgress = { progressMsg ->
                        _uiState.update { it.copy(pluginBusyLabel = progressMsg) }
                    }
                )
                val bundle = downloadRes.getOrElse { err ->
                    val errMsg = err.message ?: AppStrings.get(R.string.plugin_err_dl_verify, "下载或校验失败")
                    _uiState.update {
                        it.copy(
                            isPluginBusy = false,
                            pluginBusyLabel = "",
                            pluginUpdateError = errMsg,
                            message = errMsg
                        )
                    }
                    return@launch
                }

                val latestState = _uiState.value
                if (!isCardWriteAnchorStillValid(cardAnchor, latestState)) {
                    val changedMsg = AppStrings.get(R.string.plugin_err_card_changed, "存储卡已更换，已取消写入")
                    _uiState.update {
                        it.copy(
                            isPluginBusy = false,
                            pluginBusyLabel = "",
                            pluginUpdateError = changedMsg,
                            message = changedMsg
                        )
                    }
                    return@launch
                }

                _uiState.update {
                    it.copy(
                        pluginBusyLabel = AppStrings.get(
                            R.string.plugin_busy_backup_write,
                            "正在备份旧模块并写入 ${bundle.modFiles.size} 个模块…",
                            bundle.modFiles.size
                        )
                    )
                }
                val volLabel = latestState.pluginSnapshot.volumeLabel
                val writeRes = pluginRepo.importModBytesBatch(
                    modFiles = bundle.modFiles,
                    tagLabel = bundle.tagName,
                    isUsbDirectActive = latestState.isUsbDirectActive,
                    autoDir = latestState.autoDir,
                    treeUri = latestState.treeUri,
                    folderName = latestState.folderName,
                    deleteObsoleteNames = deleteObsoleteNames,
                    backupStore = pluginBackupStore,
                    backupVolumeLabel = volLabel,
                    previousInstalledTag = latestState.pluginLocalRecordedTag,
                    writeMode = latestState.settings.usbDirectWriteMode
                )
                if (writeRes.success && volLabel.isNotBlank()) {
                    pluginBackupStore.recordInstalledTag(volLabel, bundle.tagName, volumeId = latestState.pluginSnapshot.volumeId)
                }
                val updatedSnap = writeRes.snapshot ?: latestState.pluginSnapshot
                val refreshedBackup = if (updatedSnap.volumeLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.loadBackupMeta(updatedSnap.volumeLabel, volumeId = updatedSnap.volumeId)
                    }
                } else {
                    latestState.pluginBackupMeta
                }
                val recordedTag = if (updatedSnap.volumeLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.getLastInstalledTag(updatedSnap.volumeLabel, volumeId = updatedSnap.volumeId)
                    }
                } else {
                    latestState.pluginLocalRecordedTag
                }

                _uiState.update { current ->
                    current.copy(
                        isPluginBusy = false,
                        pluginBusyLabel = "",
                        pluginSnapshot = updatedSnap,
                        pluginBackupMeta = refreshedBackup,
                        pluginLocalRecordedTag = recordedTag,
                        pluginModComparison = recomputePluginComparison(updatedSnap, current.remotePluginRelease),
                        message = writeRes.message
                    )
                }
            } finally {
                _uiState.update { cur ->
                    if (cur.isPluginBusy) cur.copy(isPluginBusy = false, pluginBusyLabel = "") else cur
                }
            }
        }
    }

    fun rollbackA7cModsFromBackup() {
        val state = _uiState.value
        val volLabel = state.pluginSnapshot.volumeLabel
        if (state.isBusy || volLabel.isBlank()) return
        viewModelScope.launch {
            val backupFiles = withContext(Dispatchers.IO) {
                pluginBackupStore.loadBackupFiles(volLabel, volumeId = state.pluginSnapshot.volumeId)
            }
            if (backupFiles.isEmpty()) {
                showMessage(AppStrings.get(R.string.plugin_err_no_backup, "未找到可回滚的手机端备份"))
                return@launch
            }
            runPluginWriteOperation(
                AppStrings.get(R.string.plugin_busy_rollback, "正在从手机端备份回滚 ${backupFiles.size} 个 .mod…", backupFiles.size)
            ) {
                pluginRepo.restoreModsFromBackup(
                    backupFiles = backupFiles,
                    isUsbDirectActive = state.isUsbDirectActive,
                    autoDir = state.autoDir,
                    treeUri = state.treeUri,
                    folderName = state.folderName,
                    writeMode = state.settings.usbDirectWriteMode
                )
            }
        }
    }

    fun installOnlineZvcPack(pack: A7cOnlineZvcPack) {
        val state = _uiState.value
        val release = state.remotePluginRelease ?: return
        if (state.isBusy) return
        if (!release.isChecksumFromOfficialGitHub && !state.pluginChecksumMirrorConfirmed) {
            showMessage(AppStrings.get(R.string.plugin_msg_trust_mirror_pack, "校验清单来自第三方镜像，请先确认信任该镜像后再安装滤镜包"))
            return
        }
        val cardAnchor = captureCardWriteAnchor(state)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isPluginBusy = true,
                    pluginBusyLabel = AppStrings.get(R.string.plugin_busy_fetch_pack, "正在获取滤镜包 ${pack.displayName}…", pack.displayName)
                )
            }
            try {
                val downloadRes = A7cPluginUpdater.downloadAndVerifyZvcPack(
                    release = release,
                    pack = pack,
                    customMirrorPrefix = state.settings.githubMirrorPrefix,
                    onProgress = { progressMsg ->
                        _uiState.update { it.copy(pluginBusyLabel = progressMsg) }
                    }
                )
                val (binFiles, _) = downloadRes.getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            isPluginBusy = false,
                            pluginBusyLabel = "",
                            message = err.message ?: AppStrings.get(R.string.plugin_err_dl_pack, "下载或校验滤镜包失败")
                        )
                    }
                    return@launch
                }
                val latestState = _uiState.value
                if (!isCardWriteAnchorStillValid(cardAnchor, latestState)) {
                    _uiState.update {
                        it.copy(
                            isPluginBusy = false,
                            pluginBusyLabel = "",
                            message = AppStrings.get(R.string.plugin_err_card_changed, "存储卡已更换，已取消写入")
                        )
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        pluginBusyLabel = AppStrings.get(R.string.plugin_busy_write_zvc, "正在写入 ${binFiles.size} 个滤镜包到 ZVC/…", binFiles.size)
                    )
                }
                val writeRes = pluginRepo.importBinBytesBatch(
                    targetDirName = A7cPluginProtocol.ZVC_DIR,
                    binFiles = binFiles,
                    overwrite = true,
                    isUsbDirectActive = latestState.isUsbDirectActive,
                    autoDir = latestState.autoDir,
                    treeUri = latestState.treeUri,
                    folderName = latestState.folderName,
                    writeMode = latestState.settings.usbDirectWriteMode
                )
                _uiState.update { current ->
                    val updatedSnap = writeRes.snapshot ?: current.pluginSnapshot
                    current.copy(
                        isPluginBusy = false,
                        pluginBusyLabel = "",
                        pluginSnapshot = updatedSnap,
                        message = writeRes.message
                    )
                }
            } finally {
                _uiState.update { cur ->
                    if (cur.isPluginBusy) cur.copy(isPluginBusy = false, pluginBusyLabel = "") else cur
                }
            }
        }
    }

    fun uninstallOnlineZvcPack(fileNames: List<String>) {
        val state = _uiState.value
        if (state.isBusy || fileNames.isEmpty()) return
        runPluginWriteOperation(AppStrings.get(R.string.plugin_busy_uninstall_pack, "正在卸载滤镜包…")) {
            pluginRepo.deleteBinFilesBatch(
                targetDirName = A7cPluginProtocol.ZVC_DIR,
                fileNames = fileNames,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = state.settings.usbDirectWriteMode
            )
        }
    }

    private fun runPluginWriteOperation(
        busyLabel: String,
        action: suspend () -> com.cardpick.app.data.PluginOperationResult
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPluginBusy = true, pluginBusyLabel = busyLabel) }
            try {
                val result = action()
                val updatedSnap = result.snapshot ?: _uiState.value.pluginSnapshot
                val refreshedBackupMeta = if (updatedSnap.volumeLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.loadBackupMeta(updatedSnap.volumeLabel, volumeId = updatedSnap.volumeId)
                    }
                } else {
                    null
                }
                _uiState.update { current ->
                    val snap = result.snapshot ?: current.pluginSnapshot
                    current.copy(
                        isPluginBusy = false,
                        pluginBusyLabel = "",
                        pluginSnapshot = snap,
                        pluginBackupMeta = refreshedBackupMeta ?: current.pluginBackupMeta,
                        pluginModComparison = recomputePluginComparison(snap, current.remotePluginRelease),
                        message = result.message
                    )
                }
            } finally {
                _uiState.update { cur ->
                    if (cur.isPluginBusy) cur.copy(isPluginBusy = false, pluginBusyLabel = "") else cur
                }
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

internal data class DirectXmpBatchSnapshot(
    val keys: List<String>,
    val sessionId: Long?,
    val volumeId: String?,
    val revisions: Map<String, Long> = emptyMap()
)

internal object DirectXmpSyncPolicy {
    fun shouldMarkPendingSync(eval: PhotoEvaluation, hadExistingXmp: Boolean): Boolean =
        eval.rating > 0 || eval.flag != PhotoFlag.NONE || hadExistingXmp

    fun filterClearableKeys(
        succeededKeys: Collection<String>,
        snapshotRevisions: Map<String, Long>,
        currentRevisions: Map<String, Long>,
        pendingQueueKeys: Set<String>
    ): Set<String> {
        val clearable = LinkedHashSet<String>()
        for (key in succeededKeys) {
            val snapRev = snapshotRevisions[key] ?: continue
            if (currentRevisions[key] == snapRev && key !in pendingQueueKeys) {
                clearable.add(key)
            }
        }
        return clearable
    }

    fun syncPendingCardSyncForDirectEval(
        photoKey: String,
        eval: PhotoEvaluation,
        hadExistingXmp: Boolean,
        volumeId: String?,
        markPending: (String, String?) -> Unit,
        clearPending: (Collection<String>, String?) -> Unit
    ) {
        if (shouldMarkPendingSync(eval, hadExistingXmp)) {
            markPending(photoKey, volumeId)
        } else {
            clearPending(listOf(photoKey), volumeId)
        }
    }

    fun reconcileMicroBatchResults(
        resultMap: Map<String, com.cardpick.app.data.XmpWriteResult>,
        expectedVolumeId: String?,
        markPending: (String, String?) -> Unit
    ): Triple<Map<String, com.cardpick.app.data.RelatedFile?>, List<String>, String?> {
        val succeededXmpByKey = HashMap<String, com.cardpick.app.data.RelatedFile?>()
        val failedKeys = mutableListOf<String>()
        var firstError: String? = null
        for ((key, res) in resultMap) {
            if (res.success) {
                succeededXmpByKey[key] = res.xmpFile
            } else {
                failedKeys.add(key)
                if (firstError == null) firstError = res.error
                markPending(key, expectedVolumeId)
            }
        }
        return Triple(succeededXmpByKey, failedKeys, firstError)
    }
}

internal fun shouldAbortSystemDetectLoop(
    enableUsbDirectDrive: Boolean,
    isClaimingOrActive: Boolean
): Boolean = enableUsbDirectDrive || isClaimingOrActive

internal data class CardWriteAnchor(
    val isUsbDirectActive: Boolean,
    val directSessionId: Long?,
    val directVolumeId: String?,
    val autoDirPath: String?,
    val treeUriString: String?
)

internal fun captureCardWriteAnchor(
    state: CardPickUiState,
    activeDirectSession: UsbDirectSession? = UsbDirectDriveManager.getActiveSession()
): CardWriteAnchor {
    return if (state.isUsbDirectActive) {
        CardWriteAnchor(
            isUsbDirectActive = true,
            directSessionId = activeDirectSession?.sessionId,
            directVolumeId = activeDirectSession?.volumeId ?: state.pluginSnapshot.volumeId?.takeIf { it.isNotBlank() },
            autoDirPath = null,
            treeUriString = null
        )
    } else {
        CardWriteAnchor(
            isUsbDirectActive = false,
            directSessionId = null,
            directVolumeId = null,
            autoDirPath = state.autoDir?.absolutePath,
            treeUriString = state.treeUri?.toString()
        )
    }
}

internal fun isCardWriteAnchorStillValid(
    anchor: CardWriteAnchor,
    currentState: CardPickUiState,
    currentDirectSession: UsbDirectSession? = UsbDirectDriveManager.getActiveSession()
): Boolean {
    return isCardWriteAnchorStillValid(
        anchor = anchor,
        currentState = currentState,
        currentDirectSessionId = currentDirectSession?.sessionId,
        currentDirectVolumeId = currentDirectSession?.volumeId
    )
}

internal fun isCardWriteAnchorStillValid(
    anchor: CardWriteAnchor,
    currentState: CardPickUiState,
    currentDirectSessionId: Long?,
    currentDirectVolumeId: String?,
    currentTreeUriString: String? = currentState.treeUri?.toString()
): Boolean {
    if (anchor.isUsbDirectActive != currentState.isUsbDirectActive) return false
    return if (anchor.isUsbDirectActive) {
        val currentSessionId = currentDirectSessionId ?: return false
        anchor.directSessionId != null &&
            anchor.directSessionId == currentSessionId &&
            (anchor.directVolumeId.isNullOrBlank() || anchor.directVolumeId == currentDirectVolumeId)
    } else {
        anchor.autoDirPath == currentState.autoDir?.absolutePath &&
            anchor.treeUriString == currentTreeUriString &&
            (anchor.autoDirPath != null || anchor.treeUriString != null)
    }
}
