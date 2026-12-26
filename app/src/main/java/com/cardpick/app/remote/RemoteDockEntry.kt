package com.cardpick.app.remote

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.cardpick.app.ui.ExpressiveMotion
import com.cardpick.app.ui.LocalCardPickColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal val RemoteDockBubbleSize = 58.dp
internal val RemoteDockBubbleGap = 10.dp
private const val DropletSnapProgress = 0.72f
private val DropletSplitEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val DropletMergeEasing = CubicBezierEasing(0.32f, 0f, 0.2f, 1f)
// Smooth, unhurried start out of the 58dp circle + silky weightless deceleration landing (matches approved prototype)
private val ContainerMorphOpenEasing = CubicBezierEasing(0.45f, 0f, 0.18f, 1f)
private val ContainerMorphCloseEasing = CubicBezierEasing(0.40f, 0f, 0.20f, 1f)

/**
 * Unified liquid-droplet bottom dock container pairing the split-out camera bubble on the left
 * with [ExpressiveFloatingNavDock] on the right.
 *
 * When [cameraDetected] transitions `false -> true`:
 * 1. The camera circle slides out from inside the left semicircle of the 3-tab dock while a real
 *    concave metaball liquid neck connects both pills (`0 < splitP < 0.72`).
 * 2. At `splitP >= 0.72`, the neck pinches cleanly to zero and snaps into two separate shapes,
 *    triggering a one-shot Emerald green highlight flash on the bubble.
 * 3. Simultaneously, the 3-tab dock shifts smoothly rightward so the pair stays centered, and
 *    both shapes carry identical unclipped `10.dp` drop shadows.
 */
@Composable
internal fun RemoteDropletDockContainer(
    cameraDetected: Boolean,
    isConnecting: Boolean,
    errorFeedbackTrigger: Int,
    hideBubbleForOverlay: Boolean,
    onBubbleClick: () -> Unit,
    onBubbleBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier,
    previewEntryFlashAlpha: Float = 0f,
    previewRingProgress: Float? = null,
    navDockContent: @Composable () -> Unit,
) {
    val isInspection = LocalInspectionMode.current
    val splitAnim = remember { Animatable(if (cameraDetected) 1f else 0f) }
    var emeraldFlashTrigger by remember { mutableIntStateOf(0) }
    var prevCameraDetected by remember { mutableStateOf(cameraDetected) }

    LaunchedEffect(cameraDetected) {
        if (isInspection) {
            splitAnim.snapTo(if (cameraDetected) 1f else 0f)
            prevCameraDetected = cameraDetected
            return@LaunchedEffect
        }
        val isAttaching = cameraDetected && !prevCameraDetected
        prevCameraDetected = cameraDetected
        if (cameraDetected) {
            var snapped = false
            splitAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 540, easing = DropletSplitEasing),
            ) {
                if (isAttaching && !snapped && value >= DropletSnapProgress) {
                    snapped = true
                    emeraldFlashTrigger++
                }
            }
            if (isAttaching && !snapped) {
                emeraldFlashTrigger++
            }
        } else {
            splitAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 420, easing = DropletMergeEasing),
            )
        }
    }

    val dockSurfaceColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f)
    val density = LocalDensity.current
    val bubbleSizePx = with(density) { RemoteDockBubbleSize.toPx() }
    val gapPx = with(density) { RemoteDockBubbleGap.toPx() }
    val radiusPx = bubbleSizePx / 2f

    Layout(
        modifier = modifier,
        content = {
            // Child 0: Liquid concave metaball neck drawn strictly in draw phase (ZERO recomposition!)
            Canvas(
                modifier = Modifier.height(RemoteDockBubbleSize),
            ) {
                val splitP = splitAnim.value.coerceIn(0f, 1f)
                if (!hideBubbleForOverlay && splitP > 0.03f && splitP < DropletSnapProgress) {
                    val neckT = ((splitP - 0.03f) / (DropletSnapProgress - 0.03f)).coerceIn(0f, 1f)
                    val travel = (bubbleSizePx + gapPx) * splitP
                    val bubbleCx = radiusPx
                    val dockLeftCircleX = bubbleCx + travel
                    val cy = size.height / 2f
                    val midX = (bubbleCx + dockLeftCircleX) / 2f

                    val attachAngle = lerp(1.18f, 0.42f, neckT.pow(0.85f))
                    val bTopX = bubbleCx + radiusPx * cos(attachAngle)
                    val bTopY = cy - radiusPx * sin(attachAngle)
                    val bBotY = cy + radiusPx * sin(attachAngle)
                    val dTopX = dockLeftCircleX - radiusPx * cos(attachAngle)
                    val dTopY = cy - radiusPx * sin(attachAngle)
                    val dBotY = cy + radiusPx * sin(attachAngle)

                    val waistHalf = radiusPx * 0.92f * (1f - neckT).pow(1.75f)
                    val ctrlTopY = cy - waistHalf
                    val ctrlBotY = cy + waistHalf

                    val bridgePath = Path().apply {
                        moveTo(bTopX, bTopY)
                        quadraticTo(midX, ctrlTopY, dTopX, dTopY)
                        lineTo(dTopX, dBotY)
                        quadraticTo(midX, ctrlBotY, bTopX, bBotY)
                        close()
                    }
                    drawPath(path = bridgePath, color = dockSurfaceColor)
                }
            }

            // Child 1: Split circular camera bubble (reads splitAnim ONLY in graphicsLayer draw phase!)
            Box(
                modifier = Modifier.graphicsLayer {
                    val splitP = splitAnim.value.coerceIn(0f, 1f)
                    alpha = if (hideBubbleForOverlay) {
                        0f
                    } else {
                        smoothstep(0.06f, 0.28f, splitP)
                    }
                },
            ) {
                RemoteCameraSplitBubble(
                    isConnecting = isConnecting,
                    errorFeedbackTrigger = errorFeedbackTrigger,
                    emeraldFlashTrigger = emeraldFlashTrigger,
                    enabled = cameraDetected && !hideBubbleForOverlay,
                    iconScaleProvider = {
                        lerp(0.58f, 1f, smoothstep(0.18f, 0.72f, splitAnim.value.coerceIn(0f, 1f)))
                    },
                    onClick = onBubbleClick,
                    onBoundsChanged = onBubbleBoundsChanged,
                    previewEntryFlashAlpha = previewEntryFlashAlpha,
                    previewRingProgress = previewRingProgress,
                )
            }

            // Child 2: 3-tab ExpressiveFloatingNavDock (never recomposes during droplet split!)
            navDockContent()
        },
    ) { measurables, constraints ->
        val splitP = splitAnim.value.coerceIn(0f, 1f)
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val bubblePlaceable = measurables[1].measure(loose)
        val dockPlaceable = measurables[2].measure(loose)

        val travelPx = (bubbleSizePx + gapPx) * splitP
        val totalWidth = (dockPlaceable.width + travelPx).roundToInt()
            .coerceIn(constraints.minWidth, constraints.maxWidth)
        val totalHeight = maxOf(bubblePlaceable.height, dockPlaceable.height)

        val bridgePlaceable = measurables[0].measure(
            loose.copy(minWidth = totalWidth, maxWidth = totalWidth, minHeight = totalHeight, maxHeight = totalHeight),
        )

        layout(totalWidth, totalHeight) {
            val dockX = travelPx.roundToInt()
            val dockY = (totalHeight - dockPlaceable.height) / 2
            val bubbleY = (totalHeight - bubblePlaceable.height) / 2

            if (splitP > 0.02f) {
                bridgePlaceable.placeRelative(0, 0, zIndex = 0f)
                bubblePlaceable.placeRelative(0, bubbleY, zIndex = 1f)
            }
            dockPlaceable.placeRelative(dockX, dockY, zIndex = 2f)
        }
    }
}

/**
 * Split-out circular Sony camera entry bubble matching [com.cardpick.app.ui.ExpressiveFloatingNavDock]
 * surface material, 1dp border, identical unclipped `10.dp` drop shadow, and `21.dp` rounded icon.
 *
 * - Flashes CardPick's unified Emerald green (`LocalCardPickColors.current.emerald.accent`) on detach snap.
 * - Uses native Material 3 [CircularProgressIndicator] hugging the outer edge while connecting.
 * - Plays a dampened horizontal shake + brief error highlight on connection failure.
 */
@Composable
internal fun RemoteCameraSplitBubble(
    isConnecting: Boolean,
    errorFeedbackTrigger: Int,
    emeraldFlashTrigger: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconScaleProvider: () -> Float = { 1f },
    onBoundsChanged: (Rect) -> Unit = {},
    previewEntryFlashAlpha: Float = 0f,
    previewRingProgress: Float? = null,
) {
    val haptic = LocalHapticFeedback.current
    val isInspection = LocalInspectionMode.current
    val cardPickColors = LocalCardPickColors.current
    val emeraldAccent = cardPickColors.emerald.accent
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = ExpressiveMotion.SpatialFast,
        label = "remoteBubblePressScale",
    )

    // One-shot CardPick unified Emerald green shimmer at the exact moment the droplet detaches
    val entryFlash = remember { Animatable(previewEntryFlashAlpha) }
    LaunchedEffect(emeraldFlashTrigger) {
        if (emeraldFlashTrigger > 0 && !isInspection) {
            entryFlash.snapTo(0f)
            entryFlash.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)),
            )
            entryFlash.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 520, easing = DropletSplitEasing),
            )
        }
    }

    // Dampened horizontal shake + brief error tint on connect failure
    val shakeOffsetDp = remember { Animatable(0f) }
    var isErrorFlashActive by remember { mutableStateOf(false) }
    LaunchedEffect(errorFeedbackTrigger) {
        if (errorFeedbackTrigger > 0 && !isInspection) {
            isErrorFlashActive = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val offsets = listOf(-6f, 6f, -4.5f, 4f, -2f, 0f)
            for (target in offsets) {
                shakeOffsetDp.animateTo(
                    targetValue = target,
                    animationSpec = tween(durationMillis = 60, easing = LinearEasing),
                )
            }
            delay(120)
            isErrorFlashActive = false
        }
    }

    val iconTint by animateColorAsState(
        targetValue = when {
            isErrorFlashActive -> MaterialTheme.colorScheme.error
            isConnecting -> MaterialTheme.colorScheme.primary
            entryFlash.value > 0.15f -> emeraldAccent
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = ExpressiveMotion.EffectsColor,
        label = "remoteBubbleIconTint",
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isErrorFlashActive -> MaterialTheme.colorScheme.error.copy(alpha = 0.85f)
            isConnecting -> MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        },
        animationSpec = ExpressiveMotion.EffectsColor,
        label = "remoteBubbleBorderColor",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(RemoteDockBubbleSize)
            .offset(x = shakeOffsetDp.value.dp)
            .onGloballyPositioned { coords ->
                onBoundsChanged(coords.boundsInRoot())
            },
    ) {
        // NOTE: Do NOT apply .clip(CircleShape) on Surface's outer modifier — that clips shadowElevation!
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
            border = BorderStroke(width = 1.dp, color = borderColor),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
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
                        onClick()
                    },
            ) {
                // Emerald green highlight flash on snap-off (pure draw-phase read -> ZERO recomposition!)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val flashValue = entryFlash.value
                    if (flashValue > 0.005f) {
                        val ringStroke = 2.4.dp.toPx()
                        drawCircle(
                            color = emeraldAccent.copy(alpha = 0.16f * flashValue),
                            radius = size.minDimension / 2f,
                        )
                        drawCircle(
                            color = emeraldAccent.copy(alpha = 0.78f * flashValue),
                            radius = size.minDimension / 2f - ringStroke / 2f,
                            style = Stroke(width = ringStroke),
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.PhotoCamera,
                    contentDescription = "USB 联机监看",
                    tint = iconTint,
                    modifier = Modifier
                        .size(21.dp)
                        .graphicsLayer {
                            val sc = iconScaleProvider()
                            scaleX = sc
                            scaleY = sc
                        },
                )
            }
        }

        // Native Material 3 CircularProgressIndicator hugging the outer edge while connecting
        AnimatedVisibility(
            visible = isConnecting,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (previewRingProgress != null) {
                CircularProgressIndicator(
                    progress = { previewRingProgress },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    strokeWidth = 2.8.dp,
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(0.5.dp),
                )
            } else {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    strokeWidth = 2.8.dp,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(0.5.dp),
                )
            }
        }
    }
}

/**
 * Centered Material 3 AlertDialog matching CardPick's existing dialogs (DeleteConfirmDialog,
 * AppUpdateDialog, SafeCleanResultDialog) for reporting USB Remote Transfer connection errors.
 */
@Composable
internal fun RemoteConnectErrorDialog(
    banner: RemoteErrorBanner,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(26.dp),
            )
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = banner.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (!banner.codeHex.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ) {
                        Text(
                            text = banner.codeHex,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        },
        text = {
            Text(
                text = banner.guidance,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(onClick = onRetry) {
                Text("重试连接")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("知道了")
            }
        },
    )
}

/**
 * 120 FPS draw-phase-only Material Container Transform ("从哪来到哪去") faithfully implementing
 * the approved entry/exit motion prototype with ZERO per-frame recomposition, ZERO per-frame
 * measure/layout, ZERO OS window rotation freeze, and ZERO blue ghosting.
 *
 * - Keeps the host Activity stably in Portrait (preventing Android's clunky WindowManager rotation
 *   freeze and double-rotation when Auto-Rotate is enabled) while the inner monitor renders cleanly
 *   as an in-place rotated landscape darkroom workspace.
 * - Open (`0f -> 1f`, 460ms): Bubble lifts from exact [originRect], morphs smoothly
 *   (`58dp circle -> 32dp rounded darkroom card -> full-bleed 0dp`), cross-fades the neutral camera
 *   icon out (`0..0.28`), and blooms the actual live monitor workspace in (`0.20..0.60`, scale `0.86->1.0`)
 *   all in ONE unbroken 120 FPS sweep.
 * - Close (`1f -> 0f`, 400ms): Live monitor smoothly shrinks right back into the portrait dock
 *   bubble in ONE unbroken symmetric sweep (zero disconnect until [onClosed] after unmount -> zero
 *   pre-connect blue flash, app stays 100% Portrait).
 */
@Composable
internal fun RemoteOriginContainerOverlay(
    visible: Boolean,
    originRect: Rect?,
    rootOffset: Offset,
    rootSize: IntSize,
    onActiveChanged: (Boolean) -> Unit,
    onProgressChanged: (Float) -> Unit,
    onRequestClose: () -> Unit,
    onClosed: () -> Unit,
    content: @Composable (onBack: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val isInspection = LocalInspectionMode.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var mounted by remember { mutableStateOf(visible) }
    val openProgress = remember { Animatable(if (visible) 1f else 0f) }
    val backProgress = remember { mutableFloatStateOf(0f) }
    var reboundJob by remember { mutableStateOf<Job?>(null) }

    var chromeHidden by remember { mutableStateOf(false) }
    var savedLightStatusBars by remember { mutableStateOf<Boolean?>(null) }
    var savedLightNavBars by remember { mutableStateOf<Boolean?>(null) }

    // Remember the true resting Portrait dock rect (before system bars hide) so close always lands accurately
    var cachedRestingOriginRect by remember { mutableStateOf<Rect?>(null) }
    if (
        !chromeHidden &&
        originRect != null &&
        originRect.width > 0f &&
        originRect.height > 0f
    ) {
        cachedRestingOriginRect = Rect(
            left = originRect.left - rootOffset.x,
            top = originRect.top - rootOffset.y,
            right = originRect.right - rootOffset.x,
            bottom = originRect.bottom - rootOffset.y,
        )
    }

    fun lockPortraitAndHideBars() {
        if (isInspection || chromeHidden) return
        val activity = context.findDockHostActivity() ?: return
        val window = activity.window
        chromeHidden = true
        // Keep Window stably locked in Portrait so holding the phone horizontally NEVER triggers OS rotation!
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (savedLightStatusBars == null) {
                savedLightStatusBars = controller.isAppearanceLightStatusBars
                savedLightNavBars = controller.isAppearanceLightNavigationBars
            }
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    fun showSystemBarsInPortrait() {
        if (isInspection || !chromeHidden) return
        val activity = context.findDockHostActivity()
        val window = activity?.window
        chromeHidden = false
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            savedLightStatusBars?.let { controller.isAppearanceLightStatusBars = it }
            savedLightNavBars?.let { controller.isAppearanceLightNavigationBars = it }
            savedLightStatusBars = null
            savedLightNavBars = null
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            showSystemBarsInPortrait()
        }
    }

    LaunchedEffect(visible) {
        if (visible) {
            reboundJob?.cancel()
            backProgress.floatValue = 0f
            mounted = true
            onActiveChanged(true)
            onProgressChanged(openProgress.value.coerceAtLeast(0.002f))
            // Commit initial composition at exact bubble p=0f before starting clock so every frame hits 120fps
            withFrameNanos { }

            // Single unbroken 460ms 120fps Container Transform from circular bubble to fullscreen darkroom!
            openProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 460, easing = ContainerMorphOpenEasing),
            ) {
                onProgressChanged(value.coerceAtLeast(0.002f))
            }
            onProgressChanged(1f)
            // Hide system bars right after landing so the bottom dock NEVER shifts during launch!
            lockPortraitAndHideBars()
        } else if (mounted) {
            reboundJob?.cancel()
            // Restore system bars immediately as shrink starts so nav bar settles before landing at 400ms
            showSystemBarsInPortrait()

            // Fold any predictive back progress cleanly into openProgress so there is zero jump
            val effectiveStart = (openProgress.value * (1f - backProgress.floatValue * 0.16f)).coerceIn(0f, 1f)
            backProgress.floatValue = 0f
            openProgress.snapTo(effectiveStart)

            // Single unbroken 400ms 120fps Container Transform back into the exact portrait dock bubble!
            openProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 400, easing = ContainerMorphCloseEasing),
            ) {
                onProgressChanged(value)
            }
            onProgressChanged(0f)
            mounted = false
            onActiveChanged(false)
            onClosed()
        }
    }

    if (!mounted) return

    PredictiveBackHandler(enabled = visible) { progressFlow ->
        reboundJob?.cancel()
        try {
            progressFlow.collect { event ->
                backProgress.floatValue = event.progress.coerceIn(0f, 1f)
            }
            onRequestClose()
        } catch (_: CancellationException) {
            val start = backProgress.floatValue
            reboundJob = scope.launch {
                val rebound = Animatable(start)
                rebound.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMedium,
                    ),
                ) {
                    backProgress.floatValue = value
                }
            }
        }
    }

    val fullW = rootSize.width.toFloat().coerceAtLeast(1f)
    val fullH = rootSize.height.toFloat().coerceAtLeast(1f)
    val fallbackSizePx = with(density) { RemoteDockBubbleSize.toPx() }
    val midCardCornerPx = with(density) { 32.dp.toPx() }
    val backCornerPx = with(density) { 26.dp.toPx() }
    val borderStrokePx = with(density) { 1.dp.toPx() }

    val startRect = remember(cachedRestingOriginRect, originRect, rootOffset, fullW, fullH, fallbackSizePx) {
        cachedRestingOriginRect ?: if (originRect != null && originRect.width > 0f && originRect.height > 0f) {
            Rect(
                left = originRect.left - rootOffset.x,
                top = originRect.top - rootOffset.y,
                right = originRect.right - rootOffset.x,
                bottom = originRect.bottom - rootOffset.y,
            )
        } else {
            val left = fullW * 0.18f
            val top = fullH - fallbackSizePx * 2.2f
            Rect(left, top, left + fallbackSizePx, top + fallbackSizePx)
        }
    }

    val startBg = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f)
    val endBg = Color.Black
    val rimBaseColor = MaterialTheme.colorScheme.outlineVariant
    val latestStartRect by rememberUpdatedState(startRect)

    // Pure helper reading openProgress & backProgress ONLY inside draw/graphicsLayer phases!
    fun computeMorphMetrics(): MorphFrameMetrics {
        val rawP = openProgress.value.coerceIn(0f, 1f)
        val bp = backProgress.floatValue.coerceIn(0f, 1f)
        val p = (rawP * (1f - bp * 0.16f)).coerceIn(0f, 1f)
        val sr = latestStartRect

        // Exact approved prototype arc: X & width glide slightly ahead -> circle -> rounded floating card -> fullscreen
        val posXP = p.pow(0.84f)
        val posYP = p.pow(1.06f)
        val widthP = p.pow(0.78f)
        val heightP = p.pow(1.05f)

        val curW = lerp(sr.width, fullW, widthP).coerceAtLeast(1f)
        val curH = lerp(sr.height, fullH, heightP).coerceAtLeast(1f)
        val curCx = lerp(sr.center.x, fullW / 2f, posXP)
        val curCy = lerp(sr.center.y, fullH / 2f, posYP)
        val curLeft = curCx - curW / 2f
        val curTop = curCy - curH / 2f

        val circleCornerPx = sr.width / 2f
        val endCornerPx = backCornerPx * bp
        val curCorner = if (p < 0.45f) {
            lerp(circleCornerPx, midCardCornerPx, p / 0.45f)
        } else {
            lerp(midCardCornerPx, endCornerPx, (p - 0.45f) / 0.55f)
        }.coerceAtLeast(0f)

        return MorphFrameMetrics(
            p = p,
            left = curLeft,
            top = curTop,
            width = curW,
            height = curH,
            cx = curCx,
            cy = curCy,
            cornerPx = curCorner,
        )
    }

    // Recycled Path for draw-phase-only rounded-rect clipping -> ZERO per-frame allocation, ZERO recomposition, ZERO OutlineResolver caching!
    val morphClipPath = remember { Path() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(24f)
            .drawBehind {
                val m = computeMorphMetrics()
                val p = m.p

                // 1. Soft backdrop scrim
                val scrimAlpha = (p * 0.28f).coerceIn(0f, 0.28f)
                if (scrimAlpha > 0.002f) {
                    drawRect(color = Color.Black.copy(alpha = scrimAlpha))
                }

                // 2. Soft GPU elevation shadow beneath the morphing container while in flight
                if (p < 0.97f) {
                    val flightArc = sin(p * Math.PI).toFloat().coerceIn(0f, 1f)
                    val shadowAlpha = (0.14f + 0.14f * flightArc) * (1f - smoothstep(0.85f, 0.98f, p))
                    val spread = (4.dp.toPx() + 10.dp.toPx() * flightArc)
                    val offsetY = (3.dp.toPx() + 6.dp.toPx() * flightArc)
                    drawRoundRect(
                        color = Color.Black.copy(alpha = shadowAlpha),
                        topLeft = Offset(m.left - spread * 0.45f, m.top + offsetY - spread * 0.25f),
                        size = Size(m.width + spread * 0.9f, m.height + spread * 0.7f),
                        cornerRadius = CornerRadius(m.cornerPx + spread * 0.35f, m.cornerPx + spread * 0.35f),
                    )
                }

                // 3. Morphing container background (dock surfaceContainerHighest -> pure darkroom Black)
                val morphBg = lerpColor(startBg, endBg, smoothstep(0.06f, 0.56f, p))
                drawRoundRect(
                    color = morphBg,
                    topLeft = Offset(m.left, m.top),
                    size = Size(m.width, m.height),
                    cornerRadius = CornerRadius(m.cornerPx, m.cornerPx),
                )

                // 4. Subtle 1dp matching rim fading out as bubble opens
                val borderAlpha = (1f - smoothstep(0f, 0.35f, p)) * 0.35f
                if (borderAlpha > 0.008f) {
                    drawRoundRect(
                        color = rimBaseColor.copy(alpha = borderAlpha),
                        topLeft = Offset(m.left + borderStrokePx / 2f, m.top + borderStrokePx / 2f),
                        size = Size(
                            (m.width - borderStrokePx).coerceAtLeast(1f),
                            (m.height - borderStrokePx).coerceAtLeast(1f),
                        ),
                        cornerRadius = CornerRadius(m.cornerPx, m.cornerPx),
                        style = Stroke(width = borderStrokePx),
                    )
                }
            },
    ) {
        // Clipped full-viewport inner monitor layer: NEVER resized, NEVER reflowed, pure 120fps draw-phase clip!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    val m = computeMorphMetrics()
                    if (m.p >= 0.999f) {
                        drawContent()
                    } else {
                        morphClipPath.rewind()
                        morphClipPath.addRoundRect(
                            RoundRect(
                                left = m.left,
                                top = m.top,
                                right = m.left + m.width,
                                bottom = m.top + m.height,
                                cornerRadius = CornerRadius(m.cornerPx, m.cornerPx),
                            ),
                        )
                        clipPath(morphClipPath) {
                            this@drawWithContent.drawContent()
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val m = computeMorphMetrics()
                        val contentAlpha = smoothstep(0.18f, 0.58f, m.p)
                        val contentScale = lerp(0.86f, 1f, 1f - (1f - m.p).pow(3))
                        alpha = contentAlpha
                        scaleX = contentScale
                        scaleY = contentScale
                        // Anchor gently toward the morphing card's center so content blooms directly out of the bubble!
                        translationX = (m.cx - fullW / 2f) * 0.35f
                        translationY = (m.cy - fullH / 2f) * 0.35f
                        transformOrigin = TransformOrigin.Center
                    },
            ) {
                content(onRequestClose)
            }

            // Neutral camera icon cross-dissolving smoothly out on expand & back in on shrink (100% draw-phase!)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoCamera,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(21.dp)
                        .graphicsLayer {
                            val m = computeMorphMetrics()
                            val iconAlpha = 1f - smoothstep(0f, 0.28f, m.p)
                            val iconScale = lerp(1f, 1.36f, (m.p / 0.36f).coerceIn(0f, 1f))
                            alpha = iconAlpha
                            scaleX = iconScale
                            scaleY = iconScale
                            translationX = m.cx - fullW / 2f
                            translationY = m.cy - fullH / 2f
                        },
                )
            }
        }
    }
}

private data class MorphFrameMetrics(
    val p: Float,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val cx: Float,
    val cy: Float,
    val cornerPx: Float,
)

private fun Context.findDockHostActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
