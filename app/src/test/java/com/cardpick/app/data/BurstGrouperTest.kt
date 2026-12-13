package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BurstGrouperTest {

    @Test
    fun dHashIdenticalAndInvertedLumaGrids() {
        val leftBright = IntArray(BurstGrouper.DHASH_WIDTH * BurstGrouper.DHASH_HEIGHT) { idx ->
            val x = idx % BurstGrouper.DHASH_WIDTH
            255 - x * 25
        }
        val rightBright = IntArray(BurstGrouper.DHASH_WIDTH * BurstGrouper.DHASH_HEIGHT) { idx ->
            val x = idx % BurstGrouper.DHASH_WIDTH
            x * 25
        }
        val h1 = BurstGrouper.computeDHashFromLumaGrid(leftBright)
        val h2 = BurstGrouper.computeDHashFromLumaGrid(leftBright.copyOf())
        val hInv = BurstGrouper.computeDHashFromLumaGrid(rightBright)

        assertEquals(0, BurstGrouper.hammingDistance(h1, h2))
        assertEquals(64, BurstGrouper.hammingDistance(h1, hInv))
    }

    @Test
    fun rapidSingleSplitsUnrelatedScenesByDHashWhileKeepingSimilarFrames() {
        val entries = listOf(
            "DSC00101.JPG" to 10_000L,
            "DSC00102.JPG" to 10_600L,
            "DSC00103.JPG" to 11_200L,
            "DSC00104.JPG" to 11_800L
        )
        // Frames 101 & 102 share the same scene (distance 2); 103 & 104 are a different scene (distance 48 from 102)
        val sceneA1 = 0x0F0F_0F0F_0F0F_0F0FL
        val sceneA2 = 0x0F0F_0F0F_0F0F_0F0CL // 2 bits different
        val sceneB1 = sceneA1.inv() // 64 bits different
        val sceneB2 = sceneB1 xor 0x3L // 2 bits different from sceneB1

        val badges = BurstGrouper.detectFusedBurstGroupsByTimestamp(
            entries = entries,
            mode = BurstDetectionMode.INCLUDE_RAPID_SINGLE,
            dHashes = mapOf(
                "DSC00101.JPG" to sceneA1,
                "DSC00102.JPG" to sceneA2,
                "DSC00103.JPG" to sceneB1,
                "DSC00104.JPG" to sceneB2
            )
        )

        assertEquals(4, badges.size)
        assertEquals(0, badges["DSC00101.JPG"]?.groupIndex)
        assertEquals(0, badges["DSC00102.JPG"]?.groupIndex)
        assertEquals(2, badges["DSC00101.JPG"]?.groupSize)
        assertEquals(1, badges["DSC00103.JPG"]?.groupIndex)
        assertEquals(1, badges["DSC00104.JPG"]?.groupIndex)
        assertEquals(2, badges["DSC00103.JPG"]?.groupSize)
    }

    @Test
    fun hardwareConfirmedBurstToleratesModeratePanningMovement() {
        val entries = listOf(
            "DSC00201.JPG" to 20_000L,
            "DSC00202.JPG" to 20_200L
        )
        val exifHints = mapOf(
            "DSC00201.JPG" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 1),
            "DSC00202.JPG" to BurstExifHint(isContinuousBurst = true, sequenceNumber = 2)
        )
        // 22 bits different: would split unprobed rapid single (>18), but stays grouped for hardware burst (<=30)
        val hash1 = 0L
        val hash2 = (1L shl 22) - 1L

        val strictHardware = BurstGrouper.detectFusedBurstGroupsByTimestamp(
            entries = entries,
            mode = BurstDetectionMode.STRICT_BURST_ONLY,
            exifHints = exifHints,
            dHashes = mapOf("DSC00201.JPG" to hash1, "DSC00202.JPG" to hash2)
        )
        assertEquals(2, strictHardware.size)

        val unprobedRapid = BurstGrouper.detectFusedBurstGroupsByTimestamp(
            entries = entries,
            mode = BurstDetectionMode.INCLUDE_RAPID_SINGLE,
            exifHints = emptyMap(),
            dHashes = mapOf("DSC00201.JPG" to hash1, "DSC00202.JPG" to hash2)
        )
        assertTrue(unprobedRapid.isEmpty())
    }

    @Test
    fun strictModeExcludesHardwareSingleShotsEvenWithIdenticalDHash() {
        val entries = listOf(
            "DSC00301.JPG" to 30_000L,
            "DSC00302.JPG" to 30_400L
        )
        val exifHints = mapOf(
            "DSC00301.JPG" to BurstExifHint(isContinuousBurst = false, sequenceNumber = 0),
            "DSC00302.JPG" to BurstExifHint(isContinuousBurst = false, sequenceNumber = 0)
        )
        val badges = BurstGrouper.detectFusedBurstGroupsByTimestamp(
            entries = entries,
            mode = BurstDetectionMode.STRICT_BURST_ONLY,
            exifHints = exifHints,
            dHashes = mapOf("DSC00301.JPG" to 0x1234L, "DSC00302.JPG" to 0x1234L)
        )
        assertTrue(badges.isEmpty())
    }

    @Test
    fun buildStackedRunsCollapsesBurstsAndHonorsAutoScoringCoverSelection() {
        val k1 = "DSC00401.JPG|1000000"
        val k2 = "DSC00402.JPG|1000000"
        val k3 = "DSC00403.JPG|1000000"
        val standalone = "DSC00410.JPG|1000000"
        val entries = listOf(
            k1 to 40_000L,
            k2 to 40_200L,
            k3 to 40_400L,
            standalone to 60_000L
        )
        val scores = mapOf(
            k1 to BurstPhotoScore(k1, 0.70f, 0.70f, 1f, 0.6f, true, false),
            k2 to BurstPhotoScore(k2, 0.92f, 0.90f, 1f, 0.9f, true, false),
            k3 to BurstPhotoScore(k3, 0.40f, 0.85f, 0.1f, 0.6f, true, true)
        )

        // Stacked with auto-scoring ON -> cover is k2 (highest score)
        val stackedScored = BurstGrouper.buildStackedRuns(
            entries = entries,
            stackBursts = true,
            mode = BurstDetectionMode.INCLUDE_RAPID_SINGLE,
            scores = scores,
            enableAutoScoring = true
        )
        assertEquals(2, stackedScored.size)
        assertEquals(3, stackedScored[0].memberKeys.size)
        assertEquals(k2, stackedScored[0].coverKey)
        assertEquals(k2, stackedScored[0].bestKey)
        assertEquals(listOf(standalone), stackedScored[1].memberKeys)

        // Stacked with auto-scoring OFF -> cover falls back to first frame (k1)
        val stackedNoScore = BurstGrouper.buildStackedRuns(
            entries = entries,
            stackBursts = true,
            mode = BurstDetectionMode.INCLUDE_RAPID_SINGLE,
            scores = scores,
            enableAutoScoring = false
        )
        assertEquals(2, stackedNoScore.size)
        assertEquals(k1, stackedNoScore[0].coverKey)
        assertNull(stackedNoScore[0].bestKey)

        // Unstacked (e.g. Phase 2 compare-picking) -> flat 4 single entries
        val flat = BurstGrouper.buildStackedRuns(
            entries = entries,
            stackBursts = false,
            mode = BurstDetectionMode.INCLUDE_RAPID_SINGLE,
            scores = scores,
            enableAutoScoring = true
        )
        assertEquals(4, flat.size)
        assertFalse(flat.any { it.memberKeys.size > 1 })
    }
}
