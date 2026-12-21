package com.cardpick.app.data

import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PortraitQualityScorerTest {

    @Test
    fun customWeightsShiftWinnerBetweenSharpNeutralAndExpressiveSmile() {
        val sharpNeutral = PortraitFaceSignals(
            faceDetected = true,
            eyeBlinkLeft = 0.05f,
            eyeBlinkRight = 0.05f,
            mouthSmileLeft = 0.05f,
            mouthSmileRight = 0.05f,
            jawOpen = 0.02f
        )
        val slightlySofterSmile = PortraitFaceSignals(
            faceDetected = true,
            eyeBlinkLeft = 0.05f,
            eyeBlinkRight = 0.05f,
            mouthSmileLeft = 0.85f,
            mouthSmileRight = 0.85f,
            jawOpen = 0.08f
        )

        val pureSharpWeights = PortraitScoringWeights(
            sharpness = PortraitWeightPreset.PURE_SHARPNESS.sharpness,
            eyesOpen = PortraitWeightPreset.PURE_SHARPNESS.eyesOpen,
            expression = PortraitWeightPreset.PURE_SHARPNESS.expression
        )
        val sharpA = PortraitQualityScorer.computeWeightedScore("A", 0.92f, sharpNeutral, pureSharpWeights)
        val smileB = PortraitQualityScorer.computeWeightedScore("B", 0.78f, slightlySofterSmile, pureSharpWeights)
        assertTrue("Pure sharpness preset should prefer sharper frame", sharpA.totalScore > smileB.totalScore)

        val candidWeights = PortraitScoringWeights(
            sharpness = PortraitWeightPreset.CANDID_EXPRESSION.sharpness,
            eyesOpen = PortraitWeightPreset.CANDID_EXPRESSION.eyesOpen,
            expression = PortraitWeightPreset.CANDID_EXPRESSION.expression
        )
        val sharpA2 = PortraitQualityScorer.computeWeightedScore("A", 0.84f, sharpNeutral, candidWeights)
        val smileB2 = PortraitQualityScorer.computeWeightedScore("B", 0.78f, slightlySofterSmile, candidWeights)
        assertTrue("Candid expression preset should prefer natural smile when sharpness is close", smileB2.totalScore > sharpA2.totalScore)
    }

    @Test
    fun closedEyesReceiveStrongPenaltyEvenWhenSharp() {
        val openEyes = PortraitFaceSignals(
            faceDetected = true,
            eyeBlinkLeft = 0.08f,
            eyeBlinkRight = 0.10f,
            mouthSmileLeft = 0.30f,
            mouthSmileRight = 0.30f
        )
        val closedEyes = PortraitFaceSignals(
            faceDetected = true,
            eyeBlinkLeft = 0.88f,
            eyeBlinkRight = 0.84f,
            mouthSmileLeft = 0.50f,
            mouthSmileRight = 0.50f
        )

        val openScore = PortraitQualityScorer.computeWeightedScore("open", 0.72f, openEyes)
        val closedScore = PortraitQualityScorer.computeWeightedScore("closed", 0.96f, closedEyes)

        assertFalse(openScore.eyesClosed)
        assertTrue(closedScore.eyesClosed)
        assertTrue(
            "Open-eyed photo must outrank sharper closed-eye photo",
            openScore.totalScore > closedScore.totalScore
        )
    }

    @Test
    fun noFaceFallsBackCleanlyToSharpness() {
        val score = PortraitQualityScorer.computeWeightedScore(
            photoKey = "landscape",
            sharpnessNorm = 0.81f,
            faceSignals = PortraitFaceSignals.NoFace
        )
        assertFalse(score.faceDetected)
        assertFalse(score.eyesClosed)
        assertEquals(0.81f, score.totalScore, 0.001f)
        assertEquals(0.81f, score.sharpnessScore, 0.001f)
    }

    @Test
    fun stage2FinalistSelectionTriggersOnlyForCloseOpenEyedContenders() {
        val closeScores = listOf(
            BurstPhotoScore("p1", 0.86f, 0.85f, 0.95f, 0.80f, true, eyesClosed = false),
            BurstPhotoScore("p2", 0.83f, 0.82f, 0.94f, 0.78f, true, eyesClosed = false),
            BurstPhotoScore("p3", 0.81f, 0.80f, 0.92f, 0.75f, true, eyesClosed = false),
            BurstPhotoScore("p4", 0.85f, 0.90f, 0.10f, 0.70f, true, eyesClosed = true) // excluded: closed eyes
        )
        val finalists = PortraitQualityScorer.selectStage2Finalists(closeScores)
        assertEquals(listOf("p1", "p2", "p3"), finalists)

        // Clear winner with large margin (>0.12) -> no Stage 2 OTG fetch needed
        val clearWinner = listOf(
            BurstPhotoScore("p1", 0.92f, 0.94f, 0.96f, 0.85f, true, eyesClosed = false),
            BurstPhotoScore("p2", 0.65f, 0.62f, 0.90f, 0.60f, true, eyesClosed = false)
        )
        assertTrue(PortraitQualityScorer.selectStage2Finalists(clearWinner).isEmpty())

        // Already refined -> do not re-trigger Stage 2
        val alreadyRefined = closeScores.take(2).map { it.copy(isOriginalRefined = true) }
        assertTrue(PortraitQualityScorer.selectStage2Finalists(alreadyRefined).isEmpty())
    }

    @Test
    fun denoisedSharpnessSeparatesCrispEdgesFromBlurrySmoothGradient() {
        val w = 32
        val h = 32
        // Sharp checkerboard / striped eyelash pattern
        val sharpLuma = FloatArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if ((x / 2 + y / 2) % 2 == 0) 220f else 30f
        }
        // Soft blurry gradient
        val blurryLuma = FloatArray(w * h) { idx ->
            val x = idx % w
            100f + x * 1.5f
        }

        val sharpScore = PortraitQualityScorer.computeDenoisedSharpness(sharpLuma, w, h)
        val blurryScore = PortraitQualityScorer.computeDenoisedSharpness(blurryLuma, w, h)

        assertTrue("Sharp pattern ($sharpScore) should greatly exceed blurry gradient ($blurryScore)", sharpScore > blurryScore + 0.5f)
        assertTrue(sharpScore > 0.75f)
        assertTrue(blurryScore < 0.10f)
    }

    @Test
    fun displayNormToSensorNormMapsExifOrientationsCorrectly() {
        val (nx0, ny0) = PortraitQualityScorer.displayNormToSensorNorm(0.2f, 0.3f, ExifInterface.ORIENTATION_NORMAL)
        assertEquals(0.2f, nx0, 0.001f)
        assertEquals(0.3f, ny0, 0.001f)

        val (nx90, ny90) = PortraitQualityScorer.displayNormToSensorNorm(0.2f, 0.3f, ExifInterface.ORIENTATION_ROTATE_90)
        assertEquals(0.3f, nx90, 0.001f)
        assertEquals(0.8f, ny90, 0.001f)

        val (nx270, ny270) = PortraitQualityScorer.displayNormToSensorNorm(0.2f, 0.3f, ExifInterface.ORIENTATION_ROTATE_270)
        assertEquals(0.7f, nx270, 0.001f)
        assertEquals(0.2f, ny270, 0.001f)
    }

    @Test
    fun stage2CohortCalibrationPreservesScaleAndPreventsUnrefinedUpset() {
        val rawStage1 = mapOf(
            "p1" to RawPortraitEvaluation("p1", mpfSharpnessNorm = 0.70f, faceSignals = PortraitFaceSignals.NoFace),
            "p2" to RawPortraitEvaluation("p2", mpfSharpnessNorm = 0.67f, faceSignals = PortraitFaceSignals.NoFace),
            "p3" to RawPortraitEvaluation("p3", mpfSharpnessNorm = 0.69f, faceSignals = PortraitFaceSignals.NoFace)
        )
        val unrefined4 = RawPortraitEvaluation("p4", mpfSharpnessNorm = 0.49f, faceSignals = PortraitFaceSignals.NoFace)

        // Raw 1:1 sensor patch sharpness is lower in absolute terms than MPF, with p3 sharpest at 1:1
        val calibrated = PortraitQualityScorer.calibrateStage2Finalists(
            stage1Finalists = rawStage1,
            rawStage2Sharpness = mapOf("p1" to 0.27f, "p2" to 0.30f, "p3" to 0.31f)
        )

        val weights = PortraitScoringWeights()
        val s1 = PortraitQualityScorer.evaluateWithWeights(calibrated.getValue("p1"), weights)
        val s2 = PortraitQualityScorer.evaluateWithWeights(calibrated.getValue("p2"), weights)
        val s3 = PortraitQualityScorer.evaluateWithWeights(calibrated.getValue("p3"), weights)
        val s4 = PortraitQualityScorer.evaluateWithWeights(unrefined4, weights)

        assertTrue("1:1 sharpest finalist p3 must rank #1 over p2 and p1", s3.totalScore > s2.totalScore && s2.totalScore > s1.totalScore)
        assertTrue("Refined finalists must stay above unrefined 4th-place photo", s1.totalScore > s4.totalScore)
        assertTrue(s3.isOriginalRefined && s2.isOriginalRefined && s1.isOriginalRefined)
        assertEquals(70, s3.displayScore100)
    }

    @Test
    fun deferredImageReleaseKeepsBitmapAliveUntilAfterSharpnessComputation() {
        var bitmapRecycled = false
        var closeCount = 0
        var recycleCount = 0
        val events = mutableListOf<String>()

        val result = PortraitQualityScorer.withDeferredImageRelease(
            createImage = {
                events.add("create")
                "fake-mp-image"
            },
            closeImage = {
                events.add("close")
                closeCount++
                // Mirrors MediaPipe BitmapImageContainer.close() recycling the caller bitmap
                bitmapRecycled = true
            },
            recycleBitmap = {
                events.add("recycle")
                if (!bitmapRecycled) {
                    bitmapRecycled = true
                    recycleCount++
                }
            },
            detect = {
                events.add("detect")
                PortraitFaceSignals.NoFace
            },
            fallbackSignals = PortraitFaceSignals.NoFace,
            computeSharpness = {
                check(!bitmapRecycled) { "Bitmap was recycled before sharpness calculation" }
                events.add("sharpness")
                0.73f
            },
            buildResult = { signals, sharpness -> signals to sharpness }
        )

        assertEquals(0.73f, result.second, 0.001f)
        assertEquals(listOf("create", "detect", "sharpness", "close", "recycle"), events)
        assertEquals(1, closeCount)
        assertTrue(bitmapRecycled)
        assertEquals(0, recycleCount)

        // Detection failure must still keep bitmap alive for fallback sharpness, then release once
        bitmapRecycled = false
        closeCount = 0
        events.clear()
        val fallbackResult = PortraitQualityScorer.withDeferredImageRelease(
            createImage = {
                events.add("create")
                "fake-mp-image"
            },
            closeImage = {
                events.add("close")
                closeCount++
                bitmapRecycled = true
            },
            recycleBitmap = {
                events.add("recycle")
                bitmapRecycled = true
            },
            detect = {
                events.add("detect-throw")
                throw IllegalStateException("detector failed")
            },
            fallbackSignals = PortraitFaceSignals.NoFace,
            computeSharpness = {
                check(!bitmapRecycled) { "Bitmap was recycled before fallback sharpness calculation" }
                events.add("sharpness")
                0.42f
            },
            buildResult = { _, sharpness -> sharpness }
        )
        assertEquals(0.42f, fallbackResult, 0.001f)
        assertEquals(listOf("create", "detect-throw", "sharpness", "close", "recycle"), events)
        assertEquals(1, closeCount)
        assertTrue(bitmapRecycled)

        // Sharpness failure must still close MPImage and recycle bitmap in finally
        bitmapRecycled = false
        closeCount = 0
        val sharpnessFailure = runCatching {
            PortraitQualityScorer.withDeferredImageRelease(
                createImage = { "fake-mp-image" },
                closeImage = {
                    closeCount++
                    bitmapRecycled = true
                },
                recycleBitmap = { bitmapRecycled = true },
                detect = { PortraitFaceSignals.NoFace },
                fallbackSignals = PortraitFaceSignals.NoFace,
                computeSharpness = { throw IllegalArgumentException("bad roi") },
                buildResult = { _, sharpness -> sharpness }
            )
        }
        assertTrue(sharpnessFailure.isFailure)
        assertEquals(1, closeCount)
        assertTrue(bitmapRecycled)
    }
}
