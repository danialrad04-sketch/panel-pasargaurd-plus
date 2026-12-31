package com.pasarguard.vpn.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.*

import com.pasarguard.vpn.BrandConfig

@Composable
internal fun TicketSeam(color: Color) {
    Canvas(Modifier.fillMaxWidth().height(16.dp)) {
        val step = 9.dp.toPx()
        repeat((size.width / step).toInt()) {
            drawLine(color.copy(.42f), Offset(it * step,center.y), Offset((it+.53f)*step,center.y),
                1.dp.toPx(),StrokeCap.Round)
        }
    }
}

internal enum class Plate { RADAR, MAIL, ID, ROUTES, MIXER }

@Composable
internal fun AtlasPlate(scene: Plate) {
    val scheme = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(if (scene == Plate.MIXER) 66.dp else 92.dp)
        .clip(RoundedCornerShape(18.dp))) {
        val w = size.width
        val h = size.height
        val ice = Color(0xFF6C84FF)
        val sun = BrandConfig.orange
        val ink = BrandConfig.night
        val line = Stroke(1.3.dp.toPx())
        drawRect(Brush.linearGradient(listOf(lerp(ink,scheme.primary,.16f),ink)))
        when (scene) {
            Plate.RADAR -> {
                val radar = Offset(w*.72f,h*.8f)
                repeat(6) { drawCircle(ice.copy(.32f), h*(it+1)*.19f,radar,style=line) }
                drawCircle(Brush.sweepGradient(0f to ice.copy(0f),.61f to ice.copy(0f),
                    .84f to ice.copy(.47f),.845f to ice.copy(0f),1f to ice.copy(0f),center=radar),h,radar)
                listOf(.52f to .41f,.84f to .53f,.68f to .23f).forEach { (x,y) ->
                    drawCircle(sun,4.dp.toPx(),Offset(w*x,h*y))
                }
                repeat(8) {
                    val y = h*(.65f-.052f*it)
                    drawLine(ice.copy(.5f),Offset(w*.08f,y),Offset(w*(.13f+.012f*it),y),2.dp.toPx())
                }
            }
            Plate.ID -> {
                repeat(3) { i ->
                    val x = center.x - h*.78f + i*h*.3f
                    val y = h*(.14f+i*.093f)
                    drawRoundRect(listOf(sun,ice,Color(0xFF39618A))[i], Offset(x,y),Size(h*1.04f,h*.64f),
                        androidx.compose.ui.geometry.CornerRadius(h*.1f))
                    if (i==2) {
                        drawCircle(ice,h*.099f,Offset(x+h*.24f,y+h*.23f))
                        drawArc(ice,180f,180f,true,Offset(x+h*.07f,y+h*.36f),Size(h*.34f,h*.29f))
                        repeat(3) { j -> drawLine(ice,Offset(x+h*.5f,y+h*(.2f+.1f*j)),
                            Offset(x+h*.89f,y+h*(.2f+.1f*j)),2.dp.toPx()) }
                    }
                }
            }
            Plate.MAIL, Plate.ROUTES -> {
                val path = Path().apply {
                    moveTo(0f,h*.62f)
                    cubicTo(w*.35f,-h*.6f,w*.46f,h*1.48f,w,h*.15f)
                }
                drawPath(path,ice,style=Stroke(2.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(11f,9f))))
                if (scene == Plate.MAIL) {
                    val tip = center + Offset(h*.46f,-h*.31f)
                    val fold = center + Offset(-h*.03f,h*.08f)
                    drawPath(Path().apply {
                        moveTo(tip.x,tip.y); lineTo(center.x-h*.48f,center.y)
                        lineTo(fold.x,fold.y); lineTo(center.x+h*.14f,center.y+h*.36f); close()
                    },sun)
                    drawLine(ink,fold,tip,2.dp.toPx())
                } else {
                    listOf(.12f to .35f,.48f to .44f,.83f to .49f).forEach { (x,y) ->
                        drawCircle(ink,h*.11f,Offset(w*x,h*y))
                        drawCircle(sun,h*.07f,Offset(w*x,h*y))
                    }
                }
            }
            Plate.MIXER -> repeat(17) { i ->
                val x = w*(i+1)/18f
                val y = h*(.5f+.21f*sin(i*.62f))
                drawLine(ice.copy(.26f),Offset(x,h*.18f),Offset(x,h*.82f),2.dp.toPx())
                drawCircle(if(i%4==0) sun else ice,4.dp.toPx(),Offset(x,y))
            }
        }
    }
}
