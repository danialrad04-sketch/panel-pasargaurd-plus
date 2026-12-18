package com.pasarguard.vpn.ui.components

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.android.filament.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

// One offscreen pass per process. Compose animates the optical layer and orbits
// over this neutral lens, so a connected session holds no renderer or GL context.
internal object CrystalMesh {
    private const val SIZE = 448
    private var attempted = false
    private var lens: ImageBitmap? = null

    @Synchronized
    fun load(context: Context): ImageBitmap? {
        if (!attempted) {
            attempted = true
            lens = try {
                val bytes = context.assets.open("core.filamat").use { it.readBytes() }
                Filament.init()
                render(ByteBuffer.wrap(bytes))
            } catch (_: LinkageError) { null } catch (_: Exception) { null }
        }
        return lens
    }

    private fun render(payload: ByteBuffer): ImageBitmap? {
        val engine = Engine.create(Engine.Backend.OPENGL)
        val entities = EntityManager.get()
        val cameraId = entities.create()
        val meshId = entities.create()
        val pixels = ByteBuffer.allocateDirect(SIZE * SIZE * 4).order(ByteOrder.nativeOrder())
        try {
            val swap = engine.createSwapChain(SIZE, SIZE, SwapChainFlags.CONFIG_READABLE)
            val camera = engine.createCamera(cameraId)
            camera.lookAt(0.0,0.0,3.0, 0.0,0.0,0.0, 0.0,1.0,0.0)
            camera.setProjection(39.2, 1.0, 0.1, 8.0, Camera.Fov.VERTICAL)
            val scene = engine.createScene()
            val view = engine.createView().apply {
                setCamera(camera)
                setScene(scene)
                setViewport(Viewport(0,0,SIZE,SIZE))
                setPostProcessingEnabled(false)
            }
            val renderer = engine.createRenderer()
            val material = Material.Builder().payload(payload, payload.remaining()).build(engine)
            val instance = material.defaultInstance
            instance.setParameter("tint", .38f, .73f, 1f)
            val slices = 96
            val stacks = 48
            val count = (slices + 1) * (stacks + 1)
            val xyz = ByteBuffer.allocateDirect(count * 12).order(ByteOrder.nativeOrder()).asFloatBuffer()
            val faces = ByteBuffer.allocateDirect(stacks * slices * 12).order(ByteOrder.nativeOrder()).asShortBuffer()
            for (j in 0..stacks) {
                val theta = PI * j / stacks
                for (i in 0..slices) {
                    val phi = 2 * PI * i / slices
                    xyz.put((sin(theta)*cos(phi)).toFloat()).put(cos(theta).toFloat()).put((sin(theta)*sin(phi)).toFloat())
                    if (i == slices || j == stacks) continue
                    val a = j * (slices + 1) + i
                    val b = a + slices + 1
                    faces.put(a.toShort()).put((a+1).toShort()).put(b.toShort())
                    faces.put(b.toShort()).put((a+1).toShort()).put((b+1).toShort())
                }
            }
            xyz.rewind()
            faces.rewind()
            val vertices = VertexBuffer.Builder().vertexCount(count).bufferCount(1)
                .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
                .build(engine)
            vertices.setBufferAt(engine, 0, xyz)
            val indices = IndexBuffer.Builder().indexCount(faces.remaining())
                .bufferType(IndexBuffer.Builder.IndexType.USHORT).build(engine)
            indices.setBuffer(engine, faces)
            RenderableManager.Builder(1).boundingBox(Box(0f,0f,0f,1f,1f,1f))
                .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vertices, indices)
                .material(0, instance).culling(false).build(engine, meshId)
            scene.addEntity(meshId)
            if (!renderer.beginFrame(swap, System.nanoTime())) return null
            renderer.render(view)
            renderer.readPixels(0, 0, SIZE, SIZE, Texture.PixelBufferDescriptor(
                pixels, Texture.Format.RGBA, Texture.Type.UBYTE))
            renderer.endFrame()
            engine.flushAndWait()
            engine.destroyView(view)
            engine.destroyScene(scene)
            engine.destroyEntity(meshId)
            engine.destroyCameraComponent(cameraId)
            engine.destroyVertexBuffer(vertices)
            engine.destroyIndexBuffer(indices)
            engine.destroyMaterial(material)
            engine.destroyRenderer(renderer)
            engine.destroySwapChain(swap)
        } finally {
            engine.destroy()
            entities.destroy(meshId)
            entities.destroy(cameraId)
        }
        pixels.rewind()
        if (pixels.getInt((SIZE*SIZE/2 + SIZE/2)*4) == 0) return null
        return Bitmap.createBitmap(SIZE,SIZE,Bitmap.Config.ARGB_8888).apply {
            copyPixelsFromBuffer(pixels)
        }.asImageBitmap()
    }
}
