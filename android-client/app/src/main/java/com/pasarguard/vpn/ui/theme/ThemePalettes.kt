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
    val companion: Color
)

internal fun ThemePalette.tokens(dark: Boolean): PaletteTokens {
    val shades = when (this) {
        ThemePalette.MIDNIGHT -> PaletteShades(
            canvasDark = 0xFF090B20, surfaceDark = 0xFF171B37, containerDark = 0xFF292F55,
            canvasLight = 0xFFF2F4FF, surfaceLight = 0xFFFFFFFF, containerLight = 0xFFDCE1FF,
            accentDark = 0xFFB2BFFF, accentLight = 0xFF4249A6,
            gradientStart = 0xFF222655, gradientEnd = 0xFF51448D,
            companionDark = 0xFF91EDFF, companionLight = 0xFF00677B
        )
        ThemePalette.AMOLED -> PaletteShades(
            canvasDark = 0xFF000000, surfaceDark = 0xFF090B0B, containerDark = 0xFF142420,
            canvasLight = 0xFFF6F8F7, surfaceLight = 0xFFFFFFFF, containerLight = 0xFFC9F4E3,
            accentDark = 0xFF76FFD0, accentLight = 0xFF00644C,
            gradientStart = 0xFF0C2828, gradientEnd = 0xFF125142,
            companionDark = 0xFFFFDB99, companionLight = 0xFF824A05
        )
        ThemePalette.OBSIDIAN -> PaletteShades(
            canvasDark = 0xFF101518, surfaceDark = 0xFF1B2329, containerDark = 0xFF283742,
            canvasLight = 0xFFF4F2ED, surfaceLight = 0xFFFFFFFF, containerLight = 0xFFDFEAF1,
            accentDark = 0xFFA2D9FF, accentLight = 0xFF135B83,
            gradientStart = 0xFF193653, gradientEnd = 0xFF285978,
            companionDark = 0xFFFFAC74, companionLight = 0xFF964318
        )
        ThemePalette.AURORA -> PaletteShades(
            canvasDark = 0xFF090E1B, surfaceDark = 0xFF152338, containerDark = 0xFF25344A,
            canvasLight = 0xFFF3F7F8, surfaceLight = 0xFFFFFFFF, containerLight = 0xFFEAE5FA,
            accentDark = 0xFF65EAD7, accentLight = 0xFF00695F,
            gradientStart = 0xFF3B285F, gradientEnd = 0xFF235958,
            companionDark = 0xFFC0AEFF, companionLight = 0xFF6049AB
        )
        ThemePalette.PLUM -> PaletteShades(
            canvasDark = 0xFF100C12, surfaceDark = 0xFF1B151E, containerDark = 0xFF322438,
            canvasLight = 0xFFFCF5FA, surfaceLight = 0xFFFFFFFF, containerLight = 0xFFF1E2F4,
            accentDark = 0xFFD3A6FF, accentLight = 0xFF753E92,
            gradientStart = 0xFF492759, gradientEnd = 0xFF6A3758,
            companionDark = 0xFFF1AFC8, companionLight = 0xFF843F5F
        )
        ThemePalette.OCEAN -> PaletteShades(
            canvasDark = 0xFF091321, surfaceDark = 0xFF142338, containerDark = 0xFF20394D,
            canvasLight = 0xFFF0F6FB, containerLight = 0xFFD7EAF4, surfaceLight = 0xFFFFFFFF,
            accentDark = 0xFF5FE2FF, accentLight = 0xFF006477,
            gradientStart = 0xFF234596, gradientEnd = 0xFF076B79, companionDark = 0xFFA8B5FF, companionLight = 0xFF4853AE
        )
        ThemePalette.JADE -> PaletteShades(
            canvasDark = 0xFF0D1916, surfaceDark = 0xFF162822, containerDark = 0xFF254238,
            canvasLight = 0xFFF0F7F2, containerLight = 0xFFD8EDDF, surfaceLight = 0xFFFFFFFF,
            accentDark = 0xFF70EAB3, accentLight = 0xFF246347,
            gradientStart = 0xFF21534C, gradientEnd = 0xFF296744, companionDark = 0xFF89D7FA, companionLight = 0xFF226584
        )
        ThemePalette.DUSK -> PaletteShades(
            canvasDark = 0xFF1B141B, surfaceDark = 0xFF2A1E29, containerDark = 0xFF483240,
            canvasLight = 0xFFFFF5EF, containerLight = 0xFFF5E2DA, surfaceLight = 0xFFFFFCF9,
            accentDark = 0xFFFFB688, accentLight = 0xFF8B492F,
            gradientStart = 0xFF633554, gradientEnd = 0xFF8D4930, companionDark = 0xFFFF9BB8, companionLight = 0xFF9A3359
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
        companion = Color(if (dark) shades.companionDark else shades.companionLight)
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
