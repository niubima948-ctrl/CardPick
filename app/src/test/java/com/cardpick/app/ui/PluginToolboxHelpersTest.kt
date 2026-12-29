package com.cardpick.app.ui

import com.cardpick.app.R
import com.cardpick.app.data.A7cPluginProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginToolboxHelpersTest {

    @Test
    fun resolveKnownModTitleRes_mapsOfficialModulesCaseInsensitively() {
        assertEquals(R.string.plugin_mod_name_aspect_crop, resolveKnownModTitleRes("AspectCrop.mod"))
        assertEquals(R.string.plugin_mod_name_look_picker, resolveKnownModTitleRes("lookpicker.mod"))
        assertEquals(R.string.plugin_mod_name_menu_touch_full, resolveKnownModTitleRes("MENUTOUCHFULL.MOD"))
        assertEquals(R.string.plugin_mod_name_screen_cal, resolveKnownModTitleRes("  ScreenCal.mod "))
        assertEquals(R.string.plugin_mod_name_shutter_sound, resolveKnownModTitleRes("ShutterSound.mod"))
        assertEquals(R.string.plugin_mod_name_soft_skin_menu, resolveKnownModTitleRes("softskinmenu.MOD"))
        assertEquals(R.string.plugin_mod_name_rear_lcd_60fps, resolveKnownModTitleRes("RearLcd60fps.mod"))
        assertEquals(R.string.plugin_mod_name_open_gate_32, resolveKnownModTitleRes("opengate32.MOD"))
        assertEquals(R.string.plugin_mod_name_focus_bracket, resolveKnownModTitleRes("FocusBracket.mod"))
        assertEquals(R.string.plugin_mod_name_rec_tally, resolveKnownModTitleRes("RecTally.mod"))
        assertEquals(R.string.plugin_mod_name_hist_level, resolveKnownModTitleRes("HistLevel.mod"))
        assertEquals(R.string.plugin_mod_name_gallery_touch, resolveKnownModTitleRes("GalleryTouch.mod"))
        assertEquals(R.string.plugin_mod_name_native_t, resolveKnownModTitleRes("NativeT.mod"))
    }

    @Test
    fun resolveKnownModTitleRes_returnsNullForUnknownThirdPartyMod() {
        assertNull(resolveKnownModTitleRes("MyCustomTool.mod"))
        assertNull(resolveKnownModTitleRes(""))
    }

    @Test
    fun formatAssetDisplayName_cleansBinExtensionAndUnderscores() {
        assertEquals("classic chrome v2", formatAssetDisplayName("classic_chrome_v2.bin"))
        assertEquals("a7c extra 11", formatAssetDisplayName("a7c__extra_11.BIN"))
        assertEquals("Portra400", formatAssetDisplayName("Portra400.bin"))
        assertEquals(".bin", formatAssetDisplayName(".bin"))
    }

    @Test
    fun computeModsBudgetFraction_respectsBothByteAndCountLimits() {
        assertEquals(0f, computeModsBudgetFraction(totalBytes = 0L, modCount = 0), 0.0001f)
        assertEquals(0f, computeModsBudgetFraction(totalBytes = -100L, modCount = -2), 0.0001f)

        val halfBytes = computeModsBudgetFraction(
            totalBytes = A7cPluginProtocol.MAX_MODS_TOTAL_BYTES / 2L,
            modCount = 2
        )
        assertEquals(0.5f, halfBytes, 0.001f)

        val halfCount = computeModsBudgetFraction(
            totalBytes = 1024L,
            modCount = A7cPluginProtocol.MAX_MOD_COUNT / 2
        )
        assertEquals(0.5f, halfCount, 0.001f)

        val overLimit = computeModsBudgetFraction(
            totalBytes = A7cPluginProtocol.MAX_MODS_TOTAL_BYTES * 2L,
            modCount = A7cPluginProtocol.MAX_MOD_COUNT + 4
        )
        assertEquals(1f, overLimit, 0.0001f)
        assertTrue(computeModsBudgetFraction(129_126L, 5) in 0.2f..0.4f)
    }
}
