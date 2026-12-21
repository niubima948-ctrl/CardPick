package com.cardpick.app

/**
 * Global feature flags (single source of truth).
 *
 * Underlying implementations and resources remain intact so flipping a flag back to `true`
 * restores the gated feature and all its UI / scheduling entry points.
 */
object FeatureFlags {
    /**
     * Gates on-device AI portrait quality scoring (MediaPipe Face Landmarker),
     * Stage 2 1:1 original eye sharpness refinement, smart burst pick badges,
     * and related settings entries / modals.
     *
     * Note: Normal burst stacking and burst detection mode (including dHash
     * visual-similarity grouping in [com.cardpick.app.data.BurstGrouper]) remain
     * completely independent and are NOT gated by this flag.
     */
    const val ENABLE_AI_SCORING: Boolean = false
}
