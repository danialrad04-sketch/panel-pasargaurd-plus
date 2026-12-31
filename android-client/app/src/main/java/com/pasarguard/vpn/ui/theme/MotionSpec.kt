package com.pasarguard.vpn.ui.theme

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext

/**
 * Centralized motion tokens honoring system Reduce Motion preferences.
 *
 * The motion language follows the Donino / bento-web choreography:
 *  - "soft"   cubic-bezier(0.25, 0.1, 0.25, 1) for state changes and hovers
 *  - "expo"   cubic-bezier(0.16, 1, 0.3, 1)   for entrances that settle calmly
 *  - "spring" damping ratio 0.55 from rest for tactile, playful confirmation
 *  - "gentle" near-critical damping for layout shifts that must not overshoot
 */
object MotionSpec {
    const val FAST_MS = 180
    const val STANDARD_MS = 320
    const val EMPHASIZED_MS = 520
    const val ENTER_MS = 640
    const val STAGGER_MS = 64

    /** Soft ease: quick take-off, smooth landing (state changes, color fades). */
    val softEasing: Easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)

    /** Expo-out ease: fast reveal that glides into place (entrances, cards, dialogs). */
    val expoEasing: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** Exit ease: accelerates away without lingering. */
    val exitEasing: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    /** Default legacy easing kept for existing call sites. */
    val standardEasing: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Crisp, no-bounce spring for press feedback and tab indicators. */
    fun <T> snappySpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )

    /** Bento spring from rest: damping 0.55, slightly firm stiffness. */
    fun <T> bouncySpring(): SpringSpec<T> = spring(
        dampingRatio = 0.55f,
        stiffness = 420f
    )

    /** Calm spring for cards, sheets and expanding panels (minimal overshoot). */
    fun <T> softSpring(): SpringSpec<T> = spring(
        dampingRatio = 0.82f,
        stiffness = 240f
    )

    /** Very gentle spring for large layout transitions. */
    fun <T> gentleSpring(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessLow
    )

    fun <T> standardTween(reducedMotion: Boolean = false): TweenSpec<T> =
        tween(durationMillis = if (reducedMotion) 1 else STANDARD_MS, easing = standardEasing)

    fun <T> emphasizedTween(reducedMotion: Boolean = false): TweenSpec<T> =
        tween(durationMillis = if (reducedMotion) 1 else EMPHASIZED_MS, easing = expoEasing)

    fun <T> fastTween(reducedMotion: Boolean = false): TweenSpec<T> =
        tween(durationMillis = if (reducedMotion) 1 else FAST_MS, easing = softEasing)

    /** Staggered entrance tween: expo-out with an incremental delay per item. */
    fun <T> enterTween(reducedMotion: Boolean = false, order: Int = 0): TweenSpec<T> =
        tween(
            durationMillis = if (reducedMotion) 1 else ENTER_MS,
            delayMillis = if (reducedMotion) 0 else order.coerceIn(0, 12) * STAGGER_MS,
            easing = expoEasing
        )

    fun isReduceMotionEnabled(context: Context): Boolean = runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale == 0f
    }.getOrDefault(false)
}

internal val LocalReduceMotion = compositionLocalOf { false }

@Composable
internal fun observeReducedMotion(): Boolean {
    val context = LocalContext.current
    return produceState(MotionSpec.isReduceMotionEnabled(context), context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                value = MotionSpec.isReduceMotionEnabled(context)
            }
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        awaitDispose { resolver.unregisterContentObserver(observer) }
    }.value
}

@Composable
fun rememberReduceMotion(): Boolean = LocalReduceMotion.current

val LocalGraphicsQuality = androidx.compose.runtime.staticCompositionLocalOf {
    com.pasarguard.vpn.domain.model.GraphicsQuality.AUTO
}
