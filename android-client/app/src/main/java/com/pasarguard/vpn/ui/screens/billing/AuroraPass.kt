package com.pasarguard.vpn.ui.screens.billing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** A dark, high-contrast pass for the balance, subscription and card. */
@Composable
internal fun AuroraPass(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(28.dp)
    val scheme = MaterialTheme.colorScheme
    val sky = scheme.primary
    val mint = scheme.secondary
    val rim = Brush.linearGradient(listOf(Color.White.copy(.46f), sky.copy(.19f), mint.copy(.42f)))
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(
            modifier.fillMaxWidth().clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xFF202653), Color(0xFF07172D))))
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val blue = Brush.radialGradient(
                        listOf(sky.copy(.25f), Color.Transparent), Offset(0f, 0f), w * .75f
                    )
                    val green = Brush.radialGradient(
                        listOf(mint.copy(.28f), Color.Transparent), Offset(w, h), w * .63f
                    )
                    val contours = Path().apply {
                        repeat(12) { index ->
                            val d = index * .026f
                            moveTo((.13f + d) * w, h * 1.15f)
                            cubicTo(w * .85f, h * (1.07f - d), w * (.7f + d), h * .11f, w * 1.12f, h * (-.1f + d))
                        }
                    }
                    val line = Stroke(.75.dp.toPx())
                    // The crystal seal sits behind the trailing edge, mirrored for Persian.
                    val eye = Offset(if (layoutDirection == LayoutDirection.Rtl) w * .09f else w * .91f, h * .37f)
                    val radius = minOf(w * .27f, h * .47f, 104.dp.toPx()).coerceAtLeast(1f)
                    val frost = Brush.radialGradient(
                        0f to Color.White.copy(.03f), .68f to mint.copy(.08f),
                        .95f to sky.copy(.19f), 1f to Color.White.copy(.17f),
                        center = eye, radius = radius * .62f
                    )
                    val foil = Brush.sweepGradient(
                        listOf(Color.White.copy(.035f), mint.copy(.4f), sky.copy(.06f),
                            Color.White.copy(.32f), Color.White.copy(.035f)), eye
                    )
                    val orbit = Size(radius * 2f, radius * .95f)
                    val orbitStart = eye - Offset(orbit.width * .5f, orbit.height * .5f)
                    val rimLine = Stroke(1.35.dp.toPx())
                    onDrawBehind {
                        drawRect(blue)
                        drawRect(green)
                        drawPath(contours, Color.White.copy(.055f), style = line)
                        drawCircle(frost, radius * .62f, eye)
                        drawCircle(foil, radius * .62f, eye, style = line)
                        repeat(3) { i ->
                            rotate(i * 60f - 18f, eye) {
                                drawOval(foil, orbitStart, orbit, style = rimLine)
                            }
                        }
                    }
                }
                .border(1.dp, rim, shape)
                .padding(20.dp),
            content = content
        )
    }
}
