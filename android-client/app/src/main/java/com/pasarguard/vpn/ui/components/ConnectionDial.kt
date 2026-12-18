package com.pasarguard.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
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
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.pasarguard.vpn.domain.model.GraphicsQuality
import com.pasarguard.vpn.ui.theme.crystalQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sin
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
    val quality = crystalQuality()
    val lite = quality == GraphicsQuality.LITE
    val owner = LocalLifecycleOwner.current
    val foreground = owner.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)
    val motion = foreground && !reduceMotion
    val height = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val maxDiameter = (height * .265f).coerceIn(194f, 256f).dp
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    val mesh by produceState<ImageBitmap?>(null, quality, foreground) {
        if (foreground && quality == GraphicsQuality.ULTRA && view.isHardwareAccelerated) {
            value = withContext(Dispatchers.Default) { CrystalMesh.load(context) }
        } else value = null
    }
    val optics = remember(quality) { if (!lite && Build.VERSION.SDK_INT >= 33) lensShader() else null }
    val connected = status == ConnectionStatus.CONNECTED
    val lock by animateFloatAsState(if (connected) 1f else 0f, tween(if (motion) 480 else 0), label="ring lock")
    val phase = remember { Animatable(0f) }
    val pulse = remember { Animatable(1f) }
    val touchWave = remember { Animatable(1f) }
    LaunchedEffect(pressed, motion) {
        if (!motion) touchWave.snapTo(1f)
        else if (pressed) touchWave.snapTo(0f)
        else if (touchWave.value < 1f) touchWave.animateTo(1f, tween(410))
    }
    var prior by remember { mutableStateOf(status) }
    LaunchedEffect(status, motion) {
        val changed = prior != status
        prior = status
        if (!motion || !changed) {
            pulse.snapTo(1f)
        } else {
            if (connected) view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            pulse.snapTo(0f)
            pulse.animateTo(1f, tween(560))
        }
    }
    LaunchedEffect(status, motion) {
        if (!motion) phase.snapTo(0f)
        else if (busy) {
            val turn = if (status == ConnectionStatus.DISCONNECTING) -6.2831855f else 6.2831855f
            while (true) {
                withFrameNanos { }
                val start = phase.value
                phase.animateTo(start+turn,tween(if(lite) 3100 else 2400,easing=LinearEasing))
                phase.snapTo(start)
            }
        } else {
            val rest = kotlin.math.round(phase.value / 6.2831855f)*6.2831855f
            phase.animateTo(rest,tween(480))
            phase.snapTo(0f)
        }
    }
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
                listOf(signal.copy(.18f), signal.copy(0f)), radius = (minOf(w, h) * .5f).coerceAtLeast(1f)
            )
            onDrawBehind {
                drawRect(glow)
                drawPath(lines, ink, style = stroke)
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.widthIn(max = maxDiameter).fillMaxWidth().aspectRatio(1f)
                .graphicsLayer { scaleX = travel; scaleY = travel
                    translationX = if (status == ConnectionStatus.ERROR && motion)
                        sin(pulse.value * 25f) * (1f-pulse.value) * 7.dp.toPx() else 0f
                }
                .clickable(interactionSource = interaction, indication = null,
                    enabled = actionLabel != null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.matchParentSize()) {
                val r = size.minDimension / 2f
                if (r <= 0f) return@Canvas
                val t = phase.value
                if (touchWave.value < 1f) drawCircle(accent.copy((1f-touchWave.value)*.7f),
                    r*(.62f+.37f*touchWave.value),style=Stroke(r*.024f))
                val glowTint = if (connected) accent else scheme.tertiary
                drawCircle(Brush.radialGradient(0f to accent.copy(.07f),
                    .64f to accent.copy(if (connected) .34f else .18f), 1f to accent.copy(0f)))
                if (pulse.value < 1f) drawCircle(accent.copy((1f-pulse.value)*.85f),
                    r*(.55f+.44f*pulse.value),style=Stroke(r*.026f))
                orbits(r,accent,glowTint,t,lock,false,lite)
                drawLens(r*.59f,accent,mesh,optics,t)
                orbits(r,accent,glowTint,t,lock,true,lite)
            }
            Column(Modifier.fillMaxWidth(.53f), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.PowerSettingsNew, null, tint = Color.White, modifier = Modifier.size(44.dp))
                if (actionLabel != null) {
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge,
                        color = Color.White, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
