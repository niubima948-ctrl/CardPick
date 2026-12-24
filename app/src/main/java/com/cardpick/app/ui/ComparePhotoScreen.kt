package com.cardpick.app.ui

import androidx.compose.ui.res.stringResource
import com.cardpick.app.R
import com.cardpick.app.data.AppStrings
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp as lerpDp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cardpick.app.data.FocusPointDisplayMode
import com.cardpick.app.data.OtgImageQuality
import com.cardpick.app.data.OtgThumbRequest
import com.cardpick.app.data.OtgThumbnailLoader
import com.cardpick.app.data.PhotoFlag
import com.cardpick.app.data.PhotoMetadata
import com.cardpick.app.data.SdPhoto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private val CompareEmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val CompareEmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

@Suppress("DEPRECATION")
private val CenteredNoPaddingTextStyle = TextStyle(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both
    )
)

private data class CompareExifFields(
    val focal: String?,
    val aperture: String?,
    val shutter: String?,
    val iso: String?,
    val ev: String?
)

private fun extractCompareExifFields(meta: PhotoMetadata?): CompareExifFields {
    if (meta == null) return CompareExifFields(null, null, null, null, null)
    val focal = meta.focalLengthMm?.let { fl ->
        if (abs(fl - fl.roundToInt()) < 0.05) "${fl.roundToInt()}mm"
        else String.format(Locale.US, "%.1fmm", fl)
    } ?: meta.focalLength35mm?.let { "${it}mm" }
    val aperture = meta.fNumber?.let { f ->
        if (abs(f - f.roundToInt()) < 0.05) "f/${f.roundToInt()}"
        else String.format(Locale.US, "f/%.1f", f)
    }
    val shutter = meta.exposureTimeFormatted
    val iso = meta.iso?.let { "ISO$it" }
    val ev = meta.exposureBiasEv?.let { bias ->
        val sign = if (bias >= -0.04) "+" else ""
        val clean = if (abs(bias) < 0.04) 0.0 else bias
        String.format(Locale.US, "%s%.1fEV", sign, clean)
    }
    return CompareExifFields(focal, aperture, shutter, iso, ev)
}

private fun stripExtension(name: String): String {
    val dot = name.lastIndexOf('.')
    return if (dot > 0) name.substring(0, dot) else name
}

private fun computeCompareFittedRect(slotSize: IntSize, aspectRatio: Float): Rect {
    val cw = slotSize.width.toFloat()
    val ch = slotSize.height.toFloat()
    if (cw <= 0f || ch <= 0f || aspectRatio <= 0.05f) {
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

/**
 * Left-edge folded anchor dock displayed while the user selects Photo B from the grid.
 * Photo A peeks out cleanly from the left edge with soft elevation and an "A" badge;
 * tapping it cancels compare selection and smoothly expands back to fullscreen.
 */
@Composable
internal fun CompareAnchorEdgeDock(
    anchorPhoto: SdPhoto,
    rootOffset: Offset,
    onAnchorBoundsChanged: (Rect) -> Unit,
    onCancelToFullscreen: () -> Unit,
    predictiveBackProgress: Float = 0f,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val otgLoader = remember(context, isInspection) {
        if (isInspection) null else OtgThumbnailLoader.getImageLoader(context)
    }

    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = ExpressiveMotion.SpatialFast,
        label = "anchorDockPressScale"
    )

    // M3 Expressive tactile chrome settle on top of pixel-exact fold landing
    val badgeAlpha = remember(anchorPhoto.key) { Animatable(if (isInspection) 1f else 0f) }
    val dockPopScale = remember(anchorPhoto.key) { Animatable(if (isInspection) 1f else 0.92f) }
    LaunchedEffect(anchorPhoto.key) {
        if (isInspection) return@LaunchedEffect
        launch {
            badgeAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 160, easing = CompareEmphasizedDecelerate)
            )
        }
        launch {
            dockPopScale.animateTo(
                targetValue = 1f,
                animationSpec = ExpressiveMotion.SpatialFast
            )
        }
    }

    val dockShape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp)
    val dockWidth = 62.dp
    val dockHeight = 128.dp
    val backP = predictiveBackProgress.coerceIn(0f, 1f)

    Surface(
        shape = dockShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 14.dp,
        tonalElevation = 4.dp,
        border = BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f * badgeAlpha.value)),
        modifier = modifier
            .width(dockWidth)
            .height(dockHeight)
            .graphicsLayer {
                val backScale = lerpFloat(1f, 1.18f, backP) * pressScale * dockPopScale.value
                val backTx = 36.dp.toPx() * backP
                translationX = backTx
                scaleX = backScale
                scaleY = backScale
            }
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val r = coords.boundsInRoot()
                    onAnchorBoundsChanged(r.translate(-rootOffset.x, -rootOffset.y))
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCancelToFullscreen()
            }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!isInspection && otgLoader != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(OtgThumbRequest(anchorPhoto, OtgImageQuality.GRID_THUMB))
                        .crossfade(false)
                        .build(),
                    imageLoader = otgLoader,
                    contentDescription = stringResource(R.string.compare_anchor_cd, anchorPhoto.name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                PreviewSamplePhotoArt(
                    photo = anchorPhoto,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = badgeAlpha.value }
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.42f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.52f)
                            )
                        )
                    )
            )

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(20.dp)
                    .graphicsLayer { alpha = badgeAlpha.value }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "A",
                        style = CenteredNoPaddingTextStyle.copy(
                            fontSize = 11.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .graphicsLayer { alpha = badgeAlpha.value }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.compare_cancel_cd),
                        tint = Color.White,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = stringResource(R.string.common_cancel),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/**
 * Dedicated darkroom dual-photo comparison screen (v2.4.1 redesigned UI):
 * - Center-flush dual photos touching a 1dp center hairline (zero black gap, zero blue focus border)
 * - Frameless Sony camera-back 2-row telemetry strips hugging Photo A top & Photo B bottom
 *   with dead-centered A/B badges, enlarged 5-star ratings, optional Pick/Reject icons, and diff-highlighted EXIF
 * - Top bar (Layout 3): Back + title + candidate position pill ("B x/N") + original-style HD badge
 * - Single-row bottom dock (Layout 2):
 *   - Left capsule (3 identical 36dp circular buttons): 1:1/1× zoom, Sync Lock (silent toggle), Focus-Point Dual Zoom
 *   - Right capsule (3 identical 36dp circular buttons): Prev B (slide animation), Swap A↔B (vertical glide animation), Next B (slide animation)
 */
@Composable
internal fun ComparePhotoOverlay(
    topPhoto: SdPhoto,
    bottomPhoto: SdPhoto,
    comparePoolSize: Int,
    bottomPoolIndex: Int,
    isBurstScoped: Boolean,
    rootSize: IntSize,
    topStartRect: Rect?,
    bottomStartRect: Rect?,
    initialTopAspect: Float?,
    initialBottomAspect: Float?,
    onUpdatePhotoAspect: (String, Float) -> Unit,
    onDarkBackdropChanged: (Boolean) -> Unit,
    autoLoadOriginal: Boolean,
    enableRatingTools: Boolean,
    showCompareFlagActions: Boolean,
    focusPointDisplayMode: FocusPointDisplayMode,
    onSetRating: (SdPhoto, Int) -> Unit,
    onToggleFlag: (SdPhoto, PhotoFlag) -> Unit,
    onSwapPhotos: () -> Unit,
    onStepBottomPhoto: (Int) -> Unit,
    onShowMessage: (String) -> Unit,
    onPrepareExit: (String) -> Unit = {},
    onCancelPrepareExit: () -> Unit = {},
    onExitToPhoto: (String) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isInspection = LocalInspectionMode.current
    val scope = rememberCoroutineScope()
    val otgLoader = remember(context, isInspection) {
        if (isInspection) null else OtgThumbnailLoader.getImageLoader(context)
    }

    val resolvedAspectMap = remember {
        mutableStateMapOf<String, Float>().apply {
            if (initialTopAspect != null && initialTopAspect > 0.1f) put(topPhoto.key, initialTopAspect)
            if (initialBottomAspect != null && initialBottomAspect > 0.1f) put(bottomPhoto.key, initialBottomAspect)
        }
    }
    var fallbackTopAspect by remember {
        mutableFloatStateOf((initialTopAspect ?: (3f / 2f)).coerceAtLeast(0.2f))
    }
    var fallbackBottomAspect by remember {
        mutableFloatStateOf((initialBottomAspect ?: initialTopAspect ?: (3f / 2f)).coerceAtLeast(0.2f))
    }
    // Derive active aspect synchronously during composition so swap Frame-0 already uses exact post-swap heights.
    val topAspect = (resolvedAspectMap[topPhoto.key]
        ?: initialTopAspect?.takeIf { it > 0.1f }
        ?: fallbackTopAspect).coerceAtLeast(0.2f)
    val bottomAspect = (resolvedAspectMap[bottomPhoto.key]
        ?: initialBottomAspect?.takeIf { it > 0.1f }
        ?: fallbackBottomAspect).coerceAtLeast(0.2f)
    LaunchedEffect(topPhoto.key, initialTopAspect) {
        val known = initialTopAspect?.takeIf { it > 0.1f } ?: resolvedAspectMap[topPhoto.key]
        if (known != null) {
            resolvedAspectMap[topPhoto.key] = known
            fallbackTopAspect = known
        }
    }
    LaunchedEffect(bottomPhoto.key, initialBottomAspect) {
        // Hold previous bottomAspect for uncached photos until Coil resolves true aspect -> zero 90°<->0° flicker!
        val known = initialBottomAspect?.takeIf { it > 0.1f } ?: resolvedAspectMap[bottomPhoto.key]
        if (known != null) {
            resolvedAspectMap[bottomPhoto.key] = known
            fallbackBottomAspect = known
        }
    }

    // Synchronized zoom/pan controller state (resets both panes cleanly to 1x when either compared photo changes)
    var syncState by remember { mutableStateOf(CompareSyncState()) }
    var topExternalVersion by remember { mutableIntStateOf(0) }
    var bottomExternalVersion by remember { mutableIntStateOf(0) }
    var animateExternalSync by remember { mutableStateOf(false) }
    var isFocusZoomActive by remember { mutableStateOf(false) }
    var prevComparedPair by remember { mutableStateOf(topPhoto.key to bottomPhoto.key) }
    LaunchedEffect(topPhoto.key, bottomPhoto.key) {
        val currentPair = topPhoto.key to bottomPhoto.key
        if (currentPair != prevComparedPair) {
            prevComparedPair = currentPair
            animateExternalSync = false
            isFocusZoomActive = false
            syncState = CompareSyncState(isLocked = syncState.isLocked)
            topExternalVersion += 1
            bottomExternalVersion += 1
        }
    }

    // Ping-Pong 2-slot buffer for Photo B: keeps old frame visible until new frame's first pixel is ready
    // (zero pure-black flash, zero old-photo re-flash, inactive/outgoing slot always keeps wantOriginal = false).
    var bottomSlot0 by remember { mutableStateOf<SdPhoto?>(bottomPhoto) }
    var bottomSlot1 by remember { mutableStateOf<SdPhoto?>(null) }
    var activeBottomSlot by remember { mutableIntStateOf(0) }
    val slotReadyKey = remember { mutableStateMapOf<Int, String>() }
    val bottomStepAnim = remember { Animatable(1f) }
    var isBottomCrossfading by remember { mutableStateOf(false) }

    var swapIconFlipCount by remember { mutableIntStateOf(0) }
    var isSwapping by remember { mutableStateOf(false) }
    var swapTargetPair by remember { mutableStateOf<Pair<String, String>?>(null) }
    var swapAnimStarted by remember { mutableStateOf(false) }
    val swapAnim = remember { Animatable(0f) }

    LaunchedEffect(bottomPhoto) {
        if (bottomSlot0?.key == bottomPhoto.key) bottomSlot0 = bottomPhoto
        if (bottomSlot1?.key == bottomPhoto.key) bottomSlot1 = bottomPhoto
    }

    LaunchedEffect(topPhoto.key, bottomPhoto.key, swapTargetPair) {
        val target = swapTargetPair
        if (target != null && (topPhoto.key to bottomPhoto.key) == target) {
            swapAnim.snapTo(1f)
            swapAnimStarted = true
            swapAnim.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.78f,
                    stiffness = 420f
                )
            )
            swapTargetPair = null
            swapAnimStarted = false
            isSwapping = false
        }
    }

    LaunchedEffect(bottomPhoto.key) {
        val currentVisiblePhoto = if (activeBottomSlot == 0) bottomSlot0 else bottomSlot1
        if (currentVisiblePhoto?.key == bottomPhoto.key) {
            isBottomCrossfading = false
            bottomStepAnim.snapTo(1f)
            if (activeBottomSlot == 0) bottomSlot1 = null else bottomSlot0 = null
            return@LaunchedEffect
        }
        if (isSwapping || swapTargetPair?.second == bottomPhoto.key) {
            // A/B Swap path: swap directly into active slot so FLIP animates cleanly with zero crossfade
            if (activeBottomSlot == 0) {
                bottomSlot0 = bottomPhoto
                bottomSlot1 = null
            } else {
                bottomSlot1 = bottomPhoto
                bottomSlot0 = null
            }
            isBottomCrossfading = false
            bottomStepAnim.snapTo(1f)
            return@LaunchedEffect
        }
        val stagingSlot = 1 - activeBottomSlot
        isBottomCrossfading = false
        bottomStepAnim.snapTo(0f)
        slotReadyKey.remove(stagingSlot)
        if (stagingSlot == 0) {
            bottomSlot0 = bottomPhoto
        } else {
            bottomSlot1 = bottomPhoto
        }
        withTimeoutOrNull(1200L) {
            snapshotFlow { slotReadyKey[stagingSlot] == bottomPhoto.key }.first { it }
        }
        isBottomCrossfading = true
        bottomStepAnim.snapTo(0f)
        bottomStepAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 90, easing = LinearOutSlowInEasing)
        )
        activeBottomSlot = stagingSlot
        isBottomCrossfading = false
        bottomStepAnim.snapTo(1f)
        if (stagingSlot == 0) {
            bottomSlot1 = null
        } else {
            bottomSlot0 = null
        }
    }

    val currentVisibleBottomPhoto = if (activeBottomSlot == 0) bottomSlot0 else bottomSlot1
    val bottomPaneAspect = if (
        !isBottomCrossfading &&
        currentVisibleBottomPhoto != null &&
        currentVisibleBottomPhoto.key != bottomPhoto.key &&
        !isSwapping &&
        swapTargetPair == null
    ) {
        (resolvedAspectMap[currentVisibleBottomPhoto.key] ?: bottomAspect).coerceAtLeast(0.2f)
    } else {
        bottomAspect
    }
    val rotateBoth90 = CompareSyncMath.shouldAutoRotatePortraitPair(topAspect, bottomPaneAspect)

    // Per-photo original loading & metadata states (strictly routed through OtgThumbnailLoader single-concurrency queue)
    val originalRequested = remember { mutableStateMapOf<String, Boolean>() }
    val originalLoaded = remember { mutableStateMapOf<String, Boolean>() }
    val originalProgress = remember { mutableStateMapOf<String, Int>() }
    val originalFailed = remember { mutableStateMapOf<String, String>() }
    val originalRetryToken = remember { mutableStateMapOf<String, Int>() }
    val photoMetadataMap = remember { mutableStateMapOf<String, PhotoMetadata?>() }

    var chromeRevealToken by remember { mutableIntStateOf(0) }

    // Exact measured stage pane bounds so dual-photo fly-in lands at 0.00px error (zero vertical jump on handoff)
    var overlayRootOffset by remember { mutableStateOf(Offset.Zero) }
    var measuredTopPaneRect by remember { mutableStateOf<Rect?>(null) }
    var measuredBottomPaneRect by remember { mutableStateOf<Rect?>(null) }

    // Fly-in entrance + Predictive Back exit animation: wait 1 frame for BoxWithConstraints layout, then animate cleanly
    val enterProgress = remember { Animatable(if (isInspection) 1f else 0f) }
    var isExiting by remember { mutableStateOf(false) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var predictiveBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var predictiveReboundJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(Unit) {
        if (isInspection) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        enterProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 320, easing = CompareEmphasizedDecelerate)
        )
    }

    // Sequentially load 128KB header metadata for EXIF comparison + focus points (zero extra OTG seeks)
    LaunchedEffect(topPhoto.key, bottomPhoto.key, isInspection) {
        if (isInspection) return@LaunchedEffect
        for (p in listOf(topPhoto, bottomPhoto)) {
            if (!photoMetadataMap.containsKey(p.key)) {
                val cached = OtgThumbnailLoader.getCachedMetadata(p)
                if (cached != null) {
                    photoMetadataMap[p.key] = cached
                } else {
                    photoMetadataMap[p.key] = OtgThumbnailLoader.loadPhotoMetadata(context, p)
                }
            }
        }
    }

    // Staggered auto-load original so both panes share the single-concurrency OTG queue cleanly
    LaunchedEffect(topPhoto.key, bottomPhoto.key, autoLoadOriginal, isInspection) {
        if (isInspection || !autoLoadOriginal) return@LaunchedEffect
        delay(200L)
        if (originalRequested[topPhoto.key] != true) {
            originalRequested[topPhoto.key] = true
        }
        delay(160L)
        if (originalRequested[bottomPhoto.key] != true) {
            originalRequested[bottomPhoto.key] = true
        }
    }

    fun triggerExit(fromPredictive: Boolean = false) {
        if (isExiting) return
        isExiting = true
        predictiveReboundJob?.cancel()
        onPrepareExit(topPhoto.key)
        scope.launch {
            enterProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = if (fromPredictive) 190 else 220,
                    easing = CompareEmphasizedAccelerate
                )
            )
            onExitToPhoto(topPhoto.key)
        }
    }

    PredictiveBackHandler(enabled = true) { progressFlow ->
        predictiveReboundJob?.cancel()
        var prepared = false
        try {
            progressFlow.collect { backEvent ->
                if (!isExiting) {
                    if (!prepared) {
                        prepared = true
                        onPrepareExit(topPhoto.key)
                    }
                    predictiveBackEdge = backEvent.swipeEdge
                    predictiveBackProgress = backEvent.progress.coerceIn(0f, 1f)
                }
            }
            if (!isExiting) {
                triggerExit(fromPredictive = true)
            }
        } catch (_: CancellationException) {
            if (!isExiting) {
                val startP = predictiveBackProgress
                predictiveReboundJob = scope.launch {
                    val rebound = Animatable(startP)
                    rebound.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    ) {
                        predictiveBackProgress = value
                    }
                    onCancelPrepareExit()
                }
            }
        }
    }

    val t = enterProgress.value.coerceIn(0f, 1f)
    val isFlyInFlight = !isExiting && t < 0.998f
    val predP = predictiveBackProgress.coerceIn(0f, 1f)
    val effectiveBgAlpha = (t * (1f - predP * 0.78f)).coerceIn(0f, 1f)
    // Chrome stays permanently laid out (zero tap-to-hide jitter) and glides smoothly during enter/exit
    val chromeAlpha = if (isExiting) {
        t
    } else {
        (((t - 0.52f) / 0.48f).coerceIn(0f, 1f) * (1f - predP * 1.35f)).coerceIn(0f, 1f)
    }

    val isDarkBackdrop = effectiveBgAlpha > 0.45f
    LaunchedEffect(isDarkBackdrop) {
        onDarkBackdropChanged(isDarkBackdrop)
    }

    val exitScale = if (isExiting) {
        lerpFloat(0.90f, 1f - predP * 0.12f, t)
    } else {
        1f - predP * 0.12f
    }
    val exitTx = (if (predictiveBackEdge == BackEventCompat.EDGE_LEFT) 1f else -1f) *
        rootSize.width * 0.06f * predP
    val exitTy = if (isExiting && predP < 0.02f) rootSize.height * 0.04f * (1f - t) else 0f
    val exitCornerDp = if (isExiting) lerpDp(24.dp, (predP * 24f).dp, t) else (predP * 24f).dp

    val topEffectiveAspect = if (rotateBoth90) (1f / topAspect) else topAspect
    val bottomEffectiveAspect = if (rotateBoth90) (1f / bottomPaneAspect) else bottomPaneAspect

    // Resolve cached metadata synchronously in composition so filename/EXIF update on the same frame
    val topMeta = photoMetadataMap[topPhoto.key]
        ?: if (!isInspection) OtgThumbnailLoader.getCachedMetadata(topPhoto) else null
    val bottomMeta = photoMetadataMap[bottomPhoto.key]
        ?: if (!isInspection) OtgThumbnailLoader.getCachedMetadata(bottomPhoto) else null
    val isTopMetaLoaded = isInspection || photoMetadataMap.containsKey(topPhoto.key) || topMeta != null
    val isBottomMetaLoaded = isInspection || photoMetadataMap.containsKey(bottomPhoto.key) || bottomMeta != null

    val topExif = remember(topMeta) {
        extractCompareExifFields(topMeta)
    }
    val bottomExif = remember(bottomMeta) {
        extractCompareExifFields(bottomMeta)
    }

    val maxCurrentScale = max(syncState.top.scale, syncState.bottom.scale)
    val isZoomed = maxCurrentScale > 1.05f
    val hasAnyFocusPoint = topMeta?.focusPoint != null || bottomMeta?.focusPoint != null

    // Combined HD status for top-right original-style HD badge (offload disk verification to IO)
    val topPreCached by produceState(initialValue = isInspection, key1 = topPhoto.key, key2 = isInspection) {
        if (isInspection) {
            value = true
        } else {
            value = withContext(Dispatchers.IO) {
                OtgThumbnailLoader.getVerifiedOriginalCacheFile(context, topPhoto) != null
            }
        }
    }
    val bottomPreCached by produceState(initialValue = isInspection, key1 = bottomPhoto.key, key2 = isInspection) {
        if (isInspection) {
            value = true
        } else {
            value = withContext(Dispatchers.IO) {
                OtgThumbnailLoader.getVerifiedOriginalCacheFile(context, bottomPhoto) != null
            }
        }
    }
    val bothReady = (originalLoaded[topPhoto.key] == true || topPreCached) &&
        (originalLoaded[bottomPhoto.key] == true || bottomPreCached)
    val anyRequested = originalRequested[topPhoto.key] == true || originalRequested[bottomPhoto.key] == true
    val combinedProgress = (
        (if (originalLoaded[topPhoto.key] == true || topPreCached) 100 else (originalProgress[topPhoto.key] ?: 0)) +
            (if (originalLoaded[bottomPhoto.key] == true || bottomPreCached) 100 else (originalProgress[bottomPhoto.key] ?: 0))
        ) / 2
    val combinedError = originalFailed[topPhoto.key] ?: originalFailed[bottomPhoto.key]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    overlayRootOffset = coords.positionInRoot()
                }
            }
            .background(Color.Black.copy(alpha = effectiveBgAlpha))
    ) {
        // Main darkroom comparison layout (Top Bar + Center-Flush Stage + Single-Row Split Bottom Dock)
        // Always laid out from frame 0 so pane coordinates are exact; only the photo panes stay alpha=0 during fly-in
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = if (isExiting) t else 1f
                    scaleX = exitScale
                    scaleY = exitScale
                    translationX = exitTx
                    translationY = exitTy
                    if (exitCornerDp > 0.5.dp) {
                        shape = RoundedCornerShape(exitCornerDp)
                        clip = true
                    }
                }
        ) {
            // Top Bar (Layout 3): Back + "双图对比" + Candidate Position Pill + Original-style HD badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .graphicsLayer {
                        alpha = chromeAlpha
                        translationY = -12.dp.toPx() * (1f - chromeAlpha)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                    val cardPickColors = LocalCardPickColors.current
                    Surface(
                        shape = CircleShape,
                        color = cardPickColors.darkroomCapsuleBg,
                        border = BorderStroke(1.dp, cardPickColors.darkroomCapsuleBorder),
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = { triggerExit() })
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.compare_exit_cd),
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (isBurstScoped) stringResource(R.string.compare_title_burst) else stringResource(R.string.compare_title_dual),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        if (comparePoolSize > 1 && bottomPoolIndex >= 0) {
                            val pillLabel = if (isBurstScoped) {
                                "${bottomPoolIndex + 1}/$comparePoolSize · ${stripExtension(bottomPhoto.name)}"
                            } else {
                                "B ${bottomPoolIndex + 1}/$comparePoolSize · ${stripExtension(bottomPhoto.name)}"
                            }
                            Surface(
                                shape = CircleShape,
                                color = cardPickColors.darkroomAccentContainer
                            ) {
                                Text(
                                    text = pillLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = cardPickColors.darkroomAccent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (isZoomed) {
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.1f×", maxCurrentScale),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    OriginalStatusMorphBadge(
                        isRequested = anyRequested,
                        isReady = bothReady,
                        isPreCached = topPreCached && bottomPreCached,
                        progressPct = combinedProgress,
                        error = combinedError,
                        onRequestOriginal = {
                            listOf(topPhoto, bottomPhoto).forEach { p ->
                                originalFailed.remove(p.key)
                                originalProgress.remove(p.key)
                                originalRequested[p.key] = true
                            }
                        },
                        onRetry = {
                            listOf(topPhoto, bottomPhoto).forEach { p ->
                                originalFailed.remove(p.key)
                                originalProgress.remove(p.key)
                                originalRequested[p.key] = true
                                originalRetryToken[p.key] = (originalRetryToken[p.key] ?: 0) + 1
                            }
                        }
                    )
            }

            // Center-Flush Dual-Photo Stage (maximizes photo area & eliminates center black gap)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                val stageWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val stageHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
                val stripReservePx = with(density) { 48.dp.toPx() }
                val dividerPx = with(density) { 1.dp.toPx() }
                val maxPaneHeightPx = ((stageHeightPx - stripReservePx * 2f - dividerPx) / 2f)
                    .coerceAtLeast(1f)

                val topPaneHeightPx = CompareSyncMath.computeCenterFlushPaneHeightPx(
                    containerWidthPx = stageWidthPx,
                    maxPaneHeightPx = maxPaneHeightPx,
                    effectiveAspect = topEffectiveAspect
                )
                val bottomPaneHeightPx = CompareSyncMath.computeCenterFlushPaneHeightPx(
                    containerWidthPx = stageWidthPx,
                    maxPaneHeightPx = maxPaneHeightPx,
                    effectiveAspect = bottomEffectiveAspect
                )

                val topPaneHeightDp = with(density) { topPaneHeightPx.toDp() }
                val bottomPaneHeightDp = with(density) { bottomPaneHeightPx.toDp() }

                // FLIP Frame-0 synchronous lock: hold swapP at 1f on the first composition after swap until Animatable takes over.
                val isPendingFlipFrame0 = swapTargetPair != null &&
                    (topPhoto.key to bottomPhoto.key) == swapTargetPair &&
                    !swapAnimStarted
                val swapP = if (isPendingFlipFrame0) 1f else swapAnim.value
                val swapPClamped = swapP.coerceIn(0f, 1f)
                // Exact FLIP travel distance for midline-pinned dual halves:
                // New top of height topPaneHeightPx came from below midline (+topPaneHeightPx + dividerPx).
                // New bottom of height bottomPaneHeightPx came from above midline (-bottomPaneHeightPx - dividerPx).
                val topSwapTravelPx = topPaneHeightPx + dividerPx
                val bottomSwapTravelPx = bottomPaneHeightPx + dividerPx
                val swapDepthArc = sin(swapPClamped * PI).toFloat()

                val stepP = bottomStepAnim.value.coerceIn(0f, 1f)

                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Upper Half: pinned to exact vertical midline (Photo A & Strip A NEVER jump when Photo B changes aspect)
                    Box(
                        contentAlignment = Alignment.BottomCenter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .zIndex(if (abs(swapP) > 0.005f) 2f else 0f)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // Upper Frameless Scheme B Telemetry Strip (permanently mounted, glides with chromeAlpha)
                            CompareFramelessTelemetryStrip(
                                slotLabel = "A",
                                isPrimarySlot = true,
                                photo = topPhoto,
                                exif = topExif,
                                peerExif = bottomExif,
                                isMetadataLoaded = isTopMetaLoaded,
                                enableRatingTools = enableRatingTools,
                                showFlagActions = showCompareFlagActions,
                                onSetRating = { stars -> onSetRating(topPhoto, stars) },
                                onToggleFlag = { flag -> onToggleFlag(topPhoto, flag) },
                                modifier = Modifier
                                    .padding(start = 12.dp, end = 12.dp, bottom = 7.dp)
                                    .graphicsLayer { alpha = chromeAlpha }
                            )

                            // TOP PANE (Photo A — flush above center hairline, FLIP vertical slide on swap without recreating pane)
                            ComparePhotoPane(
                                photo = topPhoto,
                                otgLoader = otgLoader,
                                wantOriginal = originalRequested[topPhoto.key] == true,
                                forceRotate90 = rotateBoth90,
                                initialAspectRatio = topAspect,
                                retryToken = originalRetryToken[topPhoto.key] ?: 0,
                                externalSyncTransform = syncState.top,
                                syncTransformVersion = topExternalVersion,
                                animateExternalSync = animateExternalSync,
                                photoMetadata = topMeta,
                                focusPointDisplayMode = focusPointDisplayMode,
                                chromeRevealToken = chromeRevealToken,
                                suppressFocusOverlay = isFlyInFlight || isExiting || abs(swapP) > 0.02f,
                                onRequestOriginal = {
                                    originalFailed.remove(topPhoto.key)
                                    originalRequested[topPhoto.key] = true
                                },
                                onOriginalProgress = { pct -> originalProgress[topPhoto.key] = pct },
                                onOriginalReady = {
                                    originalFailed.remove(topPhoto.key)
                                    originalLoaded[topPhoto.key] = true
                                },
                                onOriginalFailed = { reason ->
                                    originalFailed[topPhoto.key] = reason
                                    originalProgress.remove(topPhoto.key)
                                    onShowMessage(AppStrings.get(R.string.compare_a_load_failed, "图 A 原图载入失败：$reason", reason))
                                },
                                onLocalTransformChanged = { norm ->
                                    animateExternalSync = false
                                    isFocusZoomActive = false
                                    val next = CompareSyncMath.applyPaneTransform(syncState, ComparePane.TOP, norm)
                                    val shouldPushPeer = syncState.isLocked
                                    syncState = next
                                    if (shouldPushPeer) {
                                        bottomExternalVersion += 1
                                    }
                                },
                                onAspectRatioResolved = { ratio ->
                                    resolvedAspectMap[topPhoto.key] = ratio
                                    fallbackTopAspect = ratio
                                    if (abs(ratio - topAspect) > 0.01f) {
                                        onUpdatePhotoAspect(topPhoto.key, ratio)
                                    }
                                },
                                onSingleTap = {
                                    chromeRevealToken += 1
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(topPaneHeightDp)
                                    .onGloballyPositioned { coords ->
                                        if (coords.isAttached && abs(swapP) < 0.001f) {
                                            val r = coords.boundsInRoot().translate(-overlayRootOffset.x, -overlayRootOffset.y)
                                            if (r.width > 1f && r.height > 1f) {
                                                measuredTopPaneRect = r
                                            }
                                        }
                                    }
                                    .zIndex(if (abs(swapP) > 0.005f) 2f else 0f)
                                    .graphicsLayer {
                                        alpha = if (isFlyInFlight) 0f else 1f
                                        if (abs(swapP) > 0.001f) {
                                            translationY = topSwapTravelPx * swapP
                                            val s = 1f - 0.055f * swapDepthArc
                                            scaleX = s
                                            scaleY = s
                                            shadowElevation = 24f * swapDepthArc
                                            shape = RoundedCornerShape((14f * swapDepthArc).dp)
                                            clip = true
                                        }
                                    }
                            )
                        }
                    }

                    // 1dp Center Hairline (always pinned at exact vertical midpoint between A and B)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .graphicsLayer { alpha = if (isFlyInFlight) 0f else 1f }
                            .background(Color.White.copy(alpha = 0.24f * (1f - swapDepthArc * 0.85f)))
                    )

                    // Lower Half: anchored to exact vertical midline, grows downward for Photo B & Strip B
                    Box(
                        contentAlignment = Alignment.TopCenter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .zIndex(if (abs(swapP) > 0.005f) 1f else 0f)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            // BOTTOM PANE (Photo B — persistent Ping-Pong 2-slot buffer: zero black flash, zero old-photo re-flash)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(bottomPaneHeightDp)
                                    .onGloballyPositioned { coords ->
                                        if (coords.isAttached && abs(swapP) < 0.001f) {
                                            val r = coords.boundsInRoot().translate(-overlayRootOffset.x, -overlayRootOffset.y)
                                            if (r.width > 1f && r.height > 1f) {
                                                measuredBottomPaneRect = r
                                            }
                                        }
                                    }
                                    .graphicsLayer {
                                        alpha = if (isFlyInFlight) 0f else (1f - 0.14f * swapDepthArc)
                                        if (abs(swapP) > 0.001f) {
                                            translationY = -bottomSwapTravelPx * swapP
                                            val s = 1f - 0.09f * swapDepthArc
                                            scaleX = s
                                            scaleY = s
                                            shape = RoundedCornerShape((14f * swapDepthArc).dp)
                                            clip = true
                                        }
                                    }
                            ) {
                                listOf(0 to bottomSlot0, 1 to bottomSlot1).forEach { (slotIdx, slotPhoto) ->
                                    if (slotPhoto != null) {
                                        key("bottom_slot_$slotIdx") {
                                            val isTarget = slotPhoto.key == bottomPhoto.key
                                            val isOutgoing = slotIdx == activeBottomSlot && !isTarget
                                            val isIncoming = slotIdx != activeBottomSlot
                                            val slotMeta = photoMetadataMap[slotPhoto.key]
                                                ?: if (!isInspection) OtgThumbnailLoader.getCachedMetadata(slotPhoto) else null
                                            ComparePhotoPane(
                                                photo = slotPhoto,
                                                otgLoader = otgLoader,
                                                // P1-3: outgoing/inactive Photo B slot must NEVER decode a fresh 24MB original
                                                wantOriginal = isTarget && originalRequested[slotPhoto.key] == true,
                                                forceRotate90 = rotateBoth90,
                                                initialAspectRatio = resolvedAspectMap[slotPhoto.key] ?: bottomPaneAspect,
                                                retryToken = originalRetryToken[slotPhoto.key] ?: 0,
                                                externalSyncTransform = if (isTarget) syncState.bottom else NormalizedTransform(),
                                                syncTransformVersion = if (isTarget) bottomExternalVersion else 0,
                                                animateExternalSync = isTarget && animateExternalSync,
                                                photoMetadata = slotMeta,
                                                focusPointDisplayMode = focusPointDisplayMode,
                                                chromeRevealToken = chromeRevealToken,
                                                suppressFocusOverlay = isFlyInFlight || isExiting || abs(swapP) > 0.02f || !isTarget || isBottomCrossfading,
                                                onRequestOriginal = {
                                                    if (isTarget) {
                                                        originalFailed.remove(slotPhoto.key)
                                                        originalRequested[slotPhoto.key] = true
                                                    }
                                                },
                                                onOriginalProgress = { pct ->
                                                    if (isTarget) originalProgress[slotPhoto.key] = pct
                                                },
                                                onOriginalReady = {
                                                    originalFailed.remove(slotPhoto.key)
                                                    originalLoaded[slotPhoto.key] = true
                                                },
                                                onOriginalFailed = { reason ->
                                                    if (isTarget) {
                                                        originalFailed[slotPhoto.key] = reason
                                                        originalProgress.remove(slotPhoto.key)
                                                        onShowMessage(AppStrings.get(R.string.compare_b_load_failed, "图 B 原图载入失败：$reason", reason))
                                                    }
                                                },
                                                onLocalTransformChanged = { norm ->
                                                    if (isTarget) {
                                                        animateExternalSync = false
                                                        isFocusZoomActive = false
                                                        val next = CompareSyncMath.applyPaneTransform(syncState, ComparePane.BOTTOM, norm)
                                                        val shouldPushPeer = syncState.isLocked
                                                        syncState = next
                                                        if (shouldPushPeer) {
                                                            topExternalVersion += 1
                                                        }
                                                    }
                                                },
                                                onAspectRatioResolved = { ratio ->
                                                    resolvedAspectMap[slotPhoto.key] = ratio
                                                    if (isTarget) {
                                                        fallbackBottomAspect = ratio
                                                        if (abs(ratio - bottomAspect) > 0.01f) {
                                                            onUpdatePhotoAspect(slotPhoto.key, ratio)
                                                        }
                                                    }
                                                },
                                                onFirstFrameReady = {
                                                    slotReadyKey[slotIdx] = slotPhoto.key
                                                },
                                                onSingleTap = {
                                                    chromeRevealToken += 1
                                                },
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .zIndex(if (isIncoming) 1f else 0f)
                                                    .graphicsLayer {
                                                        alpha = when {
                                                            isIncoming -> if (isBottomCrossfading) stepP else 0f
                                                            isOutgoing && isBottomCrossfading -> (1f - stepP * stepP).coerceIn(0f, 1f)
                                                            else -> 1f
                                                        }
                                                    }
                                            )
                                        }
                                    }
                                }
                            }

                            // Lower Frameless Scheme B Telemetry Strip (permanently mounted, glides with chromeAlpha)
                            CompareFramelessTelemetryStrip(
                                slotLabel = "B",
                                isPrimarySlot = false,
                                photo = bottomPhoto,
                                exif = bottomExif,
                                peerExif = topExif,
                                isMetadataLoaded = isBottomMetaLoaded,
                                enableRatingTools = enableRatingTools,
                                showFlagActions = showCompareFlagActions,
                                onSetRating = { stars -> onSetRating(bottomPhoto, stars) },
                                onToggleFlag = { flag -> onToggleFlag(bottomPhoto, flag) },
                                modifier = Modifier
                                    .padding(start = 12.dp, end = 12.dp, top = 7.dp)
                                    .graphicsLayer { alpha = chromeAlpha }
                            )
                        }
                    }
                }
            }

            // Single-Row Split Twin Bottom Dock (Layout 2): permanently mounted, glides smoothly with chromeAlpha
            CompareSplitBottomDock(
                isZoomed = isZoomed,
                isLocked = syncState.isLocked,
                isFocusZoomActive = isFocusZoomActive,
                hasAnyFocusPoint = hasAnyFocusPoint,
                swapIconFlipCount = swapIconFlipCount,
                canStepCandidate = comparePoolSize > 2,
                onToggleOneToOne = {
                    animateExternalSync = true
                    isFocusZoomActive = false
                    syncState = CompareSyncMath.toggleOneToOneZoom(syncState)
                    topExternalVersion += 1
                    bottomExternalVersion += 1
                    if (syncState.top.scale > 1.05f) {
                        listOf(topPhoto, bottomPhoto).forEach { p ->
                            if (originalRequested[p.key] != true) {
                                originalRequested[p.key] = true
                            }
                        }
                    }
                },
                onToggleLock = {
                    // Silent tactile lock/unlock toggle (no toast clutter)
                    syncState = CompareSyncMath.toggleLock(syncState)
                },
                onToggleFocusPointZoom = {
                    animateExternalSync = true
                    if (isFocusZoomActive) {
                        isFocusZoomActive = false
                        syncState = CompareSyncState(isLocked = syncState.isLocked)
                    } else {
                        val topFp = topMeta?.focusPoint
                        val bottomFp = bottomMeta?.focusPoint
                        isFocusZoomActive = true
                        syncState = CompareSyncMath.zoomToFocusPoints(
                            state = syncState,
                            topFocusNormX = topFp?.normX,
                            topFocusNormY = topFp?.normY,
                            bottomFocusNormX = bottomFp?.normX,
                            bottomFocusNormY = bottomFp?.normY,
                            rotate90 = rotateBoth90
                        )
                        listOf(topPhoto, bottomPhoto).forEach { p ->
                            if (originalRequested[p.key] != true) {
                                originalRequested[p.key] = true
                            }
                        }
                    }
                    topExternalVersion += 1
                    bottomExternalVersion += 1
                },
                onPrevBottom = {
                    if (isSwapping) return@CompareSplitBottomDock
                    onStepBottomPhoto(-1)
                },
                onSwap = {
                    if (isSwapping) return@CompareSplitBottomDock
                    val nextBottom = topPhoto
                    isSwapping = true
                    swapTargetPair = bottomPhoto.key to topPhoto.key
                    swapAnimStarted = false
                    isBottomCrossfading = false
                    if (activeBottomSlot == 0) {
                        bottomSlot0 = nextBottom
                        bottomSlot1 = null
                    } else {
                        bottomSlot1 = nextBottom
                        bottomSlot0 = null
                    }
                    slotReadyKey.remove(activeBottomSlot)
                    swapIconFlipCount += 1
                    // Commit data immediately, then FLIP spring 1f -> 0f into place (zero snapback or blank frame)
                    onSwapPhotos()
                },
                onNextBottom = {
                    if (isSwapping) return@CompareSplitBottomDock
                    onStepBottomPhoto(+1)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .graphicsLayer {
                        alpha = chromeAlpha
                        translationY = 12.dp.toPx() * (1f - chromeAlpha)
                    }
            )
        }

        // Dual-photo GPU-smooth fly-in transition layer (lands directly on real measured pane bounds -> 0.00px jump!)
        val topDestPane = measuredTopPaneRect
        val bottomDestPane = measuredBottomPaneRect
        if (isFlyInFlight && otgLoader != null && topDestPane != null && bottomDestPane != null) {
            val flyEntries = listOf(
                Triple(topPhoto, topStartRect, Pair(topDestPane, topAspect)),
                Triple(bottomPhoto, bottomStartRect, Pair(bottomDestPane, bottomAspect))
            )
            flyEntries.forEach { (photo, startRect, slotMeta) ->
                val (destPaneRect, aspect) = slotMeta
                val paneIntSize = IntSize(
                    destPaneRect.width.roundToInt().coerceAtLeast(1),
                    destPaneRect.height.roundToInt().coerceAtLeast(1)
                )
                val unrotFitted = computeCompareFittedRect(paneIntSize, aspect)
                val rotFitted = computeCompareFittedRect(paneIntSize, 1f / aspect)
                val fillScale = if (rotateBoth90 && unrotFitted.height > 1f) {
                    rotFitted.width / unrotFitted.height
                } else {
                    1f
                }
                val destW = unrotFitted.width * fillScale
                val destH = unrotFitted.height * fillScale
                val destCenterX = destPaneRect.center.x
                val destCenterY = destPaneRect.center.y
                val targetRot = if (rotateBoth90) 90f else 0f

                val effectiveStart = startRect ?: Rect(
                    left = destCenterX - destW * 0.42f,
                    top = destCenterY - destH * 0.42f,
                    right = destCenterX + destW * 0.42f,
                    bottom = destCenterY + destH * 0.42f
                )

                val curCenterX = lerpFloat(effectiveStart.center.x, destCenterX, t)
                val curCenterY = lerpFloat(effectiveStart.center.y, destCenterY, t)
                val curW = lerpFloat(effectiveStart.width, destW, t).coerceAtLeast(1f)
                val curH = lerpFloat(effectiveStart.height, destH, t).coerceAtLeast(1f)
                val curRot = lerpFloat(0f, targetRot, t)
                val curCornerDp = lerpDp(12.dp, 0.dp, t).coerceAtLeast(0.dp)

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
                        .size(
                            width = with(density) { curW.toDp() },
                            height = with(density) { curH.toDp() }
                        )
                        .graphicsLayer {
                            rotationZ = curRot
                            shape = RoundedCornerShape(curCornerDp)
                            clip = true
                        }
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(OtgThumbRequest(photo, OtgImageQuality.GRID_THUMB))
                            .crossfade(false)
                            .build(),
                        imageLoader = otgLoader,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(OtgThumbRequest(photo, OtgImageQuality.FULL_PREVIEW))
                            .crossfade(false)
                            .build(),
                        imageLoader = otgLoader,
                        contentDescription = photo.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

/**
 * Frameless Sony camera-back 2-row telemetry strip hugging Photo A top or Photo B bottom.
 * - Row 1: Dead-centered A/B badge + filename on left; enlarged 5-star bar + optional Pick/Reject icons on right.
 * - Row 2: Full exposure telemetry with A/B differences highlighted in Material You accent blue + RAW tag.
 */
@Composable
private fun CompareFramelessTelemetryStrip(
    slotLabel: String,
    isPrimarySlot: Boolean,
    photo: SdPhoto,
    exif: CompareExifFields,
    peerExif: CompareExifFields,
    isMetadataLoaded: Boolean,
    enableRatingTools: Boolean,
    showFlagActions: Boolean,
    onSetRating: (Int) -> Unit,
    onToggleFlag: (PhotoFlag) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        // Row 1: Slot ID + Filename | Enlarged 5-Star Rating + Optional Pick/Reject
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val cardPickColors = LocalCardPickColors.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = if (isPrimarySlot) cardPickColors.darkroomAccent else Color.White.copy(alpha = 0.16f),
                    modifier = Modifier.size(18.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = slotLabel,
                            style = CenteredNoPaddingTextStyle.copy(
                                fontSize = 10.5.sp,
                                lineHeight = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isPrimarySlot) cardPickColors.onDarkroomAccent else Color.White
                            )
                        )
                    }
                }
                Text(
                    text = stripExtension(photo.name),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = cardPickColors.darkroomTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (enableRatingTools) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        for (star in 1..5) {
                            val active = star <= photo.rating
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(23.dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        onSetRating(if (photo.rating == star) 0 else star)
                                    }
                            ) {
                                Icon(
                                    imageVector = if (active) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                    contentDescription = stringResource(R.string.compare_rate_star_cd, star),
                                    tint = if (active) cardPickColors.darkroomStarTint else Color.White.copy(alpha = 0.28f),
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    if (showFlagActions) {
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(14.dp)
                                .background(Color.White.copy(alpha = 0.14f))
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val isPicked = photo.flag == PhotoFlag.PICKED
                            val isRejected = photo.flag == PhotoFlag.REJECTED
                            val pickBg by animateColorAsState(
                                targetValue = if (isPicked) cardPickColors.darkroomPickChipBg else Color.White.copy(alpha = 0.07f),
                                animationSpec = tween(160),
                                label = "comparePickBg"
                            )
                            val pickTint by animateColorAsState(
                                targetValue = if (isPicked) cardPickColors.darkroomPickChipFg else Color.White.copy(alpha = 0.54f),
                                animationSpec = tween(160),
                                label = "comparePickTint"
                            )
                            val rejectBg by animateColorAsState(
                                targetValue = if (isRejected) cardPickColors.darkroomRejectChipBg else Color.White.copy(alpha = 0.07f),
                                animationSpec = tween(160),
                                label = "compareRejectBg"
                            )
                            val rejectTint by animateColorAsState(
                                targetValue = if (isRejected) cardPickColors.darkroomRejectChipFg else Color.White.copy(alpha = 0.54f),
                                animationSpec = tween(160),
                                label = "compareRejectTint"
                            )

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = rejectBg,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onToggleFlag(PhotoFlag.REJECTED) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Block,
                                        contentDescription = stringResource(R.string.preview_flag_reject_cd),
                                        tint = rejectTint,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = pickBg,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onToggleFlag(PhotoFlag.PICKED) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Flag,
                                        contentDescription = stringResource(R.string.preview_flag_pick_cd),
                                        tint = pickTint,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Row 2: Full Exposure Telemetry with A/B Diff Highlighting + RAW Tag
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val parts = listOfNotNull(
                exif.focal?.let { it to (peerExif.focal != null && it != peerExif.focal) },
                exif.aperture?.let { it to (peerExif.aperture != null && it != peerExif.aperture) },
                exif.shutter?.let { it to (peerExif.shutter != null && it != peerExif.shutter) },
                exif.iso?.let { it to (peerExif.iso != null && it != peerExif.iso) },
                exif.ev?.let { it to (peerExif.ev != null && it != peerExif.ev) }
            )
            val cardPickColors = LocalCardPickColors.current
            if (parts.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    parts.forEach { (text, isDiff) ->
                        Text(
                            text = text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.5.sp,
                            fontWeight = if (isDiff) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isDiff) cardPickColors.darkroomAccent else cardPickColors.darkroomTextSecondary,
                            maxLines = 1
                        )
                    }
                }
            } else if (!isMetadataLoaded) {
                Text(
                    text = " ",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    maxLines = 1
                )
            } else {
                Text(
                    text = formatComparePhotoSize(photo.sizeBytes),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = cardPickColors.darkroomTextSecondary,
                    maxLines = 1
                )
            }

            photo.primaryRawExt?.let { rawExt ->
                Text(
                    text = "+$rawExt",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = cardPickColors.darkroomPickChipFg
                )
            }
        }
    }
}

/**
 * Single-row split twin bottom dock (Layout 2):
 * - Left capsule: 3 identical 36dp circular buttons (1:1/1×, Sync Lock, Dual Focus-Point Zoom)
 * - Right capsule: 3 identical 36dp circular buttons (Prev B, Swap A↔B with 180° spring spin, Next B)
 */
@Composable
private fun CompareSplitBottomDock(
    isZoomed: Boolean,
    isLocked: Boolean,
    isFocusZoomActive: Boolean,
    hasAnyFocusPoint: Boolean,
    swapIconFlipCount: Int,
    canStepCandidate: Boolean,
    onToggleOneToOne: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleFocusPointZoom: () -> Unit,
    onPrevBottom: () -> Unit,
    onSwap: () -> Unit,
    onNextBottom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardPickColors = LocalCardPickColors.current
    val zoomBg by animateColorAsState(
        targetValue = if (isZoomed && !isFocusZoomActive) cardPickColors.darkroomAccentContainer else cardPickColors.darkroomIdleChipBg,
        animationSpec = tween(160),
        label = "compareZoomBg"
    )
    val zoomFg by animateColorAsState(
        targetValue = if (isZoomed && !isFocusZoomActive) cardPickColors.darkroomAccent else cardPickColors.darkroomIconNeutral,
        animationSpec = tween(160),
        label = "compareZoomFg"
    )
    val lockBg by animateColorAsState(
        targetValue = if (isLocked) cardPickColors.darkroomAccentContainer else cardPickColors.darkroomUnlockAmberBg,
        animationSpec = tween(160),
        label = "compareLockBg"
    )
    val lockFg by animateColorAsState(
        targetValue = if (isLocked) cardPickColors.darkroomAccent else cardPickColors.darkroomUnlockAmberFg,
        animationSpec = tween(160),
        label = "compareLockFg"
    )
    val focusZoomBg by animateColorAsState(
        targetValue = if (isFocusZoomActive) cardPickColors.darkroomAccentContainer else cardPickColors.darkroomIdleChipBg,
        animationSpec = tween(160),
        label = "compareFocusZoomBg"
    )
    val focusZoomFg by animateColorAsState(
        targetValue = when {
            isFocusZoomActive -> cardPickColors.darkroomAccent
            hasAnyFocusPoint -> cardPickColors.darkroomIconNeutral
            else -> Color.White.copy(alpha = 0.45f)
        },
        animationSpec = tween(160),
        label = "compareFocusZoomFg"
    )
    val swapRotation by animateFloatAsState(
        targetValue = swapIconFlipCount * 180f,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "compareSwapIconSpin"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left Capsule: 3 identical 36dp circular buttons
        Surface(
            shape = CircleShape,
            color = cardPickColors.darkroomCapsuleBg,
            border = BorderStroke(1.dp, cardPickColors.darkroomCapsuleBorder),
            shadowElevation = 6.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = zoomBg,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleOneToOne)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (isZoomed) "1×" else "1:1",
                            style = CenteredNoPaddingTextStyle.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = zoomFg
                            )
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = lockBg,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleLock)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = if (isLocked) stringResource(R.string.compare_lock_cd) else stringResource(R.string.compare_unlock_cd),
                            tint = lockFg,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = focusZoomBg,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleFocusPointZoom)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CenterFocusStrong,
                            contentDescription = if (isFocusZoomActive) stringResource(R.string.compare_reset_zoom_cd) else stringResource(R.string.compare_focus_zoom_cd),
                            tint = focusZoomFg,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        // Right Capsule: 3 identical 36dp circular buttons
        Surface(
            shape = CircleShape,
            color = cardPickColors.darkroomCapsuleBg,
            border = BorderStroke(1.dp, cardPickColors.darkroomCapsuleBorder),
            shadowElevation = 6.dp
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(4.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canStepCandidate, onClick = onPrevBottom)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = stringResource(R.string.compare_prev_cd),
                            tint = if (canStepCandidate) cardPickColors.darkroomTextPrimary else Color.White.copy(alpha = 0.25f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = cardPickColors.darkroomAccentContainer,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSwap)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = stringResource(R.string.compare_swap_cd),
                            tint = cardPickColors.darkroomAccent,
                            modifier = Modifier
                                .size(19.dp)
                                .graphicsLayer { rotationZ = swapRotation }
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canStepCandidate, onClick = onNextBottom)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(R.string.compare_next_cd),
                            tint = if (canStepCandidate) cardPickColors.darkroomTextPrimary else Color.White.copy(alpha = 0.25f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparePhotoPane(
    photo: SdPhoto,
    otgLoader: coil.ImageLoader?,
    wantOriginal: Boolean,
    forceRotate90: Boolean,
    initialAspectRatio: Float,
    retryToken: Int,
    externalSyncTransform: NormalizedTransform,
    syncTransformVersion: Int,
    animateExternalSync: Boolean,
    photoMetadata: PhotoMetadata?,
    focusPointDisplayMode: FocusPointDisplayMode,
    chromeRevealToken: Int,
    suppressFocusOverlay: Boolean,
    onRequestOriginal: () -> Unit,
    onOriginalProgress: (Int) -> Unit,
    onOriginalReady: () -> Unit,
    onOriginalFailed: (String) -> Unit,
    onLocalTransformChanged: (NormalizedTransform) -> Unit,
    onAspectRatioResolved: (Float) -> Unit,
    onFirstFrameReady: (() -> Unit)? = null,
    onSingleTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier) {
        ZoomablePhotoPage(
            photo = photo,
            isActivePage = true,
            otgLoader = otgLoader,
            wantOriginal = wantOriginal,
            rotateLandscapeInPortrait = false,
            initialAspectRatio = initialAspectRatio,
            retryToken = retryToken,
            onRequestOriginal = onRequestOriginal,
            onOriginalProgress = onOriginalProgress,
            onOriginalReady = onOriginalReady,
            onOriginalFailed = onOriginalFailed,
            onZoomInteractionChanged = {},
            onSingleTap = onSingleTap,
            photoMetadata = photoMetadata,
            focusPointDisplayMode = focusPointDisplayMode,
            chromeRevealToken = chromeRevealToken,
            suppressFocusOverlay = suppressFocusOverlay,
            forceRotate90 = forceRotate90,
            externalSyncTransform = externalSyncTransform,
            syncTransformVersion = syncTransformVersion,
            animateExternalSync = animateExternalSync,
            onLocalTransformChanged = onLocalTransformChanged,
            onAspectRatioResolved = onAspectRatioResolved,
            onFirstFrameReady = onFirstFrameReady
        )

        // Gentle non-destructive animated dim cue when the photo is flagged as Rejected
        val rejectedScrimAlpha by animateFloatAsState(
            targetValue = if (photo.flag == PhotoFlag.REJECTED) 0.34f else 0f,
            animationSpec = tween(durationMillis = 160, easing = CompareEmphasizedDecelerate),
            label = "compareRejectedScrimAlpha"
        )
        if (rejectedScrimAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = rejectedScrimAlpha))
            )
        }
    }
}

private fun formatComparePhotoSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
