package com.pasarguard.vpn.ui.screens.onboarding

import android.graphics.PathMeasure
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import com.pasarguard.vpn.R
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class EntryScene { CORE, ROUTE, QUOTA }

/** Original artwork on a 320 × 246 canvas. The orbit passes both behind and in front of the glass. */
@Composable
internal fun EntryArtwork(scene: EntryScene, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val isDark = PasarGuardTheme.colors.isDark
    val ice = if (isDark) Color(0xFF80FFE2) else Color(0xFF00877D)
    val iris = if (isDark) Color(0xFFBAA9FF) else Color(0xFF6047B4)
    val ink = Color(0xFF091D3B)
    val accent = scheme.primary
    val animate = scene == EntryScene.CORE && !rememberReduceMotion()
    val entrance = remember { Animatable(if (animate) 0f else 1f) }
    val mark = if (scene == EntryScene.CORE) painterResource(R.drawable.donino_mark) else null
    val particles = remember(animate) { if (animate) markParticles() else emptyList() }
    LaunchedEffect(animate) {
        if (animate) entrance.animateTo(1f, tween(960, easing = LinearEasing))
        else entrance.snapTo(1f)
    }
    Canvas(modifier) {
        val phase = if (animate) entrance.value else 1f
        val angle = -19f - 43f * (1f - phase) * (1f - phase)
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
                rotate(angle, zero) {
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
                    EntryScene.CORE -> crystalMark(requireNotNull(mark), particles, phase, ice, iris)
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
                rotate(angle, zero) {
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

private data class MarkParticle(val origin: Offset, val target: Offset, val lag: Float)

// Sample the two dominant silhouettes of donino_mark.xml once, in its 108 × 108 viewport.
private fun markParticles(): List<MarkParticle> {
    val contour = android.graphics.Path().apply {
        moveTo(18f, 21f)
        lineTo(53f, 21f)
        cubicTo(83f, 21f, 95f, 43f, 87f, 63f)
        cubicTo(81f, 80f, 60f, 87f, 25f, 94f)
        lineTo(36f, 56f)
        close()
        moveTo(20f, 29f)
        lineTo(49f, 55f)
        lineTo(29f, 78f)
        lineTo(35f, 56f)
        close()
    }
    val measure = PathMeasure(contour, false)
    val point = FloatArray(2)
    return buildList {
        for (count in listOf(68, 28)) {
            repeat(count) { i ->
                measure.getPosTan(measure.length * i / count, point, null)
                val theta = size * 2.39996323
                add(MarkParticle(
                    Offset(147f * cos(theta).toFloat(), 108f * sin(theta).toFloat()),
                    Offset(point[0] - 54f, point[1] - 54f) * 1.24f,
                    (i % 7) * .026f
                ))
            }
            measure.nextContour()
        }
    }
}

private fun DrawScope.crystalMark(
    painter: Painter,
    particles: List<MarkParticle>,
    phase: Float,
    ice: Color,
    iris: Color
) {
    val core = ((phase - .52f) / .48f).coerceIn(0f, 1f)
    val lock = 1f - (1f - core) * (1f - core)
    val radius = 52f + 25f * lock
    val rim = Brush.sweepGradient(listOf(ice, Color.White, iris, ice.copy(.2f), Color.White, iris, ice), Offset.Zero)
    rotate(40f + 52f * (1f - lock), Offset.Zero) {
        drawOval(rim, Offset(-110f, -39f), Size(220f, 78f), alpha = .6f, style = Stroke(1.6f))
    }
    drawCircle(
        Brush.radialGradient(
            0f to Color(0xFF223063), .64f to Color(0xFF08152F),
            .89f to Color(0xFF1F3963), .98f to iris, 1f to ice,
            center = Offset.Zero, radius = radius
        ), radius, Offset.Zero, alpha = .6f + .4f * lock
    )
    drawCircle(rim, radius, Offset.Zero, style = Stroke(1.7f))
    drawArc(Color.White.copy(.65f), 197f, 74f, false, Offset(-radius + 6f, -radius + 6f),
        Size(radius * 2 - 12f, radius * 2 - 12f), style = Stroke(2.2f, cap = StrokeCap.Round))
    if (core < 1f) particles.forEachIndexed { index, p ->
        val progress = ((phase - p.lag) / .43f).coerceIn(0f, 1f)
        val remaining = (1f - progress) * (1f - progress)
        val travel = p.origin - p.target
        val pos = p.target + travel * remaining + Offset(-travel.y, travel.x) * (remaining * (1f - remaining) * .55f)
        val color = if (index % 3 == 0) iris else Color(0xFF92FFEC)
        drawLine(color.copy(.4f * (1f - core)), pos, pos + travel * (.08f * remaining), 1.4f)
        drawCircle(color.copy(1f - core), 1.3f + progress * .65f, pos)
    }
    if (core > 0f) {
        translate(-66.96f, -66.96f) {
            with(painter) { draw(Size(133.92f, 133.92f), alpha = lock) }
        }
        drawCircle(rim, radius + 24f * core, Offset.Zero, alpha = 1f - core, style = Stroke(1.6f))
    }
}
