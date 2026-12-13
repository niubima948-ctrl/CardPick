package com.cardpick.app.ui

/**
 * Pure Kotlin math for synchronized dual-photo zoom/pan, unlock-and-realign relative offsets,
 * automatic 90° rotation detection, center-flush pane height sizing, 1:1 inspection zoom toggling,
 * and arena candidate stepping in split-screen comparison.
 */
enum class ComparePane {
    TOP,
    BOTTOM
}

/**
 * Viewport transform normalized to a pane's 1x fitted image dimensions:
 * - [scale]: magnification factor in `[1f, maxScale]`
 * - [normPanX]: `offsetPx.x / fittedWidthPx`
 * - [normPanY]: `offsetPx.y / fittedHeightPx`
 */
data class NormalizedTransform(
    val scale: Float = 1f,
    val normPanX: Float = 0f,
    val normPanY: Float = 0f
)

/**
 * Holds both panes' normalized transforms and the locked relative relationship.
 *
 * Relative pan delta is stored in **image-space** coordinates (`normPan / scale`), so once the
 * user unlocks, aligns a slight handheld framing shift between shot A and shot B, and re-locks,
 * the aligned subject stays locked together across subsequent zoom-in, zoom-out, and panning.
 */
data class CompareSyncState(
    val top: NormalizedTransform = NormalizedTransform(),
    val bottom: NormalizedTransform = NormalizedTransform(),
    val isLocked: Boolean = true,
    val relativeScaleRatio: Float = 1f,
    val relativeImageShiftX: Float = 0f,
    val relativeImageShiftY: Float = 0f
)

object CompareSyncMath {
    const val DEFAULT_MAX_SCALE: Float = 12f
    const val ONE_TO_ONE_INSPECT_SCALE: Float = 3.2f
    private const val PORTRAIT_PAIR_MAX_ASPECT: Float = 0.92f

    /**
     * Returns true when BOTH photos are portrait (e.g. 2:3 ~ 0.667), allowing the top/bottom
     * split panes to automatically reuse 90° rotation so both fill horizontal width (turning
     * into side-by-side full-screen comparison when the user holds the phone horizontally).
     */
    fun shouldAutoRotatePortraitPair(aspectTop: Float, aspectBottom: Float): Boolean {
        return aspectTop in 0.1f..PORTRAIT_PAIR_MAX_ASPECT &&
            aspectBottom in 0.1f..PORTRAIT_PAIR_MAX_ASPECT
    }

    /**
     * Computes the exact tight pane height so the fitted photo touches the center split hairline
     * with zero vertical letterbox gap while never exceeding [maxPaneHeightPx].
     */
    fun computeCenterFlushPaneHeightPx(
        containerWidthPx: Float,
        maxPaneHeightPx: Float,
        effectiveAspect: Float
    ): Float {
        if (containerWidthPx <= 1f || maxPaneHeightPx <= 1f) return maxPaneHeightPx.coerceAtLeast(1f)
        val safeAspect = effectiveAspect.coerceIn(0.2f, 5f)
        val naturalHeight = containerWidthPx / safeAspect
        return naturalHeight.coerceAtMost(maxPaneHeightPx).coerceAtLeast(1f)
    }

    /**
     * Cycles the bottom candidate photo (Photo B) forward (+1) or backward (-1) across [photoKeys],
     * wrapping cleanly around list boundaries and automatically skipping [anchorKey] (Photo A).
     * Returns null when fewer than 2 distinct photos are available.
     */
    fun stepCandidateKey(
        photoKeys: List<String>,
        anchorKey: String,
        currentBottomKey: String,
        delta: Int
    ): String? {
        if (photoKeys.size < 2 || delta == 0) return null
        val step = if (delta > 0) 1 else -1
        val currentIdx = photoKeys.indexOf(currentBottomKey).takeIf { it >= 0 }
            ?: photoKeys.indexOf(anchorKey).takeIf { it >= 0 }
            ?: 0
        val size = photoKeys.size
        for (attempt in 1..size) {
            val candidateIdx = ((currentIdx + step * attempt) % size + size) % size
            val candidate = photoKeys[candidateIdx]
            if (candidate != anchorKey) {
                return candidate
            }
        }
        return null
    }

    /**
     * Toggles one-tap 1:1 inspection zoom:
     * - If either pane is currently zoomed (`> 1.05f`), resets both panes to `1.0×` fit.
     * - Otherwise zooms both panes symmetrically to [inspectScale] (preserving any locked
     *   relative image shift if already locked, or re-centering cleanly at 1:1).
     */
    fun toggleOneToOneZoom(
        state: CompareSyncState,
        inspectScale: Float = ONE_TO_ONE_INSPECT_SCALE,
        maxScale: Float = DEFAULT_MAX_SCALE
    ): CompareSyncState {
        val isZoomed = state.top.scale > 1.05f || state.bottom.scale > 1.05f
        if (isZoomed) {
            return CompareSyncState(
                top = NormalizedTransform(scale = 1f, normPanX = 0f, normPanY = 0f),
                bottom = NormalizedTransform(scale = 1f, normPanX = 0f, normPanY = 0f),
                isLocked = state.isLocked,
                relativeScaleRatio = 1f,
                relativeImageShiftX = 0f,
                relativeImageShiftY = 0f
            )
        }
        val target = inspectScale.coerceIn(1f, maxScale)
        return CompareSyncState(
            top = NormalizedTransform(scale = target, normPanX = 0f, normPanY = 0f),
            bottom = NormalizedTransform(scale = target, normPanX = 0f, normPanY = 0f),
            isLocked = state.isLocked,
            relativeScaleRatio = 1f,
            relativeImageShiftX = 0f,
            relativeImageShiftY = 0f
        )
    }

    /**
     * Converts pixel pan offset into normalized fitted-image coordinates.
     */
    fun toNormalized(
        scale: Float,
        offsetPxX: Float,
        offsetPxY: Float,
        fittedWidthPx: Float,
        fittedHeightPx: Float
    ): NormalizedTransform {
        val safeScale = scale.coerceAtLeast(1f)
        val nx = if (fittedWidthPx > 1f) offsetPxX / fittedWidthPx else 0f
        val ny = if (fittedHeightPx > 1f) offsetPxY / fittedHeightPx else 0f
        return NormalizedTransform(
            scale = safeScale,
            normPanX = nx,
            normPanY = ny
        )
    }

    /**
     * Applies a user gesture update from [sourcePane].
     * - When unlocked, only [sourcePane] updates.
     * - When locked, the peer pane tracks [sourcePane] while preserving [CompareSyncState.relativeScaleRatio]
     *   and image-space framing offset ([CompareSyncState.relativeImageShiftX]/[CompareSyncState.relativeImageShiftY]).
     */
    fun applyPaneTransform(
        state: CompareSyncState,
        sourcePane: ComparePane,
        newTransform: NormalizedTransform,
        maxScale: Float = DEFAULT_MAX_SCALE
    ): CompareSyncState {
        val clampedSource = newTransform.copy(
            scale = newTransform.scale.coerceIn(1f, maxScale)
        )
        if (!state.isLocked) {
            return when (sourcePane) {
                ComparePane.TOP -> state.copy(top = clampedSource)
                ComparePane.BOTTOM -> state.copy(bottom = clampedSource)
            }
        }

        val ratio = state.relativeScaleRatio.coerceIn(1f / maxScale, maxScale)
        return when (sourcePane) {
            ComparePane.TOP -> {
                val peerScale = (clampedSource.scale * ratio).coerceIn(1f, maxScale)
                val peerPanX = if (peerScale <= 1.001f) {
                    0f
                } else {
                    (clampedSource.normPanX / clampedSource.scale + state.relativeImageShiftX) * peerScale
                }
                val peerPanY = if (peerScale <= 1.001f) {
                    0f
                } else {
                    (clampedSource.normPanY / clampedSource.scale + state.relativeImageShiftY) * peerScale
                }
                state.copy(
                    top = clampedSource,
                    bottom = NormalizedTransform(
                        scale = peerScale,
                        normPanX = peerPanX,
                        normPanY = peerPanY
                    )
                )
            }

            ComparePane.BOTTOM -> {
                val peerScale = (clampedSource.scale / ratio).coerceIn(1f, maxScale)
                val peerPanX = if (peerScale <= 1.001f) {
                    0f
                } else {
                    (clampedSource.normPanX / clampedSource.scale - state.relativeImageShiftX) * peerScale
                }
                val peerPanY = if (peerScale <= 1.001f) {
                    0f
                } else {
                    (clampedSource.normPanY / clampedSource.scale - state.relativeImageShiftY) * peerScale
                }
                state.copy(
                    top = NormalizedTransform(
                        scale = peerScale,
                        normPanX = peerPanX,
                        normPanY = peerPanY
                    ),
                    bottom = clampedSource
                )
            }
        }
    }

    /**
     * Toggles sync lock:
     * - Locking captures the current relative scale ratio and image-space pan offset between bottom and top.
     * - Unlocking preserves current transforms so either pane can be fine-tuned independently.
     */
    fun toggleLock(
        state: CompareSyncState,
        maxScale: Float = DEFAULT_MAX_SCALE
    ): CompareSyncState {
        return if (state.isLocked) {
            state.copy(isLocked = false)
        } else {
            val topScale = state.top.scale.coerceAtLeast(1f)
            val bottomScale = state.bottom.scale.coerceAtLeast(1f)
            val relRatio = (bottomScale / topScale).coerceIn(1f / maxScale, maxScale)
            val relShiftX = (state.bottom.normPanX / bottomScale) - (state.top.normPanX / topScale)
            val relShiftY = (state.bottom.normPanY / bottomScale) - (state.top.normPanY / topScale)
            state.copy(
                isLocked = true,
                relativeScaleRatio = relRatio,
                relativeImageShiftX = relShiftX,
                relativeImageShiftY = relShiftY
            )
        }
    }

    /**
     * Resets both panes to 1x centered while keeping lock enabled and clearing relative offset.
     */

    /**
     * Computes a normalized viewport transform that centers the given display-oriented
     * focus point (`normX`, `normY` in `[0, 1]`) at [scale], accounting for 90° clockwise rotation.
     */
    fun focusPointTargetTransform(
        focusNormX: Float?,
        focusNormY: Float?,
        scale: Float,
        rotate90: Boolean,
        maxScale: Float = DEFAULT_MAX_SCALE
    ): NormalizedTransform {
        val safeScale = scale.coerceIn(1f, maxScale)
        if (focusNormX == null || focusNormY == null || safeScale <= 1.001f) {
            return NormalizedTransform(scale = safeScale, normPanX = 0f, normPanY = 0f)
        }
        val fx = focusNormX.coerceIn(0f, 1f)
        val fy = focusNormY.coerceIn(0f, 1f)
        val normPanX = if (rotate90) (fy - 0.5f) * safeScale else -(fx - 0.5f) * safeScale
        val normPanY = if (rotate90) -(fx - 0.5f) * safeScale else -(fy - 0.5f) * safeScale
        return NormalizedTransform(
            scale = safeScale,
            normPanX = normPanX,
            normPanY = normPanY
        )
    }

    /**
     * Zooms Photo A and Photo B simultaneously onto their respective focus points and captures
     * the exact image-space relative shift between them so subsequent locked panning moves both
     * photos in sync relative to their own focus subjects.
     */
    fun zoomToFocusPoints(
        state: CompareSyncState,
        topFocusNormX: Float?,
        topFocusNormY: Float?,
        bottomFocusNormX: Float?,
        bottomFocusNormY: Float?,
        rotate90: Boolean,
        inspectScale: Float = ONE_TO_ONE_INSPECT_SCALE,
        maxScale: Float = DEFAULT_MAX_SCALE
    ): CompareSyncState {
        val targetScale = inspectScale.coerceIn(1f, maxScale)
        val topT = focusPointTargetTransform(topFocusNormX, topFocusNormY, targetScale, rotate90, maxScale)
        val bottomT = focusPointTargetTransform(bottomFocusNormX, bottomFocusNormY, targetScale, rotate90, maxScale)
        val relShiftX = (bottomT.normPanX / targetScale) - (topT.normPanX / targetScale)
        val relShiftY = (bottomT.normPanY / targetScale) - (topT.normPanY / targetScale)
        return CompareSyncState(
            top = topT,
            bottom = bottomT,
            isLocked = state.isLocked,
            relativeScaleRatio = 1f,
            relativeImageShiftX = relShiftX,
            relativeImageShiftY = relShiftY
        )
    }

    fun reset(): CompareSyncState = CompareSyncState()
}
