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
import androidx.compose.animation.slideInVertically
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
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.core.view.WindowCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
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

private val TOP_BAR_HEIGHT = 56.dp
private val PAGE0_TOOLBAR_HEIGHT = 48.dp
private val FLOATING_BAR_HEIGHT = 38.dp
private val GRID_TOP_SPACER_HEIGHT = TOP_BAR_HEIGHT + PAGE0_TOOLBAR_HEIGHT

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

private enum class MainContentStage {
    NO_SOURCE,
    SCANNING,
    EMPTY_FILTERED,
    PHOTO_GRID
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
    onRequestAllFilesAccess: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    CardPickMainContent(
        state = state,
        volumeNavigateEvents = viewModel.volumeNavigateEvents,
        fallbackRecommendationEvents = viewModel.fallbackRecommendationEvents,
        onEnableUsbDirectDriveFromRecommendation = { viewModel.enableUsbDirectDriveFromRecommendation() },
        onClearMessage = { viewModel.clearMessage() },
        onRefresh = { viewModel.refresh() },
        onPickDirectory = onPickDirectory,
        onRequestAllFilesAccess = onRequestAllFilesAccess,
        onOpenSettings = { viewModel.openSettings() },
        onCloseSettings = { viewModel.closeSettings() },
        onSetImportFilter = { viewModel.setImportFilter(it) },
        onToggleFlagFilter = { viewModel.toggleFlagFilter(it) },
        onToggleStarFilter = { viewModel.toggleStarFilter(it) },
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
        onToggleRotateLandscape = { viewModel.toggleRotateLandscapeInPortrait() },
        onSetRating = { photo, stars -> viewModel.setPhotoRating(photo, stars) },
        onToggleFlag = { photo, flag -> viewModel.togglePhotoFlag(photo, flag) },
        onImportSingle = { photo, importCrop -> viewModel.importSingle(photo, importCrop) },
        onRequestDeleteSingle = { viewModel.requestDeleteSingle(it) },
        onShowMessage = { viewModel.showMessage(it) },
        onRefreshCacheSize = { viewModel.refreshCacheSize() },
        onClearCache = { viewModel.clearLocalCache() },
        onSyncRatingsToCardXmp = { viewModel.syncRatingsToCardXmp() },
        onOpenDirectCommitSheet = { viewModel.openDirectCommitSheet() },
        onDismissDirectCommitSheet = { viewModel.dismissDirectCommitSheet() },
        onCommitPendingDirectChanges = { viewModel.commitPendingDirectChanges() },
        onStagePendingDeleteForCommit = { viewModel.stagePendingDeleteForCommit() },
        onStageAllRejectedForDelete = { viewModel.stageAllRejectedForDelete() },
        onClearStagedDeletes = { viewModel.clearStagedDeletes() },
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
        onRollbackPluginMods = { viewModel.rollbackA7cModsFromBackup() },
        onInstallOnlineZvcPack = { viewModel.installOnlineZvcPack(it) },
        onUninstallOnlineZvcPack = { viewModel.uninstallOnlineZvcPack(it) },
        onLoadAssetLibrary = { viewModel.loadAssetLibrary(it) },
        onBindAssetLibraryTree = { uri, dir -> viewModel.bindAssetLibraryTree(uri, dir) },
        onResetAssetLibraryToDefault = { viewModel.resetAssetLibraryToDefault(it) },
        onImportAssetLibraryItems = { dir, items, overwrite -> viewModel.importAssetLibraryItems(dir, items, overwrite) },
        onImportPluginBinsBatch = { dir, entries, overwrite -> viewModel.importPluginBinsBatch(dir, entries, overwrite) },
        onResolvePickedFileName = { viewModel.resolvePickedFileName(it) },
        onImportPluginMod = { uri, name, overwrite -> viewModel.importPluginMod(uri, name, overwrite) },
        onDeletePluginMod = { viewModel.deletePluginMod(it) },
        onImportPluginBin = { dir, uri, name, overwrite -> viewModel.importPluginBin(dir, uri, name, overwrite) },
        onRenamePluginBin = { dir, oldName, newInput -> viewModel.renamePluginBin(dir, oldName, newInput) },
        onDeletePluginBin = { dir, name -> viewModel.deletePluginBin(dir, name) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CardPickMainContent(
    state: CardPickUiState,
    volumeNavigateEvents: SharedFlow<Int> = remember { MutableSharedFlow() },
    fallbackRecommendationEvents: SharedFlow<com.cardpick.app.data.OtgFallbackRecommendation> = remember { MutableSharedFlow() },
    onEnableUsbDirectDriveFromRecommendation: () -> Unit = {},
    onClearMessage: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onPickDirectory: () -> Unit = {},
    onRequestAllFilesAccess: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onCloseSettings: () -> Unit = {},
    onSetImportFilter: (ImportFilter) -> Unit = {},
    onToggleFlagFilter: (FlagFilter) -> Unit = {},
    onToggleStarFilter: (Int) -> Unit = {},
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
    onToggleRotateLandscape: () -> Unit = {},
    onSetRating: (SdPhoto, Int) -> Unit = { _, _ -> },
    onToggleFlag: (SdPhoto, PhotoFlag) -> Unit = { _, _ -> },
    onImportSingle: (SdPhoto, Boolean) -> Unit = { _, _ -> },
    onRequestDeleteSingle: (SdPhoto) -> Unit = {},
    onShowMessage: (String) -> Unit = {},
    onRefreshCacheSize: () -> Unit = {},
    onClearCache: () -> Unit = {},
    onSyncRatingsToCardXmp: () -> Unit = {},
    onOpenDirectCommitSheet: () -> Unit = {},
    onDismissDirectCommitSheet: () -> Unit = {},
    onCommitPendingDirectChanges: () -> Unit = {},
    onStagePendingDeleteForCommit: () -> Unit = {},
    onStageAllRejectedForDelete: () -> Unit = {},
    onClearStagedDeletes: () -> Unit = {},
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
    onInstallPluginUpdate: (Boolean) -> Unit = {},
    onConfirmPluginUpdatePlan: (Set<String>) -> Unit = {},
    onDismissPluginUpdatePlan: () -> Unit = {},
    onRollbackPluginMods: () -> Unit = {},
    onInstallOnlineZvcPack: (com.cardpick.app.data.A7cOnlineZvcPack) -> Unit = {},
    onUninstallOnlineZvcPack: (List<String>) -> Unit = {},
    onLoadAssetLibrary: (String) -> Unit = {},
    onBindAssetLibraryTree: (android.net.Uri, String) -> Unit = { _, _ -> },
    onResetAssetLibraryToDefault: (String) -> Unit = {},
    onImportAssetLibraryItems: (String, List<com.cardpick.app.data.AssetLibraryItem>, Boolean) -> Unit = { _, _, _ -> },
    onImportPluginBinsBatch: (String, List<Pair<android.net.Uri, String>>, Boolean) -> Unit = { _, _, _ -> },
    onResolvePickedFileName: (android.net.Uri) -> String? = { null },
    onImportPluginMod: (android.net.Uri, String, Boolean) -> Unit = { _, _, _ -> },
    onDeletePluginMod: (String) -> Unit = {},
    onImportPluginBin: (String, android.net.Uri, String, Boolean) -> Unit = { _, _, _, _ -> },
    onRenamePluginBin: (String, String, String) -> Unit = { _, _, _ -> },
    onDeletePluginBin: (String, String) -> Unit = { _, _ -> }
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val comparePicking = state.compareMode as? CompareModeState.PickingSecond
    val compareActive = state.compareMode as? CompareModeState.Active
    val showBottomPill = comparePicking == null && (state.selectedKeys.isNotEmpty() || state.isImporting || state.isDeleting)
    val density = LocalDensity.current
    val gridState = rememberLazyGridState()
    val systemDarkTheme = isSystemInDarkTheme()
    val isDarkTheme = when (state.settings.themeMode) {
        AppThemeMode.SYSTEM -> systemDarkTheme
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }
    val isInspection = LocalInspectionMode.current
    val view = LocalView.current

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // Live grid cell bounds & aspect ratios for true one-shot hero photo open/close transitions
    var rootOffset by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val photoBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val burstPhotoBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val photoAspectRatios = remember { mutableStateMapOf<String, Float>() }
    var hiddenGridPhotoKey by remember { mutableStateOf<String?>(null) }
    var isPreviewDarkActive by remember { mutableStateOf(false) }
    var isCompareDarkActive by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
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
    var isRefiningBurstOriginal by remember { mutableStateOf(false) }

    val burstDetectionMode = state.settings.burstDetectionMode
    val enableBurstStacking = state.settings.enableBurstStacking
    val enableBurstAutoScoring = state.settings.enableBurstAutoScoring
    val enableBurstOriginalEyeRefine = state.settings.enableBurstOriginalEyeRefine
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

    // Lightweight targeted 128KB EXIF probe ONLY for time-based burst candidates (never full-card scan)
    LaunchedEffect(
        enableBurstStacking || comparePicking != null || compareActive != null,
        burstDetectionMode,
        state.visiblePhotos,
        isInspection
    ) {
        if (isInspection) return@LaunchedEffect
        if (!enableBurstStacking && comparePicking == null && compareActive == null) return@LaunchedEffect
        if (burstDetectionMode != BurstDetectionMode.STRICT_BURST_ONLY) return@LaunchedEffect
        val candidates = BurstTimeGrouper.findBurstExifProbeCandidates(state.visiblePhotos)
        for (photo in candidates) {
            if (burstExifHints.containsKey(photo.key)) continue
            val meta = OtgThumbnailLoader.getCachedMetadata(photo)
                ?: OtgThumbnailLoader.loadPhotoMetadata(view.context, photo)
            if (meta != null) {
                burstExifHints[photo.key] = BurstExifHint(
                    isContinuousBurst = meta.isContinuousBurst,
                    sequenceNumber = meta.burstSequenceNumber
                )
            }
        }
    }

    // Stage 1: Zero-OTG background dHash & MediaPipe Face Landmarker scoring from locally cached MPF/thumbnails
    LaunchedEffect(
        enableBurstStacking,
        enableBurstAutoScoring,
        burstDetectionMode,
        state.visiblePhotos,
        burstExifHints.size,
        isInspection
    ) {
        if (isInspection || !enableBurstStacking) return@LaunchedEffect
        val candidates = BurstTimeGrouper.findBurstExifProbeCandidates(state.visiblePhotos, maxCandidates = 64)
        if (candidates.isEmpty()) return@LaunchedEffect

        // Run up to 3 gentle passes so thumbnails that finish caching shortly after grid mount get picked up
        val passDelays = longArrayOf(0L, 900L, 2200L)
        for (passIdx in passDelays.indices) {
            if (passDelays[passIdx] > 0L) delay(passDelays[passIdx])
            var anyMissingCache = false
            for (photo in candidates) {
                val cachedFile = OtgThumbnailLoader.getCachedPreviewFile(view.context, photo)
                if (cachedFile == null) {
                    anyMissingCache = true
                    continue
                }
                if (!burstDHashes.containsKey(photo.key)) {
                    val hash = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        BurstGrouper.computeDHashFromFile(cachedFile)
                    }
                    if (hash != null) {
                        burstDHashes[photo.key] = hash
                    }
                }
                if (enableBurstAutoScoring && !rawPortraitEvals.containsKey(photo.key)) {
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
        state.visiblePhotos,
        effectiveComparePickingKey,
        burstDetectionMode,
        burstExifHints.size,
        burstDHashes.size
    ) {
        derivedStateOf {
            if (effectiveComparePickingKey != null) {
                BurstGrouper.detectFusedBurstGroups(
                    photos = state.visiblePhotos,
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
    val isBurstDarkActive = openBurstGroupId != null && burstFocusProgress > 0.35f
    if (!isInspection) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            val useDarkIcons = !isDarkTheme && !isPreviewDarkActive && !isCompareDarkActive && !isBurstDarkActive
            controller.isAppearanceLightStatusBars = useDarkIcons
            controller.isAppearanceLightNavigationBars = useDarkIcons
        }
    }

    val contentStage = when {
        !state.hasSource -> MainContentStage.NO_SOURCE
        state.isScanning -> MainContentStage.SCANNING
        state.visiblePhotos.isEmpty() -> MainContentStage.EMPTY_FILTERED
        else -> MainContentStage.PHOTO_GRID
    }

    val isGridScrolled by remember(contentStage) {
        derivedStateOf {
            contentStage == MainContentStage.PHOTO_GRID &&
                (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 8)
        }
    }

    val gridBottomPadding by animateDpAsState(
        targetValue = if (showBottomPill) 112.dp else 24.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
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
                message = "系统读卡异常，建议开启 USB 直连",
                actionLabel = "开启",
                withDismissAction = true,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                onEnableUsbDirectDriveFromRecommendation()
            }
        }
    }

    val effectivePreviewKey = state.previewPhotoKey ?: compareExitUnderlayPreviewKey
    val showPreview = effectivePreviewKey != null && state.visiblePhotos.isNotEmpty()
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
    PredictiveBackHandler(enabled = comparePicking != null && !state.showSettings) { progressFlow ->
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

    // Full opaque Settings slide + true Predictive Back (underlying home stays full-bleed during predictive swipe)
    var keepSettingsMounted by remember { mutableStateOf(state.showSettings) }
    val settingsOpenProgress = remember { Animatable(if (state.showSettings) 1f else 0f) }
    val settingsPredictiveProgress = remember { Animatable(0f) }
    var settingsPredictiveEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var settingsExitViaPredictive by remember { mutableStateOf(false) }

    LaunchedEffect(state.showSettings) {
        if (state.showSettings) {
            keepSettingsMounted = true
            settingsExitViaPredictive = false
            settingsPredictiveProgress.snapTo(0f)
            settingsOpenProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = EmphasizedDecelerate)
            )
        } else {
            val exitDuration = if (settingsExitViaPredictive) 220 else 280
            settingsOpenProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = exitDuration, easing = FastOutSlowInEasing)
            )
            settingsPredictiveProgress.snapTo(0f)
            settingsExitViaPredictive = false
            keepSettingsMounted = false
        }
    }

    PredictiveBackHandler(enabled = state.showSettings && !state.isRunningDiagnostics) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                settingsPredictiveEdge = backEvent.swipeEdge
                settingsPredictiveProgress.snapTo(backEvent.progress.coerceIn(0f, 1f))
            }
            settingsExitViaPredictive = true
            onCloseSettings()
        } catch (_: CancellationException) {
            settingsPredictiveProgress.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.85f,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    val predPNow = settingsPredictiveProgress.value.coerceIn(0f, 1f)
    val effectiveSettingsProgress = (
        settingsOpenProgress.value * (1f - predPNow * 0.45f)
        ).coerceIn(0f, 1f)

    // Root-level snackbar bottom offset adapts to whichever surface is currently on top
    val rootSnackbarBottomPadding by animateDpAsState(
        targetValue = when {
            keepSettingsMounted && effectiveSettingsProgress > 0.3f -> 16.dp
            showPreview || compareActive != null -> 92.dp
            showBottomPill -> 96.dp
            else -> 16.dp
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "rootSnackbarBottom"
    )

    // Top-level peer 2-page HorizontalPager: Page 0 = Home (选片 / 空态), Page 1 = A7C 插件箱
    val topPagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val topPagePosition by remember {
        derivedStateOf {
            (topPagerState.currentPage + topPagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
        }
    }
    val allowTopPagerScroll = !showPreview &&
        compareActive == null &&
        comparePicking == null &&
        openBurstGroupId == null &&
        state.selectedKeys.isEmpty() &&
        !showFilterSheet &&
        !state.showSettings &&
        !keepSettingsMounted &&
        !state.isBusy

    val topBarElevated = (topPagePosition < 0.5f && isGridScrolled) || topPagePosition >= 0.5f

    var pluginBackProgress by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = topPagerState.currentPage == 1 && allowTopPagerScroll) { progressFlow ->
        try {
            progressFlow.collect { backEvent ->
                pluginBackProgress = backEvent.progress.coerceIn(0f, 1f)
            }
            pluginBackProgress = 0f
            topPagerState.animateScrollToPage(
                page = 0,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        } catch (_: CancellationException) {
            pluginBackProgress = 0f
        }
    }

    // Build date-grouped grid sections (pre-expanding bursts behind fullscreen curtain when folding to compare)
    val groupedPhotos = state.groupedPhotos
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
        // Primary home layer: parallax shift only during standard edge-to-edge slide;
        // stays full-bleed (translationX = 0) during Predictive Back so neither left nor right edge ever reveals a gap!
        val usePredictiveMotion = predPNow > 0.001f || settingsExitViaPredictive
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = effectiveSettingsProgress
                    if (!usePredictiveMotion && p > 0.001f && rootSize.width > 0) {
                        translationX = -rootSize.width * 0.18f * p
                    }
                    val bp = burstFocusProgress.coerceIn(0f, 1f)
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
                    HorizontalPager(
                        state = topPagerState,
                        userScrollEnabled = allowTopPagerScroll,
                        beyondViewportPageCount = 1,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (topPagerState.currentPage == 1 && pluginBackProgress > 0.001f && rootSize.width > 0) {
                                    translationX = rootSize.width * 0.08f * pluginBackProgress
                                }
                            }
                    ) { pageIndex ->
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
                                        .padding(top = statusBarTop + TOP_BAR_HEIGHT)
                                ) {
                                    EmptySdCardView(
                                        hasAllFilesAccess = state.hasAllFilesAccess,
                                        onRequestAllFilesAccess = onRequestAllFilesAccess,
                                        onRefresh = onRefresh,
                                        onPickDirectory = onPickDirectory
                                    )
                                }
                            }

                            MainContentStage.SCANNING -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = statusBarTop + TOP_BAR_HEIGHT),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(28.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        tonalElevation = 2.dp,
                                        modifier = Modifier.padding(24.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 32.dp, vertical = 28.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            CircularProgressIndicator(strokeCap = StrokeCap.Round)
                                            Spacer(Modifier.height(16.dp))
                                            Text(
                                                text = "扫描中…",
                                                style = MaterialTheme.typography.titleSmall,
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
                                                state.allPhotos.isEmpty() -> "无 JPG 照片"
                                                state.hasActiveFilters -> "当前筛选下无照片"
                                                else -> "无照片"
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
                                                Text("显示全部")
                                            }
                                        } else {
                                            FilledTonalButton(onClick = onPickDirectory, shape = CircleShape) {
                                                Text("更换目录")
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
                                    visibleCount = state.visiblePhotos.size,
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



                    // Opaque sticky Page 0 toolbar docked cleanly right below the 56dp TopBar (zero photo bleed / overlap)
                    val stickyBarBg by animateColorAsState(
                        targetValue = if (isGridScrolled) {
                            MaterialTheme.colorScheme.surfaceContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        animationSpec = tween(180),
                        label = "page0StickyBarBg"
                    )
                    AnimatedVisibility(
                        visible = state.hasSource && !state.isScanning,
                        enter = fadeIn(tween(220, easing = EmphasizedDecelerate)),
                        exit = fadeOut(tween(150)),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = statusBarTop + TOP_BAR_HEIGHT)
                            .fillMaxWidth()
                            .background(stickyBarBg)
                            .height(PAGE0_TOOLBAR_HEIGHT)
                            .padding(horizontal = 16.dp)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            AnimatedContent(
                                targetState = effectiveComparePickingKey != null,
                                transitionSpec = {
                                    // Mutually-exclusive crossfade (exit finishes before enter starts) -> zero overlapping text!
                                    fadeIn(tween(140, delayMillis = 80, easing = EmphasizedDecelerate)) togetherWith
                                        fadeOut(tween(80, easing = EmphasizedAccelerate))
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
                                        allSelected = state.visiblePhotos.isNotEmpty() &&
                                            state.visiblePhotos.all { it.key in state.selectedKeys },
                                        hasVisiblePhotos = state.visiblePhotos.isNotEmpty(),
                                        onOpenFilterSheet = { showFilterSheet = true },
                                        onToggleSelectAll = onToggleSelectAll
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showBottomPill,
                        enter = slideInVertically(
                            initialOffsetY = { it + 48 },
                            animationSpec = spring(
                                dampingRatio = 0.85f,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        ) + fadeIn(tween(200)),
                        exit = slideOutVertically(
                            targetOffsetY = { it + 48 },
                            animationSpec = tween(200, easing = EmphasizedAccelerate)
                        ) + fadeOut(tween(160)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                    ) {
                        FloatingActionPillBar(
                            selectedCount = state.selectedKeys.size,
                            isImporting = state.isImporting,
                            importCompleted = state.importCompleted,
                            importTotal = state.importTotal,
                            isDeleting = state.isDeleting,
                            deleteCompleted = state.deleteCompleted,
                            deleteTotal = state.deleteTotal,
                            onClear = onClearSelection,
                            onDelete = onRequestDeleteSelected,
                            onImport = onImportSelected
                        )
                    }
                            }
                        } else {
                            PluginToolboxScreen(
                                snapshot = state.pluginSnapshot,
                                hasAllFilesAccess = state.hasAllFilesAccess,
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
                                assetLibraryScan = state.assetLibraryScan,
                                isLoadingAssetLibrary = state.isLoadingAssetLibrary,
                                topPadding = statusBarTop + TOP_BAR_HEIGHT,
                                onRequestAllFilesAccess = onRequestAllFilesAccess,
                                onPickDirectory = onPickDirectory,
                                onRefresh = {
                                    if (state.hasSource) onRefreshPluginCard() else onRefresh()
                                },
                                onToggleSafeMode = onToggleA7cSafeMode,
                                onCreateMissingDirs = onCreateMissingPluginDirs,
                                onCheckUpdate = onCheckPluginUpdate,
                                onConfirmMirrorChecksum = onConfirmMirrorChecksum,
                                onInstallRemoteUpdate = onInstallPluginUpdate,
                                onConfirmPluginUpdatePlan = onConfirmPluginUpdatePlan,
                                onDismissPluginUpdatePlan = onDismissPluginUpdatePlan,
                                onRollbackMods = onRollbackPluginMods,
                                onInstallOnlineZvcPack = onInstallOnlineZvcPack,
                                onUninstallOnlineZvcPack = onUninstallOnlineZvcPack,
                                onLoadAssetLibrary = onLoadAssetLibrary,
                                onBindAssetLibraryTree = onBindAssetLibraryTree,
                                onResetAssetLibraryToDefault = onResetAssetLibraryToDefault,
                                onImportAssetLibraryItems = onImportAssetLibraryItems,
                                onImportBinsBatch = onImportPluginBinsBatch,
                                onResolvePickedFileName = onResolvePickedFileName,
                                onImportMod = onImportPluginMod,
                                onDeleteMod = onDeletePluginMod,
                                onImportBin = onImportPluginBin,
                                onRenameBin = onRenamePluginBin,
                                onDeleteBin = onDeletePluginBin,
                                onShowMessage = onShowMessage
                            )
                        }
                    }

                    SeamlessCollapsingHeader(
                        hasSource = state.hasSource,
                        isScanning = state.isScanning || (topPagerState.currentPage == 1 && state.isLoadingPluginCard),
                        showSyncXmpButton = (state.hasPendingDirectCommit || state.isSyncingXmp) && topPagePosition < 0.5f,
                        isSyncingXmp = state.isSyncingXmp,
                        pendingCommitSummary = state.pendingCommitSummary,
                        hasStagedDeletes = state.stagedDeleteCount > 0,
                        isElevated = topBarElevated,
                        topPagePosition = topPagePosition,
                        canSwitchPage = allowTopPagerScroll,
                        onSelectPage = { targetPage ->
                            screenScope.launch {
                                topPagerState.animateScrollToPage(
                                    page = targetPage,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        },
                        onOpenDirectCommit = onOpenDirectCommitSheet,
                        onRefresh = {
                            if (topPagerState.currentPage == 1) {
                                if (state.hasSource) onRefreshPluginCard() else onRefresh()
                            } else {
                                onRefresh()
                            }
                        },
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }

            // Subtle depth scrim over main screen as Settings slides in
            if (effectiveSettingsProgress > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f * effectiveSettingsProgress))
                )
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
                backHandlerEnabled = compareActive == null
            )
        }

        // True one-shot shared-bounds hero preview overlay (session-keyed so deleting or exiting Compare never restarts Hero)
        if (showPreview) {
            val initialIndex = remember(previewSessionId) {
                state.visiblePhotos.indexOfFirst { it.key == effectivePreviewKey }.coerceAtLeast(0)
            }
            val skipHeroForSession = remember(previewSessionId) { isPreviewPreMountedUnderCompare }
            key(previewSessionId) {
                FullScreenPreviewOverlay(
                    photos = state.visiblePhotos,
                    initialIndex = initialIndex,
                    rootSize = rootSize,
                    lookupPhotoBounds = { photoKey ->
                        if (activeBurstGroup != null) burstPhotoBoundsMap[photoKey] else photoBoundsMap[photoKey]
                    },
                    isBurstCardPhoto = { photoKey ->
                        activeBurstGroup?.photos?.any { it.key == photoKey } == true
                    },
                    lookupPhotoAspect = { photoKey -> photoAspectRatios[photoKey] ?: (3f / 2f) },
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
                    volumeNavigateEvents = volumeNavigateEvents,
                    onToggleRotateLandscape = onToggleRotateLandscape,
                    onSetRating = onSetRating,
                    onToggleFlag = onToggleFlag,
                    onToggleSelect = onToggleSelect,
                    onImportSingle = onImportSingle,
                    onDeleteSingle = onRequestDeleteSingle,
                    onShowMessage = onShowMessage,
                    canCompare = state.visiblePhotos.size >= 2,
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
            val anchorPhoto = state.visiblePhotos.firstOrNull { it.key == comparePicking.anchorPhotoKey }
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
            val allCompareCandidates = state.visiblePhotos.ifEmpty { state.allPhotos }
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

        // Full opaque horizontal slide-in/out Settings page with seamless left/right Predictive Back
        if (state.showSettings || keepSettingsMounted) {
            val openP = settingsOpenProgress.value.coerceIn(0f, 1f)
            val predP = predPNow
            val edgeDir = if (settingsPredictiveEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
            val isPredExit = settingsExitViaPredictive
            val cornerDp = if (isPredExit) 28.dp else (predP * 28f).dp

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val w = rootSize.width.toFloat().coerceAtLeast(1f)
                        if (isPredExit) {
                            val baseScale = 1f - predP * 0.08f
                            val exitScale = lerpFloat(0.86f, baseScale, openP)
                            scaleX = exitScale
                            scaleY = exitScale
                            translationX = edgeDir * w * (0.06f * predP + 0.14f * (1f - openP))
                            alpha = openP
                        } else if (predP > 0.001f) {
                            val predScale = 1f - predP * 0.08f
                            scaleX = predScale
                            scaleY = predScale
                            translationX = edgeDir * w * 0.05f * predP
                            alpha = 1f
                        } else {
                            translationX = w * (1f - openP)
                            scaleX = 1f
                            scaleY = 1f
                            alpha = 1f
                        }
                        shadowElevation = if (predP > 0.01f || openP < 0.999f) 24f else 0f
                        shape = RoundedCornerShape(cornerDp)
                        clip = cornerDp > 0.5.dp
                    }
            ) {
                SettingsScreen(
                    settings = state.settings,
                    folderName = state.folderName,
                    hasSource = state.hasSource,
                    isUsbDirectActive = state.isUsbDirectActive,
                    isSyncingXmp = state.isSyncingXmp,
                    unsyncedXmpCount = state.effectivePendingXmpCount,
                    stagedDeleteCount = state.stagedDeleteCount,
                    pendingCommitSummary = state.pendingCommitSummary,
                    hasAllFilesAccess = state.hasAllFilesAccess,
                    cacheSizeBytes = state.cacheSizeBytes,
                    onRefreshCacheSize = onRefreshCacheSize,
                    onClearCache = onClearCache,
                    onSyncRatingsToCardXmp = onSyncRatingsToCardXmp,
                    onPickDirectory = onPickDirectory,
                    onRequestAllFilesAccess = onRequestAllFilesAccess,
                    onUpdateSettings = onUpdateSettings,
                    isRunningDiagnostics = state.isRunningDiagnostics,
                    diagProgress = state.diagProgress,
                    diagReport = state.diagReport,
                    onRunDiagnostics = onRunDiagnostics,
                    onRunUsbRawProbe = onRunUsbRawProbe,
                    onCancelDiagnostics = onCancelDiagnostics,
                    otgHealthState = state.otgHealthState,
                    lastOtgHealthRecord = state.lastOtgHealthRecord,
                    onRunOtgHealthCheck = onRunOtgHealthCheck,
                    onCancelOtgHealthCheck = onCancelOtgHealthCheck,
                    onResetOtgHealthState = onResetOtgHealthState,
                    onShowMessage = onShowMessage,
                    onClose = onCloseSettings
                )
            }
        }

        // Root-level M3 Expressive rounded SnackbarHost: always visible above Grid, FullScreen Preview, and Settings
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = rootSnackbarBottomPadding.coerceAtLeast(0.dp))
        ) { data ->
            Snackbar(
                snackbarData = data,
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                actionColor = MaterialTheme.colorScheme.inversePrimary
            )
        }

        if (state.pendingDeletePhotos.isNotEmpty()) {
            DeleteConfirmDialog(
                photos = state.pendingDeletePhotos,
                linkedDeleteRelated = state.settings.linkedDeleteRelated,
                isUsbDirectActive = state.isUsbDirectActive,
                hasSonyAvfInfo = state.hasSonyAvfInfo,
                onConfirm = onConfirmDelete,
                onStageForCommit = onStagePendingDeleteForCommit,
                onDismiss = onDismissDeleteDialog
            )
        }

        if (state.showDirectCommitSheet) {
            DirectCommitBottomSheet(
                effectivePendingXmpCount = state.effectivePendingXmpCount,
                stagedDeletePhotos = state.stagedDeletePhotos,
                unstagedRejectedCount = state.unstagedRejectedCount,
                linkedDeleteRelated = state.settings.linkedDeleteRelated,
                onStageAllRejected = onStageAllRejectedForDelete,
                onClearStagedDeletes = onClearStagedDeletes,
                onCommit = onCommitPendingDirectChanges,
                onDismiss = onDismissDirectCommitSheet
            )
        }

        if (showFilterSheet) {
            FilterBottomSheet(
                importFilter = state.importFilter,
                enableRatingTools = state.settings.enableRatingTools,
                flagFilter = state.flagFilter,
                selectedStarFilters = state.selectedStarFilters,
                visibleCount = state.visiblePhotos.size,
                totalCount = state.allPhotos.size,
                hasActiveFilters = state.hasActiveFilters,
                onSetImportFilter = onSetImportFilter,
                onToggleFlagFilter = onToggleFlagFilter,
                onToggleStarFilter = onToggleStarFilter,
                onResetFilters = onResetFilters,
                onDismiss = { showFilterSheet = false }
            )
        }
    }
}

@Composable
private fun SeamlessCollapsingHeader(
    hasSource: Boolean,
    isScanning: Boolean,
    showSyncXmpButton: Boolean,
    isSyncingXmp: Boolean,
    pendingCommitSummary: String,
    hasStagedDeletes: Boolean,
    isElevated: Boolean,
    topPagePosition: Float,
    canSwitchPage: Boolean,
    onSelectPage: (Int) -> Unit,
    onOpenDirectCommit: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 100% opaque tonal shift on scroll / page 1: eliminates photo ghosting behind status bar and capsule switcher
    val bgColor by animateColorAsState(
        targetValue = if (isElevated) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(180),
        label = "topBarBg"
    )

    // Smooth on-demand rotation for Refresh icon: only runs while scanning, finishes current turn gracefully
    val refreshSpinAngle = remember { Animatable(0f) }
    LaunchedEffect(isScanning) {
        if (isScanning) {
            while (true) {
                val nextTurn = refreshSpinAngle.value + 360f
                refreshSpinAngle.animateTo(
                    targetValue = nextTurn,
                    animationSpec = tween(durationMillis = 850, easing = LinearEasing)
                )
            }
        } else if (refreshSpinAngle.value % 360f > 0.5f) {
            val finishAngle = ceil(refreshSpinAngle.value / 360f) * 360f
            val remRatio = ((finishAngle - refreshSpinAngle.value) / 360f).coerceIn(0.15f, 1f)
            refreshSpinAngle.animateTo(
                targetValue = finishAngle,
                animationSpec = tween(
                    durationMillis = (520 * remRatio).roundToInt().coerceAtLeast(140),
                    easing = EmphasizedDecelerate
                )
            )
            refreshSpinAngle.snapTo(0f)
        } else {
            refreshSpinAngle.snapTo(0f)
        }
    }

    // Smooth on-demand rotation for XMP Sync icon
    val syncSpinAngle = remember { Animatable(0f) }
    LaunchedEffect(isSyncingXmp) {
        if (isSyncingXmp) {
            while (true) {
                syncSpinAngle.animateTo(
                    targetValue = syncSpinAngle.value - 360f,
                    animationSpec = tween(durationMillis = 900, easing = LinearEasing)
                )
            }
        } else {
            syncSpinAngle.snapTo(0f)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(bgColor)
            .statusBarsPadding()
            .height(TOP_BAR_HEIGHT)
    ) {
        // Compact Material 3 dual-page capsule switcher anchored cleanly on the single top bar row
        TopPageCapsuleSwitcher(
            pagePosition = topPagePosition,
            enabled = canSwitchPage,
            onSelectPage = onSelectPage,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 16.dp)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 6.dp)
        ) {
            // Compact unified direct-commit pill: softly expands when USB direct-drive has pending XMP or staged deletes
            AnimatedVisibility(
                visible = showSyncXmpButton,
                enter = expandHorizontally(
                    animationSpec = tween(240, easing = EmphasizedDecelerate),
                    expandFrom = Alignment.End
                ) + fadeIn(tween(200, easing = EmphasizedDecelerate)),
                exit = shrinkHorizontally(
                    animationSpec = tween(180, easing = EmphasizedAccelerate),
                    shrinkTowards = Alignment.End
                ) + fadeOut(tween(140))
            ) {
                val pillBg = if (hasStagedDeletes && !isSyncingXmp) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                }
                val pillFg = if (hasStagedDeletes && !isSyncingXmp) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
                Surface(
                    shape = CircleShape,
                    color = pillBg,
                    contentColor = pillFg,
                    onClick = { if (!isSyncingXmp) onOpenDirectCommit() },
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .height(34.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Sync,
                            contentDescription = null,
                            modifier = Modifier
                                .size(15.dp)
                                .graphicsLayer {
                                    rotationZ = syncSpinAngle.value
                                }
                        )
                        Text(
                            text = if (isSyncingXmp) {
                                "提交中…"
                            } else {
                                pendingCommitSummary.ifBlank { "待提交" }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 128.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = hasSource || topPagePosition > 0.5f,
                enter = expandHorizontally(
                    animationSpec = tween(220, easing = EmphasizedDecelerate),
                    expandFrom = Alignment.End
                ) + fadeIn(tween(180)),
                exit = shrinkHorizontally(
                    animationSpec = tween(160, easing = EmphasizedAccelerate),
                    shrinkTowards = Alignment.End
                ) + fadeOut(tween(120))
            ) {
                IconButton(onClick = onRefresh) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "刷新",
                        modifier = Modifier.graphicsLayer {
                            rotationZ = refreshSpinAngle.value
                        }
                    )
                }
            }

            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "设置")
            }
        }
    }
}

@Composable
private fun TopPageCapsuleSwitcher(
    pagePosition: Float,
    enabled: Boolean,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val p = pagePosition.coerceIn(0f, 1f)
    val tab0Width = 62.dp
    val tab1Width = 84.dp
    val innerPad = 3.dp
    val indicatorOffsetX = lerpDp(0.dp, tab0Width, p)
    val indicatorWidth = lerpDp(tab0Width, tab1Width, p)

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.height(36.dp)
    ) {
        Box(
            modifier = Modifier.padding(innerPad)
        ) {
            // Sliding M3 Expressive capsule indicator synced 1:1 with HorizontalPager swipe
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .offset(x = indicatorOffsetX)
                    .width(indicatorWidth)
                    .fillMaxHeight()
            ) {}

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxHeight()
            ) {
                val tab0Color = lerpColor(
                    start = MaterialTheme.colorScheme.onSecondaryContainer,
                    stop = MaterialTheme.colorScheme.onSurfaceVariant,
                    fraction = p
                )
                val tab1Color = lerpColor(
                    start = MaterialTheme.colorScheme.onSurfaceVariant,
                    stop = MaterialTheme.colorScheme.onSecondaryContainer,
                    fraction = p
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(tab0Width)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(
                            enabled = enabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectPage(0) }
                        )
                ) {
                    Text(
                        text = "选片",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (p < 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                        color = tab0Color,
                        maxLines = 1
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(tab1Width)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(
                            enabled = enabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectPage(1) }
                        )
                ) {
                    Text(
                        text = "A7C 插件",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (p >= 0.5f) FontWeight.SemiBold else FontWeight.Medium,
                        color = tab1Color,
                        maxLines = 1
                    )
                }
            }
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
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        shadowElevation = 3.dp,
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .height(FLOATING_BAR_HEIGHT)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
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
                    hasSameBurstHint -> "选择对比照片 · 已标出同组连拍"
                    hasAnyBurstHint -> "选择对比照片 · 已标出连拍组"
                    else -> "轻点选择第二张对比照片"
                }
                Text(
                    text = promptText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onCancel,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
            ) {
                Text(
                    text = "取消",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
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
    onOpenFilterSheet: () -> Unit,
    onToggleSelectAll: () -> Unit
) {
    val pillContainer = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
    val pillBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

    val activeFilterParts = buildList {
        if (importFilter != ImportFilter.ALL) add(importFilter.label)
        if (enableRatingTools) {
            if (flagFilter != FlagFilter.ALL) add(flagFilter.label)
            val starSummary = formatSelectedStarsSummary(selectedStarFilters)
            if (starSummary.isNotEmpty()) add(starSummary)
        }
    }
    val hasActiveFilter = activeFilterParts.isNotEmpty()
    val filterSummary = if (hasActiveFilter) activeFilterParts.joinToString(" · ") else "筛选"

    val filterBg by animateColorAsState(
        targetValue = if (hasActiveFilter) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            pillContainer
        },
        animationSpec = tween(220),
        label = "unifiedFilterBg"
    )
    val filterFg by animateColorAsState(
        targetValue = if (hasActiveFilter) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(220),
        label = "unifiedFilterFg"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Surface(
            onClick = onOpenFilterSheet,
            shape = CircleShape,
            color = filterBg,
            contentColor = filterFg,
            border = pillBorder,
            tonalElevation = 1.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.height(FLOATING_BAR_HEIGHT)
        ) {
            Row(
                modifier = Modifier
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FilterList,
                    contentDescription = "筛选照片",
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = filterSummary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (hasActiveFilter) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        val selectBg by animateColorAsState(
            targetValue = if (allSelected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                pillContainer
            },
            animationSpec = tween(220),
            label = "selectAllBg"
        )
        val selectFg by animateColorAsState(
            targetValue = if (allSelected) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            animationSpec = tween(220),
            label = "selectAllFg"
        )

        Surface(
            onClick = onToggleSelectAll,
            enabled = hasVisiblePhotos,
            shape = CircleShape,
            color = selectBg,
            contentColor = selectFg,
            border = pillBorder,
            tonalElevation = 1.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.height(FLOATING_BAR_HEIGHT)
        ) {
            Row(
                modifier = Modifier
                    .animateContentSize(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.DoneAll,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(5.dp))
                AnimatedContent(
                    targetState = allSelected,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                    },
                    label = "selectAllLabel"
                ) { isAll ->
                    Text(
                        text = if (isAll) "取消全选" else "全选",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium
                    )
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
    visibleCount: Int,
    totalCount: Int,
    hasActiveFilters: Boolean,
    onSetImportFilter: (ImportFilter) -> Unit,
    onToggleFlagFilter: (FlagFilter) -> Unit,
    onToggleStarFilter: (Int) -> Unit,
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
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "筛选照片",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "当前匹配 $visibleCount / $totalCount 张",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                AnimatedVisibility(
                    visible = hasActiveFilters,
                    enter = fadeIn(tween(160)),
                    exit = fadeOut(tween(120))
                ) {
                    TextButton(onClick = onResetFilters) {
                        Text("重置")
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "导入状态",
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
                val evalSummaryText = if (evalSummaryParts.isEmpty()) "不限" else evalSummaryParts.joinToString(" · ")
                val hasEvalSelection = evalSummaryParts.isNotEmpty()

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "星级与标记",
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

                                val rejBg by animateColorAsState(
                                    targetValue = if (isRejected) Color(0xFF6B2024) else Color.Transparent,
                                    animationSpec = tween(200),
                                    label = "filterRejBg"
                                )
                                val rejFg by animateColorAsState(
                                    targetValue = if (isRejected) Color(0xFFFFB4AB) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    animationSpec = tween(200),
                                    label = "filterRejFg"
                                )
                                val pickBg by animateColorAsState(
                                    targetValue = if (isPicked) Color(0xFF1B5E36) else Color.Transparent,
                                    animationSpec = tween(200),
                                    label = "filterPickBg"
                                )
                                val pickFg by animateColorAsState(
                                    targetValue = if (isPicked) Color(0xFFA6F2B8) else MaterialTheme.colorScheme.onSurfaceVariant,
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
                                        contentDescription = "筛选弃用照片",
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
                                        contentDescription = "筛选选取照片",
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
                                        targetValue = if (selected) Color(0x36FFC107) else Color.Transparent,
                                        animationSpec = tween(200),
                                        label = "starBg_$star"
                                    )
                                    val starTint by animateColorAsState(
                                        targetValue = if (selected) Color(0xFFFFC107) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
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
                                            contentDescription = "筛选 $star 星照片",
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

            Button(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = if (visibleCount > 0) "查看 $visibleCount 张照片" else "完成",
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
    isUsbDirectActive: Boolean,
    hasSonyAvfInfo: Boolean,
    onConfirm: () -> Unit,
    onStageForCommit: () -> Unit,
    onDismiss: () -> Unit
) {
    val photoCount = photos.size
    val rawCount = if (linkedDeleteRelated) photos.sumOf { p -> p.relatedFiles.count { it.isRaw } } else 0
    val cropCount = if (linkedDeleteRelated) photos.count { it.hasCrop } else 0
    val sidecarCount = if (linkedDeleteRelated) photos.sumOf { p -> p.relatedFiles.count { !it.isRaw } } else 0
    val totalBytes = if (linkedDeleteRelated) {
        photos.sumOf { it.totalBytesWithRelated }
    } else {
        photos.sumOf { it.sizeBytes }
    }

    val title = if (photoCount == 1) "删除这张照片？" else "删除 $photoCount 张照片？"

    val bodyText = buildString {
        if (photoCount == 1) {
            val single = photos.first()
            append("将从 SD 卡永久删除 ${single.name}")
            if (linkedDeleteRelated) {
                val relatedParts = buildList {
                    single.relatedFiles.forEach { add(it.name) }
                    single.croppedVariant?.let { add("CROP/${it.name}") }
                }
                if (relatedParts.isNotEmpty()) {
                    append("，并一并删除关联文件 ${relatedParts.joinToString("、")}")
                }
            }
            append("（共 ${formatSize(totalBytes)}）。")
        } else {
            append("将从 SD 卡永久删除 $photoCount 张 JPG")
            val extras = buildList {
                if (rawCount > 0) add("$rawCount 个 RAW")
                if (cropCount > 0) add("$cropCount 张裁切图")
                if (sidecarCount > 0) add("$sidecarCount 个关联文件")
            }
            if (extras.isNotEmpty()) {
                append("，以及关联的 ${extras.joinToString("、")}")
            }
            append("（共释放 ${formatSize(totalBytes)}）。")
        }
        append("\n\n删除后无法恢复。")
        if (hasSonyAvfInfo) {
            append("\n相机回放若提示图像数据库错误，按机身提示点击恢复即可，不会影响照片。")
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = bodyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isUsbDirectActive) {
                    FilledTonalButton(
                        onClick = onStageForCommit,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("加入待提交（稍后与评价一并写卡）")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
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
                Text(if (isUsbDirectActive) "立即删除" else "删除")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DirectCommitBottomSheet(
    effectivePendingXmpCount: Int,
    stagedDeletePhotos: List<SdPhoto>,
    unstagedRejectedCount: Int,
    linkedDeleteRelated: Boolean,
    onStageAllRejected: () -> Unit,
    onClearStagedDeletes: () -> Unit,
    onCommit: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val delCount = stagedDeletePhotos.size
    val delRawCount = if (linkedDeleteRelated) stagedDeletePhotos.sumOf { p -> p.relatedFiles.count { it.isRaw } } else 0
    val delCropCount = if (linkedDeleteRelated) stagedDeletePhotos.count { it.hasCrop } else 0
    val delBytes = if (linkedDeleteRelated) {
        stagedDeletePhotos.sumOf { it.totalBytesWithRelated }
    } else {
        stagedDeletePhotos.sumOf { it.sizeBytes }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "提交待写回变更",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "将一次性切换至系统存储通道写入 SD 卡并自动恢复直连，请勿拔卡。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    if (effectivePendingXmpCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "写回 $effectivePendingXmpCount 项评价 (.xmp)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    if (delCount > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteForever,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        text = "永久删除 $delCount 张照片",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    val extras = buildList {
                                        if (delRawCount > 0) add("$delRawCount 个 RAW")
                                        if (delCropCount > 0) add("$delCropCount 张裁切图")
                                    }
                                    val sub = if (extras.isNotEmpty()) {
                                        "含 ${extras.joinToString("、")} · 释放 ${formatSize(delBytes)}，不可恢复"
                                    } else {
                                        "释放 ${formatSize(delBytes)}，删除后无法恢复"
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TextButton(onClick = onClearStagedDeletes) {
                                Text("清空")
                            }
                        }
                    }

                    if (effectivePendingXmpCount == 0 && delCount == 0) {
                        Text(
                            text = "当前没有待提交的评价或待删照片。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (unstagedRejectedCount > 0) {
                FilledTonalButton(
                    onClick = onStageAllRejected,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("将 $unstagedRejectedCount 张弃用照片加入待删")
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("取消")
                }
                val canSubmit = effectivePendingXmpCount > 0 || delCount > 0
                Button(
                    onClick = onCommit,
                    enabled = canSubmit,
                    colors = if (delCount > 0) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (delCount > 0) "确认提交并删除" else "立即提交")
                }
            }
        }
    }
}

@Composable
private fun EmptySdCardView(
    hasAllFilesAccess: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onRefresh: () -> Unit,
    onPickDirectory: () -> Unit
) {
    val motion = rememberInfiniteTransition(label = "cardStackMotion")
    val backTilt by motion.animateFloat(
        initialValue = -13.5f,
        targetValue = -10.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "backTilt"
    )
    val midTilt by motion.animateFloat(
        initialValue = 7.5f,
        targetValue = 11.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "midTilt"
    )
    val floatY by motion.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "floatY"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(0.75f))

        Box(
            modifier = Modifier.size(164.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .size(width = 88.dp, height = 98.dp)
                    .graphicsLayer {
                        rotationZ = backTilt
                        translationX = -10f
                        translationY = floatY * 0.5f
                    }
            ) {}

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .size(width = 88.dp, height = 98.dp)
                    .graphicsLayer {
                        rotationZ = midTilt
                        translationX = 10f
                        translationY = -floatY * 0.5f
                    }
            ) {}

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .size(width = 90.dp, height = 100.dp)
                    .graphicsLayer {
                        translationY = floatY
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.SdCard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        Text(
            text = if (hasAllFilesAccess) "请插入 SD 卡" else "开启自动识别",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = if (hasAllFilesAccess) {
                "连接读卡器后自动读取相机 JPG"
            } else {
                "授权后插卡自动识别 DCIM 目录"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.weight(1.25f))

        if (hasAllFilesAccess) {
            Button(
                onClick = onRefresh,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "重新检测",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            Button(
                onClick = onRequestAllFilesAccess,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Text(
                    text = "去授权",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        FilledTonalButton(
            onClick = onPickDirectory,
            shape = CircleShape,
            colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = "手动选目录",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium
            )
        }
    }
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
            span = { GridItemSpan(maxLineSpan) }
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
                                "$folderName · $visibleCount 张"
                            } else {
                                "$visibleCount 张"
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
                span = { GridItemSpan(maxLineSpan) }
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
                            text = "${section.totalPhotoCount} 张",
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
                                    text = if (allSel) "取消" else "全选",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            val anchorBurstGroupIdx = compareAnchorPhotoKey?.let { compareBurstBadges[it]?.groupIndex }
            items(section.items, key = { it.stableKey }) { displayItem ->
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
                var cellRectInRoot by remember(displayItem.stableKey) { mutableStateOf<Rect?>(null) }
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
                val badgeRevealVal = badgeReveal.value.coerceIn(0f, 1f)

                Box(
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
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                val r = coords.boundsInRoot().translate(-rootOffset.x, -rootOffset.y)
                                cellRectInRoot = r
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
                                    onBurstStackClick(burstStack, cellRectInRoot)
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
                        var thumbRetryCount by remember(photo.key) { mutableStateOf(0) }
                        var thumbFailed by remember(photo.key) { mutableStateOf(false) }
                        LaunchedEffect(photo.key, thumbFailed, thumbRetryCount) {
                            if (thumbFailed && thumbRetryCount < 2) {
                                delay(if (thumbRetryCount == 0) 900L else 1800L)
                                thumbFailed = false
                                thumbRetryCount += 1
                            }
                        }
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(OtgThumbRequest(photo, OtgImageQuality.GRID_THUMB))
                                .setParameter("retry_attempt", thumbRetryCount)
                                .crossfade(160)
                                .build(),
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

                    // Corner badges overlay: smoothly fades + scales in after Hero lands back on-slot
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                alpha = badgeRevealVal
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
                                    text = "图 A · 已锚定",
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
                                        contentDescription = "同组连拍",
                                        tint = if (isSameBurstAsAnchor) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            Color.White
                                        },
                                        modifier = Modifier.size(11.dp)
                                    )
                                    Text(
                                        text = if (isSameBurstAsAnchor) {
                                            "同组 ${burstBadge.indexInGroup + 1}/${burstBadge.groupSize}"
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
                                    val revealScale = lerpFloat(0.88f, 1f, badgeRevealVal)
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
                                    contentDescription = if (isSel) "已选" else "未选",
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
                            Surface(
                                color = if (isPicked) Color(0xCC1B6E3C) else Color(0xCC7A1F24),
                                shape = CircleShape
                            ) {
                                Icon(
                                    imageVector = if (isPicked) Icons.Rounded.Flag else Icons.Rounded.Block,
                                    contentDescription = if (isPicked) "选取" else "弃用",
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
                                        contentDescription = "已导入相册",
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
                                            contentDescription = "含裁切图",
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
                        if (burstStack != null && autoScoringEnabled && burstStack.bestPhotoKey != null &&
                            burstScores[burstStack.bestPhotoKey] != null && photo.flag == PhotoFlag.NONE
                        ) {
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
                                    contentDescription = "已推荐最佳张",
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
                                        contentDescription = "连拍组",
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
                                        tint = Color(0xFFFFC107),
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
        }
    }
}

@Composable
private fun FloatingActionPillBar(
    selectedCount: Int,
    isImporting: Boolean,
    importCompleted: Int,
    importTotal: Int,
    isDeleting: Boolean,
    deleteCompleted: Int,
    deleteTotal: Int,
    onClear: () -> Unit,
    onDelete: () -> Unit,
    onImport: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        val isBusy = isImporting || isDeleting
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
                val label = if (isDeleting) "删除中" else "导入中"
                val completed = if (isDeleting) deleteCompleted else importCompleted
                val total = if (isDeleting) deleteTotal else importTotal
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
                        .padding(horizontal = 22.dp, vertical = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "$completed / $total",
                            style = MaterialTheme.typography.labelLarge,
                            color = accentColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        color = accentColor,
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClear) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空选择"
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
                                text = "已选 $count 张",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalIconButton(
                            onClick = onDelete,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除照片及关联文件"
                            )
                        }

                        Button(
                            onClick = onImport,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("导入")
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

    val labelDesc = when {
        isError -> "原图加载失败，点击重试"
        effectiveReady -> "已加载原图"
        isLoading -> "正在加载原图"
        else -> "点击加载原图"
    }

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
        val readyFillColor = Color(0xFFE8F0FE)
        val invertedLetterColor = Color(0xFF14161B)
        val errorTint = Color(0xFFFFB4AB)
        val errorFill = Color(0x61B3261E)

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
    lookupPhotoAspect: (String) -> Float,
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
    volumeNavigateEvents: SharedFlow<Int>,
    onToggleRotateLandscape: () -> Unit,
    onSetRating: (SdPhoto, Int) -> Unit,
    onToggleFlag: (SdPhoto, PhotoFlag) -> Unit,
    onToggleSelect: (String) -> Unit,
    onImportSingle: (SdPhoto, Boolean) -> Unit,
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
    var autoAdvanceJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Unified 128KB header metadata cache & iPhone-style swipe-up info sheet state
    val viewingCroppedKeys = remember { mutableStateMapOf<String, Boolean>() }
    val isCurrentViewingCrop = currentPhoto.hasCrop && viewingCroppedKeys[currentPhoto.key] == true
    val currentDisplayPhoto = remember(currentPhoto, isCurrentViewingCrop) {
        if (isCurrentViewingCrop) currentPhoto.toCroppedDisplayPhoto() else currentPhoto
    }
    val photoMetadataMap = remember { mutableStateMapOf<String, PhotoMetadata?>() }
    val loadingMetadataKeys = remember { mutableStateMapOf<String, Boolean>() }
    var infoSheetProgress by remember { mutableFloatStateOf(0f) }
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
        val start = infoSheetProgress
        infoSheetAnimJob = scope.launch {
            val anim = Animatable(start)
            anim.animateTo(
                targetValue = target.coerceIn(0f, 1f),
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow
                )
            ) {
                infoSheetProgress = value
            }
            infoSheetProgress = target.coerceIn(0f, 1f)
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
            else -> 8.dp
        }
    }

    var closeStartCenter by remember { mutableStateOf<Offset?>(null) }
    var closeStartScale by remember { mutableFloatStateOf(1f) }
    var closeStartCornerDp by remember { mutableStateOf(0.dp) }
    var closeTargetRect by remember { mutableStateOf<Rect?>(null) }
    var closeTargetCornerDp by remember { mutableStateOf(8.dp) }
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
            onHiddenGridPhotoChanged(initialPhoto.key)
        }
        heroProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 340, easing = HeroOpenEasing)
        )
        onHiddenGridPhotoChanged(null)
    }

    // Silently keep underlying grid aligned to settled photo so close ALWAYS flies back to exact cell
    LaunchedEffect(pagerState.settledPage, photos.size) {
        if (isInspection || isClosing) return@LaunchedEffect
        val settled = photos.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
        onEnsureGridPhotoVisible(settled.key)
    }

    fun isRectOnScreen(rect: Rect?): Boolean {
        return rect != null &&
            rect.width > 1f && rect.height > 1f &&
            rect.bottom > 0f && rect.top < rootSize.height &&
            rect.right > 0f && rect.left < rootSize.width
    }

    // While dragging down or predictive-backing, keep the underlying grid/burst slot hidden
    // (eliminates duplicate photo underneath AND pre-zeros badgeReveal before landing!).
    val isGestureRevealingUnderlay = !isClosing && (dismissOffsetY > 0.5f || predictiveBackProgress > 0.005f)
    LaunchedEffect(isGestureRevealingUnderlay, currentPhoto.key) {
        if (isClosing) return@LaunchedEffect
        if (isGestureRevealingUnderlay) {
            if (isRectOnScreen(lookupPhotoBounds(currentPhoto.key))) {
                onHiddenGridPhotoChanged(currentPhoto.key)
            }
        } else if (heroProgress.value >= 0.999f) {
            onHiddenGridPhotoChanged(null)
        }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { onHiddenGridPhotoChanged(null) }
    }

    fun triggerClose() {
        if (isClosing) return
        isClosing = true
        dismissReboundJob?.cancel()
        predictiveReboundJob?.cancel()

        val targetPhoto = photos.getOrNull(safePage) ?: currentPhoto
        closePhoto = targetPhoto

        val dy = dismissOffsetY
        val dragFrac = (dy / 700f).coerceIn(0f, 1f)
        val predP = predictiveBackProgress.coerceIn(0f, 1f)
        val edgeDir = if (predictiveBackEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
        val curTx = edgeDir * rootSize.width * 0.08f * predP
        val curScale = ((1f - dragFrac * 0.22f) * (1f - predP * 0.16f)).coerceIn(0.65f, 1f)
        val curCornerDp = maxOf(dragFrac * 16f, predP * 22f).dp

        // Exact visual center/scale/corner where the photo currently sits on screen
        closeStartCenter = Offset(
            x = rootSize.width / 2f + curTx,
            y = rootSize.height / 2f + dy
        )
        closeStartScale = curScale
        closeStartCornerDp = curCornerDp

        val targetIsBurstCard = isBurstCardPhoto(targetPhoto.key)
        val targetSelected = targetPhoto.key in selectedKeys
        closeTargetCornerDp = when {
            targetIsBurstCard -> 16.dp
            targetSelected -> 14.dp
            else -> 8.dp
        }

        // Synchronously resolve on-screen target rect & hide target card before first close frame
        val initialRawTarget = lookupPhotoBounds(targetPhoto.key)
        val initialOnScreen = isRectOnScreen(initialRawTarget)
        if (initialOnScreen && initialRawTarget != null) {
            closeTargetRect = if (!targetIsBurstCard && targetSelected) {
                initialRawTarget.deflate(selectedInsetPx)
            } else {
                initialRawTarget
            }
            onHiddenGridPhotoChanged(targetPhoto.key)
        }

        scope.launch {
            if (!initialOnScreen) {
                onEnsureGridPhotoVisible(targetPhoto.key)
                androidx.compose.runtime.withFrameNanos { }
                val rawTarget = lookupPhotoBounds(targetPhoto.key)
                val onScreen = isRectOnScreen(rawTarget)
                closeTargetRect = if (onScreen && rawTarget != null) {
                    if (!targetIsBurstCard && targetSelected) rawTarget.deflate(selectedInsetPx) else rawTarget
                } else {
                    null
                }
                if (onScreen) {
                    onHiddenGridPhotoChanged(targetPhoto.key)
                }
            }

            heroProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 310, easing = HeroCloseEasing)
            )
            onHiddenGridPhotoChanged(null)
            onDarkBackdropChanged(false)
            onClose()
        }
    }

    // True Android 14+ Predictive Back: scale/shift/round live with finger, then seamlessly launch Hero close
    PredictiveBackHandler(enabled = !isClosing && backHandlerEnabled) { progressFlow ->
        predictiveReboundJob?.cancel()
        try {
            progressFlow.collect { backEvent ->
                predictiveBackEdge = backEvent.swipeEdge
                predictiveBackProgress = backEvent.progress.coerceIn(0f, 1f)
            }
            triggerClose()
        } catch (_: CancellationException) {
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

    // Predictive Back for swipe-up metadata sheet: smoothly lowers sheet without closing fullscreen
    PredictiveBackHandler(enabled = infoSheetProgress > 0.04f && !isClosing && backHandlerEnabled) { progressFlow ->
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
        autoAdvanceJob?.cancel()
        isCurrentPageZoomed = false
        if (infoSheetProgress > 0.001f) {
            infoSheetAnimJob?.cancel()
            infoSheetProgress = 0f
        }
    }

    fun scheduleAutoAdvanceIfNeeded(previousRating: Int, effectiveNextRating: Int) {
        autoAdvanceJob?.cancel()
        if (!shouldAutoAdvanceAfterRating(previousRating, effectiveNextRating, autoAdvanceAfterRating)) {
            return
        }
        val originPage = pagerState.currentPage
        val originKey = currentPhoto.key
        if (originPage >= photos.lastIndex) return
        autoAdvanceJob = scope.launch {
            delay(240L)
            if (!isClosing &&
                pagerState.currentPage == originPage &&
                photos.getOrNull(originPage)?.key == originKey &&
                originPage < photos.lastIndex
            ) {
                pagerState.animateScrollToPage(originPage + 1)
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
    val isHeroInFlight = isClosing || t < 0.998f
    val dragFraction = (dismissOffsetY / 700f).coerceIn(0f, 1f)
    val predFraction = predictiveBackProgress.coerceIn(0f, 1f)
    val combinedExitFraction = maxOf(dragFraction, predFraction)
    val dragBgAlpha = (1f - combinedExitFraction * 0.85f).coerceIn(0.15f, 1f)
    val gestureScale = ((1f - dragFraction * 0.22f) * (1f - predFraction * 0.16f)).coerceIn(0.65f, 1f)
    val gestureTx = (if (predictiveBackEdge == BackEventCompat.EDGE_LEFT) 1f else -1f) *
        rootSize.width * 0.08f * predFraction
    val gestureCornerDp = maxOf(dragFraction * 16f, predFraction * 22f).dp
    val statusBarTopPx = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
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
                                triggerClose()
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
                ZoomablePhotoPage(
                    photo = pageDisplayPhoto,
                    isActivePage = isActivePage,
                    otgLoader = otgLoader,
                    wantOriginal = originalRequested[pageDisplayPhoto.key] == true,
                    rotateLandscapeInPortrait = rotateLandscapeInPortrait,
                    initialAspectRatio = if (pageViewingCrop) {
                        val m = photoMetadataMap[pageDisplayPhoto.key]
                        if (m != null && m.displayWidth > 0 && m.displayHeight > 0) {
                            m.displayWidth.toFloat() / m.displayHeight.toFloat()
                        } else {
                            0f
                        }
                    } else {
                        lookupPhotoAspect(photo.key)
                    },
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
                            onShowMessage("原图载入失败：$reason")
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
                    photoMetadata = photoMetadataMap[pageDisplayPhoto.key],
                    focusPointDisplayMode = if (pageViewingCrop) FocusPointDisplayMode.OFF else focusPointDisplayMode,
                    chromeRevealToken = if (isActivePage) chromeRevealToken else 0,
                    suppressFocusOverlay = isHeroInFlight || sheetP > 0.04f || dismissOffsetY > 4f
                )
            }
        }

        // One-shot GPU-smooth Hero Photo transition layer:
        // Continuously interpolates center, size, corner radius, and 0° <-> 90° rotation for landscape-in-portrait!
        val activeHeroLoader = otgLoader
        if (isHeroInFlight && activeHeroLoader != null && rootSize.width > 0 && rootSize.height > 0) {
            val heroPhoto = if (isClosing) (closePhoto ?: currentPhoto) else initialPhoto
            val heroAspect = lookupPhotoAspect(heroPhoto.key).coerceAtLeast(0.2f)
            val heroWillRotate90 = rotateLandscapeInPortrait &&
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
            val largeCenter = if (isClosing) {
                closeStartCenter ?: Offset(rootSize.width / 2f, rootSize.height / 2f)
            } else {
                Offset(rootSize.width / 2f, rootSize.height / 2f)
            }
            val largeScale = if (isClosing) closeStartScale else 1f
            val largeCorner = if (isClosing) closeStartCornerDp else 0.dp
            val largeW = fullUnrotW * largeScale
            val largeH = fullUnrotH * largeScale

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
            val foldAspect = lookupPhotoAspect(currentPhoto.key).coerceAtLeast(0.2f)
            val foldRotated = rotateLandscapeInPortrait &&
                rootSize.height > rootSize.width &&
                foldAspect > 1.05f
            val unrotFitted = computeHeroFittedRect(rootSize, foldAspect)
            val rotFillScale = if (foldRotated && unrotFitted.height > 1f) {
                computeHeroFittedRect(rootSize, 1f / foldAspect).width / unrotFitted.height
            } else {
                1f
            }
            val startW = unrotFitted.width * rotFillScale
            val startH = unrotFitted.height * rotFillScale
            val startRot = if (foldRotated) 90f else 0f
            val startCenterX = rootSize.width / 2f
            val startCenterY = rootSize.height / 2f

            val dockW = with(density) { 62.dp.toPx() }
            val dockH = with(density) { 128.dp.toPx() }
            val dockCenterX = dockW / 2f
            val dockCenterY = rootSize.height / 2f + with(density) { 12.dp.toPx() }

            val curW = lerpFloat(startW, dockW, foldP).coerceAtLeast(1f)
            val curH = lerpFloat(startH, dockH, foldP).coerceAtLeast(1f)
            val curCx = lerpFloat(startCenterX, dockCenterX, foldP)
            val curCy = lerpFloat(startCenterY, dockCenterY, foldP)
            val curRot = lerpFloat(startRot, 0f, foldP)
            val endCornerDp = lerpDp(0.dp, 16.dp, foldP).coerceAtLeast(0.dp)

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
                            topStart = 0.dp,
                            bottomStart = 0.dp,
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
                IconButton(onClick = { triggerClose() }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回", tint = Color.White)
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
                            append(if (aspectStr != null) " · 裁切 $aspectStr" else " · 裁切版")
                            if (currentPhoto.cropImported) append(" · 已导裁切")
                        } else {
                            currentPhoto.primaryRawExt?.let { append(" · +$it") }
                            if (currentPhoto.hasCrop) append(" · 含裁切")
                            if (currentPhoto.imported) append(" · 已导入")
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
                                        animationSpec = tween(durationMillis = 270, easing = EmphasizedDecelerate)
                                    )
                                    onDarkBackdropChanged(false)
                                    onStartCompare(currentPhoto.key)
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Compare,
                            contentDescription = "分屏对比",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                val isCurrentLandscape = lookupPhotoAspect(currentPhoto.key) > 1.05f
                val showRotateActive = rotateLandscapeInPortrait && isCurrentLandscape
                val rotateBtnBg by animateColorAsState(
                    targetValue = if (showRotateActive) Color(0x38A8C7FA) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "rotateBtnBg"
                )
                val rotateBtnTint by animateColorAsState(
                    targetValue = when {
                        showRotateActive -> Color(0xFFA8C7FA)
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
                        contentDescription = if (rotateLandscapeInPortrait) "关闭横图竖看" else "开启横图竖看",
                        tint = rotateBtnTint,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // Fixed 40dp HD icon slot so ScreenRotation never shifts horizontally across states
                key(currentDisplayPhoto.key) {
                    val preCached = remember(currentDisplayPhoto.key, isInspection) {
                        if (isInspection) {
                            previewOriginalReady
                        } else {
                            OtgThumbnailLoader.getVerifiedOriginalCacheFile(context, currentDisplayPhoto) != null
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
            val origWidth = 56.dp
            val cropWidth = 68.dp
            val indicatorOffsetX = lerpDp(0.dp, origWidth, p)
            val indicatorWidth = lerpDp(origWidth, cropWidth, p)

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)),
                modifier = Modifier.height(34.dp)
            ) {
                Box(modifier = Modifier.padding(3.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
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
                            start = MaterialTheme.colorScheme.onSecondaryContainer,
                            stop = MaterialTheme.colorScheme.onSurfaceVariant,
                            fraction = p
                        )
                        val cropColor = lerpColor(
                            start = MaterialTheme.colorScheme.onSurfaceVariant,
                            stop = MaterialTheme.colorScheme.onSecondaryContainer,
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
                                text = "原图",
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
                                    text = "裁切",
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

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(tween(220, easing = EmphasizedDecelerate)) +
                slideInVertically(tween(220, easing = EmphasizedDecelerate)) { it / 2 },
            exit = fadeOut(tween(160)) + slideOutVertically(tween(160)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 18.dp)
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

        // iPhone Photos-style swipe-up metadata sheet (rises 1:1 with finger, zero top-bar clutter)
        if (infoSheetProgress > 0.005f && !isHeroInFlight && rootSize.height > 0) {
            val sheetHeightDp = with(density) { sheetHeightPx.toDp() }
            PhotoExifSheet(
                photo = currentDisplayPhoto,
                metadata = photoMetadataMap[currentDisplayPhoto.key],
                isLoadingMetadata = loadingMetadataKeys[currentDisplayPhoto.key] == true,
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
    onImportSingle: () -> Unit,
    onDeleteSingle: () -> Unit,
    onSetRating: (Int) -> Unit,
    onQuickOneTapRating: () -> Unit = {},
    onToggleFlag: (PhotoFlag) -> Unit
) {
    val barHeight = 56.dp
    val capsuleBg = Color(0xFF1F2229).copy(alpha = 0.92f)
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current

    // Single synchronized driver for both capsules: zero phase mismatch, zero center-jitter, zero text clipping
    val morph by animateFloatAsState(
        targetValue = if (enableRatingTools && ratingExpanded) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.86f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "bottomDualCapsuleMorph"
    )
    val clampedMorph = morph.coerceIn(0f, 1f)

    val leftExpandedWidth = 244.dp
    val rightExpandedWidth = 280.dp
    val leftWidth = lerpDp(leftExpandedWidth, barHeight, clampedMorph)
    val rightWidth = lerpDp(barHeight, rightExpandedWidth, clampedMorph)

    // Clean non-overlapping crossfade thresholds so labels only appear when capsule is wide enough
    val leftExpandedAlpha = ((1f - clampedMorph) * 2.4f - 0.55f).coerceIn(0f, 1f)
    val leftOrbAlpha = (clampedMorph * 2.4f - 1.15f).coerceIn(0f, 1f)
    val rightExpandedAlpha = (clampedMorph * 2.4f - 0.55f).coerceIn(0f, 1f)
    val rightOrbAlpha = ((1f - clampedMorph) * 2.4f - 1.15f).coerceIn(0f, 1f)

    val selectBtnContainer by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.secondaryContainer
        },
        animationSpec = tween(220),
        label = "previewSelectBg"
    )
    val selectBtnContent by animateColorAsState(
        targetValue = if (isSelected) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onSecondaryContainer
        },
        animationSpec = tween(220),
        label = "previewSelectFg"
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Left: Primary action capsule (expands by default; cleanly morphs into a clear "back to actions" orb)
        Surface(
            shape = CircleShape,
            color = capsuleBg,
            shadowElevation = 8.dp,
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
                            .padding(horizontal = 8.dp)
                            .graphicsLayer {
                                alpha = leftExpandedAlpha
                                val s = lerpFloat(0.92f, 1f, leftExpandedAlpha)
                                scaleX = s
                                scaleY = s
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                    ) {
                        Button(
                            onClick = onToggleSelect,
                            enabled = !isDeleting && clampedMorph < 0.3f,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = selectBtnContainer,
                                contentColor = selectBtnContent
                            ),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.RadioButtonUnchecked
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(if (isSelected) "已选" else "选定", maxLines = 1)
                        }

                        FilledTonalButton(
                            onClick = onImportSingle,
                            enabled = !isBusy && clampedMorph < 0.3f,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 13.dp, vertical = 0.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(if (isImporting) "导入中" else "导入", maxLines = 1)
                        }

                        IconButton(
                            onClick = onDeleteSingle,
                            enabled = !isBusy && clampedMorph < 0.3f,
                            modifier = Modifier.size(40.dp),
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = Color(0xFF4A1F21),
                                contentColor = Color(0xFFFFB4AB),
                                disabledContainerColor = Color(0xFF2E2223),
                                disabledContentColor = Color(0xFF8C6B68)
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "删除照片及关联文件",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                if (leftOrbAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .size(barHeight)
                            .clickable(enabled = clampedMorph > 0.7f) { onSetRatingExpanded(false) }
                            .graphicsLayer {
                                alpha = leftOrbAlpha
                                val s = lerpFloat(0.82f, 1f, leftOrbAlpha)
                                scaleX = s
                                scaleY = s
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                Color.White.copy(alpha = 0.12f)
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                    contentDescription = "返回选定与导入操作栏",
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        Color.White.copy(alpha = 0.92f)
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
                shadowElevation = 8.dp,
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
                                    containerColor = if (isRejected) Color(0xFF6B2024) else Color.Transparent,
                                    contentColor = if (isRejected) Color(0xFFFFB4AB) else Color.White.copy(alpha = 0.72f)
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Block,
                                    contentDescription = "弃用",
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = { onToggleFlag(PhotoFlag.PICKED) },
                                enabled = clampedMorph > 0.7f,
                                modifier = Modifier.size(36.dp),
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (isPicked) Color(0xFF1B5E36) else Color.Transparent,
                                    contentColor = if (isPicked) Color(0xFFA6F2B8) else Color.White.copy(alpha = 0.72f)
                                )
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Flag,
                                    contentDescription = "选取",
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
                                IconButton(
                                    onClick = { onSetRating(star) },
                                    enabled = clampedMorph > 0.7f,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        imageVector = if (active) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = "$star 星",
                                        tint = if (active) Color(0xFFFFC107) else Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (rightOrbAlpha > 0.01f) {
                        val orbInnerBg = when {
                            isPicked -> Color(0xFF1B5E36)
                            isRejected -> Color(0xFF6B2024)
                            photo.rating > 0 -> Color(0xFF423210)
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
                                    val s = lerpFloat(0.82f, 1f, rightOrbAlpha)
                                    scaleX = s
                                    scaleY = s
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
                                                    contentDescription = if (enableQuickOneTapRating) "单击取消评星，长按展开评价栏" else "展开评价栏",
                                                    tint = Color(0xFFFFC107),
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
                                                contentDescription = "展开评价栏",
                                                tint = Color(0xFFA6F2B8),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        isRejected -> {
                                            Icon(
                                                imageVector = Icons.Rounded.Block,
                                                contentDescription = "展开评价栏",
                                                tint = Color(0xFFFFB4AB),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        else -> {
                                            Icon(
                                                imageVector = Icons.Rounded.StarBorder,
                                                contentDescription = if (enableQuickOneTapRating) "一键打 ${quickRatingStar} 星，长按展开评价栏" else "展开评价栏",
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

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}
