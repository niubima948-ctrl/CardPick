package com.cardpick.app.ui

import androidx.compose.ui.res.stringResource
import com.cardpick.app.R
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BurstMode
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.cardpick.app.data.BurstGroup
import com.cardpick.app.data.BurstPhotoScore
import com.cardpick.app.data.OtgImageQuality
import com.cardpick.app.data.OtgThumbRequest
import com.cardpick.app.data.OtgThumbnailLoader
import com.cardpick.app.data.PhotoFlag
import com.cardpick.app.data.SdPhoto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private val BurstEmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
private val BurstEmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BurstFocusOverlay(
    group: BurstGroup,
    sourceRect: Rect?,
    rootOffset: Offset,
    rootSize: IntSize,
    scores: Map<String, BurstPhotoScore>,
    autoScoringEnabled: Boolean,
    isRefiningOriginal: Boolean,
    selectedKeys: Set<String>,
    showRatingBadges: Boolean,
    hiddenPhotoKey: String? = null,
    onProgressChanged: (Float) -> Unit,
    onPhotoBoundsChanged: (String, Rect) -> Unit,
    onPhotoAspectRatio: (String, Float) -> Unit,
    onOpenPhotoFullscreen: (SdPhoto) -> Unit,
    onComparePair: (String, String) -> Unit,
    onToggleSelect: (String) -> Unit,
    onToggleSelectAllInGroup: (List<SdPhoto>) -> Unit,
    onDismissFinished: () -> Unit,
    skipOpenAnim: Boolean = false,
    backHandlerEnabled: Boolean = true
) {
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val thumbLoader = remember(context, isInspection) {
        if (isInspection) null else OtgThumbnailLoader.getImageLoader(context)
    }
    val scope = rememberCoroutineScope()

    val openProgress = remember(group.groupId) { Animatable(if (skipOpenAnim) 1f else 0f) }
    var isClosing by remember(group.groupId) { mutableStateOf(false) }
    var predictiveBackProgress by remember(group.groupId) { mutableFloatStateOf(0f) }
    var predictiveReboundJob by remember(group.groupId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var isComparePickingInBurst by remember(group.groupId) { mutableStateOf(false) }
    val pickedCompareKeys = remember(group.groupId) { mutableStateListOf<String>() }
    val cardTargetRects = remember(group.groupId) { mutableStateMapOf<String, Rect>() }

    // Effective progress combines open/close animation with live predictive back gesture.
    // Stream to parent via snapshotFlow instead of restarting LaunchedEffect every frame.
    LaunchedEffect(group.groupId) {
        snapshotFlow {
            (openProgress.value * (1f - predictiveBackProgress * 0.45f)).coerceIn(0f, 1f)
        }.collect { p ->
            onProgressChanged(p)
        }
    }
    val effectiveProgressProvider: () -> Float = {
        (openProgress.value * (1f - predictiveBackProgress * 0.45f)).coerceIn(0f, 1f)
    }

    LaunchedEffect(group.groupId) {
        if (openProgress.value < 0.999f) {
            openProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = BurstEmphasizedDecelerate)
            )
        }
    }

    fun triggerSmoothDismiss(fromPredictive: Boolean = false) {
        if (isClosing) return
        isClosing = true
        predictiveReboundJob?.cancel()
        predictiveReboundJob = null
        // Read live state values directly (avoid stale recomposition-captured `effectiveProgress` inside PredictiveBackHandler)
        val liveProgress = (openProgress.value * (1f - predictiveBackProgress * 0.45f)).coerceIn(0f, 1f)
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            if (fromPredictive) {
                openProgress.snapTo(liveProgress)
                predictiveBackProgress = 0f
            }
            openProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = if (fromPredictive) 180 else 250,
                    easing = BurstEmphasizedAccelerate
                )
            )
            onProgressChanged(0f)
            onDismissFinished()
        }
    }

    // Keep enabled = backHandlerEnabled while mounted (never tie to !isClosing so committing back never self-cancels)
    PredictiveBackHandler(enabled = backHandlerEnabled) { progressFlow ->
        predictiveReboundJob?.cancel()
        predictiveReboundJob = null
        try {
            progressFlow.collect { backEvent ->
                if (!isClosing) {
                    predictiveBackProgress = backEvent.progress.coerceIn(0f, 1f)
                }
            }
            if (isClosing) return@PredictiveBackHandler
            if (isComparePickingInBurst) {
                isComparePickingInBurst = false
                pickedCompareKeys.clear()
                predictiveBackProgress = 0f
            } else {
                triggerSmoothDismiss(fromPredictive = true)
            }
        } catch (_: CancellationException) {
            if (!isClosing) {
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
    }

    // Rank photos within the burst for #1 / #2 badges and quick top-2 compare
    val rankedPhotoKeys = remember(group.photos, scores, autoScoringEnabled) {
        if (!autoScoringEnabled) {
            group.photos.map { it.key }
        } else {
            val scored = group.photos.filter { scores[it.key] != null }
            if (scored.isEmpty()) {
                group.photos.map { it.key }
            } else {
                group.photos
                    .sortedByDescending { scores[it.key]?.totalScore ?: -1f }
                    .map { it.key }
            }
        }
    }
    val bestKey = if (autoScoringEnabled) {
        group.bestPhotoKey ?: rankedPhotoKeys.firstOrNull()?.takeIf { scores[it] != null }
    } else {
        null
    }
    val topTwoForCompare = rankedPhotoKeys.take(2)
    val allGroupSelected = group.photos.isNotEmpty() && group.photos.all { it.key in selectedKeys }
    val columns = if (group.size <= 4) 2 else 3

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    color = Color.Black,
                    alpha = (0.86f * effectiveProgressProvider()).coerceIn(0f, 1f)
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                if (isComparePickingInBurst) {
                    isComparePickingInBurst = false
                    pickedCompareKeys.clear()
                } else {
                    triggerSmoothDismiss()
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // Top bar: minimalist photographer header + Stage 2 indicator + close button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val ep = effectiveProgressProvider()
                        alpha = ((ep - 0.15f) / 0.85f).coerceIn(0f, 1f)
                        translationY = lerp(-18f, 0f, ep)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BurstMode,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(R.string.burst_header_title, group.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = autoScoringEnabled && isRefiningOriginal,
                        enter = fadeIn(tween(200)),
                        exit = fadeOut(tween(180))
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 1.8.dp,
                                    strokeCap = StrokeCap.Round,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = stringResource(R.string.burst_analyzing_eyes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }

                FilledTonalIconButton(
                    onClick = { triggerSmoothDismiss() },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.burst_collapse_cd)
                    )
                }
            }

            // Optional compact compare-pick hint banner inside focus layer
            AnimatedVisibility(
                visible = isComparePickingInBurst,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(140))
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f),
                    modifier = Modifier
                        .padding(top = 10.dp)
                        .align(Alignment.CenterHorizontally)
                ) {
                    Text(
                        text = when (pickedCompareKeys.size) {
                            0 -> stringResource(R.string.burst_pick_2_hint)
                            1 -> stringResource(R.string.burst_pick_2_one_selected)
                            else -> stringResource(R.string.burst_pick_2_done)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Centered focal photo grid with sequential fly-out from the collapsed stack card's exact Rect
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(group.photos, key = { _, p -> p.key }) { index, photo ->
                        val score = if (autoScoringEnabled) scores[photo.key] else null
                        val isRecommended = bestKey != null && photo.key == bestKey
                        val isSelected = photo.key in selectedKeys
                        val comparePickSlot = pickedCompareKeys.indexOf(photo.key) // -1, 0 (A), 1 (B)

                        // Staggered sequential fly-out progress per card (deferred to graphicsLayer)
                        val staggerFraction = (index.coerceAtMost(7) * 0.055f)
                        val targetRect = cardTargetRects[photo.key]
                        val srcCenterX = sourceRect?.center?.x ?: (rootSize.width * 0.5f)
                        val srcCenterY = sourceRect?.center?.y ?: (rootSize.height * 0.5f)
                        val deltaX = if (targetRect != null) srcCenterX - targetRect.center.x else 0f
                        val deltaY = if (targetRect != null) srcCenterY - targetRect.center.y else 0f
                        val srcScaleX = if (sourceRect != null && targetRect != null && targetRect.width > 1f) {
                            (sourceRect.width / targetRect.width).coerceIn(0.35f, 1.15f)
                        } else {
                            0.62f
                        }

                        BurstFocusPhotoCard(
                            photo = photo,
                            indexInBurst = index,
                            score = score,
                            isRecommended = isRecommended,
                            isSelected = isSelected,
                            showRatingBadges = showRatingBadges,
                            isHiddenForHero = (photo.key == hiddenPhotoKey),
                            isComparePicking = isComparePickingInBurst,
                            comparePickSlot = comparePickSlot,
                            thumbLoader = thumbLoader,
                            isInspection = isInspection,
                            onBoundsMeasured = { rawRect ->
                                // Only record settled target bounds (or initial unmeasured slot) to avoid feedback drift during fly-out
                                if (effectiveProgressProvider() >= 0.99f || !cardTargetRects.containsKey(photo.key)) {
                                    val rect = rawRect.translate(-rootOffset.x, -rootOffset.y)
                                    cardTargetRects[photo.key] = rect
                                    onPhotoBoundsChanged(photo.key, rect)
                                }
                            },
                            onAspectRatio = { ratio -> onPhotoAspectRatio(photo.key, ratio) },
                            onClick = {
                                if (isComparePickingInBurst) {
                                    if (photo.key in pickedCompareKeys) {
                                        pickedCompareKeys.remove(photo.key)
                                    } else {
                                        if (pickedCompareKeys.size >= 2) {
                                            pickedCompareKeys.removeAt(0)
                                        }
                                        pickedCompareKeys.add(photo.key)
                                        if (pickedCompareKeys.size == 2) {
                                            val first = pickedCompareKeys[0]
                                            val second = pickedCompareKeys[1]
                                            isComparePickingInBurst = false
                                            pickedCompareKeys.clear()
                                            onComparePair(first, second)
                                        }
                                    }
                                } else {
                                    onOpenPhotoFullscreen(photo)
                                }
                            },
                            onLongClick = { onToggleSelect(photo.key) },
                            onToggleSelect = { onToggleSelect(photo.key) },
                            modifier = Modifier
                                .aspectRatio(1f)
                                .graphicsLayer {
                                    val ep = effectiveProgressProvider()
                                    val cardT = if (staggerFraction <= 0.001f) {
                                        ep
                                    } else {
                                        ((ep - staggerFraction) / (1f - staggerFraction)).coerceIn(0f, 1f)
                                    }
                                    translationX = lerp(deltaX, 0f, cardT)
                                    translationY = lerp(deltaY, 0f, cardT)
                                    val s = lerp(srcScaleX, 1f, cardT)
                                    scaleX = s
                                    scaleY = s
                                    alpha = (cardT * 1.45f).coerceIn(0f, 1f)
                                }
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Bottom M3 Expressive action dock inside focus layer
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .graphicsLayer {
                        val ep = effectiveProgressProvider()
                        alpha = ((ep - 0.2f) / 0.8f).coerceIn(0f, 1f)
                        translationY = lerp(36f, 0f, ep)
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)
                ) {
                    if (topTwoForCompare.size >= 2) {
                        Button(
                            onClick = {
                                onComparePair(topTwoForCompare[0], topTwoForCompare[1])
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Compare,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.burst_compare_top2),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (group.size >= 3) {
                        FilledTonalButton(
                            onClick = {
                                isComparePickingInBurst = !isComparePickingInBurst
                                pickedCompareKeys.clear()
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (isComparePickingInBurst) stringResource(R.string.common_cancel) else stringResource(R.string.burst_pick_any2),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = { onToggleSelectAllInGroup(group.photos) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (allGroupSelected) stringResource(R.string.common_cancel) else stringResource(R.string.common_select_all),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BurstFocusPhotoCard(
    photo: SdPhoto,
    indexInBurst: Int,
    score: BurstPhotoScore?,
    isRecommended: Boolean,
    isSelected: Boolean,
    showRatingBadges: Boolean,
    isHiddenForHero: Boolean,
    isComparePicking: Boolean,
    comparePickSlot: Int,
    thumbLoader: coil.ImageLoader?,
    isInspection: Boolean,
    onBoundsMeasured: (Rect) -> Unit,
    onAspectRatio: (Float) -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(16.dp)
    val borderColor = when {
        comparePickSlot >= 0 -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.primary
        isRecommended -> MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
        else -> Color.White.copy(alpha = 0.14f)
    }
    val borderWidth = if (comparePickSlot >= 0 || isSelected || isRecommended) 2.dp else 1.dp

    // Separate corner-badge & border reveal from photo handoff: photo swaps pixel-instantly
    // on Hero landing, while all 4 corner icons & card border smoothly fade + scale in over 220ms.
    val badgeReveal = remember(photo.key) { Animatable(if (isHiddenForHero) 0f else 1f) }
    LaunchedEffect(isHiddenForHero) {
        if (isHiddenForHero) {
            badgeReveal.snapTo(0f)
        } else if (badgeReveal.value < 0.99f) {
            badgeReveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = BurstEmphasizedDecelerate)
            )
        }
    }
    val badgeRevealVal = badgeReveal.value.coerceIn(0f, 1f)
    val badgeRevealScale = lerp(0.88f, 1f, badgeRevealVal)
    val animatedBorderColor = borderColor.copy(alpha = borderColor.alpha * badgeRevealVal)
    val targetPhotoAlpha = if (showRatingBadges && photo.flag == PhotoFlag.REJECTED) 0.48f else 1f

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    onBoundsMeasured(coords.boundsInRoot())
                }
            }
            .graphicsLayer {
                alpha = if (isHiddenForHero) 0f else 1f
            }
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(BorderStroke(borderWidth, animatedBorderColor), shape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        if (isInspection || thumbLoader == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "#${indexInBurst + 1}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(OtgThumbRequest(photo, OtgImageQuality.GRID_THUMB))
                    .crossfade(false)
                    .build(),
                imageLoader = thumbLoader,
                contentDescription = photo.name,
                contentScale = ContentScale.Crop,
                onSuccess = { res ->
                    val d = res.result.drawable
                    if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                        onAspectRatio(d.intrinsicWidth.toFloat() / d.intrinsicHeight.toFloat())
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = lerp(1f, targetPhotoAlpha, badgeRevealVal)
                    }
            )
        }

        // Top-Start: Recommended / Closed-Eye / Score badge
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(7.dp)
                .graphicsLayer {
                    alpha = badgeRevealVal
                    scaleX = badgeRevealScale
                    scaleY = badgeRevealScale
                }
        ) {
            if (isRecommended && score != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.94f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = stringResource(R.string.burst_badge_best),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = if (score.isOriginalRefined) stringResource(R.string.burst_badge_best_1to1) else stringResource(R.string.burst_badge_best),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            } else if (score?.eyesClosed == true) {
                Surface(
                    shape = CircleShape,
                    color = LocalCardPickColors.current.darkroomRejectBadgeBg
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VisibilityOff,
                            contentDescription = stringResource(R.string.burst_badge_blink),
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = stringResource(R.string.burst_badge_blink),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color.White
                        )
                    }
                }
            } else if (showRatingBadges && photo.flag != PhotoFlag.NONE) {
                val isPicked = photo.flag == PhotoFlag.PICKED
                val cardPickColors = LocalCardPickColors.current
                Surface(
                    color = if (isPicked) cardPickColors.darkroomPickBadgeBg else cardPickColors.darkroomRejectBadgeBg,
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = if (isPicked) Icons.Rounded.Flag else Icons.Rounded.Block,
                        contentDescription = if (isPicked) stringResource(R.string.preview_flag_pick_cd) else stringResource(R.string.preview_flag_reject_cd),
                        tint = Color.White,
                        modifier = Modifier
                            .padding(4.dp)
                            .size(12.dp)
                    )
                }
            }
        }

        // Top-End: Compare-pick slot (A/B) OR Selection checkbox
        if (isComparePicking) {
            if (comparePickSlot >= 0) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .graphicsLayer {
                            alpha = badgeRevealVal
                            scaleX = badgeRevealScale
                            scaleY = badgeRevealScale
                        }
                ) {
                    Text(
                        text = if (comparePickSlot == 0) "A" else "B",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleSelect
                    )
                    .padding(7.dp)
                    .graphicsLayer {
                        alpha = badgeRevealVal
                        scaleX = badgeRevealScale
                        scaleY = badgeRevealScale
                    }
            ) {
                AnimatedContent(
                    targetState = isSelected,
                    transitionSpec = {
                        (fadeIn(tween(140)) + scaleIn(initialScale = 0.82f, animationSpec = tween(150))) togetherWith
                            (fadeOut(tween(100)) + scaleOut(targetScale = 0.82f, animationSpec = tween(100)))
                    },
                    label = "burstCardCheck"
                ) { sel ->
                    Icon(
                        imageVector = if (sel) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = if (sel) stringResource(R.string.grid_selected_cd) else stringResource(R.string.grid_unselected_cd),
                        tint = if (sel) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.92f),
                        modifier = Modifier
                            .size(22.dp)
                            .background(
                                color = if (sel) MaterialTheme.colorScheme.surface else Color.Black.copy(alpha = 0.30f),
                                shape = CircleShape
                            )
                    )
                }
            }
        }

        // Bottom-Start: Score pill (when auto-scoring enabled) or imported badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(7.dp)
                .graphicsLayer {
                    alpha = badgeRevealVal
                    scaleX = badgeRevealScale
                    scaleY = badgeRevealScale
                }
        ) {
            if (score != null) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.64f)
                ) {
                    Text(
                        text = if (score.isOriginalRefined && !isRecommended) {
                            "${score.displayScore100} · 1:1"
                        } else {
                            "${score.displayScore100}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            if (photo.imported) {
                Surface(
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DownloadDone,
                        contentDescription = stringResource(R.string.grid_imported_cd),
                        tint = Color.White,
                        modifier = Modifier
                            .padding(3.dp)
                            .size(11.dp)
                    )
                }
            }
        }

        // Bottom-End: Star rating (if rated) or sequence index
        if (showRatingBadges && photo.rating > 0) {
            Surface(
                color = Color.Black.copy(alpha = 0.68f),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .graphicsLayer {
                        alpha = badgeRevealVal
                        scaleX = badgeRevealScale
                        scaleY = badgeRevealScale
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = LocalCardPickColors.current.darkroomStarTint,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = "${photo.rating}",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        } else {
            Surface(
                color = Color.Black.copy(alpha = 0.56f),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .graphicsLayer {
                        alpha = badgeRevealVal
                        scaleX = badgeRevealScale
                        scaleY = badgeRevealScale
                    }
            ) {
                Text(
                    text = "${indexInBurst + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = Color.White.copy(alpha = 0.9f),
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}
