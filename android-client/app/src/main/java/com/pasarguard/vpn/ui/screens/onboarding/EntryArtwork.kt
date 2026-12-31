package com.pasarguard.vpn.ui.screens.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal enum class EntryScene { CORE, ROUTE, QUOTA }

/**
 * Donino entry artwork: a layered panorama in night/cobalt tones with a cobalt→orange sun,
 * matching the Donino Plus brand language used across onboarding slides.
 */
@Composable
internal fun EntryArtwork(scene: EntryScene, modifier: Modifier = Modifier) {
    val colors = PasarGuardTheme.colors
    val dusk = colors.isDark
    val brand = if (dusk) Color(0xFF2B46FF) else Color(0xFF2B46FF)
    val glow = if (dusk) Color(0xFFFF5C2B) else Color(0xFF2B46FF)
    val ink = Color(0xFF0B1220)
    val snow = Color(0xFFF7F3EA)
    val sky = if (dusk) Color(0xFF0B1533) else Color(0xFFDCE3FF)
    val horizon = if (dusk) Color(0xFF0E1730) else Color(0xFFF6F3EC)
    Canvas(modifier.clip(RoundedCornerShape(28.dp))) {
        if (size.minDimension <= 0f) return@Canvas
        val w = size.width
        val h = size.height
        val unit = minOf(w / 360f, h / 238f)
        drawRect(Brush.verticalGradient(0f to sky, .61f to horizon, 1f to glow.copy(.15f)))

        val sun = when (scene) {
            EntryScene.CORE -> Offset(w * .70f, h * .37f)
            EntryScene.ROUTE -> Offset(w * .22f, h * .40f)
            EntryScene.QUOTA -> Offset(w * .5f, h * .38f)
        }
        val radius = unit * if (scene == EntryScene.QUOTA) 34f else 43f
        drawCircle(
            Brush.radialGradient(listOf(brand.copy(.85f), brand.copy(0f)), sun, radius * 2.6f),
            radius * 2.6f, sun
        )
        drawCircle(
            Brush.verticalGradient(listOf(Color(0xFFFFE6B9), glow.copy(.8f)), sun.y - radius, sun.y + radius),
            radius, sun
        )
        if (scene == EntryScene.QUOTA) {
            repeat(37) { i ->
                val angle = (i * 7.5f - 225f) * PI / 180.0
                val point = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                val major = i % 6 == 0
                drawLine(snow.copy(if (major) .96f else .58f), sun + point * (radius + 12 * unit),
                    sun + point * (radius + (if (major) 22 else 17) * unit), unit * 1.8f, StrokeCap.Round)
            }
        } else {
            repeat(2) { i ->
                drawCircle(snow.copy(.32f - i * .12f), radius + (10 + i * 15) * unit, sun, style = Stroke(unit))
            }
        }
        if (dusk) repeat(28) { i ->
            val p = Offset(((i * 43 + 11) % 97) * w / 97, ((i * 53 + 7) % 93) * h / 235)
            if ((p - sun).getDistance() > radius) drawCircle(snow.copy(.72f), (.55f + i % 3 * .28f) * unit, p)
        }

        scale(w / 360f, h / 238f, Offset.Zero) {
            val ice = lerp(Color(0xFF9CD7FD), colors.heroEnd, .22f)
            val ridgeA = lerp(ice, ink, .31f)
            val ridgeB = lerp(ice, ink, .55f)
            val ridgeC = lerp(ice, ink, .08f)
            val ridgeD = lerp(ice, ink, .68f)
            val ridgeE = lerp(ice, ink, .38f)
            val ridgeF = lerp(ice, ink, .76f)
            polygon(ridgeA, 0, 109, 26, 93, 49, 105, 78, 87, 130, 127, 188, 97,
                212, 109, 227, 87, 274, 113, 314, 81, 360, 110, 360, 238, 0, 238)
            polygon(ridgeB, 0, 126, 48, 116, 71, 137, 109, 89, 121, 94, 148, 56,
                172, 83, 184, 78, 248, 144, 299, 115, 313, 124, 360, 96, 360, 238, 0, 238)
            polygon(ridgeC, 71, 137, 109, 89, 121, 94, 148, 56, 141, 92, 130, 102,
                128, 121, 104, 153)
            polygon(snow, 98, 103, 109, 89, 121, 94, 148, 56, 172, 83, 184, 78,
                202, 97, 182, 86, 180, 94, 160, 82, 149, 63, 145, 85, 140, 77, 132, 94,
                123, 100, 107, 94)
            polygon(ridgeD, 148, 66, 162, 91, 174, 101, 194, 145, 161, 120, 139, 150, 152, 92)
            polygon(ridgeE, 0, 142, 52, 118, 100, 133, 119, 152, 165, 163, 187, 141,
                233, 112, 262, 141, 301, 106, 360, 139, 360, 238, 0, 238)
            polygon(ridgeF, 0, 149, 59, 161, 130, 192, 178, 179, 251, 148, 278, 151,
                322, 131, 360, 125, 360, 238, 0, 238)
            polygon(ink, 0, 151, 43, 167, 112, 210, 178, 223, 237, 189, 360, 162, 360, 238, 0, 238)
            repeat(34) { i ->
                val x = i * 11
                val y = if (x < 140) 152 + x / 2 else 224 - (x - 140) / 3
                val height = 8 + (i * 13) % 21
                polygon(ink, x, y - height, x + 7, y + 3, x + 3, y + 2, x + 10, y + 12,
                    x - 10, y + 12, x - 3, y + 2, x - 7, y + 3)
            }
        }
        if (scene == EntryScene.ROUTE) {
            val start = Offset(w * .12f, h * .74f)
            val end = Offset(w * .83f, h * .44f)
            drawPath(Path().apply {
                moveTo(start.x, start.y)
                cubicTo(w * .34f, -h * .13f, w * .63f, h * .86f, end.x, end.y)
            }, snow, style = Stroke(2.2f * unit, cap = StrokeCap.Round))
            for (p in listOf(start, end)) {
                drawCircle(brand.copy(.35f), 14f * unit, p)
                drawCircle(snow, 7f * unit, p)
                drawCircle(ink, 5f * unit, p)
                drawCircle(brand, 3f * unit, p)
            }
        } else {
            translate(w * .16f, h * .26f) {
                repeat(3) { i ->
                    val p = Offset((13 * i) * unit, (if (i == 1) -11 else i * 3) * unit)
                    drawPath(Path().apply {
                        moveTo(p.x - 6 * unit, p.y - 3 * unit)
                        quadraticTo(p.x - 2 * unit, p.y - 3 * unit, p.x, p.y)
                        quadraticTo(p.x + unit, p.y - 4 * unit, p.x + 5 * unit, p.y - 5 * unit)
                    }, ink, style = Stroke(1.7f * unit, cap = StrokeCap.Round))
                }
            }
        }
    }
}

private fun DrawScope.polygon(color: Color, vararg points: Int) {
    drawPath(Path().apply {
        moveTo(points[0].toFloat(), points[1].toFloat())
        for (i in 2 until points.size step 2) lineTo(points[i].toFloat(), points[i + 1].toFloat())
        close()
    }, color)
}
