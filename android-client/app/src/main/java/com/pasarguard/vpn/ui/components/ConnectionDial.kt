package com.pasarguard.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.domain.model.ConnectionStatus
import com.pasarguard.vpn.ui.theme.MotionSpec
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.rememberReduceMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ConnectionDial(
    status: ConnectionStatus,
    actionLabel: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val colors = PasarGuardTheme.colors
    val reducedMotion = rememberReduceMotion()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressOffset by animateDpAsState(
        targetValue = if (pressed && !reducedMotion) 3.dp else 0.dp,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 120, easing = MotionSpec.standardEasing),
        label = "dial travel"
    )
    val light by animateColorAsState(
        targetValue = when (status) {
            ConnectionStatus.CONNECTED -> colors.statusConnected
            ConnectionStatus.ERROR -> colors.statusDanger
            ConnectionStatus.DISCONNECTING -> scheme.onSurfaceVariant
            else -> scheme.primary
        },
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else MotionSpec.FAST_MS,
            easing = MotionSpec.standardEasing
        ),
        label = "dial status light"
    )
    val busy = status == ConnectionStatus.CONNECTING || status == ConnectionStatus.DISCONNECTING
    val face = scheme.surfaceVariant
    val dark = face.luminance() < 0.5f
    val rim = lerp(face, Color.Black, if (dark) 0.55f else 0.22f)
    val shine = lerp(face, Color.White, if (dark) 0.23f else 0.77f)

    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.large)
            .clickable(
                enabled = actionLabel != null,
                role = Role.Button,
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(212.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                val unit = size.minDimension / 212f
                val globeCenter = center + Offset(0f, pressOffset.toPx() - 3f * unit)
                val radius = 59f * unit
                val lit = status == ConnectionStatus.CONNECTED || status == ConnectionStatus.CONNECTING
                val tintAmount = if (lit) 0.34f else 0.12f
                val orbit = List(65) { index ->
                    val angle = 2 * PI * index / 64
                    val x = cos(angle).toFloat() * 89f * unit
                    val depth = sin(angle).toFloat() * 89f * unit
                    val perspective = 260f * unit / (260f * unit - depth * 0.6f)
                    val xPos = x * perspective
                    val yPos = depth * 0.40f * perspective
                    globeCenter + Offset(xPos * 0.91f + yPos * 0.41f, -xPos * 0.41f + yPos * 0.91f)
                }
                fun orbitPath(points: List<Offset>) = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawCircle(
                    Brush.radialGradient(listOf(light.copy(alpha = if (lit) 0.23f else 0.10f), Color.Transparent),
                        center = globeCenter, radius = 105f * unit),
                    radius = 105f * unit, center = globeCenter
                )
                drawPath(orbitPath(orbit.subList(32, 65)), light.copy(alpha = 0.48f),
                    style = Stroke(width = 1.3f * unit))
                drawCircle(
                    Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.36f), Color.Transparent),
                        center = globeCenter + Offset(9f * unit, 14f * unit), radius = radius * 1.22f),
                    radius = radius * 1.22f, center = globeCenter + Offset(9f * unit, 14f * unit)
                )
                drawCircle(
                    Brush.radialGradient(
                        0f to shine,
                        0.28f to lerp(shine, light, tintAmount),
                        0.72f to lerp(face, light, tintAmount),
                        1f to rim,
                        center = globeCenter - Offset(23f * unit, 28f * unit),
                        radius = 95f * unit
                    ),
                    radius = radius, center = globeCenter
                )
                drawCircle(light.copy(alpha = if (lit) 0.79f else 0.28f), radius = radius, center = globeCenter,
                    style = Stroke(width = unit))
                drawPath(orbitPath(orbit.subList(0, 33)), light.copy(alpha = if (lit) 0.92f else 0.58f),
                    style = Stroke(width = 1.8f * unit))
                if (lit) {
                    val satellite = orbit[9]
                    drawCircle(light.copy(alpha = 0.20f), 8f * unit, satellite)
                    drawCircle(light, 3f * unit, satellite)
                }
                drawLine(
                    color = light, start = globeCenter + Offset(-8f * unit, -38f * unit),
                    end = globeCenter + Offset(8f * unit, -38f * unit),
                    strokeWidth = 2.5f * unit, cap = StrokeCap.Round
                )
            }
            Box(
                modifier = Modifier.offset { IntOffset(0, (pressOffset - 3.dp).roundToPx()) },
                contentAlignment = Alignment.Center
            ) {
                if (busy && !reducedMotion) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        color = light,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null,
                        tint = scheme.onSurface, modifier = Modifier.size(36.dp))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.heightIn(min = 24.dp), contentAlignment = Alignment.Center) {
            if (actionLabel != null) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary, textAlign = TextAlign.Center)
            }
        }
    }
}
