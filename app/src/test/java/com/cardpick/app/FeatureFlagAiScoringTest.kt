package com.cardpick.app

import com.cardpick.app.data.BurstDetectionMode
import com.cardpick.app.data.BurstExifHint
import com.cardpick.app.data.BurstGrouper
import com.cardpick.app.data.BurstPhotoScore
import com.cardpick.app.data.PortraitQualityScorer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureFlagAiScoringTest {

    @Test
    fun aiScoringFlagDisabledShortCircuitsExecutionEvenWhenUserPreferenceEnabled() {
        assertFalse(FeatureFlags.ENABLE_AI_SCORING)
        assertFalse(
            PortraitQualityScorer.isScoringExecutionAllowed(
                featureFlagEnabled = FeatureFlags.ENABLE_AI_SCORING,
                userSettingEnabled = true
            )
        )
        assertFalse(
            PortraitQualityScorer.isScoringExecutionAllowed(
                featureFlagEnabled = FeatureFlags.ENABLE_AI_SCORING,
                userSettingEnabled = false
            )
        )
        assertTrue(
            PortraitQualityScorer.isScoringExecutionAllowed(
                featureFlagEnabled = true,
                userSettingEnabled = true
            )
        )
        assertFalse(
            PortraitQualityScorer.isScoringExecutionAllowed(
                featureFlagEnabled = true,
                userSettingEnabled = false
            )
        )
    }

    @Test
    fun burstStackingAndDHashGroupingRemainFunctionalWhenAiScoringDisabled() {
        val entries = listOf(
            "DSC00501.JPG" to 50_000L,
            "DSC00502.JPG" to 50_300L,
            "DSC00503.JPG" to 50_600L,
            "DSC00504.JPG" to 50_900L
        )
        val exifHints = mapOf(
            "DSC00501.JPG" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 1),
            "DSC00502.JPG" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 2),
            "DSC00503.JPG" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 3),
            "DSC00504.JPG" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 4)
        )
        // First pair shares a scene; second pair is visually unrelated -> dHash splits them into 2 bursts
        val sceneA1 = 0x0F0F_0F0F_0F0F_0F0FL
        val sceneA2 = 0x0F0F_0F0F_0F0F_0F0EL
        val sceneB1 = sceneA1.inv()
        val sceneB2 = sceneB1 xor 0x1L
        val dHashes = mapOf(
            "DSC00501.JPG" to sceneA1,
            "DSC00502.JPG" to sceneA2,
            "DSC00503.JPG" to sceneB1,
            "DSC00504.JPG" to sceneB2
        )
        val dummyScores = mapOf(
            "DSC00502.JPG" to BurstPhotoScore(
                photoKey = "DSC00502.JPG",
                totalScore = 0.99f,
                sharpnessScore = 0.99f,
                eyesOpenScore = 1f,
                expressionScore = 0.9f,
                faceDetected = true,
                eyesClosed = false
            )
        )

        val effectiveAutoScoring = FeatureFlags.ENABLE_AI_SCORING && true
        val runs = BurstGrouper.buildStackedRuns(
            entries = entries,
            stackBursts = true,
            mode = BurstDetectionMode.STRICT_BURST_ONLY,
            exifHints = exifHints,
            dHashes = dHashes,
            scores = dummyScores,
            enableAutoScoring = effectiveAutoScoring
        )

        assertEquals(2, runs.size)
        assertEquals(listOf("DSC00501.JPG", "DSC00502.JPG"), runs[0].memberKeys)
        assertEquals("DSC00501.JPG", runs[0].coverKey)
        assertNull(runs[0].bestKey)
        assertEquals(listOf("DSC00503.JPG", "DSC00504.JPG"), runs[1].memberKeys)
        assertEquals("DSC00503.JPG", runs[1].coverKey)
        assertNull(runs[1].bestKey)
    }
}
