package com.pasarguard.vpn.ui.screens.account

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.ui.theme.MotionSpec
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

private val WheelColors = listOf(
    Color(0xFF2B46FF), // cobalt
    Color(0xFFFF5C2B), // orange
    Color(0xFF6C84FF), // cobalt light
    Color(0xFFFF8A5C)  // orange light
)

/**
 * Reward wheel for the account section. Retinted to Donino cobalt/orange, honoring Reduce Motion.
 */
@Composable
internal fun RewardDial(prize: Int, round: Int) {
    val reduce = rememberReduceMotion()
    val turn = remember { Animatable(0f) }
    val colors = WheelColors
    LaunchedEffect(round, prize, reduce) {
        if (prize !in listOf(10, 20, 30, 40)) return@LaunchedEffect
        val target = -90f * (prize / 10 - 1)
        if (!reduce) turn.animateTo(target + 1080f, tween(1500, easing = FastOutSlowInEasing))
        turn.snapTo(target)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(148.dp)) {
            rotate(turn.value) {
                colors.forEachIndexed { index, color ->
                    drawArc(color, -133f + index * 90f, 86f, true)
                    rotate(index * 90f) {
                        repeat(index + 1) { dot ->
                            drawCircle(Color(0xFF0B1224), 2.dp.toPx(),
                                Offset(center.x + (dot - index * .5f) * 7.dp.toPx(), 14.dp.toPx()))
                        }
                    }
                }
            }
            drawCircle(Color(0xFF0E1730), size.minDimension * .32f)
            drawCircle(Color.White, 5.dp.toPx(), Offset(center.x, 0f))
        }
        Text(
            text = if (prize > 0) "+$prize" else "✦",
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
        )
    }
}
