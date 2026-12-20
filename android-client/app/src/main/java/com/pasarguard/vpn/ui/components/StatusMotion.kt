package com.pasarguard.vpn.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun MotionCheck(
    checked: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    showOutline: Boolean = true,
    description: String? = null
) {
    val reduceMotion = rememberReduceMotion()
    val progress = remember {
        Animatable(if (checked && (showOutline || reduceMotion)) 1f else 0f)
    }
    LaunchedEffect(checked, reduceMotion) {
        val target = if (checked) 1f else 0f
        if (reduceMotion) progress.snapTo(target)
        else progress.animateTo(target, tween(if (checked) 330 else 160, easing = FastOutSlowInEasing))
    }
    val shape = remember { Path() }
    val segment = remember { Path() }
    val measure = remember { PathMeasure() }
    Canvas(modifier.then(if (description == null) Modifier else Modifier.semantics { contentDescription = description })
        .size(24.dp)) {
        val p = progress.value
        val radius = size.minDimension * .43f
        if (showOutline) drawCircle(tint.copy(alpha = .46f), radius, style = Stroke(size.minDimension * .07f))
        if (p <= 0f) return@Canvas
        scale(scale = .8f + .2f * p, pivot = center) {
            drawCircle(tint.copy(alpha = .16f * p), radius)
            drawArc(tint.copy(alpha = .85f), -90f, 360f * p, false,
                topLeft = center - Offset(radius, radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(size.minDimension * .07f, cap = StrokeCap.Round))
            val d = size.minDimension
            shape.reset()
            shape.moveTo(center.x - d * .20f, center.y)
            shape.lineTo(center.x - d * .055f, center.y + d * .15f)
            shape.lineTo(center.x + d * .22f, center.y - d * .16f)
            measure.setPath(shape, false)
            segment.reset()
            measure.getSegment(0f, measure.length * p, segment)
            drawPath(segment, tint, style = Stroke(d * .09f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun StatusDial(
    tint: Color,
    modifier: Modifier = Modifier,
    fraction: Float? = null
) {
    val reduceMotion = rememberReduceMotion()
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val motion = resumed && !reduceMotion
    val phase = remember { Animatable(0f) }
    LaunchedEffect(fraction == null, motion) {
        if (fraction == null && motion) {
            while (true) {
                phase.animateTo(1f, tween(2400, easing = LinearEasing))
                phase.snapTo(0f)
            }
        }
    }
    val progress = animateFloatAsState(
        fraction?.coerceIn(0f, 1f) ?: 0f,
        if (motion) tween(820, easing = LinearEasing) else snap(),
        label = "Payment deadline"
    )
    Canvas(modifier.size(72.dp)) {
        val d = size.minDimension
        val radius = d * .41f
        val inset = Offset(radius, radius)
        val bounds = Size(radius * 2f, radius * 2f)
        val line = Stroke(d * .036f, cap = StrokeCap.Round)
        val angle = if (motion && fraction == null) phase.value * 360f else 0f
        drawCircle(tint.copy(alpha = .09f), radius)
        drawCircle(tint.copy(alpha = .21f), radius, style = line)
        val sweep = if (fraction == null) 98f else progress.value * 360f
        if (sweep > 0f) drawArc(tint, angle - 90f, sweep, false, center - inset, bounds, style = line)
        val radians = (angle + if (fraction == null) -90f else sweep - 90f) * PI / 180
        val hand = Offset(cos(radians).toFloat(), sin(radians).toFloat()) * (d * .18f)
        drawLine(tint.copy(alpha = .65f), center, center + Offset(-d * .10f, d * .055f), d * .035f, StrokeCap.Round)
        drawLine(tint, center, center + hand, d * .035f, StrokeCap.Round)
        drawCircle(tint, d * .036f)
    }
}
