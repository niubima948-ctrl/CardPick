package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BurstTimeGrouperTest {

    @Test
    fun groupsHighPrecisionSubSecondBurstsAndRejectsNormalSingleShots() {
        val entries = listOf(
            "DSC00010.JPG|1" to 1_700_000_020_000L, // standalone
            "DSC00009.JPG|1" to 1_700_000_010_400L, // burst 0 [0/3]
            "DSC00008.JPG|1" to 1_700_000_010_100L, // burst 0 [1/3], gap 300ms
            "DSC00007.JPG|1" to 1_700_000_009_350L, // burst 0 [2/3], gap 750ms
            "DSC00006.JPG|1" to 1_700_000_007_850L, // gap 1500ms -> normal single shot, NOT burst
            "DSC00005.JPG|1" to 1_700_000_006_200L  // gap 1650ms -> normal single shot, NOT burst
        )

        val badges = BurstTimeGrouper.detectBurstGroupsByTimestamp(entries)

        assertNull(badges["DSC00010.JPG|1"])
        assertNull(badges["DSC00006.JPG|1"])
        assertNull(badges["DSC00005.JPG|1"])

        assertEquals(BurstPhotoBadge(groupIndex = 0, indexInGroup = 0, groupSize = 3), badges["DSC00009.JPG|1"])
        assertEquals(BurstPhotoBadge(groupIndex = 0, indexInGroup = 1, groupSize = 3), badges["DSC00008.JPG|1"])
        assertEquals(BurstPhotoBadge(groupIndex = 0, indexInGroup = 2, groupSize = 3), badges["DSC00007.JPG|1"])
    }

    @Test
    fun doesNotFalsePositiveOnTwoSecondQuantizedSingleShots() {
        // Sony A7C FAT32/exFAT timestamps rounded to even seconds: single shots at 00s, 02s, 04s, 06s
        val singleShots = listOf(
            "DSC06435.JPG|1" to 1_700_000_006_000L,
            "DSC06434.JPG|1" to 1_700_000_004_000L,
            "DSC06433.JPG|1" to 1_700_000_002_000L,
            "DSC06432.JPG|1" to 1_700_000_000_000L
        )
        assertTrue(BurstTimeGrouper.detectBurstGroupsByTimestamp(singleShots).isEmpty())
    }

    @Test
    fun groupsTwoSecondQuantizedRealBurstAcrossBoundaryWhenMultiFrameBucketExists() {
        // Real 5-shot burst crossing a 2s boundary: 2 shots in 02s bucket + 3 shots in 00s bucket
        val entries = listOf(
            "DSC06440.JPG|1" to 1_700_000_010_000L, // standalone
            "DSC06439.JPG|1" to 1_700_000_002_000L, // burst 0 [0/5]
            "DSC06438.JPG|1" to 1_700_000_002_000L, // burst 0 [1/5]
            "DSC06437.JPG|1" to 1_700_000_000_000L, // burst 0 [2/5]
            "DSC06436.JPG|1" to 1_700_000_000_000L, // burst 0 [3/5]
            "DSC06435.JPG|1" to 1_700_000_000_000L, // burst 0 [4/5]
            "DSC06434.JPG|1" to 1_699_999_992_000L  // standalone
        )

        val badges = BurstTimeGrouper.detectBurstGroupsByTimestamp(entries)

        assertNull(badges["DSC06440.JPG|1"])
        assertNull(badges["DSC06434.JPG|1"])
        assertEquals(5, badges["DSC06439.JPG|1"]?.groupSize)
        assertEquals(0, badges["DSC06439.JPG|1"]?.indexInGroup)
        assertEquals(4, badges["DSC06435.JPG|1"]?.indexInGroup)
        assertEquals(badges["DSC06439.JPG|1"]?.groupIndex, badges["DSC06435.JPG|1"]?.groupIndex)
    }

    @Test
    fun preservesBurstWhenMiddleFramesDeletedWithinSmallGap() {
        val tsEntries = listOf(
            "DSC06435.JPG|1" to 1_700_000_000_500L,
            "DSC06432.JPG|1" to 1_700_000_000_200L // deleted 06433 & 06434
        )
        val tsBadges = BurstTimeGrouper.detectBurstGroupsByTimestamp(tsEntries)
        assertEquals(2, tsBadges["DSC06435.JPG|1"]?.groupSize)
        assertEquals(2, tsBadges["DSC06432.JPG|1"]?.groupSize)

        val exifEntries = listOf(
            "DSC06483.JPG|1" to 1_700_000_010_800L,
            "DSC06482.JPG|1" to 1_700_000_010_600L,
            "DSC06479.JPG|1" to 1_700_000_010_000L // deleted 06480 & 06481
        )
        val exifHints = mapOf(
            "DSC06483.JPG|1" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 5),
            "DSC06482.JPG|1" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 4),
            "DSC06479.JPG|1" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 1)
        )
        val exifBadges = BurstTimeGrouper.detectBurstGroupsByTimestamp(
            entries = exifEntries,
            mode = BurstDetectionMode.STRICT_BURST_ONLY,
            exifHints = exifHints
        )
        assertEquals(3, exifBadges["DSC06483.JPG|1"]?.groupSize)
        assertEquals(3, exifBadges["DSC06479.JPG|1"]?.groupSize)
        assertEquals(exifBadges["DSC06483.JPG|1"]?.groupIndex, exifBadges["DSC06479.JPG|1"]?.groupIndex)
    }

    @Test
    fun breaksBurstWhenCameraSequenceGapTooLargeOrResetAcrossDeletedGap() {
        val largeGap = listOf(
            "DSC06450.JPG|1" to 1_700_000_000_500L,
            "DSC06432.JPG|1" to 1_700_000_000_200L // gap = 18 > MAX_DELETED_FRAME_GAP + 1
        )
        assertTrue(BurstTimeGrouper.detectBurstGroupsByTimestamp(largeGap).isEmpty())

        // camDiff = -4, seqDiff = -1 -> proves another burst reset occurred in deleted frames
        val resetAcrossGap = listOf(
            "DSC06505.JPG|1" to 1_700_000_010_600L,
            "DSC06501.JPG|1" to 1_700_000_010_000L
        )
        val hints = mapOf(
            "DSC06505.JPG|1" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 2),
            "DSC06501.JPG|1" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 1)
        )
        assertTrue(
            BurstTimeGrouper.detectBurstGroupsByTimestamp(
                entries = resetAcrossGap,
                mode = BurstDetectionMode.STRICT_BURST_ONLY,
                exifHints = hints
            ).isEmpty()
        )
    }

    @Test
    fun handlesInvalidTimestampsAndEmptyListsSafely() {
        val entries = listOf(
            "A" to 10_000L,
            "B" to 10_400L,
            "ZERO" to 0L,
            "C" to 12_000L,
            "D" to 12_500L
        )
        val badges = BurstTimeGrouper.detectBurstGroupsByTimestamp(entries)
        assertEquals(2, badges["A"]?.groupSize)
        assertNull(badges["ZERO"])
        assertEquals(2, badges["C"]?.groupSize)
        assertTrue(BurstTimeGrouper.detectBurstGroupsByTimestamp(emptyList()).isEmpty())
        assertTrue(BurstTimeGrouper.detectBurstGroupsByTimestamp(listOf("ONLY" to 10_000L)).isEmpty())
    }

    @Test
    fun resolveCompareCandidateKeysScopesToBurstGroupWhenApplicable() {
        val entries = listOf(
            "DSC06440.JPG|100" to 1_700_000_020_000L, // standalone
            "DSC06439.JPG|100" to 1_700_000_010_600L, // burst [0/3]
            "DSC06438.JPG|100" to 1_700_000_010_300L, // burst [1/3]
            "DSC06437.JPG|100" to 1_700_000_010_000L, // burst [2/3]
            "DSC06430.JPG|100" to 1_700_000_000_000L  // standalone
        )

        val (scopedKeys, isScoped) = BurstTimeGrouper.resolveCompareCandidateKeys(
            entries = entries,
            topPhotoKey = "DSC06439.JPG|100",
            bottomPhotoKey = "DSC06438.JPG|100"
        )
        assertTrue(isScoped)
        assertEquals(
            listOf("DSC06439.JPG|100", "DSC06438.JPG|100", "DSC06437.JPG|100"),
            scopedKeys
        )

        val (fullKeys, isFullScoped) = BurstTimeGrouper.resolveCompareCandidateKeys(
            entries = entries,
            topPhotoKey = "DSC06440.JPG|100",
            bottomPhotoKey = "DSC06430.JPG|100"
        )
        assertFalse(isFullScoped)
        assertEquals(5, fullKeys.size)

        // Photo A standalone + Photo B inside a burst must NOT trap stepping inside the burst
        val (aOutBInKeys, aOutBInScoped) = BurstTimeGrouper.resolveCompareCandidateKeys(
            entries = entries,
            topPhotoKey = "DSC06440.JPG|100",
            bottomPhotoKey = "DSC06438.JPG|100"
        )
        assertFalse(aOutBInScoped)
        assertEquals(5, aOutBInKeys.size)

        // Photo A inside a burst + Photo B outside that burst must stay in full visible pool
        val (aInBOutKeys, aInBOutScoped) = BurstTimeGrouper.resolveCompareCandidateKeys(
            entries = entries,
            topPhotoKey = "DSC06439.JPG|100",
            bottomPhotoKey = "DSC06430.JPG|100"
        )
        assertFalse(aInBOutScoped)
        assertEquals(5, aInBOutKeys.size)
    }

    @Test
    fun strictModeExcludesRapidSingleShotsWhenExifReportsSingle() {
        val entries = listOf(
            "DSC06451.JPG|100" to 1_700_000_010_000L, // same 2s bucket
            "DSC06450.JPG|100" to 1_700_000_010_000L
        )
        val singleHints = mapOf(
            "DSC06451.JPG|100" to BurstExifHint(isContinuousBurst = false),
            "DSC06450.JPG|100" to BurstExifHint(isContinuousBurst = false)
        )

        // STRICT_BURST_ONLY excludes hardware-confirmed single shots even in same 2s bucket
        val strictBadges = BurstTimeGrouper.detectBurstGroupsByTimestamp(
            entries = entries,
            mode = BurstDetectionMode.STRICT_BURST_ONLY,
            exifHints = singleHints
        )
        assertTrue(strictBadges.isEmpty())

        // INCLUDE_RAPID_SINGLE still groups them for quick pose comparison
        val rapidBadges = BurstTimeGrouper.detectBurstGroupsByTimestamp(
            entries = entries,
            mode = BurstDetectionMode.INCLUDE_RAPID_SINGLE,
            exifHints = singleHints
        )
        assertEquals(2, rapidBadges.size)
        assertEquals(2, rapidBadges["DSC06451.JPG|100"]?.groupSize)
    }

    @Test
    fun strictModeSplitsBackToBackBurstsOnSequenceReset() {
        // Descending order: Burst B (seq 2, 1) immediately followed by Burst A (seq 2, 1)
        val entries = listOf(
            "DSC06504.JPG|100" to 1_700_000_010_900L,
            "DSC06503.JPG|100" to 1_700_000_010_600L,
            "DSC06502.JPG|100" to 1_700_000_010_300L,
            "DSC06501.JPG|100" to 1_700_000_010_000L
        )
        val hints = mapOf(
            "DSC06504.JPG|100" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 2),
            "DSC06503.JPG|100" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 1),
            "DSC06502.JPG|100" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 2),
            "DSC06501.JPG|100" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 1)
        )

        val badges = BurstTimeGrouper.detectBurstGroupsByTimestamp(
            entries = entries,
            mode = BurstDetectionMode.STRICT_BURST_ONLY,
            exifHints = hints
        )
        assertEquals(4, badges.size)
        assertEquals(0, badges["DSC06504.JPG|100"]?.groupIndex)
        assertEquals(0, badges["DSC06503.JPG|100"]?.groupIndex)
        assertEquals(1, badges["DSC06502.JPG|100"]?.groupIndex)
        assertEquals(1, badges["DSC06501.JPG|100"]?.groupIndex)
    }

    @Test
    fun includeRapidSingleGroupsSub1500msConsecutiveShots() {
        val entries = listOf(
            "DSC06602.JPG|100" to 1_700_000_011_200L, // 1200ms after previous
            "DSC06601.JPG|100" to 1_700_000_010_000L
        )
        val strict = BurstTimeGrouper.detectBurstGroupsByTimestamp(
            entries = entries,
            mode = BurstDetectionMode.STRICT_BURST_ONLY
        )
        val rapid = BurstTimeGrouper.detectBurstGroupsByTimestamp(
            entries = entries,
            mode = BurstDetectionMode.INCLUDE_RAPID_SINGLE
        )
        assertTrue(strict.isEmpty())
        assertEquals(2, rapid.size)
    }
}
