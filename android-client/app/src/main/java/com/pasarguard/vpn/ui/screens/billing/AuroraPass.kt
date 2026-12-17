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
                    onDrawBehind {
                        drawRect(blue)
                        drawRect(green)
                        drawPath(contours, Color.White.copy(.075f), style = line)
                    }
                }
                .border(1.dp, rim, shape)
                .padding(20.dp),
            content = content
        )
    }
}
