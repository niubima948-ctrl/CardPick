package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsTest {

    @Test
    fun `default quick rating and display settings preserve expected defaults`() {
        val defaults = AppSettings()
        assertEquals(AppThemeMode.SYSTEM, defaults.themeMode)
        assertEquals(3, defaults.safeGridColumns)
        assertFalse(defaults.enableQuickOneTapRating)
        assertEquals(5, defaults.quickRatingStar)
        assertFalse(defaults.autoAdvanceAfterRating)
        assertFalse(defaults.enableUsbDirectDrive)
        assertEquals(WatermarkLookNameLanguage.ENGLISH, defaults.watermarkLookNameLanguage)
        assertTrue(defaults.autoCheckAppUpdates)
    }

    @Test
    fun `usbDirectWriteMode silently normalizes legacy ids to ALL_VERIFIED`() {
        assertEquals(UsbDirectWriteMode.ALL_VERIFIED, UsbDirectWriteMode.fromId(null))
        assertEquals(UsbDirectWriteMode.ALL_VERIFIED, UsbDirectWriteMode.fromId("bad"))
        assertEquals(UsbDirectWriteMode.ALL_VERIFIED, UsbDirectWriteMode.fromId("handoff_only"))
        assertEquals(UsbDirectWriteMode.ALL_VERIFIED, UsbDirectWriteMode.fromId("usb2_only"))
        assertEquals(UsbDirectWriteMode.ALL_VERIFIED, UsbDirectWriteMode.fromId("all_verified"))

        // Redline compatibility contract preserved on enum methods
        assertFalse(UsbDirectWriteMode.HANDOFF_ONLY.allowsDirectWrite(isUsb2Connection = true))
        assertFalse(UsbDirectWriteMode.HANDOFF_ONLY.allowsDirectWrite(isUsb2Connection = false))
        assertTrue(UsbDirectWriteMode.USB2_ONLY.allowsDirectWrite(isUsb2Connection = true))
        assertFalse(UsbDirectWriteMode.USB2_ONLY.allowsDirectWrite(isUsb2Connection = false))
        assertTrue(UsbDirectWriteMode.ALL_VERIFIED.allowsDirectWrite(isUsb2Connection = true))
        assertTrue(UsbDirectWriteMode.ALL_VERIFIED.allowsDirectWrite(isUsb2Connection = false))
    }

    @Test
    fun `usbAttachAliasController computes idempotent component state transitions`() {
        val defaultState = android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        val enabledState = android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        val disabledState = android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED

        assertEquals(enabledState, UsbAttachAliasController.computeDesiredAliasComponentState(true))
        assertEquals(disabledState, UsbAttachAliasController.computeDesiredAliasComponentState(false))

        // Fresh install (manifest enabled=false -> DEFAULT) in System Mount -> NO unnecessary write
        assertFalse(UsbAttachAliasController.shouldChangeAliasComponentState(defaultState, false))
        // Restored backup with Direct Drive enabled -> MUST enable
        assertTrue(UsbAttachAliasController.shouldChangeAliasComponentState(defaultState, true))
        // Already aligned -> NO unnecessary PACKAGE_CHANGED broadcast
        assertFalse(UsbAttachAliasController.shouldChangeAliasComponentState(enabledState, true))
        assertFalse(UsbAttachAliasController.shouldChangeAliasComponentState(disabledState, false))
        // Mode switch -> MUST toggle
        assertTrue(UsbAttachAliasController.shouldChangeAliasComponentState(enabledState, false))
        assertTrue(UsbAttachAliasController.shouldChangeAliasComponentState(disabledState, true))
    }

    @Test
    fun `sanitizeGridColumns clamps strictly to 3 or 4 columns`() {
        assertEquals(3, sanitizeGridColumns(1))
        assertEquals(3, sanitizeGridColumns(3))
        assertEquals(4, sanitizeGridColumns(4))
        assertEquals(4, sanitizeGridColumns(6))
    }

    @Test
    fun `themeMode parses valid and unknown ids safely`() {
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromId(null))
        assertEquals(AppThemeMode.SYSTEM, AppThemeMode.fromId("unknown"))
        assertEquals(AppThemeMode.LIGHT, AppThemeMode.fromId("light"))
        assertEquals(AppThemeMode.DARK, AppThemeMode.fromId("dark"))
    }

    @Test
    fun `computeQuickRatingTarget applies default star when unrated`() {
        assertEquals(5, computeQuickRatingTarget(currentRating = 0, defaultStar = 5))
        assertEquals(1, computeQuickRatingTarget(currentRating = 0, defaultStar = 1))
        assertEquals(3, computeQuickRatingTarget(currentRating = 0, defaultStar = 3))
    }

    @Test
    fun `computeQuickRatingTarget clears any existing star rating to zero`() {
        assertEquals(0, computeQuickRatingTarget(currentRating = 5, defaultStar = 5))
        assertEquals(0, computeQuickRatingTarget(currentRating = 3, defaultStar = 5))
        assertEquals(0, computeQuickRatingTarget(currentRating = 1, defaultStar = 5))
        assertEquals(0, computeQuickRatingTarget(currentRating = 4, defaultStar = 1))
    }

    @Test
    fun `computeQuickRatingTarget clamps invalid default star into 1 to 5`() {
        assertEquals(1, computeQuickRatingTarget(currentRating = 0, defaultStar = 0))
        assertEquals(1, computeQuickRatingTarget(currentRating = 0, defaultStar = -2))
        assertEquals(5, computeQuickRatingTarget(currentRating = 0, defaultStar = 9))
    }

    @Test
    fun `shouldAutoAdvanceAfterRating triggers only when enabled and non-zero star is applied`() {
        assertTrue(shouldAutoAdvanceAfterRating(previousRating = 0, nextRating = 5, autoAdvanceEnabled = true))
        assertTrue(shouldAutoAdvanceAfterRating(previousRating = 3, nextRating = 5, autoAdvanceEnabled = true))
        assertFalse(shouldAutoAdvanceAfterRating(previousRating = 5, nextRating = 0, autoAdvanceEnabled = true))
        assertFalse(shouldAutoAdvanceAfterRating(previousRating = 3, nextRating = 0, autoAdvanceEnabled = true))
        assertFalse(shouldAutoAdvanceAfterRating(previousRating = 5, nextRating = 5, autoAdvanceEnabled = true))
        assertFalse(shouldAutoAdvanceAfterRating(previousRating = 0, nextRating = 5, autoAdvanceEnabled = false))
    }
}
