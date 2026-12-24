package com.cardpick.app.ui

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cardpick.app.R
import com.cardpick.app.data.LookBrand
import com.cardpick.app.data.OtgImageQuality
import com.cardpick.app.data.OtgThumbRequest
import com.cardpick.app.data.SdPhoto
import com.cardpick.app.data.WatermarkComposeShadowParams
import com.cardpick.app.data.WatermarkDisplayInfo
import com.cardpick.app.data.WatermarkExportMode
import com.cardpick.app.data.WatermarkExportResolution
import com.cardpick.app.data.WatermarkInfoBuilder
import com.cardpick.app.data.WatermarkLookNameLanguage
import com.cardpick.app.data.WatermarkRenderPolicy
import com.cardpick.app.data.WatermarkStyle
import com.cardpick.app.data.logoDrawableResOrNull
import java.util.Locale
import kotlin.math.roundToInt

private val GallerySerifItalicFamily = FontFamily(
    Font(R.font.gallery_serif_italic, FontWeight.Normal, FontStyle.Italic)
)

@Composable
private fun rememberWatermarkTextShadow(
    params: WatermarkComposeShadowParams?
): Shadow? {
    if (params == null) return null
    val density = LocalDensity.current
    return remember(params, density) {
        with(density) {
            Shadow(
                color = Color.Black.copy(alpha = params.alpha),
                offset = Offset(0f, params.offsetYDp.dp.toPx()),
                blurRadius = params.textBlurRadiusDp.dp.toPx()
            )
        }
    }
}

private fun ambientScrimBrush(): Brush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.00f to Color(0xFF0B0D12).copy(alpha = WatermarkRenderPolicy.AMBIENT_SCRIM_TOP_ALPHA),
        WatermarkRenderPolicy.AMBIENT_SCRIM_MID_STOP to Color(0xFF0B0D12).copy(alpha = WatermarkRenderPolicy.AMBIENT_SCRIM_MID_ALPHA),
        1.00f to Color(0xFF0B0D12).copy(alpha = WatermarkRenderPolicy.AMBIENT_SCRIM_BOTTOM_ALPHA)
    )
)

@Composable
fun BrandLogoMark(
    brand: LookBrand,
    baseHeight: Dp,
    tint: Color,
    modifier: Modifier = Modifier,
    shadow: WatermarkComposeShadowParams? = null
) {
    val resId = brand.logoDrawableResOrNull()
    if (resId != null) {
        val logoHeight = baseHeight * brand.opticalScale
        val painter = painterResource(id = resId)
        val foregroundFilter = if (brand.hasFixedColors) null else ColorFilter.tint(tint)
        if (shadow != null) {
            val isApi31Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val shadowAlpha = if (isApi31Plus) shadow.alpha else shadow.api29FallbackAlpha
            val shadowFilter = ColorFilter.tint(Color.Black.copy(alpha = shadowAlpha))
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier
            ) {
                Image(
                    painter = painter,
                    contentDescription = null,
                    contentScale = ContentScale.FillHeight,
                    colorFilter = shadowFilter,
                    modifier = Modifier
                        .height(logoHeight)
                        .offset(y = shadow.offsetYDp.dp)
                        .then(
                            if (isApi31Plus) {
                                Modifier.blur(
                                    radius = shadow.blurRadiusDp.dp,
                                    edgeTreatment = BlurredEdgeTreatment.Unbounded
                                )
                            } else {
                                Modifier
                            }
                        )
                )
                Image(
                    painter = painter,
                    contentDescription = brand.displayName,
                    contentScale = ContentScale.FillHeight,
                    colorFilter = foregroundFilter,
                    modifier = Modifier.height(logoHeight)
                )
            }
        } else {
            Image(
                painter = painter,
                contentDescription = brand.displayName,
                contentScale = ContentScale.FillHeight,
                colorFilter = foregroundFilter,
                modifier = modifier.height(logoHeight)
            )
        }
    } else {
        Text(
            text = brand.displayName,
            color = tint,
            fontSize = (baseHeight.value * 0.85f).sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            maxLines = 1,
            modifier = modifier
        )
    }
}

/**
 * HUD-level top-left minimal filter pill (shown ONLY for `MINIMAL_PILL` when an active filter
 * is matched; hidden completely on Stock / >4h photos and while zoomed in).
 */
@Composable
fun FullScreenWatermarkOverlay(
    style: WatermarkStyle,
    info: WatermarkDisplayInfo?,
    isZoomed: Boolean,
    modifier: Modifier = Modifier
) {
    if (style != WatermarkStyle.MINIMAL_PILL || info == null || !info.isFilterMatch) return

    val overlayAlpha = animateFloatAsState(
        targetValue = if (isZoomed) 0f else 1f,
        animationSpec = tween(durationMillis = 180),
        label = "watermarkPillZoomFade"
    )
    val shouldDrawOverlay by remember(isZoomed) {
        derivedStateOf { !isZoomed || overlayAlpha.value > 0.01f }
    }
    if (!shouldDrawOverlay) return

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = overlayAlpha.value.coerceIn(0f, 1f)
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 14.dp, top = 66.dp)
                .clip(CircleShape)
                .background(Color(0x9E14161B))
                .border(0.75.dp, Color(0x2EFFFFFF), CircleShape)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            if (WatermarkRenderPolicy.shouldShowBrandMark(info.brand, WatermarkStyle.MINIMAL_PILL)) {
                BrandLogoMark(
                    brand = info.brand,
                    baseHeight = 11.dp,
                    tint = Color.White
                )
            }
            if (WatermarkRenderPolicy.shouldShowBrandDivider(info.brand, WatermarkStyle.MINIMAL_PILL)) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(9.5.dp)
                        .background(Color(0x48FFFFFF))
                )
            }
            Text(
                text = info.title,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.25.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun framedWatermarkPhotoCornerDp(style: WatermarkStyle): Dp = when (style) {
    WatermarkStyle.AMBIENT_FRAME -> 14.dp
    else -> 0.dp
}

/**
 * Analytically mirrors the inset photo frame inside `GALLERY_FRAME` / `AMBIENT_FRAME` so
 * Hero open transitions can fly directly to the final inset rectangle without a pause or pop.
 */
internal fun computeFramedWatermarkPhotoRect(
    style: WatermarkStyle,
    rootSize: IntSize,
    statusBarTopPx: Float,
    navBarBottomPx: Float,
    density: Density,
    safeAspect: Float,
    hasGalleryExif: Boolean = true
): Rect? {
    if (rootSize.width <= 0 || rootSize.height <= 0) return null
    val aspect = safeAspect.coerceIn(0.42f, 2.45f)
    val rootW = rootSize.width.toFloat()
    val rootH = rootSize.height.toFloat()
    return with(density) {
        when (style) {
            WatermarkStyle.GALLERY_FRAME -> {
                val outerHPad = 16.dp.toPx() * 2f
                val innerHPad = 13.dp.toPx() * 2f
                val availW = (rootW - outerHPad - innerHPad).coerceAtLeast(48f)
                val availH = (rootH - statusBarTopPx - navBarBottomPx - 64.dp.toPx() - 84.dp.toPx())
                    .coerceAtLeast(120f)
                val topChrome = 18.dp.toPx() + 14.dp.toPx() + 13.dp.toPx()
                val bottomChrome = 13.dp.toPx() + 17.dp.toPx() + 22.dp.toPx() +
                    if (hasGalleryExif) (5.dp.toPx() + 12.dp.toPx()) else 0f
                val maxPhotoH = (availH - topChrome - bottomChrome).coerceAtLeast(48f)
                val photoW = minOf(availW, maxPhotoH * aspect)
                val photoH = photoW / aspect
                val cardH = topChrome + photoH + bottomChrome
                val cardTop = statusBarTopPx + 64.dp.toPx() + (availH - cardH) * 0.5f
                val photoTop = cardTop + topChrome
                val photoLeft = (rootW - photoW) * 0.5f
                Rect(photoLeft, photoTop, photoLeft + photoW, photoTop + photoH)
            }

            WatermarkStyle.AMBIENT_FRAME -> {
                val outerHPad = 18.dp.toPx() * 2f
                val availW = (rootW - outerHPad).coerceAtLeast(48f)
                val availH = (rootH - statusBarTopPx - navBarBottomPx - 66.dp.toPx() - 86.dp.toPx())
                    .coerceAtLeast(120f)
                val bottomChrome = 14.dp.toPx() + 16.dp.toPx()
                val maxPhotoH = (availH - bottomChrome).coerceAtLeast(48f)
                val photoW = minOf(availW, maxPhotoH * aspect)
                val photoH = photoW / aspect
                val totalH = photoH + bottomChrome
                val photoTop = statusBarTopPx + 66.dp.toPx() + (availH - totalH) * 0.5f
                val photoLeft = (rootW - photoW) * 0.5f
                Rect(photoLeft, photoTop, photoLeft + photoW, photoTop + photoH)
            }

            else -> null
        }
    }
}

/**
 * Photo-bound live watermark & frame layer rendered per page inside `HorizontalPager`.
 * Reproduces the finalized web prototype 1:1 for all 4 exportable templates while passing
 * all touch/zoom/swipe gestures straight through to `ZoomablePhotoPage` underneath.
 */
@Composable
fun FullScreenPhotoWatermarkLayer(
    style: WatermarkStyle,
    info: WatermarkDisplayInfo?,
    photo: SdPhoto,
    otgLoader: ImageLoader?,
    photoAspect: Float,
    rotateLandscapeInPortrait: Boolean,
    isZoomed: Boolean,
    backdropAlpha: Float = 1f,
    photoAlpha: Float = 1f,
    rootOffset: Offset = Offset.Zero,
    onFramedPhotoBoundsChanged: ((Rect) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (info == null) return
    if (style == WatermarkStyle.OFF || style == WatermarkStyle.MINIMAL_PILL) return

    val overlayAlpha = animateFloatAsState(
        targetValue = if (isZoomed) 0f else 1f,
        animationSpec = tween(durationMillis = 180),
        label = "photoWatermarkZoomFade"
    )
    val shouldDrawOverlay by remember(isZoomed) {
        derivedStateOf { !isZoomed || overlayAlpha.value > 0.01f }
    }
    if (!shouldDrawOverlay) return

    val context = LocalContext.current
    val density = LocalDensity.current
    val safeAspect = photoAspect.coerceIn(0.42f, 2.45f)
    val safeBackdropAlpha = backdropAlpha.coerceIn(0f, 1f)
    val safePhotoAlpha = photoAlpha.coerceIn(0f, 1f)
    val previewRequest = remember(context, photo.key, photo.lastModified) {
        ImageRequest.Builder(context)
            .data(OtgThumbRequest(photo, OtgImageQuality.FULL_PREVIEW))
            .crossfade(false)
            .build()
    }
    val ambientBlurRequest = remember(context, photo.key, photo.lastModified) {
        ImageRequest.Builder(context)
            .data(OtgThumbRequest(photo, OtgImageQuality.GRID_THUMB))
            .size(160, 160)
            .crossfade(false)
            .build()
    }

    when (style) {
        WatermarkStyle.GALLERY_FRAME -> {
            // Unified pure-white gallery mat card wrapping the actual photo (strictly clipped per page)
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .graphicsLayer {
                        alpha = overlayAlpha.value.coerceIn(0f, 1f)
                        clip = true
                    }
                    .background(Color.Black.copy(alpha = safeBackdropAlpha))
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 64.dp, bottom = 84.dp, start = 16.dp, end = 16.dp)
            ) {
                Surface(
                    color = Color(0xFFFCFCFC).copy(alpha = safeBackdropAlpha),
                    shape = RoundedCornerShape(3.dp),
                    shadowElevation = 0.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 13.dp)
                    ) {
                        // Top brand logo header (equal-height pure white margin when brand is GENERIC)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = safeBackdropAlpha }
                                .padding(top = 18.dp, bottom = 14.dp)
                        ) {
                            if (WatermarkRenderPolicy.shouldShowBrandMark(info.brand, WatermarkStyle.GALLERY_FRAME)) {
                                BrandLogoMark(
                                    brand = info.brand,
                                    baseHeight = 13.dp,
                                    tint = Color(0xFF16181D)
                                )
                            } else {
                                Spacer(Modifier.height(13.dp))
                            }
                        }

                        // Inset photo preserving natural aspect ratio cleanly inside the white mat
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                        ) {
                            val photoFrameMod = Modifier
                                .aspectRatio(safeAspect)
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    if (coords.isAttached && safePhotoAlpha > 0.005f) {
                                        onFramedPhotoBoundsChanged?.invoke(
                                            coords.boundsInRoot().translate(-rootOffset.x, -rootOffset.y)
                                        )
                                    }
                                }
                            if (otgLoader != null && safePhotoAlpha > 0.005f) {
                                AsyncImage(
                                    model = previewRequest,
                                    imageLoader = otgLoader,
                                    contentDescription = photo.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = photoFrameMod.graphicsLayer { alpha = safePhotoAlpha }
                                )
                            } else {
                                Spacer(modifier = photoFrameMod)
                            }
                        }

                        // Bottom italic serif look title + EXIF line
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { alpha = safeBackdropAlpha }
                                .padding(top = 13.dp, bottom = 17.dp)
                        ) {
                            Text(
                                text = info.title,
                                style = TextStyle(
                                    fontFamily = GallerySerifItalicFamily,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 18.sp,
                                    letterSpacing = 0.55.sp,
                                    color = Color(0xFF14161B),
                                    fontFeatureSettings = "lnum"
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val exifLine = info.galleryExifParts.joinToString("   ")
                            if (exifLine.isNotEmpty()) {
                                Text(
                                    text = exifLine,
                                    fontSize = 9.sp,
                                    color = Color(0xFF6D7380),
                                    letterSpacing = 0.6.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        WatermarkStyle.AMBIENT_FRAME -> {
            // Real blurred ambient photo backdrop (strictly clipped per page) + rounded photo card + single-line footer
            val ambientShadowParams = remember { WatermarkRenderPolicy.composeShadowFor(WatermarkStyle.AMBIENT_FRAME) }
            val captionShadow = rememberWatermarkTextShadow(ambientShadowParams)
            val ambientSaturationFilter = remember {
                ColorFilter.colorMatrix(
                    ColorMatrix().apply { setToSaturation(WatermarkRenderPolicy.AMBIENT_SATURATION_BOOST) }
                )
            }
            val ambientScrim = remember { ambientScrimBrush() }
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .graphicsLayer {
                        alpha = overlayAlpha.value.coerceIn(0f, 1f)
                        clip = true
                    }
            ) {
                // 1. Ambient Gaussian-blurred photo background with gentle saturation boost (clipped so 1.22x overscan never bleeds across pager pages)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .graphicsLayer { alpha = safeBackdropAlpha }
                ) {
                    if (otgLoader != null) {
                        AsyncImage(
                            model = ambientBlurRequest,
                            imageLoader = otgLoader,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            colorFilter = ambientSaturationFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = 1.22f
                                    scaleY = 1.22f
                                }
                                .then(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        Modifier.blur(44.dp)
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(ambientScrim)
                    )
                }

                // 2. Centered rounded photo card (no cross-page HWUI elevation shadow) + single-line no-wrap caption
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 66.dp, bottom = 86.dp, start = 18.dp, end = 18.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                    ) {
                        val photoFrameMod = Modifier
                            .aspectRatio(safeAspect)
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                if (coords.isAttached && safePhotoAlpha > 0.005f) {
                                    onFramedPhotoBoundsChanged?.invoke(
                                        coords.boundsInRoot().translate(-rootOffset.x, -rootOffset.y)
                                    )
                                }
                            }
                        if (otgLoader != null && safePhotoAlpha > 0.005f) {
                            AsyncImage(
                                model = previewRequest,
                                imageLoader = otgLoader,
                                contentDescription = photo.name,
                                contentScale = ContentScale.Crop,
                                modifier = photoFrameMod
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(
                                        width = WatermarkRenderPolicy.AMBIENT_PHOTO_BORDER_DP.dp,
                                        color = Color.White.copy(alpha = WatermarkRenderPolicy.AMBIENT_PHOTO_BORDER_ALPHA),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .graphicsLayer { alpha = safePhotoAlpha }
                            )
                        } else {
                            Spacer(modifier = photoFrameMod)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .graphicsLayer { alpha = safeBackdropAlpha }
                    ) {
                        if (WatermarkRenderPolicy.shouldShowBrandMark(info.brand, WatermarkStyle.AMBIENT_FRAME)) {
                            BrandLogoMark(
                                brand = info.brand,
                                baseHeight = 11.dp,
                                tint = Color(0xF5FFFFFF),
                                shadow = ambientShadowParams
                            )
                        }
                        Text(
                            text = info.title,
                            style = TextStyle(
                                color = Color(0xF5FFFFFF),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.4.sp,
                                shadow = captionShadow
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        val exifLine = info.compactExifParts.joinToString(" ")
                        if (exifLine.isNotEmpty()) {
                            Text(
                                text = exifLine,
                                style = TextStyle(
                                    color = Color(0xD6FFFFFF),
                                    fontSize = 9.8.sp,
                                    letterSpacing = 0.35.sp,
                                    shadow = captionShadow
                                ),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        WatermarkStyle.FLOATING_CENTER, WatermarkStyle.DUAL_CORNER -> {
            val navBottomPx = WindowInsets.navigationBars.getBottom(density)
            val bottomChromeReservePx = navBottomPx + with(density) { 86.dp.toPx() }
            BoxWithConstraints(
                modifier = modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .graphicsLayer {
                        alpha = overlayAlpha.value.coerceIn(0f, 1f)
                        clip = true
                    }
            ) {
                val containerW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                val containerH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                val isPortraitScreen = containerH > containerW
                val shouldRotate90 = rotateLandscapeInPortrait && isPortraitScreen && safeAspect > 1.05f
                val fittedAspect = if (shouldRotate90) (1f / safeAspect) else safeAspect

                val containerAspect = containerW / containerH
                val fittedW: Float
                val fittedH: Float
                if (fittedAspect >= containerAspect) {
                    fittedW = containerW
                    fittedH = containerW / fittedAspect
                } else {
                    fittedH = containerH
                    fittedW = containerH * fittedAspect
                }
                val fittedLeft = (containerW - fittedW) * 0.5f
                val fittedTop = (containerH - fittedH) * 0.5f
                val fittedBottom = fittedTop + fittedH
                // Keep photo-edge watermarks strictly inside the photo, nudging up only if the photo extends behind the bottom bar
                val maxAllowedBottomY = (containerH - bottomChromeReservePx).coerceAtLeast(fittedTop + 48f)
                val effectivePhotoBottomY = minOf(fittedBottom, maxAllowedBottomY)
                val overlayBoxH = (effectivePhotoBottomY - fittedTop).coerceAtLeast(48f)

                when (style) {
                    WatermarkStyle.FLOATING_CENTER -> {
                        val floatingShadowParams = remember { WatermarkRenderPolicy.composeShadowFor(WatermarkStyle.FLOATING_CENTER) }
                        val textShadow = rememberWatermarkTextShadow(floatingShadowParams)
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(fittedLeft.roundToInt(), fittedTop.roundToInt()) }
                                .size(
                                    width = with(density) { fittedW.toDp() },
                                    height = with(density) { overlayBoxH.toDp() }
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp, start = 16.dp, end = 16.dp)
                            ) {
                                if (WatermarkRenderPolicy.shouldShowBrandMark(info.brand, WatermarkStyle.FLOATING_CENTER)) {
                                    BrandLogoMark(
                                        brand = info.brand,
                                        baseHeight = 11.5.dp,
                                        tint = Color(0xF5FFFFFF),
                                        shadow = floatingShadowParams
                                    )
                                }
                                Text(
                                    text = info.title.uppercase(Locale.US),
                                    style = TextStyle(
                                        color = Color(0xF5FFFFFF),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Light,
                                        letterSpacing = 2.2.sp,
                                        shadow = textShadow
                                    ),
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    WatermarkStyle.DUAL_CORNER -> {
                        // Strictly NO dark scrim — clean subtle unified shadow only, anchored to photo corners
                        val dualCornerShadowParams = remember { WatermarkRenderPolicy.composeShadowFor(WatermarkStyle.DUAL_CORNER) }
                        val shadow = rememberWatermarkTextShadow(dualCornerShadowParams)
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(fittedLeft.roundToInt(), fittedTop.roundToInt()) }
                                .size(
                                    width = with(density) { fittedW.toDp() },
                                    height = with(density) { overlayBoxH.toDp() }
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.5.dp),
                                    modifier = Modifier.weight(1f, fill = false)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (WatermarkRenderPolicy.shouldShowBrandMark(info.brand, WatermarkStyle.DUAL_CORNER)) {
                                            BrandLogoMark(
                                                brand = info.brand,
                                                baseHeight = 10.5.dp,
                                                tint = Color.White,
                                                shadow = dualCornerShadowParams
                                            )
                                        }
                                        if (WatermarkRenderPolicy.shouldShowBrandDivider(info.brand, WatermarkStyle.DUAL_CORNER)) {
                                            Box(
                                                modifier = Modifier
                                                    .width(1.dp)
                                                    .height(9.dp)
                                                    .background(Color(0x88FFFFFF))
                                            )
                                        }
                                        Text(
                                            text = info.title.uppercase(Locale.US),
                                            style = TextStyle(
                                                color = Color.White,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                letterSpacing = 0.85.sp,
                                                shadow = shadow
                                            ),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    val exifLine = info.compactExifParts.joinToString("  ")
                                    if (exifLine.isNotEmpty()) {
                                        Text(
                                            text = exifLine,
                                            style = TextStyle(
                                                color = Color(0xE0FFFFFF),
                                                fontSize = 8.5.sp,
                                                letterSpacing = 0.55.sp,
                                                shadow = shadow
                                            ),
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                val dateText = info.dateTimeText
                                if (!dateText.isNullOrEmpty()) {
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = dateText,
                                        style = TextStyle(
                                            color = Color(0xE8FFFFFF),
                                            fontSize = 8.5.sp,
                                            letterSpacing = 0.5.sp,
                                            shadow = shadow
                                        ),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }

        WatermarkStyle.MINIMAL_PILL, WatermarkStyle.OFF -> Unit
    }
}

/**
 * Live WYSIWYG preview card pinned at the top of the Watermark & Export settings sub-page.
 * Smoothly morphs between all 6 [WatermarkStyle] templates and reflects active export options.
 */
@Composable
fun LiveWatermarkPreviewCard(
    style: WatermarkStyle,
    exportMode: WatermarkExportMode,
    resolution: WatermarkExportResolution,
    lookNameLanguage: WatermarkLookNameLanguage = WatermarkLookNameLanguage.ENGLISH,
    modifier: Modifier = Modifier
) {
    val sampleInfo = remember(lookNameLanguage) {
        WatermarkInfoBuilder.buildSettingsPreviewSample(lookNameLanguage)
    }
    val sampleTitleUpper = remember(sampleInfo.title) {
        sampleInfo.title.uppercase(Locale.US)
    }
    val sampleGalleryExif = remember(sampleInfo) {
        sampleInfo.galleryExifParts.joinToString("  ")
    }
    val sampleCompactExif = remember(sampleInfo) {
        sampleInfo.compactExifParts.joinToString("  ")
    }
    val sampleAmbientExif = remember(sampleInfo) {
        listOfNotNull(sampleInfo.focalLength, sampleInfo.aperture, sampleInfo.iso).joinToString("  ")
    }
    val sampleDate = sampleInfo.dateTimeText.orEmpty()
    val photoBrush = remember {
        Brush.linearGradient(
            colors = listOf(Color(0xFF1E3249), Color(0xFF335562), Color(0xFF6A534E), Color(0xFFA97D64)),
            start = Offset(0f, 0f),
            end = Offset(900f, 540f)
        )
    }
    val horizonBrush = remember {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0.00f to Color.Transparent,
                0.55f to Color(0x280D1117),
                1.00f to Color(0x880B0D12)
            )
        )
    }
    val overlayShadowParams = remember { WatermarkRenderPolicy.composeShadowFor(WatermarkStyle.FLOATING_CENTER) }
    val overlayTextShadow = rememberWatermarkTextShadow(overlayShadowParams)
    val ambientShadowParams = remember { WatermarkRenderPolicy.composeShadowFor(WatermarkStyle.AMBIENT_FRAME) }
    val ambientTextShadow = rememberWatermarkTextShadow(ambientShadowParams)
    val ambientPreviewGlowBrush = remember {
        Brush.linearGradient(
            colors = listOf(Color(0xFF28486B), Color(0xFF3E7080), Color(0xFF8A655D), Color(0xFFC99374)),
            start = Offset(0f, 0f),
            end = Offset(900f, 540f)
        )
    }
    val ambientPreviewScrim = remember { ambientScrimBrush() }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.65f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0E1117))
            ) {
                AnimatedContent(
                    targetState = style,
                    transitionSpec = {
                        fadeIn(tween(200)) togetherWith fadeOut(tween(150))
                    },
                    label = "liveWatermarkPreviewMorph",
                    modifier = Modifier.fillMaxSize()
                ) { targetStyle ->
                    when (targetStyle) {
                        WatermarkStyle.MINIMAL_PILL -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(photoBrush)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(horizonBrush)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(14.dp)
                                        .clip(CircleShape)
                                        .background(Color(0x9E14161B))
                                        .border(0.75.dp, Color(0x2EFFFFFF), CircleShape)
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    if (WatermarkRenderPolicy.shouldShowBrandMark(sampleInfo.brand, WatermarkStyle.MINIMAL_PILL)) {
                                        BrandLogoMark(
                                            brand = sampleInfo.brand,
                                            baseHeight = 10.dp,
                                            tint = Color.White
                                        )
                                    }
                                    if (WatermarkRenderPolicy.shouldShowBrandDivider(sampleInfo.brand, WatermarkStyle.MINIMAL_PILL)) {
                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .height(9.dp)
                                                .background(Color(0x48FFFFFF))
                                        )
                                    }
                                    Text(
                                        text = sampleInfo.title,
                                        color = Color.White,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        letterSpacing = 0.25.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        WatermarkStyle.FLOATING_CENTER -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(photoBrush)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(horizonBrush)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 16.dp)
                                ) {
                                    if (WatermarkRenderPolicy.shouldShowBrandMark(sampleInfo.brand, WatermarkStyle.FLOATING_CENTER)) {
                                        BrandLogoMark(
                                            brand = sampleInfo.brand,
                                            baseHeight = 11.dp,
                                            tint = Color(0xF5FFFFFF),
                                            shadow = overlayShadowParams
                                        )
                                    }
                                    Text(
                                        text = sampleTitleUpper,
                                        style = TextStyle(
                                            color = Color(0xF5FFFFFF),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Light,
                                            letterSpacing = 2.2.sp,
                                            shadow = overlayTextShadow
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        WatermarkStyle.GALLERY_FRAME -> {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color(0xFF101319))
                                    .padding(horizontal = 24.dp, vertical = 10.dp)
                            ) {
                                Surface(
                                    color = Color(0xFFFCFCFC),
                                    shape = RoundedCornerShape(3.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 8.dp, bottom = 6.dp)
                                        ) {
                                            if (WatermarkRenderPolicy.shouldShowBrandMark(sampleInfo.brand, WatermarkStyle.GALLERY_FRAME)) {
                                                BrandLogoMark(
                                                    brand = sampleInfo.brand,
                                                    baseHeight = 9.5.dp,
                                                    tint = Color(0xFF16181D)
                                                )
                                            } else {
                                                Spacer(Modifier.height(9.5.dp))
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .background(photoBrush)
                                        )
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp, bottom = 8.dp)
                                        ) {
                                            Text(
                                                text = sampleInfo.title,
                                                style = TextStyle(
                                                    fontFamily = GallerySerifItalicFamily,
                                                    fontStyle = FontStyle.Italic,
                                                    fontSize = 13.sp,
                                                    letterSpacing = 0.5.sp,
                                                    color = Color(0xFF14161B),
                                                    fontFeatureSettings = "lnum"
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = sampleGalleryExif,
                                                fontSize = 7.5.sp,
                                                color = Color(0xFF6D7380),
                                                letterSpacing = 0.5.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        WatermarkStyle.DUAL_CORNER -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(photoBrush)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (WatermarkRenderPolicy.shouldShowBrandMark(sampleInfo.brand, WatermarkStyle.DUAL_CORNER)) {
                                                BrandLogoMark(
                                                    brand = sampleInfo.brand,
                                                    baseHeight = 10.dp,
                                                    tint = Color.White,
                                                    shadow = overlayShadowParams
                                                )
                                            }
                                            if (WatermarkRenderPolicy.shouldShowBrandDivider(sampleInfo.brand, WatermarkStyle.DUAL_CORNER)) {
                                                Box(
                                                    modifier = Modifier
                                                        .width(1.dp)
                                                        .height(8.5.dp)
                                                        .background(Color(0x88FFFFFF))
                                                )
                                            }
                                            Text(
                                                text = sampleTitleUpper,
                                                style = TextStyle(
                                                    color = Color.White,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    letterSpacing = 0.85.sp,
                                                    shadow = overlayTextShadow
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = sampleCompactExif,
                                            style = TextStyle(
                                                color = Color(0xE0FFFFFF),
                                                fontSize = 8.sp,
                                                letterSpacing = 0.45.sp,
                                                shadow = overlayTextShadow
                                            )
                                        )
                                    }
                                    Text(
                                        text = sampleDate,
                                        style = TextStyle(
                                            color = Color(0xE8FFFFFF),
                                            fontSize = 8.sp,
                                            letterSpacing = 0.45.sp,
                                            shadow = overlayTextShadow
                                        )
                                    )
                                }
                            }
                        }

                        WatermarkStyle.AMBIENT_FRAME -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ambientPreviewGlowBrush)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(ambientPreviewScrim)
                                )
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 24.dp, vertical = 14.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .border(
                                                width = WatermarkRenderPolicy.AMBIENT_PHOTO_BORDER_DP.dp,
                                                color = Color.White.copy(alpha = WatermarkRenderPolicy.AMBIENT_PHOTO_BORDER_ALPHA),
                                                shape = RoundedCornerShape(10.dp)
                                            )
                                            .background(photoBrush)
                                    )
                                    Spacer(Modifier.height(9.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        if (WatermarkRenderPolicy.shouldShowBrandMark(sampleInfo.brand, WatermarkStyle.AMBIENT_FRAME)) {
                                            BrandLogoMark(
                                                brand = sampleInfo.brand,
                                                baseHeight = 9.5.dp,
                                                tint = Color(0xF5FFFFFF),
                                                shadow = ambientShadowParams
                                            )
                                        }
                                        Text(
                                            text = sampleInfo.title,
                                            style = TextStyle(
                                                color = Color(0xF5FFFFFF),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                letterSpacing = 0.4.sp,
                                                shadow = ambientTextShadow
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = sampleAmbientExif,
                                            style = TextStyle(
                                                color = Color(0xD6FFFFFF),
                                                fontSize = 8.5.sp,
                                                letterSpacing = 0.3.sp,
                                                shadow = ambientTextShadow
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        WatermarkStyle.OFF -> {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(photoBrush)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xA6111318),
                                    border = BorderStroke(0.75.dp, Color(0x2EFFFFFF))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.VisibilityOff,
                                            contentDescription = null,
                                            tint = Color(0xE6FFFFFF),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_sub_wm_off_preview_hint),
                                            color = Color(0xE6FFFFFF),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = stringResource(style.labelRes),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = stringResource(
                            R.string.wm_sheet_meta_line,
                            stringResource(exportMode.labelRes),
                            stringResource(resolution.labelRes)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

/**
 * Miniature visual schematic preview card for selecting a [WatermarkStyle] intuitively
 * in both Settings and the Export Watermark picker sheet.
 */
@Composable
fun WatermarkStylePreviewCard(
    style: WatermarkStyle,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
    }
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Miniature schematic canvas (16:10)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.45f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF101319))
            ) {
                WatermarkMiniatureSchematic(style = style)
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.grid_selected_cd),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(18.dp)
                            .background(MaterialTheme.colorScheme.surface, CircleShape)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(style.labelRes),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Text(
                    text = stringResource(style.descriptionRes),
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WatermarkMiniatureSchematic(style: WatermarkStyle) {
    val photoBrush = Brush.linearGradient(
        colors = listOf(Color(0xFF2B4C6F), Color(0xFF3E6B6B), Color(0xFF7B5B4C)),
        start = Offset(0f, 0f),
        end = Offset(260f, 180f)
    )

    when (style) {
        WatermarkStyle.MINIMAL_PILL -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(photoBrush)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color(0x9912151C))
                        .border(0.5.dp, Color(0x44FFFFFF), CircleShape)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text("SONY", color = Color.White, fontSize = 6.5.sp, fontWeight = FontWeight.Bold)
                    Text("FL3", color = Color(0xE6FFFFFF), fontSize = 6.5.sp)
                }
            }
        }

        WatermarkStyle.FLOATING_CENTER -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(photoBrush)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                ) {
                    Text("SONY", color = Color.White, fontSize = 7.5.sp, fontWeight = FontWeight.Bold)
                    Text("FL3", color = Color.White, fontSize = 7.5.sp, fontWeight = FontWeight.Light, letterSpacing = 1.2.sp)
                }
            }
        }

        WatermarkStyle.GALLERY_FRAME -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFCFCFC))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("SONY", color = Color(0xFF16181D), fontSize = 6.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(2.dp))
                        .background(photoBrush)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "FL3",
                    fontFamily = GallerySerifItalicFamily,
                    fontStyle = FontStyle.Italic,
                    fontSize = 9.sp,
                    color = Color(0xFF16181D)
                )
                Text("52mm  f/1.8  1/50s", fontSize = 5.5.sp, color = Color(0xFF747A86))
            }
        }

        WatermarkStyle.DUAL_CORNER -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(photoBrush)
                    .padding(8.dp)
            ) {
                Column(
                    modifier = Modifier.align(Alignment.BottomStart),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text("SONY | FL3", color = Color.White, fontSize = 6.5.sp, fontWeight = FontWeight.SemiBold)
                    Text("52mm f/1.8 ISO50", color = Color(0xDDFFFFFF), fontSize = 5.5.sp)
                }
                Text(
                    text = "2026.12.19",
                    color = Color(0xDDFFFFFF),
                    fontSize = 5.5.sp,
                    modifier = Modifier.align(Alignment.BottomEnd)
                )
            }
        }

        WatermarkStyle.AMBIENT_FRAME -> {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF3E2936), Color(0xFF242333), Color(0xFF3A2D28))
                        )
                    )
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(photoBrush)
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "SONY  FL3  52mm f/1.8",
                    color = Color(0xE8FFFFFF),
                    fontSize = 6.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        WatermarkStyle.OFF -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(photoBrush)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0x88111318)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = Color(0xCCFFFFFF),
                        modifier = Modifier
                            .padding(8.dp)
                            .size(18.dp)
                    )
                }
            }
        }
    }
}

/**
 * Reusable bottom sheet for picking an export watermark template (4 exportable styles)
 * from either the full-screen preview bar (single photo) or grid multi-select bar (batch).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatermarkExportPickerSheet(
    photoCount: Int,
    initialStyle: WatermarkStyle,
    exportMode: WatermarkExportMode,
    resolution: WatermarkExportResolution,
    onDismiss: () -> Unit,
    onConfirm: (WatermarkStyle) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedStyle by remember(initialStyle) {
        mutableStateOf(
            if (initialStyle.isExportable) initialStyle else WatermarkStyle.FLOATING_CENTER
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (photoCount <= 1) {
                            stringResource(R.string.wm_sheet_title_single)
                        } else {
                            stringResource(R.string.wm_sheet_title_multi, photoCount)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(
                            R.string.wm_sheet_meta_line,
                            stringResource(exportMode.labelRes),
                            stringResource(resolution.labelRes)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 2x2 grid of the 4 exportable watermark templates with visual schematic previews
            val exportStyles = WatermarkStyle.EXPORT_STYLES
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                exportStyles.chunked(2).forEach { rowItems ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        rowItems.forEach { style ->
                            WatermarkStylePreviewCard(
                                style = style,
                                selected = selectedStyle == style,
                                onClick = { selectedStyle = style },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.wm_sheet_unfiltered_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = { onConfirm(selectedStyle) },
                shape = CircleShape,
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                val styleName = stringResource(selectedStyle.labelRes)
                Text(
                    text = if (photoCount <= 1) {
                        stringResource(R.string.wm_sheet_confirm_single, styleName)
                    } else {
                        stringResource(R.string.wm_sheet_confirm_multi, photoCount, styleName)
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
