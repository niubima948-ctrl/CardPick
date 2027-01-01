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
import com.cardpick.app.data.A7cFirmwareChannel
import com.cardpick.app.data.A7cFirmwareDetectionResult
import com.cardpick.app.data.A7cFirmwareDetectionStatus
import com.cardpick.app.data.A7cFirmwareDetector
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
import com.cardpick.app.data.A7cExperimentalModNotice
import com.cardpick.app.data.A7cExperimentalModSpec
import com.cardpick.app.data.A7cPluginUpdater
import com.cardpick.app.data.A7cReleaseWriteGate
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
import com.cardpick.app.data.FatFsNativeBridge
import com.cardpick.app.data.PhotoMetadata
import com.cardpick.app.data.PhotoRepository
import com.cardpick.app.data.PhotoWatermarkRenderer
import com.cardpick.app.data.PortraitQualityScorer
import com.cardpick.app.data.SdCardCopyEngine
import com.cardpick.app.data.SdCardSafeCleanCore
import com.cardpick.app.data.SdCardStorageCleanEngine
import com.cardpick.app.data.SdCopyConflictStrategy
import com.cardpick.app.data.SdCopyOptions
import com.cardpick.app.data.SdCopyResult
import com.cardpick.app.data.SdCopyTargetCheck
import com.cardpick.app.data.SdPhoto
import com.cardpick.app.data.SdSafeCleanProgress
import com.cardpick.app.data.SdSafeCleanResult
import com.cardpick.app.data.SdSafeCleanStage
import com.cardpick.app.data.SdStorageScanResult
import com.cardpick.app.data.SystemOtgHealthChecker
import com.cardpick.app.data.UsbAttachAliasController
import com.cardpick.app.data.UsbBotTarget
import com.cardpick.app.data.UsbDirectDriveManager
import com.cardpick.app.data.UsbDirectSession
import com.cardpick.app.data.UsbDirectWriteEngine
import com.cardpick.app.data.UsbDirectWriteMode
import com.cardpick.app.data.UsbMountResult
import com.cardpick.app.data.UsbPermissionPromptCoordinator
import com.cardpick.app.data.UsbProbeMode
import com.cardpick.app.data.UsbPromptDecision
import com.cardpick.app.data.UsbPromptOutcome
import com.cardpick.app.data.UsbPromptTrigger
import com.cardpick.app.data.UsbRawProbe
import com.cardpick.app.data.VolumeKeyAction
import com.cardpick.app.data.WatermarkExportMode
import com.cardpick.app.data.WatermarkStyle
import com.cardpick.app.data.XmpWriteResult
import com.cardpick.app.data.XmpWriteScheduler
import com.cardpick.app.data.groupPhotosByDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.EmptyCoroutineContext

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
    val willBackupCurrentCount: Int,
    val firmwareChannel: A7cFirmwareChannel = A7cFirmwareChannel.FW_200,
    val baseUpgradeReminderText: String = ""
)

data class A7cFirmwareConfirmationRequest(
    val candidateChannel: A7cFirmwareChannel,
    val detectedReleaseHint: String? = null,
    val isManualSelection: Boolean = false,
    val isDetectionChanged: Boolean = false
)

enum class OptionalSafetyActionKind {
    DELETE_MOD,
    ROLLBACK_MODS
}

data class PendingOptionalModSafetyAction(
    val kind: OptionalSafetyActionKind,
    val channel: A7cFirmwareChannel,
    val affectedModNames: List<String>,
    val targetDeleteModName: String? = null,
    val title: String,
    val body: String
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

enum class UsbDirectEmptyStatus {
    WAITING,
    PERMISSION_DENIED,
    PERMISSION_TIMEOUT,
    FAILED
}

data class XmpWriteFailureEvent(
    val failedCount: Int,
    val detail: String
)

sealed interface StorageScanUiState {
    data object Idle : StorageScanUiState
    data object Scanning : StorageScanUiState
    data class Ready(val result: SdStorageScanResult, val anchor: CardWriteAnchor) : StorageScanUiState
    data class Error(val message: String) : StorageScanUiState
}

sealed interface SafeCleanPhase {
    data object Idle : SafeCleanPhase
    data class Running(
        val progress: SdSafeCleanProgress,
        val isCancelling: Boolean = false
    ) : SafeCleanPhase
    data class Finished(
        val result: SdSafeCleanResult,
        val isPluginCard: Boolean
    ) : SafeCleanPhase
}

data class CardPickUiState(
    val hasAllFilesAccess: Boolean = false,
    val isUsbDirectActive: Boolean = false,
    val usbDirectEmptyStatus: UsbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
    val usbDirectFailureReason: String? = null,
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
    val isCopyingToSd: Boolean = false,
    val copyToSdCompleted: Int = 0,
    val copyToSdTotal: Int = 0,
    val sdCopyPreflight: SdCopyTargetCheck = SdCopyTargetCheck.Checking,
    val isWritingXmp: Boolean = false,
    val isPluginWritingCard: Boolean = false,
    val pendingDeletePhotos: List<SdPhoto> = emptyList(),
    val isRunningDiagnostics: Boolean = false,
    val diagProgress: String = "",
    val diagReport: String = "",
    val diagReportKind: DiagReportKind = DiagReportKind.NONE,
    val otgHealthState: OtgHealthUiState = OtgHealthUiState.Idle,
    val lastOtgHealthRecord: OtgHealthRecord? = null,
    val pluginSnapshot: A7cPluginCardSnapshot = A7cPluginCardSnapshot.NoCard,
    val pluginFirmwareDetection: A7cFirmwareDetectionResult? = null,
    val pluginConfirmedChannel: A7cFirmwareChannel? = null,
    val pluginPendingFirmwareConfirm: A7cFirmwareConfirmationRequest? = null,
    val pluginPendingOptionalSafetyAction: PendingOptionalModSafetyAction? = null,
    val pluginUniversalZvcPacks: List<A7cOnlineZvcPack> = emptyList(),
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
    val experimentalModNotices: Map<String, A7cExperimentalModNotice> = emptyMap(),
    val activeExperimentalModNotice: A7cExperimentalModNotice? = null,
    val isLoadingExperimentalNotice: Boolean = false,
    val assetLibraryScan: AssetLibraryScanResult? = null,
    val isLoadingAssetLibrary: Boolean = false,
    val storageScanState: StorageScanUiState = StorageScanUiState.Idle,
    val safeCleanPhase: SafeCleanPhase = SafeCleanPhase.Idle,
    val deleteLockedFilesOnClean: Boolean = false,
    val appUpdateState: AppUpdateUiState = AppUpdateUiState(),
    val message: String? = null
) {
    val hasSource: Boolean get() = isUsbDirectActive || autoDir != null || treeUri != null
    val isCleaningCard: Boolean get() = safeCleanPhase is SafeCleanPhase.Running
    val isBusy: Boolean get() = isImporting || isDeleting || isCopyingToSd || isPluginBusy || isCleaningCard
    val isCardWriting: Boolean get() = isWritingXmp || isDeleting || isCopyingToSd || isPluginWritingCard || isCleaningCard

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
    val lookTimestampZone = lookLogSnapshot?.resolveFilesystemTimestampZone()
        ?: java.time.ZoneId.systemDefault()
    val activeLook = selectedLookFilter
    return allPhotos.filter { photo ->
        when (importFilter) {
            ImportFilter.ALL -> Unit
            ImportFilter.NOT_IMPORTED -> if (photo.imported) return@filter false
            ImportFilter.IMPORTED -> if (!photo.imported) return@filter false
        }
        if (activeLook != null) {
            val matched = A7cLookLogParser.matchByLastModifiedMillis(
                entries = lookEntries,
                lastModifiedMillis = photo.lastModified,
                zoneId = lookTimestampZone
            )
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

    private val _xmpWriteFailureEvents = MutableSharedFlow<XmpWriteFailureEvent>(extraBufferCapacity = 2)
    val xmpWriteFailureEvents: SharedFlow<XmpWriteFailureEvent> = _xmpWriteFailureEvents.asSharedFlow()

    private val fallbackAdvisor = OtgFallbackAdvisor()
    private val usbPromptCoordinator = UsbPermissionPromptCoordinator()

    private var detectJob: Job? = null
    private var usbMountJob: Job? = null
    private var usbDetachJob: Job? = null
    private var otgHealthRecordJob: Job? = null
    private var loadSourceJob: Job? = null
    private var loadGeneration: Long = 0L
    private var sourceWriteGeneration: Long = 0L
    private var fallbackTimeoutJob: Job? = null
    private val autoDetectCoalescer = AutoDetectCoalescer()
    private val usbDeviceProbe = SingleFlightProbe(
        ownerScope = viewModelScope,
        dispatcher = Dispatchers.IO
    ) {
        UsbDirectDriveManager.findConnectedDevice(getApplication())
    }
    private var diagJob: Job? = null
    private var otgHealthJob: Job? = null
    private var pluginRefreshJob: Job? = null
    private var pluginRefreshGeneration: Long = 0L
    private var lookLogJob: Job? = null
    private var activeUsbDeviceKey: String? = null
    private var lastObservedUsbDeviceKey: String? = null
    private var appUpdateCheckJob: Job? = null
    private var appUpdateDownloadJob: Job? = null
    private var copyToSdPreflightJob: Job? = null
    private var copyToSdJob: Job? = null
    private var copyToSdCancelFlag: AtomicBoolean? = null
    private var storageScanJob: Job? = null
    private var storageScanCancelFlag: AtomicBoolean? = null
    private var safeCleanJob: Job? = null
    private var safeCleanCancelFlag: AtomicBoolean? = null
    private var hasAttemptedSilentUpdateCheck: Boolean = false

    private val xmpWriteScheduler = XmpWriteScheduler(
        scope = viewModelScope,
        debounceMs = XmpWriteScheduler.DEFAULT_DEBOUNCE_MS,
        writeBatch = { requests -> executeXmpWriteBatch(requests) },
        onBatchSucceeded = { gen, succeededXmpByKey ->
            if (gen == sourceWriteGeneration) {
                _uiState.update { state ->
                    state.copy(allPhotos = mergeXmpFilesIntoPhotos(state.allPhotos, succeededXmpByKey))
                }
            }
        },
        onBatchFailed = { gen, failure ->
            if (gen != sourceWriteGeneration) return@XmpWriteScheduler
            val detail = failure.firstError
                ?: AppStrings.get(R.string.snack_check_write_protect, "请检查写保护")
            if (!failure.isFinalDrop) {
                _xmpWriteFailureEvents.tryEmit(
                    XmpWriteFailureEvent(
                        failedCount = failure.failedKeys.size,
                        detail = detail
                    )
                )
            } else {
                showMessage(
                    AppStrings.get(
                        R.string.snack_xmp_local_write_failed,
                        "评价已保存在本地，写入 SD 卡 .xmp 失败：$detail",
                        detail
                    )
                )
            }
        }
    )

    init {
        AppStrings.init(application.applicationContext)
        // Idempotent startup alignment: only calls setComponentEnabledSetting when effective state differs
        UsbAttachAliasController.sync(application.applicationContext, _uiState.value.settings.enableUsbDirectDrive)
        refreshLastOtgHealthRecord()
        viewModelScope.launch {
            xmpWriteScheduler.isWriting.collect { writing ->
                _uiState.update { cur -> if (cur.isWritingXmp == writing) cur else cur.copy(isWritingXmp = writing) }
            }
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { repo.clearLegacyPendingCardSync() }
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
        checkAutoDetect(forceReload = true, trigger = UsbPromptTrigger.AUTO_PASSIVE)
    }

    private suspend fun findConnectedUsbTarget(): UsbBotTarget? = usbDeviceProbe.get()

    private suspend fun hasUsbPermission(target: UsbBotTarget): Boolean = withContext(Dispatchers.IO) {
        UsbDirectDriveManager.hasPermission(getApplication(), target)
    }

    private suspend fun currentUsbDeviceKeyOrFallback(): String {
        val dev = findConnectedUsbTarget()
        if (dev != null) {
            lastObservedUsbDeviceKey = dev.deviceKey
            return dev.deviceKey
        }
        return lastObservedUsbDeviceKey ?: "usb_default"
    }

    private suspend fun executeXmpWriteBatch(
        requests: List<com.cardpick.app.data.XmpWriteRequest>
    ): Map<String, XmpWriteResult> {
        val state = _uiState.value
        val photoByKey = state.allPhotos.associateBy { it.key }
        val items = requests.mapNotNull { req ->
            val photo = photoByKey[req.photoKey] ?: return@mapNotNull null
            photo to req.evaluation
        }
        if (items.isEmpty()) return emptyMap()

        return if (state.isUsbDirectActive) {
            val activeSession = UsbDirectDriveManager.getActiveSession()
            if (activeSession != null &&
                UsbDirectWriteEngine.shouldUseDirectWrite(activeSession, UsbDirectWriteMode.ALL_VERIFIED)
            ) {
                repo.writeDirectXmpBatch(items = items, session = activeSession)
            } else {
                val err = AppStrings.get(R.string.usb_err_session_closed, "USB 直连会话已关闭")
                items.associate { (p, _) -> p.key to XmpWriteResult(success = false, error = err) }
            }
        } else {
            repo.writeSystemXmpBatch(items = items)
        }
    }

    private fun advanceSourceWriteGeneration(): Long {
        val next = ++sourceWriteGeneration
        xmpWriteScheduler.setSourceGeneration(next)
        return next
    }

    fun retryFailedXmpWrites() {
        xmpWriteScheduler.retryFailed()
    }

    fun discardFailedXmpRetries() {
        xmpWriteScheduler.discardFailedRetries()
    }

    fun retryUsbDirectConnection() {
        if (!_uiState.value.settings.enableUsbDirectDrive) return
        mountAndLoadUsbDirect(requestPermission = true, trigger = UsbPromptTrigger.USER_EXPLICIT)
    }

    fun switchToSystemMount() {
        val current = _uiState.value.settings
        if (current.enableUsbDirectDrive) {
            updateSettings(current.copy(enableUsbDirectDrive = false))
        }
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
        xmpWriteScheduler.flushNow(nonCancellable = true)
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
    }

    override fun onCleared() {
        super.onCleared()
        xmpWriteScheduler.flushNow(nonCancellable = true)
        PortraitQualityScorer.release()
        if (UsbDirectDriveManager.getActiveSession() != null) {
            Dispatchers.IO.dispatch(
                EmptyCoroutineContext,
                Runnable {
                    runBlocking { UsbDirectDriveManager.releaseSessionSafely("viewmodel-cleared") }
                }
            )
        }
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
        if (oldSettings.enableBurstAutoScoring && !newSettings.enableBurstAutoScoring) {
            PortraitQualityScorer.release()
        }
        if (oldUsbDirect != newSettings.enableUsbDirectDrive) {
            UsbAttachAliasController.sync(getApplication(), newSettings.enableUsbDirectDrive)
            if (!newSettings.enableUsbDirectDrive) {
                usbMountJob?.cancel()
                loadSourceJob?.cancel()
                loadGeneration++
                activeUsbDeviceKey = null
                detectJob?.cancel()
                detectJob = viewModelScope.launch {
                    xmpWriteScheduler.flushAndAwait()
                    advanceSourceWriteGeneration()
                    if (shouldAbortSystemDetectLoop(_uiState.value.settings.enableUsbDirectDrive, false)) {
                        return@launch
                    }
                    UsbDirectDriveManager.releaseSessionSafely("user-disabled")
                    val prev = _uiState.getAndUpdate {
                        resetDirectDriveState(
                            state = it,
                            clearOnlyIfDirect = false,
                            clearPendingDelete = false,
                            nextMessage = AppStrings.get(R.string.snack_switched_system_mount, "已切换为系统挂载模式，正在等待系统挂载…")
                        )
                    }
                    if (prev.isUsbDirectActive) {
                        lookLogJob?.cancel()
                        A7cLookLogStore.invalidate()
                    }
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
                detectJob?.cancel()
                fallbackTimeoutJob?.cancel()
                loadSourceJob?.cancel()
                loadGeneration++
                detectJob = viewModelScope.launch {
                    xmpWriteScheduler.flushAndAwait()
                    advanceSourceWriteGeneration()
                    lookLogJob?.cancel()
                    A7cLookLogStore.invalidate()
                    _uiState.update { cur ->
                        cur.copy(
                            isUsbDirectActive = false,
                            usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                            usbDirectFailureReason = null,
                            autoDir = null,
                            treeUri = null,
                            folderName = "",
                            hasSonyAvfInfo = false,
                            allPhotos = emptyList(),
                            selectedKeys = emptySet(),
                            lookLogSnapshot = null,
                            selectedLookFilter = null,
                            previewPhotoKey = null,
                            compareMode = CompareModeState.Inactive,
                            pluginPendingUpdatePlan = null,
                            pluginSnapshot = A7cPluginCardSnapshot.NoCard,
                            isScanning = false
                        )
                    }
                    runAutoDetectPass(forceReload = true, trigger = UsbPromptTrigger.USER_EXPLICIT)
                }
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
        val syncToXmp = _uiState.value.settings.syncRatingToXmp

        // Optimistic instant UI update + immediate local cache backup
        _uiState.update { state ->
            state.copy(
                allPhotos = state.allPhotos.map { p ->
                    if (p.key == photo.key) p.copy(rating = eval.rating, flag = eval.flag) else p
                }
            )
        }
        repo.saveLocalEvaluationImmediate(photo.key, eval)

        if (syncToXmp) {
            xmpWriteScheduler.enqueue(photo.key, eval, sourceWriteGeneration)
        }
    }

    fun checkAutoDetect(
        forceReload: Boolean = false,
        trigger: UsbPromptTrigger = UsbPromptTrigger.AUTO_PASSIVE
    ) {
        val granted = repo.hasAllFilesAccess()
        _uiState.update { it.copy(hasAllFilesAccess = granted) }

        val state = _uiState.value
        if (state.isRunningDiagnostics || state.otgHealthState is OtgHealthUiState.Running || state.isPluginBusy) return
        if (shouldSkipAutoDetectForActiveUsbMount(
                enableUsbDirectDrive = state.settings.enableUsbDirectDrive,
                isUsbMountActive = usbMountJob?.isActive == true
            )
        ) {
            return
        }

        val runToken = autoDetectCoalescer.tryBegin(
            forceReload = forceReload,
            isCurrentJobActive = detectJob?.isActive == true
        ) ?: return

        detectJob?.cancel()
        detectJob = viewModelScope.launch {
            var currentForceReload = forceReload
            var currentTrigger = trigger
            try {
                while (true) {
                    runAutoDetectPass(forceReload = currentForceReload, trigger = currentTrigger)
                    val nextForceReload = autoDetectCoalescer.pollNextPass(runToken) ?: break
                    currentForceReload = nextForceReload
                    currentTrigger = UsbPromptTrigger.AUTO_PASSIVE
                }
            } finally {
                autoDetectCoalescer.finish(runToken)
            }
        }
    }

    private suspend fun runAutoDetectPass(
        forceReload: Boolean,
        trigger: UsbPromptTrigger = UsbPromptTrigger.AUTO_PASSIVE
    ) {
        val granted = repo.hasAllFilesAccess()
        _uiState.update { it.copy(hasAllFilesAccess = granted) }

        val state = _uiState.value
        if (state.isRunningDiagnostics || state.otgHealthState is OtgHealthUiState.Running || state.isPluginBusy) return
        if (shouldSkipAutoDetectForActiveUsbMount(
                enableUsbDirectDrive = state.settings.enableUsbDirectDrive,
                isUsbMountActive = usbMountJob?.isActive == true
            )
        ) {
            return
        }

        // Strict dual-mode: USB Direct mode NEVER falls back to System Mount
        if (state.settings.enableUsbDirectDrive) {
            val usbTarget = findConnectedUsbTarget()
            val latestState = _uiState.value
            if (latestState.isRunningDiagnostics ||
                latestState.otgHealthState is OtgHealthUiState.Running ||
                latestState.isPluginBusy ||
                !latestState.settings.enableUsbDirectDrive
            ) {
                return
            }
            if (usbTarget != null) {
                usbPromptCoordinator.onActiveDeviceObserved(usbTarget.deviceKey)
                val active = UsbDirectDriveManager.getActiveSession()
                if (active != null && active.target.deviceKey == usbTarget.deviceKey && latestState.isUsbDirectActive) {
                    if (forceReload || (latestState.allPhotos.isEmpty() && !latestState.isScanning && loadSourceJob?.isActive != true)) {
                        loadUsbDirectSession(active)
                    }
                    return
                }
                mountAndLoadUsbDirect(requestPermission = true, trigger = trigger)
            } else {
                usbPromptCoordinator.onDeviceDetached(null)
                if (latestState.isUsbDirectActive) {
                    xmpWriteScheduler.cancelAndClear()
                    advanceSourceWriteGeneration()
                    loadSourceJob?.cancel()
                    loadGeneration++
                    lookLogJob?.cancel()
                    A7cLookLogStore.invalidate()
                    withContext(Dispatchers.IO) {
                        UsbDirectDriveManager.releaseSession("device-absent")
                    }
                    activeUsbDeviceKey = null
                    _uiState.update { resetDirectDriveState(state = it) }
                } else if (latestState.usbDirectEmptyStatus != UsbDirectEmptyStatus.WAITING) {
                    _uiState.update {
                        it.copy(
                            usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                            usbDirectFailureReason = null
                        )
                    }
                }
            }
            return
        }

        // System Mount mode: OS file:// removable storage or persisted SAF tree URI
        val grantedNow = repo.hasAllFilesAccess()
        if (grantedNow != granted) {
            _uiState.update { it.copy(hasAllFilesAccess = grantedNow) }
        }
        if (grantedNow) {
            val card = withContext(Dispatchers.IO) { repo.detectRemovableCard() }
            if (shouldAbortSystemDetectLoop(
                    enableUsbDirectDrive = _uiState.value.settings.enableUsbDirectDrive,
                    isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                )
            ) {
                return
            }
            if (card != null) {
                val currentDir = _uiState.value.autoDir
                if (forceReload ||
                    currentDir?.absolutePath != card.scanDir.absolutePath ||
                    (_uiState.value.allPhotos.isEmpty() && !_uiState.value.isScanning && loadSourceJob?.isActive != true)
                ) {
                    loadAutoDirectory(card.scanDir, card.label)
                }
                return
            } else {
                if (_uiState.value.autoDir != null) {
                    xmpWriteScheduler.flushAndAwait()
                    advanceSourceWriteGeneration()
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
                if (_uiState.value.treeUri == null && _uiState.value.autoDir == null && !_uiState.value.isUsbDirectActive) {
                    val lastUri = withContext(Dispatchers.IO) { repo.getLastTreeUri() }
                    if (lastUri != null && forceReload) {
                        loadTreeDirectory(lastUri)
                    }
                }
            }
            return
        }

        if (_uiState.value.treeUri == null && _uiState.value.autoDir == null && !_uiState.value.isUsbDirectActive) {
            val lastUri = withContext(Dispatchers.IO) { repo.getLastTreeUri() }
            if (lastUri != null && forceReload) {
                loadTreeDirectory(lastUri)
            }
        }
    }

    private fun mountAndLoadUsbDirect(
        requestPermission: Boolean,
        trigger: UsbPromptTrigger = UsbPromptTrigger.AUTO_PASSIVE
    ) {
        if (usbMountJob?.isActive == true) return
        detectJob?.cancel()
        fallbackTimeoutJob?.cancel()
        loadSourceJob?.cancel()
        loadGeneration++
        usbMountJob = viewModelScope.launch {
            val usbTarget = findConnectedUsbTarget()
            if (usbTarget == null) {
                usbPromptCoordinator.onDeviceDetached(null)
                val prev = _uiState.getAndUpdate {
                    val hasStaleDirect = it.isUsbDirectActive ||
                        it.allPhotos.any { p -> UsbDirectDriveManager.isDirectUri(p.uri) }
                    if (hasStaleDirect) {
                        resetDirectDriveState(state = it, clearOnlyIfDirect = false)
                    } else {
                        it.copy(
                            isScanning = false,
                            isUsbDirectActive = false,
                            usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                            usbDirectFailureReason = null
                        )
                    }
                }
                if (prev.isUsbDirectActive || prev.allPhotos.any { UsbDirectDriveManager.isDirectUri(it.uri) }) {
                    lookLogJob?.cancel()
                    A7cLookLogStore.invalidate()
                }
                return@launch
            }

            usbPromptCoordinator.onActiveDeviceObserved(usbTarget.deviceKey)
            val decision = usbPromptCoordinator.tryBeginPrompt(usbTarget.deviceKey, trigger)
            if (decision != UsbPromptDecision.ALLOW) {
                OtgDiagnostics.log(
                    "USB-PERM",
                    "跳过重复触发: decision=$decision trigger=$trigger dev=${usbTarget.deviceKey}"
                )
                return@launch
            }

            var promptFinished = false
            var handedOffToLoad = false
            _uiState.update {
                it.copy(
                    isScanning = true,
                    usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                    usbDirectFailureReason = null,
                    folderName = if (it.folderName.isBlank()) AppStrings.get(R.string.status_connecting_usb_direct, "连接 USB 直连…") else it.folderName
                )
            }
            try {
                when (val res = UsbDirectDriveManager.mountOrReuse(getApplication(), requestPermissionIfNeeded = requestPermission)) {
                    is UsbMountResult.Mounted -> {
                        usbPromptCoordinator.onPromptFinished(res.session.target.deviceKey, UsbPromptOutcome.GRANTED)
                        promptFinished = true
                        activeUsbDeviceKey = res.session.target.deviceKey
                        handedOffToLoad = true
                        loadUsbDirectSession(res.session)
                    }
                    is UsbMountResult.PermissionDenied -> {
                        usbPromptCoordinator.onPromptFinished(
                            res.target.deviceKey,
                            if (res.timedOut) UsbPromptOutcome.TIMED_OUT else UsbPromptOutcome.DENIED
                        )
                        promptFinished = true
                        val deniedMsg = if (res.timedOut) {
                            AppStrings.get(R.string.snack_usb_timeout, "USB 授权超时，请重试授权或切回系统挂载")
                        } else {
                            AppStrings.get(R.string.snack_usb_denied, "未授予 USB 权限，可重试授权或切回系统挂载")
                        }
                        val nextEmptyStatus = if (res.timedOut) {
                            UsbDirectEmptyStatus.PERMISSION_TIMEOUT
                        } else {
                            UsbDirectEmptyStatus.PERMISSION_DENIED
                        }
                        val prev = _uiState.getAndUpdate {
                            val hasStaleDirect = it.isUsbDirectActive ||
                                it.allPhotos.any { p -> UsbDirectDriveManager.isDirectUri(p.uri) }
                            if (hasStaleDirect) {
                                resetDirectDriveState(
                                    state = it,
                                    clearOnlyIfDirect = false,
                                    nextMessage = deniedMsg
                                ).copy(
                                    isScanning = false,
                                    usbDirectEmptyStatus = nextEmptyStatus,
                                    usbDirectFailureReason = null
                                )
                            } else {
                                it.copy(
                                    isScanning = false,
                                    isUsbDirectActive = false,
                                    usbDirectEmptyStatus = nextEmptyStatus,
                                    usbDirectFailureReason = null,
                                    message = deniedMsg
                                )
                            }
                        }
                        if (prev.isUsbDirectActive || prev.allPhotos.any { UsbDirectDriveManager.isDirectUri(it.uri) }) {
                            lookLogJob?.cancel()
                            A7cLookLogStore.invalidate()
                        }
                    }
                    is UsbMountResult.Failed -> {
                        usbPromptCoordinator.onPromptFinished(usbTarget.deviceKey, UsbPromptOutcome.FAILED)
                        promptFinished = true
                        val failMsg = AppStrings.get(R.string.snack_usb_direct_failed, "USB 直连失败：${res.reason}", res.reason)
                        val prev = _uiState.getAndUpdate {
                            val hasStaleDirect = it.isUsbDirectActive ||
                                it.allPhotos.any { p -> UsbDirectDriveManager.isDirectUri(p.uri) }
                            if (hasStaleDirect) {
                                resetDirectDriveState(
                                    state = it,
                                    clearOnlyIfDirect = false,
                                    nextMessage = failMsg
                                ).copy(
                                    isScanning = false,
                                    usbDirectEmptyStatus = UsbDirectEmptyStatus.FAILED,
                                    usbDirectFailureReason = res.reason
                                )
                            } else {
                                it.copy(
                                    isScanning = false,
                                    isUsbDirectActive = false,
                                    usbDirectEmptyStatus = UsbDirectEmptyStatus.FAILED,
                                    usbDirectFailureReason = res.reason,
                                    message = failMsg
                                )
                            }
                        }
                        if (prev.isUsbDirectActive || prev.allPhotos.any { UsbDirectDriveManager.isDirectUri(it.uri) }) {
                            lookLogJob?.cancel()
                            A7cLookLogStore.invalidate()
                        }
                    }
                    UsbMountResult.NoDevice -> {
                        usbPromptCoordinator.onDeviceDetached(null)
                        promptFinished = true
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
                                it.copy(
                                    isScanning = false,
                                    isUsbDirectActive = false,
                                    usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                                    usbDirectFailureReason = null
                                )
                            }
                        }
                        if (prev.isUsbDirectActive || prev.allPhotos.any { UsbDirectDriveManager.isDirectUri(it.uri) }) {
                            lookLogJob?.cancel()
                            A7cLookLogStore.invalidate()
                        }
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                if (!promptFinished) {
                    usbPromptCoordinator.onPromptCancelled(usbTarget.deviceKey)
                    promptFinished = true
                }
                throw ce
            } finally {
                if (!promptFinished) {
                    usbPromptCoordinator.onPromptCancelled(usbTarget.deviceKey)
                }
                if (!handedOffToLoad) {
                    _uiState.update { cur -> if (cur.isScanning) cur.copy(isScanning = false) else cur }
                }
            }
        }
    }

    private fun loadUsbDirectSession(session: UsbDirectSession) {
        loadSourceJob?.cancel()
        val myGen = ++loadGeneration
        advanceSourceWriteGeneration()
        lookLogJob?.cancel()
        A7cLookLogStore.invalidate()
        loadSourceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isUsbDirectActive = true,
                    usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                    usbDirectFailureReason = null,
                    autoDir = null,
                    treeUri = null,
                    folderName = session.displayLabel,
                    isScanning = true,
                    allPhotos = if (it.isUsbDirectActive) it.allPhotos else emptyList(),
                    selectedKeys = emptySet(),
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
                val hasAvfInfo = session.nodesByRelPath.keys.any {
                    it.equals("AVF_INFO", ignoreCase = true) || it.startsWith("AVF_INFO/", ignoreCase = true)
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
                refreshLookLogSilently()
                refreshPluginCard()
            } finally {
                if (loadGeneration == myGen) {
                    _uiState.update { cur -> if (cur.isScanning) cur.copy(isScanning = false) else cur }
                }
            }
        }
    }

    fun onUsbAttached(fromIntent: Boolean = false) {
        OtgDiagnostics.log("USB", if (fromIntent) "收到 USB 接入 Intent" else "收到 USB 设备接入广播")
        usbDetachJob?.cancel()
        fallbackTimeoutJob?.cancel()
        detectJob?.cancel()

        detectJob = viewModelScope.launch {
            val attachedTarget = findConnectedUsbTarget()
            updateLastOtgHealthRecordForTarget(attachedTarget)
            val devKey = attachedTarget?.deviceKey ?: lastObservedUsbDeviceKey ?: "usb_default"
            lastObservedUsbDeviceKey = devKey

            if (_uiState.value.settings.enableUsbDirectDrive) {
                usbPromptCoordinator.onActiveDeviceObserved(attachedTarget?.deviceKey)
                delay(if (fromIntent) 150L else 350L)
                if (_uiState.value.settings.enableUsbDirectDrive && findConnectedUsbTarget() != null) {
                    mountAndLoadUsbDirect(requestPermission = true, trigger = UsbPromptTrigger.AUTO_PASSIVE)
                }
                return@launch
            }

            fallbackAdvisor.onUsbAttached(devKey)
            val volErr = withContext(Dispatchers.IO) {
                SystemOtgHealthChecker.getRemovableVolumeErrorState(getApplication())
            }
            if (volErr != null) {
                fallbackAdvisor.onVolumeUnmountable(
                    deviceKey = devKey,
                    hasAllFilesAccess = repo.hasAllFilesAccess(),
                    isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive(),
                    isDirectDriveEnabled = false
                )?.let { emitFallbackRecommendation(it) }
            } else {
                fallbackTimeoutJob?.cancel()
                fallbackTimeoutJob = viewModelScope.launch {
                    delay(OtgFallbackAdvisor.MOUNT_TIMEOUT_MS + 100L)
                    if (_uiState.value.settings.enableUsbDirectDrive) return@launch
                    if (findConnectedUsbTarget() == null) return@launch
                    val errState = withContext(Dispatchers.IO) {
                        SystemOtgHealthChecker.getRemovableVolumeErrorState(getApplication())
                    }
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

            delay(350L)
            for (waitMs in listOf(400L, 1000L, 1600L)) {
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
                    fallbackAdvisor.onVolumeMounted(devKey)
                    fallbackTimeoutJob?.cancel()
                    loadAutoDirectory(card.scanDir, card.label)
                    return@launch
                }
            }
            runAutoDetectPass(forceReload = false, trigger = UsbPromptTrigger.AUTO_PASSIVE)
        }
    }

    fun onMediaMounted() {
        // Strict dual-mode: ignore system media broadcasts while in USB Direct mode
        if (_uiState.value.settings.enableUsbDirectDrive || UsbDirectDriveManager.isClaimingOrActive()) return
        OtgDiagnostics.log("USB", "收到系统存储卷挂载广播")
        fallbackTimeoutJob?.cancel()
        detectJob?.cancel()
        detectJob = viewModelScope.launch {
            val devKey = currentUsbDeviceKeyOrFallback()
            fallbackAdvisor.onVolumeMounted(devKey)
            delay(300L)
            if (shouldAbortSystemDetectLoop(
                    enableUsbDirectDrive = _uiState.value.settings.enableUsbDirectDrive,
                    isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                )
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
        val prevKey = activeUsbDeviceKey ?: lastObservedUsbDeviceKey
        usbDetachJob?.cancel()
        usbDetachJob = viewModelScope.launch {
            val stillConnected = findConnectedUsbTarget()
            if (stillConnected == null) {
                fallbackAdvisor.onUsbDetached(null)
                usbPromptCoordinator.onDeviceDetached(null)
                lastObservedUsbDeviceKey = null
            } else if (prevKey != null && stillConnected.deviceKey != prevKey) {
                fallbackAdvisor.onUsbDetached(prevKey)
                usbPromptCoordinator.onDeviceDetached(prevKey)
                lastObservedUsbDeviceKey = stillConnected.deviceKey
            }
            updateLastOtgHealthRecordForTarget(stillConnected)
            if (forceResetDirectSession || stillConnected == null || stillConnected.deviceKey != activeUsbDeviceKey) {
                xmpWriteScheduler.cancelAndClear()
                advanceSourceWriteGeneration()
                lookLogJob?.cancel()
                A7cLookLogStore.invalidate()
                withContext(Dispatchers.IO) {
                    UsbDirectDriveManager.releaseSession("usb-detached")
                }
                activeUsbDeviceKey = null
                if (_uiState.value.isUsbDirectActive || forceResetDirectSession) {
                    _uiState.update { resetDirectDriveState(state = it, clearOnlyIfDirect = false) }
                } else if (stillConnected == null && _uiState.value.settings.enableUsbDirectDrive) {
                    _uiState.update {
                        it.copy(
                            usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                            usbDirectFailureReason = null
                        )
                    }
                }
            }
            checkAutoDetect(forceReload = false, trigger = UsbPromptTrigger.AUTO_PASSIVE)
        }
    }

    fun onSystemMediaRemoved(isEject: Boolean = false) {
        // Strict dual-mode: ignore system media broadcasts while in USB Direct mode or internal transition
        if (_uiState.value.settings.enableUsbDirectDrive || UsbDirectDriveManager.isClaimingOrActive()) return
        OtgDiagnostics.log("USB", "收到系统存储卷移除广播 (eject=$isEject)")
        detectJob?.cancel()
        viewModelScope.launch {
            val devKey = currentUsbDeviceKeyOrFallback()
            if (isEject) {
                fallbackAdvisor.onVolumeEjected(devKey)
            } else {
                // Brief grace wait so a physical unplug's USB_DEVICE_DETACHED broadcast arrives first
                delay(450L)
                if (_uiState.value.settings.enableUsbDirectDrive) return@launch
                if (UsbDirectDriveManager.isClaimingOrActive()) return@launch
                val usbStillOnline = findConnectedUsbTarget() != null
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
        checkAutoDetect(forceReload = false, trigger = UsbPromptTrigger.AUTO_PASSIVE)
    }

    fun onDirectorySelected(uri: Uri) {
        repo.saveLastTreeUri(uri)
        viewModelScope.launch {
            xmpWriteScheduler.flushAndAwait()
            if (_uiState.value.settings.enableUsbDirectDrive) {
                val updated = _uiState.value.settings.copy(enableUsbDirectDrive = false)
                settingsStore.save(updated)
                _uiState.update {
                    it.copy(
                        settings = updated,
                        usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                        usbDirectFailureReason = null
                    )
                }
                UsbAttachAliasController.sync(getApplication(), false)
            }
            activeUsbDeviceKey = null
            UsbDirectDriveManager.releaseSessionSafely("manual-saf-pick")
            loadTreeDirectory(uri)
        }
    }

    fun refresh() {
        val state = _uiState.value
        if (state.settings.enableUsbDirectDrive) {
            detectJob?.cancel()
            mountAndLoadUsbDirect(requestPermission = true, trigger = UsbPromptTrigger.USER_EXPLICIT)
            return
        }
        val granted = repo.hasAllFilesAccess()
        detectJob?.cancel()
        detectJob = viewModelScope.launch {
            if (granted) {
                val card = withContext(Dispatchers.IO) { repo.detectRemovableCard() }
                if (shouldAbortSystemDetectLoop(
                        enableUsbDirectDrive = _uiState.value.settings.enableUsbDirectDrive,
                        isClaimingOrActive = UsbDirectDriveManager.isClaimingOrActive()
                    )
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
                    runAutoDetectPass(forceReload = true, trigger = UsbPromptTrigger.USER_EXPLICIT)
                }
                return@launch
            }
            val uri = _uiState.value.treeUri
            if (uri != null) {
                loadTreeDirectory(uri)
            } else {
                runAutoDetectPass(forceReload = true, trigger = UsbPromptTrigger.USER_EXPLICIT)
            }
        }
    }

    private fun loadAutoDirectory(scanDir: File, label: String) {
        loadSourceJob?.cancel()
        val myGen = ++loadGeneration
        lookLogJob?.cancel()
        A7cLookLogStore.invalidate()
        loadSourceJob = viewModelScope.launch {
            xmpWriteScheduler.flushAndAwait()
            advanceSourceWriteGeneration()
            if (loadGeneration != myGen) return@launch
            _uiState.update {
                it.copy(
                    isUsbDirectActive = false,
                    usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                    usbDirectFailureReason = null,
                    hasSonyAvfInfo = false,
                    autoDir = scanDir,
                    treeUri = null,
                    folderName = label,
                    isScanning = true,
                    allPhotos = if (it.isUsbDirectActive) emptyList() else it.allPhotos,
                    selectedKeys = emptySet(),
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
        loadSourceJob = viewModelScope.launch {
            xmpWriteScheduler.flushAndAwait()
            advanceSourceWriteGeneration()
            val resolvedFolderName = withContext(Dispatchers.IO) { repo.getFolderDisplayName(uri) }
            if (loadGeneration != myGen) return@launch
            _uiState.update {
                it.copy(
                    isUsbDirectActive = false,
                    usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
                    usbDirectFailureReason = null,
                    hasSonyAvfInfo = false,
                    autoDir = null,
                    treeUri = uri,
                    folderName = resolvedFolderName,
                    isScanning = true,
                    selectedKeys = emptySet(),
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
        val snapshot = _uiState.value.lookLogSnapshot ?: return null
        val entries = snapshot.entries
        if (entries.isEmpty()) return null
        val exifDt = metadata?.dateTimeOriginal
        if (!exifDt.isNullOrBlank()) {
            return A7cLookLogParser.matchByExifDateTime(entries, exifDt)
        }
        return A7cLookLogParser.matchByLastModifiedMillis(
            entries = entries,
            lastModifiedMillis = photo.lastModified,
            zoneId = snapshot.resolveFilesystemTimestampZone()
        )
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
        xmpWriteScheduler.flushNow(nonCancellable = true)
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
        xmpWriteScheduler.flushNow(nonCancellable = true)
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

    fun prepareCopyToSdPreflight() {
        copyToSdPreflightJob?.cancel()
        val state = _uiState.value
        _uiState.update { it.copy(sdCopyPreflight = SdCopyTargetCheck.Checking) }
        copyToSdPreflightJob = viewModelScope.launch {
            val check = SdCardCopyEngine.inspectTarget(
                context = getApplication<Application>(),
                isUsbDirectActive = state.isUsbDirectActive,
                enableUsbDirectDrive = state.settings.enableUsbDirectDrive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName
            )
            _uiState.update { it.copy(sdCopyPreflight = check) }
        }
    }

    fun startCopySelectedToSd(options: SdCopyOptions) {
        val state = _uiState.value
        if (state.isBusy) return
        val targets = state.allPhotos.filter { it.key in state.selectedKeys }
        if (targets.isEmpty()) return

        // Fixed safe strategy: identical name+size auto-skip, name conflict auto-number (paired stem)
        val enforcedOptions = options.copy(conflictStrategy = SdCopyConflictStrategy.AUTO_NUMBER)
        val summary = SdCardCopyEngine.summarizeSelection(targets, enforcedOptions)
        val estimatedFiles = summary.plannedFileCount.coerceAtLeast(targets.size)

        val cancelFlag = AtomicBoolean(false)
        copyToSdCancelFlag = cancelFlag
        copyToSdJob?.cancel()
        copyToSdJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCopyingToSd = true,
                    copyToSdCompleted = 0,
                    copyToSdTotal = estimatedFiles
                )
            }

            var finalResult = SdCopyResult()
            try {
                // For USB Direct, validate active session without a redundant pre-write f_getfree
                // mount; the write transaction itself enforces the authoritative free-space and
                // write-protect checks.
                val liveTarget: SdCopyTargetCheck = if (state.isUsbDirectActive || state.settings.enableUsbDirectDrive) {
                    val session = UsbDirectDriveManager.getActiveSession()
                    when {
                        session == null || session.blockDevice.isClosed -> SdCopyTargetCheck.BlockedNoCard
                        session.blockDevice.is32BitLbaSaturated -> SdCopyTargetCheck.BlockedUsbUnavailable(
                            AppStrings.get(R.string.usb_err_over_2tb, "暂不支持超过 2 TB 的存储设备直连写入")
                        )
                        !FatFsNativeBridge.isAvailable() -> SdCopyTargetCheck.BlockedUsbUnavailable(
                            AppStrings.get(R.string.usb_err_engine_missing, "直连写入引擎未加载")
                        )
                        else -> SdCopyTargetCheck.ReadyUsbDirect(
                            sessionId = session.sessionId,
                            availableBytes = (state.sdCopyPreflight as? SdCopyTargetCheck.ReadyUsbDirect)?.availableBytes
                        )
                    }
                } else {
                    SdCardCopyEngine.inspectTarget(
                        context = getApplication<Application>(),
                        isUsbDirectActive = state.isUsbDirectActive,
                        enableUsbDirectDrive = state.settings.enableUsbDirectDrive,
                        autoDir = state.autoDir,
                        treeUri = state.treeUri,
                        folderName = state.folderName
                    )
                }
                _uiState.update { it.copy(sdCopyPreflight = liveTarget) }

                val availBytes = when (liveTarget) {
                    is SdCopyTargetCheck.ReadyFile -> liveTarget.availableBytes
                    is SdCopyTargetCheck.ReadySaf -> liveTarget.availableBytes
                    is SdCopyTargetCheck.ReadyUsbDirect -> liveTarget.availableBytes
                    else -> null
                }
                val spaceCheck = SdCardCopyEngine.evaluateFreeSpace(
                    plannedBytes = summary.plannedTotalBytes,
                    availableBytes = availBytes
                )

                finalResult = if (liveTarget !is SdCopyTargetCheck.ReadyFile &&
                    liveTarget !is SdCopyTargetCheck.ReadySaf &&
                    liveTarget !is SdCopyTargetCheck.ReadyUsbDirect
                ) {
                    SdCardCopyEngine.copyPhotosToSd(
                        context = getApplication<Application>(),
                        target = liveTarget,
                        photos = targets,
                        options = enforcedOptions,
                        isCancelled = { cancelFlag.get() },
                        onProgress = { _, _ -> }
                    )
                } else if (!spaceCheck.sufficient) {
                    SdCopyResult(
                        failedPhotos = targets.size,
                        failedFiles = estimatedFiles,
                        outOfSpace = true
                    )
                } else {
                    SdCardCopyEngine.copyPhotosToSd(
                        context = getApplication<Application>(),
                        target = liveTarget,
                        photos = targets,
                        options = enforcedOptions,
                        isCancelled = { cancelFlag.get() }
                    ) { done, total ->
                        _uiState.update {
                            it.copy(
                                copyToSdCompleted = done,
                                copyToSdTotal = total
                            )
                        }
                    }
                }
            } catch (_: CancellationException) {
                if (!finalResult.cancelled) {
                    finalResult = finalResult.copy(cancelled = true)
                }
            } finally {
                copyToSdCancelFlag = null
                copyToSdJob = null
                val msg = formatSdCopyResultMessage(finalResult)
                val shouldClearSelection = !finalResult.cancelled &&
                    !finalResult.outOfSpace &&
                    finalResult.failedPhotos == 0
                _uiState.update { cur ->
                    cur.copy(
                        isCopyingToSd = false,
                        selectedKeys = if (shouldClearSelection) emptySet() else cur.selectedKeys,
                        message = msg
                    )
                }
            }
        }
    }

    fun cancelCopyToSd() {
        val flag = copyToSdCancelFlag
        if (flag != null) {
            flag.set(true)
        } else {
            copyToSdJob?.cancel()
        }
    }

    private fun formatSdCopyResultMessage(result: SdCopyResult): String {
        if (result.outOfSpace) {
            return if (result.copiedPhotos > 0) {
                AppStrings.get(
                    R.string.sd_copy_snack_out_of_space_partial,
                    "已复制 %1\$d 张，SD 卡可用空间不足已中止",
                    result.copiedPhotos
                )
            } else {
                AppStrings.get(
                    R.string.sd_copy_snack_out_of_space,
                    "SD 卡可用空间不足（需预留 64 MB 安全余量）"
                )
            }
        }
        if (result.cancelled) {
            return when {
                result.copiedPhotos > 0 && result.skippedPhotos > 0 -> AppStrings.get(
                    R.string.sd_copy_snack_cancelled_copied_skipped,
                    "已复制 %1\$d 张，跳过 %2\$d 张，已取消",
                    result.copiedPhotos,
                    result.skippedPhotos
                )
                result.copiedPhotos > 0 -> AppStrings.get(
                    R.string.sd_copy_snack_cancelled_copied,
                    "已复制 %1\$d 张，已取消",
                    result.copiedPhotos
                )
                result.skippedPhotos > 0 -> AppStrings.get(
                    R.string.sd_copy_snack_cancelled_skipped,
                    "跳过 %1\$d 张，已取消",
                    result.skippedPhotos
                )
                else -> AppStrings.get(R.string.sd_copy_snack_cancelled, "已取消复制到卡内收藏夹")
            }
        }
        if (result.copiedPhotos == 0 && result.skippedPhotos == 0 && !result.errorMessage.isNullOrBlank()) {
            return result.errorMessage
        }
        val parts = buildList {
            if (result.copiedPhotos > 0 || (result.skippedPhotos == 0 && result.failedPhotos == 0)) {
                add(
                    AppStrings.get(
                        R.string.sd_copy_snack_part_copied,
                        "已复制 %1\$d 张到 CardPick_Picked",
                        result.copiedPhotos
                    )
                )
            }
            if (result.skippedPhotos > 0) {
                add(
                    AppStrings.get(
                        R.string.sd_copy_snack_part_skipped,
                        "跳过 %1\$d 张",
                        result.skippedPhotos
                    )
                )
            }
            if (result.failedPhotos > 0) {
                add(
                    AppStrings.get(
                        R.string.sd_copy_snack_part_failed,
                        "失败 %1\$d 张",
                        result.failedPhotos
                    )
                )
            }
        }
        val sep = AppStrings.get(R.string.sd_copy_snack_sep, "，")
        return parts.joinToString(sep)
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
            usbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
            usbDirectFailureReason = null,
            isScanning = false,
            hasSonyAvfInfo = if (shouldClear) false else state.hasSonyAvfInfo,
            folderName = if (shouldClear) "" else state.folderName,
            allPhotos = if (shouldClear) emptyList() else state.allPhotos,
            selectedKeys = emptySet(),
            lookLogSnapshot = if (shouldClear) null else state.lookLogSnapshot,
            selectedLookFilter = if (shouldClear) null else state.selectedLookFilter,
            previewPhotoKey = null,
            compareMode = CompareModeState.Inactive,
            pendingDeletePhotos = if (clearPendingDelete) emptyList() else state.pendingDeletePhotos,
            pluginPendingUpdatePlan = if (shouldClear) null else state.pluginPendingUpdatePlan,
            pluginSnapshot = if (shouldClear) A7cPluginCardSnapshot.NoCard else state.pluginSnapshot,
            storageScanState = if (shouldClear) StorageScanUiState.Idle else state.storageScanState,
            deleteLockedFilesOnClean = if (shouldClear) false else state.deleteLockedFilesOnClean,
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
        xmpWriteScheduler.removePending(targetKeys)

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
                    deleteRelatedFiles = deleteRelated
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
                    val updatedState = current.copy(
                        isDeleting = false,
                        allPhotos = remainingAll,
                        selectedKeys = current.selectedKeys - result.deletedKeys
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
        diagJob?.cancel()
        // Release active direct-drive session safely so probe gets exclusive USB access
        val hadDirectSession = _uiState.value.isUsbDirectActive
        diagJob = viewModelScope.launch {
            xmpWriteScheduler.flushAndAwait()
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
                            mountAndLoadUsbDirect(requestPermission = false, trigger = UsbPromptTrigger.USER_EXPLICIT)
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
        otgHealthRecordJob?.cancel()
        otgHealthRecordJob = viewModelScope.launch {
            val target = findConnectedUsbTarget()
            updateLastOtgHealthRecordForTarget(target)
        }
    }

    private fun updateLastOtgHealthRecordForTarget(target: UsbBotTarget?) {
        val vidPid = target?.let {
            String.format(java.util.Locale.US, "0x%04X:0x%04X", it.device.vendorId, it.device.productId)
        }
        val rec = settingsStore.getOtgHealthRecord(vidPid)
        _uiState.update { it.copy(lastOtgHealthRecord = rec) }
    }

    fun runOtgHealthCheck(mode: OtgHealthMode) {
        if (_uiState.value.otgHealthState is OtgHealthUiState.Running || _uiState.value.isRunningDiagnostics) return
        otgHealthJob?.cancel()
        val hadDirectSession = _uiState.value.isUsbDirectActive || UsbDirectDriveManager.getActiveSession() != null
        otgHealthJob = viewModelScope.launch {
            xmpWriteScheduler.flushAndAwait()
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
                            mountAndLoadUsbDirect(requestPermission = false, trigger = UsbPromptTrigger.USER_EXPLICIT)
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
                val detection = A7cFirmwareDetector.detect(snapshot.modFiles)
                val volLabel = snapshot.volumeLabel
                val volId = snapshot.volumeId
                val savedConfirm = if (volLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.getCardChannelConfirmation(volLabel, volumeId = volId)
                    }
                } else null

                val confirmedChannel: A7cFirmwareChannel?
                val pendingConfirm: A7cFirmwareConfirmationRequest?
                when (detection.status) {
                    A7cFirmwareDetectionStatus.MATCHED_FW_200,
                    A7cFirmwareDetectionStatus.MATCHED_FW_203 -> {
                        val rec = detection.recommendedChannel!!
                        if (savedConfirm != null &&
                            savedConfirm.channel == rec &&
                            savedConfirm.signatureHash == detection.signatureHash
                        ) {
                            confirmedChannel = rec
                            pendingConfirm = null
                        } else {
                            confirmedChannel = null
                            pendingConfirm = A7cFirmwareConfirmationRequest(
                                candidateChannel = rec,
                                detectedReleaseHint = detection.detectedReleaseHint,
                                isManualSelection = false,
                                isDetectionChanged = savedConfirm != null && savedConfirm.channel != rec
                            )
                        }
                    }
                    A7cFirmwareDetectionStatus.MIXED_CONFLICT,
                    A7cFirmwareDetectionStatus.LEGACY_V0X_NEEDS_PC -> {
                        confirmedChannel = null
                        pendingConfirm = null
                    }
                    A7cFirmwareDetectionStatus.UNKNOWN_OR_EMPTY -> {
                        if (savedConfirm != null && savedConfirm.signatureHash == detection.signatureHash) {
                            confirmedChannel = savedConfirm.channel
                            pendingConfirm = null
                        } else {
                            confirmedChannel = null
                            pendingConfirm = null
                        }
                    }
                }

                val activeChannel = confirmedChannel
                val localTag = if (volLabel.isNotBlank() && activeChannel != null) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.getLastInstalledTag(
                            volLabel,
                            volumeId = volId,
                            firmwareChannel = activeChannel
                        )
                    }
                } else null
                val backupMeta = if (volLabel.isNotBlank() && activeChannel != null && !detection.isHardBlocked) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.loadBackupMeta(
                            volLabel,
                            volumeId = volId,
                            firmwareChannel = activeChannel
                        )
                    }
                } else null
                if (pluginRefreshGeneration != myGen) return@launch
                _uiState.update { current ->
                    val matchingRelease = current.remotePluginRelease?.takeIf {
                        activeChannel != null && it.firmwareChannel == activeChannel
                    }
                    val comp = recomputePluginComparison(snapshot, matchingRelease)
                    current.copy(
                        pluginSnapshot = snapshot,
                        pluginFirmwareDetection = detection,
                        pluginConfirmedChannel = confirmedChannel,
                        pluginPendingFirmwareConfirm = pendingConfirm,
                        remotePluginRelease = matchingRelease,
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
            )
        }
    }

    fun requestManualFirmwareChannelSelection(channel: A7cFirmwareChannel) {
        val state = _uiState.value
        val detection = state.pluginFirmwareDetection ?: return
        if (detection.isHardBlocked) return
        _uiState.update {
            it.copy(
                pluginPendingFirmwareConfirm = A7cFirmwareConfirmationRequest(
                    candidateChannel = channel,
                    detectedReleaseHint = detection.detectedReleaseHint,
                    isManualSelection = true,
                    isDetectionChanged = state.pluginConfirmedChannel != null && state.pluginConfirmedChannel != channel
                )
            )
        }
    }

    fun dismissFirmwareChannelConfirm() {
        _uiState.update { it.copy(pluginPendingFirmwareConfirm = null) }
    }

    fun confirmFirmwareChannel(channel: A7cFirmwareChannel) {
        val state = _uiState.value
        val snap = state.pluginSnapshot
        val detection = state.pluginFirmwareDetection
        if (detection?.isHardBlocked == true) {
            _uiState.update { it.copy(pluginPendingFirmwareConfirm = null) }
            return
        }
        viewModelScope.launch {
            val volLabel = snap.volumeLabel
            val volId = snap.volumeId
            val sig = detection?.signatureHash.orEmpty()
            if (volLabel.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    pluginBackupStore.saveCardChannelConfirmation(
                        volumeLabel = volLabel,
                        volumeId = volId,
                        channel = channel,
                        signatureHash = sig
                    )
                }
            }
            val localTag = if (volLabel.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    pluginBackupStore.getLastInstalledTag(volLabel, volumeId = volId, firmwareChannel = channel)
                }
            } else null
            val backupMeta = if (volLabel.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    pluginBackupStore.loadBackupMeta(volLabel, volumeId = volId, firmwareChannel = channel)
                }
            } else null
            _uiState.update { current ->
                val matchingRelease = current.remotePluginRelease?.takeIf { it.firmwareChannel == channel }
                current.copy(
                    pluginConfirmedChannel = channel,
                    pluginPendingFirmwareConfirm = null,
                    remotePluginRelease = matchingRelease,
                    pluginLocalRecordedTag = localTag,
                    pluginBackupMeta = backupMeta,
                    pluginModComparison = recomputePluginComparison(current.pluginSnapshot, matchingRelease),
                    pluginUpdateError = null,
                    message = AppStrings.get(
                        R.string.plugin_fw_confirmed_msg,
                        "已确认当前存储卡固件通道：%1\$s",
                        channel.shortLabel
                    )
                )
            }
        }
    }

    fun deletePluginMod(fileName: String) {
        val state = _uiState.value
        if (state.isBusy) return
        if (A7cPluginProtocol.isExperimentalMod(fileName)) {
            val channel = state.pluginConfirmedChannel
                ?: state.pluginFirmwareDetection?.recommendedChannel
                ?: A7cFirmwareChannel.FW_200
            val (title, body) = A7cPluginUpdateParser.buildOptionalModRemovalWarning(
                affectedModNames = listOf(fileName),
                channel = channel,
                isRollback = false
            )
            _uiState.update {
                it.copy(
                    pluginPendingOptionalSafetyAction = PendingOptionalModSafetyAction(
                        kind = OptionalSafetyActionKind.DELETE_MOD,
                        channel = channel,
                        affectedModNames = listOf(fileName),
                        targetDeleteModName = fileName,
                        title = title,
                        body = body
                    )
                )
            }
            return
        }
        executeDeletePluginMod(fileName)
    }

    private fun executeDeletePluginMod(fileName: String) {
        val state = _uiState.value
        if (state.isBusy) return
        runPluginWriteOperation(AppStrings.get(R.string.plugin_busy_delete_file, "正在删除 $fileName…", fileName)) {
            pluginRepo.deleteModFile(
                fileName = fileName,
                isUsbDirectActive = state.isUsbDirectActive,
                autoDir = state.autoDir,
                treeUri = state.treeUri,
                folderName = state.folderName,
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
            )
        }
    }

    fun dismissPendingOptionalSafetyAction() {
        _uiState.update { it.copy(pluginPendingOptionalSafetyAction = null) }
    }

    fun confirmPendingOptionalSafetyAction() {
        val action = _uiState.value.pluginPendingOptionalSafetyAction ?: return
        _uiState.update { it.copy(pluginPendingOptionalSafetyAction = null) }
        when (action.kind) {
            OptionalSafetyActionKind.DELETE_MOD -> {
                action.targetDeleteModName?.let { executeDeletePluginMod(it) }
            }
            OptionalSafetyActionKind.ROLLBACK_MODS -> {
                executeRollbackA7cModsFromBackup(action.channel)
            }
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
            )
        }
    }

    fun checkA7cPluginUpdate() {
        val state = _uiState.value
        if (state.isCheckingPluginUpdate || state.isPluginBusy) return
        val detection = state.pluginFirmwareDetection
        if (detection?.isHardBlocked == true) {
            showMessage(
                AppStrings.get(
                    R.string.plugin_fw_blocked_toast,
                    "检测到卡内插件存在版本冲突或旧版底座，已暂停在线更新"
                )
            )
            return
        }
        val channel = state.pluginConfirmedChannel
        if (channel == null) {
            val rec = detection?.recommendedChannel
            if (rec != null) {
                _uiState.update {
                    it.copy(
                        pluginPendingFirmwareConfirm = A7cFirmwareConfirmationRequest(
                            candidateChannel = rec,
                            detectedReleaseHint = detection.detectedReleaseHint,
                            isManualSelection = false
                        )
                    )
                }
            } else {
                showMessage(
                    AppStrings.get(
                        R.string.plugin_fw_select_first_toast,
                        "请先核对机身固件并确认当前存储卡固件通道（FW 2.00 / FW 2.03）"
                    )
                )
            }
            return
        }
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
                preferEnglish = !AppStrings.isZh(),
                channel = channel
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

            // Official GitHub checksum verified -> automatically preload & cache core package for instant SHA-256 diff
            val preloaded = if (baseRelease.writeGate == A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED) {
                baseRelease
            } else {
                A7cPluginUpdater.preloadAndVerifySdBootPackage(
                    release = baseRelease,
                    customMirrorPrefix = state.settings.githubMirrorPrefix
                ).getOrElse { baseRelease }
            }

            // Best-effort refresh notice-first optional/experimental mod metadata for this channel
            val expNotices = runCatching {
                A7cPluginUpdater.fetchAllExperimentalModNotices(
                    customMirrorPrefix = state.settings.githubMirrorPrefix,
                    preferEnglish = !AppStrings.isZh(),
                    forceRefresh = false,
                    channel = channel,
                    remoteRelease = preloaded
                )
            }.getOrDefault(emptyMap())

            // On FW 2.03, also best-effort load universal ZVC look packs from upstream waisiwei17 repo
            val universalZvcPacks = if (channel == A7cFirmwareChannel.FW_203) {
                runCatching {
                    A7cPluginUpdater.fetchUpstreamZvcPacks(
                        customMirrorPrefix = state.settings.githubMirrorPrefix
                    ).getOrNull()?.second.orEmpty()
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }

            _uiState.update { current ->
                val comp = recomputePluginComparison(current.pluginSnapshot, preloaded)
                val statusMsg = when {
                    preloaded.writeGate == A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED ->
                        preloaded.writeGateReason.ifBlank {
                            AppStrings.get(
                                R.string.plugin_fw203_gate_blocked_short,
                                "发现 ${preloaded.tagName}，但可能要求电脑升级底座，已暂停写卡",
                                preloaded.tagName
                            )
                        }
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
                    experimentalModNotices = if (expNotices.isNotEmpty()) expNotices else current.experimentalModNotices,
                    pluginUniversalZvcPacks = if (channel == A7cFirmwareChannel.FW_203 && universalZvcPacks.isNotEmpty()) {
                        universalZvcPacks
                    } else if (channel == A7cFirmwareChannel.FW_200) {
                        emptyList()
                    } else {
                        current.pluginUniversalZvcPacks
                    },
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
                val expNotices = runCatching {
                    A7cPluginUpdater.fetchAllExperimentalModNotices(
                        customMirrorPrefix = state.settings.githubMirrorPrefix,
                        preferEnglish = !AppStrings.isZh(),
                        forceRefresh = false,
                        channel = preloaded.firmwareChannel,
                        remoteRelease = preloaded
                    )
                }.getOrDefault(emptyMap())

                val universalZvcPacks = if (preloaded.firmwareChannel == A7cFirmwareChannel.FW_203) {
                    runCatching {
                        A7cPluginUpdater.fetchUpstreamZvcPacks(
                            customMirrorPrefix = state.settings.githubMirrorPrefix,
                            allowMirrorPreload = true
                        ).getOrNull()?.second.orEmpty()
                    }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }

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
                        experimentalModNotices = if (expNotices.isNotEmpty()) expNotices else current.experimentalModNotices,
                        pluginUniversalZvcPacks = if (preloaded.firmwareChannel == A7cFirmwareChannel.FW_203 && universalZvcPacks.isNotEmpty()) {
                            universalZvcPacks
                        } else {
                            current.pluginUniversalZvcPacks
                        },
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
        if (state.pluginFirmwareDetection?.isHardBlocked == true ||
            state.pluginConfirmedChannel != release.firmwareChannel
        ) {
            showMessage(AppStrings.get(R.string.plugin_fw_blocked_toast, "检测到卡内插件存在版本冲突或未确认固件通道，已暂停写入"))
            return
        }
        if (release.writeGate == A7cReleaseWriteGate.BLOCKED_BASE_UPGRADE_REQUIRED) {
            showMessage(release.writeGateReason.ifBlank { "该版本可能要求电脑升级机身底座，已暂停写卡" })
            return
        }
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

        val needsBaseReminder = release.writeGate == A7cReleaseWriteGate.ALLOWED_WITH_BASE_REMINDER
        // FW 2.03 core updates ALWAYS preserve existing official optional mods (SoftSkin/OpenGate) without prompting to delete
        val promptSoftSkinRemoval = release.firmwareChannel != A7cFirmwareChannel.FW_203 &&
            (comp?.optionalSoftSkinOnCard == true)
        if (needsBaseReminder || (comp != null && (comp.obsoleteExtraMods.isNotEmpty() || promptSoftSkinRemoval))) {
            _uiState.update {
                it.copy(
                    pluginPendingUpdatePlan = PendingPluginUpdatePlan(
                        tagName = release.tagName,
                        selectedOptionalModNames = selectedOptionalModNames,
                        modulesToUpdate = comp?.modulesToUpdate?.ifEmpty { comp.targetModNames }.orEmpty(),
                        obsoleteExtraMods = comp?.obsoleteExtraMods.orEmpty(),
                        optionalSoftSkinOnCard = promptSoftSkinRemoval,
                        willBackupCurrentCount = state.pluginSnapshot.modFiles.size,
                        firmwareChannel = release.firmwareChannel,
                        baseUpgradeReminderText = if (needsBaseReminder) release.writeGateReason else ""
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

    fun openExperimentalModNotice(spec: A7cExperimentalModSpec) {
        val state = _uiState.value
        val channel = state.pluginConfirmedChannel
            ?: state.pluginFirmwareDetection?.recommendedChannel
            ?: A7cFirmwareChannel.FW_200
        val preferEnglish = !AppStrings.isZh()
        val cached = state.experimentalModNotices[spec.id]?.takeIf {
            it.preferEnglish == preferEnglish && it.firmwareChannel == channel
        }
        val immediate = cached ?: if (channel == A7cFirmwareChannel.FW_203) {
            val optEntry = state.remotePluginRelease
                ?.takeIf { it.firmwareChannel == A7cFirmwareChannel.FW_203 }
                ?.optionalModEntries
                ?.firstOrNull { it.fileName.equals(spec.fileName, ignoreCase = true) }
            A7cPluginUpdateParser.buildFw203OptionalNotice(
                spec = spec,
                preferEnglish = preferEnglish,
                optionalEntry = optEntry
            )
        } else {
            A7cPluginUpdateParser.buildFallbackExperimentalNotice(spec, preferEnglish)
        }
        _uiState.update {
            it.copy(
                activeExperimentalModNotice = immediate,
                isLoadingExperimentalNotice = !immediate.isFromOnlineReadme
            )
        }
        if (immediate.isFromOnlineReadme) return

        viewModelScope.launch {
            val fetched = A7cPluginUpdater.fetchExperimentalModNotice(
                spec = spec,
                customMirrorPrefix = state.settings.githubMirrorPrefix,
                preferEnglish = preferEnglish,
                forceRefresh = false,
                channel = channel,
                remoteRelease = state.remotePluginRelease
            )
            _uiState.update { current ->
                val updatedMap = current.experimentalModNotices + (spec.id to fetched)
                val updatedActive = if (current.activeExperimentalModNotice?.id == spec.id) {
                    fetched
                } else {
                    current.activeExperimentalModNotice
                }
                current.copy(
                    experimentalModNotices = updatedMap,
                    activeExperimentalModNotice = updatedActive,
                    isLoadingExperimentalNotice = false
                )
            }
        }
    }

    fun dismissExperimentalModNotice() {
        _uiState.update {
            it.copy(
                activeExperimentalModNotice = null,
                isLoadingExperimentalNotice = false
            )
        }
    }

    fun installExperimentalMod(notice: A7cExperimentalModNotice) {
        val state = _uiState.value
        if (state.isBusy) return
        if (state.pluginFirmwareDetection?.isHardBlocked == true ||
            state.pluginConfirmedChannel != notice.firmwareChannel
        ) {
            showMessage(AppStrings.get(R.string.plugin_fw_blocked_toast, "请先确认当前存储卡固件通道且无冲突后再安装"))
            return
        }
        val activeChannel = notice.firmwareChannel
        val cardAnchor = captureCardWriteAnchor(state)
        _uiState.update {
            it.copy(
                activeExperimentalModNotice = null,
                isLoadingExperimentalNotice = false,
                isPluginBusy = true,
                pluginBusyLabel = AppStrings.get(R.string.updater_prog_downloading, "正在下载 %1\$s…", notice.fileName),
                pluginUpdateError = null
            )
        }
        viewModelScope.launch {
            try {
                val downloadRes = A7cPluginUpdater.downloadAndVerifyExperimentalMod(
                    notice = notice,
                    customMirrorPrefix = state.settings.githubMirrorPrefix,
                    remoteRelease = state.remotePluginRelease,
                    onProgress = { progressMsg ->
                        _uiState.update { it.copy(pluginBusyLabel = progressMsg) }
                    }
                )
                val (modPair, sourceLabel) = downloadRes.getOrElse { err ->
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
                        isPluginWritingCard = true,
                        pluginBusyLabel = AppStrings.get(
                            R.string.plugin_busy_backup_write,
                            "正在备份旧模块并写入 1 个模块…",
                            1
                        )
                    )
                }

                val volLabel = latestState.pluginSnapshot.volumeLabel
                val writeRes = pluginRepo.importModBytesBatch(
                    modFiles = listOf(modPair),
                    tagLabel = notice.fileName,
                    isUsbDirectActive = latestState.isUsbDirectActive,
                    autoDir = latestState.autoDir,
                    treeUri = latestState.treeUri,
                    folderName = latestState.folderName,
                    deleteObsoleteNames = emptySet(),
                    backupStore = pluginBackupStore,
                    backupVolumeLabel = volLabel,
                    previousInstalledTag = latestState.pluginLocalRecordedTag,
                    backupFirmwareChannel = activeChannel,
                    writeMode = UsbDirectWriteMode.ALL_VERIFIED
                )
                val updatedSnap = writeRes.snapshot ?: latestState.pluginSnapshot
                val updatedDetection = A7cFirmwareDetector.detect(updatedSnap.modFiles)
                if (writeRes.success && updatedSnap.volumeLabel.isNotBlank() && !updatedDetection.isHardBlocked) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.saveCardChannelConfirmation(
                            volumeLabel = updatedSnap.volumeLabel,
                            volumeId = updatedSnap.volumeId,
                            channel = activeChannel,
                            signatureHash = updatedDetection.signatureHash
                        )
                    }
                }
                val updatedBackup = if (updatedSnap.volumeLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.loadBackupMeta(
                            updatedSnap.volumeLabel,
                            volumeId = updatedSnap.volumeId,
                            firmwareChannel = activeChannel
                        )
                    }
                } else {
                    latestState.pluginBackupMeta
                }
                _uiState.update { current ->
                    val nextSnap = writeRes.snapshot ?: current.pluginSnapshot
                    val cleanSource = sourceLabel
                        .removePrefix("国内加速 (")
                        .removePrefix("Mirror (")
                        .removeSuffix(")")
                    val msg = if (writeRes.success) {
                        AppStrings.get(
                            R.string.plugin_exp_install_success,
                            "已安装 %1\$s（%2\$s）。%3\$s",
                            modPair.first,
                            cleanSource,
                            A7cPluginProtocol.coldBootHint()
                        )
                    } else {
                        writeRes.message
                    }
                    current.copy(
                        isPluginBusy = false,
                        isPluginWritingCard = false,
                        pluginBusyLabel = "",
                        pluginSnapshot = nextSnap,
                        pluginFirmwareDetection = updatedDetection,
                        pluginBackupMeta = updatedBackup,
                        pluginModComparison = recomputePluginComparison(nextSnap, current.remotePluginRelease),
                        message = msg
                    )
                }
            } catch (e: Exception) {
                val errMsg = e.message ?: AppStrings.get(R.string.plugin_err_dl_verify, "下载或校验失败")
                _uiState.update {
                    it.copy(
                        isPluginBusy = false,
                        isPluginWritingCard = false,
                        pluginBusyLabel = "",
                        pluginUpdateError = errMsg,
                        message = errMsg
                    )
                }
            }
        }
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
                        isPluginWritingCard = true,
                        pluginBusyLabel = AppStrings.get(
                            R.string.plugin_busy_backup_write,
                            "正在备份旧模块并写入 ${bundle.modFiles.size} 个模块…",
                            bundle.modFiles.size
                        )
                    )
                }
                val volLabel = latestState.pluginSnapshot.volumeLabel
                val activeChannel = release.firmwareChannel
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
                    backupFirmwareChannel = activeChannel,
                    writeMode = UsbDirectWriteMode.ALL_VERIFIED
                )
                val updatedSnap = writeRes.snapshot ?: latestState.pluginSnapshot
                val updatedDetection = A7cFirmwareDetector.detect(updatedSnap.modFiles)
                if (writeRes.success && volLabel.isNotBlank()) {
                    pluginBackupStore.recordInstalledTag(
                        volLabel,
                        bundle.tagName,
                        volumeId = latestState.pluginSnapshot.volumeId,
                        firmwareChannel = activeChannel
                    )
                    if (!updatedDetection.isHardBlocked) {
                        withContext(Dispatchers.IO) {
                            pluginBackupStore.saveCardChannelConfirmation(
                                volumeLabel = updatedSnap.volumeLabel.ifBlank { volLabel },
                                volumeId = updatedSnap.volumeId,
                                channel = activeChannel,
                                signatureHash = updatedDetection.signatureHash
                            )
                        }
                    }
                }
                val refreshedBackup = if (updatedSnap.volumeLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.loadBackupMeta(
                            updatedSnap.volumeLabel,
                            volumeId = updatedSnap.volumeId,
                            firmwareChannel = activeChannel
                        )
                    }
                } else {
                    latestState.pluginBackupMeta
                }
                val recordedTag = if (updatedSnap.volumeLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.getLastInstalledTag(
                            updatedSnap.volumeLabel,
                            volumeId = updatedSnap.volumeId,
                            firmwareChannel = activeChannel
                        )
                    }
                } else {
                    latestState.pluginLocalRecordedTag
                }

                _uiState.update { current ->
                    current.copy(
                        isPluginBusy = false,
                        isPluginWritingCard = false,
                        pluginBusyLabel = "",
                        pluginSnapshot = updatedSnap,
                        pluginFirmwareDetection = updatedDetection,
                        pluginBackupMeta = refreshedBackup,
                        pluginLocalRecordedTag = recordedTag,
                        pluginModComparison = recomputePluginComparison(updatedSnap, current.remotePluginRelease),
                        message = writeRes.message
                    )
                }
            } finally {
                _uiState.update { cur ->
                    if (cur.isPluginBusy || cur.isPluginWritingCard) {
                        cur.copy(isPluginBusy = false, isPluginWritingCard = false, pluginBusyLabel = "")
                    } else {
                        cur
                    }
                }
            }
        }
    }

    fun rollbackA7cModsFromBackup() {
        val state = _uiState.value
        val volLabel = state.pluginSnapshot.volumeLabel
        if (state.isBusy || volLabel.isBlank()) return
        if (state.pluginFirmwareDetection?.isHardBlocked == true) {
            showMessage(AppStrings.get(R.string.plugin_fw_blocked_toast, "检测到卡内插件存在版本冲突或旧版底座，已暂停回滚"))
            return
        }
        val activeChannel = state.pluginConfirmedChannel ?: return
        val backupMeta = state.pluginBackupMeta
        if (backupMeta == null || backupMeta.firmwareChannel != activeChannel) {
            showMessage(AppStrings.get(R.string.plugin_err_no_backup, "未找到与当前固件通道匹配的手机端备份"))
            return
        }
        // Check if rollback will drop any currently installed optional/experimental mod (SoftSkin, OpenGate, NativeT)
        val backupNamesLower = backupMeta.fileNames.map { it.lowercase() }.toSet()
        val droppedOptionalMods = state.pluginSnapshot.modFiles
            .map { it.name }
            .filter { A7cPluginProtocol.isExperimentalMod(it) && it.lowercase() !in backupNamesLower }
        if (droppedOptionalMods.isNotEmpty()) {
            val (title, body) = A7cPluginUpdateParser.buildOptionalModRemovalWarning(
                affectedModNames = droppedOptionalMods,
                channel = activeChannel,
                isRollback = true
            )
            _uiState.update {
                it.copy(
                    pluginPendingOptionalSafetyAction = PendingOptionalModSafetyAction(
                        kind = OptionalSafetyActionKind.ROLLBACK_MODS,
                        channel = activeChannel,
                        affectedModNames = droppedOptionalMods,
                        title = title,
                        body = body
                    )
                )
            }
            return
        }
        executeRollbackA7cModsFromBackup(activeChannel)
    }

    private fun executeRollbackA7cModsFromBackup(activeChannel: A7cFirmwareChannel) {
        val state = _uiState.value
        val volLabel = state.pluginSnapshot.volumeLabel
        if (state.isBusy || volLabel.isBlank()) return
        viewModelScope.launch {
            val backupFiles = withContext(Dispatchers.IO) {
                pluginBackupStore.loadBackupFiles(
                    volLabel,
                    volumeId = state.pluginSnapshot.volumeId,
                    firmwareChannel = activeChannel
                )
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
                    writeMode = UsbDirectWriteMode.ALL_VERIFIED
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
                        isPluginWritingCard = true,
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
                    writeMode = UsbDirectWriteMode.ALL_VERIFIED
                )
                _uiState.update { current ->
                    val updatedSnap = writeRes.snapshot ?: current.pluginSnapshot
                    current.copy(
                        isPluginBusy = false,
                        isPluginWritingCard = false,
                        pluginBusyLabel = "",
                        pluginSnapshot = updatedSnap,
                        message = writeRes.message
                    )
                }
            } finally {
                _uiState.update { cur ->
                    if (cur.isPluginBusy || cur.isPluginWritingCard) {
                        cur.copy(isPluginBusy = false, isPluginWritingCard = false, pluginBusyLabel = "")
                    } else {
                        cur
                    }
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
                writeMode = UsbDirectWriteMode.ALL_VERIFIED
            )
        }
    }

    private fun runPluginWriteOperation(
        busyLabel: String,
        action: suspend () -> com.cardpick.app.data.PluginOperationResult
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isPluginBusy = true, isPluginWritingCard = true, pluginBusyLabel = busyLabel) }
            try {
                val result = action()
                val updatedSnap = result.snapshot ?: _uiState.value.pluginSnapshot
                val updatedDetection = A7cFirmwareDetector.detect(updatedSnap.modFiles)
                val activeChannel = _uiState.value.pluginConfirmedChannel
                if (result.success && activeChannel != null && !updatedDetection.isHardBlocked && updatedSnap.volumeLabel.isNotBlank()) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.saveCardChannelConfirmation(
                            volumeLabel = updatedSnap.volumeLabel,
                            volumeId = updatedSnap.volumeId,
                            channel = activeChannel,
                            signatureHash = updatedDetection.signatureHash
                        )
                    }
                }
                val refreshedBackupMeta = if (updatedSnap.volumeLabel.isNotBlank() && activeChannel != null && !updatedDetection.isHardBlocked) {
                    withContext(Dispatchers.IO) {
                        pluginBackupStore.loadBackupMeta(
                            updatedSnap.volumeLabel,
                            volumeId = updatedSnap.volumeId,
                            firmwareChannel = activeChannel
                        )
                    }
                } else {
                    null
                }
                _uiState.update { current ->
                    val snap = result.snapshot ?: current.pluginSnapshot
                    current.copy(
                        isPluginBusy = false,
                        isPluginWritingCard = false,
                        pluginBusyLabel = "",
                        pluginSnapshot = snap,
                        pluginFirmwareDetection = updatedDetection,
                        pluginConfirmedChannel = if (updatedDetection.isHardBlocked) null else current.pluginConfirmedChannel,
                        pluginBackupMeta = if (updatedDetection.isHardBlocked) null else (refreshedBackupMeta ?: current.pluginBackupMeta),
                        pluginModComparison = recomputePluginComparison(snap, current.remotePluginRelease),
                        message = result.message
                    )
                }
            } finally {
                _uiState.update { cur ->
                    if (cur.isPluginBusy || cur.isPluginWritingCard) {
                        cur.copy(isPluginBusy = false, isPluginWritingCard = false, pluginBusyLabel = "")
                    } else {
                        cur
                    }
                }
            }
        }
    }

    fun startStorageScan(force: Boolean = false) {
        val state = _uiState.value
        val status = state.pluginSnapshot.connectionStatus
        if (status == com.cardpick.app.data.PluginCardConnectionStatus.NO_CARD ||
            status == com.cardpick.app.data.PluginCardConnectionStatus.SAF_SUBDIR_NEED_ROOT
        ) {
            return
        }
        if (state.isCleaningCard ||
            state.isRunningDiagnostics ||
            state.otgHealthState is OtgHealthUiState.Running
        ) {
            return
        }
        val anchor = captureCardWriteAnchor(state)
        val existingReady = state.storageScanState as? StorageScanUiState.Ready
        if (!force && existingReady != null && existingReady.anchor == anchor) {
            return
        }
        storageScanCancelFlag?.set(true)
        storageScanJob?.cancel()
        val cancelFlag = AtomicBoolean(false)
        storageScanCancelFlag = cancelFlag
        val isPluginCard = status == com.cardpick.app.data.PluginCardConnectionStatus.PLUGIN_CARD

        storageScanJob = viewModelScope.launch {
            _uiState.update { it.copy(storageScanState = StorageScanUiState.Scanning) }
            try {
                val res = SdCardStorageCleanEngine.scanStorage(
                    context = getApplication(),
                    isUsbDirectActive = state.isUsbDirectActive,
                    autoDir = state.autoDir,
                    treeUri = state.treeUri,
                    folderName = state.folderName,
                    isPluginCard = isPluginCard,
                    isCancelled = { cancelFlag.get() }
                )
                if (cancelFlag.get()) {
                    _uiState.update { cur ->
                        if (cur.storageScanState is StorageScanUiState.Scanning) {
                            cur.copy(storageScanState = StorageScanUiState.Idle)
                        } else cur
                    }
                    return@launch
                }
                val latest = _uiState.value
                if (!isCardWriteAnchorStillValid(anchor, latest)) {
                    _uiState.update { it.copy(storageScanState = StorageScanUiState.Idle) }
                    return@launch
                }
                res.onSuccess { scanResult ->
                    _uiState.update { cur ->
                        val prevReady = cur.storageScanState as? StorageScanUiState.Ready
                        val anchorChanged = prevReady != null && prevReady.anchor != anchor
                        cur.copy(
                            storageScanState = StorageScanUiState.Ready(scanResult, anchor),
                            deleteLockedFilesOnClean = if (anchorChanged) false else cur.deleteLockedFilesOnClean
                        )
                    }
                }.onFailure { err ->
                    _uiState.update { cur ->
                        cur.copy(
                            storageScanState = StorageScanUiState.Error(
                                err.message ?: AppStrings.get(R.string.storage_scan_failed, "存储空间扫描失败")
                            )
                        )
                    }
                }
            } catch (_: CancellationException) {
                _uiState.update { cur ->
                    if (cur.storageScanState is StorageScanUiState.Scanning) {
                        cur.copy(storageScanState = StorageScanUiState.Idle)
                    } else cur
                }
            } finally {
                if (storageScanCancelFlag === cancelFlag) {
                    storageScanCancelFlag = null
                    storageScanJob = null
                }
            }
        }
    }

    fun cancelStorageScan() {
        storageScanCancelFlag?.set(true)
        storageScanJob?.cancel()
        storageScanJob = null
        storageScanCancelFlag = null
        _uiState.update { cur ->
            if (cur.storageScanState is StorageScanUiState.Scanning) {
                cur.copy(storageScanState = StorageScanUiState.Idle)
            } else {
                cur
            }
        }
    }

    fun setDeleteLockedFilesOnClean(enabled: Boolean) {
        _uiState.update { it.copy(deleteLockedFilesOnClean = enabled) }
    }

    fun dismissSafeCleanResult() {
        _uiState.update { cur ->
            if (cur.safeCleanPhase is SafeCleanPhase.Finished) {
                cur.copy(safeCleanPhase = SafeCleanPhase.Idle)
            } else {
                cur
            }
        }
    }

    fun cancelSafeCardClean() {
        val flag = safeCleanCancelFlag ?: return
        flag.set(true)
        _uiState.update { cur ->
            val running = cur.safeCleanPhase as? SafeCleanPhase.Running ?: return@update cur
            cur.copy(
                safeCleanPhase = running.copy(
                    progress = running.progress.copy(stage = SdSafeCleanStage.CANCELLING),
                    isCancelling = true
                )
            )
        }
    }

    fun startSafeCardClean() {
        val state = _uiState.value
        if (state.isBusy || state.isScanning || state.isRunningDiagnostics ||
            state.otgHealthState is OtgHealthUiState.Running
        ) {
            return
        }
        val status = state.pluginSnapshot.connectionStatus
        if (status == com.cardpick.app.data.PluginCardConnectionStatus.NO_CARD ||
            status == com.cardpick.app.data.PluginCardConnectionStatus.SAF_SUBDIR_NEED_ROOT
        ) {
            return
        }
        val ready = state.storageScanState as? StorageScanUiState.Ready ?: return
        val deleteLocked = state.deleteLockedFilesOnClean
        val expectedTotalFiles = ready.result.effectiveDeletableFileCount(deleteLocked)
        if (ready.result.isWriteProtected || expectedTotalFiles <= 0) {
            return
        }

        val cardAnchor = captureCardWriteAnchor(state)
        val isPluginCard = status == com.cardpick.app.data.PluginCardConnectionStatus.PLUGIN_CARD
        val preCleanPhotos = state.allPhotos
        val cancelFlag = AtomicBoolean(false)
        safeCleanCancelFlag = cancelFlag

        cancelStorageScan()
        loadSourceJob?.cancel()
        lookLogJob?.cancel()

        safeCleanJob = viewModelScope.launch {
            var finalResult = SdSafeCleanResult()
            _uiState.update {
                it.copy(
                    isScanning = false,
                    safeCleanPhase = SafeCleanPhase.Running(
                        progress = SdSafeCleanProgress(
                            deletedFiles = 0,
                            totalFiles = expectedTotalFiles,
                            freedBytes = 0L,
                            currentRootName = "",
                            stage = SdSafeCleanStage.PREPARING
                        )
                    )
                )
            }
            try {
                // Freeze & discard queued XMP writes and await any in-flight write before touching SD card
                loadGeneration++
                val nextWriteGen = ++sourceWriteGeneration
                xmpWriteScheduler.discardPendingAndAwaitInFlight(nextWriteGen)

                if (!isCardWriteAnchorStillValid(cardAnchor, _uiState.value)) {
                    finalResult = SdSafeCleanResult(
                        cancelled = true,
                        errorMessage = AppStrings.get(R.string.plugin_err_card_changed, "存储卡已更换，已取消写入")
                    )
                    return@launch
                }

                finalResult = SdCardStorageCleanEngine.executeSafeClean(
                    context = getApplication(),
                    isUsbDirectActive = state.isUsbDirectActive,
                    autoDir = state.autoDir,
                    treeUri = state.treeUri,
                    folderName = state.folderName,
                    isPluginCard = isPluginCard,
                    deleteLockedFiles = deleteLocked,
                    expectedTotalFiles = expectedTotalFiles,
                    isCancelled = { cancelFlag.get() },
                    onProgress = { progress ->
                        _uiState.update { cur ->
                            val running = cur.safeCleanPhase as? SafeCleanPhase.Running ?: return@update cur
                            cur.copy(
                                safeCleanPhase = running.copy(
                                    progress = if (cancelFlag.get()) {
                                        progress.copy(stage = SdSafeCleanStage.CANCELLING)
                                    } else {
                                        progress
                                    }
                                )
                            )
                        }
                    }
                )
            } catch (ce: CancellationException) {
                finalResult = finalResult.copy(cancelled = true)
            } catch (t: Throwable) {
                finalResult = finalResult.copy(
                    failedFiles = finalResult.failedFiles + 1,
                    errorMessage = t.message ?: t.javaClass.simpleName
                )
            } finally {
                withContext(NonCancellable) {
                    loadSourceJob?.cancel()
                    lookLogJob?.cancel()
                    loadGeneration++
                    advanceSourceWriteGeneration()

                    val deletedKeys = resolveDeletedPhotoKeysAfterClean(preCleanPhotos, finalResult)
                    if (deletedKeys.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            runCatching { repo.removeLocalEvaluations(deletedKeys) }
                        }
                    }
                    OtgThumbnailLoader.clearAllCaches(getApplication())
                    val newCacheBytes = OtgThumbnailLoader.calculateCacheSizeBytes(getApplication())

                    safeCleanCancelFlag = null
                    safeCleanJob = null

                    _uiState.update { cur ->
                        applyPostSafeCleanUiReset(
                            state = cur,
                            cacheSizeBytes = newCacheBytes,
                            result = finalResult,
                            isPluginCard = isPluginCard
                        )
                    }

                    if (isCardWriteAnchorStillValid(cardAnchor, _uiState.value)) {
                        refreshPluginCard()
                        startStorageScan(force = true)
                        if (finalResult.cancelled || finalResult.skippedLockedFiles > 0 || finalResult.failedFiles > 0) {
                            reloadCurrentSourceAfterClean()
                        }
                    }
                }
            }
        }
    }

    private fun reloadCurrentSourceAfterClean() {
        val state = _uiState.value
        when {
            state.isUsbDirectActive -> {
                val session = UsbDirectDriveManager.getActiveSession() ?: return
                mountAndLoadUsbDirect(requestPermission = false, trigger = UsbPromptTrigger.AUTO_PASSIVE)
            }
            state.autoDir != null -> loadAutoDirectory(state.autoDir, state.folderName)
            state.treeUri != null -> loadTreeDirectory(state.treeUri)
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(message = msg) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }
}

internal fun applyPostSafeCleanUiReset(
    state: CardPickUiState,
    cacheSizeBytes: Long,
    result: SdSafeCleanResult,
    isPluginCard: Boolean
): CardPickUiState {
    return state.copy(
        isScanning = false,
        allPhotos = emptyList(),
        selectedKeys = emptySet(),
        previewPhotoKey = null,
        compareMode = CompareModeState.Inactive,
        pendingDeletePhotos = emptyList(),
        hasSonyAvfInfo = false,
        lookLogSnapshot = null,
        selectedLookFilter = null,
        importFilter = ImportFilter.ALL,
        flagFilter = FlagFilter.ALL,
        selectedStarFilters = emptySet(),
        cacheSizeBytes = cacheSizeBytes,
        deleteLockedFilesOnClean = false,
        storageScanState = StorageScanUiState.Idle,
        safeCleanPhase = SafeCleanPhase.Finished(
            result = result,
            isPluginCard = isPluginCard
        )
    )
}

internal fun resolveDeletedPhotoKeysAfterClean(
    preCleanPhotos: List<SdPhoto>,
    result: SdSafeCleanResult,
    extractRelPath: (SdPhoto) -> String? = { UsbDirectDriveManager.extractRelativePath(it.uri) }
): Set<String> {
    if (preCleanPhotos.isEmpty()) return emptySet()
    return resolveDeletedKeysByDescriptor(
        preCleanEntries = preCleanPhotos.map { Triple(it.key, it.name, extractRelPath(it)) },
        result = result
    )
}

internal fun resolveDeletedKeysByDescriptor(
    preCleanEntries: List<Triple<String, String, String?>>,
    result: SdSafeCleanResult
): Set<String> {
    if (preCleanEntries.isEmpty()) return emptySet()
    if (!result.cancelled && result.skippedLockedFiles == 0 && result.failedFiles == 0) {
        return preCleanEntries.map { it.first }.toSet()
    }
    if (result.deletedRelativePaths.isEmpty()) return emptySet()
    val deletedLower = result.deletedRelativePaths.map { it.replace('\\', '/').trimStart('/').lowercase() }.toSet()
    val deletedNamesLower = deletedLower.map { it.substringAfterLast('/') }.toSet()
    return preCleanEntries.mapNotNull { (key, name, rawRelPath) ->
        val relPath = rawRelPath?.replace('\\', '/')?.trimStart('/')?.lowercase()
        val matched = when {
            relPath != null && relPath in deletedLower -> true
            else -> name.lowercase() in deletedNamesLower &&
                deletedLower.any { it.contains("dcim/") && it.endsWith("/${name.lowercase()}") }
        }
        if (matched) key else null
    }.toSet()
}

internal fun shouldAbortSystemDetectLoop(
    enableUsbDirectDrive: Boolean,
    isClaimingOrActive: Boolean
): Boolean = enableUsbDirectDrive || isClaimingOrActive

internal fun shouldSkipAutoDetectForActiveUsbMount(
    enableUsbDirectDrive: Boolean,
    isUsbMountActive: Boolean
): Boolean = enableUsbDirectDrive && isUsbMountActive

/**
 * Coalesces concurrent [UsbDirectDriveManager.findConnectedDevice] calls onto at most one
 * in-flight background Binder transaction on [dispatcher] (owned by [ownerScope]), preventing
 * repeated UI/broadcast events from piling up blocked IO threads when `UsbHostManager` holds its
 * lock during kernel `nativeOpenDevice()`.
 */
internal class SingleFlightProbe<T>(
    private val ownerScope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val probe: () -> T
) {
    private val lock = Any()
    private var inFlight: Deferred<T>? = null

    suspend fun get(): T {
        val deferred = synchronized(lock) {
            inFlight?.takeIf { it.isActive } ?: ownerScope.async(dispatcher) {
                probe()
            }.also { created ->
                inFlight = created
                created.invokeOnCompletion {
                    synchronized(lock) {
                        if (inFlight === created) {
                            inFlight = null
                        }
                    }
                }
            }
        }
        return deferred.await()
    }
}

/**
 * Prevents overlapping `checkAutoDetect()` triggers (e.g. `init(forceReload=true)` immediately
 * followed by `MainActivity.onResume(forceReload=false)`) from cancelling an active probe or
 * downgrading `forceReload`, while still upgrading a weaker pass when `forceReload=true` arrives.
 */
internal class AutoDetectCoalescer {
    private var nextToken = 0L
    private var activeToken: Long? = null
    private var activeForceReload = false
    private var pendingForceReload: Boolean? = null

    fun tryBegin(forceReload: Boolean, isCurrentJobActive: Boolean): Long? {
        if (activeToken != null && isCurrentJobActive) {
            if (forceReload && !activeForceReload) {
                pendingForceReload = true
            }
            return null
        }
        val token = ++nextToken
        activeToken = token
        activeForceReload = forceReload
        pendingForceReload = null
        return token
    }

    fun pollNextPass(token: Long): Boolean? {
        if (activeToken != token) return null
        val next = pendingForceReload ?: return null
        pendingForceReload = null
        activeForceReload = next
        return next
    }

    fun finish(token: Long) {
        if (activeToken == token) {
            activeToken = null
            activeForceReload = false
            pendingForceReload = null
        }
    }
}

data class CardWriteAnchor(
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
