package com.pasarguard.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.animation.core.Animatable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.pasarguard.vpn.domain.model.GraphicsQuality
import com.pasarguard.vpn.ui.theme.crystalQuality
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.domain.model.ConnectionStatus
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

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
    val travel by animateFloatAsState(
        if (pressed && !reduceMotion) .94f else 1f,
        tween(if (reduceMotion) 0 else 130), label = "power press"
    )
    val connected = status == ConnectionStatus.CONNECTED
    val hour by produceState(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
        while (true) {
            kotlinx.coroutines.delay(60_000)
            value = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        }
    }
    val night = hour < 6 || hour >= 20
    val sky by animateColorAsState(
        when {
            connected -> Color(0xFF05444E)
            night -> Color(0xFF0C1033)
            hour in 9..16 -> Color(0xFF236298)
            else -> Color(0xFF403861)
        },
        tween(if (reduceMotion) 0 else 700), label = "sky")
    val horizon by animateColorAsState(
        when (status) {
            ConnectionStatus.CONNECTED -> Color(0xFF92F0CB)
            ConnectionStatus.ERROR -> Color(0xFFFF887C)
            else -> when {
                night -> Color(0xFFC1B6FF)
                hour in 9..16 -> Color(0xFFBFEAFF)
                else -> Color(0xFFFFC38D)
            }
        }, tween(if (reduceMotion) 0 else 700), label = "horizon")
    val quality = crystalQuality()
    val detailed = quality != GraphicsQuality.LITE
    val ink = Color(0xFF0A1B2B)
    val motion = !reduceMotion && LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        .value.isAtLeast(Lifecycle.State.RESUMED)
    val view = androidx.compose.ui.platform.LocalView.current
    var lastConnected by remember { mutableStateOf(connected) }
    LaunchedEffect(connected, motion) {
        if (connected && !lastConnected && motion) {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        }
        lastConnected = connected
    }
    val lock by animateFloatAsState(if (connected) 1f else 0f,
        tween(if (!motion || !detailed) 0 else 680), label = "orbital-lock")
    val angle = remember { Animatable(0f) }
    LaunchedEffect(busy, motion) {
        if (busy && motion) while (true) {
            withFrameNanos { }
            angle.snapTo(0f)
            angle.animateTo(360f, tween(1700, easing = LinearEasing))
        }
    }
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
        .drawWithCache {
            val w = size.width
            val h = size.height
            val center = Offset(w * .5f,h * .44f)
            val r = (minOf(w,h) * .32f).coerceAtLeast(1f)
            val gradient = Brush.verticalGradient(0f to sky, .44f to lerp(sky,horizon,.48f),
                .73f to horizon, 1f to ink)
            fun ridge(vararg points: Int) = Path().apply {
                moveTo(0f,h)
                for (i in points.indices step 2) lineTo(w * points[i]/100f, h * points[i+1]/100f)
                lineTo(w,h)
                close()
            }
            val far = ridge(0,39, 8,46, 13,40, 26,61, 34,55, 55,73, 79,48, 84,52, 95,35, 100,40)
            val back = ridge(0,60, 12,48, 17,55, 20,54, 29,67, 45,77, 62,69, 71,63, 85,41, 90,47, 93,46, 100,56)
            val near = ridge(0,42, 4,48, 7,47, 19,64, 32,70, 38,77, 51,84, 70,72, 81,70, 96,53, 100,51)
            val front = ridge(0,69, 13,76, 19,81, 31,84, 46,92, 63,81, 83,75, 100,61)
            val facets = Path().apply {
                fun facet(x:Int,y:Int,a:Int,b:Int,c:Int,d:Int) {
                    moveTo(w*x/100,h*y/100)
                    lineTo(w*a/100,h*b/100)
                    lineTo(w*c/100,h*d/100)
                    close()
                }
                facet(85,41, 71,63, 81,54)
                facet(85,41, 81,54, 83,53)
                facet(12,48, 20,63, 17,55)
                facet(7,47, 9,56, 19,64)
                facet(96,53, 81,70, 92,64)
            }
            val halo = Brush.radialGradient(listOf(horizon.copy(.74f),horizon.copy(0f)),center,r*1.65f)
            val fine = Stroke(1.dp.toPx())
            onDrawBehind {
                drawRect(gradient)
                drawCircle(halo,r*1.65f,center)
                val orb = Offset(w * (.14f + hour / 32f), h * .22f)
                drawCircle(Color.White.copy(.12f), h * .12f, orb)
                drawCircle(Color.White.copy(.88f), h * .056f, orb)
                if (detailed && night) repeat(45) { i ->
                    drawCircle(Color.White.copy(.58f), (.45f + (i%4)*.17f).dp.toPx(),
                        Offset(w*((i*37+7)%101)/101f,h*((i*i*3+13)%39)/100f))
                }
                repeat(3) { drawCircle(Color.White.copy(.34f-it*.09f),r*(1f+it*.15f),center,style=fine) }
                drawPath(far,lerp(sky,horizon,.48f))
                drawPath(back,lerp(sky,horizon,.22f))
                drawPath(near,sky)
                drawPath(facets,Color.White.copy(.39f))
                drawPath(front,ink)
                if (quality == GraphicsQuality.ULTRA) repeat(39) { i ->
                    val x = ((i*17)%41)/100f
                    val base = h*(.71f + .55f*x)
                    val length = h*(.035f + .007f*(i%7))
                    for (side in listOf(x,1f-x)) {
                        val pos = Offset(w*side,base)
                        drawLine(ink,pos,pos-Offset(0f,length),2.dp.toPx())
                        repeat(4) { j ->
                            val tip = pos - Offset(0f,length*(1f-j*.2f))
                            val dx = length*(.1f+.033f*j)
                            drawLine(ink,tip,tip+Offset(dx,length*.28f),2.dp.toPx())
                            drawLine(ink,tip,tip+Offset(-dx,length*.28f),2.dp.toPx())
                        }
                    }
                }
            }
        }.heightIn(min = 224.dp).padding(horizontal = 12.dp, vertical = 42.dp),
        contentAlignment = Alignment.Center
    ) {
        if (detailed) Canvas(Modifier.matchParentSize().offset(y = (-10).dp)) {
            val radius = minOf(size.width * .37f, 82.dp.toPx())
            val travelAngle = if (busy && motion) angle.value else 0f
            repeat(2) { track ->
                val direction = if (track == 0) 1 else -1
                val x = radius + track * 6.dp.toPx()
                val y = x * (.59f + .41f * lock)
                rotate(direction * (32f * (1f - lock) + travelAngle)) {
                    drawOval(Color.White.copy(.42f), center - Offset(x,y),
                        androidx.compose.ui.geometry.Size(2*x,2*y), style = Stroke(1.dp.toPx()))
                    val star = center + Offset(direction*x,0f)
                    drawCircle(horizon.copy(.27f), 8.dp.toPx(), star)
                    drawCircle(Color.White, 2.8.dp.toPx(), star)
                }
            }
        }
        Column(Modifier.offset(y = (-10).dp).graphicsLayer {
                scaleX = travel
                scaleY = travel
                rotationX = (1f - travel) * 145f
                cameraDistance = 14f * density
                shape = androidx.compose.foundation.shape.CircleShape
                shadowElevation = 14.dp.toPx() * travel
            }
            .widthIn(min = 128.dp).heightIn(min = 128.dp)
            .clip(RoundedCornerShape(66.dp))
            .drawWithCache {
                val lens = Brush.radialGradient(listOf(Color.White, horizon, lerp(horizon, ink, .21f)),
                    center = Offset(size.width * .3f,size.height * .12f), radius = size.maxDimension * 1.05f)
                val reflection = Brush.verticalGradient(listOf(Color.White.copy(.55f),Color.Transparent),
                    endY = size.height * .47f)
                onDrawBehind {
                    drawRect(lens)
                    drawOval(reflection, topLeft = Offset(size.width * .13f, size.height * .03f),
                        size = androidx.compose.ui.geometry.Size(size.width * .74f, size.height * .42f))
                }
            }
            .clickable(interactionSource = interaction, indication = null, enabled = actionLabel != null,
                role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                if (busy) Canvas(Modifier.matchParentSize()) {
                    drawArc(ink,angle.value,116f,false,style=Stroke(2.dp.toPx(),cap=StrokeCap.Round))
                }
                Icon(Icons.Rounded.PowerSettingsNew, null, tint = ink, modifier = Modifier.size(40.dp))
            }
            if (actionLabel != null) Text(actionLabel, style = MaterialTheme.typography.titleMedium,
                color = ink, textAlign = TextAlign.Center)
        }
    }
}
