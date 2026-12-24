package com.cardpick.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Fixed dual-theme color system and semantic/darkroom tokens for CardPick.
 *
 * Design principles:
 * - Completely replaces Android Dynamic Color (Monet) with two fixed palettes:
 *   Ceramic Cool White (Light) and Standard Deep Charcoal (Dark).
 * - 80% neutral surface hierarchy + restrained four-color behavioral semantics
 *   (Camera Blue primary, Emerald, Amber, Vermilion) and Slate neutral badges.
 * - Floating cards in Light mode use surfaceContainerLowest (#FFFFFF) with a 1dp
 *   outlineVariant (#DFE3EB) stroke to prevent merging into the #FCFCFC canvas.
 * - Darkroom canvases (#000000) and capsules (#F01B1C1E) remain strictly neutral
 *   charcoal regardless of Light/Dark mode, with bright dark-mode camera blue and
 *   high-legibility amber/emerald/vermilion overlays.
 */
internal object CardPickColorSchemes {

    val Light: ColorScheme = lightColorScheme(
        primary = Color(0xFF2864D4),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE0ECF4),
        onPrimaryContainer = Color(0xFF10346E),
        inversePrimary = Color(0xFF8CB8FF),

        secondary = Color(0xFF3E5266),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE8ECF0),
        onSecondaryContainer = Color(0xFF2E3F50),

        tertiary = Color(0xFF1E7E45),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFE1F4E8),
        onTertiaryContainer = Color(0xFF0E4D28),

        error = Color(0xFFC93326),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFCE6E4),
        onErrorContainer = Color(0xFF7C1B14),

        background = Color(0xFFFCFCFC),
        onBackground = Color(0xFF181B20),
        surface = Color(0xFFFCFCFC),
        onSurface = Color(0xFF181B20),
        surfaceVariant = Color(0xFFE1E4EB),
        onSurfaceVariant = Color(0xFF555C66),
        surfaceTint = Color(0xFF2864D4),

        inverseSurface = Color(0xFF24272D),
        inverseOnSurface = Color(0xFFECEEF2),

        outline = Color(0xFF7E858F),
        outlineVariant = Color(0xFFDFE3EB),
        scrim = Color(0xFF000000),

        surfaceBright = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFEAEBF0),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF4F4F8),
        surfaceContainer = Color(0xFFEAEBF0),
        surfaceContainerHigh = Color(0xFFE1E4EB),
        surfaceContainerHighest = Color(0xFFD6DBE4)
    )

    val Dark: ColorScheme = darkColorScheme(
        primary = Color(0xFF8CB8FF),
        onPrimary = Color(0xFF082452),
        primaryContainer = Color(0xFF1D3557),
        onPrimaryContainer = Color(0xFFD4E5FF),
        inversePrimary = Color(0xFF2864D4),

        secondary = Color(0xFFC2CEDB),
        onSecondary = Color(0xFF1D2630),
        secondaryContainer = Color(0xFF272D35),
        onSecondaryContainer = Color(0xFFC2CEDB),

        tertiary = Color(0xFF6FD698),
        onTertiary = Color(0xFF072B16),
        tertiaryContainer = Color(0xFF163B27),
        onTertiaryContainer = Color(0xFFC5F3D7),

        error = Color(0xFFFF8A7D),
        onError = Color(0xFF540B06),
        errorContainer = Color(0xFF4C1C18),
        onErrorContainer = Color(0xFFFFDAD6),

        background = Color(0xFF121316),
        onBackground = Color(0xFFECEEF2),
        surface = Color(0xFF121316),
        onSurface = Color(0xFFECEEF2),
        surfaceVariant = Color(0xFF24272D),
        onSurfaceVariant = Color(0xFFA4AAB4),
        surfaceTint = Color(0xFF8CB8FF),

        inverseSurface = Color(0xFFECEEF2),
        inverseOnSurface = Color(0xFF181B20),

        outline = Color(0xFF6E747F),
        outlineVariant = Color(0xFF2E323B),
        scrim = Color(0xFF000000),

        surfaceBright = Color(0xFF2E323A),
        surfaceDim = Color(0xFF0C0D10),
        surfaceContainerLowest = Color(0xFF0C0D10),
        surfaceContainerLow = Color(0xFF17191D),
        surfaceContainer = Color(0xFF1B1D21),
        surfaceContainerHigh = Color(0xFF24272D),
        surfaceContainerHighest = Color(0xFF2E323A)
    )
}

@Immutable
internal data class SemanticColorRole(
    val accent: Color,
    val onAccent: Color,
    val container: Color,
    val onContainer: Color
)

@Immutable
internal data class NeutralBadgeRole(
    val container: Color,
    val onContainer: Color
)

@Immutable
internal data class CardPickExtendedColors(
    val isDark: Boolean,

    // Extended semantic color roles (Emerald, Amber, Slate)
    val emerald: SemanticColorRole,
    val amber: SemanticColorRole,
    val slate: NeutralBadgeRole,

    // Floating card elevation helper: #FFFFFF + 1dp #DFE3EB border in Light; #17191D in Dark
    val floatingCardSurface: Color,
    val floatingCardBorder: BorderStroke?,

    // Floating capsule snackbar tokens (Ceramic White in Light; Elevated Charcoal in Dark)
    val snackbarContainer: Color,
    val snackbarContent: Color,
    val snackbarAction: Color,
    val snackbarBorder: Color,

    // Unified neutral darkroom surfaces & chrome
    val darkroomCapsuleBg: Color,
    val darkroomCapsuleBorder: Color,
    val darkroomActionButtonBg: Color,
    val darkroomActionButtonContent: Color,
    val darkroomIdleChipBg: Color,
    val darkroomTextPrimary: Color,
    val darkroomTextSecondary: Color,
    val darkroomIconNeutral: Color,
    val darkroomHdReadyFill: Color,
    val darkroomHdReadyInk: Color,

    // Fixed dark-mode bright camera blue for darkroom active highlights
    val darkroomAccent: Color,
    val onDarkroomAccent: Color,
    val darkroomAccentContainer: Color,

    // Optical viewfinder focus-point colors (locked neutral white / cyan-white)
    val focusPointNormal: Color,
    val focusPointFaceEye: Color,

    // Adaptive semantic colors for main-surface filter pills (aligned with Emerald/Vermilion/Amber)
    val filterPickContainer: Color,
    val filterPickContent: Color,
    val filterRejectContainer: Color,
    val filterRejectContent: Color,
    val filterStarContainer: Color,
    val filterStarTint: Color,

    // Darkroom semantic colors (viewer, compare, photo badges)
    val darkroomPickContainer: Color,
    val darkroomPickContent: Color,
    val darkroomPickBadgeBg: Color,
    val darkroomPickChipBg: Color,
    val darkroomPickChipFg: Color,

    val darkroomRejectContainer: Color,
    val darkroomRejectContent: Color,
    val darkroomRejectBadgeBg: Color,
    val darkroomRejectChipBg: Color,
    val darkroomRejectChipFg: Color,
    val darkroomDeleteBg: Color,
    val darkroomDeleteDisabledBg: Color,
    val darkroomDeleteDisabledFg: Color,

    val darkroomStarContainer: Color,
    val darkroomStarTint: Color,
    val darkroomUnlockAmberBg: Color,
    val darkroomUnlockAmberFg: Color
)

internal fun buildCardPickExtendedColors(darkTheme: Boolean): CardPickExtendedColors {
    val emerald = if (darkTheme) {
        SemanticColorRole(
            accent = Color(0xFF6FD698),
            onAccent = Color(0xFF072B16),
            container = Color(0xFF163B27),
            onContainer = Color(0xFFC5F3D7)
        )
    } else {
        SemanticColorRole(
            accent = Color(0xFF1E7E45),
            onAccent = Color(0xFFFFFFFF),
            container = Color(0xFFE1F4E8),
            onContainer = Color(0xFF0E4D28)
        )
    }

    val amber = if (darkTheme) {
        SemanticColorRole(
            accent = Color(0xFFF0C35A),
            onAccent = Color(0xFF352300),
            container = Color(0xFF3D2E10),
            onContainer = Color(0xFFFDE8B4)
        )
    } else {
        SemanticColorRole(
            accent = Color(0xFF8F5E00),
            onAccent = Color(0xFFFFFFFF),
            container = Color(0xFFFDF2D6),
            onContainer = Color(0xFF5C3B00)
        )
    }

    val slate = if (darkTheme) {
        NeutralBadgeRole(
            container = Color(0xFF272D35),
            onContainer = Color(0xFFC2CEDB)
        )
    } else {
        NeutralBadgeRole(
            container = Color(0xFFE8ECF0),
            onContainer = Color(0xFF2E3F50)
        )
    }

    val scheme = if (darkTheme) CardPickColorSchemes.Dark else CardPickColorSchemes.Light
    val darkAccent = CardPickColorSchemes.Dark.primary
    val onDarkAccent = CardPickColorSchemes.Dark.onPrimary

    return CardPickExtendedColors(
        isDark = darkTheme,
        emerald = emerald,
        amber = amber,
        slate = slate,

        floatingCardSurface = if (darkTheme) {
            scheme.surfaceContainerLow
        } else {
            scheme.surfaceContainerLowest
        },
        floatingCardBorder = if (darkTheme) {
            null
        } else {
            BorderStroke(1.dp, scheme.outlineVariant)
        },

        snackbarContainer = if (darkTheme) {
            scheme.surfaceContainerHigh
        } else {
            scheme.surfaceContainerLowest
        },
        snackbarContent = scheme.onSurface,
        snackbarAction = scheme.primary,
        snackbarBorder = if (darkTheme) {
            Color(0x33FFFFFF)
        } else {
            scheme.outlineVariant
        },

        darkroomCapsuleBg = Color(0xF01B1C1E),
        darkroomCapsuleBorder = Color(0x24FFFFFF),
        darkroomActionButtonBg = Color(0xFF2C2D30),
        darkroomActionButtonContent = Color(0xFFECEEF2),
        darkroomIdleChipBg = Color(0x14FFFFFF),
        darkroomTextPrimary = Color(0xFFF0F1F3),
        darkroomTextSecondary = Color(0xFF96989C),
        darkroomIconNeutral = Color(0xFFDBDCDF),
        darkroomHdReadyFill = Color(0xFFF2F3F5),
        darkroomHdReadyInk = Color(0xFF161719),

        darkroomAccent = darkAccent,
        onDarkroomAccent = onDarkAccent,
        darkroomAccentContainer = darkAccent.copy(alpha = 0.20f),

        focusPointNormal = Color(0xFFF7F8FA),
        focusPointFaceEye = Color(0xFFD6EEF8),

        // Main-surface filter pills aligned with four-color semantic tokens
        filterPickContainer = emerald.container,
        filterPickContent = emerald.onContainer,
        filterRejectContainer = scheme.errorContainer,
        filterRejectContent = scheme.onErrorContainer,
        filterStarContainer = amber.container,
        filterStarTint = amber.accent,

        // Darkroom & photo-overlay semantics (aligned with Dark Emerald / Vermilion / Amber)
        darkroomPickContainer = Color(0xFF163B27),
        darkroomPickContent = Color(0xFF6FD698),
        darkroomPickBadgeBg = Color(0xCC1E6E3E),
        darkroomPickChipBg = Color(0x2E6FD698),
        darkroomPickChipFg = Color(0xFF6FD698),

        darkroomRejectContainer = Color(0xFF4C1C18),
        darkroomRejectContent = Color(0xFFFF8A7D),
        darkroomRejectBadgeBg = Color(0xCC9C261F),
        darkroomRejectChipBg = Color(0x2EFF8A7D),
        darkroomRejectChipFg = Color(0xFFFF8A7D),
        darkroomDeleteBg = Color(0xFF4C1C18),
        darkroomDeleteDisabledBg = Color(0xFF2B2020),
        darkroomDeleteDisabledFg = Color(0xFF8C6B68),

        darkroomStarContainer = Color(0xFF3D2E10),
        darkroomStarTint = Color(0xFFF0C35A),
        darkroomUnlockAmberBg = Color(0x2EF0C35A),
        darkroomUnlockAmberFg = Color(0xFFF0C35A)
    )
}

internal val LocalCardPickColors = staticCompositionLocalOf {
    buildCardPickExtendedColors(darkTheme = false)
}
