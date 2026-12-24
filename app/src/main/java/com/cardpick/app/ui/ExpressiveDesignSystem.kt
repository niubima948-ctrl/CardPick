package com.cardpick.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Material 3 Expressive (M3E) design tokens, spring motion physics, shapes,
 * and flagship interactive components for CardPick.
 */
internal object ExpressiveMotion {
    val SpatialFast = spring<Float>(dampingRatio = 0.78f, stiffness = 700f)
    val SpatialDefault = spring<Float>(dampingRatio = 0.80f, stiffness = 420f)
    val SpatialSlow = spring<Float>(dampingRatio = 0.84f, stiffness = 240f)
    val SpatialDpFast = spring<Dp>(dampingRatio = 0.78f, stiffness = 700f)
    val SpatialDpDefault = spring<Dp>(dampingRatio = 0.80f, stiffness = 420f)
    val SpatialIntOffset = spring<IntOffset>(dampingRatio = 0.80f, stiffness = 420f)
    val SpatialIntSize = spring<IntSize>(dampingRatio = 0.80f, stiffness = 420f)
    val EffectsDefault = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 800f)
    val EffectsColor = spring<Color>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 800f)
}

internal val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

internal val ExpressiveTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.35).sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.05.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        letterSpacing = 0.2.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp
    )
)

/**
 * Signature M3 Expressive soft-burst / scalloped cookie silhouette.
 */
internal class ExpressiveSoftBurstShape(
    private val lobes: Int = 10,
    private val depthFraction: Float = 0.085f
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxRadius = min(cx, cy)
        val baseRadius = maxRadius * (1f - depthFraction)
        val amp = maxRadius * depthFraction
        val steps = (lobes * 18).coerceAtLeast(96)
        val path = Path()
        for (i in 0..steps) {
            val theta = (2.0 * PI * i) / steps
            val r = baseRadius + amp * cos(lobes * theta).toFloat()
            val x = cx + r * cos(theta).toFloat()
            val y = cy + r * sin(theta).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}

/**
 * Signature M3 Expressive morphing loading indicator backed by Material 3 1.5.0
 * ContainedLoadingIndicator for crisp spring-driven polygon morphing.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExpressiveWavyLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    indicatorColor: Color = MaterialTheme.colorScheme.primary
) {
    ContainedLoadingIndicator(
        modifier = modifier.size(size),
        containerColor = containerColor,
        indicatorColor = indicatorColor
    )
}

/**
 * Unified M3 Expressive empty-state layout shared by Photo Picker (Camera Blue)
 * and Plugin Toolbox (Emerald) tabs so switching tabs keeps the hero badge,
 * copy anchor, and stacked pill buttons tightly aligned with zero visual jump.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ExpressiveEmptyStateScaffold(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeContainerColor: Color,
    badgeContentColor: Color,
    badgeHaloColor: Color,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String,
    onSecondaryClick: () -> Unit,
    modifier: Modifier = Modifier,
    topPadding: Dp = 0.dp,
    isLoading: Boolean = false,
    primaryIcon: ImageVector? = null,
    secondaryIcon: ImageVector? = null,
    tertiaryLabel: String? = null,
    tertiaryIcon: ImageVector? = null,
    onTertiaryClick: (() -> Unit)? = null
) {
    val expressiveBreatheEasing = remember { CubicBezierEasing(0.34f, 1.32f, 0.64f, 1f) }
    val motion = rememberInfiniteTransition(label = "m3eEmptyHero")
    val badgeScale by motion.animateFloat(
        initialValue = 0.965f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1550, easing = expressiveBreatheEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "m3eEmptyBadgeScale"
    )
    val badgeTilt by motion.animateFloat(
        initialValue = -5.5f,
        targetValue = 5.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "m3eEmptyBadgeTilt"
    )
    val haloScale by motion.animateFloat(
        initialValue = 1.045f,
        targetValue = 0.955f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "m3eEmptyHaloScale"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(top = topPadding)
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 92.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(0.75f))

        // Single-hue M3E scalloped hero badge with subtle same-hue outer halo
        Box(
            modifier = Modifier.size(144.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(136.dp)
                    .graphicsLayer {
                        scaleX = haloScale
                        scaleY = haloScale
                        rotationZ = -badgeTilt * 1.4f
                    }
                    .clip(ExpressiveSoftBurstShape(lobes = 10, depthFraction = 0.06f))
                    .background(badgeHaloColor)
            )

            Surface(
                shape = ExpressiveSoftBurstShape(lobes = 10, depthFraction = 0.075f),
                color = badgeContainerColor,
                tonalElevation = 0.dp,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .size(114.dp)
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                        rotationZ = badgeTilt
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = isLoading,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "m3eEmptyHeroIcon"
                    ) { loading ->
                        if (loading) {
                            LoadingIndicator(
                                color = badgeContentColor,
                                modifier = Modifier.size(54.dp)
                            )
                        } else {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = badgeContentColor,
                                modifier = Modifier.size(46.dp)
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )

        Spacer(Modifier.weight(1.1f))

        // Unified full-width stacked pill button slot (consistent min-height locks vertical anchor across tabs)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 168.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Top),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Button(
                onClick = onPrimaryClick,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (primaryIcon != null) {
                    Icon(primaryIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = primaryLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FilledTonalButton(
                onClick = onSecondaryClick,
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                if (secondaryIcon != null) {
                    Icon(secondaryIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = secondaryLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (tertiaryLabel != null && onTertiaryClick != null) {
                OutlinedButton(
                    onClick = onTertiaryClick,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    if (tertiaryIcon != null) {
                        Icon(tertiaryIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = tertiaryLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Compact, centered floating capsule Snackbar matching CardPick's ceramic Light
 * and elevated charcoal Dark surfaces and bottom floating navigation geometry.
 */
@Composable
internal fun ExpressiveCapsuleSnackbar(
    snackbarData: SnackbarData,
    modifier: Modifier = Modifier
) {
    val cardPickColors = LocalCardPickColors.current
    val actionLabel = snackbarData.visuals.actionLabel
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = cardPickColors.snackbarContainer,
        contentColor = cardPickColors.snackbarContent,
        border = BorderStroke(1.dp, cardPickColors.snackbarBorder),
        tonalElevation = 0.dp,
        shadowElevation = if (cardPickColors.isDark) 8.dp else 6.dp,
        modifier = modifier.widthIn(min = 112.dp, max = 340.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(
                start = 18.dp,
                end = if (actionLabel != null) 8.dp else 18.dp,
                top = 11.dp,
                bottom = 11.dp
            )
        ) {
            Text(
                text = snackbarData.visuals.message,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = cardPickColors.snackbarContent,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (actionLabel != null) {
                Surface(
                    onClick = { snackbarData.performAction() },
                    shape = CircleShape,
                    color = cardPickColors.snackbarAction.copy(alpha = 0.12f),
                    contentColor = cardPickColors.snackbarAction
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

/**
 * Signature M3 Expressive wavy linear progress bar (determinate or indeterminate).
 */
@Composable
internal fun ExpressiveLinearWavyProgress(
    progress: Float?,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    waveHeight: Dp = 3.5.dp,
    strokeWidth: Dp = 4.dp,
    wavelength: Dp = 22.dp
) {
    val infinite = rememberInfiniteTransition(label = "m3eWavyProgress")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "m3eWavyPhase"
    )
    val indeterminateHead by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "m3eWavyIndet"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(waveHeight * 2 + strokeWidth + 2.dp)
    ) {
        val strokePx = strokeWidth.toPx()
        val ampMax = waveHeight.toPx()
        val waveLenPx = wavelength.toPx().coerceAtLeast(12f)
        val cy = size.height / 2f
        val padX = strokePx / 2f
        val usableWidth = (size.width - padX * 2f).coerceAtLeast(1f)
        val gapPx = strokePx * 1.7f

        if (progress != null) {
            val clamped = progress.coerceIn(0f, 1f)
            val activeEnd = padX + usableWidth * clamped
            // Smoothly damp wave amplitude near 0% and 100%
            val edgeDamp = when {
                clamped < 0.04f -> clamped / 0.04f
                clamped > 0.96f -> (1f - clamped) / 0.04f
                else -> 1f
            }.coerceIn(0f, 1f)
            val amp = ampMax * edgeDamp

            // Draw remaining straight track after gap
            val trackStart = (activeEnd + gapPx).coerceAtMost(size.width - padX)
            if (trackStart < size.width - padX - 1f) {
                drawLine(
                    color = trackColor,
                    start = Offset(trackStart, cy),
                    end = Offset(size.width - padX, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }

            // Draw active wavy segment
            if (activeEnd > padX + 1f) {
                val path = Path()
                val stepPx = 3f
                var x = padX
                var first = true
                while (x <= activeEnd) {
                    val y = cy + amp * sin(((x - padX) / waveLenPx) * 2.0 * PI - phase).toFloat()
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                    x += stepPx
                }
                val endY = cy + amp * sin(((activeEnd - padX) / waveLenPx) * 2.0 * PI - phase).toFloat()
                path.lineTo(activeEnd, endY)
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        } else {
            // Indeterminate traveling wavy pulse
            drawLine(
                color = trackColor,
                start = Offset(padX, cy),
                end = Offset(size.width - padX, cy),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
            val segWidth = usableWidth * 0.42f
            val startX = padX + (usableWidth + segWidth) * indeterminateHead - segWidth
            val segStart = startX.coerceIn(padX, size.width - padX)
            val segEnd = (startX + segWidth).coerceIn(padX, size.width - padX)
            if (segEnd > segStart + 2f) {
                val path = Path()
                val stepPx = 3f
                var x = segStart
                var first = true
                while (x <= segEnd) {
                    val y = cy + ampMax * sin(((x - padX) / waveLenPx) * 2.0 * PI - phase).toFloat()
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                    x += stepPx
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
    }
}

internal data class ExpressiveConnectedOption(
    val label: String,
    val icon: ImageVector? = null
)

/**
 * M3 Expressive Connected Button Group:
 * selected item morphs smoothly into a full pill while unselected items stay softly squared.
 */
@Composable
internal fun ExpressiveConnectedButtonGroup(
    options: List<ExpressiveConnectedOption>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        options.forEachIndexed { index, option ->
            val selected = index == selectedIndex
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed) 0.96f else 1f,
                animationSpec = ExpressiveMotion.SpatialFast,
                label = "connBtnScale_$index"
            )
            val outerCorner = 24.dp
            val innerCorner = 10.dp
            val targetStart = when {
                selected -> 24.dp
                index == 0 -> outerCorner
                else -> innerCorner
            }
            val targetEnd = when {
                selected -> 24.dp
                index == options.lastIndex -> outerCorner
                else -> innerCorner
            }
            val startCorner by animateDpAsState(
                targetValue = targetStart,
                animationSpec = ExpressiveMotion.SpatialDpFast,
                label = "connStart_$index"
            )
            val endCorner by animateDpAsState(
                targetValue = targetEnd,
                animationSpec = ExpressiveMotion.SpatialDpFast,
                label = "connEnd_$index"
            )
            val bg by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                animationSpec = ExpressiveMotion.EffectsColor,
                label = "connBg_$index"
            )
            val fg by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = ExpressiveMotion.EffectsColor,
                label = "connFg_$index"
            )

            Surface(
                onClick = {
                    if (!selected) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(index)
                    }
                },
                interactionSource = interactionSource,
                shape = RoundedCornerShape(
                    topStart = startCorner,
                    bottomStart = startCorner,
                    topEnd = endCorner,
                    bottomEnd = endCorner
                ),
                color = bg,
                contentColor = fg,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    if (option.icon != null) {
                        Icon(
                            imageVector = option.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

internal data class ExpressiveNavDestination(
    val label: String,
    val icon: ImageVector,
    val badgeDot: Boolean = false,
    val selectedContainerColor: Color? = null,
    val selectedContentColor: Color? = null
)

/**
 * M3 Expressive Floating Navigation Dock (bottom pill capsule for primary app destinations).
 */
@Composable
internal fun ExpressiveFloatingNavDock(
    destinations: List<ExpressiveNavDestination>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
        ),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        modifier = modifier
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            destinations.forEachIndexed { index, dest ->
                val selected = index == selectedIndex
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (pressed) 0.93f else 1f,
                    animationSpec = ExpressiveMotion.SpatialFast,
                    label = "dockScale_$index"
                )
                val pillBg by animateColorAsState(
                    targetValue = if (selected) {
                        dest.selectedContainerColor ?: MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                    animationSpec = ExpressiveMotion.EffectsColor,
                    label = "dockBg_$index"
                )
                val pillFg by animateColorAsState(
                    targetValue = if (selected) {
                        dest.selectedContentColor ?: MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = ExpressiveMotion.EffectsColor,
                    label = "dockFg_$index"
                )

                Surface(
                    shape = CircleShape,
                    color = pillBg,
                    contentColor = pillFg,
                    modifier = Modifier
                        .height(46.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(index)
                            }
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .animateContentSize(animationSpec = ExpressiveMotion.SpatialIntSize)
                            .padding(horizontal = if (selected) 18.dp else 15.dp)
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                imageVector = dest.icon,
                                contentDescription = dest.label,
                                modifier = Modifier.size(21.dp)
                            )
                            if (dest.badgeDot) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.error)
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = selected,
                            enter = expandHorizontally(
                                animationSpec = spring(
                                    dampingRatio = 0.82f,
                                    stiffness = 500f
                                )
                            ) + fadeIn(tween(160)),
                            exit = shrinkHorizontally(
                                animationSpec = tween(140)
                            ) + fadeOut(tween(100))
                        ) {
                            Row {
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = dest.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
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
 * Reusable M3 Expressive expanding capsule selector — mirrors the lively spring expansion
 * of the bottom floating dock for inline quick switches (e.g. Theme mode).
 */
@Composable
internal fun ExpressiveExpandingCapsuleGroup(
    options: List<ExpressiveNavDestination>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
        ),
        modifier = modifier
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(4.dp)
        ) {
            options.forEachIndexed { index, opt ->
                val selected = index == selectedIndex
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val scale by animateFloatAsState(
                    targetValue = if (pressed) 0.92f else 1f,
                    animationSpec = ExpressiveMotion.SpatialFast,
                    label = "expCapScale_$index"
                )
                val pillBg by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                    animationSpec = ExpressiveMotion.EffectsColor,
                    label = "expCapBg_$index"
                )
                val pillFg by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = ExpressiveMotion.EffectsColor,
                    label = "expCapFg_$index"
                )

                Surface(
                    shape = CircleShape,
                    color = pillBg,
                    contentColor = pillFg,
                    modifier = Modifier
                        .height(36.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            if (!selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(index)
                            }
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .animateContentSize(animationSpec = ExpressiveMotion.SpatialIntSize)
                            .padding(horizontal = if (selected) 13.dp else 10.dp)
                    ) {
                        Icon(
                            imageVector = opt.icon,
                            contentDescription = opt.label,
                            modifier = Modifier.size(17.dp)
                        )
                        AnimatedVisibility(
                            visible = selected,
                            enter = expandHorizontally(
                                animationSpec = spring(
                                    dampingRatio = 0.80f,
                                    stiffness = 500f
                                )
                            ) + fadeIn(tween(150)),
                            exit = shrinkHorizontally(
                                animationSpec = tween(130)
                            ) + fadeOut(tween(90))
                        ) {
                            Row {
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = opt.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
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
 * Tactile M3 Expressive morphing pill button with spring press bounce and shape morphing.
 */
@Composable
internal fun ExpressiveMorphingActionPill(
    label: String,
    icon: ImageVector,
    active: Boolean,
    enabled: Boolean = true,
    floating: Boolean = false,
    elevated: Boolean = false,
    activeContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    activeContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = ExpressiveMotion.SpatialFast,
        label = "morphPillScale"
    )
    val cornerDp by animateDpAsState(
        targetValue = when {
            active || floating -> 24.dp
            else -> 14.dp
        },
        animationSpec = ExpressiveMotion.SpatialDpFast,
        label = "morphPillCorner"
    )
    val shadowDp by animateDpAsState(
        targetValue = when {
            floating && elevated -> 8.dp
            floating -> 2.dp
            else -> 0.dp
        },
        animationSpec = ExpressiveMotion.SpatialDpDefault,
        label = "morphPillShadow"
    )
    val inactiveBg = if (floating) {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.95f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val bgColor by animateColorAsState(
        targetValue = if (active) activeContainerColor else inactiveBg,
        animationSpec = ExpressiveMotion.EffectsColor,
        label = "morphPillBg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (active) activeContentColor else MaterialTheme.colorScheme.onSurface,
        animationSpec = ExpressiveMotion.EffectsColor,
        label = "morphPillFg"
    )

    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(cornerDp),
        color = bgColor,
        contentColor = fgColor,
        tonalElevation = if (floating) 6.dp else 0.dp,
        shadowElevation = shadowDp,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) {
                Color.Transparent
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (floating) 0.36f else 0.30f)
            }
        ),
        modifier = modifier
            .height(if (floating) 42.dp else 40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .animateContentSize(animationSpec = ExpressiveMotion.SpatialIntSize)
                .padding(horizontal = 15.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
