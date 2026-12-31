package com.pasarguard.vpn.ui.screens.billing

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.ui.components.MotionCheck
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import kotlin.math.*

@Composable
internal fun passTilt(): Modifier {
    if (rememberReduceMotion()) return Modifier
    var target by remember { mutableStateOf(Offset.Zero) }
    val x by animateFloatAsState(target.x, label = "tiltX")
    val y by animateFloatAsState(target.y, label = "tiltY")
    return Modifier.graphicsLayer {
        rotationY = x
        rotationX = y
        cameraDistance = 16f * density
    }.pointerInput(Unit) {
        awaitEachGesture {
            val p = awaitFirstDown(requireUnconsumed = false).position
            target = Offset((p.x / size.width - .5f) * 16, (.5f - p.y / size.height) * 14)
            try { waitForUpOrCancellation() } finally { target = Offset.Zero }
        }
    }
}

/**
 * Donino billing plan landscape art: cobalt→orange sky with an orange sun. Days > 90 gets a
 * cobalt-violet sky, > 30 an orange sky, else teal-blue.
 */
@Composable
internal fun PlanLandscape(id: String, days: Int) {
    val seed = (id.hashCode() and 255) / 255f
    val sky = when {
        days > 90 -> Color(0xFF6C84FF)   // cobalt light
        days > 30 -> BrandConfig.orange   // orange
        else -> Color(0xFF3DDC97)         // jade teal
    }
    Canvas(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(16.dp))) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1533), sky)))
        val sun = Offset(w * (.18f + seed * .64f), h * .43f)
        repeat(3) { drawCircle(Color.White.copy(.08f), h * (.22f + it * .10f), sun) }
        drawCircle(BrandConfig.orangeSoft, h * .15f, sun)
        repeat(26) {
            drawCircle(Color.White.copy(.6f), .7.dp.toPx(), Offset(w * ((it * .618f + seed) % 1), h * ((it * 17) % 39) / 100))
        }
        repeat(4) { layer ->
            val ridge = Path().apply {
                moveTo(0f, h)
                for (i in 0..72) {
                    val t = i / 72f
                    val phase = seed * 10 + layer * 4f
                    val y = .49f + .126f * layer + .116f * sin(t * 15 + phase) +
                        .057f * sin(t * 33 - phase) + .022f * cos(i * 2f + phase)
                    lineTo(t * w, y * h)
                }
                lineTo(w, h)
                close()
            }
            drawPath(ridge, lerp(sky, Color(0xFF050812), .38f + layer * .2f))
        }
    }
}

@Composable
internal fun SuccessSeal(tint: Color) {
    val quiet = rememberReduceMotion()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(quiet) {
        if (!quiet) progress.animateTo(1f, tween(820))
    }
    Box(Modifier.size(82.dp)) {
        MotionCheck(true, tint, Modifier.fillMaxSize(), showOutline = false)
        if (!quiet) Canvas(Modifier.matchParentSize()) {
            val f = progress.value
            repeat(12) {
                val angle = it * PI.toFloat() / 6
                val ray = Offset(cos(angle), sin(angle)) * size.width
                drawLine(if (it % 2 == 0) tint else BrandConfig.orange,
                    center + ray * (.29f + f * .42f), center + ray * (.39f + f * .35f),
                    2.dp.toPx(), StrokeCap.Round, alpha = sin(f * PI.toFloat()).coerceIn(0f, 1f))
            }
        }
    }
}
