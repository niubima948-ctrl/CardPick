package com.cardpick.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
import com.cardpick.app.data.FocusPointDisplayMode
import com.cardpick.app.data.FocusPointInfo
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val FocusBreathEaseInOut = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)

internal data class ProjectedFocusBox(
    val center: Offset,
    val widthPx: Float,
    val heightPx: Float,
    val rotationDeg: Float
) {
    /**
     * Touch hit rect expanded to at least [minTouchTargetPx] (48dp) for effortless thumb tapping
     * while keeping the visual reticle compact and understated.
     */
    fun expandedHitRect(minTouchTargetPx: Float): Rect {
        val effW = max(widthPx, minTouchTargetPx)
        val effH = max(heightPx, minTouchTargetPx)
        return Rect(
            left = center.x - effW / 2f,
            top = center.y - effH / 2f,
            right = center.x + effW / 2f,
            bottom = center.y + effH / 2f
        )
    }
}

/**
 * Projects a display-oriented normalized focus point [FocusPointInfo] into exact container screen
 * coordinates, matching [ZoomablePhotoPage]'s 0.0px unrotatedFitted frame and 0° <-> 90° clockwise
 * rotation matrix with zero offset.
 */
internal fun projectFocusPointToScreen(
    focusPoint: FocusPointInfo,
    containerSize: IntSize,
    imageAspectRatio: Float,
    rotT: Float,
    scale: Float,
    offset: Offset,
    minBoxPx: Float,
    maxBoxPx: Float,
    defaultBoxPx: Float
): ProjectedFocusBox? {
    val cw = containerSize.width.toFloat()
    val ch = containerSize.height.toFloat()
    if (cw <= 1f || ch <= 1f || imageAspectRatio <= 0.05f) return null

    val uFitted = computeFocusFittedRect(cw, ch, imageAspectRatio)
    val rFitted = computeFocusFittedRect(cw, ch, 1f / imageAspectRatio)
    val clampedRotT = rotT.coerceIn(0f, 1f)
    val fillFactor = if (clampedRotT > 0.001f && uFitted.height > 1f) {
        lerpFloat(1f, rFitted.width / uFitted.height, clampedRotT)
    } else {
        1f
    }

    val uW = uFitted.width * fillFactor * scale
    val uH = uFitted.height * fillFactor * scale
    if (uW <= 1f || uH <= 1f) return null

    val cx = cw / 2f + offset.x
    val cy = ch / 2f + offset.y
    val curDeg = 90f * clampedRotT

    val lx = (focusPoint.normX - 0.5f) * uW
    val ly = (focusPoint.normY - 0.5f) * uH
    val rad = Math.toRadians(curDeg.toDouble())
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()

    val sx = cx + lx * cosA - ly * sinA
    val sy = cy + lx * sinA + ly * cosA

    val rawBoxW = if (focusPoint.normWidth > 0.005f) {
        (focusPoint.normWidth * uW).coerceIn(minBoxPx, maxBoxPx)
    } else {
        (min(uW, uH) * 0.052f).coerceIn(minBoxPx, defaultBoxPx)
    }
    val rawBoxH = if (focusPoint.normHeight > 0.005f) {
        (focusPoint.normHeight * uH).coerceIn(minBoxPx, maxBoxPx)
    } else {
        rawBoxW
    }

    return ProjectedFocusBox(
        center = Offset(sx, sy),
        widthPx = rawBoxW,
        heightPx = rawBoxH,
        rotationDeg = curDeg
    )
}

private data class FocusFittedRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

private fun computeFocusFittedRect(cw: Float, ch: Float, aspectRatio: Float): FocusFittedRect {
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
    return FocusFittedRect(
        left = (cw - fw) / 2f,
        top = (ch - fh) / 2f,
        width = fw,
        height = fh
    )
}

/**
 * Three-mode Sony playback focus point overlay styled in CardPick's Material 3 Expressive language:
 * compact floating rounded corner arcs (#F5F8FF for point AF, #A8C7FA Material You blue for Eye/Face AF)
 * with zero closed outer box and minimal visual obstruction.
 */
@Composable
internal fun FocusPointOverlay(
    photoKey: String,
    focusPoint: FocusPointInfo?,
    mode: FocusPointDisplayMode,
    isActivePage: Boolean,
    isZoomed: Boolean,
    suppressOverlay: Boolean,
    chromeRevealToken: Int,
    projectedBoxProvider: () -> ProjectedFocusBox?,
    overlayAlphaRef: FloatArray,
    modifier: Modifier = Modifier
) {
    val alphaAnim = remember(photoKey) { Animatable(0f) }
    val entryBreathInProgress = remember(photoKey) { BooleanArray(1) }

    // Primary visibility driver for OFF / ALWAYS / BREATHING entry
    // Writes to non-snapshot overlayAlphaRef so parent ZoomablePhotoPage NEVER recomposes during breathing.
    LaunchedEffect(photoKey, focusPoint, mode, isActivePage, isZoomed, suppressOverlay) {
        if (focusPoint == null || mode == FocusPointDisplayMode.OFF || !isActivePage || isZoomed || suppressOverlay) {
            entryBreathInProgress[0] = false
            if (alphaAnim.value > 0.001f) {
                alphaAnim.animateTo(0f, tween(durationMillis = 160, easing = FocusBreathEaseInOut)) {
                    overlayAlphaRef[0] = value
                }
            } else {
                overlayAlphaRef[0] = 0f
            }
            return@LaunchedEffect
        }

        when (mode) {
            FocusPointDisplayMode.OFF -> {
                entryBreathInProgress[0] = false
                alphaAnim.snapTo(0f)
                overlayAlphaRef[0] = 0f
            }
            FocusPointDisplayMode.ALWAYS -> {
                entryBreathInProgress[0] = false
                alphaAnim.animateTo(0.90f, tween(durationMillis = 220, easing = FocusBreathEaseInOut)) {
                    overlayAlphaRef[0] = value
                }
            }
            FocusPointDisplayMode.BREATHING -> {
                entryBreathInProgress[0] = true
                try {
                    // Soft dual-breath highlight on entry, then fade cleanly out
                    alphaAnim.animateTo(0.94f, tween(durationMillis = 260, easing = FocusBreathEaseInOut)) {
                        overlayAlphaRef[0] = value
                    }
                    alphaAnim.animateTo(0.40f, tween(durationMillis = 320, easing = FocusBreathEaseInOut)) {
                        overlayAlphaRef[0] = value
                    }
                    alphaAnim.animateTo(0.88f, tween(durationMillis = 300, easing = FocusBreathEaseInOut)) {
                        overlayAlphaRef[0] = value
                    }
                    alphaAnim.animateTo(0f, tween(durationMillis = 520, easing = FocusBreathEaseInOut)) {
                        overlayAlphaRef[0] = value
                    }
                } finally {
                    entryBreathInProgress[0] = false
                }
            }
        }
    }

    // Gentle single-breath cue when toolbar is revealed in BREATHING mode (never fights entry dual-breath)
    LaunchedEffect(chromeRevealToken) {
        if (chromeRevealToken <= 0) return@LaunchedEffect
        if (entryBreathInProgress[0]) return@LaunchedEffect
        if (focusPoint == null || mode != FocusPointDisplayMode.BREATHING || !isActivePage || isZoomed || suppressOverlay) {
            return@LaunchedEffect
        }
        alphaAnim.animateTo(0.86f, tween(durationMillis = 220, easing = FocusBreathEaseInOut)) {
            overlayAlphaRef[0] = value
        }
        alphaAnim.animateTo(0f, tween(durationMillis = 640, easing = FocusBreathEaseInOut)) {
            overlayAlphaRef[0] = value
        }
    }

    if (focusPoint == null || mode == FocusPointDisplayMode.OFF) return

    val density = LocalDensity.current
    val cornerPath = remember { Path() }
    val mainStroke = remember(density) {
        Stroke(
            width = with(density) { 1.75.dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    }
    val shadowStroke = remember(density) {
        Stroke(
            width = with(density) { 3.3.dp.toPx() },
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    }

    val cardPickColors = LocalCardPickColors.current
    val focusFaceEyeColor = cardPickColors.focusPointFaceEye
    val focusNormalColor = cardPickColors.focusPointNormal

    // All animated alpha + projected focus box reads happen inside the draw phase -> 0 recompositions
    Canvas(modifier = modifier.fillMaxSize()) {
        val curAlpha = alphaAnim.value.coerceIn(0f, 1f)
        if (curAlpha <= 0.005f) return@Canvas
        val projectedBox = projectedBoxProvider() ?: return@Canvas

        val boxW = projectedBox.widthPx
        val boxH = projectedBox.heightPx
        val halfW = boxW / 2f
        val halfH = boxH / 2f
        val left = projectedBox.center.x - halfW
        val top = projectedBox.center.y - halfH
        val right = left + boxW
        val bottom = top + boxH

        val minSide = min(boxW, boxH)
        val cornerRadius = (minSide * 0.24f).coerceIn(3.5.dp.toPx(), 6.5.dp.toPx())
        val armLen = (minSide * 0.30f).coerceIn(cornerRadius + 1.8.dp.toPx(), minSide * 0.38f)

        val primaryColor = if (focusPoint.isFaceOrEye) {
            focusFaceEyeColor.copy(alpha = curAlpha)
        } else {
            focusNormalColor.copy(alpha = curAlpha)
        }
        val shadowColor = Color.Black.copy(alpha = curAlpha * 0.42f)

        cornerPath.reset()
        // Top-left rounded arc
        cornerPath.moveTo(left, top + armLen)
        cornerPath.lineTo(left, top + cornerRadius)
        cornerPath.quadraticTo(left, top, left + cornerRadius, top)
        cornerPath.lineTo(left + armLen, top)

        // Top-right rounded arc
        cornerPath.moveTo(right - armLen, top)
        cornerPath.lineTo(right - cornerRadius, top)
        cornerPath.quadraticTo(right, top, right, top + cornerRadius)
        cornerPath.lineTo(right, top + armLen)

        // Bottom-left rounded arc
        cornerPath.moveTo(left, bottom - armLen)
        cornerPath.lineTo(left, bottom - cornerRadius)
        cornerPath.quadraticTo(left, bottom, left + cornerRadius, bottom)
        cornerPath.lineTo(left + armLen, bottom)

        // Bottom-right rounded arc
        cornerPath.moveTo(right - armLen, bottom)
        cornerPath.lineTo(right - cornerRadius, bottom)
        cornerPath.quadraticTo(right, bottom, right, bottom - cornerRadius)
        cornerPath.lineTo(right, bottom - armLen)

        rotate(degrees = projectedBox.rotationDeg, pivot = projectedBox.center) {
            // Soft outer contrast shadow for bright skies & highlights
            drawPath(
                path = cornerPath,
                color = shadowColor,
                style = shadowStroke
            )
            // Crisp floating rounded corner arcs
            drawPath(
                path = cornerPath,
                color = primaryColor,
                style = mainStroke
            )

            // Whisper-soft micro-dot only for Eye/Face AF to anchor catchlight without obstruction
            if (focusPoint.isFaceOrEye) {
                drawCircle(
                    color = shadowColor,
                    radius = 2.0.dp.toPx(),
                    center = projectedBox.center
                )
                drawCircle(
                    color = primaryColor.copy(alpha = curAlpha * 0.88f),
                    radius = 1.2.dp.toPx(),
                    center = projectedBox.center
                )
            }
        }
    }
}
