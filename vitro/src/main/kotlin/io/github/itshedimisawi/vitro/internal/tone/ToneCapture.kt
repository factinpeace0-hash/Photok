package io.github.itshedimisawi.vitro.internal.tone

import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Reads a small layer back from the GPU through a renderer and buffer kept between readings.
 *
 * HardwareRenderer.syncAndDraw() is a synchronous native call. Keep all renderer and RenderNode
 * work on a dedicated worker instead of the Compose/UI dispatcher. ImageReader callbacks use a
 * separate worker so the consumer can drain buffers even while a render request is in progress.
 */
@RequiresApi(29)
internal class ToneCapture {

    private var node: RenderNode? = null
    private var renderer: HardwareRenderer? = null
    private var scope: CanvasDrawScope? = null
    private var reader: ImageReader? = null
    private val waiting = AtomicReference<Waiting?>(null)
    private val renderScheduled = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    private class Waiting(val cell: Float, val continuation: CancellableContinuation<BackdropTone?>)

    /** Draws [miniature] and reads it back, or returns null if a capture is already pending. */
    suspend fun read(miniature: GraphicsLayer, cell: Float, density: Density): BackdropTone? {
        val size = miniature.size
        if (size.width <= 0 || size.height <= 0 || released.get()) return null

        return suspendCancellableCoroutine { continuation ->
            val pending = Waiting(cell, continuation)
            if (!renderScheduled.compareAndSet(false, true)) {
                continuation.resume(null)
                return@suspendCancellableCoroutine
            }
            if (!waiting.compareAndSet(null, pending)) {
                renderScheduled.set(false)
                continuation.resume(null)
                return@suspendCancellableCoroutine
            }

            continuation.invokeOnCancellation { waiting.compareAndSet(pending, null) }
            val posted = renderHandler.post {
                try {
                    if (!continuation.isActive || waiting.get() !== pending || released.get()) {
                        waiting.compareAndSet(pending, null)
                        return@post
                    }

                    val renderNode = node ?: RenderNode("VitroTone").also { node = it }
                    val hardwareRenderer = renderer ?: HardwareRenderer().apply {
                        setContentRoot(renderNode)
                        isOpaque = false
                    }.also { renderer = it }
                    val drawScope = scope ?: CanvasDrawScope().also { scope = it }

                    prepare(size, density, hardwareRenderer)
                    renderNode.setPosition(0, 0, size.width, size.height)
                    val canvas = renderNode.beginRecording(size.width, size.height)
                    try {
                        drawScope.draw(density, LayoutDirection.Ltr, Canvas(canvas), size.toSize()) {
                            drawLayer(miniature)
                        }
                    } finally {
                        renderNode.endRecording()
                    }

                    val result = hardwareRenderer.createRenderRequest().syncAndDraw()
                    if (result and (
                            HardwareRenderer.SYNC_FRAME_DROPPED or
                                HardwareRenderer.SYNC_CONTEXT_IS_STOPPED or
                                HardwareRenderer.SYNC_LOST_SURFACE_REWARD_IF_FOUND
                            ) != 0
                    ) {
                        if (waiting.compareAndSet(pending, null) && continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
                } catch (error: Throwable) {
                    if (waiting.compareAndSet(pending, null) && continuation.isActive) {
                        continuation.resumeWithException(error)
                    }
                } finally {
                    renderScheduled.set(false)
                }
            }

            if (!posted) {
                waiting.compareAndSet(pending, null)
                renderScheduled.set(false)
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }

    /** Destruction is serialized behind in-flight renderer work, never run on the UI thread. */
    fun release() {
        if (!released.compareAndSet(false, true)) return
        waiting.getAndSet(null)?.continuation?.cancel()
        renderHandler.post {
            renderer?.destroy()
            renderer = null
            reader?.close()
            reader = null
            node?.discardDisplayList()
            node = null
            scope = null
        }
    }

    private fun prepare(size: IntSize, density: Density, renderer: HardwareRenderer) {
        reader?.let { if (it.width == size.width && it.height == size.height) return }
        reader?.close()
        val usage = HardwareBuffer.USAGE_CPU_READ_OFTEN or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT
        val created = ImageReader.newInstance(size.width, size.height, PixelFormat.RGBA_8888, 2, usage)
        created.setOnImageAvailableListener(::onImage, imageHandler)
        renderer.setSurface(created.surface)
        with(density) { renderer.setLightSourceGeometry(size.width / 2f, 0f, LightZ.toPx(), LightRadius.toPx()) }
        renderer.setLightSourceAlpha(AmbientShadowAlpha, SpotShadowAlpha)
        reader = created
    }

    // Runs on the dedicated image-consumer thread.
    private fun onImage(reader: ImageReader) {
        val image = try {
            reader.acquireLatestImage()
        } catch (_: IllegalStateException) {
            null
        } ?: return
        val pending = waiting.getAndSet(null)
        val tone = try {
            pending?.let {
                val plane = image.planes[0]
                BackdropTone.read(plane.buffer, image.width, image.height, plane.rowStride, it.cell)
            }
        } finally {
            image.close()
        }
        pending?.continuation?.let { if (it.isActive) it.resume(tone) }
    }

    private companion object {
        private val imageHandler: Handler by lazy { Handler(HandlerThread("VitroTone").apply { start() }.looper) }
        private val renderHandler: Handler by lazy { Handler(HandlerThread("VitroToneRender").apply { start() }.looper) }
        val LightZ = 600.dp
        val LightRadius = 800.dp
        const val AmbientShadowAlpha = 0.039f
        const val SpotShadowAlpha = 0.19f
    }
}
