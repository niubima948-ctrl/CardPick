package com.cardpick.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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

private val CompareAccentBlue = Color(0xFFA8C7FA)
private val CompareAccentBlueBg = Color(0x2EA8C7FA)
private val CompareStarGold = Color(0xFFFFCA28)
private val ComparePickGreen = Color(0xFF6DD58C)
private val ComparePickGreenBg = Color(0x2E6DD58C)
private val CompareRejectRed = Color(0xFFF28B82)
private val CompareRejectRedBg = Color(0x2EF28B82)
private val CompareUnlockAmber = Color(0xFFFDD663)
private val CompareUnlockAmberBg = Color(0x2EFDD663)
private val CompareCapsuleBg = Color(0xEB181B22)
private val CompareCapsuleBorder = Color(0x1AFFFFFF)
private val CompareIdleChipBg = Color(0x14FFFFFF)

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

    // Seamless settle directly at the left-edge fold landing spot (no second off-screen slide-in, critically damped)
    val settleProgress = remember(anchorPhoto.key) { Animatable(if (isInspection) 1f else 0f) }
    LaunchedEffect(anchorPhoto.key) {
        if (isInspection) return@LaunchedEffect
        settleProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium
            )
        )
    }

    val dockShape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
    val dockWidth = 62.dp
    val dockHeight = 128.dp
    val backP = predictiveBackProgress.coerceIn(0f, 1f)

    Surface(
        shape = dockShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 14.dp,
        tonalElevation = 4.dp,
        border = BorderStroke(1.25.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)),
        modifier = modifier
            .width(dockWidth)
            .height(dockHeight)
            .graphicsLayer {
                val p = settleProgress.value
                val settleScale = lerpFloat(0.92f, 1f, p)
                val backScale = lerpFloat(1f, 1.18f, backP)
                val settleTx = -10.dp.toPx() * (1f - p)
                val backTx = 36.dp.toPx() * backP
                translationX = settleTx + backTx
                scaleX = settleScale * backScale
                scaleY = settleScale * backScale
                alpha = lerpFloat(0.88f, 1f, p.coerceIn(0f, 1f))
            }
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val r = coords.boundsInRoot()
                    onAnchorBoundsChanged(r.translate(-rootOffset.x, -rootOffset.y))
                }
            }
            .clickable(onClick = onCancelToFullscreen)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!isInspection && otgLoader != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(OtgThumbRequest(anchorPhoto, OtgImageQuality.GRID_THUMB))
                        .crossfade(false)
                        .build(),
                    imageLoader = otgLoader,
                    contentDescription = "已锚定对比照片：${anchorPhoto.name}",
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
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "取消对比",
                        tint = Color.White,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = "收回",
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
    initialTopAspect: Float,
    initialBottomAspect: Float,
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
    onExitToPhoto: (String) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isInspection = LocalInspectionMode.current
    val scope = rememberCoroutineScope()
    val otgLoader = remember(context, isInspection) {
        if (isInspection) null else OtgThumbnailLoader.getImageLoader(context)
    }

    var topAspect by remember(topPhoto.key) { mutableFloatStateOf(initialTopAspect.coerceAtLeast(0.2f)) }
    var bottomAspect by remember(bottomPhoto.key) { mutableFloatStateOf(initialBottomAspect.coerceAtLeast(0.2f)) }
    val rotateBoth90 = CompareSyncMath.shouldAutoRotatePortraitPair(topAspect, bottomAspect)

    // Synchronized zoom/pan controller state (resets cleanly to 1x when either compared photo changes)
    var syncState by remember(topPhoto.key, bottomPhoto.key) { mutableStateOf(CompareSyncState()) }
    var topExternalVersion by remember(topPhoto.key, bottomPhoto.key) { mutableIntStateOf(0) }
    var bottomExternalVersion by remember(topPhoto.key, bottomPhoto.key) { mutableIntStateOf(0) }
    var animateExternalSync by remember(topPhoto.key, bottomPhoto.key) { mutableStateOf(false) }
    var isFocusZoomActive by remember(topPhoto.key, bottomPhoto.key) { mutableStateOf(false) }

    // Motion state for M3 Expressive vertical swap (A↔B) & horizontal candidate stepping (‹ / ›)
    var bottomSlideDirection by remember { mutableIntStateOf(0) }
    var swapIconFlipCount by remember { mutableIntStateOf(0) }
    val swapAnim = remember { Animatable(0f) }
    val resolvedAspectMap = remember {
        mutableStateMapOf<String, Float>().apply {
            if (initialTopAspect > 0.1f) put(topPhoto.key, initialTopAspect)
            if (initialBottomAspect > 0.1f) put(bottomPhoto.key, initialBottomAspect)
        }
    }
    LaunchedEffect(topPhoto.key, initialTopAspect) {
        if (initialTopAspect > 0.1f) resolvedAspectMap[topPhoto.key] = initialTopAspect
    }
    LaunchedEffect(bottomPhoto.key, initialBottomAspect) {
        if (initialBottomAspect > 0.1f) resolvedAspectMap[bottomPhoto.key] = initialBottomAspect
    }

    // Per-photo original loading & metadata states (strictly routed through OtgThumbnailLoader single-concurrency queue)
    val originalRequested = remember { mutableStateMapOf<String, Boolean>() }
    val originalLoaded = remember { mutableStateMapOf<String, Boolean>() }
    val originalProgress = remember { mutableStateMapOf<String, Int>() }
    val originalFailed = remember { mutableStateMapOf<String, String>() }
    val originalRetryToken = remember { mutableStateMapOf<String, Int>() }
    val photoMetadataMap = remember { mutableStateMapOf<String, PhotoMetadata?>() }

    var showChrome by remember { mutableStateOf(true) }
    var chromeRevealToken by remember { mutableIntStateOf(0) }

    // Fly-in entrance + Predictive Back exit animation (plays once when entering compare mode)
    val enterProgress = remember { Animatable(if (isInspection) 1f else 0f) }
    var isExiting by remember { mutableStateOf(false) }
    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    var predictiveBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }
    var predictiveReboundJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(Unit) {
        if (isInspection) return@LaunchedEffect
        enterProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 340, easing = CompareEmphasizedDecelerate)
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

    fun triggerExit() {
        if (isExiting) return
        isExiting = true
        predictiveReboundJob?.cancel()
        scope.launch {
            enterProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 220, easing = CompareEmphasizedAccelerate)
            )
            onDarkBackdropChanged(false)
            onExitToPhoto(topPhoto.key)
        }
    }

    PredictiveBackHandler(enabled = !isExiting) { progressFlow ->
        predictiveReboundJob?.cancel()
        try {
            progressFlow.collect { backEvent ->
                predictiveBackEdge = backEvent.swipeEdge
                predictiveBackProgress = backEvent.progress.coerceIn(0f, 1f)
            }
            triggerExit()
        } catch (_: CancellationException) {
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
            }
        }
    }

    val t = enterProgress.value.coerceIn(0f, 1f)
    val isFlyInFlight = !isExiting && t < 0.998f
    val predP = predictiveBackProgress.coerceIn(0f, 1f)
    val effectiveBgAlpha = (t * (1f - predP * 0.78f)).coerceIn(0f, 1f)
    val chromeVisible = showChrome && !isExiting && t > 0.65f && predP < 0.04f

    val isDarkBackdrop = effectiveBgAlpha > 0.45f
    LaunchedEffect(isDarkBackdrop) {
        onDarkBackdropChanged(isDarkBackdrop)
    }

    val exitScale = if (isExiting) lerpFloat(0.90f, 1f, t) else (1f - predP * 0.12f)
    val exitTx = (if (predictiveBackEdge == BackEventCompat.EDGE_LEFT) 1f else -1f) *
        rootSize.width * 0.06f * predP
    val exitTy = if (isExiting) rootSize.height * 0.045f * (1f - t) else 0f
    val exitCornerDp = if (isExiting) lerpDp(24.dp, 0.dp, t) else (predP * 24f).dp

    val topEffectiveAspect = if (rotateBoth90) (1f / topAspect) else topAspect
    val bottomEffectiveAspect = if (rotateBoth90) (1f / bottomAspect) else bottomAspect

    val topExif = remember(photoMetadataMap[topPhoto.key]) {
        extractCompareExifFields(photoMetadataMap[topPhoto.key])
    }
    val bottomExif = remember(photoMetadataMap[bottomPhoto.key]) {
        extractCompareExifFields(photoMetadataMap[bottomPhoto.key])
    }

    val maxCurrentScale = max(syncState.top.scale, syncState.bottom.scale)
    val isZoomed = maxCurrentScale > 1.05f
    val hasAnyFocusPoint = photoMetadataMap[topPhoto.key]?.focusPoint != null ||
        photoMetadataMap[bottomPhoto.key]?.focusPoint != null

    // Combined HD status for top-right original-style HD badge
    val topPreCached = remember(topPhoto.key, isInspection) {
        isInspection || OtgThumbnailLoader.getVerifiedOriginalCacheFile(context, topPhoto) != null
    }
    val bottomPreCached = remember(bottomPhoto.key, isInspection) {
        isInspection || OtgThumbnailLoader.getVerifiedOriginalCacheFile(context, bottomPhoto) != null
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
            .background(Color.Black.copy(alpha = effectiveBgAlpha))
    ) {
        // Main darkroom comparison layout (Top Bar + Center-Flush Stage + Single-Row Split Bottom Dock)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = if (isFlyInFlight) 0f else if (isExiting) t else 1f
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
            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(tween(200, easing = CompareEmphasizedDecelerate)) +
                    slideInVertically(tween(200, easing = CompareEmphasizedDecelerate)) { -it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { -it / 2 }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = CircleShape,
                        color = CompareCapsuleBg,
                        border = BorderStroke(1.dp, CompareCapsuleBorder),
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(onClick = { triggerExit() })
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "退出对比",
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
                            text = if (isBurstScoped) "连拍对比" else "双图对比",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                        if (comparePoolSize > 1 && bottomPoolIndex >= 0) {
                            val prefix = if (isBurstScoped) "连拍" else "B"
                            val pillLabel = "$prefix ${bottomPoolIndex + 1}/$comparePoolSize · ${stripExtension(bottomPhoto.name)}"
                            Surface(
                                shape = CircleShape,
                                color = CompareAccentBlueBg
                            ) {
                                AnimatedContent(
                                    targetState = pillLabel,
                                    transitionSpec = {
                                        fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                                    },
                                    label = "compareTopBarPosition"
                                ) { labelText ->
                                    Text(
                                        text = labelText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        color = CompareAccentBlue,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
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
                val stripReservePx = with(density) { (if (chromeVisible) 48.dp else 0.dp).toPx() }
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

                val swapP = swapAnim.value.coerceIn(0f, 1f)
                val swapSpanPx = (topPaneHeightPx + bottomPaneHeightPx) / 2f + dividerPx
                val swapDepthArc = sin(swapP * PI).toFloat()

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Upper Frameless Scheme B Telemetry Strip (hugging Photo A top edge)
                    AnimatedVisibility(
                        visible = chromeVisible,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(130))
                    ) {
                        CompareFramelessTelemetryStrip(
                            slotLabel = "A",
                            isPrimarySlot = true,
                            photo = topPhoto,
                            exif = topExif,
                            peerExif = bottomExif,
                            enableRatingTools = enableRatingTools,
                            showFlagActions = showCompareFlagActions,
                            onSetRating = { stars -> onSetRating(topPhoto, stars) },
                            onToggleFlag = { flag -> onToggleFlag(topPhoto, flag) },
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 7.dp)
                        )
                    }

                    // TOP PANE (Photo A — flush above center hairline, smooth vertical glide on swap)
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
                        photoMetadata = photoMetadataMap[topPhoto.key],
                        focusPointDisplayMode = focusPointDisplayMode,
                        chromeRevealToken = chromeRevealToken,
                        suppressFocusOverlay = isFlyInFlight || isExiting || swapP > 0.02f,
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
                            onShowMessage("图 A 原图载入失败：$reason")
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
                            if (abs(ratio - topAspect) > 0.01f) {
                                topAspect = ratio
                                onUpdatePhotoAspect(topPhoto.key, ratio)
                            }
                        },
                        onSingleTap = {
                            val nextChrome = !showChrome
                            showChrome = nextChrome
                            if (nextChrome) chromeRevealToken += 1
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(topPaneHeightDp)
                            .zIndex(if (swapP > 0.01f) 2f else 0f)
                            .graphicsLayer {
                                if (swapP > 0.001f) {
                                    translationY = swapSpanPx * swapP
                                    val s = 1f - 0.035f * swapDepthArc
                                    scaleX = s
                                    scaleY = s
                                }
                            }
                    )

                    // 1dp Center Hairline (zero vertical black gap between A and B)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.24f * (1f - swapDepthArc * 0.7f)))
                    )

                    // BOTTOM PANE (Photo B — flush below center hairline, directional slide on ‹/› & vertical glide on ⇅)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(bottomPaneHeightDp)
                            .zIndex(if (swapP > 0.01f) 1f else 0f)
                            .graphicsLayer {
                                if (swapP > 0.001f) {
                                    translationY = -swapSpanPx * swapP
                                    val s = 1f - 0.045f * swapDepthArc
                                    scaleX = s
                                    scaleY = s
                                }
                            }
                    ) {
                        AnimatedContent(
                            targetState = bottomPhoto,
                            contentKey = { it.key },
                            transitionSpec = {
                                if (bottomSlideDirection == 0) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    val dir = bottomSlideDirection
                                    val enter = slideInHorizontally(
                                        animationSpec = tween(260, easing = CompareEmphasizedDecelerate)
                                    ) { fullWidth -> (fullWidth * 0.34f * dir).roundToInt() } +
                                        fadeIn(tween(220, easing = CompareEmphasizedDecelerate)) +
                                        scaleIn(
                                            initialScale = 0.96f,
                                            animationSpec = tween(260, easing = CompareEmphasizedDecelerate)
                                        )
                                    val exit = slideOutHorizontally(
                                        animationSpec = tween(200, easing = CompareEmphasizedAccelerate)
                                    ) { fullWidth -> (-fullWidth * 0.28f * dir).roundToInt() } +
                                        fadeOut(tween(160, easing = CompareEmphasizedAccelerate))
                                    enter togetherWith exit
                                }
                            },
                            label = "compareBottomCandidateSlide",
                            modifier = Modifier.fillMaxSize()
                        ) { targetBottom ->
                            val isCurrentBottom = targetBottom.key == bottomPhoto.key
                            ComparePhotoPane(
                                photo = targetBottom,
                                otgLoader = otgLoader,
                                wantOriginal = originalRequested[targetBottom.key] == true,
                                forceRotate90 = rotateBoth90,
                                initialAspectRatio = resolvedAspectMap[targetBottom.key]
                                    ?: if (isCurrentBottom) bottomAspect else (3f / 2f),
                                retryToken = originalRetryToken[targetBottom.key] ?: 0,
                                externalSyncTransform = if (isCurrentBottom) syncState.bottom else NormalizedTransform(),
                                syncTransformVersion = if (isCurrentBottom) bottomExternalVersion else 0,
                                animateExternalSync = animateExternalSync,
                                photoMetadata = photoMetadataMap[targetBottom.key],
                                focusPointDisplayMode = focusPointDisplayMode,
                                chromeRevealToken = chromeRevealToken,
                                suppressFocusOverlay = isFlyInFlight || isExiting || swapP > 0.02f || !isCurrentBottom,
                                onRequestOriginal = {
                                    originalFailed.remove(targetBottom.key)
                                    originalRequested[targetBottom.key] = true
                                },
                                onOriginalProgress = { pct -> originalProgress[targetBottom.key] = pct },
                                onOriginalReady = {
                                    originalFailed.remove(targetBottom.key)
                                    originalLoaded[targetBottom.key] = true
                                },
                                onOriginalFailed = { reason ->
                                    originalFailed[targetBottom.key] = reason
                                    originalProgress.remove(targetBottom.key)
                                    onShowMessage("图 B 原图载入失败：$reason")
                                },
                                onLocalTransformChanged = { norm ->
                                    if (!isCurrentBottom) return@ComparePhotoPane
                                    animateExternalSync = false
                                    isFocusZoomActive = false
                                    val next = CompareSyncMath.applyPaneTransform(syncState, ComparePane.BOTTOM, norm)
                                    val shouldPushPeer = syncState.isLocked
                                    syncState = next
                                    if (shouldPushPeer) {
                                        topExternalVersion += 1
                                    }
                                },
                                onAspectRatioResolved = { ratio ->
                                    if (isCurrentBottom && abs(ratio - bottomAspect) > 0.01f) {
                                        bottomAspect = ratio
                                        onUpdatePhotoAspect(targetBottom.key, ratio)
                                    }
                                },
                                onSingleTap = {
                                    val nextChrome = !showChrome
                                    showChrome = nextChrome
                                    if (nextChrome) chromeRevealToken += 1
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Lower Frameless Scheme B Telemetry Strip (hugging Photo B bottom edge)
                    AnimatedVisibility(
                        visible = chromeVisible,
                        enter = fadeIn(tween(180)),
                        exit = fadeOut(tween(130))
                    ) {
                        CompareFramelessTelemetryStrip(
                            slotLabel = "B",
                            isPrimarySlot = false,
                            photo = bottomPhoto,
                            exif = bottomExif,
                            peerExif = topExif,
                            enableRatingTools = enableRatingTools,
                            showFlagActions = showCompareFlagActions,
                            onSetRating = { stars -> onSetRating(bottomPhoto, stars) },
                            onToggleFlag = { flag -> onToggleFlag(bottomPhoto, flag) },
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 7.dp)
                        )
                    }
                }
            }

            // Single-Row Split Twin Bottom Dock (Layout 2): Left Inspection Tools + Right Arena Switcher
            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(tween(200, easing = CompareEmphasizedDecelerate)) +
                    slideInVertically(tween(200, easing = CompareEmphasizedDecelerate)) { it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(150)) { it / 2 }
            ) {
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
                            val topFp = photoMetadataMap[topPhoto.key]?.focusPoint
                            val bottomFp = photoMetadataMap[bottomPhoto.key]?.focusPoint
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
                        bottomSlideDirection = -1
                        onStepBottomPhoto(-1)
                    },
                    onSwap = {
                        bottomSlideDirection = 0
                        swapIconFlipCount += 1
                        scope.launch {
                            // Snap offset to 1f BEFORE swapping photos so frame 0 starts cleanly with zero 1-frame flash
                            swapAnim.snapTo(1f)
                            onSwapPhotos()
                            swapAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioNoBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            )
                        }
                    },
                    onNextBottom = {
                        bottomSlideDirection = +1
                        onStepBottomPhoto(+1)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        }

        // Dual-photo GPU-smooth fly-in transition layer (lands directly on center-flush coordinates)
        if (isFlyInFlight && otgLoader != null && rootSize.width > 0 && rootSize.height > 0) {
            val dividerPx = with(density) { 1.dp.toPx() }
            val topBottomReservePx = with(density) { 210.dp.toPx() }
            val maxPanePx = ((rootSize.height - topBottomReservePx - dividerPx) / 2f).coerceAtLeast(1f)
            val topH = CompareSyncMath.computeCenterFlushPaneHeightPx(
                rootSize.width.toFloat(),
                maxPanePx,
                topEffectiveAspect
            )
            val bottomH = CompareSyncMath.computeCenterFlushPaneHeightPx(
                rootSize.width.toFloat(),
                maxPanePx,
                bottomEffectiveAspect
            )
            val centerY = rootSize.height / 2f
            val topDestTop = centerY - dividerPx / 2f - topH
            val bottomDestTop = centerY + dividerPx / 2f

            val flyEntries = listOf(
                Triple(topPhoto, topStartRect, Triple(topDestTop, topH, topAspect)),
                Triple(bottomPhoto, bottomStartRect, Triple(bottomDestTop, bottomH, bottomAspect))
            )
            flyEntries.forEach { (photo, startRect, slotMeta) ->
                val (slotTopY, slotH, aspect) = slotMeta
                val paneIntSize = IntSize(rootSize.width, slotH.roundToInt().coerceAtLeast(1))
                val unrotFitted = computeCompareFittedRect(paneIntSize, aspect)
                val rotFitted = computeCompareFittedRect(paneIntSize, 1f / aspect)
                val fillScale = if (rotateBoth90 && unrotFitted.height > 1f) {
                    rotFitted.width / unrotFitted.height
                } else {
                    1f
                }
                val destW = unrotFitted.width * fillScale
                val destH = unrotFitted.height * fillScale
                val destCenterX = rootSize.width / 2f
                val destCenterY = slotTopY + slotH / 2f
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = if (isPrimarySlot) CompareAccentBlue else Color.White.copy(alpha = 0.16f),
                    modifier = Modifier.size(18.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = slotLabel,
                            style = CenteredNoPaddingTextStyle.copy(
                                fontSize = 10.5.sp,
                                lineHeight = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isPrimarySlot) Color(0xFF09182E) else Color.White
                            )
                        )
                    }
                }
                AnimatedContent(
                    targetState = stripExtension(photo.name),
                    transitionSpec = {
                        fadeIn(tween(150, easing = CompareEmphasizedDecelerate)) togetherWith
                            fadeOut(tween(110, easing = CompareEmphasizedAccelerate))
                    },
                    label = "compareFilenameCrossfade"
                ) { displayName ->
                    Text(
                        text = displayName,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFEDF1F7),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
                                    contentDescription = "评分 ${star} 星",
                                    tint = if (active) CompareStarGold else Color.White.copy(alpha = 0.28f),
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
                                targetValue = if (isPicked) ComparePickGreenBg else Color.White.copy(alpha = 0.07f),
                                animationSpec = tween(160),
                                label = "comparePickBg"
                            )
                            val pickTint by animateColorAsState(
                                targetValue = if (isPicked) ComparePickGreen else Color.White.copy(alpha = 0.54f),
                                animationSpec = tween(160),
                                label = "comparePickTint"
                            )
                            val rejectBg by animateColorAsState(
                                targetValue = if (isRejected) CompareRejectRedBg else Color.White.copy(alpha = 0.07f),
                                animationSpec = tween(160),
                                label = "compareRejectBg"
                            )
                            val rejectTint by animateColorAsState(
                                targetValue = if (isRejected) CompareRejectRed else Color.White.copy(alpha = 0.54f),
                                animationSpec = tween(160),
                                label = "compareRejectTint"
                            )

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
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "选取",
                                        tint = pickTint,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }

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
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "弃用",
                                        tint = rejectTint,
                                        modifier = Modifier.size(15.dp)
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
                            color = if (isDiff) CompareAccentBlue else Color(0xFF838C9D),
                            maxLines = 1
                        )
                    }
                }
            } else {
                Text(
                    text = formatComparePhotoSize(photo.sizeBytes),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = Color(0xFF838C9D),
                    maxLines = 1
                )
            }

            photo.primaryRawExt?.let { rawExt ->
                Text(
                    text = "+$rawExt",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = ComparePickGreen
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
    val zoomBg by animateColorAsState(
        targetValue = if (isZoomed && !isFocusZoomActive) CompareAccentBlueBg else CompareIdleChipBg,
        animationSpec = tween(160),
        label = "compareZoomBg"
    )
    val zoomFg by animateColorAsState(
        targetValue = if (isZoomed && !isFocusZoomActive) CompareAccentBlue else Color(0xFFD5DCE8),
        animationSpec = tween(160),
        label = "compareZoomFg"
    )
    val lockBg by animateColorAsState(
        targetValue = if (isLocked) CompareAccentBlueBg else CompareUnlockAmberBg,
        animationSpec = tween(160),
        label = "compareLockBg"
    )
    val lockFg by animateColorAsState(
        targetValue = if (isLocked) CompareAccentBlue else CompareUnlockAmber,
        animationSpec = tween(160),
        label = "compareLockFg"
    )
    val focusZoomBg by animateColorAsState(
        targetValue = if (isFocusZoomActive) CompareAccentBlueBg else CompareIdleChipBg,
        animationSpec = tween(160),
        label = "compareFocusZoomBg"
    )
    val focusZoomFg by animateColorAsState(
        targetValue = when {
            isFocusZoomActive -> CompareAccentBlue
            hasAnyFocusPoint -> Color(0xFFD5DCE8)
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
            color = CompareCapsuleBg,
            border = BorderStroke(1.dp, CompareCapsuleBorder),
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
                            contentDescription = if (isLocked) "已锁定同步缩放，点击解锁单边微调" else "单边微调中，点击重新锁定",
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
                            contentDescription = if (isFocusZoomActive) "复位全图" else "双图分别放大到各自对焦点",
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
            color = CompareCapsuleBg,
            border = BorderStroke(1.dp, CompareCapsuleBorder),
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
                            contentDescription = "上一张候选图",
                            tint = if (canStepCandidate) Color(0xFFE6EBF2) else Color.White.copy(alpha = 0.25f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = CompareAccentBlueBg,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSwap)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = "互换图 A 与图 B",
                            tint = CompareAccentBlue,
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
                            contentDescription = "下一张候选图",
                            tint = if (canStepCandidate) Color(0xFFE6EBF2) else Color.White.copy(alpha = 0.25f),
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
            onAspectRatioResolved = onAspectRatioResolved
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
