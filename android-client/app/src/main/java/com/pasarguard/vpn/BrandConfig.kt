package com.pasarguard.vpn

import androidx.compose.ui.graphics.Color

/**
 * Single source of truth for white-label branding, panel endpoints, support links,
 * and visual accent tokens. Update this file (or gradle.properties / local.properties)
 * to rebrand the entire Android application.
 *
 * Visual identity: Donino Plus — night & ivory, cobalt & orange.
 */
object BrandConfig {
    // Panel & Deep Link Endpoints (populated from BuildConfig; zero hardcoded secrets)
    val defaultBaseUrl: String = BuildConfig.DEFAULT_BASE_URL.trimEnd('/')
    val appName: String = BuildConfig.BRAND_NAME
    val supportTelegramUrl: String = BuildConfig.SUPPORT_TELEGRAM_URL
    val supportWhatsappUrl: String = BuildConfig.SUPPORT_WHATSAPP_URL
    val paymentCallbackScheme: String = BuildConfig.PAYMENT_CALLBACK_SCHEME
    val paymentCallbackUri: String = "$paymentCallbackScheme://payment/callback"

    // Default startup preferences
    const val defaultLanguageCode: String = "fa" // Persian RTL default ("fa" or "en")

    // Donino Plus brand tokens (shared with the billing site)
    val night = Color(0xFF060A14)
    val night2 = Color(0xFF0B1224)
    val night3 = Color(0xFF111B36)
    val ink = Color(0xFF0B1220)
    val ivory = Color(0xFFF6F3EC)
    val ivory2 = Color(0xFFEFEAE0)
    val paper = Color(0xFFFFFEFB)
    val line = Color(0xFFE4DFD2)
    val cobalt = Color(0xFF2B46FF)
    val cobaltDeep = Color(0xFF1C33DD)
    val cobaltSoft = Color(0xFFE8EBFF)
    val orange = Color(0xFFFF5C2B)
    val orangeStrong = Color(0xFFE2471A)
    val orangeSoft = Color(0xFFFFE7DD)

    // Dark surfaces (night)
    val darkBackground = night
    val darkSurfaceElevated = Color(0xFF0E1730)
    val darkGlassSurface = Color(0xF2111B36)
    val darkGlassBorderTop = Color(0x24FFFFFF)
    val darkGlassBorderBottom = Color(0x0AFFFFFF)

    // Light surfaces (ivory + paper)
    val lightBackground = ivory
    val lightSurfaceElevated = paper
    val lightGlassSurface = Color(0xFFFFFEFB)
    val lightGlassBorderTop = Color(0x140B1220)
    val lightGlassBorderBottom = Color(0x080B1220)

    // Brand accents: cobalt primary, orange companion
    val accentPrimary = cobalt
    val accentSecondary = orange
    val accentSky = cobaltDeep

    // Semantic Telemetry & Status Colors
    val statusConnected = Color(0xFF18A874)
    val statusWarning = Color(0xFFF59E0B)
    val statusDanger = Color(0xFFE5484D)
    val accentViolet = orange

    // Background Sync & Alert Thresholds
    const val autoRefreshIntervalHours: Long = 6L
    const val expiryWarningDaysThreshold: Int = 3
    const val lowTrafficWarningPercentThreshold: Int = 15
    const val clashApiPort: Int = 9090
}
