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
import com.pasarguard.vpn.BrandConfig

internal enum class PassArt { STORE, SUBSCRIPTION, WALLET, BANK, OFFER }

/**
 * Donino billing artwork cards retinted to cobalt/orange night palette. Each pass keeps its
 * own hue family but stays inside the Donino visual language.
 */
@Composable
internal fun AuroraPass(
    modifier: Modifier = Modifier,
    art: PassArt = PassArt.STORE,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(if (art == PassArt.OFFER) 18.dp else 24.dp)
    val base = when (art) {
        PassArt.STORE -> BrandConfig.cobalt
        PassArt.WALLET -> Color(0xFF0E7A56)
        PassArt.SUBSCRIPTION -> BrandConfig.cobaltDeep
        PassArt.BANK -> Color(0xFF17224A)
        PassArt.OFFER -> BrandConfig.orange
    }
    val dark = Color(0xFF050812)
    val foil = BrandConfig.orangeSoft
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(
            modifier.fillMaxWidth().clip(shape)
                .background(Brush.linearGradient(listOf(base, dark)))
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val rtl = layoutDirection == LayoutDirection.Rtl
                    val eye = Offset(w * if (rtl) .12f else .88f, h * .22f)
                    val r = minOf(w, h) * .46f
                    val stroke = Stroke(1.dp.toPx())
                    val curves = Path().apply {
                        repeat(17) { i ->
                            val y = h - i * 5.dp.toPx()
                            moveTo(0f, y)
                            cubicTo(w * .28f, y - h * .51f, w * .67f, y + h * .54f, w, y - h * .23f)
                        }
                    }
                    onDrawBehind {
                        when (art) {
                            PassArt.STORE -> {
                                drawCircle(foil.copy(.22f), r * .64f, eye)
                                drawPath(curves, Color.White.copy(.12f), style = stroke)
                            }
                            PassArt.WALLET -> repeat(12) {
                                drawCircle(Color(0xFF3DDC97).copy(.2f), r * (.24f + .065f * it),
                                    eye + Offset(0f, it * 3.dp.toPx()), style = stroke)
                            }
                            PassArt.SUBSCRIPTION -> repeat(36) {
                                rotate(it * 10f, eye) {
                                    drawLine(Color.White.copy(.18f), eye + Offset(r * .56f, 0f),
                                        eye + Offset(r * if (it % 3 == 0) .92f else .78f, 0f), 2.dp.toPx())
                                }
                            }
                            PassArt.BANK -> repeat(7) { i ->
                                rotate(32f, eye) {
                                    drawRect(Color.White.copy(.07f), eye + Offset(i * 14.dp.toPx() - r, -h),
                                        Size(7.dp.toPx(), h * 3))
                                }
                            }
                            PassArt.OFFER -> repeat(10) { i ->
                                drawCircle(foil.copy(.16f), r * (.2f + .1f * i), eye, style = stroke)
                            }
                        }
                    }
                }
                .border(1.dp, Color.White.copy(.13f), shape)
                .padding(18.dp),
            content = content
        )
    }
}
