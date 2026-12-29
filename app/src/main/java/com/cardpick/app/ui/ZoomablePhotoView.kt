package com.cardpick.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as lerpFloat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cardpick.app.data.OtgImageQuality
import com.cardpick.app.data.OtgThumbRequest
import com.cardpick.app.data.OriginalLoadResult
import com.cardpick.app.data.OtgThumbnailLoader
import com.cardpick.app.data.FocusPointDisplayMode
import com.cardpick.app.data.PhotoMetadata
import com.cardpick.app.data.SdPhoto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow

private const val MAX_ZOOM_SCALE = 12f
private const val DOUBLE_TAP_ZOOM_SCALE = 3.2f
private const val REGION_DECODE_MIN_SCALE = 1.25f
private const val REGION_MAX_TILE_DIM = 2048
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

private data class FittedRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

private data class DecodedRegionTile(
    val bitmap: Bitmap,
    val normLeft: Float,
    val normTop: Float,
    val normRight: Float,
    val normBottom: Float,
    val decodedAtScale: Float
)

private data class ViewportSnapshot(
    val scale: Float,
    val offset: Offset,
    val isInteracting: Boolean
)

private class OriginalRegionDecoderSession(
    private val decoder: BitmapRegionDecoder,
    val rawWidth: Int,
    val rawHeight: Int,
    val rotationDegrees: Int
) {
    private val lock = Any()

    @Volatile
    private var closed = false

    val displayWidth: Int = if (rotationDegrees == 90 || rotationDegrees == 270) rawHeight else rawWidth
    val displayHeight: Int = if (rotationDegrees == 90 || rotationDegrees == 270) rawWidth else rawHeight

    fun decodeDisplayRegion(
        dLeft: Int,
        dTop: Int,
        dRight: Int,
        dBottom: Int
    ): Bitmap? {
        if (closed) return null
        val cl = dLeft.coerceIn(0, displayWidth)
        val ct = dTop.coerceIn(0, displayHeight)
        val cr = dRight.coerceIn(0, displayWidth)
        val cb = dBottom.coerceIn(0, displayHeight)
        if (cr - cl < 16 || cb - ct < 16) return null

        val rawRect = when (rotationDegrees) {
            90 -> Rect(ct, rawHeight - cr, cb, rawHeight - cl)
            180 -> Rect(rawWidth - cr, rawHeight - cb, rawWidth - cl, rawHeight - ct)
            270 -> Rect(rawWidth - cb, cl, rawWidth - ct, cr)
            else -> Rect(cl, ct, cr, cb)
        }
        rawRect.left = rawRect.left.coerceIn(0, rawWidth)
        rawRect.top = rawRect.top.coerceIn(0, rawHeight)
        rawRect.right = rawRect.right.coerceIn(0, rawWidth)
        rawRect.bottom = rawRect.bottom.coerceIn(0, rawHeight)
        if (rawRect.width() < 16 || rawRect.height() < 16) return null

        var sampleSize = 1
        val maxRegionDim = max(rawRect.width(), rawRect.height())
        while (maxRegionDim / (sampleSize * 2) >= REGION_MAX_TILE_DIM) {
            sampleSize *= 2
        }

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val rawBitmap = synchronized(lock) {
            if (closed) return null
            runCatching { decoder.decodeRegion(rawRect, opts) }.getOrNull()
        } ?: return null

        if (rotationDegrees == 0) return rawBitmap

        val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
        val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
        if (rotated !== rawBitmap) {
            rawBitmap.recycle()
        }
        return rotated
    }

    fun close() {
        synchronized(lock) {
            if (!closed) {
                closed = true
                runCatching { decoder.recycle() }
            }
        }
    }

    companion object {
        fun open(file: File): OriginalRegionDecoderSession? {
            if (!file.exists() || file.length() <= 0L) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val rotation = runCatching {
                ExifInterface(file.absolutePath).rotationDegrees
            }.getOrDefault(0)

            val decoder = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    BitmapRegionDecoder.newInstance(file.absolutePath)
                } else {
                    @Suppress("DEPRECATION")
                    BitmapRegionDecoder.newInstance(file.absolutePath, false)
                }
            }.getOrNull() ?: return null

            return OriginalRegionDecoderSession(
                decoder = decoder,
                rawWidth = bounds.outWidth,
                rawHeight = bounds.outHeight,
                rotationDegrees = rotation
            )
        }
    }
}

private fun snapNearStandardCameraAspect(aspect: Float): Float {
    if (aspect <= 0.1f) return 3f / 2f
    // Sony MPF previews (1616x1080 -> 1.4963) deviate by 0.25% from exact 3:2 (6000x4000 -> 1.5000)
    // due to 16px JPEG MCU alignment. Snapping preview aspect within 0.5% eliminates 1-2px jump on handoff.
    if (abs(aspect - 1.5f) / 1.5f < 0.005f) return 1.5f
    val portrait32 = 2f / 3f
    if (abs(aspect - portrait32) / portrait32 < 0.005f) return portrait32
    return aspect
}

private fun computeFittedRect(containerSize: IntSize, aspectRatio: Float): FittedRect {
    val cw = containerSize.width.toFloat()
    val ch = containerSize.height.toFloat()
    if (cw <= 0f || ch <= 0f || aspectRatio <= 0f) {
        return FittedRect(0f, 0f, cw, ch)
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
    return FittedRect(
        left = (cw - fw) / 2f,
        top = (ch - fh) / 2f,
        width = fw,
        height = fh
    )
}

private fun clampOffsetToBounds(
    rawOffset: Offset,
    scale: Float,
    containerSize: IntSize,
    aspectRatio: Float
): Offset {
    if (scale <= 1.001f || containerSize.width <= 0 || containerSize.height <= 0) {
        return Offset.Zero
    }
    val fitted = computeFittedRect(containerSize, aspectRatio)
    val maxX = ((fitted.width * scale - containerSize.width) / 2f).coerceAtLeast(0f)
    val maxY = ((fitted.height * scale - containerSize.height) / 2f).coerceAtLeast(0f)
    return Offset(
        x = rawOffset.x.coerceIn(-maxX, maxX),
        y = rawOffset.y.coerceIn(-maxY, maxY)
    )
}

@Composable
internal fun ZoomablePhotoPage(
    photo: SdPhoto,
    isActivePage: Boolean,
    otgLoader: ImageLoader?,
    wantOriginal: Boolean,
    rotateLandscapeInPortrait: Boolean,
    initialAspectRatio: Float = 3f / 2f,
    retryToken: Int,
    onRequestOriginal: () -> Unit,
    onOriginalProgress: (Int) -> Unit,
    onOriginalReady: () -> Unit,
    onOriginalFailed: (String) -> Unit,
    onZoomInteractionChanged: (Boolean) -> Unit,
    onSingleTap: () -> Unit = {},
    photoMetadata: PhotoMetadata? = null,
    focusPointDisplayMode: FocusPointDisplayMode = FocusPointDisplayMode.BREATHING,
    chromeRevealToken: Int = 0,
    suppressFocusOverlay: Boolean = false,
    forceRotate90: Boolean = false,
    externalSyncTransform: NormalizedTransform? = null,
    syncTransformVersion: Int = 0,
    animateExternalSync: Boolean = false,
    onLocalTransformChanged: ((NormalizedTransform) -> Unit)? = null,
    onAspectRatioResolved: ((Float) -> Unit)? = null,
    onFirstFrameReady: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isInspection = LocalInspectionMode.current
    val scope = rememberCoroutineScope()

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var imageAspectRatio by remember(photo.key) {
        mutableFloatStateOf(
            if (initialAspectRatio > 0.1f) snapNearStandardCameraAspect(initialAspectRatio) else 3f / 2f
        )
    }
    var hasMeasuredAspect by remember(photo.key) { mutableStateOf(false) }
    LaunchedEffect(photo.key, photoMetadata) {
        val meta = photoMetadata ?: return@LaunchedEffect
        if (!hasMeasuredAspect && meta.displayWidth > 0 && meta.displayHeight > 0) {
            imageAspectRatio = snapNearStandardCameraAspect(
                meta.displayWidth.toFloat() / meta.displayHeight.toFloat()
            )
            hasMeasuredAspect = true
        }
    }
    var scale by remember(photo.key) { mutableFloatStateOf(1f) }
    var offset by remember(photo.key) { mutableStateOf(Offset.Zero) }
    var isPinching by remember(photo.key) { mutableStateOf(false) }
    var isAnimating by remember(photo.key) { mutableStateOf(false) }
    var animJob by remember(photo.key) { mutableStateOf<Job?>(null) }

    val shouldRotate90 = forceRotate90 || (
        rotateLandscapeInPortrait &&
            containerSize.width > 0 &&
            containerSize.height > containerSize.width &&
            imageAspectRatio > 1.05f
        )

    val effectiveAspect = if (shouldRotate90) (1f / imageAspectRatio) else imageAspectRatio

    // Smooth 0° <-> 90° rotation progress: snap immediately on first layout (so Hero entry never double-rotates),
    // animate smoothly when user toggles rotation in-place.
    val rotationProgress = remember(photo.key) {
        Animatable(if (forceRotate90 || (rotateLandscapeInPortrait && imageAspectRatio > 1.05f)) 1f else 0f)
    }
    var hasSyncedInitialRotation by remember(photo.key) { mutableStateOf(false) }
    LaunchedEffect(containerSize, shouldRotate90, isActivePage) {
        if (containerSize.width <= 0 || containerSize.height <= 0) return@LaunchedEffect
        val target = if (shouldRotate90) 1f else 0f
        if (!hasSyncedInitialRotation || !isActivePage) {
            rotationProgress.snapTo(target)
            hasSyncedInitialRotation = true
        } else if (abs(rotationProgress.value - target) > 0.001f) {
            rotationProgress.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = 320, easing = EmphasizedDecelerate)
            )
        }
    }

    // Single-path original loading: cached file -> fast 3000px base bitmap + 1:1 region decoder
    var originalBaseBitmap by remember(photo.key) { mutableStateOf<Bitmap?>(null) }
    var regionSession by remember(photo.key) { mutableStateOf<OriginalRegionDecoderSession?>(null) }
    var regionTile by remember(photo.key) { mutableStateOf<DecodedRegionTile?>(null) }
    var lifecycleReloadToken by remember(photo.key) { mutableStateOf(0) }
    var reportedFirstFrame by remember(photo.key) { mutableStateOf(false) }
    val latestOnFirstFrameReady by rememberUpdatedState(onFirstFrameReady)

    fun notifyFirstFrameReady() {
        if (!reportedFirstFrame) {
            reportedFirstFrame = true
            latestOnFirstFrameReady?.invoke()
        }
    }

    LaunchedEffect(photo.key, originalBaseBitmap, isInspection) {
        if (isInspection || originalBaseBitmap != null) {
            notifyFirstFrameReady()
        }
    }

    // Reusable Paint & RectF so draw phase allocates zero objects per frame
    val bitmapPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
    val drawDestRect = remember { RectF() }

    // Derived booleans prevent full recomposition of ZoomablePhotoPage on every zoom/pan frame
    val isZoomedForPager by remember(photo.key) {
        derivedStateOf { scale > 1.02f || isPinching }
    }

    // Reset zoom cleanly when user swipes to another page or toggles landscape-in-portrait rotation
    LaunchedEffect(isActivePage, shouldRotate90) {
        if (!isActivePage) {
            animJob?.cancel()
            isAnimating = false
            scale = 1f
            offset = Offset.Zero
            isPinching = false
            regionTile = null
            // Release off-screen heavy original bitmap & native decoder after a short grace period
            // so rapid back-and-forth swiping stays smooth without leaking dozens of MB off-screen.
            delay(2_500L)
            regionSession?.close()
            regionSession = null
            originalBaseBitmap = null
        } else if (scale > 1.01f) {
            animJob?.cancel()
            regionTile = null
            val startScale = scale
            val startOffset = offset
            animJob = scope.launch {
                isAnimating = true
                try {
                    val resetAnim = Animatable(0f)
                    resetAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 260, easing = EmphasizedDecelerate)
                    ) {
                        val t = value
                        scale = lerpFloat(startScale, 1f, t)
                        offset = Offset(
                            x = lerpFloat(startOffset.x, 0f, t),
                            y = lerpFloat(startOffset.y, 0f, t)
                        )
                    }
                    scale = 1f
                    offset = Offset.Zero
                } finally {
                    isAnimating = false
                }
            }
        }
    }

    // Notify HorizontalPager only when zoomed boolean flips (never on every pixel moved)
    LaunchedEffect(isActivePage, isZoomedForPager) {
        if (isActivePage) {
            onZoomInteractionChanged(isZoomedForPager)
        }
    }

    // Single-path original loader: copies once over OTG (64KB buffer), opens BitmapRegionDecoder
    // immediately (~15ms), and decodes a fast 1/2-IDCT base bitmap (~80ms) with live progress & failure reporting.
    LaunchedEffect(photo.key, wantOriginal, retryToken, isActivePage, lifecycleReloadToken) {
        if (isInspection || !wantOriginal || !isActivePage) return@LaunchedEffect
        if (regionSession != null && originalBaseBitmap != null) {
            onOriginalReady()
            return@LaunchedEffect
        }

        val loadResult = OtgThumbnailLoader.ensureOriginalCached(context, photo) { pct ->
            scope.launch(Dispatchers.Main.immediate) {
                onOriginalProgress(pct)
            }
        }

        val cachedFile = when (loadResult) {
            is OriginalLoadResult.Success -> loadResult.file
            is OriginalLoadResult.Failed -> {
                onOriginalFailed(loadResult.reason)
                return@LaunchedEffect
            }
        }

        var decodedAny = false

        // Open BitmapRegionDecoder first (~15ms) so 1:1 zooming works immediately
        if (regionSession == null) {
            var pendingSession: OriginalRegionDecoderSession? = null
            try {
                withContext(Dispatchers.IO) {
                    val session = OriginalRegionDecoderSession.open(cachedFile)
                    if (session != null) {
                        if (isActive) {
                            pendingSession = session
                        } else {
                            session.close()
                        }
                    }
                }
                val opened = pendingSession
                if (opened != null && isActive && regionSession == null) {
                    pendingSession = null
                    regionSession = opened
                    if (opened.displayWidth > 0 && opened.displayHeight > 0) {
                        imageAspectRatio = opened.displayWidth.toFloat() / opened.displayHeight.toFloat()
                        hasMeasuredAspect = true
                    }
                    decodedAny = true
                    onOriginalReady()
                }
            } finally {
                pendingSession?.close()
            }
        } else {
            decodedAny = true
        }

        // Decode crisp 3000px base bitmap (~80ms via libjpeg-turbo 1/2 IDCT)
        if (originalBaseBitmap == null) {
            val fastBase = withContext(Dispatchers.IO) {
                OtgThumbnailLoader.decodeFastBaseBitmap(cachedFile)
            }
            if (fastBase != null) {
                originalBaseBitmap = fastBase
                if (regionSession == null && fastBase.width > 0 && fastBase.height > 0) {
                    imageAspectRatio = fastBase.width.toFloat() / fastBase.height.toFloat()
                    hasMeasuredAspect = true
                }
                decodedAny = true
                onOriginalReady()
            }
        } else {
            decodedAny = true
        }

        if (!decodedAny) {
            if (cachedFile.absolutePath.startsWith(context.cacheDir.absolutePath)) {
                runCatching { cachedFile.delete() }
            }
            onOriginalFailed(context.getString(com.cardpick.app.R.string.original_decode_failed))
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(photo.key, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                regionSession?.close()
                regionSession = null
                regionTile = null
                originalBaseBitmap = null
            } else if (event == Lifecycle.Event.ON_START && regionSession == null && originalBaseBitmap == null) {
                lifecycleReloadToken += 1
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            regionSession?.close()
            regionSession = null
            regionTile = null
            originalBaseBitmap = null
        }
    }

    // Smart 1:1 tile decoding via snapshotFlow (supports both normal and 90° rotated landscape-in-portrait):
    LaunchedEffect(regionSession, containerSize, effectiveAspect, shouldRotate90, isActivePage) {
        val session = regionSession
        if (!isActivePage || session == null || containerSize.width <= 0 || containerSize.height <= 0) {
            return@LaunchedEffect
        }

        snapshotFlow {
            ViewportSnapshot(
                scale = scale,
                offset = offset,
                isInteracting = isAnimating || isPinching
            )
        }.collectLatest { snap ->
            if (snap.scale < REGION_DECODE_MIN_SCALE) {
                if (snap.scale < 1.1f && regionTile != null) {
                    regionTile = null
                }
                return@collectLatest
            }
            if (snap.isInteracting) {
                return@collectLatest
            }

            val fitted = computeFittedRect(containerSize, effectiveAspect)
            if (fitted.width <= 0f || fitted.height <= 0f) return@collectLatest

            val cx = containerSize.width / 2f
            val cy = containerSize.height / 2f

            val visLayoutLeft = (0f - cx - snap.offset.x) / snap.scale + cx
            val visLayoutRight = (containerSize.width - cx - snap.offset.x) / snap.scale + cx
            val visLayoutTop = (0f - cy - snap.offset.y) / snap.scale + cy
            val visLayoutBottom = (containerSize.height - cy - snap.offset.y) / snap.scale + cy

            val dispNormLeft = ((visLayoutLeft - fitted.left) / fitted.width).coerceIn(0f, 1f)
            val dispNormRight = ((visLayoutRight - fitted.left) / fitted.width).coerceIn(0f, 1f)
            val dispNormTop = ((visLayoutTop - fitted.top) / fitted.height).coerceIn(0f, 1f)
            val dispNormBottom = ((visLayoutBottom - fitted.top) / fitted.height).coerceIn(0f, 1f)

            // Inverse-map screen normalized rect to unrotated image normalized rect under 90° CW rotation:
            // origX = rotY, origY = 1 - rotX
            val visNormLeft: Float
            val visNormRight: Float
            val visNormTop: Float
            val visNormBottom: Float
            if (shouldRotate90) {
                visNormLeft = dispNormTop
                visNormRight = dispNormBottom
                visNormTop = (1f - dispNormRight).coerceIn(0f, 1f)
                visNormBottom = (1f - dispNormLeft).coerceIn(0f, 1f)
            } else {
                visNormLeft = dispNormLeft
                visNormRight = dispNormRight
                visNormTop = dispNormTop
                visNormBottom = dispNormBottom
            }

            if (visNormRight - visNormLeft <= 0.005f || visNormBottom - visNormTop <= 0.005f) {
                return@collectLatest
            }

            val existing = regionTile
            if (existing != null) {
                val padX = (visNormRight - visNormLeft) * 0.08f
                val padY = (visNormBottom - visNormTop) * 0.08f
                val coveredLeft = existing.normLeft <= (visNormLeft - padX).coerceAtLeast(0f)
                val coveredRight = existing.normRight >= (visNormRight + padX).coerceAtMost(1f)
                val coveredTop = existing.normTop <= (visNormTop - padY).coerceAtLeast(0f)
                val coveredBottom = existing.normBottom >= (visNormBottom + padY).coerceAtMost(1f)
                val scaleRatio = snap.scale / existing.decodedAtScale
                val scaleClose = scaleRatio in 0.78f..1.28f
                if (coveredLeft && coveredRight && coveredTop && coveredBottom && scaleClose) {
                    return@collectLatest
                }
            }

            delay(45L)

            val visNormW = visNormRight - visNormLeft
            val visNormH = visNormBottom - visNormTop
            val overscanX = visNormW * 0.50f
            val overscanY = visNormH * 0.50f

            val nLeft = (visNormLeft - overscanX).coerceIn(0f, 1f)
            val nRight = (visNormRight + overscanX).coerceIn(0f, 1f)
            val nTop = (visNormTop - overscanY).coerceIn(0f, 1f)
            val nBottom = (visNormBottom + overscanY).coerceIn(0f, 1f)

            val dLeft = floor(nLeft * session.displayWidth).toInt().coerceIn(0, session.displayWidth)
            val dRight = ceil(nRight * session.displayWidth).toInt().coerceIn(0, session.displayWidth)
            val dTop = floor(nTop * session.displayHeight).toInt().coerceIn(0, session.displayHeight)
            val dBottom = ceil(nBottom * session.displayHeight).toInt().coerceIn(0, session.displayHeight)

            val decoded = withContext(Dispatchers.IO) {
                session.decodeDisplayRegion(dLeft, dTop, dRight, dBottom)
            } ?: return@collectLatest

            regionTile = DecodedRegionTile(
                bitmap = decoded,
                normLeft = dLeft.toFloat() / session.displayWidth,
                normTop = dTop.toFloat() / session.displayHeight,
                normRight = dRight.toFloat() / session.displayWidth,
                normBottom = dBottom.toFloat() / session.displayHeight,
                decodedAtScale = snap.scale
            )
        }
    }

    val focusAlphaRef = remember(photo.key) { FloatArray(1) }
    val minFocusBoxPx = with(density) { 18.dp.toPx() }
    val maxFocusBoxPx = with(density) { 44.dp.toPx() }
    val defaultFocusBoxPx = with(density) { 26.dp.toPx() }
    val minFocusTouchPx = with(density) { 48.dp.toPx() }

    // Lazy provider evaluated ONLY in FocusPointOverlay draw phase or onTap event -> 0 recompositions on zoom/pan/rotate
    val projectedFocusBoxProvider: () -> ProjectedFocusBox? = remember(
        photoMetadata?.focusPoint,
        containerSize,
        imageAspectRatio,
        minFocusBoxPx,
        maxFocusBoxPx,
        defaultFocusBoxPx
    ) {
        val fp = photoMetadata?.focusPoint
        if (fp == null) {
            { null }
        } else {
            {
                projectFocusPointToScreen(
                    focusPoint = fp,
                    containerSize = containerSize,
                    imageAspectRatio = imageAspectRatio,
                    rotT = rotationProgress.value,
                    scale = scale,
                    offset = offset,
                    minBoxPx = minFocusBoxPx,
                    maxBoxPx = maxFocusBoxPx,
                    defaultBoxPx = defaultFocusBoxPx
                )
            }
        }
    }

    val latestProjectedFocusProvider by rememberUpdatedState(projectedFocusBoxProvider)
    val latestFocusMode by rememberUpdatedState(focusPointDisplayMode)
    val latestMetadata by rememberUpdatedState(photoMetadata)
    val latestWantOriginal by rememberUpdatedState(wantOriginal)
    val latestRegionSession by rememberUpdatedState(regionSession)
    val latestShouldRotate90 by rememberUpdatedState(shouldRotate90)
    val latestImageAspect by rememberUpdatedState(imageAspectRatio)
    val latestSuppressFocus by rememberUpdatedState(suppressFocusOverlay)
    val latestExternalSyncTransform by rememberUpdatedState(externalSyncTransform)
    val latestAnimateExternalSync by rememberUpdatedState(animateExternalSync)
    val latestOnLocalTransformChanged by rememberUpdatedState(onLocalTransformChanged)
    val latestOnAspectRatioResolved by rememberUpdatedState(onAspectRatioResolved)

    LaunchedEffect(imageAspectRatio, hasMeasuredAspect) {
        if (hasMeasuredAspect) {
            latestOnAspectRatioResolved?.invoke(imageAspectRatio)
        }
    }

    fun emitLocalTransform(curScale: Float, curOffset: Offset) {
        val cb = latestOnLocalTransformChanged ?: return
        val fitted = computeFittedRect(containerSize, effectiveAspect)
        cb(
            CompareSyncMath.toNormalized(
                scale = curScale,
                offsetPxX = curOffset.x,
                offsetPxY = curOffset.y,
                fittedWidthPx = fitted.width,
                fittedHeightPx = fitted.height
            )
        )
    }

    LaunchedEffect(syncTransformVersion) {
        if (syncTransformVersion <= 0) return@LaunchedEffect
        val ext = latestExternalSyncTransform ?: return@LaunchedEffect
        if (containerSize.width <= 0 || containerSize.height <= 0) return@LaunchedEffect
        animJob?.cancel()
        val fitted = computeFittedRect(containerSize, effectiveAspect)
        val targetScale = ext.scale.coerceIn(1f, MAX_ZOOM_SCALE)
        val rawOffset = Offset(
            x = ext.normPanX * fitted.width,
            y = ext.normPanY * fitted.height
        )
        val clampedTarget = clampOffsetToBounds(rawOffset, targetScale, containerSize, effectiveAspect)
        if (targetScale > 1.05f && !latestWantOriginal) {
            onRequestOriginal()
        }
        if (latestAnimateExternalSync) {
            val startScale = scale
            val startOffset = offset
            animJob = scope.launch {
                isAnimating = true
                try {
                    val progress = Animatable(0f)
                    progress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 260, easing = EmphasizedDecelerate)
                    ) {
                        val t = value
                        val curScale = startScale * (targetScale / startScale).pow(t)
                        val scaleSpan = targetScale - startScale
                        val offsetFrac = if (abs(scaleSpan) > 0.001f) {
                            ((curScale - startScale) / scaleSpan).coerceIn(0f, 1f)
                        } else {
                            t
                        }
                        val curOffset = Offset(
                            x = startOffset.x + (clampedTarget.x - startOffset.x) * offsetFrac,
                            y = startOffset.y + (clampedTarget.y - startOffset.y) * offsetFrac
                        )
                        scale = curScale
                        offset = clampOffsetToBounds(curOffset, curScale, containerSize, effectiveAspect)
                    }
                } finally {
                    isAnimating = false
                }
            }
        } else {
            isAnimating = false
            scale = targetScale
            offset = clampedTarget
        }
    }

    fun animateZoomTo(targetScale: Float, targetOffset: Offset, durationMs: Int = 260) {
        animJob?.cancel()
        val startScale = scale
        val startOffset = offset
        animJob = scope.launch {
            isAnimating = true
            try {
                val progress = Animatable(0f)
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = durationMs, easing = EmphasizedDecelerate)
                ) {
                    val t = value
                    val curScale = startScale * (targetScale / startScale).pow(t)
                    val scaleSpan = targetScale - startScale
                    val offsetFrac = if (abs(scaleSpan) > 0.001f) {
                        ((curScale - startScale) / scaleSpan).coerceIn(0f, 1f)
                    } else {
                        t
                    }
                    val curOffset = Offset(
                        x = startOffset.x + (targetOffset.x - startOffset.x) * offsetFrac,
                        y = startOffset.y + (targetOffset.y - startOffset.y) * offsetFrac
                    )
                    val clamped = clampOffsetToBounds(curOffset, curScale, containerSize, effectiveAspect)
                    scale = curScale
                    offset = clamped
                    emitLocalTransform(curScale, clamped)
                }
            } finally {
                isAnimating = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { containerSize = it }
            .pointerInput(photo.key, effectiveAspect) {
                detectTapGestures(
                    onTap = { tapPosition ->
                        val box = latestProjectedFocusProvider()
                        val canTapFocus = latestFocusMode != FocusPointDisplayMode.OFF &&
                            !latestSuppressFocus &&
                            scale <= 1.05f &&
                            focusAlphaRef[0] > 0.06f &&
                            box != null &&
                            box.expandedHitRect(minFocusTouchPx).contains(tapPosition)

                        if (canTapFocus) {
                            val uFitted = computeFittedRect(containerSize, latestImageAspect)
                            val rFitted = computeFittedRect(containerSize, 1f / latestImageAspect)
                            val fillFactor = if (latestShouldRotate90 && uFitted.height > 1f) {
                                rFitted.width / uFitted.height
                            } else {
                                1f
                            }
                            val rendered1xW = (uFitted.width * fillFactor).coerceAtLeast(1f)
                            val origDisplayW = latestRegionSession?.displayWidth?.takeIf { it > 0 }
                                ?: latestMetadata?.displayWidth?.takeIf { it > 0 }
                                ?: 6000
                            val targetScale = (origDisplayW.toFloat() / rendered1xW).coerceIn(2.6f, MAX_ZOOM_SCALE)
                            val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                            val focusFromCenter = box.center - center
                            val rawTarget = -focusFromCenter * targetScale
                            val targetOffset = clampOffsetToBounds(rawTarget, targetScale, containerSize, effectiveAspect)
                            if (!latestWantOriginal) {
                                onRequestOriginal()
                            }
                            animateZoomTo(targetScale = targetScale, targetOffset = targetOffset, durationMs = 280)
                        } else {
                            onSingleTap()
                        }
                    },
                    onDoubleTap = { tapPosition ->
                        animJob?.cancel()
                        val startScale = scale
                        val startOffset = offset
                        val zoomingIn = startScale <= 1.05f
                        val targetScale = if (zoomingIn) DOUBLE_TAP_ZOOM_SCALE else 1f
                        val targetOffset = if (zoomingIn) {
                            val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                            val focusFromCenter = tapPosition - center
                            val rawTarget = -focusFromCenter * (targetScale - 1f)
                            clampOffsetToBounds(rawTarget, targetScale, containerSize, effectiveAspect)
                        } else {
                            Offset.Zero
                        }
                        if (zoomingIn && !latestWantOriginal) {
                            onRequestOriginal()
                        }

                        animJob = scope.launch {
                            isAnimating = true
                            try {
                                val progress = Animatable(0f)
                                progress.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = 260, easing = EmphasizedDecelerate)
                                ) {
                                    val t = value
                                    val curScale = startScale * (targetScale / startScale).pow(t)
                                    val scaleSpan = targetScale - startScale
                                    val offsetFrac = if (abs(scaleSpan) > 0.001f) {
                                        ((curScale - startScale) / scaleSpan).coerceIn(0f, 1f)
                                    } else {
                                        t
                                    }
                                    val curOffset = Offset(
                                        x = startOffset.x + (targetOffset.x - startOffset.x) * offsetFrac,
                                        y = startOffset.y + (targetOffset.y - startOffset.y) * offsetFrac
                                    )
                                    val clamped = clampOffsetToBounds(curOffset, curScale, containerSize, effectiveAspect)
                                    scale = curScale
                                    offset = clamped
                                    emitLocalTransform(curScale, clamped)
                                }
                            } finally {
                                isAnimating = false
                            }
                        }
                    }
                )
            }
            .pointerInput(photo.key, effectiveAspect) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var wasMultiTouch = false
                    var didPan = false
                    try {
                        do {
                            val event = awaitPointerEvent()
                            val pressedCount = event.changes.count { it.pressed }

                            if (pressedCount >= 2) {
                                if (animJob?.isActive == true) {
                                    animJob?.cancel()
                                    isAnimating = false
                                }
                                if (!latestWantOriginal) {
                                    onRequestOriginal()
                                }
                                wasMultiTouch = true
                                isPinching = true

                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = false)

                                val oldScale = scale
                                val newScale = (oldScale * zoomChange).coerceIn(1f, MAX_ZOOM_SCALE)
                                val scaleFactor = if (oldScale > 0f) newScale / oldScale else 1f
                                val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                                val focusFromCenter = if (centroid != Offset.Unspecified) {
                                    centroid - center
                                } else {
                                    Offset.Zero
                                }

                                val rawOffset = (offset - focusFromCenter) * scaleFactor + focusFromCenter + panChange
                                val clamped = clampOffsetToBounds(rawOffset, newScale, containerSize, effectiveAspect)
                                scale = newScale
                                offset = clamped
                                emitLocalTransform(newScale, clamped)
                                event.changes.forEach { it.consume() }
                            } else if (wasMultiTouch) {
                                event.changes.forEach { it.consume() }
                            } else if (scale > 1.02f && !isAnimating) {
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    didPan = true
                                    val clamped = clampOffsetToBounds(
                                        offset + panChange,
                                        scale,
                                        containerSize,
                                        effectiveAspect
                                    )
                                    offset = clamped
                                    emitLocalTransform(scale, clamped)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        isPinching = false
                        if ((wasMultiTouch || didPan) && !isAnimating) {
                            if (scale <= 1.01f) {
                                scale = 1f
                                offset = Offset.Zero
                                emitLocalTransform(1f, Offset.Zero)
                            } else {
                                val clamped = clampOffsetToBounds(offset, scale, containerSize, effectiveAspect)
                                offset = clamped
                                emitLocalTransform(scale, clamped)
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val unrotatedFitted = computeFittedRect(containerSize, imageAspectRatio)
        val rotatedFitted = computeFittedRect(containerSize, 1f / imageAspectRatio)
        val targetRotateFillScale = if (shouldRotate90 && unrotatedFitted.height > 1f) {
            rotatedFitted.width / unrotatedFitted.height
        } else {
            1f
        }

        val previewBoxMod = if (containerSize.width > 0 && containerSize.height > 0 &&
            unrotatedFitted.width > 1f && unrotatedFitted.height > 1f
        ) {
            with(density) {
                Modifier.size(
                    width = unrotatedFitted.width.toDp(),
                    height = unrotatedFitted.height.toDp()
                )
            }
        } else {
            Modifier.fillMaxSize()
        }

        // All frame-rate transform reads (rotationProgress, scale, offset) live strictly in graphicsLayer
        val transformMod = previewBoxMod.graphicsLayer {
            val rotT = rotationProgress.value.coerceIn(0f, 1f)
            val currentRotateFillScale = lerpFloat(1f, targetRotateFillScale, rotT)
            val currentRotDeg = 90f * rotT
            scaleX = scale * currentRotateFillScale
            scaleY = scale * currentRotateFillScale
            rotationZ = currentRotDeg
            translationX = offset.x
            translationY = offset.y
        }

        if (isInspection) {
            PreviewSamplePhotoArt(
                photo = photo,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 2f)
            )
            return@Box
        }

        val activeLoader = otgLoader ?: return@Box
        // Sony MPF previews (1616x1080) encode the full 3:2 sensor FOV squeezed by 0.25% to hit 16px MCU alignment.
        // Using FillBounds once orientation matches unrotatedFitted eliminates the 1-2px horizontal/vertical shrink on handoff.
        var thumbIntrinsicAspect by remember(photo.key) { mutableFloatStateOf(0f) }
        var previewIntrinsicAspect by remember(photo.key) { mutableFloatStateOf(0f) }
        val thumbScale = if (thumbIntrinsicAspect > 0.1f &&
            abs(thumbIntrinsicAspect - imageAspectRatio) / imageAspectRatio < 0.03f
        ) ContentScale.FillBounds else ContentScale.Crop
        val previewScale = if (previewIntrinsicAspect > 0.1f &&
            abs(previewIntrinsicAspect - imageAspectRatio) / imageAspectRatio < 0.03f
        ) ContentScale.FillBounds else ContentScale.Crop

        val thumbRequest = remember(context, photo.key, photo.lastModified) {
            ImageRequest.Builder(context)
                .data(OtgThumbRequest(photo, OtgImageQuality.GRID_THUMB))
                .crossfade(false)
                .build()
        }
        val previewRequest = remember(context, photo.key, photo.lastModified) {
            ImageRequest.Builder(context)
                .data(OtgThumbRequest(photo, OtgImageQuality.FULL_PREVIEW))
                .crossfade(false)
                .build()
        }

        // Layer 0: Instant already-cached GRID_THUMB fallback pinned to exact unrotatedFitted frame
        AsyncImage(
            model = thumbRequest,
            imageLoader = activeLoader,
            contentDescription = null,
            contentScale = thumbScale,
            onSuccess = { state ->
                val d = state.result.drawable
                if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                    val rawAspect = d.intrinsicWidth.toFloat() / d.intrinsicHeight.toFloat()
                    thumbIntrinsicAspect = rawAspect
                    if (regionSession == null && previewIntrinsicAspect <= 0.1f) {
                        imageAspectRatio = snapNearStandardCameraAspect(rawAspect)
                        hasMeasuredAspect = true
                    }
                }
                notifyFirstFrameReady()
            },
            modifier = transformMod
        )

        // Layer 1: Urgent-priority 1616x1080 MPF HD preview pinned to exact unrotatedFitted frame
        // (FillBounds matches Canvas drawDestRect 1:1 -> 0.0px shift on both horizontal & vertical axes)
        AsyncImage(
            model = previewRequest,
            imageLoader = activeLoader,
            contentDescription = photo.name,
            contentScale = previewScale,
            onSuccess = { state ->
                val d = state.result.drawable
                if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                    val rawAspect = d.intrinsicWidth.toFloat() / d.intrinsicHeight.toFloat()
                    previewIntrinsicAspect = rawAspect
                    if (regionSession == null) {
                        imageAspectRatio = snapNearStandardCameraAspect(rawAspect)
                        hasMeasuredAspect = true
                    }
                }
                notifyFirstFrameReady()
            },
            modifier = transformMod
        )

        // Layer 2 & Layer 3: Sub-pixel exact Float RectF rendering in screen coordinates
        // Unified rotation/scale math guarantees 100% alignment across 0° -> 90° transitions
        val baseBmp = originalBaseBitmap
        val tile = regionTile
        if (baseBmp != null || tile != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cw = size.width
                val ch = size.height
                if (cw <= 0f || ch <= 0f) return@Canvas

                val curScale = scale
                val curOffset = offset
                val curRotT = rotationProgress.value.coerceIn(0f, 1f)
                val curDeg = 90f * curRotT
                val uFitted = computeFittedRect(IntSize(cw.toInt(), ch.toInt()), imageAspectRatio)
                val rFitted = computeFittedRect(IntSize(cw.toInt(), ch.toInt()), 1f / imageAspectRatio)
                val fillFactor = if (curRotT > 0.001f && uFitted.height > 1f) {
                    lerpFloat(1f, rFitted.width / uFitted.height, curRotT)
                } else {
                    1f
                }

                val cx = cw / 2f + curOffset.x
                val cy = ch / 2f + curOffset.y
                val uW = uFitted.width * fillFactor * curScale
                val uH = uFitted.height * fillFactor * curScale
                val isRotating = curRotT in 0.005f..0.995f

                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    nc.save()
                    nc.translate(cx, cy)
                    if (curDeg != 0f) {
                        nc.rotate(curDeg)
                    }

                    if (baseBmp != null && !baseBmp.isRecycled) {
                        drawDestRect.set(-uW / 2f, -uH / 2f, uW / 2f, uH / 2f)
                        nc.drawBitmap(baseBmp, null, drawDestRect, bitmapPaint)
                    }

                    if (!isRotating && tile != null && !tile.bitmap.isRecycled && curScale >= REGION_DECODE_MIN_SCALE) {
                        val tLeft = -uW / 2f + tile.normLeft * uW
                        val tTop = -uH / 2f + tile.normTop * uH
                        val tRight = -uW / 2f + tile.normRight * uW
                        val tBottom = -uH / 2f + tile.normBottom * uH
                        drawDestRect.set(tLeft, tTop, tRight, tBottom)
                        nc.drawBitmap(tile.bitmap, null, drawDestRect, bitmapPaint)
                    }

                    nc.restore()
                }
            }
        }

        // Sony playback focus point reticle (zero-offset across 0° <-> 90° and MPF -> Original)
        FocusPointOverlay(
            photoKey = photo.key,
            focusPoint = photoMetadata?.focusPoint,
            mode = focusPointDisplayMode,
            isActivePage = isActivePage,
            isZoomed = isZoomedForPager,
            suppressOverlay = suppressFocusOverlay,
            chromeRevealToken = chromeRevealToken,
            projectedBoxProvider = projectedFocusBoxProvider,
            overlayAlphaRef = focusAlphaRef
        )
    }
}
