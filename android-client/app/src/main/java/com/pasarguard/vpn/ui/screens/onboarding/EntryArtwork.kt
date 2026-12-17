package com.pasarguard.vpn.ui.screens.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class EntryScene { SHIELD, ROUTE, QUOTA }

/** Original artwork on a 320 × 246 canvas. The orbit passes both behind and in front of the glass. */
@Composable
internal fun EntryArtwork(scene: EntryScene, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val isDark = PasarGuardTheme.colors.isDark
    val ice = if (isDark) Color(0xFF80FFE2) else Color(0xFF00877D)
    val iris = if (isDark) Color(0xFFBAA9FF) else Color(0xFF6047B4)
    val ink = Color(0xFF091D3B)
    val accent = scheme.primary
    Canvas(modifier) {
        val factor = minOf(size.width / 320f, size.height / 246f)
        if (factor <= 0f) return@Canvas
        translate(center.x, center.y) {
            scale(factor, factor, Offset.Zero) {
                val zero = Offset.Zero
                val glow = Brush.radialGradient(
                    listOf(ice.copy(.27f), accent.copy(.15f), iris.copy(.06f), Color.Transparent),
                    zero, 123f
                )
                drawCircle(glow, 123f, zero)
                for (i in 0..1) {
                    drawCircle(accent.copy(.14f), 91f + i * 18f, zero, style = Stroke(.9f))
                }
                repeat(48) { i ->
                    val a = i * PI / 24
                    val p = Offset(cos(a).toFloat(), sin(a).toFloat())
                    drawLine(iris.copy(.45f), p * 100f, p * if (i % 6 == 0) 105f else 101.5f, 1.2f)
                }
                val orbit = Brush.linearGradient(listOf(ice, iris, ice), Offset(-146f, 0f), Offset(146f, 0f))
                rotate(-19f, zero) {
                    drawOval(orbit, Offset(-146f, -39f), Size(292f, 78f), alpha = .58f, style = Stroke(1.4f))
                    beacon(Offset(-146f, 0f), ice)
                    beacon(Offset(112f, -25f), iris)
                }
                val frost = Brush.linearGradient(
                    listOf(Color(0xFF99F9EE), Color(0xFF247C97), ink, Color(0xFF7054A2)),
                    Offset(-61f, -75f), Offset(56f, 70f)
                )
                val rim = Brush.linearGradient(listOf(Color.White, ice, iris), Offset(-50f, -75f), Offset(55f, 76f))
                when (scene) {
                    EntryScene.SHIELD -> {
                        val shield = Path().apply {
                            moveTo(0f, -76f)
                            lineTo(62f, -51f)
                            lineTo(62f, -6f)
                            cubicTo(62f, 35f, 33f, 61f, 0f, 78f)
                            cubicTo(-33f, 61f, -62f, 35f, -62f, -6f)
                            lineTo(-62f, -51f)
                            close()
                        }
                        drawPath(shield, frost)
                        drawPath(shield, rim, style = Stroke(3f, join = StrokeJoin.Round))
                        scale(.85f, .85f, zero) {
                            drawPath(shield, Color.White.copy(.34f), style = Stroke(1.3f))
                        }
                        drawPath(Path().apply {
                            moveTo(-26f, -3f)
                            lineTo(-8f, 15f)
                            lineTo(28f, -23f)
                        }, Color.White, style = Stroke(9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    EntryScene.ROUTE -> {
                        drawCircle(frost, 70f, zero)
                        drawCircle(rim, 70f, zero, style = Stroke(2.5f))
                        rotate(20f, zero) {
                            for (i in 1..2) {
                                val w = 23f * i
                                drawOval(Color.White.copy(.34f), Offset(-w, -70f), Size(2 * w, 140f), style = Stroke(1f))
                                drawOval(Color.White.copy(.34f), Offset(-70f, -w), Size(140f, 2 * w), style = Stroke(1f))
                            }
                        }
                        val start = Offset(-46f, 10f)
                        val end = Offset(47f, -26f)
                        drawPath(Path().apply {
                            moveTo(start.x, start.y)
                            cubicTo(-34f, -39f, -1f, 17f, end.x, end.y)
                        }, Color.White, style = Stroke(3.2f, cap = StrokeCap.Round))
                        beacon(start, iris)
                        beacon(end, ice)
                    }
                    EntryScene.QUOTA -> {
                        drawRoundRect(frost, Offset(-71f, -57f), Size(142f, 114f), CornerRadius(25f))
                        drawRoundRect(rim, Offset(-71f, -57f), Size(142f, 114f), CornerRadius(25f), style = Stroke(2f))
                        listOf(22f, 37f, 54f, 71f).forEachIndexed { index, h ->
                            drawRoundRect(Color.White.copy(.55f + index * .15f), Offset(-45f + index * 25f, 31f - h),
                                Size(15f, h), CornerRadius(8f))
                        }
                    }
                }
                rotate(-19f, zero) {
                    drawArc(orbit, 0f, 180f, false, Offset(-146f, -39f), Size(292f, 78f), style = Stroke(2f))
                    beacon(Offset(88f, 31f), ice)
                }
                for (p in listOf(Offset(-112f, -64f), Offset(128f, 58f), Offset(52f, -89f))) {
                    drawLine(ice, p - Offset(0f, 5f), p + Offset(0f, 5f), 1.8f)
                    drawLine(ice, p - Offset(4f, 0f), p + Offset(4f, 0f), 1.8f)
                }
            }
        }
    }
}

private fun DrawScope.beacon(point: Offset, color: Color) {
    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), point, 16f), 16f, point)
    drawCircle(color, 5f, point)
    drawCircle(Color.White, 2.8f, point)
}
