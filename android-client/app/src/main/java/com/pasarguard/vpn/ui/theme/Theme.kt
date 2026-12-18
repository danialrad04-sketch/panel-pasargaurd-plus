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
    val textMuted: Color
) {
    val glassBorder: Color get() = glassBorderTop
}

private val DarkExtendedColors = PasarGuardExtendedColors(
    isDark = true,
    backgroundCanvas = BrandConfig.darkBackground,
    glassSurface = BrandConfig.darkGlassSurface,
    glassBorderTop = BrandConfig.darkGlassBorderTop,
    glassBorderBottom = BrandConfig.darkGlassBorderBottom,
    heroStart = BrandConfig.accentPrimary,
    heroEnd = BrandConfig.accentSecondary,
    heroFillEnd = BrandConfig.accentSky,
    statusConnected = Color(0xFF59F2BB),
    statusWarning = Color(0xFFFFCC77),
    statusDanger = Color(0xFFFF8FA4),
    accentViolet = BrandConfig.accentViolet,
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B)
)

private val LightExtendedColors = PasarGuardExtendedColors(
    isDark = false,
    backgroundCanvas = BrandConfig.lightBackground,
    glassSurface = BrandConfig.lightGlassSurface,
    glassBorderTop = BrandConfig.lightGlassBorderTop,
    glassBorderBottom = BrandConfig.lightGlassBorderBottom,
    heroStart = BrandConfig.accentPrimary,
    heroEnd = BrandConfig.accentSky,
    heroFillEnd = BrandConfig.accentSky,
    statusConnected = Color(0xFF00755B),
    statusWarning = Color(0xFF945200),
    statusDanger = Color(0xFFB6244B),
    accentViolet = Color(0xFF7C3AED),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B)
)

val LocalPasarGuardColors = staticCompositionLocalOf { DarkExtendedColors }
val LocalPersianDigits = staticCompositionLocalOf { true }
val LocalCalendarSystem = staticCompositionLocalOf { CalendarSystem.JALALI }

private val DarkColorScheme = darkColorScheme(
    primary = BrandConfig.accentSecondary,
    onPrimary = Color(0xFF02131A),
    primaryContainer = Color(0xFF13294B),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = BrandConfig.accentPrimary,
    onSecondary = Color.White,
    tertiary = BrandConfig.statusConnected,
    background = BrandConfig.darkBackground,
    onBackground = Color(0xFFF8FAFC),
    surface = BrandConfig.darkSurfaceElevated,
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF161C2D),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = BrandConfig.statusDanger,
    outline = Color(0x33FFFFFF)
)

private val LightColorScheme = lightColorScheme(
    primary = BrandConfig.accentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = BrandConfig.accentSky,
    onSecondary = Color.White,
    tertiary = Color(0xFF00755B),
    background = BrandConfig.lightBackground,
    onBackground = Color(0xFF0F172A),
    surface = BrandConfig.lightSurfaceElevated,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    error = Color(0xFFB6244B),
    outline = Color(0x240F172A)
)

private fun resolveBrandFontFamily(language: AppLanguage): FontFamily =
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

private fun buildTypography(fontFamily: FontFamily): Typography {
    fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) = TextStyle(
        fontFamily = fontFamily, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
        letterSpacing = 0.sp
    )
    return Typography(
        displayLarge = style(48, 60, FontWeight.Bold),
        displayMedium = style(40, 50, FontWeight.Bold),
        displaySmall = style(30, 40, FontWeight.Bold),
        headlineLarge = style(28, 38, FontWeight.Bold),
        headlineMedium = style(24, 34, FontWeight.Bold),
        headlineSmall = style(21, 31, FontWeight.Bold),
        titleLarge = style(20, 30, FontWeight.Bold),
        titleMedium = style(16, 25, FontWeight.SemiBold),
        titleSmall = style(14, 22, FontWeight.SemiBold),
        bodyLarge = style(16, 25),
        bodyMedium = style(14, 22),
        bodySmall = style(12, 19),
        labelLarge = style(14, 22, FontWeight.SemiBold),
        labelMedium = style(12, 19, FontWeight.Medium),
        labelSmall = style(11, 17, FontWeight.Medium)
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
    val fontFamily = remember(language) { resolveBrandFontFamily(language) }
    val typography = remember(fontFamily) { buildTypography(fontFamily) }

    val useDynamic = dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val palette = themePalette.tokens(useDark)
    val colorScheme = when {
        useDynamic && useDark -> dynamicDarkColorScheme(context)
        useDynamic && !useDark -> dynamicLightColorScheme(context)
        else -> (if (useDark) DarkColorScheme else LightColorScheme).copy(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.container,
            onPrimaryContainer = palette.onContainer,
            secondary = palette.companion,
            onSecondary = palette.onAccent,
            tertiary = palette.companion,
            onTertiary = palette.onAccent,
            onBackground = if (useDark) Color(0xFFF4F7FF) else Color(0xFF122039),
            onSurface = if (useDark) Color(0xFFF4F7FF) else Color(0xFF122039),
            onSurfaceVariant = if (useDark) Color(0xFFB7C6DF) else Color(0xFF445472),
            outline = if (useDark) Color(0xFF8D9EBA) else Color(0xFF617089),
            outlineVariant = if (useDark) Color(0xFF334461) else Color(0xFFDCE3EB),
            background = if (useDark) palette.canvas else Color.White,
            surface = if (useDark) palette.surface else Color.White,
            surfaceVariant = palette.container,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.container,
            surfaceContainerHighest = palette.container,
            surfaceContainerLow = palette.surface,
            surfaceContainerLowest = if (useDark) palette.canvas else Color.White,
            secondaryContainer = palette.container,
            onSecondaryContainer = palette.onContainer,
            error = if (useDark) DarkExtendedColors.statusDanger else LightExtendedColors.statusDanger,
            surfaceTint = Color.Transparent
        )
    }

    val baseExtended = if (useDark) DarkExtendedColors else LightExtendedColors
    val extendedColors = baseExtended.copy(
        backgroundCanvas = colorScheme.background,
        glassSurface = colorScheme.surface.copy(alpha = if (useDark) .72f else .88f),
        glassBorderTop = if (useDark) Color.White.copy(.25f) else Color.White,
        glassBorderBottom = colorScheme.onSurface.copy(alpha = if (useDark) .07f else .12f),
        heroStart = if (useDynamic) colorScheme.primaryContainer else palette.gradientStart,
        heroEnd = colorScheme.primary,
        heroFillEnd = if (useDynamic) colorScheme.secondaryContainer else palette.gradientEnd,
        accentViolet = colorScheme.secondary,
        textPrimary = colorScheme.onSurface,
        textSecondary = colorScheme.onSurfaceVariant,
        textMuted = colorScheme.onSurfaceVariant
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
                extraSmall = RoundedCornerShape(8.dp),
                small = RoundedCornerShape(12.dp),
                medium = RoundedCornerShape(18.dp),
                large = RoundedCornerShape(22.dp),
                extraLarge = RoundedCornerShape(28.dp)
            ),
            content = content
        )
    }
}

object PasarGuardTheme {
    val colors: PasarGuardExtendedColors
        @Composable get() = LocalPasarGuardColors.current
}
