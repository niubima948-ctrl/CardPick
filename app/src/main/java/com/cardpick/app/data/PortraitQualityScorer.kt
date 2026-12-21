package com.cardpick.app.data

import android.content.Context
import com.cardpick.app.FeatureFlags
import com.cardpick.app.R
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Raw MediaPipe Face Landmarker signals extracted in Stage 1 so user weight slider changes
 * can instantaneously recompute weighted totals without re-running ML inference.
 */
data class PortraitFaceSignals(
    val faceDetected: Boolean,
    val eyeBlinkLeft: Float = 0f,
    val eyeBlinkRight: Float = 0f,
    val eyeSquintLeft: Float = 0f,
    val eyeSquintRight: Float = 0f,
    val jawOpen: Float = 0f,
    val mouthSmileLeft: Float = 0f,
    val mouthSmileRight: Float = 0f,
    val eyeLookAwayScore: Float = 0f,
    val leftEyeNormX: Float = 0.5f,
    val leftEyeNormY: Float = 0.5f,
    val rightEyeNormX: Float = 0.5f,
    val rightEyeNormY: Float = 0.5f,
    val faceBoxNormWidth: Float = 0f
) {
    val primaryEyeNormX: Float
        get() = ((leftEyeNormX + rightEyeNormX) * 0.5f).coerceIn(0.05f, 0.95f)

    val primaryEyeNormY: Float
        get() = ((leftEyeNormY + rightEyeNormY) * 0.5f).coerceIn(0.05f, 0.95f)

    companion object {
        val NoFace = PortraitFaceSignals(faceDetected = false)
    }
}

/**
 * Raw cached evaluation record per photo (independent of current weight sliders).
 */
data class RawPortraitEvaluation(
    val photoKey: String,
    val mpfSharpnessNorm: Float,
    val originalSharpnessNorm: Float? = null,
    val faceSignals: PortraitFaceSignals,
    val fallbackFocusNormX: Float? = null,
    val fallbackFocusNormY: Float? = null
) {
    val effectiveSharpnessNorm: Float
        get() = originalSharpnessNorm ?: mpfSharpnessNorm

    val isOriginalRefined: Boolean
        get() = originalSharpnessNorm != null

    val targetCropNormX: Float
        get() = when {
            faceSignals.faceDetected -> faceSignals.primaryEyeNormX
            fallbackFocusNormX != null -> fallbackFocusNormX.coerceIn(0.05f, 0.95f)
            else -> 0.5f
        }

    val targetCropNormY: Float
        get() = when {
            faceSignals.faceDetected -> faceSignals.primaryEyeNormY
            fallbackFocusNormY != null -> fallbackFocusNormY.coerceIn(0.05f, 0.95f)
            else -> 0.5f
        }
}

/**
 * Final weighted score displayed in UI and used for burst cover selection & finalist ranking.
 */
data class BurstPhotoScore(
    val photoKey: String,
    val totalScore: Float,
    val sharpnessScore: Float,
    val eyesOpenScore: Float,
    val expressionScore: Float,
    val faceDetected: Boolean,
    val eyesClosed: Boolean,
    val isOriginalRefined: Boolean = false,
    val primaryEyeNormX: Float? = null,
    val primaryEyeNormY: Float? = null,
    val tagLabel: String = ""
) {
    val displayScore100: Int
        get() = (totalScore * 100f).roundToInt().coerceIn(0, 100)
}

/**
 * MediaPipe Face Landmarker two-stage funnel portrait quality scorer.
 *
 * - Stage 1 (Automatic, Zero OTG contention):
 *   Runs sequentially on a single low-concurrency background dispatcher over locally cached
 *   1616x1080 MPF previews / thumbnails. Extracts 478-point landmarks + 52 ARKit blendshapes
 *   and computes Gaussian-denoised Tenengrad+Laplacian sharpness in the eye ROI (or AF point /
 *   center ROI when no face is present).
 * - Stage 2 (On-demand when opening a burst group, opt-in):
 *   When 2–3 open-eyed finalists have close Stage 1 scores, fetches their original JPGs via
 *   [OtgThumbnailLoader.ensureOriginalCached] (warming the original cache) and uses
 *   [BitmapRegionDecoder] to decode ONLY a 512x512 1:1 sensor pixel patch centered on the eyes
 *   (or AF point) to separate eyelash-sharp focus from subtle front/back focus.
 */
object PortraitQualityScorer {

    private const val MODEL_ASSET_PATH = "face_landmarker.task"
    private const val EYE_BLINK_CLOSED_THRESHOLD = 0.55f
    private const val CLOSED_EYE_TOTAL_PENALTY = 0.52f
    private const val STAGE2_PATCH_SIZE = 512
    private const val INIT_RETRY_COOLDOWN_MS = 30_000L
    const val DEFAULT_STAGE2_CLOSENESS_THRESHOLD = 0.12f

    // MediaPipe FaceMesh iris & eye contour indices
    private val LEFT_EYE_INDICES = intArrayOf(33, 133, 159, 145)
    private val RIGHT_EYE_INDICES = intArrayOf(362, 263, 386, 374)
    private const val LEFT_IRIS_CENTER = 468
    private const val RIGHT_IRIS_CENTER = 473

    @OptIn(ExperimentalCoroutinesApi::class)
    private val inferenceDispatcher = Dispatchers.Default.limitedParallelism(1)

    @Volatile
    private var landmarker: FaceLandmarker? = null

    @Volatile
    private var landmarkerInitFailedAtMs = 0L

    private val landmarkerLock = Any()

    /**
     * Releases the native MediaPipe [FaceLandmarker] model memory when portrait scoring is disabled
     * or the hosting ViewModel is cleared. Safe to call concurrently from any thread.
     */
    fun release() {
        val toClose: FaceLandmarker?
        synchronized(landmarkerLock) {
            toClose = landmarker
            landmarker = null
            landmarkerInitFailedAtMs = 0L
        }
        runCatching { toClose?.close() }
    }

    /**
     * Pure JVM-testable Gaussian-denoised combined Tenengrad (Sobel) + Laplacian sharpness metric.
     *
     * Applying a 3x3 Gaussian pre-filter ([1,2,1; 2,4,2; 1,2,1] / 16) suppresses high-ISO night
     * grain so noisy out-of-focus shadows do not masquerade as high-frequency sharpness.
     * Returns a smooth normalized score in `0f..1f`.
     */
    fun computeDenoisedSharpness(
        luma: FloatArray,
        width: Int,
        height: Int,
        scaleConstant: Float = 260f
    ): Float {
        if (width < 5 || height < 5 || luma.size < width * height) return 0f

        // Step 1: 3x3 Gaussian blur to suppress high-ISO single-pixel noise
        val denoised = FloatArray(width * height)
        for (y in 1 until height - 1) {
            val rowPrev = (y - 1) * width
            val rowCurr = y * width
            val rowNext = (y + 1) * width
            for (x in 1 until width - 1) {
                val sum =
                    luma[rowPrev + x - 1] + 2f * luma[rowPrev + x] + luma[rowPrev + x + 1] +
                        2f * luma[rowCurr + x - 1] + 4f * luma[rowCurr + x] + 2f * luma[rowCurr + x + 1] +
                        luma[rowNext + x - 1] + 2f * luma[rowNext + x] + luma[rowNext + x + 1]
                denoised[rowCurr + x] = sum * (1f / 16f)
            }
        }

        // Step 2: Combined Tenengrad (Sobel energy) + Laplacian energy on inner region
        var sobelEnergySum = 0.0
        var lapEnergySum = 0.0
        var count = 0
        for (y in 2 until height - 2) {
            val rowPrev = (y - 1) * width
            val rowCurr = y * width
            val rowNext = (y + 1) * width
            for (x in 2 until width - 2) {
                val tl = denoised[rowPrev + x - 1]
                val tc = denoised[rowPrev + x]
                val tr = denoised[rowPrev + x + 1]
                val ml = denoised[rowCurr + x - 1]
                val mc = denoised[rowCurr + x]
                val mr = denoised[rowCurr + x + 1]
                val bl = denoised[rowNext + x - 1]
                val bc = denoised[rowNext + x]
                val br = denoised[rowNext + x + 1]

                val gx = -tl + tr - 2f * ml + 2f * mr - bl + br
                val gy = -tl - 2f * tc - tr + bl + 2f * bc + br
                sobelEnergySum += (gx * gx + gy * gy) * 0.0625 // normalize Sobel /4^2

                val lap = tc + bc + ml + mr - 4f * mc
                lapEnergySum += lap * lap
                count++
            }
        }
        if (count == 0) return 0f

        val meanSobel = (sobelEnergySum / count).toFloat()
        val meanLap = (lapEnergySum / count).toFloat()
        val rawEnergy = meanSobel * 0.65f + meanLap * 0.35f
        if (rawEnergy <= 0f) return 0f
        return (1.0 - exp((-rawEnergy / scaleConstant.coerceAtLeast(1f)).toDouble()))
            .toFloat()
            .coerceIn(0f, 1f)
    }

    /**
     * Pure JVM-testable weighted scoring formula combining sharpness, eyes-open, and expression.
     */
    fun computeWeightedScore(
        photoKey: String,
        sharpnessNorm: Float,
        faceSignals: PortraitFaceSignals,
        weights: PortraitScoringWeights = PortraitScoringWeights(),
        isOriginalRefined: Boolean = false
    ): BurstPhotoScore {
        val sharp = sharpnessNorm.coerceIn(0f, 1f)

        // No-face fallback: rely purely on AF-point / center sharpness
        if (!faceSignals.faceDetected) {
            val tag = when {
                isOriginalRefined -> AppStrings.get(R.string.scorer_tag_1to1, "1:1 精算")
                sharp >= 0.72f -> AppStrings.get(R.string.scorer_tag_sharp, "主体清晰")
                else -> AppStrings.get(R.string.scorer_tag_scene, "场景评估")
            }
            return BurstPhotoScore(
                photoKey = photoKey,
                totalScore = sharp,
                sharpnessScore = sharp,
                eyesOpenScore = 1f,
                expressionScore = 0.5f,
                faceDetected = false,
                eyesClosed = false,
                isOriginalRefined = isOriginalRefined,
                tagLabel = tag
            )
        }

        val maxBlink = max(faceSignals.eyeBlinkLeft, faceSignals.eyeBlinkRight).coerceIn(0f, 1f)
        val avgBlink = ((faceSignals.eyeBlinkLeft + faceSignals.eyeBlinkRight) * 0.5f).coerceIn(0f, 1f)
        val avgSquint = ((faceSignals.eyeSquintLeft + faceSignals.eyeSquintRight) * 0.5f).coerceIn(0f, 1f)
        val eyesClosed = maxBlink >= EYE_BLINK_CLOSED_THRESHOLD

        val eyesOpenScore = if (eyesClosed) {
            ((1f - maxBlink) * 0.30f).coerceIn(0f, 0.22f)
        } else {
            (1f - avgBlink * 0.88f - avgSquint * 0.25f).coerceIn(0f, 1f)
        }

        val avgSmile = ((faceSignals.mouthSmileLeft + faceSignals.mouthSmileRight) * 0.5f).coerceIn(0f, 1f)
        val jawPenalty = max(0f, faceSignals.jawOpen.coerceIn(0f, 1f) - 0.28f) * 0.78f
        val gazePenalty = faceSignals.eyeLookAwayScore.coerceIn(0f, 1f) * 0.35f
        val expressionScore = (0.62f + avgSmile * 0.38f - jawPenalty - gazePenalty).coerceIn(0f, 1f)

        val weightedRaw =
            sharp * weights.normalizedSharpness +
                eyesOpenScore * weights.normalizedEyesOpen +
                expressionScore * weights.normalizedExpression

        val finalTotal = if (eyesClosed) {
            (weightedRaw * CLOSED_EYE_TOTAL_PENALTY).coerceIn(0f, 1f)
        } else {
            weightedRaw.coerceIn(0f, 1f)
        }

        val tag = when {
            eyesClosed -> AppStrings.get(R.string.scorer_tag_blink, "疑似闭眼")
            isOriginalRefined -> AppStrings.get(R.string.scorer_tag_1to1, "1:1 眼部精算")
            avgSmile >= 0.45f && sharp >= 0.65f -> AppStrings.get(R.string.scorer_tag_great_expr, "神态佳")
            sharp >= 0.72f -> AppStrings.get(R.string.scorer_tag_eye_sharp, "眼部锐利")
            else -> AppStrings.get(R.string.scorer_tag_scored, "已评估")
        }

        return BurstPhotoScore(
            photoKey = photoKey,
            totalScore = finalTotal,
            sharpnessScore = sharp,
            eyesOpenScore = eyesOpenScore,
            expressionScore = expressionScore,
            faceDetected = true,
            eyesClosed = eyesClosed,
            isOriginalRefined = isOriginalRefined,
            primaryEyeNormX = faceSignals.primaryEyeNormX,
            primaryEyeNormY = faceSignals.primaryEyeNormY,
            tagLabel = tag
        )
    }

    fun evaluateWithWeights(
        raw: RawPortraitEvaluation,
        weights: PortraitScoringWeights
    ): BurstPhotoScore {
        return computeWeightedScore(
            photoKey = raw.photoKey,
            sharpnessNorm = raw.effectiveSharpnessNorm,
            faceSignals = raw.faceSignals,
            weights = weights,
            isOriginalRefined = raw.isOriginalRefined
        )
    }

    /**
     * Pure JVM-testable Stage 2 funnel trigger decision:
     * Selects the top 2–3 open-eyed finalists ONLY when:
     * 1. At least 2 non-closed-eye candidates exist in the burst group;
     * 2. The runner-up's Stage 1 score (or sharpness) is close to the leader (within [closenessThreshold]);
     * 3. They have not already been original-refined.
     */
    fun selectStage2Finalists(
        scores: List<BurstPhotoScore>,
        maxFinalists: Int = 3,
        closenessThreshold: Float = DEFAULT_STAGE2_CLOSENESS_THRESHOLD
    ): List<String> {
        if (scores.size < 2 || maxFinalists < 2) return emptyList()
        val openEyed = scores
            .filterNot { it.eyesClosed }
            .sortedByDescending { it.totalScore }
        if (openEyed.size < 2) return emptyList()

        val leader = openEyed.first()
        val closeContenders = openEyed.filter { candidate ->
            val totalGap = abs(leader.totalScore - candidate.totalScore)
            val sharpGap = abs(leader.sharpnessScore - candidate.sharpnessScore)
            totalGap <= closenessThreshold || sharpGap <= closenessThreshold
        }.take(maxFinalists)

        if (closeContenders.size < 2) return emptyList()
        // If all contenders are already original-refined, no need to re-run Stage 2
        if (closeContenders.all { it.isOriginalRefined }) return emptyList()
        return closeContenders.map { it.photoKey }
    }

    /**
     * Cohort-calibrates Stage 2 1:1 sensor patch sharpness values onto the finalist group's Stage 1
     * scale before committing them atomically.
     *
     * Raw 1:1 24MP pixels have lower per-pixel gradient energy than 4× downscaled 1616px MPF
     * previews; without cohort calibration, refined top-3 finalists drop below unrefined lower-ranked
     * frames in the same burst. Anchoring the sharpest 1:1 finalist to the finalist cohort's Stage 1
     * sharpness peak preserves exact Stage 2 relative focus ordering while keeping all cards on one
     * consistent 0..100 scale.
     */
    fun calibrateStage2Finalists(
        stage1Finalists: Map<String, RawPortraitEvaluation>,
        rawStage2Sharpness: Map<String, Float>
    ): Map<String, RawPortraitEvaluation> {
        if (stage1Finalists.isEmpty() || rawStage2Sharpness.isEmpty()) return emptyMap()
        val validEntries = rawStage2Sharpness.filterKeys { it in stage1Finalists }
        if (validEntries.isEmpty()) return emptyMap()

        val anchorHigh = validEntries.keys
            .mapNotNull { stage1Finalists[it]?.mpfSharpnessNorm }
            .maxOrNull()
            ?.coerceIn(0f, 1f) ?: return emptyMap()
        val maxOrig = validEntries.values.maxOrNull() ?: 0f

        val calibrated = LinkedHashMap<String, RawPortraitEvaluation>(validEntries.size)
        for ((key, origSharp) in validEntries) {
            val base = stage1Finalists[key] ?: continue
            val mappedSharp = if (maxOrig <= 0.001f) {
                base.mpfSharpnessNorm
            } else {
                val relRatio = (origSharp / maxOrig).coerceIn(0f, 1f)
                (anchorHigh * (0.45f + 0.55f * relRatio)).coerceIn(0f, 1f)
            }
            calibrated[key] = base.copy(originalSharpnessNorm = mappedSharp)
        }
        return calibrated
    }

    /**
     * Returns whether AI scoring execution is permitted by both the global feature flag
     * and the user's persisted preference.
     */
    internal fun isScoringExecutionAllowed(
        featureFlagEnabled: Boolean = FeatureFlags.ENABLE_AI_SCORING,
        userSettingEnabled: Boolean = true
    ): Boolean = featureFlagEnabled && userSettingEnabled

    /**
     * Computes raw 1:1 original patch sharpness for a single finalist without mutating Stage 1 scale.
     * Call [calibrateStage2Finalists] once all finalists finish to commit atomically.
     */
    suspend fun measureOriginalEyeSharpness(
        context: Context,
        photo: SdPhoto,
        existing: RawPortraitEvaluation
    ): Float? {
        if (!isScoringExecutionAllowed()) return null
        return withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            val loadResult = OtgThumbnailLoader.ensureOriginalCached(context, photo)
            val origFile = (loadResult as? OriginalLoadResult.Success)?.file ?: return@withContext null
            withContext(inferenceDispatcher) {
                coroutineContext.ensureActive()
                computeOriginalPatchSharpness(
                    file = origFile,
                    normDisplayX = existing.targetCropNormX,
                    normDisplayY = existing.targetCropNormY
                )
            }
        }
    }

    /**
     * Runs face detection and sharpness scoring against the same decoded bitmap while deferring
     * [closeImage] until after [computeSharpness] completes. MediaPipe's
     * `BitmapImageContainer.close()` calls `bitmap.recycle()` directly on the wrapped caller
     * bitmap, so closing the `MPImage` immediately after detection breaks subsequent `getPixels()`.
     */
    internal inline fun <Image, Signals, Result> withDeferredImageRelease(
        enableDetection: Boolean = true,
        createImage: () -> Image,
        closeImage: (Image) -> Unit,
        recycleBitmap: () -> Unit,
        detect: (Image) -> Signals,
        fallbackSignals: Signals,
        computeSharpness: (Signals) -> Float,
        buildResult: (Signals, Float) -> Result
    ): Result {
        var image: Image? = null
        return try {
            val signals = if (enableDetection) {
                runCatching {
                    val created = createImage()
                    image = created
                    detect(created)
                }.getOrDefault(fallbackSignals)
            } else {
                fallbackSignals
            }
            val sharpness = computeSharpness(signals)
            buildResult(signals, sharpness)
        } finally {
            image?.let { img -> runCatching { closeImage(img) } }
            recycleBitmap()
        }
    }

    /**
     * Stage 1: Score a single photo strictly from its locally cached preview/thumbnail file.
     * Never touches OTG I/O or [OtgThumbnailLoader]'s single-concurrency channel.
     */
    suspend fun evaluateFromCachedPreview(
        context: Context,
        photo: SdPhoto,
        cachedMetadata: PhotoMetadata? = OtgThumbnailLoader.getCachedMetadata(photo)
    ): RawPortraitEvaluation? {
        if (!isScoringExecutionAllowed()) return null
        return withContext(inferenceDispatcher) {
        coroutineContext.ensureActive()
        val previewFile = OtgThumbnailLoader.getCachedPreviewFile(context, photo)
            ?: return@withContext null

        val bitmap = decodePreviewForScoring(previewFile) ?: return@withContext null
        val focusPoint = cachedMetadata?.focusPoint
        try {
            coroutineContext.ensureActive()
            val detector = getOrCreateLandmarker(context)
            withDeferredImageRelease(
                enableDetection = detector != null,
                createImage = { BitmapImageBuilder(bitmap).build() },
                closeImage = { it.close() },
                recycleBitmap = { if (!bitmap.isRecycled) bitmap.recycle() },
                detect = { mpImage ->
                    val result = detector!!.detect(mpImage)
                    extractPrimaryFaceSignals(result)
                },
                fallbackSignals = PortraitFaceSignals.NoFace,
                computeSharpness = { faceSignals ->
                    if (faceSignals.faceDetected) {
                        computeEyeRoiSharpness(bitmap, faceSignals)
                    } else {
                        val fx = focusPoint?.normX ?: 0.5f
                        val fy = focusPoint?.normY ?: 0.5f
                        computeCenteredRoiSharpness(bitmap, fx, fy, roiFraction = 0.28f)
                    }
                },
                buildResult = { faceSignals, sharpness ->
                    RawPortraitEvaluation(
                        photoKey = photo.key,
                        mpfSharpnessNorm = sharpness,
                        originalSharpnessNorm = null,
                        faceSignals = faceSignals,
                        fallbackFocusNormX = focusPoint?.normX,
                        fallbackFocusNormY = focusPoint?.normY
                    )
                }
            )
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
        }
    }

    /**
     * Stage 2: On-demand 1:1 original eye/AF-point 512x512 crop sharpness refinement for a finalist.
     * Calls [OtgThumbnailLoader.ensureOriginalCached] (which respects single-concurrency priority
     * AND warms the original cache for instant fullscreen 1:1 inspection), then decodes ONLY a
     * 512x512 sensor patch via [BitmapRegionDecoder].
     */
    suspend fun refineWithOriginalEyeCrop(
        context: Context,
        photo: SdPhoto,
        raw: RawPortraitEvaluation
    ): RawPortraitEvaluation? {
        if (!isScoringExecutionAllowed()) return null
        return withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            val origFile = when (val res = OtgThumbnailLoader.ensureOriginalCached(context, photo)) {
                is OriginalLoadResult.Success -> res.file
                is OriginalLoadResult.Failed -> return@withContext null
            }

            withContext(inferenceDispatcher) {
                coroutineContext.ensureActive()
                val refinedSharpness = computeOriginalPatchSharpness(
                    file = origFile,
                    normDisplayX = raw.targetCropNormX,
                    normDisplayY = raw.targetCropNormY
                ) ?: return@withContext null

                raw.copy(originalSharpnessNorm = refinedSharpness)
            }
        }
    }

    private fun getOrCreateLandmarker(context: Context): FaceLandmarker? {
        if (!isScoringExecutionAllowed()) return null
        landmarker?.let { return it }
        val nowMs = System.currentTimeMillis()
        val failedAt = landmarkerInitFailedAtMs
        if (failedAt > 0L && nowMs - failedAt < INIT_RETRY_COOLDOWN_MS) return null
        synchronized(landmarkerLock) {
            landmarker?.let { return it }
            val lockedFailedAt = landmarkerInitFailedAtMs
            if (lockedFailedAt > 0L && System.currentTimeMillis() - lockedFailedAt < INIT_RETRY_COOLDOWN_MS) {
                return null
            }
            return runCatching {
                val baseOptions = BaseOptions.builder()
                    .setModelAssetPath(MODEL_ASSET_PATH)
                    .build()
                val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                    .setBaseOptions(baseOptions)
                    .setRunningMode(RunningMode.IMAGE)
                    .setNumFaces(2)
                    .setMinFaceDetectionConfidence(0.45f)
                    .setMinFacePresenceConfidence(0.45f)
                    .setOutputFaceBlendshapes(true)
                    .build()
                FaceLandmarker.createFromOptions(context.applicationContext, options).also {
                    landmarker = it
                    landmarkerInitFailedAtMs = 0L
                }
            }.onFailure {
                landmarkerInitFailedAtMs = System.currentTimeMillis()
            }.getOrNull()
        }
    }

    private fun extractPrimaryFaceSignals(result: FaceLandmarkerResult): PortraitFaceSignals {
        val allFaces = result.faceLandmarks()
        if (allFaces.isEmpty()) return PortraitFaceSignals.NoFace

        // Choose largest face by horizontal bounding span
        var primaryIdx = 0
        var bestSpan = -1f
        for (i in allFaces.indices) {
            val lms = allFaces[i]
            if (lms.isEmpty()) continue
            var minX = 1f
            var maxX = 0f
            for (lm in lms) {
                if (lm.x() < minX) minX = lm.x()
                if (lm.x() > maxX) maxX = lm.x()
            }
            val span = maxX - minX
            if (span > bestSpan) {
                bestSpan = span
                primaryIdx = i
            }
        }

        val lms = allFaces[primaryIdx]
        val (leftX, leftY) = if (lms.size > LEFT_IRIS_CENTER) {
            lms[LEFT_IRIS_CENTER].x() to lms[LEFT_IRIS_CENTER].y()
        } else {
            averageLandmarkXY(lms, LEFT_EYE_INDICES)
        }
        val (rightX, rightY) = if (lms.size > RIGHT_IRIS_CENTER) {
            lms[RIGHT_IRIS_CENTER].x() to lms[RIGHT_IRIS_CENTER].y()
        } else {
            averageLandmarkXY(lms, RIGHT_EYE_INDICES)
        }

        val blendMap = HashMap<String, Float>(64)
        val blendOpt = result.faceBlendshapes()
        if (blendOpt.isPresent && primaryIdx < blendOpt.get().size) {
            for (cat in blendOpt.get()[primaryIdx]) {
                blendMap[cat.categoryName()] = cat.score()
            }
        }

        val lookAway = max(
            max(blendMap["eyeLookOutLeft"] ?: 0f, blendMap["eyeLookOutRight"] ?: 0f),
            max(
                max(blendMap["eyeLookInLeft"] ?: 0f, blendMap["eyeLookInRight"] ?: 0f),
                max(blendMap["eyeLookUpLeft"] ?: 0f, blendMap["eyeLookDownLeft"] ?: 0f)
            )
        ).coerceIn(0f, 1f)

        return PortraitFaceSignals(
            faceDetected = true,
            eyeBlinkLeft = blendMap["eyeBlinkLeft"] ?: 0f,
            eyeBlinkRight = blendMap["eyeBlinkRight"] ?: 0f,
            eyeSquintLeft = blendMap["eyeSquintLeft"] ?: 0f,
            eyeSquintRight = blendMap["eyeSquintRight"] ?: 0f,
            jawOpen = blendMap["jawOpen"] ?: 0f,
            mouthSmileLeft = blendMap["mouthSmileLeft"] ?: 0f,
            mouthSmileRight = blendMap["mouthSmileRight"] ?: 0f,
            eyeLookAwayScore = lookAway,
            leftEyeNormX = leftX.coerceIn(0f, 1f),
            leftEyeNormY = leftY.coerceIn(0f, 1f),
            rightEyeNormX = rightX.coerceIn(0f, 1f),
            rightEyeNormY = rightY.coerceIn(0f, 1f),
            faceBoxNormWidth = bestSpan.coerceIn(0f, 1f)
        )
    }

    private fun averageLandmarkXY(
        lms: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>,
        indices: IntArray
    ): Pair<Float, Float> {
        var sx = 0f
        var sy = 0f
        var count = 0
        for (idx in indices) {
            if (idx < lms.size) {
                sx += lms[idx].x()
                sy += lms[idx].y()
                count++
            }
        }
        return if (count > 0) (sx / count) to (sy / count) else 0.5f to 0.5f
    }

    private fun computeEyeRoiSharpness(bitmap: Bitmap, signals: PortraitFaceSignals): Float {
        val w = bitmap.width
        val h = bitmap.height
        val roiHalfW = ((signals.faceBoxNormWidth * 0.24f).coerceIn(0.05f, 0.16f) * w).roundToInt().coerceAtLeast(20)
        val roiHalfH = (roiHalfW * 0.72f).roundToInt().coerceAtLeast(16)

        val leftScore = computeRectSharpness(
            bitmap = bitmap,
            centerX = (signals.leftEyeNormX * w).roundToInt(),
            centerY = (signals.leftEyeNormY * h).roundToInt(),
            halfW = roiHalfW,
            halfH = roiHalfH,
            scaleConstant = 240f
        )
        val rightScore = computeRectSharpness(
            bitmap = bitmap,
            centerX = (signals.rightEyeNormX * w).roundToInt(),
            centerY = (signals.rightEyeNormY * h).roundToInt(),
            halfW = roiHalfW,
            halfH = roiHalfH,
            scaleConstant = 240f
        )
        // Prefer the sharper eye (critical for shallow-DOF side portraits where only the near eye is in focus)
        return (max(leftScore, rightScore) * 0.7f + min(leftScore, rightScore) * 0.3f).coerceIn(0f, 1f)
    }

    private fun computeCenteredRoiSharpness(
        bitmap: Bitmap,
        normX: Float,
        normY: Float,
        roiFraction: Float
    ): Float {
        val w = bitmap.width
        val h = bitmap.height
        val halfW = (w * roiFraction * 0.5f).roundToInt().coerceAtLeast(24)
        val halfH = (h * roiFraction * 0.5f).roundToInt().coerceAtLeast(24)
        return computeRectSharpness(
            bitmap = bitmap,
            centerX = (normX.coerceIn(0.1f, 0.9f) * w).roundToInt(),
            centerY = (normY.coerceIn(0.1f, 0.9f) * h).roundToInt(),
            halfW = halfW,
            halfH = halfH,
            scaleConstant = 260f
        )
    }

    private fun computeRectSharpness(
        bitmap: Bitmap,
        centerX: Int,
        centerY: Int,
        halfW: Int,
        halfH: Int,
        scaleConstant: Float
    ): Float {
        val left = (centerX - halfW).coerceIn(0, (bitmap.width - 6).coerceAtLeast(0))
        val top = (centerY - halfH).coerceIn(0, (bitmap.height - 6).coerceAtLeast(0))
        val right = (centerX + halfW).coerceIn(left + 5, bitmap.width)
        val bottom = (centerY + halfH).coerceIn(top + 5, bitmap.height)
        val rw = right - left
        val rh = bottom - top
        if (rw < 5 || rh < 5) return 0f

        val pixels = IntArray(rw * rh)
        bitmap.getPixels(pixels, 0, rw, left, top, rw, rh)
        val luma = FloatArray(pixels.size) { i ->
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            0.2126f * r + 0.7152f * g + 0.0722f * b
        }
        return computeDenoisedSharpness(luma, rw, rh, scaleConstant)
    }

    private fun computeOriginalPatchSharpness(
        file: File,
        normDisplayX: Float,
        normDisplayY: Float
    ): Float? {
        return runCatching {
            val orientation = runCatching {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

            val (sensorNormX, sensorNormY) = displayNormToSensorNorm(
                normDisplayX,
                normDisplayY,
                orientation
            )

            @Suppress("DEPRECATION")
            val decoder = BitmapRegionDecoder.newInstance(file.absolutePath, false)
            try {
                val imgW = decoder.width
                val imgH = decoder.height
                if (imgW < 16 || imgH < 16) return null

                val patchW = min(STAGE2_PATCH_SIZE, imgW)
                val patchH = min(STAGE2_PATCH_SIZE, imgH)
                val cx = (sensorNormX * imgW).roundToInt()
                val cy = (sensorNormY * imgH).roundToInt()
                val left = (cx - patchW / 2).coerceIn(0, (imgW - patchW).coerceAtLeast(0))
                val top = (cy - patchH / 2).coerceIn(0, (imgH - patchH).coerceAtLeast(0))
                val rect = Rect(left, top, left + patchW, top + patchH)

                val opts = BitmapFactory.Options().apply {
                    inSampleSize = 1
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val patch = decoder.decodeRegion(rect, opts) ?: return null
                try {
                    computeRectSharpness(
                        bitmap = patch,
                        centerX = patch.width / 2,
                        centerY = patch.height / 2,
                        halfW = patch.width / 2,
                        halfH = patch.height / 2,
                        // 1:1 24MP sensor pixels have slightly softer per-pixel transition than downscaled MPF
                        scaleConstant = 175f
                    )
                } finally {
                    patch.recycle()
                }
            } finally {
                decoder.recycle()
            }
        }.getOrNull()
    }

    /**
     * Maps upright display normalized coordinates back to raw unrotated sensor coordinates
     * for [BitmapRegionDecoder.decodeRegion].
     */
    internal fun displayNormToSensorNorm(
        displayX: Float,
        displayY: Float,
        exifOrientation: Int
    ): Pair<Float, Float> {
        val x = displayX.coerceIn(0f, 1f)
        val y = displayY.coerceIn(0f, 1f)
        return when (exifOrientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> y to (1f - x)
            ExifInterface.ORIENTATION_ROTATE_180 -> (1f - x) to (1f - y)
            ExifInterface.ORIENTATION_ROTATE_270 -> (1f - y) to x
            else -> x to y
        }
    }

    private fun decodePreviewForScoring(file: File): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            val maxDim = max(bounds.outWidth, bounds.outHeight)
            while (maxDim / sample > 1280) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }
}
