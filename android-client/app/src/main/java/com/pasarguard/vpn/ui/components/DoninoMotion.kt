package com.pasarguard.vpn.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.ui.theme.MotionSpec
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

/**
 * Bento entrance: each item fades and rises into place with an expo-out tween and a
 * small stagger. Honours Reduce Motion by snapping straight to the final state.
 */
@Composable
fun Modifier.bentoEnter(order: Int = 0, key: Any? = null, rise: Dp = 22.dp): Modifier {
    val reduced = rememberReduceMotion()
    val progress = remember(key) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key, reduced) {
        if (reduced) {
            progress.snapTo(1f)
        } else {
            progress.snapTo(0f)
            progress.animateTo(1f, MotionSpec.enterTween(order = order))
        }
    }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * rise.toPx()
        val scale = 0.982f + 0.018f * p
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Dotted canvas pattern used behind heroes and cards (the "dot grid" of the Donino site),
 * fading gently toward the bottom edge.
 */
fun Modifier.dottedCanvas(
    color: Color,
    step: Dp = 20.dp,
    radius: Dp = 1.1.dp,
    maxAlpha: Float = .16f
): Modifier = drawWithCache {
    val s = step.toPx().coerceAtLeast(4f)
    val r = radius.toPx()
    val w = size.width
    val h = size.height
    val points = ArrayList<Pair<Offset, Float>>()
    var y = s * .5f
    var row = 0
    while (y < h) {
        var x = if (row % 2 == 0) s * .5f else s
        while (x < w) {
            val fade = (1f - y / h).coerceIn(0f, 1f)
            points.add(Offset(x, y) to (.3f + .7f * fade))
            x += s
        }
        y += s * .86f
        row++
    }
    onDrawBehind {
        points.forEach { (offset, strength) ->
            drawCircle(color, r, offset, alpha = maxAlpha * strength)
        }
    }
}

/** Soft, rounded tag/badge with an optional leading dot. */
@Composable
fun PillBadge(
    text: String,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    dot: Boolean = true
) {
    val bg = if (filled) color else color.copy(alpha = .12f)
    val ink = if (filled) Color.White else color
    Row(
        modifier.background(bg, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot) {
            Box(
                Modifier.size(6.dp).background(ink, RoundedCornerShape(50))
            )
            androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = ink, maxLines = 1)
    }
}

/** Circular progress ring with an animated sweep and optional centered content. */
@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    stroke: Dp = 7.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = color.copy(alpha = .15f),
    content: @Composable BoxScope.() -> Unit = {}
) {
    val reduced = rememberReduceMotion()
    val animated = animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = if (reduced) tween(0) else MotionSpec.emphasizedTween(),
        label = "ring progress"
    )
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val strokePx = stroke.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(trackColor, 0f, 360f, false, Offset(inset, inset), arcSize,
                style = Stroke(strokePx, cap = StrokeCap.Round))
            if (animated.value > 0f) {
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(color.copy(alpha = .55f), color, color.copy(alpha = .92f)),
                        center = center
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * animated.value,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(strokePx, cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}

/**
 * Odometer-style digits: each changed digit rolls vertically into place while unchanged
 * digits stay still. Forced LTR so mixed separators ("12:04") always read naturally.
 */
@Composable
fun RollingDigits(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    description: String? = null
) {
    val reduced = rememberReduceMotion()
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val cellWidth = remember(style, density) {
        val widest = listOf("0", "8", "4").maxOf { sample ->
            measurer.measure(sample, style).size.width
        }
        with(density) { widest.toDp() }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = (if (description != null) modifier.clearAndSetSemantics { contentDescription = description } else modifier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            text.forEach { ch ->
                val isDigit = ch in '0'..'9' || ch in '\u06F0'..'\u06F9'
                if (isDigit) {
                    Box(Modifier.width(cellWidth), contentAlignment = Alignment.Center) {
                        AnimatedContent(
                            targetState = ch,
                            transitionSpec = {
                                if (reduced) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                else (slideInVertically(MotionSpec.softSpring()) { it } + fadeIn(MotionSpec.fastTween())) togetherWith
                                    (slideOutVertically(MotionSpec.softSpring()) { -it } + fadeOut(MotionSpec.fastTween()))
                            },
                            label = "odometer digit"
                        ) { digit ->
                            Text(
                                digit.toString(),
                                style = style.copy(fontFeatureSettings = "tnum"),
                                color = color,
                                maxLines = 1
                            )
                        }
                    }
                } else {
                    Text(ch.toString(), style = style, color = color, maxLines = 1)
                }
            }
        }
    }
}
