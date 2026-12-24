package com.cardpick.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardPickColorSystemTest {

    private fun contrastRatio(fg: Color, bg: Color): Float {
        val l1 = fg.luminance()
        val l2 = bg.luminance()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    private fun assertContrast(label: String, fg: Color, bg: Color, minRatio: Float) {
        val actual = contrastRatio(fg, bg)
        assertTrue(
            String.format(Locale.US, "%s contrast %.2f:1 < required %.1f:1", label, actual, minRatio),
            actual >= minRatio
        )
    }

    private fun channelSpread(c: Color): Float {
        val maxC = max(c.red, max(c.green, c.blue))
        val minC = min(c.red, min(c.green, c.blue))
        return maxC - minC
    }

    @Test
    fun lightPalette_matchesSpecAndPassesAllContrastPairs() {
        val scheme = CardPickColorSchemes.Light
        val ext = buildCardPickExtendedColors(darkTheme = false)

        // Exact neutral ceramic-white surface ladder
        assertEquals(Color(0xFFFCFCFC), scheme.surface)
        assertEquals(Color(0xFFFCFCFC), scheme.background)
        assertEquals(Color(0xFFFFFFFF), scheme.surfaceContainerLowest)
        assertEquals(Color(0xFFF4F4F8), scheme.surfaceContainerLow)
        assertEquals(Color(0xFFEAEBF0), scheme.surfaceContainer)
        assertEquals(Color(0xFFE1E4EB), scheme.surfaceContainerHigh)
        assertEquals(Color(0xFFD6DBE4), scheme.surfaceContainerHighest)
        assertEquals(Color(0xFF181B20), scheme.onSurface)
        assertEquals(Color(0xFF555C66), scheme.onSurfaceVariant)
        assertEquals(Color(0xFF7E858F), scheme.outline)
        assertEquals(Color(0xFFDFE3EB), scheme.outlineVariant)

        // Primary & Error roles
        assertEquals(Color(0xFF2864D4), scheme.primary)
        assertEquals(Color(0xFFFFFFFF), scheme.onPrimary)
        assertEquals(Color(0xFFE0ECF4), scheme.primaryContainer)
        assertEquals(Color(0xFF10346E), scheme.onPrimaryContainer)
        assertEquals(Color(0xFFC93326), scheme.error)
        assertEquals(Color(0xFFFFFFFF), scheme.onError)
        assertEquals(Color(0xFFFCE6E4), scheme.errorContainer)
        assertEquals(Color(0xFF7C1B14), scheme.onErrorContainer)

        // Extended semantic roles
        assertEquals(Color(0xFF1E7E45), ext.emerald.accent)
        assertEquals(Color(0xFFFFFFFF), ext.emerald.onAccent)
        assertEquals(Color(0xFFE1F4E8), ext.emerald.container)
        assertEquals(Color(0xFF0E4D28), ext.emerald.onContainer)

        assertEquals(Color(0xFF8F5E00), ext.amber.accent)
        assertEquals(Color(0xFFFFFFFF), ext.amber.onAccent)
        assertEquals(Color(0xFFFDF2D6), ext.amber.container)
        assertEquals(Color(0xFF5C3B00), ext.amber.onContainer)

        assertEquals(Color(0xFFE8ECF0), ext.slate.container)
        assertEquals(Color(0xFF2E3F50), ext.slate.onContainer)

        // Floating card elevation helper in Light mode: #FFFFFF + 1dp #DFE3EB border
        assertEquals(Color(0xFFFFFFFF), ext.floatingCardSurface)
        assertNotNull(ext.floatingCardBorder)

        // Floating capsule snackbar in Light mode: Ceramic White + deep ink + Camera Blue action
        assertEquals(Color(0xFFFFFFFF), ext.snackbarContainer)
        assertEquals(Color(0xFF181B20), ext.snackbarContent)
        assertEquals(Color(0xFF2864D4), ext.snackbarAction)
        assertEquals(Color(0xFFDFE3EB), ext.snackbarBorder)
        assertContrast("Light snackbarContent / snackbarContainer", ext.snackbarContent, ext.snackbarContainer, 4.5f)
        assertContrast("Light snackbarAction / snackbarContainer", ext.snackbarAction, ext.snackbarContainer, 4.5f)

        // Surface luminance progression
        assertTrue(scheme.surfaceContainerLowest.luminance() > scheme.surface.luminance())
        assertTrue(scheme.surface.luminance() > scheme.surfaceContainerLow.luminance())
        assertTrue(scheme.surfaceContainerLow.luminance() > scheme.surfaceContainer.luminance())
        assertTrue(scheme.surfaceContainer.luminance() > scheme.surfaceContainerHigh.luminance())
        assertTrue(scheme.surfaceContainerHigh.luminance() > scheme.surfaceContainerHighest.luminance())

        // WCAG AA Text & Button foreground contrast (>= 4.5:1)
        assertContrast("Light onSurface / surface", scheme.onSurface, scheme.surface, 4.5f)
        assertContrast("Light onSurface / surfaceContainerLow", scheme.onSurface, scheme.surfaceContainerLow, 4.5f)
        assertContrast("Light onSurface / surfaceContainerHighest", scheme.onSurface, scheme.surfaceContainerHighest, 4.5f)
        assertContrast("Light onSurfaceVariant / surface", scheme.onSurfaceVariant, scheme.surface, 4.5f)
        assertContrast("Light onSurfaceVariant / surfaceContainerLow", scheme.onSurfaceVariant, scheme.surfaceContainerLow, 4.5f)
        assertContrast("Light onSurfaceVariant / surfaceContainerHigh", scheme.onSurfaceVariant, scheme.surfaceContainerHigh, 4.5f)

        assertContrast("Light onPrimary / primary", scheme.onPrimary, scheme.primary, 4.5f)
        assertContrast("Light onPrimaryContainer / primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer, 4.5f)
        assertContrast("Light onError / error", scheme.onError, scheme.error, 4.5f)
        assertContrast("Light onErrorContainer / errorContainer", scheme.onErrorContainer, scheme.errorContainer, 4.5f)

        assertContrast("Light emerald onAccent / accent", ext.emerald.onAccent, ext.emerald.accent, 4.5f)
        assertContrast("Light emerald onContainer / container", ext.emerald.onContainer, ext.emerald.container, 4.5f)
        assertContrast("Light amber onAccent / accent", ext.amber.onAccent, ext.amber.accent, 4.5f)
        assertContrast("Light amber onContainer / container", ext.amber.onContainer, ext.amber.container, 4.5f)
        assertContrast("Light slate onContainer / container", ext.slate.onContainer, ext.slate.container, 4.5f)

        assertContrast("Light filterPickContent / filterPickContainer", ext.filterPickContent, ext.filterPickContainer, 4.5f)
        assertContrast("Light filterRejectContent / filterRejectContainer", ext.filterRejectContent, ext.filterRejectContainer, 4.5f)
        assertContrast("Light filterStarTint / filterStarContainer", ext.filterStarTint, ext.filterStarContainer, 4.5f)

        // Non-text outline & icon contrast (>= 3.0:1)
        assertContrast("Light outline / surface", scheme.outline, scheme.surface, 3.0f)
        assertContrast("Light primary / surface", scheme.primary, scheme.surface, 3.0f)
        assertContrast("Light error / surface", scheme.error, scheme.surface, 3.0f)
        assertContrast("Light emerald.accent / surface", ext.emerald.accent, scheme.surface, 3.0f)
        assertContrast("Light amber.accent / surface", ext.amber.accent, scheme.surface, 3.0f)
        assertContrast("Light filterStarTint / surfaceContainerHigh", ext.filterStarTint, scheme.surfaceContainerHigh, 3.0f)
    }

    @Test
    fun darkPalette_matchesSpecAndPassesAllContrastPairs() {
        val scheme = CardPickColorSchemes.Dark
        val ext = buildCardPickExtendedColors(darkTheme = true)

        // Exact neutral charcoal surface ladder
        assertEquals(Color(0xFF121316), scheme.surface)
        assertEquals(Color(0xFF121316), scheme.background)
        assertEquals(Color(0xFF0C0D10), scheme.surfaceContainerLowest)
        assertEquals(Color(0xFF17191D), scheme.surfaceContainerLow)
        assertEquals(Color(0xFF1B1D21), scheme.surfaceContainer)
        assertEquals(Color(0xFF24272D), scheme.surfaceContainerHigh)
        assertEquals(Color(0xFF2E323A), scheme.surfaceContainerHighest)
        assertEquals(Color(0xFFECEEF2), scheme.onSurface)
        assertEquals(Color(0xFFA4AAB4), scheme.onSurfaceVariant)
        assertEquals(Color(0xFF6E747F), scheme.outline)
        assertEquals(Color(0xFF2E323B), scheme.outlineVariant)

        // Primary & Error roles
        assertEquals(Color(0xFF8CB8FF), scheme.primary)
        assertEquals(Color(0xFF082452), scheme.onPrimary)
        assertEquals(Color(0xFF1D3557), scheme.primaryContainer)
        assertEquals(Color(0xFFD4E5FF), scheme.onPrimaryContainer)
        assertEquals(Color(0xFFFF8A7D), scheme.error)
        assertEquals(Color(0xFF540B06), scheme.onError)
        assertEquals(Color(0xFF4C1C18), scheme.errorContainer)
        assertEquals(Color(0xFFFFDAD6), scheme.onErrorContainer)

        // Extended semantic roles
        assertEquals(Color(0xFF6FD698), ext.emerald.accent)
        assertEquals(Color(0xFF072B16), ext.emerald.onAccent)
        assertEquals(Color(0xFF163B27), ext.emerald.container)
        assertEquals(Color(0xFFC5F3D7), ext.emerald.onContainer)

        assertEquals(Color(0xFFF0C35A), ext.amber.accent)
        assertEquals(Color(0xFF352300), ext.amber.onAccent)
        assertEquals(Color(0xFF3D2E10), ext.amber.container)
        assertEquals(Color(0xFFFDE8B4), ext.amber.onContainer)

        assertEquals(Color(0xFF272D35), ext.slate.container)
        assertEquals(Color(0xFFC2CEDB), ext.slate.onContainer)

        // Floating card elevation helper in Dark mode: #17191D without hard border
        assertEquals(Color(0xFF17191D), ext.floatingCardSurface)
        assertNull(ext.floatingCardBorder)

        // Floating capsule snackbar in Dark mode: Elevated Charcoal + near-white ink + bright blue action
        assertEquals(Color(0xFF24272D), ext.snackbarContainer)
        assertEquals(Color(0xFFECEEF2), ext.snackbarContent)
        assertEquals(Color(0xFF8CB8FF), ext.snackbarAction)
        assertContrast("Dark snackbarContent / snackbarContainer", ext.snackbarContent, ext.snackbarContainer, 4.5f)
        assertContrast("Dark snackbarAction / snackbarContainer", ext.snackbarAction, ext.snackbarContainer, 4.5f)

        // Surface luminance progression
        assertTrue(scheme.surfaceContainerLowest.luminance() < scheme.surface.luminance())
        assertTrue(scheme.surface.luminance() < scheme.surfaceContainerLow.luminance())
        assertTrue(scheme.surfaceContainerLow.luminance() < scheme.surfaceContainer.luminance())
        assertTrue(scheme.surfaceContainer.luminance() < scheme.surfaceContainerHigh.luminance())
        assertTrue(scheme.surfaceContainerHigh.luminance() < scheme.surfaceContainerHighest.luminance())

        // WCAG AA Text & Button foreground contrast (>= 4.5:1)
        assertContrast("Dark onSurface / surface", scheme.onSurface, scheme.surface, 4.5f)
        assertContrast("Dark onSurface / surfaceContainerLow", scheme.onSurface, scheme.surfaceContainerLow, 4.5f)
        assertContrast("Dark onSurface / surfaceContainerHighest", scheme.onSurface, scheme.surfaceContainerHighest, 4.5f)
        assertContrast("Dark onSurfaceVariant / surface", scheme.onSurfaceVariant, scheme.surface, 4.5f)
        assertContrast("Dark onSurfaceVariant / surfaceContainerLow", scheme.onSurfaceVariant, scheme.surfaceContainerLow, 4.5f)
        assertContrast("Dark onSurfaceVariant / surfaceContainerHigh", scheme.onSurfaceVariant, scheme.surfaceContainerHigh, 4.5f)

        assertContrast("Dark onPrimary / primary", scheme.onPrimary, scheme.primary, 4.5f)
        assertContrast("Dark onPrimaryContainer / primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer, 4.5f)
        assertContrast("Dark onError / error", scheme.onError, scheme.error, 4.5f)
        assertContrast("Dark onErrorContainer / errorContainer", scheme.onErrorContainer, scheme.errorContainer, 4.5f)

        assertContrast("Dark emerald onAccent / accent", ext.emerald.onAccent, ext.emerald.accent, 4.5f)
        assertContrast("Dark emerald onContainer / container", ext.emerald.onContainer, ext.emerald.container, 4.5f)
        assertContrast("Dark amber onAccent / accent", ext.amber.onAccent, ext.amber.accent, 4.5f)
        assertContrast("Dark amber onContainer / container", ext.amber.onContainer, ext.amber.container, 4.5f)
        assertContrast("Dark slate onContainer / container", ext.slate.onContainer, ext.slate.container, 4.5f)

        assertContrast("Dark filterPickContent / filterPickContainer", ext.filterPickContent, ext.filterPickContainer, 4.5f)
        assertContrast("Dark filterRejectContent / filterRejectContainer", ext.filterRejectContent, ext.filterRejectContainer, 4.5f)
        assertContrast("Dark filterStarTint / filterStarContainer", ext.filterStarTint, ext.filterStarContainer, 4.5f)

        // Non-text outline & icon contrast (>= 3.0:1)
        assertContrast("Dark outline / surface", scheme.outline, scheme.surface, 3.0f)
        assertContrast("Dark primary / surface", scheme.primary, scheme.surface, 3.0f)
        assertContrast("Dark error / surface", scheme.error, scheme.surface, 3.0f)
        assertContrast("Dark emerald.accent / surface", ext.emerald.accent, scheme.surface, 3.0f)
        assertContrast("Dark amber.accent / surface", ext.amber.accent, scheme.surface, 3.0f)
        assertContrast("Dark filterStarTint / surfaceContainerHigh", ext.filterStarTint, scheme.surfaceContainerHigh, 3.0f)
    }

    @Test
    fun darkroomAndFocusTokens_remainConsistentAcrossLightAndDark() {
        val lightExt = buildCardPickExtendedColors(darkTheme = false)
        val darkExt = buildCardPickExtendedColors(darkTheme = true)

        // Darkroom capsule & bright camera blue accent stay identical regardless of system theme
        assertEquals(Color(0xF01B1C1E), lightExt.darkroomCapsuleBg)
        assertEquals(lightExt.darkroomCapsuleBg, darkExt.darkroomCapsuleBg)
        assertTrue(channelSpread(lightExt.darkroomCapsuleBg) < 0.02f)

        // Darkroom bottom action buttons (Select / Watermark / Import) stay fixed neutral graphite in Light & Dark
        assertEquals(Color(0xFF2C2D30), lightExt.darkroomActionButtonBg)
        assertEquals(Color(0xFFECEEF2), lightExt.darkroomActionButtonContent)
        assertEquals(lightExt.darkroomActionButtonBg, darkExt.darkroomActionButtonBg)
        assertEquals(lightExt.darkroomActionButtonContent, darkExt.darkroomActionButtonContent)
        assertTrue(channelSpread(lightExt.darkroomActionButtonBg) < 0.02f)
        assertNotEquals(Color(0xFF1B1C1E), lightExt.darkroomActionButtonBg)
        assertContrast(
            "Darkroom actionButtonContent / actionButtonBg",
            lightExt.darkroomActionButtonContent,
            lightExt.darkroomActionButtonBg,
            4.5f
        )

        assertEquals(CardPickColorSchemes.Dark.primary, lightExt.darkroomAccent)
        assertEquals(CardPickColorSchemes.Dark.onPrimary, lightExt.onDarkroomAccent)
        assertEquals(lightExt.darkroomAccent, darkExt.darkroomAccent)
        assertContrast(
            "Darkroom onDarkroomAccent / darkroomAccent",
            lightExt.onDarkroomAccent,
            lightExt.darkroomAccent,
            4.5f
        )

        // Distinct Light vs Dark filter semantics
        assertNotEquals(lightExt.filterPickContainer, darkExt.filterPickContainer)
        assertNotEquals(lightExt.filterRejectContainer, darkExt.filterRejectContainer)
        assertNotEquals(lightExt.filterStarTint, darkExt.filterStarTint)

        // Darkroom semantic legibility on charcoal capsule (#1B1C1E) & containers
        val opaqueCapsule = Color(0xFF1B1C1E)
        assertContrast("Darkroom pickContent / pickContainer", darkExt.darkroomPickContent, darkExt.darkroomPickContainer, 4.5f)
        assertContrast("Darkroom rejectContent / rejectContainer", darkExt.darkroomRejectContent, darkExt.darkroomRejectContainer, 4.5f)
        assertContrast("Darkroom starTint / charcoal capsule", darkExt.darkroomStarTint, opaqueCapsule, 7.0f)
        assertContrast("Darkroom accent / charcoal capsule", darkExt.darkroomAccent, opaqueCapsule, 7.0f)

        // Optical focus point colors locked neutral white / cyan-white
        assertTrue(abs(lightExt.focusPointNormal.red - lightExt.focusPointNormal.blue) < 0.02f)
        assertTrue(lightExt.focusPointFaceEye.blue >= lightExt.focusPointFaceEye.red)
        assertEquals(lightExt.focusPointNormal, darkExt.focusPointNormal)
        assertEquals(lightExt.focusPointFaceEye, darkExt.focusPointFaceEye)
    }
}
