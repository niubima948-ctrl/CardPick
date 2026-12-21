package com.cardpick.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardPickModeSwitchGuardTest {

    @Test
    fun shouldAbortSystemDetectLoop_abortsWhenDirectEnabledOrClaiming() {
        assertFalse(shouldAbortSystemDetectLoop(enableUsbDirectDrive = false, isClaimingOrActive = false))
        assertTrue(shouldAbortSystemDetectLoop(enableUsbDirectDrive = true, isClaimingOrActive = false))
        assertTrue(shouldAbortSystemDetectLoop(enableUsbDirectDrive = false, isClaimingOrActive = true))
        assertTrue(shouldAbortSystemDetectLoop(enableUsbDirectDrive = true, isClaimingOrActive = true))
    }

    @Test
    fun resolveMainContentStage_showsScanningEvenBeforeHasSourceTurnsTrue() {
        assertEquals(
            MainContentStage.SCANNING,
            resolveMainContentStage(hasSource = false, isScanning = true, hasVisiblePhotos = false)
        )
        assertEquals(
            MainContentStage.NO_SOURCE,
            resolveMainContentStage(hasSource = false, isScanning = false, hasVisiblePhotos = false)
        )
        assertEquals(
            MainContentStage.EMPTY_FILTERED,
            resolveMainContentStage(hasSource = true, isScanning = false, hasVisiblePhotos = false)
        )
        assertEquals(
            MainContentStage.PHOTO_GRID,
            resolveMainContentStage(hasSource = true, isScanning = false, hasVisiblePhotos = true)
        )
    }
}
