package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A7cFirmwareDetectorTest {

    private fun mod(name: String, sha256: String): PluginFileEntry {
        return PluginFileEntry(
            name = name,
            sizeBytes = 4096L,
            lastModifiedMillis = 0L,
            sha256 = sha256
        )
    }

    @Test
    fun detect_pureFw203_v10_v110_v120_matchesCorrectChannelAndReleaseHint() {
        val v10Card = listOf(
            mod("MenuTouchFull.mod", "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e"),
            mod("LookPicker.mod", "c87013d778b9cc0ef4ef211f7f5118681a1163cfaf73f539d5a7abcb05e57ca6"),
            mod("AspectCrop.mod", "a27706a75811ae1f0931baea62d85646eb5e26fdd7366c6fbee2796206c56557"),
            mod("ShutterSound.mod", "0e464394358fb0b70873c398cfde5ab884be3dae04cb756f428d71c4aef3e78f"),
            mod("ScreenCal.mod", "2f6407e00c40a749630e17305f8e2acd02cd54a0015f87c583b4d274605ec86b"),
            mod("RearLcd60fps.mod", "810f5ef6e73bbaf5802ceab7e6df82a9752f819ae131cddf71f6f9bfaad3a5b0")
        )
        val res10 = A7cFirmwareDetector.detect(v10Card)
        assertEquals(A7cFirmwareDetectionStatus.MATCHED_FW_203, res10.status)
        assertEquals(A7cFirmwareChannel.FW_203, res10.recommendedChannel)
        assertEquals("v1.0", res10.detectedReleaseHint)
        assertFalse(res10.isHardBlocked)

        val v120CardWithOptional = listOf(
            mod("AspectCrop.mod", "da331a6b992e4bd79d918da79fdf7f352480226dcf33e4ee57aef4440f300600"),
            mod("FocusBracket.mod", "85f6c80f1e1d8fe9621f14b40b21d47784cc31f9eb99692bc0a99ecb43082ae6"),
            mod("GalleryTouch.mod", "cb228ead22ce93faccdd42805191f0782fdaaaa4f1b98cc408869315c956d346"),
            mod("HistLevel.mod", "714811110e74b3cdf76fbc3dfaf71a5bea8354d6f7d3a3ad1d8aca738bbd6c04"),
            mod("LookPicker.mod", "62e1179e43a23fc2617cd9810e961620e01426c051ca21e3c261d4665c90dfe1"),
            mod("MenuTouchFull.mod", "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e"),
            mod("RearLcd60fps.mod", "810f5ef6e73bbaf5802ceab7e6df82a9752f819ae131cddf71f6f9bfaad3a5b0"),
            mod("RecTally.mod", "7c5b56a1bab4ce3ad997d52650cb98ba50001ad232b59832209d61a264c745a1"),
            mod("ScreenCal.mod", "dc89167911d8f2a6d6b7a51605b1757edb37c43f230d35f3354f5520b9f254d2"),
            mod("ShutterSound.mod", "c5692a69c5b06b14e53cbad9adce6ffc6afc8ee65e544fc97697e9265e323dda"),
            mod("SoftSkinMenu.mod", "03a9983b75fee15fa342414f2a43e5e77ce7eaf27ec7b19f9dc632c22e56f181"),
            mod("OpenGate32.mod", "0699c64353e79cf67f9be107f3f6d8a78aded756b3435cd2abf613b619606c9e")
        )
        val res120 = A7cFirmwareDetector.detect(v120CardWithOptional)
        assertEquals(A7cFirmwareDetectionStatus.MATCHED_FW_203, res120.status)
        assertEquals(A7cFirmwareChannel.FW_203, res120.recommendedChannel)
        assertEquals("v1.2.0", res120.detectedReleaseHint)
    }

    @Test
    fun detect_pureFw200_includingNativeT_matchesFw200() {
        val fw200Card = listOf(
            mod("MenuTouchFull.mod", "1962fdc381ca24bc5be502c3d715cf2b3fbdb7ab30c849845735e6eb04346959"),
            mod("LookPicker.mod", "b5b4f0937366a05806dc47c583c15227909a66882a858601d60dc1bfb62aa4fc"),
            mod("NativeT.mod", "2140cc6902c95170e5fa056caaf4a35e97ae58d219412c653ee927b4b393db5f")
        )
        val res = A7cFirmwareDetector.detect(fw200Card)
        assertEquals(A7cFirmwareDetectionStatus.MATCHED_FW_200, res.status)
        assertEquals(A7cFirmwareChannel.FW_200, res.recommendedChannel)
        assertFalse(res.isHardBlocked)
    }

    @Test
    fun detect_legacyV051_blocksAndRequiresPcUpgrade() {
        val v051Card = listOf(
            mod("MenuTouchFull.mod", "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e"),
            mod("LookPicker.mod", "50b5210f9f3d10c61a5c071681f0bf4c2013eb8969ac75672804d1a1d886efa3"),
            mod("AspectCrop.mod", "86f51ed690548096df700a1e296ac82b3cac870056ccff7fc4700c87f04d11ba"),
            mod("ShutterSound.mod", "5d1c7eac295e466ef1579fff37f746b9f7e02496a1c033cd2805c94df11d270b"),
            mod("ScreenCal.mod", "10b4d215dedf90362465209c235ea340232414af098925ae5339d4c0e4b2c3a1")
        )
        val res = A7cFirmwareDetector.detect(v051Card)
        assertEquals(A7cFirmwareDetectionStatus.LEGACY_V0X_NEEDS_PC, res.status)
        assertNull(res.recommendedChannel)
        assertTrue(res.isHardBlocked)
        assertEquals("v0.5.1", res.detectedReleaseHint)
    }

    @Test
    fun detect_mixedFw200AndFw203_hardBlocksWithPerFileBreakdown() {
        val mixedCard = listOf(
            mod("MenuTouchFull.mod", "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e"), // FW 2.03
            mod("LookPicker.mod", "b5b4f0937366a05806dc47c583c15227909a66882a858601d60dc1bfb62aa4fc")     // FW 2.00
        )
        val res = A7cFirmwareDetector.detect(mixedCard)
        assertEquals(A7cFirmwareDetectionStatus.MIXED_CONFLICT, res.status)
        assertNull(res.recommendedChannel)
        assertTrue(res.isHardBlocked)
        assertEquals(A7cModFingerprintClass.FW_200, res.fileMatches.first { it.fileName == "LookPicker.mod" }.classification)
        assertEquals(A7cModFingerprintClass.FW_203_V1X, res.fileMatches.first { it.fileName == "MenuTouchFull.mod" }.classification)
    }

    @Test
    fun detect_forbiddenOpenGateCheckMod_hardBlocks() {
        val badCard = listOf(
            mod("MenuTouchFull.mod", "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e"),
            mod("OpenGateCheck.mod", "f".repeat(64))
        )
        val res = A7cFirmwareDetector.detect(badCard)
        assertEquals(A7cFirmwareDetectionStatus.MIXED_CONFLICT, res.status)
        assertTrue(res.hasForbiddenOpenGateCheck)
        assertTrue(res.isHardBlocked)
    }

    @Test
    fun detect_emptyOrUnknownCard_returnsUnknownAndAllowsManualSelection() {
        val emptyRes = A7cFirmwareDetector.detect(emptyList())
        assertEquals(A7cFirmwareDetectionStatus.UNKNOWN_OR_EMPTY, emptyRes.status)
        assertFalse(emptyRes.isHardBlocked)
        assertTrue(emptyRes.canManuallySelectChannel)

        val unknownOfficialCard = listOf(
            mod("MenuTouchFull.mod", "11167ce6e5e803d2ac975b159c03057b2811b81f6cf6fb908a38dfefd4740e3e"),
            mod("LookPicker.mod", "9".repeat(64)) // unrecognized official mod hash
        )
        val unknownRes = A7cFirmwareDetector.detect(unknownOfficialCard)
        assertEquals(A7cFirmwareDetectionStatus.UNKNOWN_OR_EMPTY, unknownRes.status)
        assertTrue(unknownRes.hasUnknownOfficialMod)
        assertTrue(unknownRes.canManuallySelectChannel)
    }
}
