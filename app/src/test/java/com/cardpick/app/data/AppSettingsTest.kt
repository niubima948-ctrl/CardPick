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
        assertEquals(UsbDirectWriteMode.ALL_VERIFIED, defaults.usbDirectWriteMode)
        assertEquals(WatermarkLookNameLanguage.ENGLISH, defaults.watermarkLookNameLanguage)
        assertTrue(defaults.autoCheckAppUpdates)
    }

    @Test
    fun `watermarkLookNameLanguage defaults to ENGLISH and parses valid ids`() {
        assertEquals(WatermarkLookNameLanguage.ENGLISH, WatermarkLookNameLanguage.fromId(null))
        assertEquals(WatermarkLookNameLanguage.ENGLISH, WatermarkLookNameLanguage.fromId("unknown"))
        assertEquals(WatermarkLookNameLanguage.ENGLISH, WatermarkLookNameLanguage.fromId("english"))
        assertEquals(WatermarkLookNameLanguage.CHINESE, WatermarkLookNameLanguage.fromId("chinese"))
    }

    @Test
    fun `usbDirectWriteMode parses ids and enforces USB2 vs USB3 policy`() {
        assertEquals(UsbDirectWriteMode.ALL_VERIFIED, UsbDirectWriteMode.fromId(null))
        assertEquals(UsbDirectWriteMode.ALL_VERIFIED, UsbDirectWriteMode.fromId("bad"))
        assertEquals(UsbDirectWriteMode.HANDOFF_ONLY, UsbDirectWriteMode.fromId("handoff_only"))
        assertEquals(UsbDirectWriteMode.USB2_ONLY, UsbDirectWriteMode.fromId("usb2_only"))
        assertEquals(UsbDirectWriteMode.ALL_VERIFIED, UsbDirectWriteMode.fromId("all_verified"))

        assertFalse(UsbDirectWriteMode.HANDOFF_ONLY.allowsDirectWrite(isUsb2Connection = true))
        assertFalse(UsbDirectWriteMode.HANDOFF_ONLY.allowsDirectWrite(isUsb2Connection = false))

        assertTrue(UsbDirectWriteMode.USB2_ONLY.allowsDirectWrite(isUsb2Connection = true))
        assertFalse(UsbDirectWriteMode.USB2_ONLY.allowsDirectWrite(isUsb2Connection = false))

        assertTrue(UsbDirectWriteMode.ALL_VERIFIED.allowsDirectWrite(isUsb2Connection = true))
        assertTrue(UsbDirectWriteMode.ALL_VERIFIED.allowsDirectWrite(isUsb2Connection = false))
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
