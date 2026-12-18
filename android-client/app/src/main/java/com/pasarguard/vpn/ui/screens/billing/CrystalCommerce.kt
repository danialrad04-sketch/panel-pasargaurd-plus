package com.pasarguard.vpn.ui.screens.billing

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.ui.theme.MotionSpec
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

/** Observe touches without consuming the parent scroll or the purchase button's click. */
@Composable
internal fun Modifier.crystalPress(radius: Dp, tint: Color): Modifier {
    if (rememberReduceMotion()) return this
    var down by remember { mutableStateOf(false) }
    var point by remember { mutableStateOf(Offset.Zero) }
    val pressure = animateFloatAsState(if (down) 1f else 0f, tween(if (down) 105 else 235), label = "card tilt")
    return pointerInput(Unit) {
        awaitEachGesture {
            val touch = awaitFirstDown(requireUnconsumed = false).position
            point = Offset(touch.x / size.width.coerceAtLeast(1), touch.y / size.height.coerceAtLeast(1))
            down = true
            try {
                waitForUpOrCancellation()
            } finally {
                down = false
            }
        }
    }.graphicsLayer {
        val depth = pressure.value
        cameraDistance = 32 * density
        rotationX = (point.y - .5f) * 4f * depth
        rotationY = (.5f - point.x) * 5f * depth
        scaleX = 1f - .016f * depth
        scaleY = scaleX
        shape = RoundedCornerShape(radius)
        clip = true
    }.drawWithCache {
        val light = Brush.radialGradient(
            listOf(Color.White.copy(.2f), tint.copy(.1f), tint.copy(0f)),
            Offset(point.x * size.width, point.y * size.height), (size.minDimension * .65f).coerceAtLeast(1f)
        )
        onDrawWithContent {
            drawContent()
            if (pressure.value > 0f) drawRect(light, alpha = pressure.value)
        }
    }
}

/** A single optical pulse when a result arrives. Never interpolate a displayed price. */
@Composable
internal fun Modifier.crystalReveal(result: Any?, tint: Color): Modifier {
    if (rememberReduceMotion()) return this
    val pulse = remember(result) { Animatable(0f) }
    LaunchedEffect(pulse) { pulse.animateTo(1f, tween(MotionSpec.EMPHASIZED_MS)) }
    return graphicsLayer {
        val scale = .94f + .06f * pulse.value
        scaleX = scale
        scaleY = scale
    }.drawWithCache {
        val glow = Brush.radialGradient(listOf(tint.copy(.46f), tint.copy(0f)))
        onDrawBehind {
            if (pulse.value < 1f) drawRect(glow, alpha = 1f - pulse.value)
        }
    }
}

/** Width represents only the fraction within this comparison, never a service guarantee. */
@Composable
internal fun ComparisonTrack(ratio: Float, color: Color) {
    val reduce = rememberReduceMotion()
    val fill = remember { Animatable(if (reduce) ratio else 0f) }
    LaunchedEffect(ratio, reduce) {
        if (reduce) fill.snapTo(ratio) else fill.animateTo(ratio, MotionSpec.standardTween())
    }
    Canvas(Modifier.fillMaxWidth().height(5.dp)) {
        val radius = size.height / 2f
        val start = Offset(radius, radius)
        val end = Offset((size.width - radius).coerceAtLeast(radius), radius)
        drawLine(color.copy(.16f), start, end, size.height, StrokeCap.Round)
        if (fill.value > 0f) {
            val from = if (layoutDirection == LayoutDirection.Rtl) end else start
            val to = if (from == start) end else start
            drawLine(color, from, from + (to - from) * fill.value.coerceIn(0f, 1f), size.height, StrokeCap.Round)
        }
    }
}
