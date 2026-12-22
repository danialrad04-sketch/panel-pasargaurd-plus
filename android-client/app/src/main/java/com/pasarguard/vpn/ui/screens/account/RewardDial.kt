package com.pasarguard.vpn.ui.screens.account

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

@Composable
internal fun RewardDial(prize: Int, round: Int) {
    val reduce = rememberReduceMotion()
    val turn = remember { Animatable(0f) }
    val colors = remember { listOf(Color(0xFF62E7C8), Color(0xFFFFC973), Color(0xFFC5B2FF), Color(0xFF74CAFF)) }
    LaunchedEffect(round, prize, reduce) {
        if (prize !in listOf(10,20,30,40)) return@LaunchedEffect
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
                        repeat(index+1) { dot ->
                            drawCircle(Color(0xFF102536), 2.dp.toPx(),
                                Offset(center.x + (dot-index*.5f)*7.dp.toPx(), 14.dp.toPx()))
                        }
                    }
                }
            }
            drawCircle(Color(0xFF12213B), size.minDimension * .32f)
            drawCircle(Color.White, 5.dp.toPx(), Offset(center.x,0f))
        }
        Text(if (prize > 0) "+$prize" else "✦", color = Color.White, style = MaterialTheme.typography.headlineSmall)
    }
}
