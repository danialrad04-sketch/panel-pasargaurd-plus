package com.pasarguard.vpn.ui.theme

import androidx.compose.ui.graphics.Color
import com.pasarguard.vpn.domain.model.ThemePalette

internal data class PaletteTokens(
    val accent: Color,
    val onAccent: Color,
    val canvas: Color,
    val surface: Color,
    val container: Color,
    val onContainer: Color,
    val gradientStart: Color,
    val gradientEnd: Color,
    val companion: Color,
    val onCompanion: Color = Color.White
)

/**
 * Every palette lives inside the Donino Plus "night & ivory, cobalt & orange" system:
 * OBSIDIAN is the flagship cobalt + orange signature, the others are tuned siblings
 * (midnight, pure black, aurora blue, plum, ocean, jade, copper dusk) so switching
 * palettes never leaves the brand's visual language.
 */
internal fun ThemePalette.tokens(dark: Boolean): PaletteTokens {
    val shades = when (this) {
        ThemePalette.OBSIDIAN -> PaletteShades(
            canvasDark = 0xFF060A14, surfaceDark = 0xFF0E1730, containerDark = 0xFF18244C,
            canvasLight = 0xFFF6F3EC, surfaceLight = 0xFFFFFEFB, containerLight = 0xFFE7EBFF,
            accentDark = 0xFF7A90FF, accentLight = 0xFF2B46FF,
            gradientStart = 0xFF0B1533, gradientEnd = 0xFF2B46FF,
            companionDark = 0xFFFF7A4D, companionLight = 0xFFC4431A
        )
        ThemePalette.MIDNIGHT -> PaletteShades(
            canvasDark = 0xFF050817, surfaceDark = 0xFF0B1230, containerDark = 0xFF162151,
            canvasLight = 0xFFF1F3FB, surfaceLight = 0xFFFFFEFB, containerLight = 0xFFDFE4FF,
            accentDark = 0xFF7C92FF, accentLight = 0xFF2438D8,
            gradientStart = 0xFF070D26, gradientEnd = 0xFF2238B8,
            companionDark = 0xFFFF8A5C, companionLight = 0xFFB8421A
        )
        ThemePalette.AMOLED -> PaletteShades(
            canvasDark = 0xFF000000, surfaceDark = 0xFF07090F, containerDark = 0xFF10182E,
            canvasLight = 0xFFF3F0E8, surfaceLight = 0xFFFFFFFF, containerLight = 0xFFE4E8FF,
            accentDark = 0xFF7A90FF, accentLight = 0xFF2B46FF,
            gradientStart = 0xFF05070F, gradientEnd = 0xFF1C33DD,
            companionDark = 0xFFFF7A4D, companionLight = 0xFFC4431A
        )
        ThemePalette.AURORA -> PaletteShades(
            canvasDark = 0xFF090D1F, surfaceDark = 0xFF111834, containerDark = 0xFF1D2752,
            canvasLight = 0xFFF2F3F8, surfaceLight = 0xFFFFFEFB, containerLight = 0xFFE1E6FF,
            accentDark = 0xFF8AA4FF, accentLight = 0xFF2B46FF,
            gradientStart = 0xFF101A4A, gradientEnd = 0xFF3A4FE0,
            companionDark = 0xFFFF9E6B, companionLight = 0xFFC24A1C
        )
        ThemePalette.PLUM -> PaletteShades(
            canvasDark = 0xFF100C1A, surfaceDark = 0xFF1A1429, containerDark = 0xFF2C2248,
            canvasLight = 0xFFFCF5FA, surfaceLight = 0xFFFFFEFB, containerLight = 0xFFF1E2F4,
            accentDark = 0xFFC7A6FF, accentLight = 0xFF6D3FD1,
            gradientStart = 0xFF2B1D57, gradientEnd = 0xFF5A3BD6,
            companionDark = 0xFFFFB07A, companionLight = 0xFFB84A1E
        )
        ThemePalette.OCEAN -> PaletteShades(
            canvasDark = 0xFF061021, surfaceDark = 0xFF0C1B33, containerDark = 0xFF14294A,
            canvasLight = 0xFFF0F5FA, surfaceLight = 0xFFFFFEFB, containerLight = 0xFFDCEAFB,
            accentDark = 0xFF6FB8FF, accentLight = 0xFF1D4ED8,
            gradientStart = 0xFF0A1E3D, gradientEnd = 0xFF1D4ED8,
            companionDark = 0xFFFFB27A, companionLight = 0xFFB8501E
        )
        ThemePalette.JADE -> PaletteShades(
            canvasDark = 0xFF06140F, surfaceDark = 0xFF0B211B, containerDark = 0xFF12352C,
            canvasLight = 0xFFF1F7F2, surfaceLight = 0xFFFFFEFB, containerLight = 0xFFD9EFE4,
            accentDark = 0xFF6FE7B0, accentLight = 0xFF0E7A56,
            gradientStart = 0xFF0A2A22, gradientEnd = 0xFF0F7A5A,
            companionDark = 0xFFFFB86B, companionLight = 0xFFB0560C
        )
        ThemePalette.DUSK -> PaletteShades(
            canvasDark = 0xFF170F10, surfaceDark = 0xFF241819, containerDark = 0xFF3B2522,
            canvasLight = 0xFFFBF5EE, surfaceLight = 0xFFFFFEFB, containerLight = 0xFFF6E4D8,
            accentDark = 0xFFFFAD7A, accentLight = 0xFFC4431A,
            gradientStart = 0xFF3A1E1A, gradientEnd = 0xFFC4431A,
            companionDark = 0xFF8FA6FF, companionLight = 0xFF2B46FF
        )
    }
    return PaletteTokens(
        accent = Color(if (dark) shades.accentDark else shades.accentLight),
        onAccent = if (dark) Color(shades.canvasDark) else Color.White,
        canvas = Color(if (dark) shades.canvasDark else shades.canvasLight),
        surface = Color(if (dark) shades.surfaceDark else shades.surfaceLight),
        container = Color(if (dark) shades.containerDark else shades.containerLight),
        onContainer = Color(if (dark) shades.canvasLight else shades.canvasDark),
        gradientStart = Color(shades.gradientStart),
        gradientEnd = Color(shades.gradientEnd),
        companion = Color(if (dark) shades.companionDark else shades.companionLight),
        onCompanion = if (dark) Color(shades.canvasDark) else Color.White
    )
}

private data class PaletteShades(
    val canvasDark: Long,
    val surfaceDark: Long,
    val containerDark: Long,
    val canvasLight: Long,
    val containerLight: Long,
    val surfaceLight: Long,
    val accentDark: Long,
    val accentLight: Long,
    val gradientStart: Long,
    val gradientEnd: Long,
    val companionDark: Long = accentDark,
    val companionLight: Long = accentLight
)
