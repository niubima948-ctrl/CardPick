package com.cardpick.app.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import android.view.HapticFeedbackConstants
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.res.stringResource
import com.cardpick.app.R
import com.cardpick.app.data.A7cLookMatch
import com.cardpick.app.FeatureFlags
import com.cardpick.app.remote.RemoteConnectErrorDialog
import com.cardpick.app.remote.RemoteDropletDockContainer
import com.cardpick.app.remote.RemoteErrorBanner
import com.cardpick.app.remote.RemoteErrorGuide
import com.cardpick.app.remote.RemoteOriginContainerOverlay
import com.cardpick.app.remote.RemoteSessionState
import com.cardpick.app.remote.RemoteTransferScreen
import com.cardpick.app.remote.RemoteTransferViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cardpick.app.data.AppLanguage
import com.cardpick.app.data.AppThemeMode
import com.cardpick.app.data.BurstDetectionMode
import com.cardpick.app.data.BurstExifHint
import com.cardpick.app.data.BurstGroup
import com.cardpick.app.data.BurstGrouper
import com.cardpick.app.data.BurstPhotoBadge
import com.cardpick.app.data.BurstPhotoScore
import com.cardpick.app.data.BurstTimeGrouper
import com.cardpick.app.data.DateGridSection
import com.cardpick.app.data.GridDisplayItem
import com.cardpick.app.data.PortraitQualityScorer
import com.cardpick.app.data.RawPortraitEvaluation
import com.cardpick.app.data.FlagFilter
import com.cardpick.app.data.FocusPointDisplayMode
import com.cardpick.app.data.ImportFilter
import com.cardpick.app.data.OtgImageQuality
import com.cardpick.app.data.OtgThumbRequest
import com.cardpick.app.data.OtgThumbnailLoader
import com.cardpick.app.data.PhotoDateGroup
import com.cardpick.app.data.PhotoFlag
import com.cardpick.app.data.PhotoMetadata
import com.cardpick.app.data.SdPhoto
import com.cardpick.app.data.WatermarkExportMode
import com.cardpick.app.data.WatermarkExportResolution
import com.cardpick.app.data.WatermarkInfoBuilder
import com.cardpick.app.data.WatermarkLookNameLanguage
import com.cardpick.app.data.WatermarkStyle
import com.cardpick.app.data.computeQuickRatingTarget
import com.cardpick.app.data.formatSelectedStarsSummary
import com.cardpick.app.data.shouldAutoAdvanceAfterRating
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
// Silky flagship hero curves: fast launch, long weightless deceleration tail
private val HeroOpenEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
private val HeroCloseEasing = CubicBezierEasing(0.20f, 0.90f, 0.25f, 1.0f)

private val PAGE0_TOOLBAR_HEIGHT = 54.dp
private val FLOATING_BAR_HEIGHT = 40.dp
private val GRID_TOP_SPACER_HEIGHT = PAGE0_TOOLBAR_HEIGHT

private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private fun findGridItemIndex(sections: List<DateGridSection>, photoKey: String): Int {
    // Index 0 is header_top_spacer
    var idx = 1
    for (section in sections) {
        idx += 1 // date group header
        val pos = section.items.indexOfFirst { item ->
            when (item) {
                is GridDisplayItem.SinglePhoto -> item.photo.key == photoKey
                is GridDisplayItem.BurstStack -> item.group.photos.any { it.key == photoKey }
            }
        }
        if (pos >= 0) {
            return idx + pos
        }
        idx += section.items.size
    }
    return -1
}

internal enum class MainContentStage {
    NO_SOURCE,
    SCANNING,
    EMPTY_FILTERED,
    PHOTO_GRID
}

internal fun resolveMainContentStage(
    hasSource: Boolean,
    isScanning: Boolean,
    hasVisiblePhotos: Boolean
): MainContentStage = when {
    isScanning -> MainContentStage.SCANNING
    !hasSource -> MainContentStage.NO_SOURCE
    !hasVisiblePhotos -> MainContentStage.EMPTY_FILTERED
    else -> MainContentStage.PHOTO_GRID
}

private fun computeHeroFittedRect(containerSize: IntSize, aspectRatio: Float): Rect {
    val cw = containerSize.width.toFloat()
    val ch = containerSize.height.toFloat()
    if (cw <= 0f || ch <= 0f || aspectRatio <= 0f) {
        return Rect(0f, 0f, cw, ch)
    }
    val containerAspect = cw / ch
    val fw: Float
    val fh: Float
    if (aspectRatio > containerAspect) {
        fw = cw
        fh = cw / aspectRatio
    } else {
        fh = ch
        fw = ch * aspectRatio
    }
    val left = (cw - fw) / 2f
    val top = (ch - fh) / 2f
    return Rect(left, top, left + fw, top + fh)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardPickScreen(
    viewModel: CardPickViewModel,
    onPickDirectory: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    currentLanguage: AppLanguage = AppLanguage.SYSTEM,
    onChangeLanguage: (AppLanguage) -> Unit = {}
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val remoteVmFactory = remember(context) {
        RemoteTransferViewModel.factory(context)
    }
    val remoteViewModel: RemoteTransferViewModel? = if (FeatureFlags.ENABLE_USB_REMOTE_TRANSFER) {
        viewModel(factory = remoteVmFactory)
    } else {
        null
    }
    val remoteUiState = remoteViewModel?.uiState?.collectAsState()?.value

    var bubbleConnectRequested by remember { mutableStateOf(false) }
    var isRemoteOverlayOpen by rememberSaveable { mutableStateOf(false) }
    var remoteErrorDialogBanner by remember { mutableStateOf<RemoteErrorBanner?>(null) }
    var remoteErrorShakeCount by remember { mutableIntStateOf(0) }

    if (remoteViewModel != null) {
        DisposableEffect(remoteViewModel) {
            remoteViewModel.startDiscovery()
            onDispose {
                if (context.findActivity()?.isChangingConfigurations != true) {
                    remoteViewModel.onExitScreen()
                }
            }
        }
    }

    val remoteSessionState = remoteUiState?.sessionState
    val remoteDetectedDevice = remoteUiState?.detectedDevice

    LaunchedEffect(bubbleConnectRequested, remoteSessionState) {
        if (!bubbleConnectRequested) return@LaunchedEffect
        when (remoteSessionState) {
            is RemoteSessionState.Ready -> {
                bubbleConnectRequested = false
                remoteErrorDialogBanner = null
                isRemoteOverlayOpen = true
            }
            is RemoteSessionState.Error -> {
                bubbleConnectRequested = false
                remoteErrorShakeCount++
                remoteErrorDialogBanner = remoteUiState?.errorBanner
                    ?: RemoteErrorGuide.buildBanner(
                        kind = remoteSessionState.kind,
                        codeHex = remoteSessionState.codeHex,
                        rawMessage = remoteSessionState.message,
                    )
            }
            else -> Unit
        }
    }

    LaunchedEffect(isRemoteOverlayOpen, remoteDetectedDevice) {
        if (remoteDetectedDevice == null) {
            if (bubbleConnectRequested) {
                bubbleConnectRequested = false
            }
            if (isRemoteOverlayOpen) {
                isRemoteOverlayOpen = false
                viewModel.showMessage("相机已断开")
            }
        }
    }

    CardPickMainContent(
        state = state,
        currentLanguage = currentLanguage,
        onChangeLanguage = onChangeLanguage,
        remoteCameraDetected = FeatureFlags.ENABLE_USB_REMOTE_TRANSFER && remoteDetectedDevice != null,
        isRemoteCameraConnecting = remoteSessionState is RemoteSessionState.Connecting,
        remoteErrorShakeCount = remoteErrorShakeCount,
        remoteErrorDialogBanner = remoteErrorDialogBanner,
        isRemoteOverlayOpen = isRemoteOverlayOpen,
        onRemoteBubbleClick = {
            val rvm = remoteViewModel ?: return@CardPickMainContent
            if (remoteSessionState is RemoteSessionState.Connecting) {
                bubbleConnectRequested = false
                rvm.disconnect()
            } else {
                remoteErrorDialogBanner = null
                bubbleConnectRequested = true
                rvm.connect()
            }
        },
        onDismissRemoteErrorDialog = {
            remoteErrorDialogBanner = null
            remoteViewModel?.dismissErrorBanner()
        },
        onRetryRemoteConnect = {
            val rvm = remoteViewModel ?: return@CardPickMainContent
            remoteErrorDialogBanner = null
            bubbleConnectRequested = true
            rvm.connect()
        },
        onRequestCloseRemoteOverlay = {
            isRemoteOverlayOpen = false
        },
        onRemoteOverlayClosed = {
            remoteViewModel?.disconnect()
        },
        remoteOverlayContent = { onRequestClose ->
            if (remoteViewModel != null) {
                RemoteTransferScreen(
                    onBack = onRequestClose,
                    keepDiscoveryOnExit = true,
                    disconnectOnExit = false,
                    manageSystemChrome = false,
                    viewModel = remoteViewModel,
                )
            }
        },
        volumeNavigateEvents = viewModel.volumeNavigateEvents,
        fallbackRecommendationEvents = viewModel.fallbackRecommendationEvents,
        xmpWriteFailureEvents = viewModel.xmpWriteFailureEvents,
        onEnableUsbDirectDriveFromRecommendation = { viewModel.enableUsbDirectDriveFromRecommendation() },
        onRetryFailedXmpWrites = { viewModel.retryFailedXmpWrites() },
        onDiscardFailedXmpRetries = { viewModel.discardFailedXmpRetries() },
        onRetryUsbDirect = { viewModel.retryUsbDirectConnection() },
        onSwitchToSystemMount = { viewModel.switchToSystemMount() },
        onClearMessage = { viewModel.clearMessage() },
        onRefresh = { viewModel.refresh() },
        onPickDirectory = onPickDirectory,
        onRequestAllFilesAccess = onRequestAllFilesAccess,
        onSetImportFilter = { viewModel.setImportFilter(it) },
        onToggleFlagFilter = { viewModel.toggleFlagFilter(it) },
        onToggleStarFilter = { viewModel.toggleStarFilter(it) },
        onSetLookFilter = { viewModel.setLookFilter(it) },
        onResetFilters = { viewModel.resetFilters() },
        onToggleSelectAll = { viewModel.selectAllVisible() },
        onOpenPreview = { viewModel.openPreview(it) },
        onClosePreview = { viewModel.closePreview() },
        onToggleSelect = { viewModel.toggleSelect(it) },
        onToggleSelectPhotos = { viewModel.toggleSelectPhotos(it) },
        onToggleGroup = { viewModel.toggleSelectGroup(it) },
        onClearSelection = { viewModel.clearSelection() },
        onRequestDeleteSelected = { viewModel.requestDeleteSelected() },
        onImportSelected = { viewModel.importSelected() },
        onExportSelectedWithWatermark = { viewModel.exportSelectedWithWatermark(it) },
        onPrepareCopyToSd = { viewModel.prepareCopyToSdPreflight() },
        onStartCopySelectedToSd = { viewModel.startCopySelectedToSd(it) },
        onCancelCopyToSd = { viewModel.cancelCopyToSd() },
        onToggleRotateLandscape = { viewModel.toggleRotateLandscapeInPortrait() },
        onSetRating = { photo, stars -> viewModel.setPhotoRating(photo, stars) },
        onToggleFlag = { photo, flag -> viewModel.togglePhotoFlag(photo, flag) },
        onImportSingle = { photo, importCrop -> viewModel.importSingle(photo, importCrop) },
        onExportSingleWithWatermark = { photo, style, meta -> viewModel.exportSingleWithWatermark(photo, style, meta) },
        resolveLookMatch = { photo, meta -> viewModel.resolveLookMatch(photo, meta) },
        onRequestDeleteSingle = { viewModel.requestDeleteSingle(it) },
        onShowMessage = { viewModel.showMessage(it) },
        onRefreshCacheSize = { viewModel.refreshCacheSize() },
        onClearCache = { viewModel.clearLocalCache() },
        onUpdateSettings = { viewModel.updateSettings(it) },
        onRunDiagnostics = { viewModel.runOtgDiagnostics() },
        onRunUsbRawProbe = { viewModel.runUsbRawProbe(it) },
        onCancelDiagnostics = { viewModel.cancelDiagnostics() },
        onRunOtgHealthCheck = { viewModel.runOtgHealthCheck(it) },
        onCancelOtgHealthCheck = { viewModel.cancelOtgHealthCheck() },
        onResetOtgHealthState = { viewModel.resetOtgHealthState() },
        onConfirmDelete = { viewModel.confirmDelete() },
        onDismissDeleteDialog = { viewModel.dismissDeleteDialog() },
        onStartCompareFromPreview = { viewModel.startCompareFromPreview(it) },
        onCancelComparePicking = { viewModel.cancelComparePicking() },
        onSelectCompareSecond = { viewModel.selectCompareSecondPhoto(it) },
        onStartComparePair = { topKey, bottomKey, origin, burstGroupId, scopedKeys ->
            viewModel.startComparePair(topKey, bottomKey, origin, burstGroupId, scopedKeys)
        },
        onSetCompareFocusedSlot = { viewModel.setCompareFocusedSlot(it) },
        onSwapComparePhotos = { viewModel.swapComparePhotos() },
        onStepCompareBottomPhoto = { viewModel.stepCompareBottomPhoto(it) },
        onExitCompareMode = { viewModel.exitCompareMode(it) },
        onRefreshPluginCard = { viewModel.refreshPluginCard() },
        onToggleA7cSafeMode = { viewModel.toggleA7cSafeMode(it) },
        onCreateMissingPluginDirs = { viewModel.createMissingPluginDirs() },
        onCheckPluginUpdate = { viewModel.checkA7cPluginUpdate() },
        onConfirmMirrorChecksum = { viewModel.confirmMirrorChecksumAndPreload() },
        onInstallPluginUpdate = { viewModel.requestInstallA7cPluginUpdate(it) },
        onConfirmPluginUpdatePlan = { viewModel.confirmInstallA7cPluginUpdate(it) },
        onDismissPluginUpdatePlan = { viewModel.dismissPendingPluginUpdate() },
        onOpenExperimentalModNotice = { viewModel.openExperimentalModNotice(it) },
        onDismissExperimentalModNotice = { viewModel.dismissExperimentalModNotice() },
        onInstallExperimentalMod = { viewModel.installExperimentalMod(it) },
        onConfirmFirmwareChannel = { viewModel.confirmFirmwareChannel(it) },
        onDismissFirmwareConfirm = { viewModel.dismissFirmwareChannelConfirm() },
        onRequestManualFirmwareChannel = { viewModel.requestManualFirmwareChannelSelection(it) },
        onConfirmOptionalSafetyAction = { viewModel.confirmPendingOptionalSafetyAction() },
        onDismissOptionalSafetyAction = { viewModel.dismissPendingOptionalSafetyAction() },
        onRollbackPluginMods = { viewModel.rollbackA7cModsFromBackup() },
        onInstallOnlineZvcPack = { viewModel.installOnlineZvcPack(it) },
        onUninstallOnlineZvcPack = { viewModel.uninstallOnlineZvcPack(it) },
        onLoadAssetLibrary = { viewModel.loadAssetLibrary(it) },
        onBindAssetLibraryTree = { uri, dir -> viewModel.bindAssetLibraryTree(uri, dir) },
        onResetAssetLibraryToDefault = { viewModel.resetAssetLibraryToDefault(it) },
        onImportAssetLibraryItems = { dir, items, overwrite -> viewModel.importAssetLibraryItems(dir, items, overwrite) },
        onSaveConvertedSoundToLibrary = { name, bytes -> viewModel.saveConvertedSoundToLibrary(name, bytes) },
        onWriteConvertedSoundToSdCard = { name, bytes, overwrite -> viewModel.writeConvertedSoundToSdCard(name, bytes, overwrite) },
        onImportPluginBinsBatch = { dir, entries, overwrite -> viewModel.importPluginBinsBatch(dir, entries, overwrite) },
        onResolvePickedFileName = { viewModel.resolvePickedFileName(it) },
        onImportPluginMod = { uri, name, overwrite -> viewModel.importPluginMod(uri, name, overwrite) },
        onDeletePluginMod = { viewModel.deletePluginMod(it) },
        onImportPluginBin = { dir, uri, name, overwrite -> viewModel.importPluginBin(dir, uri, name, overwrite) },
        onRenamePluginBin = { dir, oldName, newInput -> viewModel.renamePluginBin(dir, oldName, newInput) },
        onDeletePluginBin = { dir, name -> viewModel.deletePluginBin(dir, name) },
        onStartStorageScan = { force -> viewModel.startStorageScan(force) },
        onCancelStorageScan = { viewModel.cancelStorageScan() },
        onToggleDeleteLockedFiles = { viewModel.setDeleteLockedFilesOnClean(it) },
        onStartSafeCardClean = { viewModel.startSafeCardClean() },
        onCancelSafeCardClean = { viewModel.cancelSafeCardClean() },
        onDismissSafeCleanResult = { viewModel.dismissSafeCleanResult() },
        onCheckAppUpdate = { viewModel.checkForAppUpdate(manual = true) },
        onOpenAppUpdateDialog = { viewModel.openAppUpdateDialog() },
        onDismissAppUpdateDialog = { viewModel.dismissAppUpdateDialog() },
        onIgnoreAppUpdate = { viewModel.ignoreCurrentAppUpdate() },
        onStartAppUpdateDownload = { viewModel.startAppUpdateDownload() },
        onCancelAppUpdateDownload = { viewModel.cancelAppUpdateDownload() },
        onRequestInstallAppUpdate = { onOpenSettings, onLaunchInstaller ->
            viewModel.requestInstallAppUpdate(onOpenSettings, onLaunchInstaller)
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun CardPickMainContent(
    state: CardPickUiState,
    currentLanguage: AppLanguage = AppLanguage.SYSTEM,
    onChangeLanguage: (AppLanguage) -> Unit = {},
    volumeNavigateEvents: SharedFlow<Int> = remember { MutableSharedFlow() },
    fallbackRecommendationEvents: SharedFlow<com.cardpick.app.data.OtgFallbackRecommendation> = remember { MutableSharedFlow() },
    xmpWriteFailureEvents: SharedFlow<XmpWriteFailureEvent> = remember { MutableSharedFlow() },
    onEnableUsbDirectDriveFromRecommendation: () -> Unit = {},
    onRetryFailedXmpWrites: () -> Unit = {},
    onDiscardFailedXmpRetries: () -> Unit = {},
    onRetryUsbDirect: () -> Unit = {},
    onSwitchToSystemMount: () -> Unit = {},
    onClearMessage: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onPickDirectory: () -> Unit = {},
    onRequestAllFilesAccess: () -> Unit = {},
    onSetImportFilter: (ImportFilter) -> Unit = {},
    onToggleFlagFilter: (FlagFilter) -> Unit = {},
    onToggleStarFilter: (Int) -> Unit = {},
    onSetLookFilter: (String?) -> Unit = {},
    onResetFilters: () -> Unit = {},
    onToggleSelectAll: () -> Unit = {},
    onOpenPreview: (String) -> Unit = {},
    onClosePreview: () -> Unit = {},
    onToggleSelect: (String) -> Unit = {},
    onToggleSelectPhotos: (List<SdPhoto>) -> Unit = {},
    onToggleGroup: (PhotoDateGroup) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onRequestDeleteSelected: () -> Unit = {},
    onImportSelected: () -> Unit = {},
    onExportSelectedWithWatermark: (WatermarkStyle) -> Unit = {},
    onPrepareCopyToSd: () -> Unit = {},
    onStartCopySelectedToSd: (com.cardpick.app.data.SdCopyOptions) -> Unit = {},
    onCancelCopyToSd: () -> Unit = {},
    onToggleRotateLandscape: () -> Unit = {},
    onSetRating: (SdPhoto, Int) -> Unit = { _, _ -> },
    onToggleFlag: (SdPhoto, PhotoFlag) -> Unit = { _, _ -> },
    onImportSingle: (SdPhoto, Boolean) -> Unit = { _, _ -> },
    onExportSingleWithWatermark: (SdPhoto, WatermarkStyle, PhotoMetadata?) -> Unit = { _, _, _ -> },
    resolveLookMatch: (SdPhoto, PhotoMetadata?) -> A7cLookMatch? = { _, _ -> null },
    onRequestDeleteSingle: (SdPhoto) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onRefreshCacheSize: () -> Unit = {},
    onClearCache: () -> Unit = {},
    onUpdateSettings: (com.cardpick.app.data.AppSettings) -> Unit = {},
    onRunDiagnostics: () -> Unit = {},
    onRunUsbRawProbe: (com.cardpick.app.data.UsbProbeMode) -> Unit = {},
    onCancelDiagnostics: () -> Unit = {},
    onRunOtgHealthCheck: (com.cardpick.app.data.OtgHealthMode) -> Unit = {},
    onCancelOtgHealthCheck: () -> Unit = {},
    onResetOtgHealthState: () -> Unit = {},
    onConfirmDelete: () -> Unit = {},
    onDismissDeleteDialog: () -> Unit = {},
    onStartCompareFromPreview: (String) -> Unit = {},
    onCancelComparePicking: () -> Unit = {},
    onSelectCompareSecond: (String) -> Unit = {},
    onStartComparePair: (String, String, CompareOrigin, String?, List<String>?) -> Unit = { _, _, _, _, _ -> },
    onSetCompareFocusedSlot: (CompareFocusSlot) -> Unit = {},
    onSwapComparePhotos: () -> Unit = {},
    onStepCompareBottomPhoto: (Int) -> Unit = {},
    onExitCompareMode: (String?) -> Unit = {},
    onRefreshPluginCard: () -> Unit = {},
    onToggleA7cSafeMode: (Boolean) -> Unit = {},
    onCreateMissingPluginDirs: () -> Unit = {},
    onCheckPluginUpdate: () -> Unit = {},
    onConfirmMirrorChecksum: () -> Unit = {},
    onInstallPluginUpdate: (Set<String>) -> Unit = {},
    onConfirmPluginUpdatePlan: (Set<String>) -> Unit = {},
    onDismissPluginUpdatePlan: () -> Unit = {},
    onOpenExperimentalModNotice: (com.cardpick.app.data.A7cExperimentalModSpec) -> Unit = {},
    onDismissExperimentalModNotice: () -> Unit = {},
    onInstallExperimentalMod: (com.cardpick.app.data.A7cExperimentalModNotice) -> Unit = {},
    onConfirmFirmwareChannel: (com.cardpick.app.data.A7cFirmwareChannel) -> Unit = {},
    onDismissFirmwareConfirm: () -> Unit = {},
    onRequestManualFirmwareChannel: (com.cardpick.app.data.A7cFirmwareChannel) -> Unit = {},
    onConfirmOptionalSafetyAction: () -> Unit = {},
    onDismissOptionalSafetyAction: () -> Unit = {},
    onRollbackPluginMods: () -> Unit = {},
    onInstallOnlineZvcPack: (com.cardpick.app.data.A7cOnlineZvcPack) -> Unit = {},
    onUninstallOnlineZvcPack: (List<String>) -> Unit = {},
    onLoadAssetLibrary: (String) -> Unit = {},
    onBindAssetLibraryTree: (android.net.Uri, String) -> Unit = { _, _ -> },
    onResetAssetLibraryToDefault: (String) -> Unit = {},
    onImportAssetLibraryItems: (String, List<com.cardpick.app.data.AssetLibraryItem>, Boolean) -> Unit = { _, _, _ -> },
    onSaveConvertedSoundToLibrary: suspend (String, ByteArray) -> Result<com.cardpick.app.data.AssetLibraryWriteResult> = { _, _ ->
        Result.failure(UnsupportedOperationException("Not wired"))
    },
    onWriteConvertedSoundToSdCard: (String, ByteArray, Boolean) -> Unit = { _, _, _ -> },
    onImportPluginBinsBatch: (String, List<Pair<android.net.Uri, String>>, Boolean) -> Unit = { _, _, _ -> },
    onResolvePickedFileName: (android.net.Uri) -> String? = { null },
    onImportPluginMod: (android.net.Uri, String, Boolean) -> Unit = { _, _, _ -> },
    onDeletePluginMod: (String) -> Unit = {},
    onImportPluginBin: (String, android.net.Uri, String, Boolean) -> Unit = { _, _, _, _ -> },
    onRenamePluginBin: (String, String, String) -> Unit = { _, _, _ -> },
    onDeletePluginBin: (String, String) -> Unit = { _, _ -> },
    onStartStorageScan: (Boolean) -> Unit = {},
    onCancelStorageScan: () -> Unit = {},
    onToggleDeleteLockedFiles: (Boolean) -> Unit = {},
    onStartSafeCardClean: () -> Unit = {},
    onCancelSafeCardClean: () -> Unit = {},
    onDismissSafeCleanResult: () -> Unit = {},
    onCheckAppUpdate: () -> Unit = {},
    onOpenAppUpdateDialog: () -> Unit = {},
    onDismissAppUpdateDialog: () -> Unit = {},
    onIgnoreAppUpdate: () -> Unit = {},
    onStartAppUpdateDownload: () -> Unit = {},
    onCancelAppUpdateDownload: () -> Unit = {},
    onRequestInstallAppUpdate: (() -> Unit, (java.io.File) -> Unit) -> Unit = { _, _ -> },
    remoteCameraDetected: Boolean = false,
    isRemoteCameraConnecting: Boolean = false,
    remoteErrorShakeCount: Int = 0,
    remoteErrorDialogBanner: RemoteErrorBanner? = null,
    isRemoteOverlayOpen: Boolean = false,
    onRemoteBubbleClick: () -> Unit = {},
    onDismissRemoteErrorDialog: () -> Unit = {},
    onRetryRemoteConnect: () -> Unit = {},
    onRequestCloseRemoteOverlay: () -> Unit = {},
    onRemoteOverlayClosed: () -> Unit = {},
    remoteOverlayContent: @Composable (onBack: () -> Unit) -> Unit = {},
    remotePreviewRingProgress: Float? = null,
    remotePreviewEntryFlashAlpha: Float = 0f
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val comparePicking = state.compareMode as? CompareModeState.PickingSecond
    val compareActive = state.compareMode as? CompareModeState.Active
    val showBottomPill = comparePicking == null && (state.selectedKeys.isNotEmpty() || state.isImporting || state.isDeleting || state.isCopyingToSd)
    val density = LocalDensity.current
    @Suppress("DEPRECATION")
    val gridState = rememberLazyGridState(
        prefetchStrategy = remember { SafeLazyGridPrefetchStrategy() }
    )
    val systemDarkTheme = isSystemInDarkTheme()
    val isDarkTheme = when (state.settings.themeMode) {
        AppThemeMode.SYSTEM -> systemDarkTheme
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val isInspection = LocalInspectionMode.current
    val view = LocalView.current

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // Cache visible/grouped photos across unrelated state updates (progress ticks, selection, scanning)
    val visiblePhotos = remember(
        state.allPhotos,
        state.importFilter,
        state.flagFilter,
        state.selectedStarFilters,
        state.selectedLookFilter,
        state.lookLogSnapshot,
        state.settings.enableRatingTools
    ) {
        computeVisiblePhotos(
            allPhotos = state.allPhotos,
            importFilter = state.importFilter,
            flagFilter = state.flagFilter,
            selectedStarFilters = state.selectedStarFilters,
            selectedLookFilter = state.selectedLookFilter,
            lookLogSnapshot = state.lookLogSnapshot,
            enableRatingTools = state.settings.enableRatingTools
        )
    }
    val groupedPhotos = remember(visiblePhotos) {
        com.cardpick.app.data.groupPhotosByDate(visiblePhotos)
    }

    // Live grid cell bounds (plain HashMap — never read in composition, zero scroll-frame snapshot churn)
    var rootOffset by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val photoBoundsMap = remember { HashMap<String, Rect>() }
    val burstPhotoBoundsMap = remember { HashMap<String, Rect>() }
    val photoAspectRatios = remember { mutableStateMapOf<String, Float>() }
    var hiddenGridPhotoKey by remember { mutableStateOf<String?>(null) }
    var isPreviewDarkActive by remember { mutableStateOf(false) }
    var isCompareDarkActive by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showBatchWatermarkSheet by remember { mutableStateOf(false) }
    var showCopyToSdSheet by remember { mutableStateOf(false) }
    var compareAnchorDockRect by remember { mutableStateOf<Rect?>(null) }
    var compareSecondStartRect by remember { mutableStateOf<Rect?>(null) }
    var previewReturnFromDockRect by remember { mutableStateOf<Rect?>(null) }
    var preparingCompareAnchorKey by remember { mutableStateOf<String?>(null) }
    var frozenCompareGridAnchorKey by remember { mutableStateOf<String?>(null) }
    var compareExitUnderlayPreviewKey by remember { mutableStateOf<String?>(null) }
    var isComparePreparingBurstExit by remember { mutableStateOf(false) }
    var skipNextBurstOpenAnim by remember { mutableStateOf(false) }
    val screenScope = rememberCoroutineScope()
    var comparePickingBackProgress by remember { mutableFloatStateOf(0f) }
    var comparePickingBackReboundJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val burstExifHints = remember { mutableStateMapOf<String, BurstExifHint>() }
    val burstDHashes = remember { mutableStateMapOf<String, Long>() }
    val rawPortraitEvals = remember { mutableStateMapOf<String, RawPortraitEvaluation>() }
    var openBurstGroupId by remember { mutableStateOf<String?>(null) }
    var openBurstSourceRect by remember { mutableStateOf<Rect?>(null) }
    var burstFocusProgress by remember { mutableFloatStateOf(0f) }
    var remoteBubbleBounds by remember { mutableStateOf<Rect?>(null) }
    var isRemoteOverlayActive by remember { mutableStateOf(false) }
    val remoteOverlayProgressState = remember { mutableFloatStateOf(0f) }
    var isRefiningBurstOriginal by remember { mutableStateOf(false) }

    val burstDetectionMode = state.settings.burstDetectionMode
    val enableBurstStacking = state.settings.enableBurstStacking
    val enableBurstAutoScoring = FeatureFlags.ENABLE_AI_SCORING && state.settings.enableBurstAutoScoring
    val enableBurstOriginalEyeRefine = FeatureFlags.ENABLE_AI_SCORING && state.settings.enableBurstOriginalEyeRefine
    val portraitWeights = state.settings.portraitScoringWeights

    // Instant reactive weighted scores whenever raw evaluations or user weight sliders change
    val burstScores by remember(rawPortraitEvals.size, portraitWeights, enableBurstAutoScoring) {
        derivedStateOf {
            if (!enableBurstAutoScoring) {
                emptyMap()
            } else {
                rawPortraitEvals.mapValues { (_, raw) ->
                    PortraitQualityScorer.evaluateWithWeights(raw, portraitWeights)
                }
            }
        }
    }

    val visiblePhotoKeys = remember(visiblePhotos) { visiblePhotos.map { it.key } }
    val latestVisiblePhotos by rememberUpdatedState(visiblePhotos)

    // Lightweight targeted 128KB EXIF probe ONLY for time-based burst candidates (keyed by stable photo keys, batched commits)
    LaunchedEffect(
        enableBurstStacking || comparePicking != null || compareActive != null,
        burstDetectionMode,
        visiblePhotoKeys,
        isInspection
    ) {
        if (isInspection) return@LaunchedEffect
        if (!enableBurstStacking && comparePicking == null && compareActive == null) return@LaunchedEffect
        if (burstDetectionMode != BurstDetectionMode.STRICT_BURST_ONLY) return@LaunchedEffect
        val candidates = BurstTimeGrouper.findBurstExifProbeCandidates(latestVisiblePhotos)
        val pendingHints = HashMap<String, BurstExifHint>()
        for (photo in candidates) {
            if (burstExifHints.containsKey(photo.key) || pendingHints.containsKey(photo.key)) continue
            val meta = OtgThumbnailLoader.getCachedMetadata(photo)
                ?: OtgThumbnailLoader.loadPhotoMetadata(view.context, photo)
            if (meta != null) {
                pendingHints[photo.key] = BurstExifHint(
                    isContinuousBurst = meta.isContinuousBurst,
                    sequenceNumber = meta.burstSequenceNumber
                )
                if (pendingHints.size >= 8) {
                    burstExifHints.putAll(pendingHints)
                    pendingHints.clear()
                }
            }
        }
        if (pendingHints.isNotEmpty()) {
            burstExifHints.putAll(pendingHints)
        }
    }

    // Stage 1: Zero-OTG background dHash & MediaPipe Face Landmarker scoring from locally cached MPF/thumbnails.
    // Decoupled from burstExifHints.size so EXIF probes NEVER cancel/restart MediaPipe; commits batched every 8 photos.
    LaunchedEffect(
        enableBurstStacking,
        enableBurstAutoScoring,
        burstDetectionMode,
        visiblePhotoKeys,
        isInspection
    ) {
        if (isInspection || !enableBurstStacking) return@LaunchedEffect
        val candidates = BurstTimeGrouper.findBurstExifProbeCandidates(latestVisiblePhotos, maxCandidates = 64)
        if (candidates.isEmpty()) return@LaunchedEffect

        // Run up to 3 gentle passes so thumbnails that finish caching shortly after grid mount get picked up
        val passDelays = longArrayOf(0L, 900L, 2200L)
        for (passIdx in passDelays.indices) {
            if (passDelays[passIdx] > 0L) delay(passDelays[passIdx])
            var anyMissingCache = false
            val pendingHashes = HashMap<String, Long>()
            val pendingEvals = HashMap<String, RawPortraitEvaluation>()
            for (photo in candidates) {
                val cachedFile = withContext(Dispatchers.IO) {
                    OtgThumbnailLoader.getCachedPreviewFile(view.context, photo)
                }
                if (cachedFile == null) {
                    anyMissingCache = true
                    continue
                }
                if (!burstDHashes.containsKey(photo.key) && !pendingHashes.containsKey(photo.key)) {
                    val hash = withContext(Dispatchers.Default) {
                        BurstGrouper.computeDHashFromFile(cachedFile)
                    }
                    if (hash != null) {
                        pendingHashes[photo.key] = hash
                    }
                }
                if (enableBurstAutoScoring &&
                    !rawPortraitEvals.containsKey(photo.key) &&
                    !pendingEvals.containsKey(photo.key)
                ) {
                    val eval = PortraitQualityScorer.evaluateFromCachedPreview(
                        context = view.context,
                        photo = photo,
                        cachedMetadata = OtgThumbnailLoader.getCachedMetadata(photo)
                    )
                    if (eval != null) {
                        pendingEvals[photo.key] = eval
                    }
                }
                if (pendingHashes.size >= 8) {
                    burstDHashes.putAll(pendingHashes)
                    pendingHashes.clear()
                }
                if (pendingEvals.size >= 8) {
                    rawPortraitEvals.putAll(pendingEvals)
                    pendingEvals.clear()
                }
            }
            if (pendingHashes.isNotEmpty()) {
                burstDHashes.putAll(pendingHashes)
            }
            if (pendingEvals.isNotEmpty()) {
                rawPortraitEvals.putAll(pendingEvals)
            }
            if (!anyMissingCache) break
        }
    }

    // Effective picking anchor spans pre-fold (behind solid black fullscreen curtain), active PickingSecond,
    // and the first 360ms of Compare fly-in so bursts are ALREADY expanded before fold & never flash back on Photo B tap!
    val effectiveComparePickingKey = comparePicking?.anchorPhotoKey
        ?: preparingCompareAnchorKey
        ?: frozenCompareGridAnchorKey

    LaunchedEffect(compareActive) {
        if (compareActive != null) {
            preparingCompareAnchorKey = null
            if (frozenCompareGridAnchorKey != null || openBurstGroupId != null) {
                delay(380L)
                frozenCompareGridAnchorKey = null
                if (!isComparePreparingBurstExit) {
                    openBurstGroupId = null
                    burstFocusProgress = 0f
                }
            }
        } else {
            frozenCompareGridAnchorKey = null
            compareExitUnderlayPreviewKey = null
            isComparePreparingBurstExit = false
        }
    }

    val compareBurstBadges by remember(
        visiblePhotos,
        effectiveComparePickingKey,
        burstDetectionMode,
        burstExifHints.size,
        burstDHashes.size
    ) {
        derivedStateOf {
            if (effectiveComparePickingKey != null) {
                BurstGrouper.detectFusedBurstGroups(
                    photos = visiblePhotos,
                    mode = burstDetectionMode,
                    exifHints = burstExifHints.toMap(),
                    dHashes = burstDHashes.toMap()
                )
            } else {
                emptyMap()
            }
        }
    }

    // Synchronize system status/navigation bar icon appearance with active theme, dark viewer, compare, and burst scrim
    val isBurstDarkActive by remember {
        derivedStateOf { openBurstGroupId != null && burstFocusProgress > 0.35f }
    }
    if (!isInspection) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            val useDarkIcons = !isDarkTheme && !isPreviewDarkActive && !isCompareDarkActive && !isBurstDarkActive
            controller.isAppearanceLightStatusBars = useDarkIcons
            controller.isAppearanceLightNavigationBars = useDarkIcons
        }
    }

    val contentStage = resolveMainContentStage(
        hasSource = state.hasSource,
        isScanning = state.isScanning,
        hasVisiblePhotos = visiblePhotos.isNotEmpty()
    )

    val isGridScrolled by remember(contentStage) {
        derivedStateOf {
            contentStage == MainContentStage.PHOTO_GRID &&
                (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 8)
        }
    }

    val gridBottomPadding by animateDpAsState(
        targetValue = if (showBottomPill) 116.dp else 104.dp,
        animationSpec = ExpressiveMotion.SpatialDpDefault,
        label = "gridBottom"
    )

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        onClearMessage()
    }

    LaunchedEffect(fallbackRecommendationEvents) {
        fallbackRecommendationEvents.collect {
            val result = snackbarHostState.showSnackbar(
                message = view.context.getString(R.string.snack_otg_unstable),
                actionLabel = view.context.getString(R.string.snack_otg_enable_action),
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                onEnableUsbDirectDriveFromRecommendation()
            }
        }
    }

    LaunchedEffect(xmpWriteFailureEvents) {
        xmpWriteFailureEvents.collect { event ->
            val result = snackbarHostState.showSnackbar(
                message = view.context.getString(R.string.snack_xmp_local_write_failed, event.detail),
                actionLabel = view.context.getString(R.string.common_retry),
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                onRetryFailedXmpWrites()
            } else {
                onDiscardFailedXmpRetries()
            }
        }
    }

    var showCardWritingPill by remember { mutableStateOf(false) }
    LaunchedEffect(state.isCardWriting) {
        if (state.isCardWriting) {
            showCardWritingPill = true
        } else if (showCardWritingPill) {
            delay(320L)
            showCardWritingPill = false
        }
    }

    val effectivePreviewKey = state.previewPhotoKey ?: compareExitUnderlayPreviewKey
    val showPreview = effectivePreviewKey != null && visiblePhotos.isNotEmpty()
    val isPreviewPreMountedUnderCompare = state.previewPhotoKey == null && compareExitUnderlayPreviewKey != null

    // Track preview open sessions synchronously so promoting compareExitUnderlayPreviewKey -> previewPhotoKey
    // keeps the exact same FullScreenPreviewOverlay alive with ZERO remount or Hero restart!
    val previewSessionTracker = remember {
        object {
            var showing = false
            var id = 0
        }
    }
    if (showPreview && !previewSessionTracker.showing) {
        previewSessionTracker.id += 1
    }
    previewSessionTracker.showing = showPreview
    val previewSessionId = previewSessionTracker.id

    LaunchedEffect(showPreview, compareActive) {
        if (!showPreview) {
            hiddenGridPhotoKey = null
            isPreviewDarkActive = false
        }
        if (compareActive == null) {
            isCompareDarkActive = false
        }
    }

    // True Predictive Back while picking Photo B: tracks live swipe progress on anchor dock & prompt bar,
    // and expands Photo A directly out of the left-edge anchor dock back into fullscreen on commit
    PredictiveBackHandler(enabled = comparePicking != null) { progressFlow ->
        comparePickingBackReboundJob?.cancel()
        try {
            progressFlow.collect { backEvent ->
                comparePickingBackProgress = backEvent.progress.coerceIn(0f, 1f)
            }
            previewReturnFromDockRect = compareAnchorDockRect
            comparePickingBackProgress = 0f
            onCancelComparePicking()
        } catch (_: CancellationException) {
            val startP = comparePickingBackProgress
            comparePickingBackReboundJob = screenScope.launch {
                val rebound = Animatable(startP)
                rebound.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ) {
                    comparePickingBackProgress = value
                }
            }
        }
    }

    // Top-level peer 3-tab state: 0 = 选片, 1 = A7C 插件, 2 = 设置
    // AnimatedContent + SaveableStateHolder avoids flashing intermediate Page 1 when jumping directly between 选片 and 设置
    var activeTab by rememberSaveable { mutableIntStateOf(0) }
    var isSettingsInSubPage by remember { mutableStateOf(false) }
    LaunchedEffect(activeTab) {
        if (activeTab != 2) isSettingsInSubPage = false
    }

    // Root-level snackbar bottom offset adapts to whichever surface is currently on top
    val rootSnackbarBottomPadding by animateDpAsState(
        targetValue = when {
            activeTab == 2 && isSettingsInSubPage -> 16.dp
            showPreview || compareActive != null -> 92.dp
            showBottomPill -> 104.dp
            else -> 92.dp
        },
        animationSpec = ExpressiveMotion.SpatialDpDefault,
        label = "rootSnackbarBottom"
    )

    val tabStateHolder = rememberSaveableStateHolder()
    val allowTopTabSwitch = !showPreview &&
        compareActive == null &&
        comparePicking == null &&
        openBurstGroupId == null &&
        state.selectedKeys.isEmpty() &&
        !showFilterSheet &&
        !showBatchWatermarkSheet &&
        !showCopyToSdSheet &&
        state.pendingDeletePhotos.isEmpty() &&
        !state.isRunningDiagnostics &&
        state.otgHealthState !is OtgHealthUiState.Running &&
        !isSettingsInSubPage &&
        !state.isBusy

    var pluginBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = activeTab != 0 && allowTopTabSwitch && !state.isRunningDiagnostics && !isSettingsInSubPage) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                pluginBackProgress = backEvent.progress.coerceIn(0f, 1f)
            }
            pluginBackProgress = 0f
            activeTab = 0
        } catch (_: CancellationException) {
            pluginBackProgress = 0f
        }
    }

    // Build date-grouped grid sections (pre-expanding bursts behind fullscreen curtain when folding to compare)
    val shouldStackBurstsInGrid = enableBurstStacking && effectiveComparePickingKey == null
    val dateGridSections = remember(
        groupedPhotos,
        shouldStackBurstsInGrid,
        burstDetectionMode,
        burstExifHints.size,
        burstDHashes.size,
        burstScores,
        enableBurstAutoScoring
    ) {
        BurstGrouper.buildDateGridSections(
            dateGroups = groupedPhotos,
            stackBursts = shouldStackBurstsInGrid,
            mode = burstDetectionMode,
            exifHints = burstExifHints.toMap(),
            dHashes = burstDHashes.toMap(),
            scores = burstScores,
            enableAutoScoring = enableBurstAutoScoring
        )
    }

    val activeBurstGroup: BurstGroup? = remember(openBurstGroupId, dateGridSections) {
        val targetId = openBurstGroupId ?: return@remember null
        dateGridSections.asSequence()
            .flatMap { it.items.asSequence() }
            .filterIsInstance<GridDisplayItem.BurstStack>()
            .map { it.group }
            .firstOrNull { it.groupId == targetId }
    }

    // Auto-close burst focus overlay if the group disappears (e.g. deleted down to <2 photos or stacking disabled)
    LaunchedEffect(openBurstGroupId, activeBurstGroup) {
        if (openBurstGroupId != null && activeBurstGroup == null) {
            openBurstGroupId = null
            burstFocusProgress = 0f
        }
    }

    // Stage 2 (On-demand): When user opens a burst group with Original Eye Refine enabled,
    // decode 512x512 1:1 sensor eye patches for the top 2–3 close open-eyed finalists.
    LaunchedEffect(
        openBurstGroupId,
        enableBurstAutoScoring,
        enableBurstOriginalEyeRefine,
        isInspection
    ) {
        val grp = activeBurstGroup
        if (isInspection || grp == null || !enableBurstAutoScoring) {
            isRefiningBurstOriginal = false
            return@LaunchedEffect
        }
        // First ensure all photos in the opened group have Stage 1 scores from cache
        for (photo in grp.photos) {
            if (!rawPortraitEvals.containsKey(photo.key)) {
                val eval = PortraitQualityScorer.evaluateFromCachedPreview(
                    context = view.context,
                    photo = photo,
                    cachedMetadata = OtgThumbnailLoader.getCachedMetadata(photo)
                )
                if (eval != null) {
                    rawPortraitEvals[photo.key] = eval
                }
            }
        }
        if (!enableBurstOriginalEyeRefine) {
            isRefiningBurstOriginal = false
            return@LaunchedEffect
        }
        val groupScores = grp.photos.mapNotNull { p ->
            rawPortraitEvals[p.key]?.let { PortraitQualityScorer.evaluateWithWeights(it, portraitWeights) }
        }
        val finalistKeys = PortraitQualityScorer.selectStage2Finalists(groupScores)
        if (finalistKeys.isEmpty()) {
            isRefiningBurstOriginal = false
            return@LaunchedEffect
        }
        isRefiningBurstOriginal = true
        try {
            val stage1Snapshot = LinkedHashMap<String, RawPortraitEvaluation>()
            val stage2RawMap = LinkedHashMap<String, Float>()
            for (key in finalistKeys) {
                val photo = grp.photos.firstOrNull { it.key == key } ?: continue
                val raw = rawPortraitEvals[key] ?: continue
                stage1Snapshot[key] = raw
                val measured = PortraitQualityScorer.measureOriginalEyeSharpness(view.context, photo, raw)
                if (measured != null) {
                    stage2RawMap[key] = measured
                }
            }
            // Commit calibrated Stage 2 scores atomically so crown never jumps mid-refinement or inverts against unrefined frames
            val calibrated = PortraitQualityScorer.calibrateStage2Finalists(
                stage1Finalists = stage1Snapshot,
                rawStage2Sharpness = stage2RawMap
            )
            if (calibrated.isNotEmpty()) {
                rawPortraitEvals.putAll(calibrated)
            }
        } finally {
            isRefiningBurstOriginal = false
        }
    }

    // Ensure target grid item is scrolled comfortably into view so hero close always lands on-slot
    val alignGridToPhoto: suspend (String) -> Unit = { photoKey ->
        val gridIdx = findGridItemIndex(dateGridSections, photoKey)
        if (gridIdx >= 0 && rootSize.height > 0) {
            val safeTopPx = with(density) {
                (statusBarTop + GRID_TOP_SPACER_HEIGHT + 12.dp).toPx()
            }
            val safeBottomPx = rootSize.height - with(density) { 48.dp.toPx() }
            val currentBounds = photoBoundsMap[photoKey]
            val alreadyComfortablyVisible = currentBounds != null &&
                currentBounds.top >= safeTopPx &&
                currentBounds.bottom <= safeBottomPx
            if (!alreadyComfortablyVisible) {
                val centerOffset = -((rootSize.height * 0.34f).roundToInt())
                gridState.scrollToItem(index = gridIdx, scrollOffset = centerOffset)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .onGloballyPositioned { coords ->
                rootOffset = coords.positionInRoot()
                rootSize = coords.size
            }
    ) {
        // Primary home layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val bp = maxOf(burstFocusProgress, remoteOverlayProgressState.floatValue).coerceIn(0f, 1f)
                    if (bp > 0.001f) {
                        val sinkScale = lerpFloat(1f, 0.94f, bp)
                        scaleX = sinkScale
                        scaleY = sinkScale
                    }
                }
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                contentWindowInsets = WindowInsets(0, 0, 0, 0)
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            val forward = targetState > initialState
                            val enterSlide = slideInHorizontally(
                                initialOffsetX = { fullWidth ->
                                    val delta = (fullWidth * 0.14f).roundToInt()
                                    if (forward) delta else -delta
                                },
                                animationSpec = ExpressiveMotion.SpatialIntOffset
                            ) + fadeIn(tween(220, easing = EmphasizedDecelerate))
                            val exitSlide = slideOutHorizontally(
                                targetOffsetX = { fullWidth ->
                                    val delta = (fullWidth * 0.10f).roundToInt()
                                    if (forward) -delta else delta
                                },
                                animationSpec = tween(150, easing = EmphasizedAccelerate)
                            ) + fadeOut(tween(130, easing = EmphasizedAccelerate))
                            (enterSlide togetherWith exitSlide).using(SizeTransform(clip = false))
                        },
                        label = "topLevelTabContent",
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (activeTab != 0 && pluginBackProgress > 0.001f && rootSize.width > 0) {
                                    translationX = rootSize.width * 0.08f * pluginBackProgress
                                }
                            }
                    ) { pageIndex ->
                        tabStateHolder.SaveableStateProvider(key = "cardpick_tab_$pageIndex") {
                        if (pageIndex == 0) {
                            Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = contentStage,
                        transitionSpec = {
                            (fadeIn(tween(260, easing = EmphasizedDecelerate)) +
                                scaleIn(
                                    initialScale = 0.98f,
                                    animationSpec = tween(260, easing = EmphasizedDecelerate)
                                )) togetherWith
                                fadeOut(tween(180, easing = EmphasizedAccelerate))
                        },
                        label = "mainContentStage",
                        modifier = Modifier.fillMaxSize()
                    ) { stage ->
                        when (stage) {
                            MainContentStage.NO_SOURCE -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = statusBarTop)
                                ) {
                                    EmptySdCardView(
                                        hasAllFilesAccess = state.hasAllFilesAccess,
                                        isDirectDriveEnabled = state.settings.enableUsbDirectDrive,
                                        usbDirectEmptyStatus = state.usbDirectEmptyStatus,
                                        usbDirectFailureReason = state.usbDirectFailureReason,
                                        onRequestAllFilesAccess = onRequestAllFilesAccess,
                                        onRefresh = onRefresh,
                                        onRetryUsbDirect = onRetryUsbDirect,
                                        onSwitchToSystemMount = onSwitchToSystemMount,
                                        onPickDirectory = onPickDirectory
                                    )
                                }
                            }

                            MainContentStage.SCANNING -> {
                                val cardPickColors = LocalCardPickColors.current
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = statusBarTop),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(32.dp),
                                        color = cardPickColors.floatingCardSurface,
                                        border = cardPickColors.floatingCardBorder,
                                        tonalElevation = 0.dp,
                                        shadowElevation = if (cardPickColors.isDark) 8.dp else 4.dp,
                                        modifier = Modifier.padding(24.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 40.dp, vertical = 32.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            ExpressiveWavyLoadingIndicator(
                                                size = 76.dp,
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                indicatorColor = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(Modifier.height(20.dp))
                                            Text(
                                                text = stringResource(R.string.scanning_sd_card),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }

                            MainContentStage.EMPTY_FILTERED -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = statusBarTop + GRID_TOP_SPACER_HEIGHT),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PhotoLibrary,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(48.dp)
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        val hasActiveFilter = state.allPhotos.isNotEmpty() && state.hasActiveFilters
                                        Text(
                                            text = when {
                                                state.allPhotos.isEmpty() -> stringResource(R.string.empty_no_jpg)
                                                state.hasActiveFilters -> stringResource(R.string.empty_no_matching_photos)
                                                else -> stringResource(R.string.empty_no_photos)
                                            },
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(16.dp))
                                        if (hasActiveFilter) {
                                            FilledTonalButton(
                                                onClick = onResetFilters,
                                                shape = CircleShape
                                            ) {
                                                Text(stringResource(R.string.action_show_all))
                                            }
                                        } else {
                                            FilledTonalButton(onClick = onPickDirectory, shape = CircleShape) {
                                                Text(stringResource(R.string.action_change_folder))
                                            }
                                        }
                                    }
                                }
                            }

                            MainContentStage.PHOTO_GRID -> {
                                DateGroupedPhotoGrid(
                                    gridState = gridState,
                                    gridColumns = state.settings.safeGridColumns,
                                    folderName = state.folderName,
                                    visibleCount = visiblePhotos.size,
                                    sections = dateGridSections,
                                    selectedKeys = state.selectedKeys,
                                    showRatingBadges = state.settings.enableRatingTools,
                                    autoScoringEnabled = enableBurstAutoScoring,
                                    burstScores = burstScores,
                                    hiddenPhotoKey = hiddenGridPhotoKey,
                                    compareAnchorPhotoKey = effectiveComparePickingKey,
                                    compareBurstBadges = compareBurstBadges,
                                    rootOffset = rootOffset,
                                    statusBarTop = statusBarTop,
                                    bottomPadding = gridBottomPadding.coerceAtLeast(0.dp),
                                    onPhotoBoundsChanged = { key, rect -> photoBoundsMap[key] = rect },
                                    onPhotoBoundsDisposed = { key -> photoBoundsMap.remove(key) },
                                    onPhotoAspectRatio = { key, ratio -> photoAspectRatios[key] = ratio },
                                    onPhotoClick = { photo ->
                                        if (comparePicking != null) {
                                            if (photo.key != comparePicking.anchorPhotoKey) {
                                                // Freeze picking-mode grid visuals during Compare fly-in so selection rings never flash back for 1 frame
                                                frozenCompareGridAnchorKey = comparePicking.anchorPhotoKey
                                                compareSecondStartRect = photoBoundsMap[photo.key]
                                                onSelectCompareSecond(photo.key)
                                            }
                                        } else {
                                            // Hide grid slot synchronously before Hero mounts to eliminate 1-frame double image
                                            hiddenGridPhotoKey = photo.key
                                            onOpenPreview(photo.key)
                                        }
                                    },
                                    onBurstStackClick = { burstGroup, stackRect ->
                                        openBurstSourceRect = stackRect
                                        openBurstGroupId = burstGroup.groupId
                                    },
                                    onToggleSelect = { photo ->
                                        if (comparePicking == null) {
                                            onToggleSelect(photo.key)
                                        }
                                    },
                                    onToggleSelectBurstGroup = { burstGroup ->
                                        if (comparePicking == null) {
                                            onToggleSelectPhotos(burstGroup.photos)
                                        }
                                    },
                                    onToggleGroup = { grp ->
                                        if (comparePicking == null) {
                                            onToggleGroup(grp)
                                        }
                                    }
                                )
                            }
                        }
                    }



                    // Seamless edge-to-edge progressive top gradient scrim (static Brush + deferred graphicsLayer alpha)
                    val topScrimIntensity = animateFloatAsState(
                        targetValue = if (isGridScrolled) 1f else 0.30f,
                        animationSpec = tween(260, easing = EmphasizedDecelerate),
                        label = "page0TopScrimIntensity"
                    )
                    val topSurfaceColor = MaterialTheme.colorScheme.surface
                    val topScrimBrush = remember(topSurfaceColor) {
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to topSurfaceColor.copy(alpha = 0.94f),
                                0.30f to topSurfaceColor.copy(alpha = 0.78f),
                                0.56f to topSurfaceColor.copy(alpha = 0.44f),
                                0.78f to topSurfaceColor.copy(alpha = 0.14f),
                                1.00f to Color.Transparent
                            )
                        )
                    }
                    AnimatedVisibility(
                        visible = state.hasSource && !state.isScanning,
                        enter = fadeIn(tween(220, easing = EmphasizedDecelerate)),
                        exit = fadeOut(tween(150)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(statusBarTop + PAGE0_TOOLBAR_HEIGHT + 38.dp)
                                    .graphicsLayer {
                                        alpha = topScrimIntensity.value.coerceIn(0f, 1f)
                                    }
                                    .background(topScrimBrush)
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .statusBarsPadding()
                                    .height(PAGE0_TOOLBAR_HEIGHT)
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = effectiveComparePickingKey != null,
                                    transitionSpec = {
                                        (scaleIn(
                                            initialScale = 0.92f,
                                            animationSpec = ExpressiveMotion.SpatialFast
                                        ) + slideInVertically(
                                            initialOffsetY = { -it / 4 },
                                            animationSpec = ExpressiveMotion.SpatialIntOffset
                                        ) + fadeIn(tween(170, delayMillis = 50, easing = EmphasizedDecelerate))) togetherWith
                                            (scaleOut(
                                                targetScale = 0.94f,
                                                animationSpec = tween(110, easing = EmphasizedAccelerate)
                                            ) + fadeOut(tween(90, easing = EmphasizedAccelerate)))
                                    },
                                    label = "topFloatingBarCompareMorph"
                                ) { isPickingCompare ->
                                    val activeAnchorKey = effectiveComparePickingKey
                                    if (isPickingCompare && activeAnchorKey != null) {
                                        ComparePickingPromptBar(
                                            hasSameBurstHint = compareBurstBadges[activeAnchorKey] != null,
                                            hasAnyBurstHint = compareBurstBadges.isNotEmpty(),
                                            onCancel = {
                                                previewReturnFromDockRect = compareAnchorDockRect
                                                comparePickingBackProgress = 0f
                                                onCancelComparePicking()
                                            },
                                            modifier = Modifier.graphicsLayer {
                                                alpha = (1f - comparePickingBackProgress * 1.4f).coerceIn(0f, 1f)
                                            }
                                        )
                                    } else {
                                        FloatingFilterAndSelectRow(
                                            importFilter = state.importFilter,
                                            enableRatingTools = state.settings.enableRatingTools,
                                            flagFilter = state.flagFilter,
                                            selectedStarFilters = state.selectedStarFilters,
                                            allSelected = visiblePhotos.isNotEmpty() &&
                                                visiblePhotos.all { it.key in state.selectedKeys },
                                            hasVisiblePhotos = visiblePhotos.isNotEmpty(),
                                            isScanning = state.isScanning,
                                            isScrolled = isGridScrolled,
                                            onOpenFilterSheet = { showFilterSheet = true },
                                            onToggleSelectAll = onToggleSelectAll,
                                            onRefresh = onRefresh
                                        )
                                    }
                                }
                            }
                        }
                    }

                            }
                        } else if (pageIndex == 1) {
                            PluginToolboxScreen(
                                snapshot = state.pluginSnapshot,
                                firmwareDetection = state.pluginFirmwareDetection,
                                confirmedChannel = state.pluginConfirmedChannel,
                                pendingFirmwareConfirm = state.pluginPendingFirmwareConfirm,
                                pendingOptionalSafetyAction = state.pluginPendingOptionalSafetyAction,
                                universalZvcPacks = state.pluginUniversalZvcPacks,
                                hasAllFilesAccess = state.hasAllFilesAccess,
                                isDirectDriveEnabled = state.settings.enableUsbDirectDrive,
                                usbDirectEmptyStatus = state.usbDirectEmptyStatus,
                                usbDirectFailureReason = state.usbDirectFailureReason,
                                isLoading = state.isLoadingPluginCard,
                                isBusy = state.isPluginBusy,
                                busyLabel = state.pluginBusyLabel,
                                remoteRelease = state.remotePluginRelease,
                                isCheckingUpdate = state.isCheckingPluginUpdate,
                                updateError = state.pluginUpdateError,
                                localRecordedTag = state.pluginLocalRecordedTag,
                                backupMeta = state.pluginBackupMeta,
                                isChecksumMirrorConfirmed = state.pluginChecksumMirrorConfirmed,
                                modComparison = state.pluginModComparison,
                                pendingUpdatePlan = state.pluginPendingUpdatePlan,
                                experimentalModNotices = state.experimentalModNotices,
                                activeExperimentalModNotice = state.activeExperimentalModNotice,
                                isLoadingExperimentalNotice = state.isLoadingExperimentalNotice,
                                assetLibraryScan = state.assetLibraryScan,
                                isLoadingAssetLibrary = state.isLoadingAssetLibrary,
                                storageScanState = state.storageScanState,
                                safeCleanPhase = state.safeCleanPhase,
                                deleteLockedFilesOnClean = state.deleteLockedFilesOnClean,
                                isGlobalBusy = state.isBusy,
                                isGlobalScanning = state.isScanning,
                                isRunningDiagnostics = state.isRunningDiagnostics,
                                topPadding = statusBarTop,
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onPickDirectory = onPickDirectory,
                                onRefresh = {
                                    if (state.hasSource) onRefreshPluginCard() else onRefresh()
                                },
                                onRetryUsbDirect = onRetryUsbDirect,
                                onSwitchToSystemMount = onSwitchToSystemMount,
                                onToggleSafeMode = onToggleA7cSafeMode,
                                onCreateMissingDirs = onCreateMissingPluginDirs,
                                onCheckUpdate = onCheckPluginUpdate,
                                onConfirmMirrorChecksum = onConfirmMirrorChecksum,
                                onInstallRemoteUpdate = onInstallPluginUpdate,
                                onConfirmPluginUpdatePlan = onConfirmPluginUpdatePlan,
                                onDismissPluginUpdatePlan = onDismissPluginUpdatePlan,
                                onOpenExperimentalModNotice = onOpenExperimentalModNotice,
                                onDismissExperimentalModNotice = onDismissExperimentalModNotice,
                                onInstallExperimentalMod = onInstallExperimentalMod,
                                onConfirmFirmwareChannel = onConfirmFirmwareChannel,
                                onDismissFirmwareConfirm = onDismissFirmwareConfirm,
                                onRequestManualFirmwareChannel = onRequestManualFirmwareChannel,
                                onConfirmOptionalSafetyAction = onConfirmOptionalSafetyAction,
                                onDismissOptionalSafetyAction = onDismissOptionalSafetyAction,
                                onRollbackMods = onRollbackPluginMods,
                                onInstallOnlineZvcPack = onInstallOnlineZvcPack,
                                onUninstallOnlineZvcPack = onUninstallOnlineZvcPack,
                                onLoadAssetLibrary = onLoadAssetLibrary,
                                onBindAssetLibraryTree = onBindAssetLibraryTree,
                                onResetAssetLibraryToDefault = onResetAssetLibraryToDefault,
                                onImportAssetLibraryItems = onImportAssetLibraryItems,
                                onSaveConvertedSoundToLibrary = onSaveConvertedSoundToLibrary,
                                onWriteConvertedSoundToSdCard = onWriteConvertedSoundToSdCard,
                                onImportBinsBatch = onImportPluginBinsBatch,
                                onResolvePickedFileName = onResolvePickedFileName,
                                onImportMod = onImportPluginMod,
                                onDeleteMod = onDeletePluginMod,
                                onImportBin = onImportPluginBin,
                                onRenameBin = onRenamePluginBin,
                                onDeleteBin = onDeletePluginBin,
                                onStartStorageScan = onStartStorageScan,
                                onCancelStorageScan = onCancelStorageScan,
                                onToggleDeleteLockedFiles = onToggleDeleteLockedFiles,
                                onStartSafeCardClean = onStartSafeCardClean,
                                onCancelSafeCardClean = onCancelSafeCardClean,
                                onDismissSafeCleanResult = onDismissSafeCleanResult,
                                onShowMessage = onShowMessage
                            )
                        } else {
                            SettingsScreen(
                                settings = state.settings,
                                folderName = state.folderName,
                                hasSource = state.hasSource,
                                isUsbDirectActive = state.isUsbDirectActive,
                                hasAllFilesAccess = state.hasAllFilesAccess,
                                cacheSizeBytes = state.cacheSizeBytes,
                                onRefreshCacheSize = onRefreshCacheSize,
                                onClearCache = onClearCache,
                                onPickDirectory = onPickDirectory,
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onUpdateSettings = onUpdateSettings,
                                isRunningDiagnostics = state.isRunningDiagnostics,
                                diagProgress = state.diagProgress,
                                diagReport = state.diagReport,
                                diagReportKind = state.diagReportKind,
                                onRunDiagnostics = onRunDiagnostics,
                                onRunUsbRawProbe = onRunUsbRawProbe,
                                onCancelDiagnostics = onCancelDiagnostics,
                                otgHealthState = state.otgHealthState,
                                lastOtgHealthRecord = state.lastOtgHealthRecord,
                                onRunOtgHealthCheck = onRunOtgHealthCheck,
                                onCancelOtgHealthCheck = onCancelOtgHealthCheck,
                                onResetOtgHealthState = onResetOtgHealthState,
                                currentLanguage = currentLanguage,
                                onChangeLanguage = onChangeLanguage,
                                appUpdateState = state.appUpdateState,
                                onCheckAppUpdate = onCheckAppUpdate,
                                onOpenAppUpdateDialog = onOpenAppUpdateDialog,
                                onShowMessage = onShowMessage,
                                onSubPageActiveChanged = { isSettingsInSubPage = it }
                            )
                        }
                        }
                    }

                    // Unified M3 Expressive bottom floating dock: morphs smoothly between 3-tab Nav Dock and Batch Action Pill
                    val showFloatingNav = !showBottomPill && comparePicking == null && !(activeTab == 2 && isSettingsInSubPage)
                    val dockHorizontalPadding by animateDpAsState(
                        targetValue = if (showBottomPill) 14.dp else 20.dp,
                        animationSpec = ExpressiveMotion.SpatialDpDefault,
                        label = "dockHorizontalPadding"
                    )
                    Box(
                        contentAlignment = Alignment.BottomCenter,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = dockHorizontalPadding, vertical = 14.dp)
                    ) {
                        AnimatedVisibility(
                            visible = showFloatingNav,
                            enter = slideInVertically(
                                initialOffsetY = { it + 40 },
                                animationSpec = ExpressiveMotion.SpatialIntOffset
                            ) + fadeIn(tween(180)),
                            exit = slideOutVertically(
                                targetOffsetY = { it + 40 },
                                animationSpec = tween(160, easing = EmphasizedAccelerate)
                            ) + fadeOut(tween(120))
                        ) {
                            val cardPickColors = LocalCardPickColors.current
                            RemoteDropletDockContainer(
                                cameraDetected = remoteCameraDetected,
                                isConnecting = isRemoteCameraConnecting,
                                errorFeedbackTrigger = remoteErrorShakeCount,
                                hideBubbleForOverlay = isRemoteOverlayActive,
                                onBubbleClick = onRemoteBubbleClick,
                                onBubbleBoundsChanged = { remoteBubbleBounds = it },
                                previewEntryFlashAlpha = remotePreviewEntryFlashAlpha,
                                previewRingProgress = remotePreviewRingProgress
                            ) {
                                ExpressiveFloatingNavDock(
                                    destinations = listOf(
                                        ExpressiveNavDestination(
                                            label = stringResource(R.string.nav_photos),
                                            icon = Icons.Rounded.PhotoLibrary,
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                        ExpressiveNavDestination(
                                            label = stringResource(R.string.nav_plugins),
                                            icon = Icons.Rounded.Extension,
                                            selectedContainerColor = cardPickColors.emerald.container,
                                            selectedContentColor = cardPickColors.emerald.onContainer
                                        ),
                                        ExpressiveNavDestination(
                                            label = stringResource(R.string.nav_settings),
                                            icon = Icons.Rounded.Settings,
                                            selectedContainerColor = cardPickColors.amber.container,
                                            selectedContentColor = cardPickColors.amber.onContainer
                                        )
                                    ),
                                    selectedIndex = activeTab,
                                    onSelect = { targetPage ->
                                        if (allowTopTabSwitch) {
                                            activeTab = targetPage
                                        }
                                    }
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = showBottomPill,
                            enter = slideInVertically(
                                initialOffsetY = { it + 48 },
                                animationSpec = ExpressiveMotion.SpatialIntOffset
                            ) + fadeIn(tween(200)),
                            exit = slideOutVertically(
                                targetOffsetY = { it + 48 },
                                animationSpec = tween(200, easing = EmphasizedAccelerate)
                            ) + fadeOut(tween(160))
                        ) {
                            FloatingActionPillBar(
                                selectedCount = state.selectedKeys.size,
                                isImporting = state.isImporting,
                                importCompleted = state.importCompleted,
                                importTotal = state.importTotal,
                                isDeleting = state.isDeleting,
                                deleteCompleted = state.deleteCompleted,
                                deleteTotal = state.deleteTotal,
                                isCopyingToSd = state.isCopyingToSd,
                                copyCompleted = state.copyToSdCompleted,
                                copyTotal = state.copyToSdTotal,
                                isCopySheetOpen = showCopyToSdSheet,
                                onClear = onClearSelection,
                                onDelete = onRequestDeleteSelected,
                                onWatermarkExport = { showBatchWatermarkSheet = true },
                                onImport = onImportSelected,
                                onOpenCopyToSdSheet = {
                                    onPrepareCopyToSd()
                                    showCopyToSdSheet = true
                                },
                                onCancelCopyToSd = onCancelCopyToSd
                            )
                        }
                    }
                }
            }

        }

        // Phase 3: Burst focus fly-out overlay (background sinks & dims, burst photos fly out from stack card)
        if (activeBurstGroup != null) {
            BurstFocusOverlay(
                group = activeBurstGroup,
                sourceRect = openBurstSourceRect,
                rootOffset = rootOffset,
                rootSize = rootSize,
                scores = burstScores,
                autoScoringEnabled = enableBurstAutoScoring,
                isRefiningOriginal = isRefiningBurstOriginal,
                selectedKeys = state.selectedKeys,
                showRatingBadges = state.settings.enableRatingTools,
                hiddenPhotoKey = hiddenGridPhotoKey,
                onProgressChanged = { p -> burstFocusProgress = p },
                onPhotoBoundsChanged = { key, rect -> burstPhotoBoundsMap[key] = rect },
                onPhotoAspectRatio = { key, ratio -> photoAspectRatios[key] = ratio },
                onOpenPhotoFullscreen = { photo ->
                    hiddenGridPhotoKey = photo.key
                    onOpenPreview(photo.key)
                },
                onComparePair = { topKey, bottomKey ->
                    compareAnchorDockRect = burstPhotoBoundsMap[topKey] ?: openBurstSourceRect
                    compareSecondStartRect = burstPhotoBoundsMap[bottomKey] ?: openBurstSourceRect
                    val originBurstId = activeBurstGroup.groupId
                    val burstScopedKeys = activeBurstGroup.photos.map { it.key }
                    // Keep BurstFocusOverlay dark backdrop alive during Compare's 320ms fly-in (zero 1-frame Grid flash!)
                    isComparePreparingBurstExit = false
                    onStartComparePair(topKey, bottomKey, CompareOrigin.FROM_BURST, originBurstId, burstScopedKeys)
                },
                onToggleSelect = onToggleSelect,
                onToggleSelectAllInGroup = onToggleSelectPhotos,
                onDismissFinished = {
                    openBurstGroupId = null
                    burstFocusProgress = 0f
                    skipNextBurstOpenAnim = false
                    burstPhotoBoundsMap.clear()
                },
                skipOpenAnim = skipNextBurstOpenAnim,
                backHandlerEnabled = compareActive == null && !showPreview
            )
        }

        // True one-shot shared-bounds hero preview overlay (session-keyed so deleting or exiting Compare never restarts Hero)
        if (showPreview) {
            val initialIndex = remember(previewSessionId) {
                visiblePhotos.indexOfFirst { it.key == effectivePreviewKey }.coerceAtLeast(0)
            }
            val skipHeroForSession = remember(previewSessionId) { isPreviewPreMountedUnderCompare }
            key(previewSessionId) {
                FullScreenPreviewOverlay(
                    photos = visiblePhotos,
                    initialIndex = initialIndex,
                    rootSize = rootSize,
                    lookupPhotoBounds = { photoKey ->
                        if (activeBurstGroup != null) burstPhotoBoundsMap[photoKey] else photoBoundsMap[photoKey]
                    },
                    isBurstCardPhoto = { photoKey ->
                        activeBurstGroup?.photos?.any { it.key == photoKey } == true
                    },
                    lookupPhotoAspect = { photoKey -> photoAspectRatios[photoKey] },
                    onUpdatePhotoAspect = { photoKey, ratio -> photoAspectRatios[photoKey] = ratio },
                    onHiddenGridPhotoChanged = { hiddenKey -> hiddenGridPhotoKey = hiddenKey },
                    onEnsureGridPhotoVisible = { photoKey ->
                        if (activeBurstGroup == null) {
                            alignGridToPhoto(photoKey)
                        }
                    },
                    onDarkBackdropChanged = { dark -> isPreviewDarkActive = dark },
                    selectedKeys = state.selectedKeys,
                    isImporting = state.isImporting,
                    isDeleting = state.isDeleting,
                    autoLoadOriginal = state.settings.autoLoadOriginal,
                    rotateLandscapeInPortrait = state.settings.rotateLandscapeInPortrait,
                    enableRatingTools = state.settings.enableRatingTools,
                    enableQuickOneTapRating = state.settings.enableQuickOneTapRating,
                    quickRatingStar = state.settings.quickRatingStar,
                    autoAdvanceAfterRating = state.settings.autoAdvanceAfterRating,
                    focusPointDisplayMode = state.settings.focusPointDisplayMode,
                    watermarkPreviewStyle = state.settings.watermarkPreviewStyle,
                    watermarkExportMode = state.settings.watermarkExportMode,
                    watermarkExportResolution = state.settings.watermarkExportResolution,
                    watermarkLookNameLanguage = state.settings.watermarkLookNameLanguage,
                    resolveLookMatch = resolveLookMatch,
                    volumeNavigateEvents = volumeNavigateEvents,
                    onToggleRotateLandscape = onToggleRotateLandscape,
                    onSetRating = onSetRating,
                    onToggleFlag = onToggleFlag,
                    onToggleSelect = onToggleSelect,
                    onImportSingle = onImportSingle,
                    onExportSingleWithWatermark = onExportSingleWithWatermark,
                    onDeleteSingle = onRequestDeleteSingle,
                    onShowMessage = onShowMessage,
                    canCompare = visiblePhotos.size >= 2,
                    onPrepareCompareFold = { photoKey ->
                        // Pre-expand bursts & switch sticky bar behind the opaque black curtain BEFORE fold starts!
                        preparingCompareAnchorKey = photoKey
                    },
                    onStartCompare = { photoKey ->
                        previewReturnFromDockRect = null
                        onStartCompareFromPreview(photoKey)
                        preparingCompareAnchorKey = null
                    },
                    onClose = {
                        previewReturnFromDockRect = null
                        preparingCompareAnchorKey = null
                        compareExitUnderlayPreviewKey = null
                        onClosePreview()
                    },
                    initialOpenRectOverride = previewReturnFromDockRect,
                    skipOpenHero = skipHeroForSession,
                    backHandlerEnabled = compareActive == null
                )
            }
        }

        // Left-edge folded Photo A anchor dock during grid compare-picking
        if (comparePicking != null && !showPreview) {
            val anchorPhoto = visiblePhotos.firstOrNull { it.key == comparePicking.anchorPhotoKey }
                ?: state.allPhotos.firstOrNull { it.key == comparePicking.anchorPhotoKey }
            if (anchorPhoto != null) {
                CompareAnchorEdgeDock(
                    anchorPhoto = anchorPhoto,
                    rootOffset = rootOffset,
                    onAnchorBoundsChanged = { compareAnchorDockRect = it },
                    onCancelToFullscreen = {
                        previewReturnFromDockRect = compareAnchorDockRect
                        comparePickingBackProgress = 0f
                        onCancelComparePicking()
                    },
                    predictiveBackProgress = comparePickingBackProgress,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(top = 24.dp)
                )
            }
        }

        // Dual-photo top/bottom split-screen synchronized comparison overlay
        if (compareActive != null) {
            val allCompareCandidates = visiblePhotos.ifEmpty { state.allPhotos }
            val topPhoto = allCompareCandidates.firstOrNull { it.key == compareActive.topPhotoKey }
                ?: state.allPhotos.firstOrNull { it.key == compareActive.topPhotoKey }
            val bottomPhoto = allCompareCandidates.firstOrNull { it.key == compareActive.bottomPhotoKey }
                ?: state.allPhotos.firstOrNull { it.key == compareActive.bottomPhotoKey }
            if (topPhoto != null && bottomPhoto != null) {
                val resolvedPool = remember(
                    allCompareCandidates,
                    compareActive.scopedPoolKeys
                ) {
                    val lockedKeys = compareActive.scopedPoolKeys
                    if (lockedKeys != null) {
                        val byKey = allCompareCandidates.associateBy { it.key }
                        val scopedPhotos = lockedKeys.mapNotNull { byKey[it] }
                        if (scopedPhotos.size >= 2) {
                            com.cardpick.app.data.CompareCandidatePool(scopedPhotos, isBurstScoped = true)
                        } else {
                            com.cardpick.app.data.CompareCandidatePool(allCompareCandidates, isBurstScoped = false)
                        }
                    } else {
                        com.cardpick.app.data.CompareCandidatePool(allCompareCandidates, isBurstScoped = false)
                    }
                }
                val bottomPoolIdx = resolvedPool.photos.indexOfFirst { it.key == bottomPhoto.key }
                ComparePhotoOverlay(
                    topPhoto = topPhoto,
                    bottomPhoto = bottomPhoto,
                    comparePoolSize = resolvedPool.photos.size,
                    bottomPoolIndex = bottomPoolIdx,
                    isBurstScoped = resolvedPool.isBurstScoped,
                    rootSize = rootSize,
                    topStartRect = compareAnchorDockRect,
                    bottomStartRect = compareSecondStartRect,
                    initialTopAspect = photoAspectRatios[topPhoto.key],
                    initialBottomAspect = photoAspectRatios[bottomPhoto.key],
                    onUpdatePhotoAspect = { photoKey, ratio -> photoAspectRatios[photoKey] = ratio },
                    onDarkBackdropChanged = { dark -> isCompareDarkActive = dark },
                    autoLoadOriginal = state.settings.autoLoadOriginal,
                    enableRatingTools = state.settings.enableRatingTools,
                    showCompareFlagActions = state.settings.showCompareFlagActions,
                    focusPointDisplayMode = state.settings.focusPointDisplayMode,
                    onSetRating = onSetRating,
                    onToggleFlag = onToggleFlag,
                    onSwapPhotos = onSwapComparePhotos,
                    onStepBottomPhoto = onStepCompareBottomPhoto,
                    onShowMessage = onShowMessage,
                    onPrepareExit = { targetKey ->
                        if (compareActive.origin == CompareOrigin.FROM_BURST && compareActive.originBurstGroupId != null) {
                            isComparePreparingBurstExit = true
                            skipNextBurstOpenAnim = true
                            openBurstGroupId = compareActive.originBurstGroupId
                            burstFocusProgress = 1f
                        } else {
                            // Pre-mount Fullscreen at Photo A (skipOpenHero = true) right under Compare so exit reveals it directly!
                            compareExitUnderlayPreviewKey = targetKey
                        }
                    },
                    onCancelPrepareExit = {
                        if (compareActive.origin == CompareOrigin.FROM_BURST) {
                            isComparePreparingBurstExit = false
                            openBurstGroupId = null
                            burstFocusProgress = 0f
                            skipNextBurstOpenAnim = false
                        } else {
                            compareExitUnderlayPreviewKey = null
                        }
                    },
                    onExitToPhoto = { targetKey ->
                        if (compareActive.origin == CompareOrigin.FROM_BURST && compareActive.originBurstGroupId != null) {
                            isComparePreparingBurstExit = true
                            skipNextBurstOpenAnim = true
                            openBurstGroupId = compareActive.originBurstGroupId
                            burstFocusProgress = 1f
                            onExitCompareMode(null)
                        } else {
                            onExitCompareMode(targetKey)
                            compareExitUnderlayPreviewKey = null
                        }
                    }
                )
            }
        }

        // Non-obstructive top anti-unplug writing micro-pill (covers XMP micro-batch, delete, and plugin writes)
        AnimatedVisibility(
            visible = showCardWritingPill,
            enter = fadeIn(tween(150)) + scaleIn(
                initialScale = 0.92f,
                animationSpec = ExpressiveMotion.SpatialFast
            ),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp)
                .zIndex(30f)
        ) {
            CardWritingIndicatorPill(
                darkroomActive = showPreview || compareActive != null || isBurstDarkActive
            )
        }

        // Origin-to-fullscreen Remote Transfer overlay expanding directly out of the split camera bubble
        RemoteOriginContainerOverlay(
            visible = isRemoteOverlayOpen,
            originRect = remoteBubbleBounds,
            rootOffset = rootOffset,
            rootSize = rootSize,
            onActiveChanged = { isRemoteOverlayActive = it },
            onProgressChanged = { remoteOverlayProgressState.floatValue = it },
            onRequestClose = onRequestCloseRemoteOverlay,
            onClosed = onRemoteOverlayClosed,
            content = remoteOverlayContent
        )

        if (remoteErrorDialogBanner != null) {
            RemoteConnectErrorDialog(
                banner = remoteErrorDialogBanner,
                onRetry = onRetryRemoteConnect,
                onDismiss = onDismissRemoteErrorDialog
            )
        }

        // Root-level M3 Expressive floating capsule SnackbarHost: always visible above Grid, FullScreen Preview, and Settings
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = rootSnackbarBottomPadding.coerceAtLeast(0.dp))
        ) { data ->
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                ExpressiveCapsuleSnackbar(snackbarData = data)
            }
        }

        if (state.pendingDeletePhotos.isNotEmpty()) {
            DeleteConfirmDialog(
                photos = state.pendingDeletePhotos,
                linkedDeleteRelated = state.settings.linkedDeleteRelated,
                hasSonyAvfInfo = state.hasSonyAvfInfo,
                onConfirm = onConfirmDelete,
                onDismiss = onDismissDeleteDialog
            )
        }

        if (showFilterSheet) {
            FilterBottomSheet(
                importFilter = state.importFilter,
                enableRatingTools = state.settings.enableRatingTools,
                flagFilter = state.flagFilter,
                selectedStarFilters = state.selectedStarFilters,
                availableLooks = state.availableLooks,
                selectedLookFilter = state.selectedLookFilter,
                visibleCount = state.visiblePhotos.size,
                totalCount = state.allPhotos.size,
                hasActiveFilters = state.hasActiveFilters,
                onSetImportFilter = onSetImportFilter,
                onToggleFlagFilter = onToggleFlagFilter,
                onToggleStarFilter = onToggleStarFilter,
                onSetLookFilter = onSetLookFilter,
                onResetFilters = onResetFilters,
                onDismiss = { showFilterSheet = false }
            )
        }

        if (showBatchWatermarkSheet && state.selectedKeys.isNotEmpty()) {
            WatermarkExportPickerSheet(
                photoCount = state.selectedKeys.size,
                initialStyle = state.settings.watermarkPreviewStyle,
                exportMode = state.settings.watermarkExportMode,
                resolution = state.settings.watermarkExportResolution,
                onDismiss = { showBatchWatermarkSheet = false },
                onConfirm = { style ->
                    showBatchWatermarkSheet = false
                    onExportSelectedWithWatermark(style)
                }
            )
        }

        if (showCopyToSdSheet && state.selectedKeys.isNotEmpty()) {
            val selectedPhotos = remember(state.allPhotos, state.selectedKeys) {
                state.allPhotos.filter { it.key in state.selectedKeys }
            }
            SdCardCopySheet(
                selectedPhotos = selectedPhotos,
                preflight = state.sdCopyPreflight,
                isBusy = state.isBusy,
                onDismiss = { showCopyToSdSheet = false },
                onReauthorizeSafRoot = onPickDirectory,
                onStartCopy = { options ->
                    showCopyToSdSheet = false
                    onStartCopySelectedToSd(options)
                }
            )
        }

        if (state.appUpdateState.showDialog &&
            state.pendingDeletePhotos.isEmpty()
        ) {
            val updateContext = LocalContext.current
            val openUnknownSources: () -> Unit = {
                runCatching {
                    updateContext.startActivity(com.cardpick.app.data.AppUpdater.buildUnknownSourcesIntent(updateContext))
                }.onFailure { err ->
                    onShowMessage(
                        updateContext.getString(
                            R.string.app_update_err_open_settings,
                            err.message ?: err.javaClass.simpleName
                        )
                    )
                }
            }
            val launchApkInstaller: (java.io.File) -> Unit = { apkFile ->
                runCatching {
                    updateContext.startActivity(com.cardpick.app.data.AppUpdater.buildInstallApkIntent(updateContext, apkFile))
                }.onFailure { err ->
                    onShowMessage(
                        updateContext.getString(
                            R.string.app_update_err_launch_installer,
                            err.message ?: err.javaClass.simpleName
                        )
                    )
                }
            }
            AppUpdateDialog(
                updateState = state.appUpdateState,
                onStartDownload = onStartAppUpdateDownload,
                onCancelDownload = onCancelAppUpdateDownload,
                onRequestInstall = {
                    onRequestInstallAppUpdate(openUnknownSources, launchApkInstaller)
                },
                onOpenPermissionSettings = openUnknownSources,
                onRetryCheck = onCheckAppUpdate,
                onIgnoreVersion = onIgnoreAppUpdate,
                onDismiss = onDismissAppUpdateDialog
            )
        }
    }
}

@Composable
private fun ComparePickingPromptBar(
    hasSameBurstHint: Boolean,
    hasAnyBurstHint: Boolean,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        shadowElevation = 8.dp,
        tonalElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 15.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Compare,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                val promptText = when {
                    hasSameBurstHint -> stringResource(R.string.compare_pick_same_burst)
                    hasAnyBurstHint -> stringResource(R.string.compare_pick_any_burst)
                    else -> stringResource(R.string.compare_pick_second)
                }
                Text(
                    text = promptText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCancel()
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.45f),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.height(34.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun CardWritingIndicatorPill(
    darkroomActive: Boolean,
    modifier: Modifier = Modifier
) {
    val cardPickColors = LocalCardPickColors.current
    val bg = if (darkroomActive) cardPickColors.darkroomCapsuleBg else cardPickColors.snackbarContainer
    val border = if (darkroomActive) {
        BorderStroke(1.dp, cardPickColors.darkroomCapsuleBorder)
    } else {
        BorderStroke(1.dp, cardPickColors.snackbarBorder)
    }
    val fg = if (darkroomActive) cardPickColors.darkroomTextPrimary else cardPickColors.snackbarContent
    val spinnerColor = if (darkroomActive) cardPickColors.darkroomIconNeutral else MaterialTheme.colorScheme.primary
    Surface(
        shape = CircleShape,
        color = bg,
        contentColor = fg,
        border = border,
        tonalElevation = 0.dp,
        shadowElevation = if (darkroomActive || cardPickColors.isDark) 8.dp else 4.dp,
        modifier = modifier.height(34.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = spinnerColor,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = stringResource(R.string.topbar_writing),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun FloatingFilterAndSelectRow(
    importFilter: ImportFilter,
    enableRatingTools: Boolean,
    flagFilter: FlagFilter,
    selectedStarFilters: Set<Int>,
    allSelected: Boolean,
    hasVisiblePhotos: Boolean,
    isScanning: Boolean,
    isScrolled: Boolean,
    onOpenFilterSheet: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onRefresh: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val activeFilterParts = buildList {
        if (importFilter != ImportFilter.ALL) add(importFilter.label)
        if (enableRatingTools) {
            if (flagFilter != FlagFilter.ALL) add(flagFilter.label)
            val starSummary = formatSelectedStarsSummary(selectedStarFilters)
            if (starSummary.isNotEmpty()) add(starSummary)
        }
    }
    val hasActiveFilter = activeFilterParts.isNotEmpty()
    val filterSummary = if (hasActiveFilter) activeFilterParts.joinToString(" · ") else stringResource(R.string.filter_button)
    val floatingShadow by animateDpAsState(
        targetValue = if (isScrolled) 8.dp else 2.dp,
        animationSpec = ExpressiveMotion.SpatialDpDefault,
        label = "topPillFloatingShadow"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        ExpressiveMorphingActionPill(
            label = filterSummary,
            icon = Icons.Rounded.FilterList,
            active = hasActiveFilter,
            floating = true,
            elevated = isScrolled,
            onClick = onOpenFilterSheet
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // M3 Expressive Floating Action Capsule echoing the bottom nav dock materiality
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f),
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f)
                ),
                tonalElevation = 6.dp,
                shadowElevation = floatingShadow,
                modifier = Modifier.height(42.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(3.dp)
                ) {
                    val selectBg by animateColorAsState(
                        targetValue = if (allSelected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            Color.Transparent
                        },
                        animationSpec = ExpressiveMotion.EffectsColor,
                        label = "topSelectInnerBg"
                    )
                    val selectFg by animateColorAsState(
                        targetValue = if (allSelected) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        animationSpec = ExpressiveMotion.EffectsColor,
                        label = "topSelectInnerFg"
                    )
                    Surface(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleSelectAll()
                        },
                        enabled = hasVisiblePhotos,
                        shape = CircleShape,
                        color = selectBg,
                        contentColor = selectFg,
                        modifier = Modifier.height(36.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .animateContentSize(animationSpec = ExpressiveMotion.SpatialIntSize)
                                .padding(horizontal = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (allSelected) stringResource(R.string.common_deselect_all) else stringResource(R.string.common_select_all),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (allSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRefresh()
                        },
                        enabled = !isScanning,
                        modifier = Modifier.size(36.dp)
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.common_refresh),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterBottomSheet(
    importFilter: ImportFilter,
    enableRatingTools: Boolean,
    flagFilter: FlagFilter,
    selectedStarFilters: Set<Int>,
    availableLooks: List<String> = emptyList(),
    selectedLookFilter: String? = null,
    visibleCount: Int,
    totalCount: Int,
    hasActiveFilters: Boolean,
    onSetImportFilter: (ImportFilter) -> Unit,
    onToggleFlagFilter: (FlagFilter) -> Unit,
    onToggleStarFilter: (Int) -> Unit,
    onSetLookFilter: (String?) -> Unit = {},
    onResetFilters: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.Center) {
                    Text(
                        text = stringResource(R.string.filter_sheet_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.filter_match_count, visibleCount, totalCount),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AnimatedVisibility(
                    visible = hasActiveFilters,
                    enter = scaleIn(
                        initialScale = 0.85f,
                        animationSpec = ExpressiveMotion.SpatialFast
                    ) + fadeIn(tween(160)),
                    exit = scaleOut(
                        targetScale = 0.85f,
                        animationSpec = tween(120)
                    ) + fadeOut(tween(120))
                ) {
                    TextButton(
                        onClick = onResetFilters,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.common_reset),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.filter_import_status),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ImportFilter.entries.forEach { option ->
                        val selected = option == importFilter
                        FilterChip(
                            selected = selected,
                            onClick = { onSetImportFilter(option) },
                            shape = CircleShape,
                            label = {
                                Text(
                                    text = option.label,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        )
                    }
                }
            }

            if (enableRatingTools) {
                val evalSummaryParts = buildList {
                    if (flagFilter != FlagFilter.ALL) add(flagFilter.label)
                    val starSummary = formatSelectedStarsSummary(selectedStarFilters)
                    if (starSummary.isNotEmpty()) add(starSummary)
                }
                val evalSummaryText = if (evalSummaryParts.isEmpty()) stringResource(R.string.filter_any) else evalSummaryParts.joinToString(" · ")
                val hasEvalSelection = evalSummaryParts.isNotEmpty()

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.filter_rating_and_flag),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        AnimatedContent(
                            targetState = evalSummaryText,
                            transitionSpec = {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                            },
                            label = "evalFilterSummary"
                        ) { summary ->
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (hasEvalSelection) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (hasEvalSelection) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }

                    // Dual pure-icon capsules mirroring the full-screen rating bar language
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val capsuleHeight = 52.dp
                        val capsuleBg = MaterialTheme.colorScheme.surfaceContainerHigh
                        val capsuleBorder = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                        )

                        // Left icon capsule: Rejected & Picked flags
                        Surface(
                            shape = CircleShape,
                            color = capsuleBg,
                            border = capsuleBorder,
                            modifier = Modifier.height(capsuleHeight)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val isRejected = flagFilter == FlagFilter.REJECTED
                                val isPicked = flagFilter == FlagFilter.PICKED
                                val cardPickColors = LocalCardPickColors.current

                                val rejBg by animateColorAsState(
                                    targetValue = if (isRejected) cardPickColors.filterRejectContainer else Color.Transparent,
                                    animationSpec = tween(200),
                                    label = "filterRejBg"
                                )
                                val rejFg by animateColorAsState(
                                    targetValue = if (isRejected) cardPickColors.filterRejectContent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(200),
                                    label = "filterRejFg"
                                )
                                val pickBg by animateColorAsState(
                                    targetValue = if (isPicked) cardPickColors.filterPickContainer else Color.Transparent,
                                    animationSpec = tween(200),
                                    label = "filterPickBg"
                                )
                                val pickFg by animateColorAsState(
                                    targetValue = if (isPicked) cardPickColors.filterPickContent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(200),
                                    label = "filterPickFg"
                                )

                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(rejBg)
                                        .clickable { onToggleFlagFilter(FlagFilter.REJECTED) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = stringResource(R.string.filter_rejected_cd),
                                        tint = rejFg,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(pickBg)
                                        .clickable { onToggleFlagFilter(FlagFilter.PICKED) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Flag,
                                        contentDescription = stringResource(R.string.filter_picked_cd),
                                        tint = pickFg,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // Right icon capsule: 5 independent multi-select pure stars with seamless contiguous glow band
                        Surface(
                            shape = CircleShape,
                            color = capsuleBg,
                            border = capsuleBorder,
                            modifier = Modifier
                                .weight(1f)
                                .height(capsuleHeight)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val cardPickColors = LocalCardPickColors.current
                                for (star in 1..5) {
                                    val selected = star in selectedStarFilters
                                    val leftSelected = (star - 1) in selectedStarFilters
                                    val rightSelected = (star + 1) in selectedStarFilters

                                    val startCorner by animateDpAsState(
                                        targetValue = if (selected && leftSelected) 0.dp else 20.dp,
                                        animationSpec = tween(180),
                                        label = "starStartCorner_$star"
                                    )
                                    val endCorner by animateDpAsState(
                                        targetValue = if (selected && rightSelected) 0.dp else 20.dp,
                                        animationSpec = tween(180),
                                        label = "starEndCorner_$star"
                                    )
                                    val starBg by animateColorAsState(
                                        targetValue = if (selected) cardPickColors.filterStarContainer else Color.Transparent,
                                        animationSpec = tween(200),
                                        label = "starBg_$star"
                                    )
                                    val starTint by animateColorAsState(
                                        targetValue = if (selected) cardPickColors.filterStarTint else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                        animationSpec = tween(200),
                                        label = "starTint_$star"
                                    )
                                    val starPulse = remember(star) { Animatable(1f) }
                                    var prevSel by remember(star) { mutableStateOf(selected) }
                                    LaunchedEffect(selected) {
                                        if (selected != prevSel) {
                                            prevSel = selected
                                            starPulse.snapTo(if (selected) 0.84f else 0.92f)
                                            starPulse.animateTo(
                                                targetValue = 1f,
                                                animationSpec = spring(
                                                    dampingRatio = 0.56f,
                                                    stiffness = Spring.StiffnessMedium
                                                )
                                            )
                                        }
                                    }

                                    val bandShape = RoundedCornerShape(
                                        topStart = startCorner.coerceAtLeast(0.dp),
                                        bottomStart = startCorner.coerceAtLeast(0.dp),
                                        topEnd = endCorner.coerceAtLeast(0.dp),
                                        bottomEnd = endCorner.coerceAtLeast(0.dp)
                                    )

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .clip(bandShape)
                                            .background(starBg)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { onToggleStarFilter(star) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (selected) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                            contentDescription = stringResource(R.string.filter_star_cd, star),
                                            tint = starTint,
                                            modifier = Modifier
                                                .size(22.dp)
                                                .graphicsLayer {
                                                    scaleX = starPulse.value
                                                    scaleY = starPulse.value
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (availableLooks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.filter_look_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        availableLooks.forEach { lookName ->
                            val selected = selectedLookFilter.equals(lookName, ignoreCase = true)
                            FilterChip(
                                selected = selected,
                                onClick = { onSetLookFilter(lookName) },
                                shape = CircleShape,
                                label = {
                                    Text(
                                        text = lookName,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    )
                                },
                                leadingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = if (visibleCount > 0) stringResource(R.string.filter_view_count, visibleCount) else stringResource(R.string.common_done),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun DeleteConfirmDialog(
    photos: List<SdPhoto>,
    linkedDeleteRelated: Boolean,
    hasSonyAvfInfo: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val photoCount = photos.size
    val rawCount = if (linkedDeleteRelated) photos.sumOf { p -> p.relatedFiles.count { it.isRaw } } else 0
    val cropCount = if (linkedDeleteRelated) photos.count { it.hasCrop } else 0
    val sidecarCount = if (linkedDeleteRelated) photos.sumOf { p -> p.relatedFiles.count { !it.isRaw } } else 0
    val totalBytes = if (linkedDeleteRelated) {
        photos.sumOf { it.totalBytesWithRelated }
    } else {
        photos.sumOf { it.sizeBytes }
    }
    val sep = context.getString(R.string.common_list_separator)

    val title = if (photoCount == 1) {
        stringResource(R.string.delete_dialog_title_single)
    } else {
        stringResource(R.string.delete_dialog_title_multi, photoCount)
    }

    val bodyText = buildString {
        if (photoCount == 1) {
            val single = photos.first()
            append(context.getString(R.string.delete_dialog_single_body, single.name))
            if (linkedDeleteRelated) {
                val relatedParts = buildList {
                    single.relatedFiles.forEach { add(it.name) }
                    single.croppedVariant?.let { add("CROP/${it.name}") }
                }
                if (relatedParts.isNotEmpty()) {
                    append(context.getString(R.string.delete_dialog_single_related, relatedParts.joinToString(sep)))
                }
            }
            append(context.getString(R.string.delete_dialog_size_paren, formatSize(totalBytes)))
        } else {
            append(context.getString(R.string.delete_dialog_multi_body, photoCount))
            val extras = buildList {
                if (rawCount > 0) add(context.getString(R.string.delete_extra_raw, rawCount))
                if (cropCount > 0) add(context.getString(R.string.delete_extra_crop, cropCount))
                if (sidecarCount > 0) add(context.getString(R.string.delete_extra_sidecar, sidecarCount))
            }
            if (extras.isNotEmpty()) {
                append(context.getString(R.string.delete_dialog_multi_related, extras.joinToString(sep)))
            }
            append(context.getString(R.string.delete_dialog_free_size, formatSize(totalBytes)))
        }
        append(context.getString(R.string.delete_dialog_cannot_undo))
        if (hasSonyAvfInfo) {
            append(context.getString(R.string.delete_dialog_camera_db_note))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteForever,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text(stringResource(R.string.common_delete))
            }
        }
    )
}

@Composable
private fun EmptySdCardView(
    hasAllFilesAccess: Boolean,
    isDirectDriveEnabled: Boolean = false,
    usbDirectEmptyStatus: UsbDirectEmptyStatus = UsbDirectEmptyStatus.WAITING,
    usbDirectFailureReason: String? = null,
    onRequestAllFilesAccess: () -> Unit,
    onRefresh: () -> Unit,
    onRetryUsbDirect: () -> Unit = onRefresh,
    onSwitchToSystemMount: () -> Unit = {},
    onPickDirectory: () -> Unit
) {
    if (isDirectDriveEnabled) {
        val isPermIssue = usbDirectEmptyStatus == UsbDirectEmptyStatus.PERMISSION_DENIED ||
            usbDirectEmptyStatus == UsbDirectEmptyStatus.PERMISSION_TIMEOUT
        val title = when (usbDirectEmptyStatus) {
            UsbDirectEmptyStatus.WAITING -> stringResource(R.string.empty_usb_direct_waiting_title)
            UsbDirectEmptyStatus.PERMISSION_DENIED,
            UsbDirectEmptyStatus.PERMISSION_TIMEOUT -> stringResource(R.string.empty_usb_direct_perm_title)
            UsbDirectEmptyStatus.FAILED -> stringResource(R.string.empty_usb_direct_failed_title)
        }
        val subtitle = when (usbDirectEmptyStatus) {
            UsbDirectEmptyStatus.WAITING -> stringResource(R.string.empty_usb_direct_waiting_sub)
            UsbDirectEmptyStatus.PERMISSION_DENIED -> stringResource(R.string.empty_usb_direct_denied_sub)
            UsbDirectEmptyStatus.PERMISSION_TIMEOUT -> stringResource(R.string.empty_usb_direct_timeout_sub)
            UsbDirectEmptyStatus.FAILED -> usbDirectFailureReason
                ?.takeIf { it.isNotBlank() }
                ?.let { stringResource(R.string.snack_usb_direct_failed, it) }
                ?: stringResource(R.string.empty_usb_direct_failed_sub)
        }
        ExpressiveEmptyStateScaffold(
            icon = Icons.Rounded.Usb,
            title = title,
            subtitle = subtitle,
            badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
            badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            badgeHaloColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            primaryLabel = stringResource(
                if (isPermIssue) R.string.action_retry_usb_permission else R.string.action_reconnect_usb_direct
            ),
            primaryIcon = Icons.Rounded.Refresh,
            onPrimaryClick = onRetryUsbDirect,
            secondaryLabel = stringResource(R.string.action_switch_to_system_mount),
            secondaryIcon = Icons.Rounded.SdCard,
            onSecondaryClick = onSwitchToSystemMount
        )
        return
    }
    ExpressiveEmptyStateScaffold(
        icon = Icons.Rounded.SdCard,
        title = stringResource(
            if (hasAllFilesAccess) R.string.empty_insert_card_title else R.string.empty_enable_auto_read_title
        ),
        subtitle = stringResource(
            if (hasAllFilesAccess) R.string.empty_insert_card_subtitle else R.string.empty_enable_auto_read_subtitle
        ),
        badgeContainerColor = MaterialTheme.colorScheme.primaryContainer,
        badgeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        badgeHaloColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
        primaryLabel = stringResource(
            if (hasAllFilesAccess) R.string.action_redetect else R.string.action_grant_access
        ),
        primaryIcon = if (hasAllFilesAccess) Icons.Rounded.Refresh else null,
        onPrimaryClick = if (hasAllFilesAccess) onRefresh else onRequestAllFilesAccess,
        secondaryLabel = stringResource(R.string.action_pick_folder),
        secondaryIcon = Icons.Rounded.FolderOpen,
        onSecondaryClick = onPickDirectory
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DateGroupedPhotoGrid(
    gridState: LazyGridState,
    gridColumns: Int = 3,
    folderName: String = "",
    visibleCount: Int = 0,
    sections: List<DateGridSection>,
    selectedKeys: Set<String>,
    showRatingBadges: Boolean,
    autoScoringEnabled: Boolean = true,
    burstScores: Map<String, BurstPhotoScore> = emptyMap(),
    hiddenPhotoKey: String?,
    compareAnchorPhotoKey: String? = null,
    compareBurstBadges: Map<String, BurstPhotoBadge> = emptyMap(),
    rootOffset: Offset,
    statusBarTop: Dp,
    bottomPadding: Dp,
    onPhotoBoundsChanged: (String, Rect) -> Unit,
    onPhotoBoundsDisposed: (String) -> Unit,
    onPhotoAspectRatio: (String, Float) -> Unit,
    onPhotoClick: (SdPhoto) -> Unit,
    onBurstStackClick: (BurstGroup, Rect?) -> Unit = { _, _ -> },
    onToggleSelect: (SdPhoto) -> Unit,
    onToggleSelectBurstGroup: (BurstGroup) -> Unit = {},
    onToggleGroup: (PhotoDateGroup) -> Unit
) {
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val thumbLoader = remember(context, isInspection) {
        if (isInspection) null else OtgThumbnailLoader.getImageLoader(context)
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(gridColumns.coerceIn(3, 4)),
        contentPadding = PaddingValues(
            start = 6.dp,
            end = 6.dp,
            top = statusBarTop,
            bottom = bottomPadding
        ),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(
            key = "header_top_spacer",
            span = { GridItemSpan(maxLineSpan) },
            contentType = "top_spacer"
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(GRID_TOP_SPACER_HEIGHT)
                )
                if (folderName.isNotBlank() || visibleCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 2.dp)
                    ) {
                        Text(
                            text = if (folderName.isNotBlank()) {
                                stringResource(R.string.folder_header_with_name, folderName, visibleCount)
                            } else {
                                stringResource(R.string.photo_count_short, visibleCount)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        sections.forEach { section ->
            val groupAllSelected = section.allPhotos.isNotEmpty() && section.allPhotos.all { it.key in selectedKeys }
            item(
                key = "header_${section.date}",
                span = { GridItemSpan(maxLineSpan) },
                contentType = "date_header"
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateItem(
                            fadeInSpec = tween(220),
                            fadeOutSpec = tween(160),
                            placementSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                        .padding(start = 10.dp, end = 4.dp, top = 12.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.photo_count_short, section.totalPhotoCount),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    AnimatedVisibility(
                        visible = compareAnchorPhotoKey == null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(120))
                    ) {
                        TextButton(
                            onClick = { onToggleGroup(section.asPhotoDateGroup) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            AnimatedContent(
                                targetState = groupAllSelected,
                                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                                label = "groupSelectLabel"
                            ) { allSel ->
                                Text(
                                    text = stringResource(if (allSel) R.string.common_cancel else R.string.common_select_all),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            val anchorBurstGroupIdx = compareAnchorPhotoKey?.let { compareBurstBadges[it]?.groupIndex }
            items(
                items = section.items,
                key = { it.stableKey },
                contentType = { if (it is GridDisplayItem.BurstStack) "burst_stack" else "photo_cell" }
            ) { displayItem ->
                val burstStack = (displayItem as? GridDisplayItem.BurstStack)?.group
                val photo = displayItem.representativePhoto
                val isComparePicking = compareAnchorPhotoKey != null
                val isCompareAnchor = photo.key == compareAnchorPhotoKey
                val burstBadge = if (isComparePicking) compareBurstBadges[photo.key] else null
                val isSameBurstAsAnchor = burstBadge != null && anchorBurstGroupIdx != null && burstBadge.groupIndex == anchorBurstGroupIdx
                val selected = !isComparePicking && if (burstStack != null) {
                    burstStack.photos.all { it.key in selectedKeys }
                } else {
                    photo.key in selectedKeys
                }
                val burstSelectedCount = if (burstStack != null && !isComparePicking) {
                    burstStack.photos.count { it.key in selectedKeys }
                } else {
                    0
                }
                val isHiddenForHero = if (burstStack != null) {
                    burstStack.photos.any { it.key == hiddenPhotoKey }
                } else {
                    photo.key == hiddenPhotoKey
                }
                val hasBestPickBadge = burstStack != null &&
                    autoScoringEnabled &&
                    burstStack.bestPhotoKey != null &&
                    burstScores[burstStack.bestPhotoKey] != null &&
                    photo.flag == PhotoFlag.NONE

                PhotoGridCell(
                    stableKey = displayItem.stableKey,
                    photo = photo,
                    burstStack = burstStack,
                    selected = selected,
                    burstSelectedCount = burstSelectedCount,
                    isHiddenForHero = isHiddenForHero,
                    isComparePicking = isComparePicking,
                    isCompareAnchor = isCompareAnchor,
                    burstBadge = burstBadge,
                    isSameBurstAsAnchor = isSameBurstAsAnchor,
                    showRatingBadges = showRatingBadges,
                    hasBestPickBadge = hasBestPickBadge,
                    thumbLoader = thumbLoader,
                    isInspection = isInspection,
                    rootOffset = rootOffset,
                    onPhotoBoundsChanged = onPhotoBoundsChanged,
                    onPhotoBoundsDisposed = onPhotoBoundsDisposed,
                    onPhotoAspectRatio = onPhotoAspectRatio,
                    onPhotoClick = onPhotoClick,
                    onBurstStackClick = onBurstStackClick,
                    onToggleSelect = onToggleSelect,
                    onToggleSelectBurstGroup = onToggleSelectBurstGroup,
                    modifier = Modifier
                        .aspectRatio(1f)
                        .animateItem(
                            fadeInSpec = tween(220),
                            fadeOutSpec = tween(180),
                            placementSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoGridCell(
    stableKey: String,
    photo: SdPhoto,
    burstStack: BurstGroup?,
    selected: Boolean,
    burstSelectedCount: Int,
    isHiddenForHero: Boolean,
    isComparePicking: Boolean,
    isCompareAnchor: Boolean,
    burstBadge: BurstPhotoBadge?,
    isSameBurstAsAnchor: Boolean,
    showRatingBadges: Boolean,
    hasBestPickBadge: Boolean,
    thumbLoader: coil.ImageLoader?,
    isInspection: Boolean,
    rootOffset: Offset,
    onPhotoBoundsChanged: (String, Rect) -> Unit,
    onPhotoBoundsDisposed: (String) -> Unit,
    onPhotoAspectRatio: (String, Float) -> Unit,
    onPhotoClick: (SdPhoto) -> Unit,
    onBurstStackClick: (BurstGroup, Rect?) -> Unit,
    onToggleSelect: (SdPhoto) -> Unit,
    onToggleSelectBurstGroup: (BurstGroup) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cellRectRef = remember(stableKey) { arrayOfNulls<Rect>(1) }
    DisposableEffect(photo.key) {
        onDispose { onPhotoBoundsDisposed(photo.key) }
    }
    val inset by animateDpAsState(
        targetValue = if (selected) 8.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "photoInset"
    )
    val corner by animateDpAsState(
        targetValue = if (selected) 14.dp else 6.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "photoCorner"
    )
    val badgePadding by animateDpAsState(
        targetValue = if (selected) 12.dp else 6.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "badgePadding"
    )
    val cellBg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = tween(200),
        label = "cellBg"
    )
    val borderAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(180),
        label = "borderAlpha"
    )
    // Tactile pulse that always settles at 1.0f without ever clipping circular edges
    val checkPulse = remember(photo.key) { Animatable(1f) }
    var lastSelectedState by remember(photo.key) { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (selected != lastSelectedState) {
            lastSelectedState = selected
            checkPulse.snapTo(if (selected) 0.86f else 0.92f)
            checkPulse.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.58f,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }
    val checkTint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.92f),
        animationSpec = tween(180),
        label = "checkTint"
    )
    val checkBg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.surface else Color.Black.copy(alpha = 0.28f),
        animationSpec = tween(180),
        label = "checkBg"
    )

    val safeInset = inset.coerceAtLeast(0.dp)
    val safeCorner = corner.coerceAtLeast(0.dp)
    val safeBorderAlpha = borderAlpha.coerceIn(0f, 1f)

    // Separate badge reveal from photo handoff: photo swaps pixel-instantly on landing,
    // while selection circle & corner badges gently fade + scale in over 220ms (never pop harshly)
    val badgeReveal = remember(photo.key) { Animatable(if (isHiddenForHero) 0f else 1f) }
    LaunchedEffect(isHiddenForHero) {
        if (isHiddenForHero) {
            badgeReveal.snapTo(0f)
        } else if (badgeReveal.value < 0.99f) {
            badgeReveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = EmphasizedDecelerate)
            )
        }
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val r = coords.boundsInRoot().translate(-rootOffset.x, -rootOffset.y)
                    cellRectRef[0] = r
                    onPhotoBoundsChanged(photo.key, r)
                }
            }
            .graphicsLayer {
                alpha = if (isHiddenForHero) 0f else 1f
            }
            .clip(RoundedCornerShape(8.dp))
            .background(cellBg)
            .combinedClickable(
                onClick = {
                    if (burstStack != null && !isComparePicking) {
                        onBurstStackClick(burstStack, cellRectRef[0])
                    } else {
                        onPhotoClick(photo)
                    }
                },
                onLongClick = {
                    if (burstStack != null && !isComparePicking) {
                        onToggleSelectBurstGroup(burstStack)
                    } else {
                        onToggleSelect(photo)
                    }
                }
            )
    ) {
        val burstOutlineColor = when {
            isCompareAnchor -> MaterialTheme.colorScheme.primary
            isSameBurstAsAnchor -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
            burstBadge != null -> {
                if (burstBadge.groupIndex % 2 == 0) {
                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.68f)
                } else {
                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.68f)
                }
            }
            else -> Color.Transparent
        }
        // Subtle layered cardstock backing strips for collapsed burst stacks
        if (burstStack != null && !selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 7.dp, vertical = 0.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.48f))
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 3.5.dp, end = 3.5.dp, top = 2.5.dp, bottom = 0.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f))
            )
        }
        val stackTopInset = if (burstStack != null && !selected) 5.dp else 0.dp
        val cellImageModifier = Modifier
            .fillMaxSize()
            .padding(
                start = safeInset,
                end = safeInset,
                top = safeInset + stackTopInset,
                bottom = safeInset
            )
            .clip(RoundedCornerShape(safeCorner))
            .graphicsLayer {
                alpha = when {
                    isCompareAnchor -> 0.42f
                    showRatingBadges && photo.flag == PhotoFlag.REJECTED -> 0.48f
                    else -> 1f
                }
            }
            .then(
                when {
                    safeBorderAlpha > 0.01f -> Modifier.border(
                        width = 2.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = safeBorderAlpha),
                        shape = RoundedCornerShape(safeCorner)
                    )
                    isCompareAnchor || burstBadge != null -> Modifier.border(
                        width = if (isCompareAnchor || isSameBurstAsAnchor) 2.dp else 1.5.dp,
                        color = burstOutlineColor,
                        shape = RoundedCornerShape(safeCorner)
                    )
                    else -> Modifier
                }
            )

        if (isInspection) {
            PreviewSamplePhotoArt(
                photo = photo,
                modifier = cellImageModifier
            )
        } else {
            var thumbRetryCount by remember(photo.key) { mutableIntStateOf(0) }
            var thumbFailed by remember(photo.key) { mutableStateOf(false) }
            LaunchedEffect(photo.key, thumbFailed, thumbRetryCount) {
                if (thumbFailed && thumbRetryCount < 2) {
                    delay(if (thumbRetryCount == 0) 900L else 1800L)
                    thumbFailed = false
                    thumbRetryCount += 1
                }
            }
            val imageRequest = remember(context, photo.key, photo.lastModified, thumbRetryCount) {
                ImageRequest.Builder(context)
                    .data(OtgThumbRequest(photo, OtgImageQuality.GRID_THUMB))
                    .setParameter("retry_attempt", thumbRetryCount)
                    .crossfade(160)
                    .build()
            }
            AsyncImage(
                model = imageRequest,
                imageLoader = thumbLoader!!,
                contentDescription = photo.name,
                contentScale = ContentScale.Crop,
                onError = {
                    if (thumbRetryCount < 2) {
                        thumbFailed = true
                    }
                },
                onSuccess = { result ->
                    thumbFailed = false
                    val d = result.result.drawable
                    if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                        onPhotoAspectRatio(
                            photo.key,
                            d.intrinsicWidth.toFloat() / d.intrinsicHeight.toFloat()
                        )
                    }
                },
                modifier = cellImageModifier
            )
        }

        // Corner badges overlay: smoothly fades + scales in after Hero lands back on-slot (deferred read)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = badgeReveal.value.coerceIn(0f, 1f)
                }
        ) {
            if (isCompareAnchor) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.grid_anchor_a),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            if (burstBadge != null && !isCompareAnchor) {
                Surface(
                    shape = CircleShape,
                    color = if (isSameBurstAsAnchor) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.90f)
                    } else {
                        Color.Black.copy(alpha = 0.66f)
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BurstMode,
                            contentDescription = stringResource(R.string.grid_same_burst_cd),
                            tint = if (isSameBurstAsAnchor) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                Color.White
                            },
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = if (isSameBurstAsAnchor) {
                                stringResource(R.string.grid_same_burst_badge, burstBadge.indexInGroup + 1, burstBadge.groupSize)
                            } else {
                                "${burstBadge.indexInGroup + 1}/${burstBadge.groupSize}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSameBurstAsAnchor) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                Color.White
                            },
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (!isComparePicking) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (burstStack != null) {
                                onToggleSelectBurstGroup(burstStack)
                            } else {
                                onToggleSelect(photo)
                            }
                        }
                        .padding(6.dp)
                        .graphicsLayer {
                            val revealScale = lerpFloat(0.88f, 1f, badgeReveal.value.coerceIn(0f, 1f))
                            scaleX = checkPulse.value * revealScale
                            scaleY = checkPulse.value * revealScale
                        }
                ) {
                    AnimatedContent(
                        targetState = selected,
                        transitionSpec = {
                            (fadeIn(tween(150)) + scaleIn(initialScale = 0.82f, animationSpec = tween(160))) togetherWith
                                (fadeOut(tween(110)) + scaleOut(targetScale = 0.82f, animationSpec = tween(110))) using
                                SizeTransform(clip = false)
                        },
                        label = "gridCheckIcon"
                    ) { isSel ->
                        Icon(
                            imageVector = if (isSel) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                            contentDescription = stringResource(if (isSel) R.string.grid_selected_cd else R.string.grid_unselected_cd),
                            tint = checkTint,
                            modifier = Modifier
                                .size(24.dp)
                                .background(color = checkBg, shape = CircleShape)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showRatingBadges && photo.flag != PhotoFlag.NONE,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.76f, animationSpec = tween(180)),
                exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.76f, animationSpec = tween(130)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(badgePadding.coerceAtLeast(0.dp))
            ) {
                val isPicked = photo.flag == PhotoFlag.PICKED
                val cardPickColors = LocalCardPickColors.current
                Surface(
                    color = if (isPicked) cardPickColors.darkroomPickBadgeBg else cardPickColors.darkroomRejectBadgeBg,
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = if (isPicked) Icons.Rounded.Flag else Icons.Rounded.Block,
                        contentDescription = stringResource(if (isPicked) R.string.preview_flag_pick_cd else R.string.preview_flag_reject_cd),
                        tint = Color.White,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(13.dp)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(badgePadding.coerceAtLeast(0.dp))
            ) {
                AnimatedVisibility(
                    visible = photo.imported,
                    enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.76f, animationSpec = tween(180)),
                    exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.76f, animationSpec = tween(130))
                ) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.62f),
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = stringResource(R.string.grid_imported_cd),
                            tint = Color.White,
                            modifier = Modifier
                                .padding(4.dp)
                                .size(13.dp)
                        )
                    }
                }
                if (photo.hasCrop || photo.isStandaloneCrop) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.68f),
                        shape = CircleShape
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Crop,
                                contentDescription = stringResource(R.string.grid_has_crop_cd),
                                tint = Color.White,
                                modifier = Modifier.size(10.dp)
                            )
                            Text(
                                text = "CROP",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Collapsed burst stack: subtle AI recommended micro-badge at TopStart
            if (hasBestPickBadge) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(
                            start = badgePadding.coerceAtLeast(0.dp),
                            top = (badgePadding + stackTopInset).coerceAtLeast(0.dp)
                        )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = stringResource(R.string.grid_best_pick_cd),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(12.dp)
                    )
                }
            }

            // Collapsed burst stack: minimalist ×N pill at BottomEnd
            if (burstStack != null) {
                Surface(
                    color = if (burstSelectedCount > 0 && !selected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.90f)
                    } else {
                        Color.Black.copy(alpha = 0.72f)
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(badgePadding.coerceAtLeast(0.dp))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BurstMode,
                            contentDescription = stringResource(R.string.grid_burst_group_cd),
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = if (burstSelectedCount in 1 until burstStack.size) {
                                "$burstSelectedCount/${burstStack.size}"
                            } else {
                                "×${burstStack.size}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = burstStack == null && showRatingBadges && photo.rating > 0,
                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.76f, animationSpec = tween(180)),
                exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.76f, animationSpec = tween(130)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(badgePadding.coerceAtLeast(0.dp))
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.68f),
                    shape = CircleShape
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = LocalCardPickColors.current.darkroomStarTint,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = "${photo.rating}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FloatingActionPillBar(
    selectedCount: Int,
    isImporting: Boolean,
    importCompleted: Int,
    importTotal: Int,
    isDeleting: Boolean,
    deleteCompleted: Int,
    deleteTotal: Int,
    isCopyingToSd: Boolean = false,
    copyCompleted: Int = 0,
    copyTotal: Int = 0,
    isCopySheetOpen: Boolean = false,
    onClear: () -> Unit,
    onDelete: () -> Unit,
    onWatermarkExport: () -> Unit,
    onImport: () -> Unit,
    onOpenCopyToSdSheet: () -> Unit = {},
    onCancelCopyToSd: () -> Unit = {}
) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        val isBusy = isImporting || isDeleting || isCopyingToSd
        AnimatedContent(
            targetState = isBusy,
            transitionSpec = {
                fadeIn(tween(200)) togetherWith fadeOut(tween(150))
            },
            label = "bottomPillMode",
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                )
        ) { busy ->
            if (busy) {
                val label = stringResource(
                    when {
                        isDeleting -> R.string.progress_deleting
                        isCopyingToSd -> R.string.progress_copying_to_sd
                        else -> R.string.progress_importing
                    }
                )
                val completed = when {
                    isDeleting -> deleteCompleted
                    isCopyingToSd -> copyCompleted
                    else -> importCompleted
                }
                val total = when {
                    isDeleting -> deleteTotal
                    isCopyingToSd -> copyTotal
                    else -> importTotal
                }
                val accentColor by animateColorAsState(
                    targetValue = if (isDeleting) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    animationSpec = tween(220),
                    label = "busyAccent"
                )
                val targetProgress = if (total > 0) completed.toFloat() / total else 0f
                val animatedProgress by animateFloatAsState(
                    targetValue = targetProgress,
                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                    label = "busyProgress"
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "$completed / $total",
                                style = MaterialTheme.typography.labelLarge,
                                color = accentColor,
                                fontWeight = FontWeight.Bold
                            )
                            if (isCopyingToSd) {
                                TextButton(
                                    onClick = onCancelCopyToSd,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.common_cancel),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    ExpressiveLinearWavyProgress(
                        progress = animatedProgress,
                        color = accentColor,
                        trackColor = accentColor.copy(alpha = 0.2f),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val compactWidth = maxWidth < 360.dp
                    val actionGap = if (compactWidth) 4.dp else 6.dp
                    val splitHeight = 40.dp
                    val trailingChevronRotation by animateFloatAsState(
                        targetValue = if (isCopySheetOpen) 180f else 0f,
                        animationSpec = ExpressiveMotion.SpatialFast,
                        label = "splitChevronRotation"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (compactWidth) 4.dp else 8.dp,
                                end = if (compactWidth) 8.dp else 10.dp,
                                top = 8.dp,
                                bottom = 8.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(end = 4.dp)
                        ) {
                            IconButton(
                                onClick = onClear,
                                modifier = Modifier.size(if (compactWidth) 36.dp else 40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_clear_selection_cd),
                                    modifier = Modifier.size(if (compactWidth) 19.dp else 20.dp)
                                )
                            }
                            AnimatedContent(
                                targetState = selectedCount,
                                transitionSpec = {
                                    val up = targetState > initialState
                                    (slideInVertically(tween(180)) { if (up) it / 2 else -it / 2 } + fadeIn(tween(180))) togetherWith
                                        (slideOutVertically(tween(140)) { if (up) -it / 2 else it / 2 } + fadeOut(tween(140)))
                                },
                                label = "selectedCountAnim"
                            ) { count ->
                                Text(
                                    text = stringResource(R.string.selected_count, count),
                                    style = if (compactWidth) {
                                        MaterialTheme.typography.labelLarge
                                    } else {
                                        MaterialTheme.typography.titleSmall
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(actionGap)
                        ) {
                            FilledTonalIconButton(
                                onClick = onDelete,
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                modifier = Modifier.size(splitHeight)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_delete_with_related_cd),
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            FilledTonalButton(
                                onClick = onWatermarkExport,
                                shape = CircleShape,
                                contentPadding = PaddingValues(
                                    horizontal = if (compactWidth) 9.dp else 12.dp,
                                    vertical = 0.dp
                                ),
                                modifier = Modifier.height(splitHeight)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(if (compactWidth) 3.dp else 4.dp))
                                Text(
                                    text = stringResource(R.string.action_watermark),
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            SplitButtonLayout(
                                spacing = SplitButtonDefaults.Spacing,
                                leadingButton = {
                                    SplitButtonDefaults.LeadingButton(
                                        onClick = onImport,
                                        shapes = SplitButtonDefaults.leadingButtonShapesFor(splitHeight),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        contentPadding = PaddingValues(
                                            start = if (compactWidth) 10.dp else 13.dp,
                                            end = if (compactWidth) 8.dp else 10.dp,
                                            top = 0.dp,
                                            bottom = 0.dp
                                        ),
                                        modifier = Modifier.height(splitHeight)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Download,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(if (compactWidth) 3.dp else 4.dp))
                                        Text(
                                            text = stringResource(R.string.action_import),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                },
                                trailingButton = {
                                    SplitButtonDefaults.TrailingButton(
                                        checked = isCopySheetOpen,
                                        onCheckedChange = { onOpenCopyToSdSheet() },
                                        shapes = SplitButtonDefaults.trailingButtonShapesFor(splitHeight),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        ),
                                        contentPadding = PaddingValues(horizontal = 0.dp),
                                        modifier = Modifier
                                            .height(splitHeight)
                                            .widthIn(min = 34.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = stringResource(R.string.action_copy_to_sd_cd),
                                            modifier = Modifier
                                                .size(18.dp)
                                                .graphicsLayer {
                                                    rotationZ = trailingChevronRotation
                                                }
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Top-right original photo HD status indicator:
 * - Idle: subtle thin solid-stroke HD outline (tap to request original)
 * - Loading: smooth bottom-up liquid fill rising inside the HD badge with inverted dark letters in the filled area
 * - Ready: seamlessly completes the bottom-up fill to 100% into a crisp solid HD badge (pre-cached photos open
 *   directly at 100% ready with zero flash; fast loads never cut off mid-animation)
 * - Error: smooth crossfade into soft red retry outline
 */
@Composable
internal fun OriginalStatusMorphBadge(
    isRequested: Boolean,
    isReady: Boolean,
    isPreCached: Boolean,
    progressPct: Int,
    error: String?,
    onRequestOriginal: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val effectiveReady = isReady || isPreCached
    val isLoading = isRequested && !effectiveReady && error == null
    val isError = error != null && !effectiveReady
    val isIdle = !isRequested && !effectiveReady && !isError
    val canTap = isIdle || isError

    val errorAlpha by animateFloatAsState(
        targetValue = if (isError) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = EmphasizedDecelerate),
        label = "origErrorAlpha"
    )

    // Continuous bottom-up fill level (0f = clean outline, 1f = fully filled solid HD).
    // Never cuts off mid-fill even if original loads in <100ms!
    val fillAnim = remember { Animatable(if (effectiveReady) 1f else 0f) }
    LaunchedEffect(effectiveReady, isLoading, isError, progressPct) {
        when {
            isError -> {
                fillAnim.animateTo(0f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
            }
            effectiveReady -> {
                if (fillAnim.value < 0.999f) {
                    val remaining = (1f - fillAnim.value).coerceIn(0.25f, 1f)
                    fillAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = (340 * remaining).roundToInt().coerceAtLeast(220),
                            easing = EmphasizedDecelerate
                        )
                    )
                }
            }
            isLoading -> {
                val targetFill = if (progressPct in 1..99) {
                    (0.14f + 0.78f * (progressPct / 100f)).coerceIn(0.14f, 0.92f)
                } else {
                    0.22f
                }
                if (targetFill > fillAnim.value) {
                    fillAnim.animateTo(
                        targetValue = targetFill,
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                    )
                }
            }
            else -> {
                if (fillAnim.value > 0.001f) {
                    fillAnim.animateTo(0f, tween(durationMillis = 180))
                }
            }
        }
    }

    val labelDesc = stringResource(
        when {
            isError -> R.string.hd_status_error
            effectiveReady -> R.string.hd_status_ready
            isLoading -> R.string.hd_status_loading
            else -> R.string.hd_status_tap
        }
    )

    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .semantics { contentDescription = labelDesc }
            .clickable(
                enabled = canTap,
                role = Role.Button
            ) {
                if (isError) onRetry() else if (isIdle) onRequestOriginal()
            },
        contentAlignment = Alignment.Center
    ) {
        val cardPickColors = LocalCardPickColors.current
        val readyFillColor = cardPickColors.darkroomHdReadyFill
        val invertedLetterColor = cardPickColors.darkroomHdReadyInk
        val errorTint = cardPickColors.darkroomRejectContent
        val errorFill = cardPickColors.darkroomRejectBadgeBg.copy(alpha = 0.38f)

        val clipRoundRectPath = remember { Path() }
        val hPath = remember { Path() }
        val dPath = remember { Path() }

        Box(
            modifier = Modifier.size(24.dp),
            contentAlignment = Alignment.Center
        ) {
            val errA = errorAlpha.coerceIn(0f, 1f)
            val normalA = 1f - errA
            val fillLevel = fillAnim.value.coerceIn(0f, 1f)

            if (normalA > 0.01f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val u = size.width / 24f
                    val left = 3f * u
                    val top = 3f * u
                    val rectW = 18f * u
                    val rectH = 18f * u
                    val cr = 3.2f * u

                    hPath.reset()
                    hPath.moveTo(6.0f * u, 9.2f * u)
                    hPath.lineTo(7.45f * u, 9.2f * u)
                    hPath.lineTo(7.45f * u, 11.35f * u)
                    hPath.lineTo(9.55f * u, 11.35f * u)
                    hPath.lineTo(9.55f * u, 9.2f * u)
                    hPath.lineTo(11.0f * u, 9.2f * u)
                    hPath.lineTo(11.0f * u, 14.8f * u)
                    hPath.lineTo(9.55f * u, 14.8f * u)
                    hPath.lineTo(9.55f * u, 12.65f * u)
                    hPath.lineTo(7.45f * u, 12.65f * u)
                    hPath.lineTo(7.45f * u, 14.8f * u)
                    hPath.lineTo(6.0f * u, 14.8f * u)
                    hPath.close()

                    dPath.reset()
                    dPath.fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                    dPath.moveTo(13.0f * u, 9.2f * u)
                    dPath.lineTo(16.2f * u, 9.2f * u)
                    dPath.cubicTo(17.35f * u, 9.2f * u, 18.0f * u, 9.85f * u, 18.0f * u, 11.0f * u)
                    dPath.lineTo(18.0f * u, 13.0f * u)
                    dPath.cubicTo(18.0f * u, 14.15f * u, 17.35f * u, 14.8f * u, 16.2f * u, 14.8f * u)
                    dPath.lineTo(13.0f * u, 14.8f * u)
                    dPath.close()
                    dPath.moveTo(14.4f * u, 10.5f * u)
                    dPath.lineTo(16.05f * u, 10.5f * u)
                    dPath.cubicTo(16.4f * u, 10.5f * u, 16.6f * u, 10.7f * u, 16.6f * u, 11.05f * u)
                    dPath.lineTo(16.6f * u, 12.95f * u)
                    dPath.cubicTo(16.6f * u, 13.3f * u, 16.4f * u, 13.5f * u, 16.05f * u, 13.5f * u)
                    dPath.lineTo(14.4f * u, 13.5f * u)
                    dPath.close()

                    // Base clean solid outline + subtle HD letters (visible in unfilled upper region)
                    if (fillLevel < 0.995f) {
                        val outlineAlpha = lerpFloat(0.46f, 0.72f, fillLevel) * normalA
                        drawRoundRect(
                            color = Color.White.copy(alpha = outlineAlpha),
                            topLeft = Offset(left, top),
                            size = Size(rectW, rectH),
                            cornerRadius = CornerRadius(cr, cr),
                            style = Stroke(width = 1.35f * u)
                        )
                        val baseLetterColor = Color.White.copy(alpha = lerpFloat(0.58f, 0.85f, fillLevel) * normalA)
                        drawPath(path = hPath, color = baseLetterColor)
                        drawPath(path = dPath, color = baseLetterColor)
                    }

                    // Smooth bottom-up liquid fill layer clipped cleanly inside the rounded badge
                    if (fillLevel > 0.005f) {
                        clipRoundRectPath.reset()
                        clipRoundRectPath.addRoundRect(
                            androidx.compose.ui.geometry.RoundRect(
                                left = left,
                                top = top,
                                right = left + rectW,
                                bottom = top + rectH,
                                cornerRadius = CornerRadius(cr, cr)
                            )
                        )
                        val fillTop = top + rectH * (1f - fillLevel)
                        clipPath(clipRoundRectPath) {
                            clipRect(
                                left = left,
                                top = fillTop,
                                right = left + rectW,
                                bottom = top + rectH
                            ) {
                                drawRect(
                                    color = readyFillColor.copy(alpha = normalA),
                                    topLeft = Offset(left, top),
                                    size = Size(rectW, rectH)
                                )
                                drawPath(
                                    path = hPath,
                                    color = invertedLetterColor.copy(alpha = normalA)
                                )
                                drawPath(
                                    path = dPath,
                                    color = invertedLetterColor.copy(alpha = normalA)
                                )
                            }
                        }
                    }
                }
            }

            // Smooth crossfading error retry state
            if (errA > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = errA },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val u = size.width / 24f
                        val left = 3f * u
                        val top = 3f * u
                        val rectSize = 18f * u
                        val cr = 3.2f * u
                        drawRoundRect(
                            color = errorFill,
                            topLeft = Offset(left, top),
                            size = Size(rectSize, rectSize),
                            cornerRadius = CornerRadius(cr, cr)
                        )
                        drawRoundRect(
                            color = errorTint,
                            topLeft = Offset(left, top),
                            size = Size(rectSize, rectSize),
                            cornerRadius = CornerRadius(cr, cr),
                            style = Stroke(width = 1.5f * u)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = errorTint,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun FullScreenPreviewOverlay(
    photos: List<SdPhoto>,
    initialIndex: Int,
    rootSize: IntSize,
    lookupPhotoBounds: (String) -> Rect?,
    isBurstCardPhoto: (String) -> Boolean = { false },
    lookupPhotoAspect: (String) -> Float?,
    onUpdatePhotoAspect: (String, Float) -> Unit,
    onHiddenGridPhotoChanged: (String?) -> Unit,
    onEnsureGridPhotoVisible: suspend (String) -> Unit = {},
    onDarkBackdropChanged: (Boolean) -> Unit = {},
    selectedKeys: Set<String>,
    isImporting: Boolean,
    isDeleting: Boolean,
    autoLoadOriginal: Boolean,
    rotateLandscapeInPortrait: Boolean,
    enableRatingTools: Boolean,
    enableQuickOneTapRating: Boolean = false,
    quickRatingStar: Int = 5,
    autoAdvanceAfterRating: Boolean = false,
    focusPointDisplayMode: FocusPointDisplayMode = FocusPointDisplayMode.BREATHING,
    watermarkPreviewStyle: WatermarkStyle = WatermarkStyle.MINIMAL_PILL,
    watermarkExportMode: WatermarkExportMode = WatermarkExportMode.WATERMARK_ONLY,
    watermarkExportResolution: WatermarkExportResolution = WatermarkExportResolution.ORIGINAL,
    watermarkLookNameLanguage: WatermarkLookNameLanguage = WatermarkLookNameLanguage.ENGLISH,
    resolveLookMatch: (SdPhoto, PhotoMetadata?) -> A7cLookMatch? = { _, _ -> null },
    volumeNavigateEvents: SharedFlow<Int>,
    onToggleRotateLandscape: () -> Unit,
    onSetRating: (SdPhoto, Int) -> Unit,
    onToggleFlag: (SdPhoto, PhotoFlag) -> Unit,
    onToggleSelect: (String) -> Unit,
    onImportSingle: (SdPhoto, Boolean) -> Unit,
    onExportSingleWithWatermark: (SdPhoto, WatermarkStyle, PhotoMetadata?) -> Unit = { _, _, _ -> },
    onDeleteSingle: (SdPhoto) -> Unit,
    onShowMessage: (String) -> Unit,
    canCompare: Boolean = true,
    onPrepareCompareFold: (String) -> Unit = {},
    onStartCompare: (String) -> Unit = {},
    onClose: () -> Unit,
    initialRatingBarExpanded: Boolean = false,
    initialOriginalReady: Boolean? = null,
    initialOpenRectOverride: Rect? = null,
    skipOpenHero: Boolean = false,
    backHandlerEnabled: Boolean = true
) {
    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(0, (photos.size - 1).coerceAtLeast(0))) {
        photos.size
    }
    val safePage = pagerState.currentPage.coerceIn(0, (photos.size - 1).coerceAtLeast(0))
    val currentPhoto = photos[safePage]
    val initialPhoto = remember { photos[initialIndex.coerceIn(0, (photos.size - 1).coerceAtLeast(0))] }
    val isSelected = currentPhoto.key in selectedKeys
    val isBusy = isImporting || isDeleting
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val density = LocalDensity.current
    val selectedInsetPx = with(density) { 8.dp.toPx() }
    val statusBarTopPx = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
    val navBarBottomPx = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }
    val isFramedWatermark = watermarkPreviewStyle == WatermarkStyle.GALLERY_FRAME ||
        watermarkPreviewStyle == WatermarkStyle.AMBIENT_FRAME
    var overlayRootOffset by remember { mutableStateOf(Offset.Zero) }
    val measuredFramedPhotoRects = remember { mutableStateMapOf<String, Rect>() }
    val otgLoader = remember(context, isInspection) {
        if (isInspection) null else OtgThumbnailLoader.getImageLoader(context)
    }
    val scope = rememberCoroutineScope()

    val previewOriginalReady = initialOriginalReady ?: isInspection
    val originalRequested = remember {
        mutableStateMapOf<String, Boolean>().apply {
            if (isInspection && previewOriginalReady) put(initialPhoto.key, true)
        }
    }
    val originalLoaded = remember {
        mutableStateMapOf<String, Boolean>().apply {
            if (isInspection && previewOriginalReady) put(initialPhoto.key, true)
        }
    }
    val originalProgress = remember { mutableStateMapOf<String, Int>() }
    val originalFailed = remember { mutableStateMapOf<String, String>() }
    val originalRetryToken = remember { mutableStateMapOf<String, Int>() }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }
    var showChrome by remember { mutableStateOf(true) }
    var chromeRevealToken by remember { mutableIntStateOf(0) }
    var isRatingBarExpanded by remember { mutableStateOf(initialRatingBarExpanded) }
    var pendingAutoAdvanceJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Unified 128KB header metadata cache & iPhone-style swipe-up info sheet state
    val viewingCroppedKeys = remember { mutableStateMapOf<String, Boolean>() }
    val isCurrentViewingCrop = currentPhoto.hasCrop && viewingCroppedKeys[currentPhoto.key] == true
    val currentDisplayPhoto = remember(currentPhoto, isCurrentViewingCrop) {
        if (isCurrentViewingCrop) currentPhoto.toCroppedDisplayPhoto() else currentPhoto
    }
    val photoMetadataMap = remember { mutableStateMapOf<String, PhotoMetadata?>() }
    fun resolvePhotoAspect(photoKey: String, meta: PhotoMetadata? = photoMetadataMap[photoKey]): Float? {
        lookupPhotoAspect(photoKey)?.takeIf { it > 0.1f }?.let { return it }
        if (meta != null && meta.displayWidth > 0 && meta.displayHeight > 0) {
            return meta.displayWidth.toFloat() / meta.displayHeight.toFloat()
        }
        return null
    }
    val loadingMetadataKeys = remember { mutableStateMapOf<String, Boolean>() }
    var infoSheetProgress by remember { mutableFloatStateOf(0f) }
    var isInfoSheetOpen by remember { mutableStateOf(false) }
    var infoSheetAnimJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(currentDisplayPhoto.key, isInspection) {
        if (isInspection) return@LaunchedEffect
        val key = currentDisplayPhoto.key
        if (photoMetadataMap.containsKey(key)) return@LaunchedEffect
        val cached = OtgThumbnailLoader.getCachedMetadata(currentDisplayPhoto)
        if (cached != null) {
            photoMetadataMap[key] = cached
            return@LaunchedEffect
        }
        loadingMetadataKeys[key] = true
        try {
            val loaded = OtgThumbnailLoader.loadPhotoMetadata(context, currentDisplayPhoto)
            photoMetadataMap[key] = loaded
        } finally {
            loadingMetadataKeys.remove(key)
        }
    }

    fun animateInfoSheetTo(target: Float) {
        infoSheetAnimJob?.cancel()
        val clampedTarget = target.coerceIn(0f, 1f)
        isInfoSheetOpen = clampedTarget >= 0.5f
        val start = infoSheetProgress
        infoSheetAnimJob = scope.launch {
            val anim = Animatable(start)
            anim.animateTo(
                targetValue = clampedTarget,
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) {
                infoSheetProgress = value
            }
            infoSheetProgress = clampedTarget
        }
    }

    // Keep pager index valid if user deletes the last photo inside preview
    LaunchedEffect(photos.size) {
        if (photos.isNotEmpty() && pagerState.currentPage > photos.lastIndex) {
            pagerState.scrollToPage(photos.lastIndex)
        }
    }

    // One-shot hero open/close transition state
    val heroProgress = remember { Animatable(if (isInspection || skipOpenHero) 1f else 0f) }
    var isClosing by remember { mutableStateOf(false) }
    var isPreparingCompareFold by remember { mutableStateOf(false) }
    var isFoldingToCompare by remember { mutableStateOf(false) }
    val compareFoldProgress = remember { Animatable(0f) }
    val initialIsBurstCard = remember { isBurstCardPhoto(initialPhoto.key) }
    val openSourceRect = remember {
        initialOpenRectOverride ?: lookupPhotoBounds(initialPhoto.key)?.let { raw ->
            if (!initialIsBurstCard && initialPhoto.key in selectedKeys) raw.deflate(selectedInsetPx) else raw
        }
    }
    val openSourceCornerDp = remember {
        when {
            initialOpenRectOverride != null -> 16.dp
            initialIsBurstCard -> 16.dp
            initialPhoto.key in selectedKeys -> 14.dp
            else -> 6.dp
        }
    }

    val latestPhotos by rememberUpdatedState(photos)
    val latestSelectedKeys by rememberUpdatedState(selectedKeys)
    val latestRootSize by rememberUpdatedState(rootSize)
    val latestLookupPhotoBounds by rememberUpdatedState(lookupPhotoBounds)
    val latestIsBurstCardPhoto by rememberUpdatedState(isBurstCardPhoto)
    val latestOnHiddenGridPhotoChanged by rememberUpdatedState(onHiddenGridPhotoChanged)
    val latestOnEnsureGridPhotoVisible by rememberUpdatedState(onEnsureGridPhotoVisible)
    val latestOnDarkBackdropChanged by rememberUpdatedState(onDarkBackdropChanged)
    val latestOnClose by rememberUpdatedState(onClose)

    var closeStartCenter by remember { mutableStateOf<Offset?>(null) }
    var closeStartScale by remember { mutableFloatStateOf(1f) }
    var closeStartCornerDp by remember { mutableStateOf(0.dp) }
    var closeStartBackdropAlpha by remember { mutableFloatStateOf(1f) }
    var closeStartFramedRect by remember { mutableStateOf<Rect?>(null) }
    var closeTargetRect by remember { mutableStateOf<Rect?>(null) }
    var closeTargetCornerDp by remember { mutableStateOf(6.dp) }
    var closePhoto by remember { mutableStateOf<SdPhoto?>(null) }

    // Synchronous frame-exact gesture states (zero coroutine lag during drag / predictive back)
    var dismissOffsetY by remember { mutableFloatStateOf(0f) }
    var dismissReboundJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var predictiveBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var predictiveReboundJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Run graceful one-shot open animation on enter (skipped when revealed seamlessly under Compare exit)
    LaunchedEffect(Unit) {
        if (isInspection || skipOpenHero) return@LaunchedEffect
        if (initialOpenRectOverride == null) {
            latestOnHiddenGridPhotoChanged(initialPhoto.key)
        }
        heroProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = 0.84f,
                stiffness = 420f,
                visibilityThreshold = 0.004f
            )
        )
        if (!isClosing) {
            latestOnHiddenGridPhotoChanged(null)
        }
    }

    // Silently keep underlying grid aligned to settled photo so close ALWAYS flies back to exact cell
    LaunchedEffect(pagerState.settledPage, photos.size) {
        if (isInspection || isClosing) return@LaunchedEffect
        val settled = latestPhotos.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
        latestOnEnsureGridPhotoVisible(settled.key)
    }

    fun isRectOnScreen(rect: Rect?): Boolean {
        val curRoot = latestRootSize
        return rect != null &&
            rect.width > 1f && rect.height > 1f &&
            rect.bottom > 0f && rect.top < curRoot.height &&
            rect.right > 0f && rect.left < curRoot.width
    }

    // While dragging down or predictive-backing, keep the underlying grid/burst slot hidden
    // (eliminates duplicate photo underneath AND pre-zeros badgeReveal before landing!).
    val isGestureRevealingUnderlay = !isClosing && (dismissOffsetY > 0.5f || predictiveBackProgress > 0.005f)
    LaunchedEffect(isGestureRevealingUnderlay, currentPhoto.key) {
        if (isClosing) return@LaunchedEffect
        if (isGestureRevealingUnderlay) {
            if (isRectOnScreen(latestLookupPhotoBounds(currentPhoto.key))) {
                latestOnHiddenGridPhotoChanged(currentPhoto.key)
            } else {
                latestOnHiddenGridPhotoChanged(null)
            }
        } else if (heroProgress.value >= 0.999f) {
            latestOnHiddenGridPhotoChanged(null)
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { latestOnHiddenGridPhotoChanged(null) }
    }

    fun triggerClose() {
        if (isClosing) return
        val livePhotos = latestPhotos
        if (livePhotos.isEmpty()) {
            isClosing = true
            latestOnHiddenGridPhotoChanged(null)
            latestOnDarkBackdropChanged(false)
            latestOnClose()
            return
        }
        isClosing = true
        dismissReboundJob?.cancel()
        dismissReboundJob = null
        predictiveReboundJob?.cancel()
        predictiveReboundJob = null

        val livePage = pagerState.currentPage.coerceIn(0, livePhotos.lastIndex)
        val targetPhoto = livePhotos[livePage]
        closePhoto = targetPhoto

        val curRoot = latestRootSize
        val dy = dismissOffsetY
        val dragFrac = (dy / 700f).coerceIn(0f, 1f)
        val predP = predictiveBackProgress.coerceIn(0f, 1f)
        val edgeDir = if (predictiveBackEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
        val curTx = edgeDir * curRoot.width * 0.08f * predP
        val curScale = ((1f - dragFrac * 0.22f) * (1f - predP * 0.16f)).coerceIn(0.65f, 1f)
        val curCornerDp = maxOf(dragFrac * 16f, predP * 22f).dp

        // Exact visual center/scale/corner where the photo currently sits on screen
        closeStartCenter = Offset(
            x = curRoot.width / 2f + curTx,
            y = curRoot.height / 2f + dy
        )
        closeStartScale = curScale
        closeStartCornerDp = curCornerDp
        closeStartBackdropAlpha = (1f - maxOf(dragFrac, predP) * 1.8f).coerceIn(0f, 1f)

        if (isFramedWatermark && !isCurrentPageZoomed && infoSheetProgress <= 0.05f) {
            val baseFramed = measuredFramedPhotoRects[targetPhoto.key]
                ?: computeFramedWatermarkPhotoRect(
                    style = watermarkPreviewStyle,
                    rootSize = curRoot,
                    statusBarTopPx = statusBarTopPx,
                    navBarBottomPx = navBarBottomPx,
                    density = density,
                    safeAspect = (resolvePhotoAspect(targetPhoto.key) ?: (3f / 2f)).coerceIn(0.42f, 2.45f)
                )
            if (baseFramed != null) {
                val rootCenter = Offset(curRoot.width / 2f, curRoot.height / 2f)
                val fCenter = rootCenter + (baseFramed.center - rootCenter) * curScale + Offset(curTx, dy)
                val fW = baseFramed.width * curScale
                val fH = baseFramed.height * curScale
                closeStartFramedRect = Rect(
                    left = fCenter.x - fW / 2f,
                    top = fCenter.y - fH / 2f,
                    right = fCenter.x + fW / 2f,
                    bottom = fCenter.y + fH / 2f
                )
                closeStartCornerDp = maxOf(framedWatermarkPhotoCornerDp(watermarkPreviewStyle), curCornerDp)
            } else {
                closeStartFramedRect = null
            }
        } else {
            closeStartFramedRect = null
        }

        val targetIsBurstCard = latestIsBurstCardPhoto(targetPhoto.key)
        val targetSelected = targetPhoto.key in latestSelectedKeys
        closeTargetCornerDp = when {
            targetIsBurstCard -> 16.dp
            targetSelected -> 14.dp
            else -> 6.dp
        }

        // Synchronously resolve on-screen target rect & hide target card before first close frame
        val initialRawTarget = latestLookupPhotoBounds(targetPhoto.key)
        val initialOnScreen = isRectOnScreen(initialRawTarget)
        if (initialOnScreen && initialRawTarget != null) {
            closeTargetRect = if (!targetIsBurstCard && targetSelected) {
                initialRawTarget.deflate(selectedInsetPx)
            } else {
                initialRawTarget
            }
            latestOnHiddenGridPhotoChanged(targetPhoto.key)
        } else {
            // Clear any previously hidden slot while scrolling/waiting for an off-screen target
            closeTargetRect = null
            latestOnHiddenGridPhotoChanged(null)
        }

        scope.launch {
            if (!initialOnScreen) {
                latestOnEnsureGridPhotoVisible(targetPhoto.key)
                var resolvedRaw: Rect? = null
                var resolvedOnScreen = false
                for (attempt in 0 until 2) {
                    androidx.compose.runtime.withFrameNanos { }
                    val candidate = latestLookupPhotoBounds(targetPhoto.key)
                    if (isRectOnScreen(candidate)) {
                        resolvedRaw = candidate
                        resolvedOnScreen = true
                        break
                    }
                }
                closeTargetRect = if (resolvedOnScreen && resolvedRaw != null) {
                    if (!targetIsBurstCard && targetSelected) {
                        resolvedRaw.deflate(selectedInsetPx)
                    } else {
                        resolvedRaw
                    }
                } else {
                    null
                }
                latestOnHiddenGridPhotoChanged(if (resolvedOnScreen) targetPhoto.key else null)
            }

            heroProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.84f,
                    stiffness = 430f
                )
            )
            latestOnHiddenGridPhotoChanged(null)
            latestOnDarkBackdropChanged(false)
            latestOnClose()
        }
    }
    val latestTriggerClose by rememberUpdatedState(::triggerClose)

    // True Android 14+ Predictive Back: scale/shift/round live with finger, then seamlessly launch Hero close.
    // Keep enabled = backHandlerEnabled while mounted (never tie to !isClosing so committing back never self-cancels).
    PredictiveBackHandler(enabled = backHandlerEnabled) { progressFlow ->
        predictiveReboundJob?.cancel()
        predictiveReboundJob = null
        try {
            progressFlow.collect { backEvent ->
                if (!isClosing) {
                    predictiveBackEdge = backEvent.swipeEdge
                    predictiveBackProgress = backEvent.progress.coerceIn(0f, 1f)
                }
            }
            if (!isClosing) {
                latestTriggerClose()
            }
        } catch (_: CancellationException) {
            if (!isClosing) {
                val startP = predictiveBackProgress
                predictiveReboundJob = scope.launch {
                    val rebound = Animatable(startP)
                    rebound.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.85f,
                            stiffness = Spring.StiffnessMedium
                        )
                    ) {
                        predictiveBackProgress = value
                    }
                }
            }
        }
    }

    // Predictive Back for swipe-up metadata sheet: discrete enabled flag prevents self-canceling mid-swipe below 0.04f
    PredictiveBackHandler(enabled = isInfoSheetOpen && !isClosing && backHandlerEnabled) { progressFlow ->
        infoSheetAnimJob?.cancel()
        val startP = infoSheetProgress.coerceIn(0f, 1f)
        try {
            progressFlow.collect { backEvent ->
                infoSheetProgress = (startP * (1f - backEvent.progress.coerceIn(0f, 1f) * 0.75f)).coerceIn(0f, 1f)
            }
            animateInfoSheetTo(0f)
        } catch (_: CancellationException) {
            animateInfoSheetTo(1f)
        }
    }

    LaunchedEffect(safePage, currentPhoto.key) {
        pendingAutoAdvanceJob?.cancel()
        pendingAutoAdvanceJob = null
        isCurrentPageZoomed = false
        isInfoSheetOpen = false
        if (infoSheetProgress > 0.001f) {
            infoSheetAnimJob?.cancel()
            infoSheetProgress = 0f
        }
    }

    fun scheduleAutoAdvanceIfNeeded(previousRating: Int, effectiveNextRating: Int) {
        pendingAutoAdvanceJob?.cancel()
        pendingAutoAdvanceJob = null
        if (!shouldAutoAdvanceAfterRating(previousRating, effectiveNextRating, autoAdvanceAfterRating)) {
            return
        }
        val originPage = pagerState.currentPage
        val originKey = currentPhoto.key
        if (originPage >= latestPhotos.lastIndex) return
        pendingAutoAdvanceJob = scope.launch {
            delay(240L)
            pendingAutoAdvanceJob = null
            if (!isClosing &&
                !pagerState.isScrollInProgress &&
                pagerState.currentPage == originPage &&
                latestPhotos.getOrNull(originPage)?.key == originKey &&
                originPage < latestPhotos.lastIndex
            ) {
                scope.launch {
                    pagerState.animateScrollToPage(originPage + 1)
                }
            }
        }
    }

    LaunchedEffect(volumeNavigateEvents, photos.size) {
        volumeNavigateEvents.collect { delta ->
            if (photos.isNotEmpty() && !isClosing) {
                val target = (pagerState.currentPage + delta).coerceIn(0, photos.lastIndex)
                if (target != pagerState.currentPage) {
                    pagerState.animateScrollToPage(target)
                }
            }
        }
    }

    LaunchedEffect(pagerState.settledPage, photos, autoLoadOriginal, isCurrentViewingCrop) {
        if (!autoLoadOriginal) return@LaunchedEffect
        val settled = photos.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
        val target = if (settled.hasCrop && viewingCroppedKeys[settled.key] == true) {
            settled.toCroppedDisplayPhoto()
        } else {
            settled
        }
        if (originalRequested[target.key] != true) {
            delay(220L)
            originalRequested[target.key] = true
        }
    }

    val t = heroProgress.value.coerceIn(0f, 1f)
    val isHeroInFlight = isClosing || (!isInspection && !skipOpenHero && t < 0.992f)
    val dragFraction = (dismissOffsetY / 700f).coerceIn(0f, 1f)
    val predFraction = predictiveBackProgress.coerceIn(0f, 1f)
    val combinedExitFraction = maxOf(dragFraction, predFraction)
    val dragBgAlpha = (1f - combinedExitFraction * 0.85f).coerceIn(0.15f, 1f)
    val gestureScale = ((1f - dragFraction * 0.22f) * (1f - predFraction * 0.16f)).coerceIn(0.65f, 1f)
    val gestureTx = (if (predictiveBackEdge == BackEventCompat.EDGE_LEFT) 1f else -1f) *
        rootSize.width * 0.08f * predFraction
    val gestureCornerDp = maxOf(dragFraction * 16f, predFraction * 22f).dp
    val sheetP = infoSheetProgress.coerceIn(0f, 1f)
    val sheetHeightPx = (rootSize.height * 0.64f).coerceAtLeast(1f)
    // Dock preview photo cleanly inside the safe band between statusBarTop and sheet top (zero collision with Dynamic Island)
    val safeBandTop = statusBarTopPx + with(density) { 8.dp.toPx() }
    val safeBandBottom = (rootSize.height - sheetHeightPx - with(density) { 8.dp.toPx() }).coerceAtLeast(safeBandTop + 60f)
    val safeBandCenterY = (safeBandTop + safeBandBottom) * 0.5f
    val safeBandH = (safeBandBottom - safeBandTop).coerceAtLeast(1f)
    val targetDockScale = if (rootSize.height > 0) (safeBandH / rootSize.height.toFloat()).coerceIn(0.24f, 0.44f) else 0.34f
    val sheetDockTy = (safeBandCenterY - rootSize.height * 0.5f) * sheetP
    val sheetDockScale = lerpFloat(1f, targetDockScale, sheetP)
    val combinedPhotoScale = gestureScale * sheetDockScale
    val combinedCornerDp = maxOf(gestureCornerDp, (sheetP * 14f).dp)

    val foldP = compareFoldProgress.value.coerceIn(0f, 1f)
    val effectiveBgAlpha = (t * dragBgAlpha * (1f - foldP)).coerceIn(0f, 1f)
    val chromeVisible = showChrome && !isClosing && !isFoldingToCompare && t > 0.78f && dismissOffsetY < 24f && predFraction < 0.04f && sheetP < 0.04f

    val isDarkBackdrop = effectiveBgAlpha > 0.45f
    LaunchedEffect(isDarkBackdrop) {
        onDarkBackdropChanged(isDarkBackdrop)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    overlayRootOffset = coords.positionInRoot()
                }
            }
            .background(Color.Black.copy(alpha = effectiveBgAlpha))
            .pointerInput(isCurrentPageZoomed, isClosing, sheetHeightPx) {
                if (isCurrentPageZoomed || isClosing) return@pointerInput
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var verticalMode = 0 // 0 = unlocked, 1 = dismiss down, 2 = info sheet up/down
                    var lockedHorizontal = false
                    val startedWithSheetOpen = infoSheetProgress > 0.04f
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val activePointers = event.changes.count { it.pressed }
                            if (activePointers != 1) {
                                break
                            }
                            val change = event.changes.first()
                            val delta = change.positionChange()
                            if (verticalMode == 0 && !lockedHorizontal) {
                                totalDx += delta.x
                                totalDy += delta.y
                                if (abs(totalDy) > touchSlop || abs(totalDx) > touchSlop) {
                                    if (abs(totalDy) > abs(totalDx) * 1.4f) {
                                        if (startedWithSheetOpen) {
                                            verticalMode = 2
                                            infoSheetAnimJob?.cancel()
                                        } else if (totalDy > 0f) {
                                            verticalMode = 1
                                            dismissReboundJob?.cancel()
                                        } else {
                                            verticalMode = 2
                                            infoSheetAnimJob?.cancel()
                                        }
                                    } else {
                                        lockedHorizontal = true
                                    }
                                }
                            }
                            when (verticalMode) {
                                1 -> {
                                    dismissOffsetY = (dismissOffsetY + delta.y).coerceAtLeast(0f)
                                    change.consume()
                                }
                                2 -> {
                                    val nextP = infoSheetProgress - (delta.y / sheetHeightPx)
                                    infoSheetProgress = nextP.coerceIn(0f, 1.04f)
                                    change.consume()
                                }
                                else -> if (lockedHorizontal) break
                            }
                        }
                    } finally {
                        if (verticalMode == 1 && !isClosing) {
                            if (dismissOffsetY > 180f) {
                                latestTriggerClose()
                            } else {
                                val startY = dismissOffsetY
                                dismissReboundJob?.cancel()
                                dismissReboundJob = scope.launch {
                                    val rebound = Animatable(startY)
                                    rebound.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = 0.85f,
                                            stiffness = Spring.StiffnessMedium
                                        )
                                    ) {
                                        dismissOffsetY = value
                                    }
                                }
                            }
                        } else if (verticalMode == 2 && !isClosing) {
                            val openTarget = if (startedWithSheetOpen) {
                                if (infoSheetProgress < 0.78f) 0f else 1f
                            } else {
                                if (infoSheetProgress > 0.22f) 1f else 0f
                            }
                            animateInfoSheetTo(openTarget)
                        }
                    }
                }
            }
    ) {
        // Live interactive pager (hidden while hero or compare-fold transition is in flight -> 0px handoff)
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0,
            pageSpacing = 12.dp,
            userScrollEnabled = !isCurrentPageZoomed && !isHeroInFlight && !isFoldingToCompare && dismissOffsetY < 1f && predFraction < 0.01f && sheetP < 0.02f,
            key = { index -> photos.getOrNull(index)?.key ?: index },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Stay visible until foldP actually moves (> 0.001f) so pre-fold layout frames never flash black
                    alpha = if (isHeroInFlight || foldP > 0.001f) 0f else 1f
                    translationX = gestureTx
                    translationY = dismissOffsetY + sheetDockTy
                    scaleX = combinedPhotoScale
                    scaleY = combinedPhotoScale
                    if (combinedCornerDp > 0.5.dp) {
                        shape = RoundedCornerShape(combinedCornerDp)
                        clip = true
                    }
                }
        ) { page ->
            val photo = photos.getOrNull(page) ?: return@HorizontalPager
            val isActivePage = pagerState.currentPage == page
            val pageViewingCrop = photo.hasCrop && viewingCroppedKeys[photo.key] == true
            val pageDisplayPhoto = remember(photo, pageViewingCrop) {
                if (pageViewingCrop) photo.toCroppedDisplayPhoto() else photo
            }
            key(pageDisplayPhoto.key) {
                val pageMeta = photoMetadataMap[pageDisplayPhoto.key]
                var resolvedPageAspect by remember(pageDisplayPhoto.key) { mutableFloatStateOf(0f) }
                val pageAspect = if (pageViewingCrop) {
                    if (pageMeta != null && pageMeta.displayWidth > 0 && pageMeta.displayHeight > 0) {
                        pageMeta.displayWidth.toFloat() / pageMeta.displayHeight.toFloat()
                    } else {
                        0f
                    }
                } else {
                    resolvePhotoAspect(photo.key, pageMeta) ?: 0f
                }
                val effectivePageAspect = when {
                    resolvedPageAspect > 0.1f -> resolvedPageAspect
                    pageAspect > 0.1f -> pageAspect
                    else -> 3f / 2f
                }
                val pageLookMatch = remember(photo.key, photo.lastModified, pageMeta) {
                    resolveLookMatch(photo, pageMeta)
                }
                val pageWatermarkInfo = remember(pageLookMatch, pageMeta, photo.lastModified, watermarkLookNameLanguage) {
                    WatermarkInfoBuilder.build(
                        lookMatch = pageLookMatch,
                        metadata = pageMeta,
                        fallbackLastModifiedMillis = photo.lastModified,
                        lookNameLanguage = watermarkLookNameLanguage
                    )
                }

                val isPageZoomed = isActivePage && isCurrentPageZoomed
                Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = if (isFramedWatermark && !isPageZoomed && sheetP <= 0.02f) 0f else 1f
                            }
                    ) {
                        ZoomablePhotoPage(
                            photo = pageDisplayPhoto,
                            isActivePage = isActivePage,
                            otgLoader = otgLoader,
                            wantOriginal = originalRequested[pageDisplayPhoto.key] == true,
                            rotateLandscapeInPortrait = rotateLandscapeInPortrait,
                            initialAspectRatio = pageAspect,
                            retryToken = originalRetryToken[pageDisplayPhoto.key] ?: 0,
                            onRequestOriginal = {
                                originalFailed.remove(pageDisplayPhoto.key)
                                originalRequested[pageDisplayPhoto.key] = true
                            },
                            onOriginalProgress = { pct -> originalProgress[pageDisplayPhoto.key] = pct },
                            onOriginalReady = {
                                originalFailed.remove(pageDisplayPhoto.key)
                                originalLoaded[pageDisplayPhoto.key] = true
                            },
                            onOriginalFailed = { reason ->
                                originalFailed[pageDisplayPhoto.key] = reason
                                originalProgress.remove(pageDisplayPhoto.key)
                                if (isActivePage) {
                                    onShowMessage(context.getString(R.string.preview_original_failed, reason))
                                }
                            },
                            onZoomInteractionChanged = { zoomed ->
                                if (pagerState.currentPage == page) {
                                    isCurrentPageZoomed = zoomed
                                }
                            },
                            onSingleTap = {
                                if (infoSheetProgress > 0.04f) {
                                    animateInfoSheetTo(0f)
                                } else {
                                    val nextChrome = !showChrome
                                    showChrome = nextChrome
                                    if (nextChrome) {
                                        chromeRevealToken += 1
                                    }
                                }
                            },
                            photoMetadata = pageMeta,
                            focusPointDisplayMode = if (pageViewingCrop) FocusPointDisplayMode.OFF else focusPointDisplayMode,
                            chromeRevealToken = if (isActivePage) chromeRevealToken else 0,
                            suppressFocusOverlay = isHeroInFlight || sheetP > 0.04f || dismissOffsetY > 4f,
                            onAspectRatioResolved = { ratio ->
                                if (ratio > 0.1f) {
                                    resolvedPageAspect = ratio
                                    if (!pageViewingCrop) {
                                        onUpdatePhotoAspect(photo.key, ratio)
                                    }
                                }
                            }
                        )
                    }

                    if (!isHeroInFlight && !isClosing && foldP <= 0.001f) {
                        FullScreenPhotoWatermarkLayer(
                            style = watermarkPreviewStyle,
                            info = pageWatermarkInfo,
                            photo = pageDisplayPhoto,
                            otgLoader = otgLoader,
                            photoAspect = effectivePageAspect,
                            rotateLandscapeInPortrait = rotateLandscapeInPortrait,
                            isZoomed = isPageZoomed || sheetP > 0.05f,
                            backdropAlpha = if (isActivePage && isFramedWatermark) {
                                (1f - combinedExitFraction * 1.8f).coerceIn(0f, 1f)
                            } else {
                                1f
                            },
                            rootOffset = overlayRootOffset,
                            onFramedPhotoBoundsChanged = { rect ->
                                if (isActivePage &&
                                    abs(pagerState.currentPageOffsetFraction) < 0.005f &&
                                    dismissOffsetY < 1f &&
                                    predFraction < 0.01f &&
                                    sheetP < 0.01f &&
                                    !isHeroInFlight &&
                                    !isFoldingToCompare
                                ) {
                                    measuredFramedPhotoRects[pageDisplayPhoto.key] = rect
                                }
                            }
                        )
                    }
                }
            }
        }

        // One-shot GPU-smooth Hero Photo transition layer:
        // Continuously interpolates center, size, corner radius, and 0° <-> 90° rotation for landscape-in-portrait!
        // For framed watermarks (GALLERY_FRAME / AMBIENT_FRAME), flies directly to/from the inset photo frame
        // while smoothly fading the mat / ambient blur backdrop behind it.
        val activeHeroLoader = otgLoader
        if (isHeroInFlight && activeHeroLoader != null && rootSize.width > 0 && rootSize.height > 0) {
            val heroPhoto = if (isClosing) (closePhoto ?: currentPhoto) else initialPhoto
            val heroAspect = (resolvePhotoAspect(heroPhoto.key, photoMetadataMap[heroPhoto.key]) ?: (3f / 2f)).coerceAtLeast(0.2f)
            val heroSafeAspect = heroAspect.coerceIn(0.42f, 2.45f)
            val heroMeta = photoMetadataMap[heroPhoto.key]
            val heroLookMatch = remember(heroPhoto.key, heroPhoto.lastModified, heroMeta) {
                resolveLookMatch(heroPhoto, heroMeta)
            }
            val heroWmInfo = remember(heroLookMatch, heroMeta, heroPhoto.lastModified, watermarkLookNameLanguage) {
                WatermarkInfoBuilder.build(
                    lookMatch = heroLookMatch,
                    metadata = heroMeta,
                    fallbackLastModifiedMillis = heroPhoto.lastModified,
                    lookNameLanguage = watermarkLookNameLanguage
                )
            }

            val enterFramedRect = if (isFramedWatermark && !isClosing) {
                computeFramedWatermarkPhotoRect(
                    style = watermarkPreviewStyle,
                    rootSize = rootSize,
                    statusBarTopPx = statusBarTopPx,
                    navBarBottomPx = navBarBottomPx,
                    density = density,
                    safeAspect = heroSafeAspect,
                    hasGalleryExif = heroWmInfo.galleryExifParts.isNotEmpty()
                )
            } else {
                null
            }
            val activeCloseFramed = if (isClosing) closeStartFramedRect else null
            val useFramedHero = enterFramedRect != null || activeCloseFramed != null

            if (useFramedHero) {
                val frameBackdropAlpha = if (isClosing) {
                    (closeStartBackdropAlpha * ((t - 0.25f) / 0.75f).coerceIn(0f, 1f))
                } else {
                    ((t - 0.20f) / 0.80f).coerceIn(0f, 1f)
                }
                FullScreenPhotoWatermarkLayer(
                    style = watermarkPreviewStyle,
                    info = heroWmInfo,
                    photo = heroPhoto,
                    otgLoader = activeHeroLoader,
                    photoAspect = heroSafeAspect,
                    rotateLandscapeInPortrait = false,
                    isZoomed = false,
                    backdropAlpha = frameBackdropAlpha,
                    photoAlpha = 0f,
                    modifier = Modifier.graphicsLayer {
                        if (!isClosing) {
                            val s = lerpFloat(0.96f, 1f, t)
                            scaleX = s
                            scaleY = s
                        }
                    }
                )
            }

            val heroWillRotate90 = !useFramedHero &&
                rotateLandscapeInPortrait &&
                rootSize.height > rootSize.width &&
                heroAspect > 1.05f

            val unrotFitted = computeHeroFittedRect(rootSize, heroAspect)
            val rotateFillScale = if (heroWillRotate90 && unrotFitted.height > 1f) {
                computeHeroFittedRect(rootSize, 1f / heroAspect).width / unrotFitted.height
            } else {
                1f
            }
            val fullUnrotW = unrotFitted.width * rotateFillScale
            val fullUnrotH = unrotFitted.height * rotateFillScale
            val targetRotDeg = if (heroWillRotate90) 90f else 0f

            val smallRect = if (isClosing) closeTargetRect else openSourceRect
            val smallCorner = if (isClosing) closeTargetCornerDp else openSourceCornerDp
            val largeCenter = when {
                activeCloseFramed != null -> activeCloseFramed.center
                enterFramedRect != null -> enterFramedRect.center
                isClosing -> closeStartCenter ?: Offset(rootSize.width / 2f, rootSize.height / 2f)
                else -> Offset(rootSize.width / 2f, rootSize.height / 2f)
            }
            val largeScale = if (isClosing) closeStartScale else 1f
            val largeCorner = when {
                activeCloseFramed != null -> closeStartCornerDp
                enterFramedRect != null -> framedWatermarkPhotoCornerDp(watermarkPreviewStyle)
                isClosing -> closeStartCornerDp
                else -> 0.dp
            }
            val largeW = when {
                activeCloseFramed != null -> activeCloseFramed.width
                enterFramedRect != null -> enterFramedRect.width
                else -> fullUnrotW * largeScale
            }
            val largeH = when {
                activeCloseFramed != null -> activeCloseFramed.height
                enterFramedRect != null -> enterFramedRect.height
                else -> fullUnrotH * largeScale
            }

            if (smallRect != null) {
                val rawCenterX = lerpFloat(smallRect.center.x, largeCenter.x, t)
                val rawCenterY = lerpFloat(smallRect.center.y, largeCenter.y, t)
                val rawW = lerpFloat(smallRect.width, largeW, t).coerceAtLeast(1f)
                val rawH = lerpFloat(smallRect.height, largeH, t).coerceAtLeast(1f)
                val curRotDeg = lerpFloat(0f, targetRotDeg, t)

                // Bounding-box envelope keeps rotating landscape hero strictly inside screen bounds at all angles
                val curW: Float
                val curH: Float
                val curCenterX: Float
                val curCenterY: Float
                if (abs(curRotDeg) > 0.25f) {
                    val rad = Math.toRadians(curRotDeg.toDouble())
                    val cosA = abs(cos(rad)).toFloat()
                    val sinA = abs(sin(rad)).toFloat()
                    val bbW = rawW * cosA + rawH * sinA
                    val bbH = rawW * sinA + rawH * cosA
                    val maxW = rootSize.width.toFloat()
                    val maxH = rootSize.height.toFloat()
                    val envScale = minOf(
                        1f,
                        if (bbW > 1f) maxW / bbW else 1f,
                        if (bbH > 1f) maxH / bbH else 1f
                    )
                    curW = (rawW * envScale).coerceAtLeast(1f)
                    curH = (rawH * envScale).coerceAtLeast(1f)
                    val halfBbW = (curW * cosA + curH * sinA) / 2f
                    val halfBbH = (curW * sinA + curH * cosA) / 2f
                    curCenterX = if (halfBbW * 2f <= maxW) rawCenterX.coerceIn(halfBbW, maxW - halfBbW) else maxW / 2f
                    curCenterY = if (halfBbH * 2f <= maxH) rawCenterY.coerceIn(halfBbH, maxH - halfBbH) else maxH / 2f
                } else {
                    curW = rawW
                    curH = rawH
                    curCenterX = rawCenterX
                    curCenterY = rawCenterY
                }

                val curCornerDp = lerpDp(smallCorner, largeCorner, t).coerceAtLeast(0.dp)
                val wDp = with(density) { curW.toDp() }
                val hDp = with(density) { curH.toDp() }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                        .offset {
                            IntOffset(
                                (curCenterX - curW / 2f).roundToInt(),
                                (curCenterY - curH / 2f).roundToInt()
                            )
                        }
                        .size(width = wDp, height = hDp)
                        .graphicsLayer {
                            rotationZ = curRotDeg
                            shape = RoundedCornerShape(curCornerDp)
                            clip = true
                        }
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(OtgThumbRequest(heroPhoto, OtgImageQuality.GRID_THUMB))
                            .crossfade(false)
                            .build(),
                        imageLoader = activeHeroLoader,
                        contentDescription = heroPhoto.name,
                        contentScale = ContentScale.Crop,
                        onSuccess = { res ->
                            val d = res.result.drawable
                            if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                                onUpdatePhotoAspect(
                                    heroPhoto.key,
                                    d.intrinsicWidth.toFloat() / d.intrinsicHeight.toFloat()
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isClosing) {
                        // Layer HD preview on top during close so there is zero sharpness dip
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(OtgThumbRequest(heroPhoto, OtgImageQuality.FULL_PREVIEW))
                                .crossfade(false)
                                .build(),
                            imageLoader = activeHeroLoader,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            } else {
                // Fallback when target cell is unavailable: graceful scale + fade preserving current orientation
                val fallbackScale = lerpFloat(0.86f, 1f, t)
                val wDp = with(density) { largeW.coerceAtLeast(1f).toDp() }
                val hDp = with(density) { largeH.coerceAtLeast(1f).toDp() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                        .offset {
                            IntOffset(
                                (largeCenter.x - largeW / 2f).roundToInt(),
                                (largeCenter.y - largeH / 2f).roundToInt()
                            )
                        }
                        .size(width = wDp, height = hDp)
                        .graphicsLayer {
                            alpha = t
                            scaleX = fallbackScale
                            scaleY = fallbackScale
                            rotationZ = targetRotDeg
                            shape = RoundedCornerShape(lerpDp(16.dp, largeCorner, t))
                            clip = true
                        }
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(OtgThumbRequest(heroPhoto, OtgImageQuality.FULL_PREVIEW))
                            .crossfade(false)
                            .build(),
                        imageLoader = activeHeroLoader,
                        contentDescription = heroPhoto.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // Pixel-exact fold-to-compare transition layer: interpolates directly to CompareAnchorEdgeDock (62x128dp, CenterStart + top 24dp)
        if (isFoldingToCompare && activeHeroLoader != null && rootSize.width > 0 && rootSize.height > 0) {
            val foldAspect = (resolvePhotoAspect(currentPhoto.key, photoMetadataMap[currentPhoto.key]) ?: (3f / 2f)).coerceAtLeast(0.2f)
            val foldSafeAspect = foldAspect.coerceIn(0.42f, 2.45f)
            val foldMeta = photoMetadataMap[currentPhoto.key]
            val foldLookMatch = remember(currentPhoto.key, currentPhoto.lastModified, foldMeta) {
                resolveLookMatch(currentPhoto, foldMeta)
            }
            val foldWmInfo = remember(foldLookMatch, foldMeta, currentPhoto.lastModified, watermarkLookNameLanguage) {
                WatermarkInfoBuilder.build(
                    lookMatch = foldLookMatch,
                    metadata = foldMeta,
                    fallbackLastModifiedMillis = currentPhoto.lastModified,
                    lookNameLanguage = watermarkLookNameLanguage
                )
            }
            val foldFramedRect = if (isFramedWatermark && !isCurrentPageZoomed) {
                measuredFramedPhotoRects[currentPhoto.key]
                    ?: computeFramedWatermarkPhotoRect(
                        style = watermarkPreviewStyle,
                        rootSize = rootSize,
                        statusBarTopPx = statusBarTopPx,
                        navBarBottomPx = navBarBottomPx,
                        density = density,
                        safeAspect = foldSafeAspect,
                        hasGalleryExif = foldWmInfo.galleryExifParts.isNotEmpty()
                    )
            } else {
                null
            }
            if (foldFramedRect != null) {
                FullScreenPhotoWatermarkLayer(
                    style = watermarkPreviewStyle,
                    info = foldWmInfo,
                    photo = currentPhoto,
                    otgLoader = activeHeroLoader,
                    photoAspect = foldSafeAspect,
                    rotateLandscapeInPortrait = false,
                    isZoomed = false,
                    backdropAlpha = (1f - foldP * 2.5f).coerceIn(0f, 1f),
                    photoAlpha = 0f
                )
            }

            val foldRotated = foldFramedRect == null &&
                rotateLandscapeInPortrait &&
                rootSize.height > rootSize.width &&
                foldAspect > 1.05f
            val unrotFitted = computeHeroFittedRect(rootSize, foldAspect)
            val rotFillScale = if (foldRotated && unrotFitted.height > 1f) {
                computeHeroFittedRect(rootSize, 1f / foldAspect).width / unrotFitted.height
            } else {
                1f
            }
            val startW = foldFramedRect?.width ?: (unrotFitted.width * rotFillScale)
            val startH = foldFramedRect?.height ?: (unrotFitted.height * rotFillScale)
            val startRot = if (foldRotated) 90f else 0f
            val startCenterX = foldFramedRect?.center?.x ?: (rootSize.width / 2f)
            val startCenterY = foldFramedRect?.center?.y ?: (rootSize.height / 2f)
            val startCornerDp = if (foldFramedRect != null) framedWatermarkPhotoCornerDp(watermarkPreviewStyle) else 0.dp

            val dockW = with(density) { 62.dp.toPx() }
            val dockH = with(density) { 128.dp.toPx() }
            val dockCenterX = dockW / 2f
            val dockCenterY = rootSize.height / 2f + with(density) { 12.dp.toPx() }

            val rawFoldP = compareFoldProgress.value
            val curW = lerpFloat(startW, dockW, rawFoldP).coerceAtLeast(1f)
            val curH = lerpFloat(startH, dockH, rawFoldP).coerceAtLeast(1f)
            val curCx = lerpFloat(startCenterX, dockCenterX, rawFoldP)
            val curCy = lerpFloat(startCenterY, dockCenterY, rawFoldP)
            val curRot = lerpFloat(startRot, 0f, foldP)
            val startEdgeCornerDp = lerpDp(startCornerDp, 0.dp, foldP).coerceAtLeast(0.dp)
            val endCornerDp = lerpDp(startCornerDp, 16.dp, foldP).coerceAtLeast(0.dp)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                    .offset {
                        IntOffset(
                            (curCx - curW / 2f).roundToInt(),
                            (curCy - curH / 2f).roundToInt()
                        )
                    }
                    .size(
                        width = with(density) { curW.toDp() },
                        height = with(density) { curH.toDp() }
                    )
                    .graphicsLayer {
                        rotationZ = curRot
                        shape = RoundedCornerShape(
                            topStart = startEdgeCornerDp,
                            bottomStart = startEdgeCornerDp,
                            topEnd = endCornerDp,
                            bottomEnd = endCornerDp
                        )
                        clip = true
                    }
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(OtgThumbRequest(currentPhoto, OtgImageQuality.GRID_THUMB))
                        .crossfade(false)
                        .build(),
                    imageLoader = activeHeroLoader,
                    contentDescription = currentPhoto.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(OtgThumbRequest(currentPhoto, OtgImageQuality.FULL_PREVIEW))
                        .crossfade(false)
                        .build(),
                    imageLoader = activeHeroLoader,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Top HUD bar with smooth immersive reveal & morphing original status ring/pill
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(220, easing = EmphasizedDecelerate)) +
                slideInVertically(tween(220, easing = EmphasizedDecelerate)) { -it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { latestTriggerClose() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.common_back), tint = Color.White)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isCurrentViewingCrop) "CROP / ${currentPhoto.name}" else currentPhoto.name,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildString {
                        append("${safePage + 1} / ${photos.size} · ${formatSize(currentDisplayPhoto.sizeBytes)}")
                        if (isCurrentViewingCrop) {
                            val cropMeta = photoMetadataMap[currentDisplayPhoto.key]
                            val aspectStr = formatCropAspectLabel(cropMeta?.displayWidth ?: 0, cropMeta?.displayHeight ?: 0)
                            append(
                                if (aspectStr != null) {
                                    context.getString(R.string.preview_crop_aspect_suffix, aspectStr)
                                } else {
                                    context.getString(R.string.preview_crop_suffix)
                                }
                            )
                            if (currentPhoto.cropImported) append(context.getString(R.string.preview_crop_imported_suffix))
                        } else {
                            currentPhoto.primaryRawExt?.let { append(" · +$it") }
                            if (currentPhoto.hasCrop) append(context.getString(R.string.preview_has_crop_suffix))
                            if (currentPhoto.imported) append(context.getString(R.string.preview_imported_suffix))
                        }
                    }
                    Text(
                        text = subtitle,
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (canCompare) {
                    IconButton(
                        onClick = {
                            if (!isClosing && !isPreparingCompareFold && !isFoldingToCompare) {
                                isPreparingCompareFold = true
                                scope.launch {
                                    // Expand burst groups & switch sticky bar behind the 100% opaque black fullscreen curtain first
                                    // while HorizontalPager remains 100% visible (zero black frame!)
                                    onPrepareCompareFold(currentPhoto.key)
                                    isFoldingToCompare = true
                                    androidx.compose.runtime.withFrameNanos { }
                                    androidx.compose.runtime.withFrameNanos { }
                                    compareFoldProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = spring(
                                            dampingRatio = 0.74f,
                                            stiffness = 380f
                                        )
                                    )
                                    onDarkBackdropChanged(false)
                                    onStartCompare(currentPhoto.key)
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Compare,
                            contentDescription = stringResource(R.string.preview_compare_cd),
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                val isCurrentLandscape = (resolvePhotoAspect(currentPhoto.key) ?: (3f / 2f)) > 1.05f
                val showRotateActive = rotateLandscapeInPortrait && isCurrentLandscape
                val cardPickColors = LocalCardPickColors.current
                val rotateBtnBg by animateColorAsState(
                    targetValue = if (showRotateActive) cardPickColors.darkroomAccentContainer else Color.Transparent,
                    animationSpec = tween(200),
                    label = "rotateBtnBg"
                )
                val rotateBtnTint by animateColorAsState(
                    targetValue = when {
                        showRotateActive -> cardPickColors.darkroomAccent
                        !isCurrentLandscape -> Color.White.copy(alpha = 0.42f)
                        else -> Color.White.copy(alpha = 0.85f)
                    },
                    animationSpec = tween(200),
                    label = "rotateBtnTint"
                )
                IconButton(
                    onClick = onToggleRotateLandscape,
                    colors = IconButtonDefaults.iconButtonColors(containerColor = rotateBtnBg)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ScreenRotation,
                        contentDescription = stringResource(if (rotateLandscapeInPortrait) R.string.preview_rotate_off_cd else R.string.preview_rotate_on_cd),
                        tint = rotateBtnTint,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Fixed 40dp HD icon slot so ScreenRotation never shifts horizontally across states
                key(currentDisplayPhoto.key) {
                    val preCached by produceState(
                        initialValue = previewOriginalReady,
                        key1 = currentDisplayPhoto.key,
                        key2 = isInspection
                    ) {
                        if (isInspection) {
                            value = previewOriginalReady
                        } else {
                            value = withContext(Dispatchers.IO) {
                                OtgThumbnailLoader.getVerifiedOriginalCacheFile(context, currentDisplayPhoto) != null
                            }
                        }
                    }
                    OriginalStatusMorphBadge(
                        isRequested = originalRequested[currentDisplayPhoto.key] == true,
                        isReady = originalLoaded[currentDisplayPhoto.key] == true,
                        isPreCached = preCached,
                        progressPct = originalProgress[currentDisplayPhoto.key] ?: 0,
                        error = originalFailed[currentDisplayPhoto.key],
                        onRequestOriginal = {
                            originalFailed.remove(currentDisplayPhoto.key)
                            originalProgress.remove(currentDisplayPhoto.key)
                            originalRequested[currentDisplayPhoto.key] = true
                        },
                        onRetry = {
                            originalFailed.remove(currentDisplayPhoto.key)
                            originalProgress.remove(currentDisplayPhoto.key)
                            originalRequested[currentDisplayPhoto.key] = true
                            originalRetryToken[currentDisplayPhoto.key] = (originalRetryToken[currentDisplayPhoto.key] ?: 0) + 1
                        },
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            }
        }

        // AspectCrop lossless crop switcher pill (M3 Expressive sliding tonal pill matching TopPageCapsuleSwitcher)
        AnimatedVisibility(
            visible = chromeVisible && currentPhoto.hasCrop,
            enter = fadeIn(tween(200, easing = EmphasizedDecelerate)) +
                scaleIn(initialScale = 0.92f, animationSpec = tween(200, easing = EmphasizedDecelerate)),
            exit = fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 66.dp)
        ) {
            val cropProgress by animateFloatAsState(
                targetValue = if (isCurrentViewingCrop) 1f else 0f,
                animationSpec = spring(
                    dampingRatio = 0.84f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "cropSwitcherPill"
            )
            val p = cropProgress.coerceIn(0f, 1f)
            val origWidth = 72.dp
            val cropWidth = 68.dp
            val indicatorOffsetX = lerpDp(0.dp, origWidth, p)
            val indicatorWidth = lerpDp(origWidth, cropWidth, p)

            val darkroomColors = LocalCardPickColors.current
            Surface(
                shape = CircleShape,
                color = darkroomColors.darkroomCapsuleBg,
                border = BorderStroke(1.dp, darkroomColors.darkroomCapsuleBorder),
                modifier = Modifier.height(34.dp)
            ) {
                Box(modifier = Modifier.padding(3.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = darkroomColors.darkroomActionButtonBg,
                        modifier = Modifier
                            .offset(x = indicatorOffsetX)
                            .width(indicatorWidth)
                            .fillMaxHeight()
                    ) {}

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        val origColor = lerpColor(
                            start = darkroomColors.darkroomTextPrimary,
                            stop = darkroomColors.darkroomTextSecondary,
                            fraction = p
                        )
                        val cropColor = lerpColor(
                            start = darkroomColors.darkroomTextSecondary,
                            stop = darkroomColors.darkroomTextPrimary,
                            fraction = p
                        )

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(origWidth)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { viewingCroppedKeys[currentPhoto.key] = false }
                                )
                        ) {
                            Text(
                                text = stringResource(R.string.preview_tab_original),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (p < 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                                color = origColor,
                                maxLines = 1
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(cropWidth)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = { viewingCroppedKeys[currentPhoto.key] = true }
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Crop,
                                    contentDescription = null,
                                    tint = cropColor,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = stringResource(R.string.preview_tab_crop),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (p >= 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                                    color = cropColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        val currentPhotoMeta = photoMetadataMap[currentDisplayPhoto.key]
        val currentLookMatch = remember(currentPhoto.key, currentPhoto.lastModified, currentPhotoMeta) {
            resolveLookMatch(currentPhoto, currentPhotoMeta)
        }
        val currentWatermarkInfo = remember(currentLookMatch, currentPhotoMeta, currentPhoto.lastModified, watermarkLookNameLanguage) {
            WatermarkInfoBuilder.build(
                lookMatch = currentLookMatch,
                metadata = currentPhotoMeta,
                fallbackLastModifiedMillis = currentPhoto.lastModified,
                lookNameLanguage = watermarkLookNameLanguage
            )
        }
        var showSingleWatermarkSheet by remember { mutableStateOf(false) }

        if (!isHeroInFlight && !isClosing && !isFoldingToCompare) {
            FullScreenWatermarkOverlay(
                style = watermarkPreviewStyle,
                info = currentWatermarkInfo,
                isZoomed = isCurrentPageZoomed || sheetP > 0.05f || dismissOffsetY > 24f
            )
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(220, easing = EmphasizedDecelerate)) +
                slideInVertically(tween(220, easing = EmphasizedDecelerate)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            PreviewMorphingBottomBar(
                photo = currentDisplayPhoto,
                isSelected = isSelected,
                isImporting = isImporting,
                isDeleting = isDeleting,
                isBusy = isBusy,
                enableRatingTools = enableRatingTools,
                enableQuickOneTapRating = enableQuickOneTapRating,
                quickRatingStar = quickRatingStar,
                ratingExpanded = enableRatingTools && isRatingBarExpanded,
                onSetRatingExpanded = { expanded -> isRatingBarExpanded = expanded },
                onToggleSelect = { onToggleSelect(currentPhoto.key) },
                onWatermarkSingle = { showSingleWatermarkSheet = true },
                onImportSingle = { onImportSingle(currentPhoto, isCurrentViewingCrop) },
                onDeleteSingle = { onDeleteSingle(currentPhoto) },
                onSetRating = { stars ->
                    val previousRating = currentPhoto.rating
                    val effectiveNext = if (previousRating == stars) 0 else stars.coerceIn(0, 5)
                    onSetRating(currentPhoto, stars)
                    scheduleAutoAdvanceIfNeeded(previousRating, effectiveNext)
                },
                onQuickOneTapRating = {
                    val previousRating = currentPhoto.rating
                    val targetRating = computeQuickRatingTarget(previousRating, quickRatingStar)
                    onSetRating(currentPhoto, targetRating)
                    scheduleAutoAdvanceIfNeeded(previousRating, targetRating)
                },
                onToggleFlag = { flag -> onToggleFlag(currentPhoto, flag) }
            )
        }

        if (showSingleWatermarkSheet) {
            WatermarkExportPickerSheet(
                photoCount = 1,
                initialStyle = watermarkPreviewStyle,
                exportMode = watermarkExportMode,
                resolution = watermarkExportResolution,
                onDismiss = { showSingleWatermarkSheet = false },
                onConfirm = { chosenStyle ->
                    showSingleWatermarkSheet = false
                    onExportSingleWithWatermark(currentPhoto, chosenStyle, currentPhotoMeta)
                }
            )
        }

        // iPhone Photos-style swipe-up metadata sheet (rises 1:1 with finger, zero top-bar clutter)
        if (infoSheetProgress > 0.005f && !isHeroInFlight && rootSize.height > 0) {
            val sheetHeightDp = with(density) { sheetHeightPx.toDp() }
            PhotoExifSheet(
                photo = currentDisplayPhoto,
                metadata = currentPhotoMeta,
                isLoadingMetadata = loadingMetadataKeys[currentDisplayPhoto.key] == true,
                lookMatch = currentLookMatch,
                onDragDelta = { dy ->
                    infoSheetAnimJob?.cancel()
                    infoSheetProgress = (infoSheetProgress - dy / sheetHeightPx).coerceIn(0f, 1.04f)
                },
                onDragEnd = {
                    animateInfoSheetTo(if (infoSheetProgress < 0.78f) 0f else 1f)
                },
                onDismiss = { animateInfoSheetTo(0f) },
                onShowMessage = onShowMessage,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .height(sheetHeightDp)
                    .graphicsLayer {
                        val clamped = infoSheetProgress.coerceIn(0f, 1.04f)
                        translationY = sheetHeightPx * (1f - clamped)
                    }
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PreviewMorphingBottomBar(
    photo: SdPhoto,
    isSelected: Boolean,
    isImporting: Boolean,
    isDeleting: Boolean,
    isBusy: Boolean,
    enableRatingTools: Boolean,
    enableQuickOneTapRating: Boolean = false,
    quickRatingStar: Int = 5,
    ratingExpanded: Boolean,
    onSetRatingExpanded: (Boolean) -> Unit,
    onToggleSelect: () -> Unit,
    onWatermarkSingle: () -> Unit = {},
    onImportSingle: () -> Unit,
    onDeleteSingle: () -> Unit,
    onSetRating: (Int) -> Unit,
    onQuickOneTapRating: () -> Unit = {},
    onToggleFlag: (PhotoFlag) -> Unit
) {
    val barHeight = 52.dp
    val cardPickColors = LocalCardPickColors.current
    val capsuleBg = cardPickColors.darkroomCapsuleBg
    val capsuleBorder = BorderStroke(1.dp, cardPickColors.darkroomCapsuleBorder)
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    // M3 Expressive spatial spring driver: lively launch with organic overshoot & settle
    val morph by animateFloatAsState(
        targetValue = if (enableRatingTools && ratingExpanded) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.66f,
            stiffness = 480f
        ),
        label = "bottomDualCapsuleMorph"
    )
    val clampedMorph = morph.coerceIn(0f, 1f)

    val selectBtnContainer by animateColorAsState(
        targetValue = if (isSelected) {
            cardPickColors.darkroomAccent
        } else {
            cardPickColors.darkroomActionButtonBg
        },
        animationSpec = ExpressiveMotion.EffectsColor,
        label = "previewSelectBg"
    )
    val selectBtnContent by animateColorAsState(
        targetValue = if (isSelected) {
            cardPickColors.onDarkroomAccent
        } else {
            cardPickColors.darkroomActionButtonContent
        },
        animationSpec = ExpressiveMotion.EffectsColor,
        label = "previewSelectFg"
    )
    val tonalContainer = cardPickColors.darkroomActionButtonBg
    val tonalContent = cardPickColors.darkroomActionButtonContent

    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val orbReserve = if (enableRatingTools) barHeight + 8.dp else 0.dp
        val leftExpandedWidth = (maxWidth - orbReserve).coerceIn(252.dp, 316.dp)
        val rightExpandedWidth = (maxWidth - barHeight - 8.dp).coerceIn(248.dp, 284.dp)
        // Allow subtle spring overshoot on expansion while clamping minimum to a clean circle
        val leftWidth = (leftExpandedWidth + (barHeight - leftExpandedWidth) * morph).coerceAtLeast(barHeight)
        val rightWidth = (barHeight + (rightExpandedWidth - barHeight) * morph).coerceAtLeast(barHeight)

        // Crisp non-overlapping crossfade thresholds with subtle directional slide
        val leftExpandedAlpha = ((1f - clampedMorph) * 2.6f - 0.65f).coerceIn(0f, 1f)
        val leftOrbAlpha = (clampedMorph * 2.6f - 1.25f).coerceIn(0f, 1f)
        val rightExpandedAlpha = (clampedMorph * 2.6f - 0.65f).coerceIn(0f, 1f)
        val rightOrbAlpha = ((1f - clampedMorph) * 2.6f - 1.25f).coerceIn(0f, 1f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Left: Primary action capsule (expands by default; cleanly morphs into a clear "back to actions" orb)
        Surface(
            shape = CircleShape,
            color = capsuleBg,
            border = capsuleBorder,
            shadowElevation = 10.dp,
            modifier = Modifier
                .width(leftWidth)
                .height(barHeight)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (leftExpandedAlpha > 0.01f) {
                    Row(
                        modifier = Modifier
                            .requiredWidth(leftExpandedWidth)
                            .height(barHeight)
                            .padding(horizontal = 6.dp)
                            .graphicsLayer {
                                alpha = leftExpandedAlpha
                                val s = lerpFloat(0.92f, 1f, leftExpandedAlpha)
                                scaleX = s
                                scaleY = s
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val pillHeight = 38.dp
                        Surface(
                            onClick = onToggleSelect,
                            enabled = !isDeleting && clampedMorph < 0.3f,
                            shape = CircleShape,
                            color = selectBtnContainer,
                            contentColor = selectBtnContent,
                            modifier = Modifier
                                .weight(1f)
                                .height(pillHeight)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSelected) {
                                        Icons.Rounded.CheckCircle
                                    } else {
                                        Icons.Rounded.RadioButtonUnchecked
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = stringResource(if (isSelected) R.string.preview_action_selected else R.string.preview_action_select),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Surface(
                            onClick = onWatermarkSingle,
                            enabled = !isBusy && clampedMorph < 0.3f,
                            shape = CircleShape,
                            color = tonalContainer,
                            contentColor = tonalContent,
                            modifier = Modifier
                                .weight(1f)
                                .height(pillHeight)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = stringResource(R.string.action_watermark),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Surface(
                            onClick = onImportSingle,
                            enabled = !isBusy && clampedMorph < 0.3f,
                            shape = CircleShape,
                            color = tonalContainer,
                            contentColor = tonalContent,
                            modifier = Modifier
                                .weight(1f)
                                .height(pillHeight)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                                Text(
                                    text = stringResource(if (isImporting) R.string.progress_importing else R.string.action_import),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Surface(
                            onClick = onDeleteSingle,
                            enabled = !isBusy && clampedMorph < 0.3f,
                            shape = CircleShape,
                            color = if (!isBusy && clampedMorph < 0.3f) cardPickColors.darkroomDeleteBg else cardPickColors.darkroomDeleteDisabledBg,
                            contentColor = if (!isBusy && clampedMorph < 0.3f) cardPickColors.darkroomRejectContent else cardPickColors.darkroomDeleteDisabledFg,
                            modifier = Modifier.size(pillHeight)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_delete_with_related_cd),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (leftOrbAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .size(barHeight)
                            .clickable(enabled = clampedMorph > 0.7f) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSetRatingExpanded(false)
                            }
                            .graphicsLayer {
                                alpha = leftOrbAlpha
                                val s = lerpFloat(0.74f, 1f, leftOrbAlpha)
                                scaleX = s
                                scaleY = s
                                translationX = lerpFloat(10f, 0f, leftOrbAlpha)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) {
                                cardPickColors.darkroomAccent
                            } else {
                                cardPickColors.darkroomActionButtonBg
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = stringResource(R.string.preview_back_to_actions_cd),
                                    tint = if (isSelected) {
                                        cardPickColors.onDarkroomAccent
                                    } else {
                                        cardPickColors.darkroomActionButtonContent
                                    },
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Right: Rating & flag capsule (56dp orb by default; expands in lockstep with left orb collapse)
        if (enableRatingTools) {
            val isPicked = photo.flag == PhotoFlag.PICKED
            val isRejected = photo.flag == PhotoFlag.REJECTED

            Surface(
                shape = CircleShape,
                color = capsuleBg,
                border = capsuleBorder,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .width(rightWidth)
                    .height(barHeight)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (rightExpandedAlpha > 0.01f) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                            modifier = Modifier
                                .requiredWidth(rightExpandedWidth)
                                .height(barHeight)
                                .padding(horizontal = 8.dp)
                                .graphicsLayer {
                                    alpha = rightExpandedAlpha
                                    val s = lerpFloat(0.92f, 1f, rightExpandedAlpha)
                                    scaleX = s
                                    scaleY = s
                                }
                        ) {
                            IconButton(
                                onClick = { onToggleFlag(PhotoFlag.REJECTED) },
                                enabled = clampedMorph > 0.7f,
                                modifier = Modifier.size(36.dp),
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (isRejected) cardPickColors.darkroomRejectContainer else Color.Transparent,
                                    contentColor = if (isRejected) cardPickColors.darkroomRejectContent else Color.White.copy(alpha = 0.72f)
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = stringResource(R.string.preview_flag_reject_cd),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = { onToggleFlag(PhotoFlag.PICKED) },
                                enabled = clampedMorph > 0.7f,
                                modifier = Modifier.size(36.dp),
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (isPicked) cardPickColors.darkroomPickContainer else Color.Transparent,
                                    contentColor = if (isPicked) cardPickColors.darkroomPickContent else Color.White.copy(alpha = 0.72f)
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Flag,
                                    contentDescription = stringResource(R.string.preview_flag_pick_cd),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .width(1.dp)
                                    .height(18.dp)
                                    .background(Color.White.copy(alpha = 0.18f))
                            )

                            for (star in 1..5) {
                                val active = star <= photo.rating
                                val starScale by animateFloatAsState(
                                    targetValue = if (active) 1.12f else 0.96f,
                                    animationSpec = ExpressiveMotion.SpatialFast,
                                    label = "previewStarScale_$star"
                                )
                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSetRating(star)
                                    },
                                    enabled = clampedMorph > 0.7f,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = if (active) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = stringResource(R.string.preview_star_cd, star),
                                        tint = if (active) cardPickColors.darkroomStarTint else Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier
                                            .size(20.dp)
                                            .graphicsLayer {
                                                scaleX = starScale
                                                scaleY = starScale
                                            }
                                    )
                                }
                            }
                        }
                    }

                    if (rightOrbAlpha > 0.01f) {
                        val orbInnerBg = when {
                            isPicked -> cardPickColors.darkroomPickContainer
                            isRejected -> cardPickColors.darkroomRejectContainer
                            photo.rating > 0 -> cardPickColors.darkroomStarContainer
                            else -> Color.White.copy(alpha = 0.10f)
                        }
                        Box(
                            modifier = Modifier
                                .size(barHeight)
                                .combinedClickable(
                                    enabled = clampedMorph < 0.3f,
                                    onClick = {
                                        if (enableQuickOneTapRating) {
                                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            onQuickOneTapRating()
                                        } else {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSetRatingExpanded(true)
                                        }
                                    },
                                    onLongClick = {
                                        if (enableQuickOneTapRating) {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onSetRatingExpanded(true)
                                        }
                                    }
                                )
                                .graphicsLayer {
                                    alpha = rightOrbAlpha
                                    val s = lerpFloat(0.74f, 1f, rightOrbAlpha)
                                    scaleX = s
                                    scaleY = s
                                    rotationZ = lerpFloat(-32f, 0f, rightOrbAlpha)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = orbInnerBg,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    when {
                                        photo.rating > 0 -> {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(1.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Star,
                                                    contentDescription = stringResource(if (enableQuickOneTapRating) R.string.preview_quick_clear_cd else R.string.preview_expand_rating_cd),
                                                    tint = cardPickColors.darkroomStarTint,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = "${photo.rating}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                        isPicked -> {
                                            Icon(
                                                imageVector = Icons.Rounded.Flag,
                                                contentDescription = stringResource(R.string.preview_expand_rating_cd),
                                                tint = cardPickColors.darkroomPickContent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        isRejected -> {
                                            Icon(
                                                imageVector = Icons.Rounded.Block,
                                                contentDescription = stringResource(R.string.preview_expand_rating_cd),
                                                tint = cardPickColors.darkroomRejectContent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        else -> {
                                            Icon(
                                                imageVector = Icons.Rounded.StarBorder,
                                                contentDescription = if (enableQuickOneTapRating) stringResource(R.string.preview_quick_rate_cd, quickRatingStar) else stringResource(R.string.preview_expand_rating_cd),
                                                tint = Color.White.copy(alpha = 0.85f),
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}
