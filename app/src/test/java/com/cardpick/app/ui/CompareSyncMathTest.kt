package com.cardpick.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompareSyncMathTest {

    @Test
    fun lockedDefaultSyncTracksOneToOneInBothDirections() {
        val initial = CompareSyncState()

        val afterTop = CompareSyncMath.applyPaneTransform(
            state = initial,
            sourcePane = ComparePane.TOP,
            newTransform = NormalizedTransform(scale = 3.0f, normPanX = 0.24f, normPanY = -0.18f)
        )
        assertEquals(3.0f, afterTop.top.scale, 1e-4f)
        assertEquals(3.0f, afterTop.bottom.scale, 1e-4f)
        assertEquals(0.24f, afterTop.bottom.normPanX, 1e-4f)
        assertEquals(-0.18f, afterTop.bottom.normPanY, 1e-4f)

        val afterBottom = CompareSyncMath.applyPaneTransform(
            state = afterTop,
            sourcePane = ComparePane.BOTTOM,
            newTransform = NormalizedTransform(scale = 5.0f, normPanX = -0.35f, normPanY = 0.40f)
        )
        assertEquals(5.0f, afterBottom.top.scale, 1e-4f)
        assertEquals(-0.35f, afterBottom.top.normPanX, 1e-4f)
        assertEquals(0.40f, afterBottom.top.normPanY, 1e-4f)
    }

    @Test
    fun unlockFineTuneAndRelockPreservesImageSpaceOffsetAcrossZooms() {
        // 1. Both zoomed to 2x at center
        var state = CompareSyncMath.applyPaneTransform(
            state = CompareSyncState(),
            sourcePane = ComparePane.TOP,
            newTransform = NormalizedTransform(scale = 2.0f, normPanX = 0f, normPanY = 0f)
        )

        // 2. Unlock and shift Bottom right by +0.10 normalized (which at 2x is +0.05 image-space shift)
        state = CompareSyncMath.toggleLock(state)
        assertFalse(state.isLocked)

        state = CompareSyncMath.applyPaneTransform(
            state = state,
            sourcePane = ComparePane.BOTTOM,
            newTransform = NormalizedTransform(scale = 2.0f, normPanX = 0.10f, normPanY = -0.06f)
        )
        // Top must remain completely untouched while unlocked
        assertEquals(2.0f, state.top.scale, 1e-4f)
        assertEquals(0f, state.top.normPanX, 1e-4f)
        assertEquals(0f, state.top.normPanY, 1e-4f)

        // 3. Re-lock: captures relativeImageShiftX = +0.05, relativeImageShiftY = -0.03
        state = CompareSyncMath.toggleLock(state)
        assertTrue(state.isLocked)
        assertEquals(1.0f, state.relativeScaleRatio, 1e-4f)
        assertEquals(0.05f, state.relativeImageShiftX, 1e-4f)
        assertEquals(-0.03f, state.relativeImageShiftY, 1e-4f)

        // 4. Zoom Top to 4x and pan Top to (+0.40, +0.20) -> Top image-space = (+0.10, +0.05)
        // Bottom should stay aligned at image-space (+0.15, +0.02) -> normPan at 4x = (+0.60, +0.08)
        state = CompareSyncMath.applyPaneTransform(
            state = state,
            sourcePane = ComparePane.TOP,
            newTransform = NormalizedTransform(scale = 4.0f, normPanX = 0.40f, normPanY = 0.20f)
        )
        assertEquals(4.0f, state.bottom.scale, 1e-4f)
        assertEquals(0.60f, state.bottom.normPanX, 1e-4f)
        assertEquals(0.08f, state.bottom.normPanY, 1e-4f)

        // 5. Reverse-drive from Bottom back to 2x at (+0.10, -0.06) -> Top returns to (0, 0)
        state = CompareSyncMath.applyPaneTransform(
            state = state,
            sourcePane = ComparePane.BOTTOM,
            newTransform = NormalizedTransform(scale = 2.0f, normPanX = 0.10f, normPanY = -0.06f)
        )
        assertEquals(2.0f, state.top.scale, 1e-4f)
        assertEquals(0f, state.top.normPanX, 1e-4f)
        assertEquals(0f, state.top.normPanY, 1e-4f)
    }

    @Test
    fun unlockScaleDifferenceIsPreservedAndClampedOnRelock() {
        var state = CompareSyncMath.toggleLock(CompareSyncState())
        state = CompareSyncMath.applyPaneTransform(
            state = state,
            sourcePane = ComparePane.TOP,
            newTransform = NormalizedTransform(scale = 2.0f)
        )
        state = CompareSyncMath.applyPaneTransform(
            state = state,
            sourcePane = ComparePane.BOTTOM,
            newTransform = NormalizedTransform(scale = 3.0f)
        )
        state = CompareSyncMath.toggleLock(state)
        assertEquals(1.5f, state.relativeScaleRatio, 1e-4f)

        // Scaling Top to 4x scales Bottom to 6x
        val zoomed = CompareSyncMath.applyPaneTransform(
            state = state,
            sourcePane = ComparePane.TOP,
            newTransform = NormalizedTransform(scale = 4.0f)
        )
        assertEquals(6.0f, zoomed.bottom.scale, 1e-4f)

        // Scaling Top to 10x clamps Bottom at DEFAULT_MAX_SCALE (12x)
        val clamped = CompareSyncMath.applyPaneTransform(
            state = state,
            sourcePane = ComparePane.TOP,
            newTransform = NormalizedTransform(scale = 10.0f)
        )
        assertEquals(CompareSyncMath.DEFAULT_MAX_SCALE, clamped.bottom.scale, 1e-4f)
    }

    @Test
    fun autoRotatePortraitPairOnlyTriggersWhenBothPhotosArePortrait() {
        // Two 2:3 vertical Sony A7C photos -> auto rotate 90°
        assertTrue(CompareSyncMath.shouldAutoRotatePortraitPair(2f / 3f, 2f / 3f))
        // Two 4:5 vertical photos -> auto rotate 90°
        assertTrue(CompareSyncMath.shouldAutoRotatePortraitPair(0.8f, 0.75f))
        // Two 3:2 landscape photos -> stay upright
        assertFalse(CompareSyncMath.shouldAutoRotatePortraitPair(1.5f, 1.5f))
        // Mixed portrait + landscape -> stay upright
        assertFalse(CompareSyncMath.shouldAutoRotatePortraitPair(2f / 3f, 1.5f))
        assertFalse(CompareSyncMath.shouldAutoRotatePortraitPair(1.5f, 2f / 3f))
        // Invalid aspect -> false
        assertFalse(CompareSyncMath.shouldAutoRotatePortraitPair(0f, 2f / 3f))
    }

    @Test
    fun toNormalizedAndResetBehaveSafely() {
        val norm = CompareSyncMath.toNormalized(
            scale = 2.5f,
            offsetPxX = 120f,
            offsetPxY = -80f,
            fittedWidthPx = 600f,
            fittedHeightPx = 400f
        )
        assertEquals(2.5f, norm.scale, 1e-4f)
        assertEquals(0.20f, norm.normPanX, 1e-4f)
        assertEquals(-0.20f, norm.normPanY, 1e-4f)

        // Zero dimensions never produce NaN/Infinity
        val zeroSafe = CompareSyncMath.toNormalized(0.5f, 100f, 100f, 0f, 0f)
        assertEquals(1.0f, zeroSafe.scale, 1e-4f)
        assertEquals(0f, zeroSafe.normPanX, 1e-4f)
        assertEquals(0f, zeroSafe.normPanY, 1e-4f)

        val resetState = CompareSyncMath.reset()
        assertTrue(resetState.isLocked)
        assertEquals(1.0f, resetState.top.scale, 1e-4f)
        assertEquals(1.0f, resetState.bottom.scale, 1e-4f)
        assertEquals(0f, resetState.relativeImageShiftX, 1e-4f)
    }

    @Test
    fun `computeCenterFlushPaneHeightPx returns natural height when within max`() {
        val h = CompareSyncMath.computeCenterFlushPaneHeightPx(
            containerWidthPx = 1080f,
            maxPaneHeightPx = 900f,
            effectiveAspect = 1.5f
        )
        assertEquals(720f, h, 0.01f)
    }

    @Test
    fun `computeCenterFlushPaneHeightPx clamps tall portrait photo to maxPaneHeightPx`() {
        val h = CompareSyncMath.computeCenterFlushPaneHeightPx(
            containerWidthPx = 1080f,
            maxPaneHeightPx = 900f,
            effectiveAspect = 2f / 3f
        )
        assertEquals(900f, h, 0.01f)
    }

    @Test
    fun `stepCandidateKey skips anchor and wraps cleanly in both directions`() {
        val keys = listOf("p0", "p1", "p2", "p3")
        // Forward skips anchor p0 when wrapping
        assertEquals("p2", CompareSyncMath.stepCandidateKey(keys, anchorKey = "p0", currentBottomKey = "p1", delta = +1))
        assertEquals("p1", CompareSyncMath.stepCandidateKey(keys, anchorKey = "p0", currentBottomKey = "p3", delta = +1))
        // Backward skips anchor p0 when wrapping
        assertEquals("p3", CompareSyncMath.stepCandidateKey(keys, anchorKey = "p0", currentBottomKey = "p1", delta = -1))
        // Anchor in the middle is skipped cleanly
        assertEquals("p3", CompareSyncMath.stepCandidateKey(keys, anchorKey = "p2", currentBottomKey = "p1", delta = +1))
        assertEquals("p1", CompareSyncMath.stepCandidateKey(keys, anchorKey = "p2", currentBottomKey = "p3", delta = -1))
    }

    @Test
    fun `toggleOneToOneZoom zooms symmetrically from 1x and resets cleanly back to 1x`() {
        val initial = CompareSyncState()
        val zoomed = CompareSyncMath.toggleOneToOneZoom(initial)
        assertEquals(CompareSyncMath.ONE_TO_ONE_INSPECT_SCALE, zoomed.top.scale, 0.001f)
        assertEquals(CompareSyncMath.ONE_TO_ONE_INSPECT_SCALE, zoomed.bottom.scale, 0.001f)
        assertTrue(zoomed.isLocked)

        val reset = CompareSyncMath.toggleOneToOneZoom(zoomed)
        assertEquals(1f, reset.top.scale, 0.001f)
        assertEquals(1f, reset.bottom.scale, 0.001f)
        assertEquals(0f, reset.top.normPanX, 0.001f)
    }

    @Test
    fun `zoomToFocusPoints centers each pane on its own focus point and preserves relative shift`() {
        val state = CompareSyncMath.zoomToFocusPoints(
            state = CompareSyncState(isLocked = true),
            topFocusNormX = 0.5f,
            topFocusNormY = 0.5f,
            bottomFocusNormX = 0.35f,
            bottomFocusNormY = 0.4f,
            rotate90 = false,
            inspectScale = 4f
        )
        assertEquals(4f, state.top.scale, 0.001f)
        assertEquals(0f, state.top.normPanX, 0.001f)
        assertEquals(0f, state.top.normPanY, 0.001f)
        // Bottom focus point at (0.35, 0.40) -> shift (+0.15, +0.10) * 4 = (+0.60, +0.40)
        assertEquals(0.60f, state.bottom.normPanX, 0.001f)
        assertEquals(0.40f, state.bottom.normPanY, 0.001f)

        // Subsequent locked panning on top preserves bottom's relative eye offset
        val panned = CompareSyncMath.applyPaneTransform(
            state = state,
            sourcePane = ComparePane.TOP,
            newTransform = NormalizedTransform(scale = 4f, normPanX = 0.2f, normPanY = -0.1f)
        )
        assertEquals(0.80f, panned.bottom.normPanX, 0.001f)
        assertEquals(0.30f, panned.bottom.normPanY, 0.001f)
    }

    @Test
    fun `zoomToFocusPoints maps focus coordinates accurately under 90 degree rotation`() {
        val t = CompareSyncMath.focusPointTargetTransform(
            focusNormX = 0.7f,
            focusNormY = 0.3f,
            scale = 3f,
            rotate90 = true
        )
        // rotate90: normPanX = (fy - 0.5) * 3 = -0.6; normPanY = -(fx - 0.5) * 3 = -0.6
        assertEquals(-0.6f, t.normPanX, 0.001f)
        assertEquals(-0.6f, t.normPanY, 0.001f)
    }
}
