package com.deskcompanion.coach.pipeline

import androidx.camera.core.Preview
import androidx.lifecycle.LifecycleOwner
import com.deskcompanion.coach.metrics.FrameMetrics
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

sealed interface PipelineStatus {
    data object Idle : PipelineStatus
    data object Starting : PipelineStatus
    data class Running(val fps: Float, val inferenceMs: Long) : PipelineStatus
    data object PermissionDenied : PipelineStatus
    data class ModelMissing(val files: List<String>) : PipelineStatus
    data class CameraUnavailable(val reason: String) : PipelineStatus
    /** Analysis is intentionally off; [thermal] says the phone is too hot. */
    data class Paused(val thermal: Boolean) : PipelineStatus
}

/** Produces numeric [FrameMetrics] from the camera. Nothing image-like ever leaves an implementation. */
interface FrameSource {
    val metrics: Flow<FrameMetrics>
    val status: StateFlow<PipelineStatus>
    fun start(owner: LifecycleOwner)
    fun stop()
    /** Hint from the engine that PERCLOS is rising, so analysis can speed up for a while. */
    fun setDrowsySuspected(value: Boolean)
    /** Skip looking for a phone when its alert is switched off. */
    fun setPhoneDetection(on: Boolean) {}
    /** Show the camera image on screen (null to stop); analysis is unaffected. */
    fun setPreview(provider: Preview.SurfaceProvider?) {}
}
