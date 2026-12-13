package com.cardpick.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.time.LocalDate

/**
 * Phase 3 burst stacking & visual-similarity (dHash) fusion engine.
 *
 * Reuses v2.4.1's verified hardware EXIF burst detector ([BurstTimeGrouper] with Sony MakerNote
 * `0xB049` ReleaseMode + `0xB04A` SequenceNumber and [BurstDetectionMode] dual-mode rules) and
 * fuses 64-bit Difference Hash (dHash) visual similarity so rapid single shots of unrelated scenes
 * are never falsely stacked, while true hardware continuous bursts remain cleanly grouped.
 */
data class BurstGroup(
    val groupId: String,
    val photos: List<SdPhoto>,
    val coverPhotoKey: String,
    val bestPhotoKey: String? = null
) {
    val size: Int get() = photos.size
    val coverPhoto: SdPhoto
        get() = photos.firstOrNull { it.key == coverPhotoKey } ?: photos.first()
}

sealed interface GridDisplayItem {
    val stableKey: String
    val representativePhoto: SdPhoto

    data class SinglePhoto(val photo: SdPhoto) : GridDisplayItem {
        override val stableKey: String get() = photo.key
        override val representativePhoto: SdPhoto get() = photo
    }

    data class BurstStack(val group: BurstGroup) : GridDisplayItem {
        override val stableKey: String get() = "burst_${group.groupId}"
        override val representativePhoto: SdPhoto get() = group.coverPhoto
    }
}

data class DateGridSection(
    val date: LocalDate,
    val label: String,
    val totalPhotoCount: Int,
    val allPhotos: List<SdPhoto>,
    val items: List<GridDisplayItem>
) {
    val asPhotoDateGroup: PhotoDateGroup
        get() = PhotoDateGroup(date = date, label = label, photos = allPhotos)
}

object BurstGrouper {
    const val DHASH_WIDTH: Int = 9
    const val DHASH_HEIGHT: Int = 8

    /** Max 64-bit Hamming distance for rapid single shots / unprobed timestamp candidates. */
    const val MAX_DHASH_DISTANCE_VISUAL: Int = 18

    /**
     * More permissive ceiling when Sony hardware EXIF explicitly confirms both adjacent frames
     * belong to the same continuous shutter burst (fast panning / walking portraits).
     */
    const val MAX_DHASH_DISTANCE_HARDWARE_BURST: Int = 30

    /**
     * Pure JVM-testable 64-bit dHash computation from a 9x8 row-major luminance array (72 values).
     */
    fun computeDHashFromLumaGrid(luma9x8: IntArray): Long {
        require(luma9x8.size == DHASH_WIDTH * DHASH_HEIGHT) {
            "Expected ${DHASH_WIDTH * DHASH_HEIGHT} luma samples, got ${luma9x8.size}"
        }
        var hash = 0L
        var bit = 0
        for (y in 0 until DHASH_HEIGHT) {
            val rowOffset = y * DHASH_WIDTH
            for (x in 0 until (DHASH_WIDTH - 1)) {
                if (luma9x8[rowOffset + x] > luma9x8[rowOffset + x + 1]) {
                    hash = hash or (1L shl bit)
                }
                bit++
            }
        }
        return hash
    }

    fun hammingDistance(hashA: Long, hashB: Long): Int {
        return java.lang.Long.bitCount(hashA xor hashB)
    }

    fun computeDHash(bitmap: Bitmap): Long {
        val scaled = if (bitmap.width == DHASH_WIDTH && bitmap.height == DHASH_HEIGHT) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, DHASH_WIDTH, DHASH_HEIGHT, true)
        }
        return try {
            val pixels = IntArray(DHASH_WIDTH * DHASH_HEIGHT)
            scaled.getPixels(pixels, 0, DHASH_WIDTH, 0, 0, DHASH_WIDTH, DHASH_HEIGHT)
            val luma = IntArray(pixels.size) { i ->
                val c = pixels[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                // Rec.709 integer approximation
                (r * 54 + g * 183 + b * 19) shr 8
            }
            computeDHashFromLumaGrid(luma)
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
        }
    }

    fun computeDHashFromFile(file: File): Long? {
        if (!file.exists() || !file.canRead()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample >= 128 && bounds.outHeight / sample >= 128) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            try {
                computeDHash(bmp)
            } finally {
                bmp.recycle()
            }
        }.getOrNull()
    }

    /**
     * Pure JVM-testable hybrid burst detector fusing hardware EXIF/time runs ([BurstTimeGrouper])
     * with optional thumbnail dHash visual similarity.
     *
     * Returns a map from `photoKey` to [BurstPhotoBadge] for every photo in a valid burst (>= 2).
     */
    fun detectFusedBurstGroupsByTimestamp(
        entries: List<Pair<String, Long>>,
        mode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
        exifHints: Map<String, BurstExifHint> = emptyMap(),
        dHashes: Map<String, Long> = emptyMap(),
        maxVisualDistance: Int = MAX_DHASH_DISTANCE_VISUAL,
        maxHardwareBurstDistance: Int = MAX_DHASH_DISTANCE_HARDWARE_BURST
    ): Map<String, BurstPhotoBadge> {
        val baseBadges = BurstTimeGrouper.detectBurstGroupsByTimestamp(
            entries = entries,
            mode = mode,
            exifHints = exifHints
        )
        if (baseBadges.isEmpty()) return emptyMap()
        if (dHashes.isEmpty()) return baseBadges

        // Partition each base run further when adjacent frames have incompatible dHashes
        val groupedByBaseIndex = LinkedHashMap<Int, MutableList<String>>()
        for ((key, _) in entries) {
            val badge = baseBadges[key] ?: continue
            groupedByBaseIndex.getOrPut(badge.groupIndex) { mutableListOf() }.add(key)
        }

        val refined = LinkedHashMap<String, BurstPhotoBadge>()
        var nextGroupIdx = 0

        fun emitSubRun(keys: List<String>, start: Int, endExclusive: Int) {
            val size = endExclusive - start
            if (size >= 2) {
                val gIdx = nextGroupIdx++
                for (i in start until endExclusive) {
                    refined[keys[i]] = BurstPhotoBadge(
                        groupIndex = gIdx,
                        indexInGroup = i - start,
                        groupSize = size
                    )
                }
            }
        }

        for (runKeys in groupedByBaseIndex.values) {
            if (runKeys.size < 2) continue
            var subStart = 0
            for (i in 1 until runKeys.size) {
                val prevKey = runKeys[i - 1]
                val currKey = runKeys[i]
                val hashPrev = dHashes[prevKey]
                val hashCurr = dHashes[currKey]
                val visuallyCompatible = if (hashPrev == null || hashCurr == null) {
                    true
                } else {
                    val bothHardwareConfirmed =
                        exifHints[prevKey]?.isContinuousBurst == true &&
                            exifHints[currKey]?.isContinuousBurst == true
                    val threshold = if (bothHardwareConfirmed) {
                        maxHardwareBurstDistance
                    } else {
                        maxVisualDistance
                    }
                    hammingDistance(hashPrev, hashCurr) <= threshold
                }
                if (!visuallyCompatible) {
                    emitSubRun(runKeys, subStart, i)
                    subStart = i
                }
            }
            emitSubRun(runKeys, subStart, runKeys.size)
        }

        return refined
    }

    fun detectFusedBurstGroups(
        photos: List<SdPhoto>,
        mode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
        exifHints: Map<String, BurstExifHint> = emptyMap(),
        dHashes: Map<String, Long> = emptyMap()
    ): Map<String, BurstPhotoBadge> {
        if (photos.size < 2) return emptyMap()
        return detectFusedBurstGroupsByTimestamp(
            entries = photos.map { it.key to it.lastModified },
            mode = mode,
            exifHints = exifHints,
            dHashes = dHashes
        )
    }


    /**
     * Pure JVM-testable stacking projection: returns a list of `(coverKey, memberKeys, bestKey)`
     * where single photos have `memberKeys.size == 1` and collapsed bursts have `memberKeys.size >= 2`.
     */
    data class StackedRun(
        val coverKey: String,
        val memberKeys: List<String>,
        val bestKey: String?
    )

    fun buildStackedRuns(
        entries: List<Pair<String, Long>>,
        stackBursts: Boolean,
        mode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
        exifHints: Map<String, BurstExifHint> = emptyMap(),
        dHashes: Map<String, Long> = emptyMap(),
        scores: Map<String, BurstPhotoScore> = emptyMap(),
        enableAutoScoring: Boolean = true
    ): List<StackedRun> {
        if (!stackBursts || entries.size < 2) {
            return entries.map { (k, _) -> StackedRun(coverKey = k, memberKeys = listOf(k), bestKey = null) }
        }
        val badges = detectFusedBurstGroupsByTimestamp(
            entries = entries,
            mode = mode,
            exifHints = exifHints,
            dHashes = dHashes
        )
        if (badges.isEmpty()) {
            return entries.map { (k, _) -> StackedRun(coverKey = k, memberKeys = listOf(k), bestKey = null) }
        }
        val groupMembers = LinkedHashMap<Int, MutableList<String>>()
        for ((key, _) in entries) {
            val badge = badges[key] ?: continue
            groupMembers.getOrPut(badge.groupIndex) { mutableListOf() }.add(key)
        }
        val emitted = HashSet<Int>()
        val result = ArrayList<StackedRun>(entries.size)
        for ((key, _) in entries) {
            val badge = badges[key]
            if (badge == null) {
                result.add(StackedRun(coverKey = key, memberKeys = listOf(key), bestKey = null))
            } else if (emitted.add(badge.groupIndex)) {
                val members = groupMembers[badge.groupIndex].orEmpty()
                val bestKey = if (enableAutoScoring) {
                    members.mapNotNull { k -> scores[k]?.let { k to it } }
                        .maxByOrNull { (_, s) -> s.totalScore }
                        ?.first
                } else {
                    null
                }
                result.add(
                    StackedRun(
                        coverKey = bestKey ?: members.first(),
                        memberKeys = members,
                        bestKey = bestKey
                    )
                )
            }
        }
        return result
    }

    /**
     * Resolves concrete [BurstGroup] instances from an ordered list of photos.
     * Cover photo defaults to the recommended best photo when [enableAutoScoring] is true and a
     * score exists; otherwise falls back to the first photo in the burst.
     */
    fun buildBurstGroups(
        photos: List<SdPhoto>,
        mode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
        exifHints: Map<String, BurstExifHint> = emptyMap(),
        dHashes: Map<String, Long> = emptyMap(),
        scores: Map<String, BurstPhotoScore> = emptyMap(),
        enableAutoScoring: Boolean = true
    ): List<BurstGroup> {
        val badges = detectFusedBurstGroups(
            photos = photos,
            mode = mode,
            exifHints = exifHints,
            dHashes = dHashes
        )
        if (badges.isEmpty()) return emptyList()

        val byIdx = LinkedHashMap<Int, MutableList<SdPhoto>>()
        for (photo in photos) {
            val badge = badges[photo.key] ?: continue
            byIdx.getOrPut(badge.groupIndex) { mutableListOf() }.add(photo)
        }

        return byIdx.values.mapNotNull { groupPhotos ->
            if (groupPhotos.size < 2) return@mapNotNull null
            val bestKey = if (enableAutoScoring) {
                groupPhotos
                    .mapNotNull { p -> scores[p.key]?.let { p.key to it } }
                    .maxByOrNull { (_, s) -> s.totalScore }
                    ?.first
            } else {
                null
            }
            val coverKey = bestKey ?: groupPhotos.first().key
            // Stable groupId anchored on the chronologically first/last filename in the run
            val groupId = "${groupPhotos.first().key}__${groupPhotos.last().key}"
            BurstGroup(
                groupId = groupId,
                photos = groupPhotos,
                coverPhotoKey = coverKey,
                bestPhotoKey = bestKey
            )
        }
    }

    /**
     * Builds date-grouped grid sections, collapsing burst runs into [GridDisplayItem.BurstStack]
     * when [stackBursts] is true, or leaving all photos flat as [GridDisplayItem.SinglePhoto]
     * (e.g., when stacking is disabled or during Phase 2 compare-picking mode).
     */
    fun buildDateGridSections(
        dateGroups: List<PhotoDateGroup>,
        stackBursts: Boolean,
        mode: BurstDetectionMode = BurstDetectionMode.STRICT_BURST_ONLY,
        exifHints: Map<String, BurstExifHint> = emptyMap(),
        dHashes: Map<String, Long> = emptyMap(),
        scores: Map<String, BurstPhotoScore> = emptyMap(),
        enableAutoScoring: Boolean = true
    ): List<DateGridSection> {
        return dateGroups.map { dateGroup ->
            if (!stackBursts || dateGroup.photos.size < 2) {
                DateGridSection(
                    date = dateGroup.date,
                    label = dateGroup.label,
                    totalPhotoCount = dateGroup.photos.size,
                    allPhotos = dateGroup.photos,
                    items = dateGroup.photos.map { GridDisplayItem.SinglePhoto(it) }
                )
            } else {
                val burstGroups = buildBurstGroups(
                    photos = dateGroup.photos,
                    mode = mode,
                    exifHints = exifHints,
                    dHashes = dHashes,
                    scores = scores,
                    enableAutoScoring = enableAutoScoring
                )
                val photoToGroup = HashMap<String, BurstGroup>(burstGroups.size * 4)
                for (bg in burstGroups) {
                    for (p in bg.photos) {
                        photoToGroup[p.key] = bg
                    }
                }
                val emittedGroups = HashSet<String>(burstGroups.size)
                val items = ArrayList<GridDisplayItem>(dateGroup.photos.size)
                for (photo in dateGroup.photos) {
                    val bg = photoToGroup[photo.key]
                    if (bg == null) {
                        items.add(GridDisplayItem.SinglePhoto(photo))
                    } else if (emittedGroups.add(bg.groupId)) {
                        items.add(GridDisplayItem.BurstStack(bg))
                    }
                }
                DateGridSection(
                    date = dateGroup.date,
                    label = dateGroup.label,
                    totalPhotoCount = dateGroup.photos.size,
                    allPhotos = dateGroup.photos,
                    items = items
                )
            }
        }
    }
}
