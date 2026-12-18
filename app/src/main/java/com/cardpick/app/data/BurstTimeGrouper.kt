package com.cardpick.app.data

import kotlin.math.abs

/**
 * Lightweight, high-precision burst grouping utility for Phase 2 compare-selection hints,
 * burst-scoped comparison cycling, and future Phase 3 burst stacking.
 *
 * Supports two user-configurable modes ([BurstDetectionMode]):
 * - [BurstDetectionMode.STRICT_BURST_ONLY]:
 *   Uses Sony MakerNote EXIF drive mode (`ReleaseMode2`/`ReleaseMode`/`SequenceNumber`)
 *   whenever available to strictly exclude rapid single-shot frames, and splits back-to-back
 *   bursts when `sequenceNumber` resets to 1. When EXIF hasn't been probed yet, falls back
 *   to conservative timestamp rules while targeted background EXIF probing verifies candidates.
 * - [BurstDetectionMode.INCLUDE_RAPID_SINGLE]:
 *   Groups both real continuous bursts and rapid single-shot sequences (<= 1500ms sub-2s or
 *   same 2-second FAT/exFAT bucket with adjacent camera sequence numbers) for effortless
 *   side-by-side pose comparison.
 */
data class BurstPhotoBadge(
    val groupIndex: Int,
    val indexInGroup: Int,
    val groupSize: Int
)

data class BurstExifHint(
    val isContinuousBurst: Boolean?,
    val sequenceNumber: Int? = null
)

data class CompareCandidatePool(
    val photos: List<SdPhoto>,
    val isBurstScoped: Boolean
)

object BurstTimeGrouper {
    const val DEFAULT_BURST_INTERVAL_MS: Long = 800L
    const val STRICT_FALLBACK_INTERVAL_MS: Long = DEFAULT_BURST_INTERVAL_MS
    const val RAPID_SINGLE_INTERVAL_MS: Long = 1_500L
    private const val CONFIRMED_BURST_MAX_GAP_MS: Long = 2_000L
    private const val QUANTIZED_BUCKET_MS: Long = 2_000L
    private const val MAX_DELETED_FRAME_GAP = 5
    private val CAMERA_SEQ_REGEX = Regex("""(\d{4,})(?:\.[^.|]+)?(?:\|.*)?$""")

    /**
     * Returns only the small subset of photos that fall into time-based burst candidates
     * (so the UI can probe their 128KB EXIF headers over USB OTG in ~30–60ms without scanning
     * unrelated single shots).
     */
    fun findBurstExifProbeCandidates(
        photos: List<SdPhoto>,
        maxCandidates: Int = 48
    ): List<SdPhoto> {
        if (photos.size < 2) return emptyList()
        val rough = detectBurstGroups(
            photos = photos,
            mode = BurstDetectionMode.INCLUDE_RAPID_SINGLE,
            exifHints = emptyMap()
        )
        if (rough.isEmpty()) return emptyList()
        return photos.filter { it.key in rough }.take(maxCandidates)
    }

    /**
     * Detects burst groups from an ordered list of [SdPhoto]s (descending or ascending by time).
     * Returns a map from `photo.key` to its [BurstPhotoBadge] for every photo belonging to a
     * burst of size >= 2. Standalone photos are not included in the returned map.
     */
    fun detectBurstGroups(
        photos: List<SdPhoto>,
        maxGapMs: Long = DEFAULT_BURST_INTERVAL_MS,
        mode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
        exifHints: Map<String, BurstExifHint> = emptyMap()
    ): Map<String, BurstPhotoBadge> {
        if (photos.size < 2) return emptyMap()
        return detectBurstGroupsByTimestamp(
            entries = photos.map { it.key to it.lastModified },
            maxGapMs = maxGapMs,
            mode = mode,
            exifHints = exifHints
        )
    }

    /**
     * Pure JVM-testable overload returning `(candidateKeys, isBurstScoped)`.
     */
    fun resolveCompareCandidateKeys(
        entries: List<Pair<String, Long>>,
        topPhotoKey: String,
        bottomPhotoKey: String,
        mode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
        exifHints: Map<String, BurstExifHint> = emptyMap(),
        burstGroups: Map<String, BurstPhotoBadge> = detectBurstGroupsByTimestamp(
            entries = entries,
            mode = mode,
            exifHints = exifHints
        )
    ): Pair<List<String>, Boolean> {
        if (entries.isEmpty()) return emptyList<String>() to false
        val topBadge = burstGroups[topPhotoKey]
        val bottomBadge = burstGroups[bottomPhotoKey]
        // Only scope to a burst group when BOTH Photo A and Photo B belong to the exact same burst group.
        val targetGroupIdx = if (
            topBadge != null && bottomBadge != null && topBadge.groupIndex == bottomBadge.groupIndex
        ) {
            topBadge.groupIndex
        } else {
            return entries.map { it.first } to false
        }

        val scoped = entries.map { it.first }.filter { key ->
            burstGroups[key]?.groupIndex == targetGroupIdx
        }
        return if (scoped.size >= 2) {
            scoped to true
        } else {
            entries.map { it.first } to false
        }
    }

    fun resolveCompareCandidatePool(
        allVisiblePhotos: List<SdPhoto>,
        topPhotoKey: String,
        bottomPhotoKey: String,
        mode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
        exifHints: Map<String, BurstExifHint> = emptyMap(),
        burstGroups: Map<String, BurstPhotoBadge> = detectBurstGroups(
            photos = allVisiblePhotos,
            mode = mode,
            exifHints = exifHints
        )
    ): CompareCandidatePool {
        if (allVisiblePhotos.isEmpty()) {
            return CompareCandidatePool(emptyList(), isBurstScoped = false)
        }
        val topBadge = burstGroups[topPhotoKey]
        val bottomBadge = burstGroups[bottomPhotoKey]
        // Only scope to a burst group when BOTH Photo A and Photo B belong to the exact same burst group.
        val targetGroupIdx = if (
            topBadge != null && bottomBadge != null && topBadge.groupIndex == bottomBadge.groupIndex
        ) {
            topBadge.groupIndex
        } else {
            return CompareCandidatePool(allVisiblePhotos, isBurstScoped = false)
        }

        val scoped = allVisiblePhotos.filter { photo ->
            burstGroups[photo.key]?.groupIndex == targetGroupIdx
        }
        return if (scoped.size >= 2) {
            CompareCandidatePool(scoped, isBurstScoped = true)
        } else {
            CompareCandidatePool(allVisiblePhotos, isBurstScoped = false)
        }
    }

    /**
     * Pure JVM-testable overload operating on `(photoKey, timestampMs)` pairs.
     * Entries with non-positive timestamps (`<= 0L`) never join a burst and break any active run.
     */
    fun detectBurstGroupsByTimestamp(
        entries: List<Pair<String, Long>>,
        maxGapMs: Long = DEFAULT_BURST_INTERVAL_MS,
        mode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
        exifHints: Map<String, BurstExifHint> = emptyMap()
    ): Map<String, BurstPhotoBadge> {
        if (entries.size < 2 || maxGapMs < 0L) return emptyMap()

        // Pre-compute consecutive same-timestamp bucket sizes for 2-second quantized FAT/exFAT streams
        val bucketSizes = IntArray(entries.size) { 1 }
        var bStart = 0
        while (bStart < entries.size) {
            val ts = entries[bStart].second
            var bEnd = bStart + 1
            if (ts > 0L) {
                while (bEnd < entries.size && entries[bEnd].second == ts) {
                    bEnd++
                }
            }
            val size = bEnd - bStart
            for (k in bStart until bEnd) {
                bucketSizes[k] = size
            }
            bStart = bEnd
        }

        val result = LinkedHashMap<String, BurstPhotoBadge>()
        var nextGroupIndex = 0
        var runStart = 0

        fun flushRun(start: Int, endExclusive: Int) {
            val size = endExclusive - start
            if (size >= 2) {
                val gIdx = nextGroupIndex++
                for (i in start until endExclusive) {
                    result[entries[i].first] = BurstPhotoBadge(
                        groupIndex = gIdx,
                        indexInGroup = i - start,
                        groupSize = size
                    )
                }
            }
        }

        val effectiveSub2sGapMs = when (mode) {
            BurstDetectionMode.STRICT_BURST_ONLY -> minOf(maxGapMs, STRICT_FALLBACK_INTERVAL_MS)
            BurstDetectionMode.INCLUDE_RAPID_SINGLE -> maxOf(maxGapMs, RAPID_SINGLE_INTERVAL_MS)
        }

        for (i in 1 until entries.size) {
            val prevKey = entries[i - 1].first
            val prevTs = entries[i - 1].second
            val currKey = entries[i].first
            val currTs = entries[i].second

            val prevHint = exifHints[prevKey]
            val currHint = exifHints[currKey]

            val sameBurst = if (prevTs <= 0L || currTs <= 0L || !areSequenceCompatible(prevKey, currKey)) {
                false
            } else if (
                mode == BurstDetectionMode.STRICT_BURST_ONLY &&
                (prevHint?.isContinuousBurst == false || currHint?.isContinuousBurst == false)
            ) {
                // Hardware EXIF explicitly reports Single Shooting -> never group in STRICT_BURST_ONLY
                false
            } else if (
                mode == BurstDetectionMode.STRICT_BURST_ONLY &&
                prevHint?.isContinuousBurst == true &&
                currHint?.isContinuousBurst == true
            ) {
                // Both frames are hardware-confirmed continuous burst shots:
                // check sequence continuity (allows small deleted-frame gaps while still splitting resets)
                val gap = abs(currTs - prevTs)
                val seqContinuous = areBurstSequenceNumbersCompatible(
                    prevSeq = prevHint.sequenceNumber,
                    currSeq = currHint.sequenceNumber,
                    prevCamSeq = extractCameraSequenceNumber(prevKey),
                    currCamSeq = extractCameraSequenceNumber(currKey)
                )
                seqContinuous && gap <= CONFIRMED_BURST_MAX_GAP_MS
            } else {
                val gap = abs(currTs - prevTs)
                val bothQuantized2s = (prevTs % QUANTIZED_BUCKET_MS == 0L) && (currTs % QUANTIZED_BUCKET_MS == 0L)
                if (!bothQuantized2s) {
                    gap <= effectiveSub2sGapMs
                } else {
                    // 2-second quantized DOS/FAT/exFAT timestamps:
                    // - Same 2s bucket (gap == 0ms) is a candidate burst
                    // - Adjacent 2s boundary (gap == 2000ms) only bridges when at least one bucket
                    //   contains >= 2 shots (prevents chaining normal single shots at 00s, 02s, 04s)
                    gap == 0L || (
                        gap == QUANTIZED_BUCKET_MS &&
                            (bucketSizes[i - 1] >= 2 || bucketSizes[i] >= 2)
                        )
                }
            }

            if (!sameBurst) {
                flushRun(runStart, i)
                runStart = i
            }
        }
        flushRun(runStart, entries.size)

        return result
    }

    private fun areBurstSequenceNumbersCompatible(
        prevSeq: Int?,
        currSeq: Int?,
        prevCamSeq: Long?,
        currCamSeq: Long?
    ): Boolean {
        if (prevSeq == null || currSeq == null) return true
        val diff = currSeq - prevSeq
        if (abs(diff) !in 1..(MAX_DELETED_FRAME_GAP + 1)) return false
        if (prevCamSeq != null && currCamSeq != null) {
            val camDiff = currCamSeq - prevCamSeq
            if (camDiff == 0L) return false
            if ((camDiff > 0L && diff <= 0) || (camDiff < 0L && diff >= 0)) return false
            // Exact step parity proves no burst sequence reset occurred inside deleted middle frames
            if (diff.toLong() != camDiff) return false
        }
        return true
    }

    private fun areSequenceCompatible(keyA: String, keyB: String): Boolean {
        val seqA = extractCameraSequenceNumber(keyA) ?: return true
        val seqB = extractCameraSequenceNumber(keyB) ?: return true
        return abs(seqA - seqB) in 1L..(MAX_DELETED_FRAME_GAP + 1L)
    }

    private fun extractCameraSequenceNumber(key: String): Long? {
        val match = CAMERA_SEQ_REGEX.find(key) ?: return null
        return match.groupValues.getOrNull(1)?.toLongOrNull()
    }
}
