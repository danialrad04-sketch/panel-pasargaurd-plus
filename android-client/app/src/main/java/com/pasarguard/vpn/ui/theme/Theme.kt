package com.pasarguard.vpn.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.R
import com.pasarguard.vpn.domain.model.AppLanguage
import com.pasarguard.vpn.domain.model.CalendarSystem
import com.pasarguard.vpn.domain.model.ThemeMode
import com.pasarguard.vpn.domain.model.ThemePalette

/**
 * Consistent 8dp spatial scale used across every screen and component.
 */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val xxl = 48.dp
}

/**
 * Donino Plus extended tokens. The visual language is "night & ivory, cobalt & orange":
 * a deep night canvas with crisp hairline cards in dark mode, and a warm ivory canvas with
 * paper-white cards in light mode. Cobalt carries primary actions, orange carries energy.
 */
@Immutable
data class PasarGuardExtendedColors(
    val isDark: Boolean,
    val backgroundCanvas: Color,
    val glassSurface: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroFillEnd: Color,
    val statusConnected: Color,
    val statusWarning: Color,
    val statusDanger: Color,
    val accentViolet: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val surfaceRaised: Color = glassSurface,
    val surfaceSunken: Color = backgroundCanvas,
    val line: Color = glassBorderTop,
    val orange: Color = accentViolet,
    val orangeSoft: Color = accentViolet.copy(alpha = .14f),
    val cobaltSoft: Color = heroEnd.copy(alpha = .12f),
    val onHero: Color = Color(0xFFF7F3EA),
    val neonGlow: Color = statusConnected
) {
    val glassBorder: Color get() = glassBorderTop
}

private val DarkExtendedColors = PasarGuardExtendedColors(
    isDark = true,
    backgroundCanvas = BrandConfig.night,
    glassSurface = BrandConfig.darkSurfaceElevated,
    glassBorderTop = Color.White.copy(.10f),
    glassBorderBottom = Color.White.copy(.03f),
    heroStart = Color(0xFF0B1533),
    heroEnd = Color(0xFF2B46FF),
    heroFillEnd = Color(0xFF5B76FF),
    statusConnected = Color(0xFF4ADE9F),
    statusWarning = Color(0xFFFFB454),
    statusDanger = Color(0xFFFF7A7A),
    accentViolet = Color(0xFFFF7A4D),
    textPrimary = Color(0xFFF7F3EA),
    textSecondary = Color(0xFFA9B2C7),
    textMuted = Color(0xFF7480A0),
    surfaceRaised = Color(0xFF162248),
    surfaceSunken = Color(0xFF04070F),
    line = Color(0xFF263353),
    orange = Color(0xFFFF7A4D),
    orangeSoft = Color(0xFF3A1D12),
    cobaltSoft = Color(0xFF1A2A66),
    onHero = Color(0xFFF7F3EA),
    neonGlow = Color(0xFF4ADE9F)
)

private val LightExtendedColors = PasarGuardExtendedColors(
    isDark = false,
    backgroundCanvas = BrandConfig.ivory,
    glassSurface = BrandConfig.paper,
    glassBorderTop = Color(0xFF0B1220).copy(.10f),
    glassBorderBottom = Color(0xFF0B1220).copy(.03f),
    heroStart = Color(0xFF0B1533),
    heroEnd = Color(0xFF2B46FF),
    heroFillEnd = Color(0xFF5B76FF),
    statusConnected = Color(0xFF0E7A56),
    statusWarning = Color(0xFF985A08),
    statusDanger = Color(0xFFB3261E),
    accentViolet = Color(0xFFC4431A),
    textPrimary = Color(0xFF0B1220),
    textSecondary = Color(0xFF4E586B),
    textMuted = Color(0xFF7C8698),
    surfaceRaised = Color(0xFFE7EBFF),
    surfaceSunken = Color(0xFFEFEAE0),
    line = Color(0xFFE4DFD2),
    orange = Color(0xFFC4431A),
    orangeSoft = Color(0xFFFFE7DD),
    cobaltSoft = Color(0xFFE8EBFF),
    onHero = Color(0xFFF7F3EA),
    neonGlow = Color(0xFF0E7A56)
)

val LocalPasarGuardColors = staticCompositionLocalOf { DarkExtendedColors }
val LocalPersianDigits = staticCompositionLocalOf { true }
val LocalCalendarSystem = staticCompositionLocalOf { CalendarSystem.JALALI }

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF7A90FF),
    onPrimary = Color(0xFF060A14),
    primaryContainer = Color(0xFF1A2A66),
    onPrimaryContainer = Color(0xFFDCE3FF),
    secondary = Color(0xFFFF7A4D),
    onSecondary = Color(0xFF1B0B05),
    secondaryContainer = Color(0xFF3A1D12),
    onSecondaryContainer = Color(0xFFFFD9CC),
    tertiary = Color(0xFF4ADE9F),
    onTertiary = Color(0xFF04241A),
    background = BrandConfig.night,
    onBackground = Color(0xFFF5F1E8),
    surface = BrandConfig.darkSurfaceElevated,
    onSurface = Color(0xFFF5F1E8),
    surfaceVariant = Color(0xFF18234A),
    onSurfaceVariant = Color(0xFFA9B2C7),
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF3A0606),
    errorContainer = Color(0xFF3B1214),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF3E4B72),
    outlineVariant = Color(0xFF263353),
    surfaceContainerLowest = Color(0xFF080D1B),
    surfaceContainerLow = Color(0xFF0C1428),
    surfaceContainer = Color(0xFF0F1932),
    surfaceContainerHigh = Color(0xFF131F3D),
    surfaceContainerHighest = Color(0xFF18264A),
    surfaceTint = Color.Transparent
)

private val LightColorScheme = lightColorScheme(
    primary = BrandConfig.cobalt,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E8FF),
    onPrimaryContainer = Color(0xFF14218A),
    secondary = Color(0xFFC4431A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE7DD),
    onSecondaryContainer = Color(0xFF5A1B05),
    tertiary = Color(0xFF0E7A56),
    onTertiary = Color.White,
    background = BrandConfig.ivory,
    onBackground = BrandConfig.ink,
    surface = BrandConfig.paper,
    onSurface = BrandConfig.ink,
    surfaceVariant = BrandConfig.ivory2,
    onSurfaceVariant = Color(0xFF4E586B),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFDE8E5),
    onErrorContainer = Color(0xFF5A0F0A),
    outline = Color(0xFF9AA1B0),
    outlineVariant = BrandConfig.line,
    surfaceContainerLowest = Color(0xFFFFFEFB),
    surfaceContainerLow = Color(0xFFFBF9F3),
    surfaceContainer = Color(0xFFF7F4EC),
    surfaceContainerHigh = Color(0xFFF2EEE4),
    surfaceContainerHighest = Color(0xFFECE7DA),
    surfaceTint = Color.Transparent
)

/** Estedad carries display headlines; Vazirmatn keeps long Persian body copy effortless to read. */
private fun displayFontFamily(language: AppLanguage): FontFamily =
    if (language == AppLanguage.PERSIAN) {
        FontFamily(
            Font(R.font.estedad_medium, FontWeight.Medium),
            Font(R.font.estedad_semibold, FontWeight.SemiBold),
            Font(R.font.estedad_bold, FontWeight.Bold),
            Font(R.font.estedad_extrabold, FontWeight.ExtraBold),
            Font(R.font.estedad_black, FontWeight.Black)
        )
    } else {
        FontFamily(
            Font(R.font.estedad_medium, FontWeight.Normal),
            Font(R.font.estedad_medium, FontWeight.Medium),
            Font(R.font.estedad_semibold, FontWeight.SemiBold),
            Font(R.font.estedad_bold, FontWeight.Bold),
            Font(R.font.estedad_extrabold, FontWeight.ExtraBold)
        )
    }

private fun bodyFontFamily(language: AppLanguage): FontFamily =
    if (language == AppLanguage.PERSIAN) {
        FontFamily(
            Font(R.font.vazirmatn_regular, FontWeight.Normal),
            Font(R.font.vazirmatn_medium, FontWeight.Medium),
            Font(R.font.vazirmatn_semibold, FontWeight.SemiBold),
            Font(R.font.vazirmatn_bold, FontWeight.Bold)
        )
    } else {
        FontFamily(Font(R.font.inter_regular, FontWeight.Normal))
    }

private fun buildTypography(display: FontFamily, body: FontFamily): Typography {
    fun display(size: Int, line: Int, weight: FontWeight) = TextStyle(
        fontFamily = display, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
        letterSpacing = 0.sp
    )
    fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
        fontFamily = body, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
        letterSpacing = 0.sp
    )
    return Typography(
        displayLarge = display(46, 58, FontWeight.ExtraBold),
        displayMedium = display(38, 48, FontWeight.ExtraBold),
        displaySmall = display(30, 40, FontWeight.Bold),
        headlineLarge = display(27, 38, FontWeight.Bold),
        headlineMedium = display(23, 34, FontWeight.Bold),
        headlineSmall = display(20, 30, FontWeight.Bold),
        titleLarge = display(19, 29, FontWeight.Bold),
        titleMedium = text(16, 25, FontWeight.SemiBold),
        titleSmall = text(14, 22, FontWeight.SemiBold),
        bodyLarge = text(16, 27),
        bodyMedium = text(14, 23),
        bodySmall = text(12, 20),
        labelLarge = text(14, 22, FontWeight.SemiBold),
        labelMedium = text(12, 19, FontWeight.Medium),
        labelSmall = text(11, 17, FontWeight.Medium)
    )
}

@Composable
fun PasarGuardVpnTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    themePalette: ThemePalette = ThemePalette.OBSIDIAN,
    language: AppLanguage = AppLanguage.PERSIAN,
    dynamicColorEnabled: Boolean = false,
    persianDigitsEnabled: Boolean = true,
    calendarSystem: CalendarSystem = CalendarSystem.JALALI,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    val context = LocalContext.current
    val displayFamily = remember(language) { displayFontFamily(language) }
    val bodyFamily = remember(language) { bodyFontFamily(language) }
    val typography = remember(displayFamily, bodyFamily) { buildTypography(displayFamily, bodyFamily) }

    val useDynamic = dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val palette = themePalette.tokens(useDark)
    val baseScheme = if (useDark) DarkColorScheme else LightColorScheme
    val colorScheme = if (useDynamic) {
        (if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).copy(
            surfaceTint = Color.Transparent,
            onBackground = baseScheme.onBackground,
            onSurface = baseScheme.onSurface,
            onSurfaceVariant = baseScheme.onSurfaceVariant,
            outline = baseScheme.outline,
            outlineVariant = baseScheme.outlineVariant,
            error = baseScheme.error,
            onError = baseScheme.onError,
            errorContainer = baseScheme.errorContainer,
            onErrorContainer = baseScheme.onErrorContainer
        )
    } else {
        baseScheme.copy(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.container,
            onPrimaryContainer = palette.onContainer,
            secondary = palette.companion,
            onSecondary = palette.onCompanion,
            secondaryContainer = if (useDark) lerp(palette.companion, palette.canvas, .76f)
                else lerp(palette.companion, Color.White, .88f),
            onSecondaryContainer = if (useDark) palette.onContainer
                else lerp(palette.companion, Color.Black, .5f),
            background = palette.canvas,
            onBackground = if (useDark) Color(0xFFF5F1E8) else Color(0xFF0B1220),
            surface = palette.surface,
            onSurface = if (useDark) Color(0xFFF5F1E8) else Color(0xFF0B1220),
            onSurfaceVariant = if (useDark) Color(0xFFA9B2C7) else Color(0xFF4E586B),
            surfaceVariant = palette.container,
            surfaceContainerLowest = if (useDark) lerp(palette.canvas, Color.Black, .2f)
                else palette.surface,
            surfaceContainerLow = if (useDark) lerp(palette.canvas, palette.surface, .6f)
                else lerp(palette.canvas, palette.surface, .72f),
            surfaceContainer = if (useDark) lerp(palette.canvas, palette.surface, .88f)
                else palette.surface,
            surfaceContainerHigh = if (useDark) lerp(palette.surface, palette.container, .5f)
                else lerp(palette.surface, palette.container, .35f),
            surfaceContainerHighest = if (useDark) palette.container
                else lerp(palette.surface, palette.container, .62f),
            outline = if (useDark) Color(0xFF3E4B72) else Color(0xFF9AA1B0),
            outlineVariant = if (useDark) Color(0xFF263353) else Color(0xFFE4DFD2),
            surfaceTint = Color.Transparent
        )
    }

    val baseExtended = if (useDark) DarkExtendedColors else LightExtendedColors
    val heroStart = if (useDynamic) lerp(colorScheme.background, colorScheme.primary, .35f) else palette.gradientStart
    val heroEnd = if (useDynamic) colorScheme.primary else palette.gradientEnd
    val extendedColors = baseExtended.copy(
        backgroundCanvas = colorScheme.background,
        glassSurface = colorScheme.surface,
        glassBorderTop = if (useDark) Color.White.copy(.10f) else Color(0xFF0B1220).copy(.10f),
        glassBorderBottom = if (useDark) Color.White.copy(.03f) else Color(0xFF0B1220).copy(.03f),
        heroStart = heroStart,
        heroEnd = heroEnd,
        heroFillEnd = if (useDynamic) colorScheme.secondary else palette.gradientEnd,
        accentViolet = colorScheme.secondary,
        textPrimary = colorScheme.onSurface,
        textSecondary = colorScheme.onSurfaceVariant,
        textMuted = if (useDark) baseExtended.textMuted else baseExtended.textMuted,
        surfaceRaised = palette.container,
        surfaceSunken = if (useDark) lerp(palette.canvas, Color.Black, .28f)
            else lerp(palette.canvas, palette.container, .35f),
        line = colorScheme.outlineVariant,
        orange = colorScheme.secondary,
        orangeSoft = colorScheme.secondaryContainer,
        cobaltSoft = colorScheme.primaryContainer,
        onHero = Color(0xFFF7F3EA),
        neonGlow = colorScheme.tertiary
    )

    val layoutDirection = if (language == AppLanguage.PERSIAN) LayoutDirection.Rtl else LayoutDirection.Ltr
    val effectivePersianDigits = language == AppLanguage.PERSIAN && persianDigitsEnabled

    CompositionLocalProvider(
        LocalReduceMotion provides observeReducedMotion(),
        LocalContentColor provides colorScheme.onBackground,
        LocalPasarGuardColors provides extendedColors,
        LocalLayoutDirection provides layoutDirection,
        LocalPersianDigits provides effectivePersianDigits,
        LocalCalendarSystem provides calendarSystem
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(10.dp),
                small = RoundedCornerShape(14.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(26.dp),
                extraLarge = RoundedCornerShape(32.dp)
            ),
            content = content
        )
    }
}

object PasarGuardTheme {
    val colors: PasarGuardExtendedColors
        @Composable get() = LocalPasarGuardColors.current
}
