package com.cardpick.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatermarkRenderPolicyTest {

    @Test
    fun resolveForCamera_genericBranch_handlesUnknownBrandAndEmptyExif() {
        // Unknown brand with model (Panasonic Lumix DC-S5M2)
        val (brand1, model1) = LookBrand.resolveForCamera("Panasonic", "DC-S5M2")
        assertEquals(LookBrand.GENERIC, brand1)
        assertEquals("DC-S5M2", model1)

        // Unknown brand with only model
        val (brand2, model2) = LookBrand.resolveForCamera(null, "DC-S5M2")
        assertEquals(LookBrand.GENERIC, brand2)
        assertEquals("DC-S5M2", model2)

        // Unknown brand with only make
        val (brand3, model3) = LookBrand.resolveForCamera("Pentax", null)
        assertEquals(LookBrand.GENERIC, brand3)
        assertEquals("Pentax", model3)

        // Completely empty / blank EXIF falls back to GENERIC + "CAMERA"
        val (brand4, model4) = LookBrand.resolveForCamera(null, null)
        assertEquals(LookBrand.GENERIC, brand4)
        assertEquals("CAMERA", model4)

        val (brand5, model5) = LookBrand.resolveForCamera("   ", "")
        assertEquals(LookBrand.GENERIC, brand5)
        assertEquals("CAMERA", model5)
    }

    @Test
    fun allLookBrandEntries_haveExpectedLogoRes_fixedColors_andOpticalScale() {
        assertEquals(11, LookBrand.entries.size)
        val expectedFixedColorBrands = setOf(LookBrand.KODAK, LookBrand.LEICA)

        for (brand in LookBrand.entries) {
            val resId = brand.logoDrawableResOrNull()
            if (brand == LookBrand.GENERIC) {
                assertNull("GENERIC must not have a logo drawable", resId)
            } else {
                assertNotNull("${brand.name} must map to a valid logo drawable", resId)
                assertTrue("${brand.name} drawable id must be non-zero", resId != 0)
            }

            assertEquals(
                "${brand.name} fixedColors mismatch",
                brand in expectedFixedColorBrands,
                brand.hasFixedColors
            )
            assertTrue(
                "${brand.name} opticalScale out of sane range: ${brand.opticalScale}",
                brand.opticalScale in 0.85f..1.35f
            )
        }
    }

    @Test
    fun genericBrand_hidesBrandMarkAndDividerAcrossAllStyles_whileKnownBrandsShowThem() {
        for (style in WatermarkStyle.entries) {
            assertFalse(
                "GENERIC must hide brand mark in $style",
                WatermarkRenderPolicy.shouldShowBrandMark(LookBrand.GENERIC, style)
            )
            assertFalse(
                "GENERIC must hide divider in $style",
                WatermarkRenderPolicy.shouldShowBrandDivider(LookBrand.GENERIC, style)
            )
        }

        // Known brand (e.g. NIKON, SONY) shows brand mark on every non-OFF style
        for (brand in listOf(LookBrand.SONY, LookBrand.NIKON, LookBrand.KODAK, LookBrand.LEICA)) {
            assertFalse(WatermarkRenderPolicy.shouldShowBrandMark(brand, WatermarkStyle.OFF))
            assertTrue(WatermarkRenderPolicy.shouldShowBrandMark(brand, WatermarkStyle.MINIMAL_PILL))
            assertTrue(WatermarkRenderPolicy.shouldShowBrandMark(brand, WatermarkStyle.FLOATING_CENTER))
            assertTrue(WatermarkRenderPolicy.shouldShowBrandMark(brand, WatermarkStyle.GALLERY_FRAME))
            assertTrue(WatermarkRenderPolicy.shouldShowBrandMark(brand, WatermarkStyle.DUAL_CORNER))
            assertTrue(WatermarkRenderPolicy.shouldShowBrandMark(brand, WatermarkStyle.AMBIENT_FRAME))

            // Divider only on DUAL_CORNER and MINIMAL_PILL
            assertTrue(WatermarkRenderPolicy.shouldShowBrandDivider(brand, WatermarkStyle.DUAL_CORNER))
            assertTrue(WatermarkRenderPolicy.shouldShowBrandDivider(brand, WatermarkStyle.MINIMAL_PILL))
            assertFalse(WatermarkRenderPolicy.shouldShowBrandDivider(brand, WatermarkStyle.FLOATING_CENTER))
            assertFalse(WatermarkRenderPolicy.shouldShowBrandDivider(brand, WatermarkStyle.GALLERY_FRAME))
            assertFalse(WatermarkRenderPolicy.shouldShowBrandDivider(brand, WatermarkStyle.AMBIENT_FRAME))
            assertFalse(WatermarkRenderPolicy.shouldShowBrandDivider(brand, WatermarkStyle.OFF))
        }
    }

    @Test
    fun shadowPolicy_matchesStyleTiers_andClampsAcross480pxTo6400px() {
        // No shadow on GALLERY_FRAME, MINIMAL_PILL, OFF
        for (noShadowStyle in listOf(WatermarkStyle.GALLERY_FRAME, WatermarkStyle.MINIMAL_PILL, WatermarkStyle.OFF)) {
            assertNull("Export shadow must be null for $noShadowStyle", WatermarkRenderPolicy.exportShadowFor(noShadowStyle, 48f))
            assertNull("Compose shadow must be null for $noShadowStyle", WatermarkRenderPolicy.composeShadowFor(noShadowStyle))
        }

        // Standard overlay tier: FLOATING_CENTER & DUAL_CORNER
        for (overlayStyle in listOf(WatermarkStyle.FLOATING_CENTER, WatermarkStyle.DUAL_CORNER)) {
            val compose = WatermarkRenderPolicy.composeShadowFor(overlayStyle)
            assertNotNull(compose)
            assertTrue(compose!!.alpha in 0.42f..0.50f)
            assertTrue(compose.api29FallbackAlpha in 0.14f..0.18f)
            assertTrue(compose.offsetYDp > 0f && compose.blurRadiusDp > 0f)

            // Low-res (shortEdge = 480px -> textSize ~ 16..22px)
            val lowExport = WatermarkRenderPolicy.exportShadowFor(overlayStyle, 16f)!!
            assertEquals(0f, lowExport.offsetX, 0.0001f)
            assertTrue(lowExport.alpha in 107..128)
            assertTrue(lowExport.offsetY in WatermarkRenderPolicy.OVERLAY_OFFSET_Y_MIN_PX..WatermarkRenderPolicy.OVERLAY_OFFSET_Y_MAX_PX)
            assertTrue(lowExport.blurRadius in WatermarkRenderPolicy.OVERLAY_BLUR_MIN_PX..WatermarkRenderPolicy.OVERLAY_BLUR_MAX_PX)

            // Extreme tiny textSize clamps cleanly to min bounds
            val tinyExport = WatermarkRenderPolicy.exportShadowFor(overlayStyle, 4f)!!
            assertEquals(WatermarkRenderPolicy.OVERLAY_OFFSET_Y_MIN_PX, tinyExport.offsetY, 0.0001f)
            assertEquals(WatermarkRenderPolicy.OVERLAY_BLUR_MIN_PX, tinyExport.blurRadius, 0.0001f)

            // High-res (shortEdge = 6400px -> textSize = 140px) clamps cleanly to max bounds
            val highExport = WatermarkRenderPolicy.exportShadowFor(overlayStyle, 140f)!!
            assertEquals(0f, highExport.offsetX, 0.0001f)
            assertEquals(WatermarkRenderPolicy.OVERLAY_OFFSET_Y_MAX_PX, highExport.offsetY, 0.0001f)
            assertEquals(WatermarkRenderPolicy.OVERLAY_BLUR_MAX_PX, highExport.blurRadius, 0.0001f)
        }

        // Lighter ambient tier: AMBIENT_FRAME
        val ambientCompose = WatermarkRenderPolicy.composeShadowFor(WatermarkStyle.AMBIENT_FRAME)!!
        assertTrue(ambientCompose.alpha in 0.26f..0.32f)
        assertTrue(ambientCompose.api29FallbackAlpha in 0.14f..0.18f)

        val ambientLow = WatermarkRenderPolicy.exportShadowFor(WatermarkStyle.AMBIENT_FRAME, 22f)!!
        assertEquals(0f, ambientLow.offsetX, 0.0001f)
        assertTrue(ambientLow.alpha in 66..82)
        assertTrue(ambientLow.blurRadius in WatermarkRenderPolicy.AMBIENT_BLUR_MIN_PX..WatermarkRenderPolicy.AMBIENT_BLUR_MAX_PX)

        val ambientHigh = WatermarkRenderPolicy.exportShadowFor(WatermarkStyle.AMBIENT_FRAME, 118f)!!
        assertEquals(WatermarkRenderPolicy.AMBIENT_OFFSET_Y_MAX_PX, ambientHigh.offsetY, 0.0001f)
        assertEquals(WatermarkRenderPolicy.AMBIENT_BLUR_MAX_PX, ambientHigh.blurRadius, 0.0001f)
    }

    @Test
    fun ambientFramePolicy_constantsAndBorderScaling_withinSpecRanges() {
        assertTrue(WatermarkRenderPolicy.AMBIENT_SATURATION_BOOST in 1.20f..1.25f)
        assertTrue(WatermarkRenderPolicy.AMBIENT_SCRIM_TOP_ALPHA in 0.14f..0.20f)
        assertTrue(WatermarkRenderPolicy.AMBIENT_SCRIM_MID_ALPHA in 0.14f..0.20f)
        assertTrue(WatermarkRenderPolicy.AMBIENT_SCRIM_BOTTOM_ALPHA in 0.32f..0.38f)
        assertTrue(WatermarkRenderPolicy.AMBIENT_SCRIM_BOTTOM_ALPHA > WatermarkRenderPolicy.AMBIENT_SCRIM_TOP_ALPHA)
        assertTrue(WatermarkRenderPolicy.AMBIENT_PHOTO_BORDER_ALPHA in 0.12f..0.16f)
        assertTrue(WatermarkRenderPolicy.AMBIENT_PHOTO_BORDER_DP in 0.5f..1.0f)

        // Export border stroke scales proportionally and clamps between 1px and 5px
        assertEquals(1f, WatermarkRenderPolicy.ambientPhotoBorderWidthPx(480f), 0.0001f)
        assertTrue(WatermarkRenderPolicy.ambientPhotoBorderWidthPx(1080f) in 1.5f..2.5f)
        assertEquals(5f, WatermarkRenderPolicy.ambientPhotoBorderWidthPx(6400f), 0.0001f)
    }
}
