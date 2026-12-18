package com.pasarguard.vpn.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.*

@RequiresApi(33)
internal fun lensShader(): ShaderBrush? = runCatching {
    ShaderBrush(RuntimeShader("""
        uniform float2 origin;
        uniform float radius;
        uniform float phase;
        uniform float3 tint;
        half4 main(float2 p) {
            float2 q = (p-origin)/radius;
            float z = sqrt(max(0.0,1.0-dot(q,q)));
            float3 n = float3(q,z);
            float3 ray = refract(float3(0.,0.,-1.),n,0.68);
            float2 b = q - 2.0*dot(n,ray)*ray.xy;
            float arc = exp(-24.0*abs(b.y-0.44+0.12*sin(5.0*b.x+phase)));
            float glint = pow(max(dot(n,normalize(float3(-0.49,-0.72,0.43))),0.0),48.0);
            float a = min(0.9,arc*0.48 + glint*0.79 + pow(1.0-z,3.0)*0.63);
            return half4(mix(tint,float3(1.),min(1.0,glint+0.35))*a,a);
        }
    """.trimIndent()))
}.getOrNull()

@RequiresApi(33)
private fun DrawScope.caustic(brush: ShaderBrush, radius: Float, phase: Float, tint: Color) {
    val shader = brush.createShader(size) as RuntimeShader
    shader.setFloatUniform("origin", center.x, center.y)
    shader.setFloatUniform("radius", radius)
    shader.setFloatUniform("phase", phase)
    shader.setFloatUniform("tint", tint.red, tint.green, tint.blue)
    drawCircle(brush, radius)
}

internal fun DrawScope.drawLens(r: Float, tint: Color, mesh: ImageBitmap?, optics: ShaderBrush?, phase: Float) {
    val white = Color.White
    val deep = Color(0xff080f28)
    drawCircle(Brush.radialGradient(0f to deep, .54f to Color(0xff131f43),
        .86f to tint.copy(.53f), 1f to deep, radius=r), r)
    if (mesh != null) {
        val d = (r*2.03f).roundToInt()
        val mask = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center,r)) }
        clipPath(mask) {
            drawImage(mesh, dstOffset=IntOffset(center.x.roundToInt()-d/2,center.y.roundToInt()-d/2),
                dstSize=IntSize(d,d),alpha=.86f)
        }
    }
    drawCircle(Brush.radialGradient(0f to deep.copy(.94f), .49f to deep.copy(.76f),
        .84f to tint.copy(.23f), 1f to tint.copy(.60f), radius=r), r)
    if (Build.VERSION.SDK_INT >= 33 && optics != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
        caustic(optics,r,phase,tint)
    }
    val glint = Brush.sweepGradient(listOf(tint,white, tint.copy(.25f),white,tint.copy(.38f),tint))
    drawCircle(glint,r,style=Stroke(r*.024f))
    drawCircle(white.copy(.23f),r*.92f,style=Stroke(r*.009f))
    val spot = center + Offset(-.33f*r,-.68f*r)
    drawCircle(Brush.radialGradient(listOf(white.copy(.5f),white.copy(0f)),spot,.32f*r),.32f*r,spot)
    drawArc(white.copy(.82f),222f,35f,false,center-Offset(.83f*r,.83f*r),
        androidx.compose.ui.geometry.Size(1.66f*r,1.66f*r),style=Stroke(r*.035f,cap=StrokeCap.Round))
}

// Project tilted circles into front and back arcs. Drawing the lens between
// the two passes keeps the rear arcs occluded as the gimbals close.
internal fun DrawScope.orbits(r: Float, tint: Color, secondary: Color, phase: Float, lock: Float,
                              front: Boolean, lite: Boolean) {
    repeat(3) { i ->
        val radius = r * (.75f + .094f*i)
        val axis = (i-1)*1.0472f + phase*(if (i==1) -1 else 1)
        val tilt = (1f-lock)*(.85f + .105f*i + .12f*sin(phase*2+i))
        val cs = cos(axis)
        val sn = sin(axis)
        val squash = cos(tilt)
        val depth = sin(tilt)
        val path = Path()
        val count = if (lite) 18 else 48
        var gem = center
        for (k in 0..count) {
            val a = PI.toFloat()*k/count + if (front) 0f else PI.toFloat()
            val y = sin(a)
            val projected = radius/(1f-.085f*depth*y)
            val x = cos(a)
            val px = center.x + projected*(x*cs-y*squash*sn)
            val py = center.y + projected*(x*sn+y*squash*cs)
            if (k==0) path.moveTo(px,py) else path.lineTo(px,py)
            if (k==count/3) gem = Offset(px,py)
        }
        val ink = if (i==1) secondary else tint
        val alpha = if(front) .93f else .49f
        val width = r*(if(i==1) .022f else .012f)
        if (!lite) drawPath(path,ink.copy(.12f),style=Stroke(width*4))
        drawPath(path,Brush.sweepGradient(listOf(ink, Color.White, ink, ink.copy(.31f), ink)),
            alpha=alpha,style=Stroke(width))
        if (front) {
            drawCircle(Brush.radialGradient(listOf(ink,ink.copy(0f)),gem,r*.1f),r*.1f,gem)
            drawCircle(Color.White,r*.019f,gem)
        }
    }
}
