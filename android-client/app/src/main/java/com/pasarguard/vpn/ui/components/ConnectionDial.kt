package com.pasarguard.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.domain.model.ConnectionStatus
import com.pasarguard.vpn.domain.model.GraphicsQuality
import com.pasarguard.vpn.ui.theme.MotionSpec
import com.pasarguard.vpn.ui.theme.crystalQuality
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val DialNightTop = Color(0xFF0B1533)
private val DialNightBottom = Color(0xFF050812)
private val DialCobalt = Color(0xFF2B46FF)
private val DialCobaltLight = Color(0xFF6C84FF)
private val DialOrange = Color(0xFFFF5C2B)

/**
 * Donino Orbit dial: the hero power control of the home screen.
 *
 * A night-glass card with a dotted grid, a cobalt→orange progress arc around a glowing power
 * orb and two satellites orbiting the core. Connected, connecting and error states each have
 * their own colour temperature. All rotation and pulsing is suspended when Reduce Motion is on.
 */
@Composable
fun ConnectionDial(
    status: ConnectionStatus,
    actionLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = rememberReduceMotion()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val busy = status == ConnectionStatus.CONNECTING || status == ConnectionStatus.DISCONNECTING
    val connected = status == ConnectionStatus.CONNECTED
    val failed = status == ConnectionStatus.ERROR

    val press by animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) .96f else 1f,
        animationSpec = if (reduceMotion) tween(0) else MotionSpec.snappySpring(),
        label = "orb press"
    )
    val quality = crystalQuality()
    val detailed = quality != GraphicsQuality.LITE
    val motion = !reduceMotion && LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        .value.isAtLeast(Lifecycle.State.RESUMED)
    val view = LocalView.current
    var lastConnected = remember { androidx.compose.runtime.mutableStateOf(connected) }
    LaunchedEffect(connected, motion) {
        if (connected && !lastConnected.value && motion) {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        }
        lastConnected.value = connected
    }

    // Ring fill follows the connection state: full ring once connected, partial while in flight.
    val targetProgress = when (status) {
        ConnectionStatus.CONNECTED -> 1f
        ConnectionStatus.CONNECTING -> .42f
        ConnectionStatus.DISCONNECTING -> .58f
        ConnectionStatus.ERROR -> .12f
        ConnectionStatus.DISCONNECTED -> .06f
    }
    val progress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(if (reduceMotion) 0 else 900, easing = MotionSpec.softEasing),
        label = "orbit progress"
    )

    // Orb colour temperature per state: night glass when idle, cobalt when busy,
    // cobalt→orange when live, deep red when something went wrong.
    val orbStart by animateColorAsState(
        when {
            connected -> DialCobalt
            busy -> DialCobalt
            failed -> Color(0xFFB3261E)
            else -> Color(0xFF1B2B5E)
        },
        tween(if (reduceMotion) 0 else 520, easing = MotionSpec.softEasing),
        label = "orb start"
    )
    val orbEnd by animateColorAsState(
        when {
            connected -> DialOrange
            busy -> Color(0xFF1C33DD)
            failed -> Color(0xFF6E1512)
            else -> Color(0xFF0C1633)
        },
        tween(if (reduceMotion) 0 else 520, easing = MotionSpec.softEasing),
        label = "orb end"
    )

    val pulse by rememberInfiniteTransition(label = "orbit pulse").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (reduceMotion) 0 else 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbit pulse value"
    )
    val pulseAmount = if (connected && motion) pulse else if (connected) .6f else 0f

    // Satellites: fast orbit while connecting, slow serene orbit while connected.
    val orbit = remember { Animatable(0f) }
    LaunchedEffect(status, motion, detailed) {
        if (!motion || !detailed || !(busy || connected)) return@LaunchedEffect
        val duration = if (busy) 1700 else 16000
        while (true) {
            orbit.snapTo(0f)
            orbit.animateTo(360f, tween(durationMillis = duration, easing = LinearEasing))
        }
    }
    val orbitAngle = if (motion && detailed) orbit.value else 0f

    val cardShape = RoundedCornerShape(28.dp)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 268.dp)
            .clip(cardShape)
            .background(Brush.verticalGradient(listOf(DialNightTop, DialNightBottom)))
            .drawWithCache {
                val w = size.width
                val h = size.height
                val coolGlow = Brush.radialGradient(
                    listOf(DialCobalt.copy(alpha = .50f), DialCobalt.copy(alpha = 0f)),
                    center = Offset(w * .86f, h * .08f),
                    radius = w * .78f
                )
                val warmGlow = Brush.radialGradient(
                    listOf(DialOrange.copy(alpha = .26f), DialOrange.copy(alpha = 0f)),
                    center = Offset(w * .10f, h * .92f),
                    radius = w * .70f
                )
                onDrawBehind {
                    drawRect(coolGlow)
                    drawRect(warmGlow)
                }
            }
            .dottedCanvas(
                color = Color.White,
                step = 22.dp,
                radius = 1.dp,
                maxAlpha = if (detailed) .10f else .06f
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(Color.White.copy(.18f), Color.White.copy(.04f), Color.White.copy(.10f))
                ),
                shape = cardShape
            )
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val shortest = min(size.width, size.height)
            val orbRadius = 70.dp.toPx()
            val ringRadius = (shortest * .5f - 30.dp.toPx()).coerceAtLeast(orbRadius + 22.dp.toPx())
            val fill = progress.coerceIn(0f, 1f)

            // Halo behind the orb: breathes slowly while connected, static otherwise.
            val haloColor = if (failed) Color(0xFFFF6B6B) else DialCobaltLight
            val haloAlpha = when {
                connected -> .30f + .20f * pulseAmount
                busy -> .26f
                failed -> .20f
                else -> .16f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(haloColor.copy(alpha = haloAlpha), haloColor.copy(alpha = 0f)),
                    center = center,
                    radius = orbRadius * 2.05f
                ),
                radius = orbRadius * 2.05f,
                center = center
            )

            // Tick crown: 72 hairline ticks, the ones covered by the progress arc light up.
            if (detailed) {
                val ticks = 72
                for (i in 0 until ticks) {
                    val angle = (i / ticks.toFloat()) * 2f * Math.PI.toFloat() - (Math.PI / 2f).toFloat()
                    val lit = (i / ticks.toFloat()) <= fill
                    val inner = ringRadius + 12.dp.toPx()
                    val outer = inner + (if (i % 6 == 0) 7.dp else 3.5.dp).toPx()
                    val direction = Offset(cos(angle), sin(angle))
                    drawLine(
                        color = if (lit) Color.White.copy(.52f) else Color.White.copy(.13f),
                        start = center + direction * inner,
                        end = center + direction * outer,
                        strokeWidth = 1.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Track ring.
            drawCircle(
                color = Color.White.copy(.09f),
                radius = ringRadius,
                center = center,
                style = Stroke(width = 10.dp.toPx())
            )

            // Cobalt → light cobalt → orange progress arc, starting at 12 o'clock.
            if (fill > 0.01f) {
                val arcTopLeft = Offset(center.x - ringRadius, center.y - ringRadius)
                val arcSize = Size(ringRadius * 2f, ringRadius * 2f)
                val arcBrush = Brush.sweepGradient(
                    listOf(
                        DialCobalt,
                        DialCobaltLight,
                        Color(0xFF9FB0FF),
                        DialOrange,
                        DialCobalt
                    ),
                    center = center
                )
                rotate(degrees = -90f, pivot = center) {
                    // Soft outer glow under the arc.
                    drawArc(
                        brush = arcBrush,
                        startAngle = 0f,
                        sweepAngle = 360f * fill,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        alpha = .30f,
                        style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        brush = arcBrush,
                        startAngle = 0f,
                        sweepAngle = 360f * fill,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                // Bright head marker at the tip of the arc.
                val headAngle = Math.toRadians((360f * fill - 90f).toDouble())
                val head = center + Offset(
                    cos(headAngle).toFloat() * ringRadius,
                    sin(headAngle).toFloat() * ringRadius
                )
                if (fill < .995f) {
                    drawCircle(Color.White, 5.dp.toPx(), head)
                    drawCircle(DialOrange.copy(alpha = .5f), 10.dp.toPx(), head)
                }
            }

            // Elliptical orbits with two satellites.
            if (detailed) {
                val orbitRadius = ((orbRadius + ringRadius) / 2f + 4.dp.toPx())
                val flatten = .46f
                drawOval(
                    color = Color.White.copy(.18f),
                    topLeft = Offset(center.x - orbitRadius, center.y - orbitRadius * flatten),
                    size = Size(orbitRadius * 2f, orbitRadius * 2f * flatten),
                    style = Stroke(width = 1.dp.toPx())
                )
                repeat(2) { index ->
                    val radians = Math.toRadians((orbitAngle + index * 180f).toDouble())
                    val pos = Offset(
                        center.x + cos(radians).toFloat() * orbitRadius,
                        center.y + sin(radians).toFloat() * orbitRadius * flatten
                    )
                    val satellite = if (index == 0) DialOrange else DialCobaltLight
                    drawCircle(satellite.copy(alpha = .35f), 9.dp.toPx(), pos)
                    drawCircle(Color.White, 3.4.dp.toPx(), pos)
                    drawCircle(satellite, 2.dp.toPx(), pos)
                }
            }
        }

        // The glowing power orb.
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = press
                    scaleY = press
                }
                .size(144.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(orbStart, orbEnd)))
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(Color.White.copy(.55f), Color.White.copy(.08f))
                    ),
                    shape = CircleShape
                )
                .drawWithCache {
                    val sheen = Brush.radialGradient(
                        listOf(Color.White.copy(.34f), Color.White.copy(0f)),
                        center = Offset(size.width * .3f, size.height * .16f),
                        radius = size.maxDimension * .72f
                    )
                    onDrawBehind { drawRect(sheen) }
                }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = actionLabel != null,
                    role = Role.Button,
                    onClick = onClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(42.dp)
                )
                if (actionLabel != null) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
            }
        }
    }
}
