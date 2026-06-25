package com.navdrishti.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

/**
 * Owns the CameraX use cases for forward-facing, single-frame capture.
 * No continuous streaming — we only [capture] one frame per tap, which saves
 * battery and keeps the UX a simple "tap to scan".
 */
class CameraController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner
) {
    private val executor = Executors.newSingleThreadExecutor()
    private var imageCapture: ImageCapture? = null
    private var provider: ProcessCameraProvider? = null
    private var camera: androidx.camera.core.Camera? = null
    @Volatile private var torchOn = false

    /**
     * Binds camera use cases. [previewView] is optional — a sighted helper can
     * aim, but the app works fine without ever looking at the screen.
     */
    suspend fun bind(previewView: PreviewView?) = suspendCoroutine<Unit> { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val cameraProvider = future.get()
                provider = cameraProvider

                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                imageCapture = capture

                val useCases = mutableListOf<androidx.camera.core.UseCase>(capture)
                if (previewView != null) {
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    useCases.add(preview)
                }

                cameraProvider.unbindAll()
                camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    *useCases.toTypedArray()
                )
                cont.resume(Unit)
            } catch (t: Throwable) {
                cont.resumeWithException(t)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    /** Captures one frame and returns it as an upright, downscaled [Bitmap]. */
    suspend fun capture(): Bitmap = suspendCancellableCoroutine { cont ->
        val capture = imageCapture
            ?: return@suspendCancellableCoroutine cont.resumeWithException(
                IllegalStateException("Camera not bound. Call bind() first.")
            )

        capture.takePicture(
            executor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bitmap = image.toUprightBitmap()
                        cont.resume(downscale(bitmap, MAX_EDGE))
                    } catch (t: Throwable) {
                        cont.resumeWithException(t)
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    cont.resumeWithException(exception)
                }
            }
        )
    }

    /** Enables/disables the torch (flashlight) for low-light capture. No-op if absent. */
    fun setTorch(on: Boolean) {
        val cam = camera ?: return
        if (on == torchOn) return
        if (cam.cameraInfo.hasFlashUnit()) {
            runCatching { cam.cameraControl.enableTorch(on) }
            torchOn = on
        }
    }

    fun release() {
        runCatching { setTorch(false) }
        runCatching { provider?.unbindAll() }
        camera = null
        executor.shutdown()
    }

    private companion object {
        const val MAX_EDGE = 896 // good accuracy/latency trade-off for Gemma 3n vision
    }
}

/** JPEG ImageProxy → rotation-corrected Bitmap. */
private fun ImageProxy.toUprightBitmap(): Bitmap {
    val buffer = planes[0].buffer
    val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
    val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    val rotation = imageInfo.rotationDegrees
    if (rotation == 0) return raw
    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
}

/** Downscale so the longest edge is [maxEdge] px — faster inference, less RAM. */
private fun downscale(src: Bitmap, maxEdge: Int): Bitmap {
    val longest = maxOf(src.width, src.height)
    if (longest <= maxEdge) return src
    val scale = maxEdge.toFloat() / longest
    val w = (src.width * scale).toInt()
    val h = (src.height * scale).toInt()
    return Bitmap.createScaledBitmap(src, w, h, true)
}
