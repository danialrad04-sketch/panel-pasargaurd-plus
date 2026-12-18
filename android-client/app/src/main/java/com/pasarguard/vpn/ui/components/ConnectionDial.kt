package com.pasarguard.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.domain.model.ConnectionStatus
import com.pasarguard.vpn.ui.theme.MotionSpec
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

@Composable
fun ConnectionDial(
    status: ConnectionStatus,
    actionLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val colors = PasarGuardTheme.colors
    val reduceMotion = rememberReduceMotion()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val busy = status == ConnectionStatus.CONNECTING || status == ConnectionStatus.DISCONNECTING
    val accent by animateColorAsState(
        when (status) {
            ConnectionStatus.CONNECTED -> colors.statusConnected
            ConnectionStatus.CONNECTING -> colors.statusWarning
            ConnectionStatus.DISCONNECTING -> scheme.onSurfaceVariant
            ConnectionStatus.ERROR -> colors.statusDanger
            ConnectionStatus.DISCONNECTED -> scheme.primary
        },
        MotionSpec.standardTween(reduceMotion), label = "connection tint"
    )
    val travel by animateFloatAsState(
        if (pressed && !reduceMotion) .94f else 1f,
        tween(if (reduceMotion) 0 else 130), label = "glass press"
    )
    // Only the transitional states run a clock. The connected dial is static.
    val rotation = if (busy && !reduceMotion) {
        rememberInfiniteTransition(label = "handshake").animateFloat(
            initialValue = 0f, targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1900, easing = LinearEasing)),
            label = "handshake arc"
        )
    } else null

    // Keep the side contours still, even as the foreground arc turns during a handshake.
    val signal = when (status) {
        ConnectionStatus.CONNECTED -> colors.statusConnected
        ConnectionStatus.ERROR -> colors.statusDanger
        else -> scheme.primary
    }
    Column(
        modifier.fillMaxWidth().drawWithCache {
            val w = size.width
            val h = size.height
            val lines = Path().apply {
                repeat(15) { i ->
                    val t = (i - 7) * .017f
                    moveTo(0f, h * (.55f + t))
                    cubicTo(w * .24f, h * (.16f - t), w * .30f, h * (.73f + t), w * .50f, h * .50f)
                    cubicTo(w * .74f, h * (.27f - t), w * .80f, h * (.85f + t), w, h * (.45f - t))
                }
            }
            val ink = Brush.horizontalGradient(
                0f to signal.copy(0f), .12f to signal.copy(.24f),
                .32f to signal.copy(0f), .68f to signal.copy(0f),
                .88f to signal.copy(.24f), 1f to signal.copy(0f)
            )
            val stroke = Stroke(.7.dp.toPx())
            val glow = Brush.radialGradient(
                listOf(signal.copy(if (colors.isDark) .18f else .08f), signal.copy(0f)), radius = (minOf(w, h) * .5f).coerceAtLeast(1f)
            )
            onDrawBehind {
                drawRect(glow)
                if (colors.isDark) drawPath(lines, ink, style = stroke)
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.widthIn(max = 222.dp).fillMaxWidth().aspectRatio(1f)
                .graphicsLayer { scaleX = travel; scaleY = travel }
                .clickable(interactionSource = interaction, indication = null,
                    enabled = actionLabel != null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.matchParentSize()) {
                val r = size.minDimension / 2f
                if (r <= 0f) return@Canvas
                val dark = colors.isDark
                val glass = if (dark) scheme.surface else Color(0xFFF9FCFF)
                val highlight = Color.White
                val core = r * .68f
                val edge = Brush.sweepGradient(listOf(
                    accent.copy(.35f), highlight.copy(.96f), accent.copy(.48f),
                    accent.copy(.70f), highlight.copy(.95f), accent.copy(.35f)
                ))
                val shadowCenter = center + Offset(0f, r * .09f)
                drawCircle(
                    Brush.radialGradient(
                        listOf(accent.copy(if (dark) .28f else .16f), Color.Transparent),
                        center = shadowCenter, radius = r * .89f
                    ), r * .89f, shadowCenter
                )
                drawCircle(accent.copy(if (dark) .26f else .16f), r * .88f, style = Stroke(r * .008f))
                drawCircle(accent.copy(.22f), r * .77f, style = Stroke(r * .012f))
                // Offset the brightest point from center to give the glass lens volume.
                drawCircle(
                    Brush.radialGradient(
                        0f to (if (dark) Color(0xFF667C9C) else highlight),
                        .63f to glass,
                        1f to lerp(glass, accent, if (dark) .34f else .24f),
                        center = center - Offset(r * .24f, r * .29f),
                        radius = r * .99f
                    ), core
                )
                drawCircle(edge, core, style = Stroke(r * .026f))
                drawCircle(highlight.copy(if (dark) .18f else .71f), core - r * .034f,
                    style = Stroke(r * .009f))
                val specular = core * .88f
                drawArc(
                    highlight.copy(if (dark) .58f else .94f), 202f, 93f, false,
                    topLeft = center - Offset(specular, specular),
                    size = androidx.compose.ui.geometry.Size(specular * 2f, specular * 2f),
                    style = Stroke(r * .023f, cap = StrokeCap.Round)
                )
                rotate(rotation?.value ?: 0f) {
                    val half = r * .77f
                    drawArc(Brush.sweepGradient(listOf(accent.copy(0f), accent.copy(.32f), accent)),
                        if (busy) 246f else 285f, if (busy) 114f else 75f, false, topLeft = Offset(r - half, r - half),
                        size = androidx.compose.ui.geometry.Size(half * 2, half * 2),
                        style = Stroke(r * .022f, cap = StrokeCap.Round))
                    val point = center + Offset(half, 0f)
                    drawCircle(Brush.radialGradient(listOf(accent.copy(.82f), accent.copy(0f)),
                        center = point, radius = r * .16f), r * .16f, point)
                    drawCircle(accent, r * .022f, point)
                    drawCircle(Color.White, r * .011f, point)
                }
            }
            Column(Modifier.fillMaxWidth(.77f), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.PowerSettingsNew, null, tint = accent, modifier = Modifier.size(43.dp))
                if (actionLabel != null) {
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge,
                        color = scheme.onSurface, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
