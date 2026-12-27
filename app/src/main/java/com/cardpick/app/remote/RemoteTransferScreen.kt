package com.cardpick.app.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.BitmapFactory
import android.util.LruCache
import android.view.OrientationEventListener
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import com.cardpick.app.ui.ExpressiveLinearWavyProgress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ImageNotSupported
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cardpick.app.ui.ExpressiveMotion
import com.cardpick.app.ui.LocalCardPickColors
import com.cardpick.app.ui.OriginalStatusMorphBadge
import com.cardpick.app.ui.SafeLazyGridPrefetchStrategy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Three-state landscape camera monitor modes:
 * - [LIVE_VIEW]: Default 3:2 Live View stage, equidistant left control rail, right depth-fade photo wheel.
 * - [PHOTO_ZOOM]: Enlarged raw photo stage (pinch/double-tap zoom), Live View shrunk to left PiP parting buttons,
 *                 bottom-left button switches to single-JPEG Import, scrolling right wheel switches active photo.
 * - [GRID_3COL]: 3-column photo grid with 3D table-drop entrance, right wheel fades into vertical fast scroller.
 */
internal enum class RemoteMonitorMode {
    LIVE_VIEW,
    PHOTO_ZOOM,
    GRID_3COL,
}

private enum class PhotoStageTransitionKind {
    NONE,
    FLY_FROM_SOURCE,
    BOUNCE_RISE,
    BOUNCE_DROP_EXIT,
    SHRINK_TO_RAIL,
}

private val MonitorEmphasizedEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val MonitorExitEasing = CubicBezierEasing(0.32f, 0f, 0.2f, 1f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteTransferScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    keepDiscoveryOnExit: Boolean = false,
    disconnectOnExit: Boolean = true,
    manageSystemChrome: Boolean = true,
    viewModel: RemoteTransferViewModel = viewModel(
        factory = RemoteTransferViewModel.factory(LocalContext.current),
    ),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    DisposableEffect(viewModel, keepDiscoveryOnExit, disconnectOnExit) {
        viewModel.startDiscovery()
        onDispose {
            if (context.findActivity()?.isChangingConfigurations != true) {
                if (!keepDiscoveryOnExit) {
                    viewModel.onExitScreen()
                } else if (disconnectOnExit) {
                    viewModel.disconnect()
                }
            }
        }
    }

    val errorBanner = uiState.errorBanner ?: (uiState.sessionState as? RemoteSessionState.Error)?.let { err ->
        RemoteErrorGuide.buildBanner(err.kind, err.codeHex, err.message)
    }

    RemoteTransferContent(
        uiState = uiState,
        errorBanner = errorBanner,
        onBack = {
            if (!keepDiscoveryOnExit) {
                viewModel.onExitScreen()
            } else if (disconnectOnExit) {
                viewModel.disconnect()
            }
            onBack()
        },
        onConnect = viewModel::connect,
        onDisconnect = viewModel::disconnect,
        onDismissErrorBanner = viewModel::dismissErrorBanner,
        onToggleLiveViewPaused = viewModel::toggleLiveViewPaused,
        onTriggerShutter = viewModel::triggerShutter,
        onRefreshCatalog = viewModel::refreshContents,
        onCancelExport = viewModel::cancelExport,
        onClearExportState = viewModel::clearExportState,
        getCachedThumbnail = viewModel::getCachedThumbnail,
        onRequestThumbnail = viewModel::requestThumbnail,
        onCancelThumbnail = viewModel::cancelThumbnail,
        onGridViewOpenChanged = viewModel::setGridViewOpen,
        onOpenFullscreenPreview = viewModel::openFullscreenPreview,
        getCachedPreview = viewModel::getCachedPreview,
        hasCachedHdPreview = viewModel::hasCachedHdPreview,
        onCloseFullscreenPreview = viewModel::closeFullscreenPreview,
        onExportPrimaryJpeg = viewModel::exportPrimaryJpeg,
        manageSystemChrome = manageSystemChrome,
        modifier = modifier,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RemoteTransferContent(
    uiState: RemoteTransferUiState,
    errorBanner: RemoteErrorBanner?,
    onBack: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onDismissErrorBanner: () -> Unit,
    onToggleLiveViewPaused: () -> Unit,
    onTriggerShutter: () -> Unit,
    onRefreshCatalog: () -> Unit,
    onCancelExport: () -> Unit,
    onClearExportState: () -> Unit,
    getCachedThumbnail: (RemoteContentItem) -> ByteArray?,
    onRequestThumbnail: (RemoteContentItem) -> Unit,
    onOpenFullscreenPreview: (RemoteContentItem) -> Unit,
    getCachedPreview: (RemoteContentItem) -> ByteArray?,
    onCloseFullscreenPreview: () -> Unit,
    onExportPrimaryJpeg: (RemoteContentItem) -> Unit,
    modifier: Modifier = Modifier,
    onCancelThumbnail: (RemoteContentItem) -> Unit = {},
    onGridViewOpenChanged: (Boolean) -> Unit = {},
    hasCachedHdPreview: (RemoteContentItem) -> Boolean = { it.contentId in uiState.exportedContentIds },
    manageSystemChrome: Boolean = true,
    initialMonitorMode: RemoteMonitorMode = RemoteMonitorMode.LIVE_VIEW,
    previewActiveIndex: Int = 0,
    previewLiveViewBitmap: ImageBitmap? = null,
    previewThumbnailBitmap: ((RemoteContentItem) -> ImageBitmap?)? = null,
    previewFullscreenBitmap: ((RemoteContentItem) -> ImageBitmap?)? = null,
) {
    val isReady = uiState.sessionState is RemoteSessionState.Ready
    val isInspection = LocalInspectionMode.current
    val context = LocalContext.current
    val view = LocalView.current

    // Keep Activity stably in Portrait and hide system bars when entered standalone (e.g. Settings);
    // RemoteMonitorWorkspace renders as an in-place rotated landscape darkroom with zero OS rotation stutter!
    DisposableEffect(isReady, isInspection, manageSystemChrome) {
        if (!isInspection && isReady && manageSystemChrome) {
            val activity = context.findActivity()
            val window = activity?.window
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            var savedLightStatus: Boolean? = null
            var savedLightNav: Boolean? = null
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                savedLightStatus = controller.isAppearanceLightStatusBars
                savedLightNav = controller.isAppearanceLightNavigationBars
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.isAppearanceLightStatusBars = false
                controller.isAppearanceLightNavigationBars = false
            }
            onDispose {
                if (activity?.isChangingConfigurations != true) {
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    if (window != null) {
                        val controller = WindowCompat.getInsetsController(window, view)
                        savedLightStatus?.let { controller.isAppearanceLightStatusBars = it }
                        savedLightNav?.let { controller.isAppearanceLightNavigationBars = it }
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }
        } else {
            onDispose {}
        }
    }

    if (isReady) {
        // Track physical phone tilt so the in-place rotated landscape darkroom supports both +90° (standard
        // counter-clockwise landscape) and -90° (reverse landscape) smoothly without OS Activity rotation!
        var preferredLandscapeDeg by remember { mutableFloatStateOf(90f) }
        DisposableEffect(context, isInspection) {
            if (isInspection) {
                onDispose {}
            } else {
                val listener = object : OrientationEventListener(context) {
                    override fun onOrientationChanged(orientation: Int) {
                        if (orientation == ORIENTATION_UNKNOWN) return
                        // 225..315 deg = top of phone on user's left (standard landscape -> +90f)
                        // 45..135 deg  = top of phone on user's right (reverse landscape -> -90f)
                        when (orientation) {
                            in 235..305 -> if (preferredLandscapeDeg != 90f) preferredLandscapeDeg = 90f
                            in 55..125 -> if (preferredLandscapeDeg != -90f) preferredLandscapeDeg = -90f
                        }
                    }
                }
                if (listener.canDetectOrientation()) {
                    listener.enable()
                }
                onDispose {
                    listener.disable()
                }
            }
        }

        BoxWithConstraints(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            val needsInPlaceRotation = !isInspection && maxWidth < maxHeight
            val effectiveRotation = if (needsInPlaceRotation) preferredLandscapeDeg else 0f
            val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
            val safeStartPadding: Dp
            val safeEndPadding: Dp
            if (needsInPlaceRotation) {
                val topCutout = cutoutPadding.calculateTopPadding()
                val bottomCutout = cutoutPadding.calculateBottomPadding()
                if (effectiveRotation >= 0f) {
                    safeStartPadding = topCutout
                    safeEndPadding = bottomCutout
                } else {
                    safeStartPadding = bottomCutout
                    safeEndPadding = topCutout
                }
            } else {
                safeStartPadding = cutoutPadding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
                safeEndPadding = cutoutPadding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
            }

            LandscapeRotatedBox(
                rotationDegrees = effectiveRotation,
                modifier = Modifier.fillMaxSize(),
            ) {
                RemoteMonitorWorkspace(
                    uiState = uiState,
                    errorBanner = errorBanner,
                    onBack = onBack,
                    onDismissErrorBanner = onDismissErrorBanner,
                    onToggleLiveViewPaused = onToggleLiveViewPaused,
                    onTriggerShutter = onTriggerShutter,
                    onRefreshCatalog = onRefreshCatalog,
                    onCancelExport = onCancelExport,
                    onClearExportState = onClearExportState,
                    getCachedThumbnail = getCachedThumbnail,
                    onRequestThumbnail = onRequestThumbnail,
                    onCancelThumbnail = onCancelThumbnail,
                    onGridViewOpenChanged = onGridViewOpenChanged,
                    onOpenFullscreenPreview = onOpenFullscreenPreview,
                    getCachedPreview = getCachedPreview,
                    hasCachedHdPreview = hasCachedHdPreview,
                    onCloseFullscreenPreview = onCloseFullscreenPreview,
                    onExportPrimaryJpeg = onExportPrimaryJpeg,
                    safeStartPadding = safeStartPadding,
                    safeEndPadding = safeEndPadding,
                    isInPlaceRotated = needsInPlaceRotation,
                    initialMonitorMode = initialMonitorMode,
                    previewActiveIndex = previewActiveIndex,
                    previewLiveViewBitmap = previewLiveViewBitmap,
                    previewThumbnailBitmap = previewThumbnailBitmap,
                    previewFullscreenBitmap = previewFullscreenBitmap,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    } else {
        // Pre-connection setup screen (used when entering from Settings while camera is idle/connecting/error)
        RemotePreConnectScaffold(
            uiState = uiState,
            errorBanner = errorBanner,
            onBack = onBack,
            onConnect = onConnect,
            onDisconnect = onDisconnect,
            onDismissErrorBanner = onDismissErrorBanner,
            modifier = modifier,
        )
    }
}

@Composable
private fun RemoteMonitorWorkspace(
    uiState: RemoteTransferUiState,
    errorBanner: RemoteErrorBanner?,
    onBack: () -> Unit,
    onDismissErrorBanner: () -> Unit,
    onToggleLiveViewPaused: () -> Unit,
    onTriggerShutter: () -> Unit,
    onRefreshCatalog: () -> Unit,
    onCancelExport: () -> Unit,
    onClearExportState: () -> Unit,
    getCachedThumbnail: (RemoteContentItem) -> ByteArray?,
    onRequestThumbnail: (RemoteContentItem) -> Unit,
    onCancelThumbnail: (RemoteContentItem) -> Unit,
    onGridViewOpenChanged: (Boolean) -> Unit,
    onOpenFullscreenPreview: (RemoteContentItem) -> Unit,
    getCachedPreview: (RemoteContentItem) -> ByteArray?,
    hasCachedHdPreview: (RemoteContentItem) -> Boolean,
    onCloseFullscreenPreview: () -> Unit,
    onExportPrimaryJpeg: (RemoteContentItem) -> Unit,
    safeStartPadding: Dp,
    safeEndPadding: Dp,
    isInPlaceRotated: Boolean,
    initialMonitorMode: RemoteMonitorMode,
    previewActiveIndex: Int,
    previewLiveViewBitmap: ImageBitmap?,
    previewThumbnailBitmap: ((RemoteContentItem) -> ImageBitmap?)?,
    previewFullscreenBitmap: ((RemoteContentItem) -> ImageBitmap?)?,
    modifier: Modifier = Modifier,
) {
    val isInspection = LocalInspectionMode.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var mode by rememberSaveable { mutableStateOf(initialMonitorMode) }
    var prevModeBeforeGrid by rememberSaveable { mutableStateOf(RemoteMonitorMode.LIVE_VIEW) }
    var activeIndex by rememberSaveable { mutableIntStateOf(previewActiveIndex) }

    val contents = uiState.contents
    val safeActiveIndex = if (contents.isEmpty()) 0 else activeIndex.coerceIn(0, contents.lastIndex)
    val activeItem = contents.getOrNull(safeActiveIndex)

    // Continuous floating-point scroll position for the right-hand magnetic-snap photo wheel
    val railScrollPos = remember { Animatable(safeActiveIndex.toFloat()) }
    var railIsDragging by remember { mutableStateOf(false) }

    // Track head contentId so newly captured photos smoothly glide in from above & push the wheel down
    // with zero 1-frame snap flash!
    var prevHeadContentId by remember { mutableStateOf(contents.firstOrNull()?.contentId) }
    var suppressRailIndexCross by remember { mutableStateOf(false) }
    val pendingHeadInsertShift = remember(contents, prevHeadContentId) {
        val oldHead = prevHeadContentId
        if (oldHead != null && contents.isNotEmpty() && contents.first().contentId != oldHead) {
            contents.indexOfFirst { it.contentId == oldHead }.coerceAtLeast(0)
        } else {
            0
        }
    }

    LaunchedEffect(contents) {
        if (contents.isEmpty()) {
            prevHeadContentId = null
            if (activeIndex != 0) activeIndex = 0
            railScrollPos.snapTo(0f)
            return@LaunchedEffect
        }

        val newHeadId = contents.first().contentId
        val oldHeadId = prevHeadContentId

        if (oldHeadId != null && oldHeadId != newHeadId) {
            val insertedCount = contents.indexOfFirst { it.contentId == oldHeadId }
            if (insertedCount > 0) {
                // Pre-warm thumbnail fetches for newly arrived photo(s) immediately
                for (i in 0 until insertedCount.coerceAtMost(4)) {
                    onRequestThumbnail(contents[i])
                }

                if (!railIsDragging && (mode == RemoteMonitorMode.LIVE_VIEW || activeIndex == 0)) {
                    suppressRailIndexCross = true
                    try {
                        val compensated = (railScrollPos.value + insertedCount.toFloat())
                            .coerceAtMost(contents.lastIndex.toFloat())
                        railScrollPos.snapTo(compensated)
                        prevHeadContentId = newHeadId
                        // Brief micro-pause so the fresh thumbnail decodes before rolling smoothly into focus
                        delay(45L)
                        activeIndex = 0
                        railScrollPos.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.84f,
                                stiffness = 175f,
                            ),
                        )
                    } finally {
                        suppressRailIndexCross = false
                    }
                    return@LaunchedEffect
                } else {
                    val shiftedIdx = (activeIndex + insertedCount).coerceAtMost(contents.lastIndex)
                    activeIndex = shiftedIdx
                    if (!railIsDragging) {
                        val compensated = (railScrollPos.value + insertedCount.toFloat())
                            .coerceAtMost(contents.lastIndex.toFloat())
                        railScrollPos.snapTo(compensated)
                    }
                    prevHeadContentId = newHeadId
                    return@LaunchedEffect
                }
            }
        }

        prevHeadContentId = newHeadId
        if (activeIndex > contents.lastIndex) {
            activeIndex = contents.lastIndex
            railScrollPos.snapTo(activeIndex.toFloat())
        }
    }

    // Track exact local workspace coordinates (rotation-invariant!) for seamless flight transitions.
    // Plain HashMaps (not SnapshotStateMaps) avoid invalidating Compose on every scroll frame.
    var workspaceCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val railItemBounds = remember { HashMap<Int, Rect>() }
    val gridItemBounds = remember { HashMap<Int, Rect>() }
    val decodedThumbCache = remember { LruCache<Long, ImageBitmap>(120) }

    // Photo zoom stage transition states
    var photoStageMounted by remember { mutableStateOf(mode == RemoteMonitorMode.PHOTO_ZOOM) }
    var photoTransitionKind by remember { mutableStateOf(PhotoStageTransitionKind.NONE) }
    var photoFlySourceRect by remember { mutableStateOf<Rect?>(null) }
    val photoTransitionProgress = remember { Animatable(if (mode == RemoteMonitorMode.PHOTO_ZOOM) 1f else 0f) }

    // 3-Column grid mount + staggered drop-flat / soft recede exit states
    var gridMounted by remember { mutableStateOf(mode == RemoteMonitorMode.GRID_3COL) }
    var gridEnteringEpoch by remember { mutableIntStateOf(if (mode == RemoteMonitorMode.GRID_3COL) 1 else 0) }
    var gridEntranceBaseIndex by remember { mutableIntStateOf(0) }
    var gridInitialEntranceDone by remember(gridEnteringEpoch) {
        mutableStateOf(isInspection || gridEnteringEpoch == 0)
    }
    var gridExiting by remember { mutableStateOf(false) }
    var gridExcludedExitIndex by remember { mutableIntStateOf(-1) }
    @OptIn(ExperimentalFoundationApi::class)
    val gridState = rememberLazyGridState(
        prefetchStrategy = remember { SafeLazyGridPrefetchStrategy() },
    )

    // Auto-pause Live View while browsing the 3-column grid so 100% USB & UI frame budget serve thumbnails
    LaunchedEffect(mode) {
        onGridViewOpenChanged(mode == RemoteMonitorMode.GRID_3COL)
    }
    DisposableEffect(Unit) {
        onDispose { onGridViewOpenChanged(false) }
    }
    LaunchedEffect(gridEnteringEpoch) {
        if (!isInspection && gridEnteringEpoch > 0) {
            gridInitialEntranceDone = false
            delay(560L)
            gridInitialEntranceDone = true
        }
    }

    // Live View shutter blink (toast-free tactile confirmation)
    var shutterBlinkEpoch by remember { mutableIntStateOf(0) }
    var prevTriggeringShutter by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.isTriggeringShutter) {
        if (uiState.isTriggeringShutter && !prevTriggeringShutter) {
            shutterBlinkEpoch++
        }
        prevTriggeringShutter = uiState.isTriggeringShutter
    }

    // Auto-clear export success toast pill after a short pause
    LaunchedEffect(uiState.exportState) {
        if (!isInspection && uiState.exportState is RemoteExportUiState.Success) {
            delay(2400L)
            onClearExportState()
        }
    }

    fun selectPhotoForZoom(index: Int, sourceRect: Rect?) {
        val target = contents.getOrNull(index) ?: return
        activeIndex = index
        scope.launch { railScrollPos.snapTo(index.toFloat()) }
        onOpenFullscreenPreview(target)

        val comingFromGrid = mode == RemoteMonitorMode.GRID_3COL
        mode = RemoteMonitorMode.PHOTO_ZOOM

        if (comingFromGrid) {
            gridExcludedExitIndex = index
            gridExiting = true
            scope.launch {
                delay(240L)
                if (mode != RemoteMonitorMode.GRID_3COL) {
                    gridMounted = false
                    gridExiting = false
                    gridExcludedExitIndex = -1
                }
            }
        }

        photoFlySourceRect = sourceRect
        photoTransitionKind = PhotoStageTransitionKind.FLY_FROM_SOURCE
        photoStageMounted = true
        scope.launch {
            photoTransitionProgress.snapTo(0f)
            photoTransitionProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = MonitorEmphasizedEasing),
            )
            photoTransitionKind = PhotoStageTransitionKind.NONE
        }
    }

    fun returnToLiveView() {
        val prev = mode
        if (prev == RemoteMonitorMode.LIVE_VIEW) return
        mode = RemoteMonitorMode.LIVE_VIEW
        onCloseFullscreenPreview()

        if (prev == RemoteMonitorMode.GRID_3COL) {
            gridExcludedExitIndex = -1
            gridExiting = true
            scope.launch {
                delay(240L)
                if (mode != RemoteMonitorMode.GRID_3COL) {
                    gridMounted = false
                    gridExiting = false
                }
            }
        } else if (prev == RemoteMonitorMode.PHOTO_ZOOM && photoStageMounted) {
            photoFlySourceRect = railItemBounds[safeActiveIndex]
            photoTransitionKind = PhotoStageTransitionKind.SHRINK_TO_RAIL
            scope.launch {
                photoTransitionProgress.snapTo(1f)
                photoTransitionProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 360, easing = MonitorEmphasizedEasing),
                )
                if (mode != RemoteMonitorMode.PHOTO_ZOOM) {
                    photoStageMounted = false
                    photoTransitionKind = PhotoStageTransitionKind.NONE
                }
            }
        }
    }

    fun returnToPhotoZoomFromGridToggle() {
        val target = contents.getOrNull(safeActiveIndex)
        if (target == null) {
            returnToLiveView()
            return
        }
        mode = RemoteMonitorMode.PHOTO_ZOOM
        onOpenFullscreenPreview(target)

        gridExcludedExitIndex = -1
        gridExiting = true
        scope.launch {
            delay(230L)
            if (mode != RemoteMonitorMode.GRID_3COL) {
                gridMounted = false
                gridExiting = false
            }
        }

        photoTransitionKind = PhotoStageTransitionKind.BOUNCE_RISE
        photoStageMounted = true
        scope.launch {
            photoTransitionProgress.snapTo(0f)
            photoTransitionProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = MonitorEmphasizedEasing),
            )
            photoTransitionKind = PhotoStageTransitionKind.NONE
        }
    }

    fun toggleGridMode() {
        if (mode == RemoteMonitorMode.GRID_3COL) {
            if (prevModeBeforeGrid == RemoteMonitorMode.PHOTO_ZOOM && contents.isNotEmpty()) {
                returnToPhotoZoomFromGridToggle()
            } else {
                returnToLiveView()
            }
            return
        }

        val comingFrom = mode
        prevModeBeforeGrid = comingFrom
        mode = RemoteMonitorMode.GRID_3COL
        if (comingFrom == RemoteMonitorMode.PHOTO_ZOOM) {
            onCloseFullscreenPreview()
            // Bounce-drop downward exit for enlarged photo
            photoTransitionKind = PhotoStageTransitionKind.BOUNCE_DROP_EXIT
            scope.launch {
                photoTransitionProgress.snapTo(0f)
                photoTransitionProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 350, easing = CubicBezierEasing(0.36f, 0f, 0.66f, -0.18f)),
                )
                if (mode == RemoteMonitorMode.GRID_3COL) {
                    photoStageMounted = false
                    photoTransitionKind = PhotoStageTransitionKind.NONE
                }
            }
        }

        gridExiting = false
        gridExcludedExitIndex = -1
        scope.launch {
            delay(if (comingFrom == RemoteMonitorMode.PHOTO_ZOOM) 150L else 100L)
            if (mode == RemoteMonitorMode.GRID_3COL) {
                gridEntranceBaseIndex = gridState.firstVisibleItemIndex
                gridMounted = true
                gridEnteringEpoch++
            }
        }
    }

    // Intercept system back cleanly inside State 2 / State 3
    BackHandler(enabled = mode != RemoteMonitorMode.LIVE_VIEW) {
        if (mode == RemoteMonitorMode.GRID_3COL) {
            toggleGridMode()
        } else {
            returnToLiveView()
        }
    }

    // Continuous PiP transition progress: 0f = State 1 (full stage + equidistant left rail), 1f = State 2/3 (left PiP + parted buttons)
    val pipProgress by animateFloatAsState(
        targetValue = if (mode == RemoteMonitorMode.LIVE_VIEW) 0f else 1f,
        animationSpec = tween(durationMillis = 430, easing = MonitorEmphasizedEasing),
        label = "monitorPipProgress",
    )

    // Right rail blur-out progress: 0f = State 1/2 photo wheel, 1f = State 3 vertical fast scroller
    val gridOverlayProgress by animateFloatAsState(
        targetValue = if (mode == RemoteMonitorMode.GRID_3COL) 1f else 0f,
        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
        label = "monitorGridOverlayProgress",
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onGloballyPositioned { workspaceCoords = it },
    ) {
        val totalW = maxWidth
        val totalH = maxHeight
        val leftRailBaseW = 84.dp
        val leftRailWidth = leftRailBaseW + safeStartPadding
        val rightRailWidth = 104.dp + safeEndPadding

        // Center stage available bounds (strictly 3:2 frame centered dead-center on screen when possible)
        val stageAreaLeft = leftRailWidth + 4.dp
        val stageAreaRight = totalW - rightRailWidth - 4.dp
        val stageAreaWidth = (stageAreaRight - stageAreaLeft).coerceAtLeast(120.dp)
        val stageAreaHeight = (totalH - 16.dp).coerceAtLeast(100.dp)
        val rawStageW = minOf(stageAreaWidth, stageAreaHeight * 1.5f)
        val rawStageH = rawStageW / 1.5f
        val idealStageLeft = (totalW - rawStageW) / 2f
        val maxStageLeft = (stageAreaRight - rawStageW).coerceAtLeast(stageAreaLeft)
        val stageLeft = idealStageLeft.coerceIn(stageAreaLeft, maxStageLeft)
        val stageTop = (totalH - rawStageH) / 2f

        // Permanent top-left connection status micro-capsule sits at y = 14dp..52dp (aligned with top-right '<' button)
        val statusBadgeTop = 14.dp
        val statusBadgeBottom = 56.dp
        val railZoneTop = statusBadgeBottom + 6.dp
        val railZoneBottom = (totalH - 14.dp).coerceAtLeast(railZoneTop + 180.dp)
        val railZoneHeight = railZoneBottom - railZoneTop

        // Left rail button geometry (vertically centered inside [railZoneTop, railZoneBottom] in ALL states!):
        // - State 1 (pipProgress = 0): 4 buttons strictly equidistant & compactly centered
        // - State 2/3 (pipProgress = 1): Refresh / Pause / Import keep exact compact 14dp spacing;
        //   PiP slots above Refresh and gently parts Exit upward while keeping the whole 5-item group centered!
        val btnSize = 46.dp
        val compactGap = 14.dp
        val compactGroupH = btnSize * 4 + compactGap * 3
        val compactStartTop = railZoneTop + ((railZoneHeight - compactGroupH) / 2f).coerceAtLeast(0.dp)

        val pipW = 60.dp
        val pipH = 40.dp
        val pipGap = 12.dp
        val pipLeft = safeStartPadding + (leftRailBaseW - pipW) / 2f
        val partedGroupH = btnSize * 4 + pipH + pipGap * 2 + compactGap * 2
        val partedExitTop = railZoneTop + ((railZoneHeight - partedGroupH) / 2f).coerceAtLeast(0.dp)
        val pipTop = partedExitTop + btnSize + pipGap
        val partedRefreshTop = pipTop + pipH + pipGap
        val partedPauseTop = partedRefreshTop + btnSize + compactGap
        val partedActionTop = partedPauseTop + btnSize + compactGap

        val btnExitTop = lerpDpValue(compactStartTop, partedExitTop, pipProgress)
        val btnRefreshTop = lerpDpValue(compactStartTop + btnSize + compactGap, partedRefreshTop, pipProgress)
        val btnPauseTop = lerpDpValue(compactStartTop + (btnSize + compactGap) * 2, partedPauseTop, pipProgress)
        val btnActionTop = lerpDpValue(compactStartTop + (btnSize + compactGap) * 3, partedActionTop, pipProgress)
        val btnCenterX = safeStartPadding + (leftRailBaseW - btnSize) / 2f

        // --- LAYER 1: 3-COLUMN PHOTO GRID (State 3) ---
        if (gridMounted) {
            Box(
                modifier = Modifier
                    .offset(x = stageAreaLeft, y = 10.dp)
                    .size(width = stageAreaWidth, height = (totalH - 20.dp).coerceAtLeast(100.dp))
                    .zIndex(12f),
            ) {
                if (contents.isEmpty() && !uiState.isLoadingContents) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Text(
                            text = "暂无可显示的照片或视频",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.58f),
                        )
                    }
                } else {
                    val gridFlingDecay = rememberSplineBasedDecay<Float>()
                    var gridFlingJob by remember { mutableStateOf<Job?>(null) }

                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(3),
                        userScrollEnabled = !isInPlaceRotated,
                        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (isInPlaceRotated) {
                                    Modifier
                                        .systemGestureExclusion()
                                        .pointerInput(gridState, gridFlingDecay) {
                                            awaitEachGesture {
                                                val down = awaitFirstDown(requireUnconsumed = false)
                                                val wasFlinging = gridFlingJob?.isActive == true
                                                if (wasFlinging) {
                                                    gridFlingJob?.cancel()
                                                    gridFlingJob = null
                                                    down.consume()
                                                }

                                                val velocityTracker = VelocityTracker()
                                                var cumulativeDragY = 0f
                                                var overSlopY = 0f
                                                val dragStart = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                                                    change.consume()
                                                    overSlopY = overSlop
                                                } ?: return@awaitEachGesture

                                                // Seed velocity tracker in rotated local Y coordinates (immune to
                                                // Compose's unrotated screen-space VelocityTracker bug under rotationZ=±90°).
                                                velocityTracker.addPosition(down.uptimeMillis, Offset.Zero)
                                                cumulativeDragY += overSlopY
                                                velocityTracker.addPosition(
                                                    dragStart.uptimeMillis,
                                                    Offset(0f, cumulativeDragY),
                                                )
                                                gridState.dispatchRawDelta(-overSlopY)

                                                val completed = verticalDrag(dragStart.id) { change ->
                                                    val dy = change.positionChange().y
                                                    if (dy != 0f) {
                                                        change.consume()
                                                        cumulativeDragY += dy
                                                        velocityTracker.addPosition(
                                                            change.uptimeMillis,
                                                            Offset(0f, cumulativeDragY),
                                                        )
                                                        gridState.dispatchRawDelta(-dy)
                                                    }
                                                }

                                                if (completed) {
                                                    val flingVelY = (-velocityTracker.calculateVelocity().y)
                                                        .coerceIn(-14_000f, 14_000f)
                                                    if (abs(flingVelY) > 60f) {
                                                        gridFlingJob?.cancel()
                                                        gridFlingJob = scope.launch {
                                                            gridState.scroll {
                                                                var prev = 0f
                                                                AnimationState(
                                                                    initialValue = 0f,
                                                                    initialVelocity = flingVelY,
                                                                ).animateDecay(gridFlingDecay) {
                                                                    val delta = value - prev
                                                                    val consumed = scrollBy(delta)
                                                                    prev = value
                                                                    if (abs(delta - consumed) > 0.5f) {
                                                                        cancelAnimation()
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        itemsIndexed(
                            items = contents,
                            key = { _, item -> item.contentId },
                        ) { index, item ->
                            val cachedThumb = remember(item.contentId, uiState.thumbnailCacheVersion) {
                                getCachedThumbnail(item)
                            }
                            DisposableEffect(item.contentId) {
                                onRequestThumbnail(item)
                                onDispose { onCancelThumbnail(item) }
                            }
                            val relativeEntranceIndex = index - gridEntranceBaseIndex
                            MonitorGridPhotoCard(
                                index = index,
                                item = item,
                                thumbnailBytes = cachedThumb,
                                decodedThumbCache = decodedThumbCache,
                                previewBitmap = previewThumbnailBitmap?.invoke(item),
                                hasNoThumbnail = item.contentId in uiState.noThumbnailContentIds,
                                isExported = item.contentId in uiState.exportedContentIds,
                                isFocused = index == safeActiveIndex,
                                enterEpoch = gridEnteringEpoch,
                                animateEntrance = !gridInitialEntranceDone && relativeEntranceIndex in 0 until 12,
                                entranceStaggerIndex = relativeEntranceIndex.coerceAtLeast(0),
                                isExiting = gridExiting,
                                isExcludedFromExit = index == gridExcludedExitIndex,
                                onBoundsChanged = { childCoords ->
                                    val root = workspaceCoords
                                    if (root != null && root.isAttached && childCoords.isAttached) {
                                        gridItemBounds[index] = root.localBoundingBoxOf(childCoords, clipBounds = false)
                                    }
                                },
                                onClick = {
                                    selectPhotoForZoom(index, gridItemBounds[index])
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    activeIndex = index
                                    scope.launch { railScrollPos.snapTo(index.toFloat()) }
                                },
                            )
                        }
                    }
                }
            }
        }

        // --- LAYER 2: ENLARGED PHOTO ZOOM STAGE (State 2, pure sharp 0dp native raw frame!) ---
        if (photoStageMounted && activeItem != null) {
            val previewBytes = remember(activeItem.contentId, uiState.previewCacheVersion) {
                getCachedPreview(activeItem)
            }
            val isHdPreviewReady = remember(activeItem.contentId, uiState.previewCacheVersion, uiState.exportedContentIds) {
                hasCachedHdPreview(activeItem)
            }
            val thumbFallback = remember(activeItem.contentId, uiState.thumbnailCacheVersion) {
                getCachedThumbnail(activeItem)
            }
            val activeExportForStage = uiState.exportState as? RemoteExportUiState.Exporting
            val isExportingThisItem = activeExportForStage?.contentId == activeItem.contentId
            val stageExportProgressPct = if (isExportingThisItem && activeExportForStage.totalBytes > 0L) {
                ((activeExportForStage.bytesDownloaded * 100L) / activeExportForStage.totalBytes).toInt().coerceIn(0, 99)
            } else {
                0
            }
            val t = photoTransitionProgress.value.coerceIn(0f, 1f)

            val (curLeft, curTop, curW, curH, curCorner, curAlpha, curTransY, curScale) = when (photoTransitionKind) {
                PhotoStageTransitionKind.FLY_FROM_SOURCE,
                PhotoStageTransitionKind.SHRINK_TO_RAIL,
                -> {
                    val src = photoFlySourceRect
                    if (src != null && src.width > 0f && src.height > 0f) {
                        val sLeft = with(density) { src.left.toDp() }
                        val sTop = with(density) { src.top.toDp() }
                        val sW = with(density) { src.width.toDp() }
                        val sH = with(density) { src.height.toDp() }
                        val alpha = if (photoTransitionKind == PhotoStageTransitionKind.SHRINK_TO_RAIL) {
                            (t / 0.55f).coerceIn(0f, 1f)
                        } else {
                            (0.85f + 0.15f * t).coerceIn(0f, 1f)
                        }
                        PhotoStageGeometry(
                            left = lerpDpValue(sLeft, stageLeft, t),
                            top = lerpDpValue(sTop, stageTop, t),
                            width = lerpDpValue(sW, rawStageW, t),
                            height = lerpDpValue(sH, rawStageH, t),
                            corner = lerpDpValue(4.dp, 0.dp, t),
                            alpha = alpha,
                            translationY = 0f,
                            scale = 1f,
                        )
                    } else {
                        PhotoStageGeometry(stageLeft, stageTop, rawStageW, rawStageH, 0.dp, t, 0f, lerp(0.92f, 1f, t))
                    }
                }

                PhotoStageTransitionKind.BOUNCE_DROP_EXIT -> {
                    // Brief upward lift (0..0.22) then accelerated downward drop out of screen
                    val dropPx = with(density) { totalH.toPx() }
                    val liftPx = with(density) { (-14).dp.toPx() }
                    val ty = if (t < 0.22f) {
                        lerp(0f, liftPx, t / 0.22f)
                    } else {
                        val dt = (t - 0.22f) / 0.78f
                        lerp(liftPx, dropPx * 1.05f, dt * dt)
                    }
                    val sc = if (t < 0.22f) lerp(1f, 1.015f, t / 0.22f) else lerp(1.015f, 0.88f, (t - 0.22f) / 0.78f)
                    val al = if (t < 0.25f) 1f else (1f - (t - 0.25f) / 0.70f).coerceIn(0f, 1f)
                    PhotoStageGeometry(stageLeft, stageTop, rawStageW, rawStageH, 0.dp, al, ty, sc)
                }

                PhotoStageTransitionKind.BOUNCE_RISE -> {
                    // Mirror upward bounce-rise from below
                    val risePx = with(density) { totalH.toPx() }
                    val overshootPx = with(density) { (-6).dp.toPx() }
                    val ty = if (t < 0.74f) {
                        val rt = t / 0.74f
                        lerp(risePx * 0.92f, overshootPx, 1f - (1f - rt).pow(3))
                    } else {
                        lerp(overshootPx, 0f, (t - 0.74f) / 0.26f)
                    }
                    val sc = lerp(0.90f, 1f, t)
                    val al = (t / 0.45f).coerceIn(0f, 1f)
                    PhotoStageGeometry(stageLeft, stageTop, rawStageW, rawStageH, 0.dp, al, ty, sc)
                }

                PhotoStageTransitionKind.NONE -> {
                    PhotoStageGeometry(stageLeft, stageTop, rawStageW, rawStageH, 0.dp, 1f, 0f, 1f)
                }
            }

            MonitorZoomablePhotoStage(
                item = activeItem,
                previewBytes = previewBytes ?: thumbFallback,
                previewBitmap = previewFullscreenBitmap?.invoke(activeItem)
                    ?: previewThumbnailBitmap?.invoke(activeItem),
                isLoadingPreview = uiState.isLoadingFullscreenPreview && previewBytes == null,
                isHdReady = isHdPreviewReady,
                isExportingThisItem = isExportingThisItem,
                exportProgressPct = stageExportProgressPct,
                cornerRadius = curCorner,
                modifier = Modifier
                    .offset(x = curLeft, y = curTop)
                    .size(width = curW, height = curH)
                    .graphicsLayer {
                        alpha = curAlpha
                        translationY = curTransY
                        scaleX = curScale
                        scaleY = curScale
                    }
                    .zIndex(16f),
            )
        }

        // --- LAYER 3: LIVE VIEW SURFACE (Morphs seamlessly between Center Stage 0dp <-> Left PiP 4dp!) ---
        val lvLeft = lerpDpValue(stageLeft, pipLeft, pipProgress)
        val lvTop = lerpDpValue(stageTop, pipTop, pipProgress)
        val lvW = lerpDpValue(rawStageW, pipW, pipProgress)
        val lvH = lerpDpValue(rawStageH, pipH, pipProgress)
        val lvCorner = lerpDpValue(0.dp, 4.dp, pipProgress)
        val isPip = pipProgress > 0.5f

        MonitorLiveViewSurface(
            frame = uiState.liveViewFrame,
            fps = uiState.liveViewFps,
            isPaused = uiState.isLiveViewPaused,
            isPip = isPip,
            osdAlpha = (1f - pipProgress * 2.4f).coerceIn(0f, 1f),
            cornerRadius = lvCorner,
            shutterBlinkEpoch = shutterBlinkEpoch,
            previewBitmap = previewLiveViewBitmap,
            onClickPip = { if (mode != RemoteMonitorMode.LIVE_VIEW) returnToLiveView() },
            modifier = Modifier
                .offset(x = lvLeft, y = lvTop)
                .size(width = lvW, height = lvH)
                .zIndex(18f),
        )

        // --- LAYER 4: LEFT CONTROL RAIL (Top-Left Permanent Connection Status Capsule + 4 Pure-Icon M3E Darkroom Buttons) ---
        val readyState = uiState.sessionState as? RemoteSessionState.Ready
        val modelLabel = readyState?.modelName?.takeIf { it.isNotBlank() }
            ?: uiState.detectedDevice?.displayName?.removePrefix("Sony ")?.ifBlank { "ILCE-7C" }
            ?: "ILCE-7C"

        MonitorConnectionStatusBadge(
            modelName = modelLabel,
            photoCount = contents.size,
            isPaused = uiState.isLiveViewPaused,
            modifier = Modifier
                .offset(x = safeStartPadding + 6.dp, y = statusBadgeTop)
                .width(leftRailBaseW - 12.dp)
                .zIndex(22f),
        )

        val refreshSpin = rememberInfiniteTransition(label = "monitorRefreshSpin")
        val refreshAngle by refreshSpin.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "monitorRefreshAngle",
        )

        // 1. Exit
        DarkroomCircleIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = "退出监看",
            onClick = onBack,
            modifier = Modifier
                .offset(x = btnCenterX, y = btnExitTop)
                .zIndex(20f),
        )

        // 2. Refresh
        DarkroomCircleIconButton(
            icon = Icons.Rounded.Refresh,
            contentDescription = "刷新目录",
            iconRotationDeg = if (uiState.isLoadingContents && !isInspection) refreshAngle else 0f,
            onClick = onRefreshCatalog,
            modifier = Modifier
                .offset(x = btnCenterX, y = btnRefreshTop)
                .zIndex(20f),
        )

        // 3. Pause / Resume Live View
        DarkroomCircleIconButton(
            icon = if (uiState.isLiveViewPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
            contentDescription = if (uiState.isLiveViewPaused) "恢复监看" else "暂停监看",
            containerColor = if (uiState.isLiveViewPaused) Color(0x33F0C35A) else Color(0xFF1E2024),
            contentColor = if (uiState.isLiveViewPaused) Color(0xFFF0C35A) else Color(0xFFDBDCDF),
            borderColor = if (uiState.isLiveViewPaused) Color(0x6BF0C35A) else Color(0x1AFFFFFF),
            onClick = onToggleLiveViewPaused,
            modifier = Modifier
                .offset(x = btnCenterX, y = btnPauseTop)
                .zIndex(20f),
        )

        // 4. Bottom Action Button: Shutter (State 1) <-> Import JPG with Perimeter M3 Progress Ring (State 2 & 3)
        MonitorPrimaryActionButton(
            isShutterMode = mode == RemoteMonitorMode.LIVE_VIEW,
            isTriggeringShutter = uiState.isTriggeringShutter,
            canExportJpeg = activeItem?.primaryJpeg != null,
            isExported = activeItem != null && activeItem.contentId in uiState.exportedContentIds,
            exportState = uiState.exportState,
            onTriggerShutter = onTriggerShutter,
            onExportOrCancel = {
                if (uiState.exportState is RemoteExportUiState.Exporting) {
                    onCancelExport()
                } else if (activeItem != null && activeItem.primaryJpeg != null) {
                    onExportPrimaryJpeg(activeItem)
                }
            },
            modifier = Modifier
                .offset(x = btnCenterX, y = btnActionTop)
                .zIndex(20f),
        )

        // --- LAYER 5: RIGHT RAIL (Balanced Top-Right '<' + Airy Reserved Filter Space + Center-Anchored Continuous Snap Wheel / Fast Scroller) ---
        val toggleRotation by animateFloatAsState(
            targetValue = if (mode == RemoteMonitorMode.GRID_3COL) 180f else 0f,
            animationSpec = tween(durationMillis = 340, easing = MonitorEmphasizedEasing),
            label = "monitorGridArrowRotation",
        )
        val rightButtonSize = 44.dp
        val rightButtonX = totalW - safeEndPadding - 104.dp + (104.dp - rightButtonSize) / 2f

        // Top-right '<' button aligned horizontally with Left Rail's top Exit margin (16dp) for clean visual balance!
        DarkroomCircleIconButton(
            icon = Icons.Rounded.ChevronLeft,
            contentDescription = if (mode == RemoteMonitorMode.GRID_3COL) "关闭三列视图" else "展开三列照片",
            size = rightButtonSize,
            iconSize = 22.dp,
            iconRotationDeg = toggleRotation,
            onClick = { toggleGridMode() },
            modifier = Modifier
                .offset(x = rightButtonX, y = 16.dp)
                .zIndex(22f),
        )

        // Reserved lower right area: starts cleanly below the top button + generous reserved filter breathing room
        // Focus anchor inside this box is aligned with the OVERALL vertical screen center (totalH / 2)!
        val rightLowerTop = 16.dp + rightButtonSize + 22.dp // airy 22dp reserved filter space (zero visual clutter)
        val rightLowerHeight = (totalH - rightLowerTop - 8.dp).coerceAtLeast(120.dp)
        val centerAnchorInLower = (totalH / 2f - rightLowerTop).coerceIn(36.dp, rightLowerHeight * 0.48f)

        Box(
            modifier = Modifier
                .offset(x = totalW - safeEndPadding - 104.dp, y = rightLowerTop)
                .size(width = 104.dp, height = rightLowerHeight)
                .zIndex(20f),
        ) {
            // State 1 & 2: Continuous Smooth-Scroll Magnetic-Snap Depth Carousel
            val railAlpha = (1f - gridOverlayProgress).coerceIn(0f, 1f)
            if (railAlpha > 0.01f) {
                MonitorContinuousSnapPhotoRail(
                    contents = contents,
                    scrollPos = railScrollPos,
                    visualScrollOffset = pendingHeadInsertShift.toFloat(),
                    thumbnailCacheVersion = uiState.thumbnailCacheVersion,
                    activeIndex = safeActiveIndex,
                    highlightFocused = mode == RemoteMonitorMode.PHOTO_ZOOM,
                    anchorCenterY = centerAnchorInLower,
                    getCachedThumbnail = getCachedThumbnail,
                    decodedThumbCache = decodedThumbCache,
                    onRequestThumbnail = onRequestThumbnail,
                    previewThumbnailBitmap = previewThumbnailBitmap,
                    onBoundsChanged = { idx, childCoords ->
                        val root = workspaceCoords
                        if (root != null && root.isAttached && childCoords.isAttached) {
                            railItemBounds[idx] = root.localBoundingBoxOf(childCoords, clipBounds = false)
                        }
                    },
                    onDraggingChanged = { railIsDragging = it },
                    onActiveIndexCrossed = { nextIdx ->
                        if (!suppressRailIndexCross && nextIdx != activeIndex && nextIdx in contents.indices) {
                            activeIndex = nextIdx
                            if (mode == RemoteMonitorMode.PHOTO_ZOOM) {
                                onOpenFullscreenPreview(contents[nextIdx])
                            }
                        }
                    },
                    onPhotoClick = { idx ->
                        if (mode == RemoteMonitorMode.LIVE_VIEW) {
                            selectPhotoForZoom(idx, railItemBounds[idx])
                        } else if (mode == RemoteMonitorMode.PHOTO_ZOOM) {
                            activeIndex = idx
                            onOpenFullscreenPreview(contents[idx])
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = railAlpha
                            val sc = lerp(1f, 0.92f, gridOverlayProgress)
                            scaleX = sc
                            scaleY = sc
                        }
                        .then(
                            if (gridOverlayProgress > 0.02f) {
                                Modifier.blur((gridOverlayProgress * 10f).dp)
                            } else {
                                Modifier
                            },
                        ),
                )
            }

            // State 3: Vertical Fast Scroller synchronized bi-directionally with the 3-column grid
            if (gridOverlayProgress > 0.05f) {
                MonitorVerticalFastScroller(
                    gridState = gridState,
                    totalItems = contents.size,
                    columns = 3,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = gridOverlayProgress },
                )
            }
        }

        // --- LAYER 6: TOP MINIMAL DARKROOM PROGRESS / STATUS CAPSULE (M3E Wavy Progress while exporting; NEVER on Shutter!) ---
        val activeExporting = uiState.exportState as? RemoteExportUiState.Exporting
        val topStatusText: String? = when (val exp = uiState.exportState) {
            is RemoteExportUiState.Exporting -> "导出 ${exp.fileName}"
            is RemoteExportUiState.Success -> "已导出 ${exp.fileName} 至相册"
            is RemoteExportUiState.Failed -> "导出失败：${exp.fileName}"
            RemoteExportUiState.Idle -> errorBanner?.title
        }
        val isErrorToast = uiState.exportState is RemoteExportUiState.Failed ||
            (uiState.exportState is RemoteExportUiState.Idle && errorBanner != null)

        AnimatedVisibility(
            visible = !topStatusText.isNullOrBlank(),
            enter = fadeIn(tween(180)) + slideInVertically(initialOffsetY = { -it }),
            exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { -it }),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
                .zIndex(32f),
        ) {
            if (activeExporting != null) {
                val rawFraction = if (activeExporting.totalBytes > 0L) {
                    (activeExporting.bytesDownloaded.toFloat() / activeExporting.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val animatedFraction by animateFloatAsState(
                    targetValue = rawFraction,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    label = "monitorExportWavyFraction",
                )
                val pct = (rawFraction * 100f).roundToInt().coerceIn(0, 100)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xEB1B1C1E),
                    border = BorderStroke(1.dp, Color(0x24FFFFFF)),
                    modifier = Modifier.width(208.dp),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "导出 ${activeExporting.fileName}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFF0F1F3),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF8CB8FF),
                            )
                        }
                        ExpressiveLinearWavyProgress(
                            progress = animatedFraction,
                            color = Color(0xFF8CB8FF),
                            trackColor = Color(0x338CB8FF),
                            waveHeight = 3.dp,
                            strokeWidth = 3.5.dp,
                            wavelength = 20.dp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = if (isErrorToast) Color(0xE64C1C18) else Color(0xE618191C),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isErrorToast) Color(0x66FF8A7D) else Color(0x22FFFFFF),
                    ),
                    modifier = Modifier.clickable(
                        enabled = isErrorToast || uiState.exportState is RemoteExportUiState.Success,
                    ) {
                        if (errorBanner != null) onDismissErrorBanner()
                        if (uiState.exportState !is RemoteExportUiState.Exporting) onClearExportState()
                    },
                ) {
                    Text(
                        text = topStatusText.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isErrorToast) Color(0xFFFFDAD6) else Color(0xFFF0F1F3),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

private data class PhotoStageGeometry(
    val left: Dp,
    val top: Dp,
    val width: Dp,
    val height: Dp,
    val corner: Dp,
    val alpha: Float,
    val translationY: Float,
    val scale: Float,
)

/**
 * Permanent top-left frameless darkroom nameplate showing live connection status dot
 * (CardPick Emerald when streaming, Amber when paused), camera model, and SD photo count.
 */
@Composable
private fun MonitorConnectionStatusBadge(
    modelName: String,
    photoCount: Int,
    isPaused: Boolean,
    modifier: Modifier = Modifier,
) {
    val isInspection = LocalInspectionMode.current
    val cardPickColors = LocalCardPickColors.current
    val dotColor = if (isPaused) Color(0xFFF0C35A) else cardPickColors.darkroomPickContent

    val dotAlpha = if (isInspection || isPaused) {
        1f
    } else {
        val pulse = rememberInfiniteTransition(label = "remoteConnDotPulse")
        val anim by pulse.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "remoteConnDotAlpha",
        )
        anim
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .graphicsLayer { alpha = dotAlpha }
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = modelName,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.5.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp,
                ),
                color = Color(0xFFE6E8EC),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = "$photoCount 张",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = Color.White.copy(alpha = 0.48f),
            maxLines = 1,
        )
    }
}

@Composable
private fun DarkroomCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    iconSize: Dp = 20.dp,
    iconRotationDeg: Float = 0f,
    containerColor: Color = Color(0xFF1E2024),
    contentColor: Color = Color(0xFFDBDCDF),
    borderColor: Color = Color(0x1AFFFFFF),
    enabled: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = ExpressiveMotion.SpatialFast,
        label = "drCircleBtnScale",
    )
    val bg by animateColorAsState(containerColor, ExpressiveMotion.EffectsColor, label = "drBtnBg")
    val fg by animateColorAsState(contentColor, ExpressiveMotion.EffectsColor, label = "drBtnFg")
    val rim by animateColorAsState(borderColor, ExpressiveMotion.EffectsColor, label = "drBtnRim")

    Surface(
        shape = CircleShape,
        color = bg,
        contentColor = fg,
        border = BorderStroke(1.dp, rim),
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                ) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = fg,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer { rotationZ = iconRotationDeg },
            )
        }
    }
}

@Composable
private fun MonitorPrimaryActionButton(
    isShutterMode: Boolean,
    isTriggeringShutter: Boolean,
    canExportJpeg: Boolean,
    isExported: Boolean,
    exportState: RemoteExportUiState,
    onTriggerShutter: () -> Unit,
    onExportOrCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val isExporting = exportState is RemoteExportUiState.Exporting
    val exportProgress = if (exportState is RemoteExportUiState.Exporting && exportState.totalBytes > 0L) {
        (exportState.bytesDownloaded.toFloat() / exportState.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val pressScale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.86f
            isShutterMode && isTriggeringShutter -> 0.90f
            else -> 1f
        },
        animationSpec = ExpressiveMotion.SpatialFast,
        label = "monitorPrimaryBtnScale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(46.dp),
    ) {
        if (isShutterMode) {
            // Pro camera shutter button (white concentric circle with darkroom ring, zero toast!)
            Surface(
                shape = CircleShape,
                color = Color(0xFFF2F3F5),
                border = BorderStroke(2.5.dp, Color.White.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                        .border(2.dp, Color.Black, CircleShape)
                        .clip(CircleShape)
                        .clickable(
                            enabled = !isTriggeringShutter,
                            interactionSource = interactionSource,
                            indication = null,
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onTriggerShutter()
                        },
                ) {
                    if (isTriggeringShutter) {
                        CircularProgressIndicator(
                            color = Color(0xFF141619),
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF141619)),
                        )
                    }
                }
            }
        } else {
            // Import JPG button with native Material 3 CircularProgressIndicator hugging outer edge
            val enabled = canExportJpeg || isExporting
            val bg by animateColorAsState(
                targetValue = when {
                    isExporting -> Color(0xFF1D3557)
                    isExported && canExportJpeg -> Color(0xFF1D3557)
                    canExportJpeg -> Color(0xFF2864D4)
                    else -> Color(0xFF1C1E22)
                },
                animationSpec = ExpressiveMotion.EffectsColor,
                label = "importBtnBg",
            )
            val fg by animateColorAsState(
                targetValue = when {
                    isExporting -> Color(0xFF8CB8FF)
                    isExported && canExportJpeg -> Color(0xFF8CB8FF)
                    canExportJpeg -> Color.White
                    else -> Color(0xFF5C6068)
                },
                animationSpec = ExpressiveMotion.EffectsColor,
                label = "importBtnFg",
            )

            Surface(
                shape = CircleShape,
                color = bg,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (canExportJpeg || isExporting) Color(0x668CB8FF) else Color(0x10FFFFFF),
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .clickable(
                            enabled = enabled,
                            interactionSource = interactionSource,
                            indication = null,
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onExportOrCancel()
                        },
                ) {
                    Icon(
                        imageVector = when {
                            isExporting -> Icons.Rounded.Close
                            isExported && canExportJpeg -> Icons.Rounded.DownloadDone
                            else -> Icons.Rounded.Download
                        },
                        contentDescription = when {
                            isExporting -> "取消导出"
                            isExported && canExportJpeg -> "已导入（点击可重新导出 JPG）"
                            else -> "导出 JPG 至相册"
                        },
                        tint = fg,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (isExporting) {
                CircularProgressIndicator(
                    progress = { exportProgress },
                    color = Color(0xFF8CB8FF),
                    trackColor = Color(0x338CB8FF),
                    strokeWidth = 2.8.dp,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun MonitorLiveViewSurface(
    frame: RemoteLiveViewFrame?,
    fps: Float,
    isPaused: Boolean,
    isPip: Boolean,
    osdAlpha: Float,
    cornerRadius: Dp,
    shutterBlinkEpoch: Int,
    previewBitmap: ImageBitmap?,
    onClickPip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var decodedBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    val frameBytes = frame?.jpegBytes

    LaunchedEffect(frameBytes) {
        if (frameBytes == null || frameBytes.isEmpty()) {
            decodedBitmap = null
        } else {
            val decoded = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(frameBytes, 0, frameBytes.size)?.asImageBitmap()
            }
            if (decoded != null) {
                decodedBitmap = decoded
            }
        }
    }

    val blinkAlpha = remember { Animatable(0f) }
    LaunchedEffect(shutterBlinkEpoch) {
        if (shutterBlinkEpoch > 0) {
            blinkAlpha.snapTo(0.42f)
            blinkAlpha.animateTo(0f, animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing))
        }
    }

    val shape = RoundedCornerShape(cornerRadius)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(Color(0xFF0A0C10))
            .then(
                if (isPip) {
                    Modifier
                        .border(1.dp, Color(0x8C8CB8FF), shape)
                        .clickable(onClick = onClickPip)
                } else {
                    Modifier
                },
            ),
    ) {
        val activeBitmap = previewBitmap ?: decodedBitmap
        if (activeBitmap != null) {
            Image(
                bitmap = activeBitmap,
                contentDescription = "实时监看画面",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!isPip) {
            Text(
                text = if (isPaused) "已暂停" else "等待实时画面…",
                style = BareOsdTextStyle.copy(fontSize = 12.sp, color = Color.White.copy(alpha = 0.65f)),
            )
        }

        // Ultra-minimal bare OSD readout (ZERO background box, ZERO border)
        if (osdAlpha > 0.02f) {
            val osdText = when {
                isPaused -> "paused"
                frame != null -> {
                    val res = if (frame.width > 0 && frame.height > 0) "${frame.width}×${frame.height}" else "Live"
                    String.format(Locale.US, "%s · %.1f fps", res, fps)
                }
                else -> "Live View"
            }
            Text(
                text = osdText,
                style = BareOsdTextStyle,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 10.dp, top = 8.dp)
                    .graphicsLayer { alpha = osdAlpha },
            )
        }

        if (isPaused && !isPip) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.48f)),
            ) {
                Text(
                    text = "已暂停",
                    style = BareOsdTextStyle.copy(fontSize = 12.sp, color = Color.White.copy(alpha = 0.85f)),
                )
            }
        }

        if (blinkAlpha.value > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = blinkAlpha.value)),
            )
        }
    }
}

@Composable
private fun MonitorZoomablePhotoStage(
    item: RemoteContentItem,
    previewBytes: ByteArray?,
    previewBitmap: ImageBitmap?,
    isLoadingPreview: Boolean,
    isHdReady: Boolean,
    isExportingThisItem: Boolean,
    exportProgressPct: Int,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
) {
    var decodedBitmap by remember(item.contentId) { mutableStateOf<ImageBitmap?>(null) }
    var scale by remember(item.contentId) { mutableFloatStateOf(1f) }
    var panOffset by remember(item.contentId) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(previewBytes) {
        if (previewBytes != null && previewBytes.isNotEmpty()) {
            val decoded = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(previewBytes, 0, previewBytes.size)?.asImageBitmap()
            }
            if (decoded != null) {
                decodedBitmap = decoded
            }
        }
    }

    val targetFile = item.primaryJpeg ?: item.displayFile
    val badge = item.formatBadgeLabel()
    val osdText = buildString {
        append(targetFile?.fileName ?: "预览")
        if (targetFile != null) {
            append(" · ")
            append(formatByteSize(targetFile.sizeBytes))
        }
        if (badge.isNotEmpty()) {
            append(" · ")
            append(badge)
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color.Black)
            .pointerInput(item.contentId) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            panOffset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(item.contentId) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    scale = nextScale
                    panOffset = if (nextScale > 1.01f) panOffset + pan else Offset.Zero
                }
            },
    ) {
        val activeBitmap = previewBitmap ?: decodedBitmap
        if (activeBitmap != null) {
            Image(
                bitmap = activeBitmap,
                contentDescription = targetFile?.fileName ?: "预览图",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    },
            )
        } else if (!isLoadingPreview) {
            Icon(
                imageVector = if (item.primaryVideo != null) Icons.Rounded.Videocam else Icons.Rounded.ImageNotSupported,
                contentDescription = "暂无预览图",
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(36.dp),
            )
        }

        if (isLoadingPreview && activeBitmap == null) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.85f),
                strokeWidth = 2.dp,
                modifier = Modifier.size(26.dp),
            )
        }

        // Bare unobtrusive OSD text (zero box, zero border)
        Text(
            text = osdText,
            style = BareOsdTextStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = 8.dp, end = 48.dp),
        )

        // Top-End frameless HD morph badge (matching CardPick main fullscreen preview, zero extra black dot)
        AnimatedVisibility(
            visible = isHdReady || isExportingThisItem,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.82f, animationSpec = tween(180)),
            exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.82f, animationSpec = tween(130)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 2.dp),
        ) {
            key(item.contentId) {
                OriginalStatusMorphBadge(
                    isRequested = isExportingThisItem,
                    isReady = isHdReady,
                    isPreCached = isHdReady,
                    progressPct = exportProgressPct,
                    error = null,
                    onRequestOriginal = {},
                    onRetry = {},
                )
            }
        }
    }
}

/**
 * Continuous floating-point smooth-scrolling photo wheel with inertial fling + magnetic spring snap.
 *
 * - Focused item (`d = 0`) sits centered at [anchorCenterY] (aligned with screen vertical midline).
 * - Trailing items below center (`d > 0`) smoothly compress along a geometric perspective curve,
 *   progressively shrinking (`0.81^d`), softening with Gaussian blur, and fading across 5-6 levels.
 * - Scrolled-past items above center (`d < 0`) gently recede and fade out cleanly beneath the top rail.
 */
@Composable
private fun MonitorContinuousSnapPhotoRail(
    contents: List<RemoteContentItem>,
    scrollPos: Animatable<Float, *>,
    visualScrollOffset: Float,
    thumbnailCacheVersion: Int,
    activeIndex: Int,
    highlightFocused: Boolean,
    anchorCenterY: Dp,
    getCachedThumbnail: (RemoteContentItem) -> ByteArray?,
    decodedThumbCache: LruCache<Long, ImageBitmap>,
    onRequestThumbnail: (RemoteContentItem) -> Unit,
    previewThumbnailBitmap: ((RemoteContentItem) -> ImageBitmap?)?,
    onBoundsChanged: (Int, LayoutCoordinates) -> Unit,
    onDraggingChanged: (Boolean) -> Unit,
    onActiveIndexCrossed: (Int) -> Unit,
    onPhotoClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val baseW = 78.dp
    val baseH = 52.dp
    val stepPx = with(density) { 48.dp.toPx() }
    val maxIdx = (contents.size - 1).coerceAtLeast(0).toFloat()

    // Notify parent smoothly whenever continuous scroll crosses into a new nearest photo
    val nearestIndex by remember(contents.size) {
        derivedStateOf {
            if (contents.isEmpty()) 0 else scrollPos.value.roundToInt().coerceIn(0, contents.lastIndex)
        }
    }
    LaunchedEffect(nearestIndex) {
        onActiveIndexCrossed(nearestIndex)
    }

    val fadeMaskBrush = remember {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to Color.Transparent,
                0.12f to Color.Black,
                0.80f to Color.Black,
                1.00f to Color.Transparent,
            ),
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(brush = fadeMaskBrush, blendMode = BlendMode.DstIn)
            }
            .pointerInput(contents.size) {
                if (contents.isEmpty()) return@pointerInput
                val velocityTracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        velocityTracker.resetTracking()
                        onDraggingChanged(true)
                        scope.launch { scrollPos.stop() }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val cur = scrollPos.value
                        var deltaItems = -dragAmount / stepPx
                        if ((cur <= 0f && deltaItems < 0f) || (cur >= maxIdx && deltaItems > 0f)) {
                            deltaItems *= 0.30f
                        }
                        scope.launch {
                            scrollPos.snapTo((cur + deltaItems).coerceIn(-0.45f, maxIdx + 0.45f))
                        }
                    },
                    onDragEnd = {
                        onDraggingChanged(false)
                        val velY = velocityTracker.calculateVelocity().y
                        val velItemsPerSec = (-velY / stepPx).coerceIn(-16f, 16f)
                        scope.launch {
                            if (abs(velItemsPerSec) > 1.2f && scrollPos.value in 0f..maxIdx) {
                                scrollPos.updateBounds(lowerBound = -0.2f, upperBound = maxIdx + 0.2f)
                                scrollPos.animateDecay(
                                    initialVelocity = velItemsPerSec,
                                    animationSpec = exponentialDecay(frictionMultiplier = 2.6f),
                                )
                                scrollPos.updateBounds(lowerBound = null, upperBound = null)
                            }
                            val target = scrollPos.value.roundToInt().coerceIn(0, contents.lastIndex).toFloat()
                            scrollPos.animateTo(
                                targetValue = target,
                                animationSpec = spring(dampingRatio = 0.90f, stiffness = 240f),
                            )
                        }
                    },
                    onDragCancel = {
                        onDraggingChanged(false)
                        scope.launch {
                            val target = scrollPos.value.roundToInt().coerceIn(0, contents.lastIndex).toFloat()
                            scrollPos.animateTo(
                                targetValue = target,
                                animationSpec = spring(dampingRatio = 0.90f, stiffness = 240f),
                            )
                        }
                    },
                )
            },
    ) {
        if (contents.isEmpty()) return@Box

        val curScroll = scrollPos.value + visualScrollOffset
        val firstVisible = (curScroll - 1.5f).toInt().coerceAtLeast(0)
        val lastVisible = (curScroll + 6.0f).toInt().coerceAtMost(contents.lastIndex)

        for (idx in lastVisible downTo firstVisible) {
            val item = contents[idx]
            val d = idx - curScroll
            if (d < -1.35f || d > 5.8f) continue

            val yOffsetDp: Dp
            val scale: Float
            val blurDp: Dp
            val alpha: Float

            if (d >= 0f) {
                val ratio = 0.785f
                val geomY = 54f * (1f - ratio.pow(d)) / (1f - ratio)
                yOffsetDp = geomY.dp
                scale = 0.81f.pow(d)
                blurDp = ((d - 0.12f).coerceAtLeast(0f) * 1.2f).dp
                val baseAlpha = 0.74f.pow(d)
                alpha = if (d > 4.2f) {
                    baseAlpha * (1f - (d - 4.2f) / 1.4f).coerceIn(0f, 1f)
                } else {
                    baseAlpha
                }
            } else {
                val ad = -d
                yOffsetDp = (-44f * ad).dp
                scale = 0.82f.pow(ad)
                blurDp = (ad * 2.2f).dp
                alpha = (1f - ad * 1.05f).coerceIn(0f, 1f)
            }

            val cachedBytes = remember(item.contentId, thumbnailCacheVersion) {
                getCachedThumbnail(item)
            }
            LaunchedEffect(item.contentId) {
                onRequestThumbnail(item)
            }

            val isFocused = highlightFocused && abs(d) < 0.35f
            val itemTopDp = anchorCenterY + yOffsetDp - baseH / 2f

            MonitorRailThumbnailItem(
                item = item,
                thumbnailBytes = cachedBytes,
                decodedThumbCache = decodedThumbCache,
                previewBitmap = previewThumbnailBitmap?.invoke(item),
                isFocused = isFocused,
                blurRadius = blurDp,
                onBoundsChanged = { onBoundsChanged(idx, it) },
                onClick = {
                    scope.launch {
                        scrollPos.animateTo(
                            targetValue = idx.toFloat(),
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 280f),
                        )
                    }
                    onPhotoClick(idx)
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = itemTopDp)
                    .size(width = baseW, height = baseH)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                    }
                    .zIndex(50f - abs(d) * 8f),
            )
        }
    }
}

@Composable
private fun MonitorRailThumbnailItem(
    item: RemoteContentItem,
    thumbnailBytes: ByteArray?,
    decodedThumbCache: LruCache<Long, ImageBitmap>,
    previewBitmap: ImageBitmap?,
    isFocused: Boolean,
    blurRadius: Dp,
    onBoundsChanged: (LayoutCoordinates) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var decoded by remember(item.contentId) { mutableStateOf(decodedThumbCache.get(item.contentId)) }
    LaunchedEffect(item.contentId, thumbnailBytes) {
        if (decoded != null) return@LaunchedEffect
        val existing = decodedThumbCache.get(item.contentId)
        if (existing != null) {
            decoded = existing
            return@LaunchedEffect
        }
        if (thumbnailBytes != null && thumbnailBytes.isNotEmpty()) {
            val bmp = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(thumbnailBytes, 0, thumbnailBytes.size)?.asImageBitmap()
            }
            if (bmp != null) {
                decodedThumbCache.put(item.contentId, bmp)
                decoded = bmp
            }
        }
    }

    val shape = RoundedCornerShape(4.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .onGloballyPositioned { onBoundsChanged(it) }
            .then(if (blurRadius > 0.1.dp) Modifier.blur(blurRadius) else Modifier)
            .clip(shape)
            .background(Color(0xFF1A1C20))
            .then(
                if (isFocused) Modifier.border(1.5.dp, Color(0xD98CB8FF), shape)
                else Modifier,
            )
            .clickable(onClick = onClick),
    ) {
        val activeBitmap = previewBitmap ?: decoded
        if (activeBitmap != null) {
            Image(
                bitmap = activeBitmap,
                contentDescription = item.displayFile?.fileName ?: "缩略图",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = if (item.primaryVideo != null) Icons.Rounded.Videocam else Icons.Rounded.ImageNotSupported,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.35f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MonitorGridPhotoCard(
    index: Int,
    item: RemoteContentItem,
    thumbnailBytes: ByteArray?,
    decodedThumbCache: LruCache<Long, ImageBitmap>,
    previewBitmap: ImageBitmap?,
    hasNoThumbnail: Boolean,
    isExported: Boolean,
    isFocused: Boolean,
    enterEpoch: Int,
    animateEntrance: Boolean,
    entranceStaggerIndex: Int,
    isExiting: Boolean,
    isExcludedFromExit: Boolean,
    onBoundsChanged: (LayoutCoordinates) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val isInspection = LocalInspectionMode.current
    val density = LocalDensity.current
    var decoded by remember(item.contentId) { mutableStateOf(decodedThumbCache.get(item.contentId)) }

    LaunchedEffect(item.contentId, thumbnailBytes) {
        if (decoded != null) return@LaunchedEffect
        val existing = decodedThumbCache.get(item.contentId)
        if (existing != null) {
            decoded = existing
            return@LaunchedEffect
        }
        if (thumbnailBytes != null && thumbnailBytes.isNotEmpty()) {
            val bmp = withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(thumbnailBytes, 0, thumbnailBytes.size)?.asImageBitmap()
            }
            if (bmp != null) {
                decodedThumbCache.put(item.contentId, bmp)
                decoded = bmp
            }
        }
    }

    // Staggered 3D table-drop runs ONLY for the initial screenful when opening State 3;
    // cards scrolled in later appear instantaneously at 1f with zero delay or 3D transform overhead.
    val shouldAnimateDrop = !isInspection && enterEpoch > 0 && animateEntrance
    val dropProgress = remember(enterEpoch, item.contentId) {
        Animatable(if (shouldAnimateDrop) 0f else 1f)
    }
    LaunchedEffect(enterEpoch, item.contentId) {
        if (shouldAnimateDrop && dropProgress.value < 0.999f) {
            val staggerMs = (entranceStaggerIndex.coerceAtMost(8) * 28L)
            delay(staggerMs)
            dropProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = MonitorEmphasizedEasing),
            )
        }
    }

    val exitProgress by animateFloatAsState(
        targetValue = if (isExiting) 1f else 0f,
        animationSpec = tween(durationMillis = 230, easing = MonitorExitEasing),
        label = "gridCardExit_$index",
    )

    val p = dropProgress.value.coerceIn(0f, 1f)
    val needsTransform = (isExcludedFromExit && isExiting) || exitProgress > 0.005f || p < 0.999f
    val tiltZ = remember(index) { (if (index % 2 == 0) -3.4f else 3.2f) + ((index % 3) - 1) * 0.7f }
    val dropLiftPx = with(density) { (-20).dp.toPx() }
    val badgeLabel = item.formatBadgeLabel()
    val shape = RoundedCornerShape(4.dp)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 2f)
            .onGloballyPositioned { onBoundsChanged(it) }
            .then(
                if (needsTransform) {
                    Modifier.graphicsLayer {
                        if (isExcludedFromExit && isExiting) {
                            alpha = 0f
                        } else if (exitProgress > 0.005f) {
                            alpha = (1f - exitProgress).coerceIn(0f, 1f)
                            val s = lerp(1f, 0.90f, exitProgress)
                            scaleX = s
                            scaleY = s
                        } else {
                            cameraDistance = 14f * density.density
                            alpha = (p / 0.45f).coerceIn(0f, 1f)
                            translationY = lerp(dropLiftPx, 0f, p)
                            val s = lerp(1.10f, 1f, p)
                            scaleX = s
                            scaleY = s
                            rotationX = lerp(18f, 0f, p)
                            rotationZ = lerp(tiltZ, 0f, p)
                        }
                    }
                } else {
                    Modifier
                },
            )
            .then(if (exitProgress > 0.05f && !isExcludedFromExit) Modifier.blur((exitProgress * 3.5f).dp) else Modifier)
            .clip(shape)
            .background(Color(0xFF181A1E))
            .then(
                if (isFocused) Modifier.border(1.5.dp, Color(0xFF8CB8FF), shape)
                else Modifier,
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        val activeBitmap = previewBitmap ?: decoded
        when {
            activeBitmap != null -> {
                Image(
                    bitmap = activeBitmap,
                    contentDescription = item.displayFile?.fileName ?: "缩略图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            hasNoThumbnail -> {
                Icon(
                    imageVector = if (item.primaryVideo != null) Icons.Rounded.Videocam else Icons.Rounded.ImageNotSupported,
                    contentDescription = "无缩略图",
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(20.dp),
                )
            }
            else -> {
                CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.55f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (badgeLabel.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = Color.White,
                )
            }
        }

        if (isExported) {
            Surface(
                color = Color.Black.copy(alpha = 0.62f),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DownloadDone,
                    contentDescription = "已导入相册",
                    tint = Color.White,
                    modifier = Modifier
                        .padding(4.dp)
                        .size(13.dp),
                )
            }
        }
    }
}

/**
 * Right-rail vertical fast scroller for State 3 (`GRID_3COL`):
 * - Direct thumb tracking: tapping or dragging anywhere along the track immediately jumps/scrubs
 *   the 3-column grid to that proportional position.
 * - Proportional thumb height reflecting visible rows vs. total rows.
 * - Rounded glowing highlight thumb (`#8CB8FF`, `6dp -> 10dp` on drag) over a `4dp` 18% track
 *   with top-to-thumb progress tint, plus a floating row/index capsule on the left while dragging.
 */
@Composable
private fun MonitorVerticalFastScroller(
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    totalItems: Int,
    columns: Int,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val totalRows = ((totalItems + columns - 1) / columns).coerceAtLeast(1)
    val visibleRows by remember(totalItems, columns) {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                2.5f.coerceAtMost(totalRows.toFloat())
            } else {
                val avgRowPx = visibleItems.first().size.height.toFloat().coerceAtLeast(1f)
                val viewportPx = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)
                    .toFloat()
                    .coerceAtLeast(avgRowPx)
                (viewportPx / avgRowPx).coerceIn(1f, totalRows.toFloat())
            }
        }
    }
    val maxFirstRowFloat by remember(totalRows) {
        derivedStateOf { (totalRows.toFloat() - visibleRows).coerceAtLeast(0f) }
    }
    val gridFraction by remember(totalItems, columns) {
        derivedStateOf {
            if (totalItems <= columns || maxFirstRowFloat <= 0.01f) {
                0f
            } else {
                val firstRow = gridState.firstVisibleItemIndex / columns
                val rowHeightPx = gridState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height
                    ?.toFloat()?.coerceAtLeast(1f) ?: 140f
                val subRow = (gridState.firstVisibleItemScrollOffset / rowHeightPx).coerceIn(0f, 1f)
                ((firstRow.toFloat() + subRow) / maxFirstRowFloat).coerceIn(0f, 1f)
            }
        }
    }

    val activeFraction = if (isDragging) dragFraction else gridFraction
    val thumbColor = Color(0xFF8CB8FF)
    val thumbWidth by animateFloatAsState(
        targetValue = if (isDragging) 10f else 6f,
        animationSpec = ExpressiveMotion.SpatialFast,
        label = "fastScrollThumbW",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (isDragging) 0.50f else 0.22f,
        animationSpec = tween(durationMillis = 140),
        label = "fastScrollGlowAlpha",
    )

    val currentRow = (activeFraction * (totalRows - 1)).roundToInt().coerceIn(0, totalRows - 1) + 1
    val approxPhoto = ((currentRow - 1) * columns + 1).coerceIn(1, totalItems.coerceAtLeast(1))

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(vertical = 10.dp),
    ) {
        val trackHeight = (maxHeight * 0.86f).coerceIn(96.dp, 240.dp)
        val visibleRatio = (visibleRows / totalRows.toFloat()).coerceIn(0f, 1f)
        val maxThumbHeight = (trackHeight * 0.72f).coerceAtLeast(28.dp)
        val thumbHeight = (trackHeight * visibleRatio).coerceIn(28.dp, maxThumbHeight)
        val usableTravel = (trackHeight - thumbHeight).coerceAtLeast(1.dp)
        val thumbTop = usableTravel * activeFraction
        val thumbCenterY = thumbTop + thumbHeight / 2f
        val thumbHeightPx = with(density) { thumbHeight.toPx() }

        var scrollJob by remember { mutableStateOf<Job?>(null) }

        fun scrollToFraction(targetFraction: Float) {
            if (totalItems <= 0) return
            val clamped = targetFraction.coerceIn(0f, 1f)
            dragFraction = clamped
            val rowHeightPx = gridState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height
                ?.toFloat()?.coerceAtLeast(1f) ?: 140f
            val targetExactRow = clamped * maxFirstRowFloat
            val targetRow = targetExactRow.toInt().coerceIn(0, (totalRows - 1).coerceAtLeast(0))
            val targetOffsetPx = ((targetExactRow - targetRow) * rowHeightPx).roundToInt().coerceAtLeast(0)
            val targetIndex = (targetRow * columns).coerceIn(0, (totalItems - 1).coerceAtLeast(0))
            scrollJob?.cancel()
            scrollJob = scope.launch {
                gridState.scrollToItem(index = targetIndex, scrollOffset = targetOffsetPx)
            }
        }

        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .width(52.dp)
                .height(trackHeight)
                .pointerInput(totalItems, totalRows, thumbHeightPx) {
                    if (totalItems <= 0) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val usablePx = (size.height.toFloat() - thumbHeightPx).coerceAtLeast(1f)
                        fun fractionAt(yPx: Float): Float =
                            ((yPx - thumbHeightPx / 2f) / usablePx).coerceIn(0f, 1f)

                        isDragging = true
                        down.consume()
                        scrollToFraction(fractionAt(down.position.y))
                        try {
                            drag(down.id) { change ->
                                change.consume()
                                scrollToFraction(fractionAt(change.position.y))
                            }
                        } finally {
                            isDragging = false
                        }
                    }
                },
        ) {
            // 4dp track (18% white) with top-to-thumb progress tint
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(thumbCenterY.coerceIn(0.dp, trackHeight))
                        .clip(CircleShape)
                        .background(thumbColor.copy(alpha = 0.45f)),
                )
            }

            // Rounded glowing highlight thumb (6dp idle -> 10dp dragging)
            Box(
                modifier = Modifier
                    .offset(y = thumbTop)
                    .width(thumbWidth.dp)
                    .height(thumbHeight)
                    .drawBehind {
                        val spread = if (isDragging) 8.dp.toPx() else 4.dp.toPx()
                        val corner = (size.width + spread * 2f) / 2f
                        drawRoundRect(
                            color = thumbColor.copy(alpha = glowAlpha * 0.45f),
                            topLeft = Offset(-spread, -spread * 0.7f),
                            size = Size(size.width + spread * 2f, size.height + spread * 1.4f),
                            cornerRadius = CornerRadius(corner, corner),
                        )
                        val innerSpread = spread * 0.48f
                        val innerCorner = (size.width + innerSpread * 2f) / 2f
                        drawRoundRect(
                            color = thumbColor.copy(alpha = glowAlpha * 0.85f),
                            topLeft = Offset(-innerSpread, -innerSpread * 0.6f),
                            size = Size(size.width + innerSpread * 2f, size.height + innerSpread * 1.2f),
                            cornerRadius = CornerRadius(innerCorner, innerCorner),
                        )
                    }
                    .clip(CircleShape)
                    .background(thumbColor)
                    .border(
                        width = if (isDragging) 0.75.dp else 0.dp,
                        color = if (isDragging) Color.White.copy(alpha = 0.45f) else Color.Transparent,
                        shape = CircleShape,
                    ),
            )

            // Floating position indicator bubble to the left of the thumb while dragging
            val bubbleHalfHeight = 14.dp
            val bubbleY = (thumbCenterY - bubbleHalfHeight).coerceIn(0.dp, (trackHeight - bubbleHalfHeight * 2).coerceAtLeast(0.dp))
            AnimatedVisibility(
                visible = isDragging,
                enter = fadeIn(tween(110)) + scaleIn(tween(110), initialScale = 0.92f),
                exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.95f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-42).dp, y = bubbleY)
                    .wrapContentWidth(unbounded = true, align = Alignment.End),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xEB111827))
                        .border(1.dp, thumbColor.copy(alpha = 0.45f), CircleShape)
                        .padding(horizontal = 10.dp),
                ) {
                    Text(
                        text = "#$approxPhoto · $currentRow/${totalRows}行",
                        color = Color(0xFFF8FAFC),
                        style = TextStyle(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                        ),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * Fallback pre-connection UI when opening [RemoteTransferScreen] from Settings before connecting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemotePreConnectScaffold(
    uiState: RemoteTransferUiState,
    errorBanner: RemoteErrorBanner?,
    onBack: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onDismissErrorBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "USB 联机监看（实验）",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
            )
        },
        modifier = modifier.fillMaxSize(),
    ) { innerPadding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            val detectedDevice = uiState.detectedDevice
            val sessionState = uiState.sessionState
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Usb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = detectedDevice?.displayName ?: "未检测到 Sony 相机",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val detailText = if (detectedDevice != null) {
                                val vid = String.format(Locale.US, "0x%04X", detectedDevice.vendorId and 0xFFFF)
                                val pid = String.format(Locale.US, "0x%04X", detectedDevice.productId and 0xFFFF)
                                "VID $vid · PID $pid"
                            } else {
                                "请使用 C-to-C 线连接 Sony α7C（仅在点击连接后请求授权）"
                            }
                            Text(
                                text = detailText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    val stateText = when (sessionState) {
                        RemoteSessionState.Idle -> "状态：未连接"
                        is RemoteSessionState.Connecting -> "状态：${sessionState.stage.ifBlank { "连接中…" }}"
                        is RemoteSessionState.Ready -> "状态：已连接"
                        is RemoteSessionState.Error -> {
                            val code = sessionState.codeHex?.let { " [$it]" }.orEmpty()
                            "状态：连接异常$code"
                        }
                    }
                    Text(
                        text = stateText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Text(
                        text = "提示：请在相机「电脑遥控功能 → 静态影像保存目的地」设为「仅限相机」，避免联机拍照卡在机内缓冲。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (sessionState is RemoteSessionState.Connecting) {
                            Button(onClick = {}, enabled = false) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("连接中…")
                            }
                            TextButton(onClick = onDisconnect) {
                                Text("取消")
                            }
                        } else {
                            Button(
                                onClick = onConnect,
                                enabled = detectedDevice != null,
                            ) {
                                Text("连接相机")
                            }
                        }
                    }
                }
            }

            if (errorBanner != null) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = errorBanner.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            if (!errorBanner.codeHex.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        text = errorBanner.codeHex,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = errorBanner.guidance,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TextButton(onClick = onDismissErrorBanner) {
                                Text(
                                    text = "知道了",
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Measures [content] in true landscape dimensions (`width = parentHeight`, `height = parentWidth`)
 * and places it centered with GPU `rotationZ = [rotationDegrees]` (`+90f` or `-90f`), keeping the
 * host Activity stably in Portrait so Container Transform open/close never hits Android's OS
 * WindowManager rotation freeze. Compose automatically inverse-transforms all touch & drag events.
 */
@Composable
private fun LandscapeRotatedBox(
    rotationDegrees: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(
        content = content,
        modifier = modifier,
    ) { measurables, constraints ->
        val parentW = constraints.maxWidth
        val parentH = constraints.maxHeight
        val isRotated = abs(rotationDegrees % 180f) > 1f
        val childConstraints = if (isRotated) {
            Constraints.fixed(width = parentH, height = parentW)
        } else {
            Constraints.fixed(width = parentW, height = parentH)
        }
        val placeables = measurables.map { it.measure(childConstraints) }
        layout(parentW, parentH) {
            placeables.forEach { placeable ->
                val x = (parentW - placeable.width) / 2
                val y = (parentH - placeable.height) / 2
                placeable.placeWithLayer(x, y) {
                    rotationZ = rotationDegrees
                }
            }
        }
    }
}

private val BareOsdTextStyle = TextStyle(
    fontSize = 10.sp,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.2.sp,
    color = Color.White.copy(alpha = 0.62f),
    shadow = Shadow(
        color = Color.Black.copy(alpha = 0.85f),
        offset = Offset(0f, 1.5f),
        blurRadius = 3f,
    ),
)

private fun lerpDpValue(start: Dp, stop: Dp, fraction: Float): Dp =
    (start.value + (stop.value - start.value) * fraction).dp

private fun RemoteContentItem.formatBadgeLabel(): String = when {
    primaryRaw != null && primaryJpeg != null -> "RAW+JPG"
    primaryRaw != null -> "RAW"
    primaryVideo != null -> "MP4"
    primaryJpeg != null -> "JPG"
    else -> ""
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
