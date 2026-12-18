package com.deskcompanion.coach.pipeline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Front camera for analysis (newest frame wins) plus an optional on-screen preview. Nothing is recorded,
 * stored or sent. The frame handler must close the [ImageProxy].
 */
internal class CameraFrameSource(private val context: Context) {
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var executor: ExecutorService? = null
    private var preview: Preview? = null
    private var surfaceProvider: Preview.SurfaceProvider? = null

    /** Main thread only. Without a provider the preview produces no frames. */
    fun setPreview(provider: Preview.SurfaceProvider?) {
        surfaceProvider = provider
        preview?.surfaceProvider = provider
    }

    /** Bumped by every start and stop, so a camera-provider callback that arrives after a stop binds nothing. */
    private var generation = 0

    /** Must be called on the main thread. [onError] gets a short human-readable reason. */
    fun start(owner: LifecycleOwner, onFrame: (ImageProxy) -> Unit, onError: (String?) -> Unit) {
        val mine = ++generation
        val exec = Executors.newSingleThreadExecutor().also { executor = it }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (mine != generation) return@addListener // stopped (or restarted) while the provider was loading
            try {
                val cameraProvider = future.get().also { provider = it }
                val useCase = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                    .also { it.setAnalyzer(exec, onFrame) }
                analysis = useCase
                val view = Preview.Builder().build().also { it.surfaceProvider = surfaceProvider }
                preview = view
                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, view, useCase)
                watchState(camera, owner, onError)
            } catch (e: IllegalArgumentException) { // no front camera
                onError("No front camera found")
            } catch (e: IllegalStateException) { // camera in use / lifecycle already destroyed
                onError("The camera is not available")
            } catch (e: java.util.concurrent.ExecutionException) {
                onError("The camera could not be opened")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun watchState(camera: Camera, owner: LifecycleOwner, onError: (String?) -> Unit) {
        camera.cameraInfo.cameraState.observe(owner) { state ->
            when {
                state.error != null -> onError("The camera is in use by another app or unavailable")
                state.type == CameraState.Type.OPEN -> onError(null)
            }
        }
    }

    fun stop() {
        generation++
        analysis?.clearAnalyzer()
        provider?.unbindAll()
        analysis = null
        preview = null
        executor?.shutdown()
        executor = null
    }
}

/** Upright (rotation applied) copy of the frame. Not mirrored: blendshape left/right stay the user's own. */
internal fun ImageProxy.toUprightBitmap(): Bitmap {
    val raw = toBitmap()
    val rotation = imageInfo.rotationDegrees
    if (rotation == 0) return raw
    val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    if (upright !== raw) raw.recycle()
    return upright
}
