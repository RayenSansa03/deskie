package com.deskcompanion.coach.pipeline

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.deskcompanion.coach.metrics.FrameMetrics
import com.deskcompanion.coach.metrics.MetricExtractor
import com.deskcompanion.coach.metrics.RawPose
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.objectdetector.ObjectDetector
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import java.util.concurrent.Executors
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Camera -> MediaPipe Face + Pose Landmarker and Object Detector (LIVE_STREAM, CPU) -> [FrameMetrics].
 *
 * Privacy: each analysed frame becomes a Bitmap that lives only for the duration of the `detectAsync` calls
 * (MediaPipe copies the pixels into its own packet) and is then recycled. Only numbers leave this class.
 * Cost: the [DutyCyclePolicy] drops frames before they are converted, so skipped frames cost almost nothing.
 */
class LandmarkerPipeline(private val context: Context) : FrameSource {
    private val _status = MutableStateFlow<PipelineStatus>(PipelineStatus.Idle)
    override val status: StateFlow<PipelineStatus> = _status.asStateFlow()

    private val _metrics = MutableSharedFlow<FrameMetrics>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val metrics: Flow<FrameMetrics> = _metrics

    private val camera = CameraFrameSource(context)
    private val thermalMonitor = ThermalMonitor(context)
    private var thermalExecutor = Executors.newSingleThreadExecutor()
    private var face: FaceLandmarker? = null
    private var pose: PoseLandmarker? = null
    private var objects: ObjectDetector? = null
    private var running = false

    // Written by MediaPipe's callback threads, read by the analyzer thread.
    @Volatile private var latestPose: RawPose? = null
    @Volatile private var latestPoseAt = 0L
    @Volatile private var lastFaceSeenAt = 0L
    @Volatile private var lastPhoneSeenAt: Long? = null
    @Volatile private var drowsySuspected = false
    @Volatile private var lookForPhone = true

    // Analyzer thread only.
    private var lastRunAt = 0L
    private var analysed = 0L
    private var lastLogAt = 0L
    private var fpsEma = 0f
    private var lastResultAt = 0L

    override fun setDrowsySuspected(value: Boolean) {
        drowsySuspected = value
    }

    override fun setPhoneDetection(on: Boolean) {
        lookForPhone = on
    }

    override fun setPreview(provider: Preview.SurfaceProvider?) = camera.setPreview(provider)

    override fun start(owner: LifecycleOwner) {
        if (running) return
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            _status.value = PipelineStatus.PermissionDenied
            return
        }
        val missing = ModelFiles.missing(context)
        if (missing.isNotEmpty()) {
            _status.value = PipelineStatus.ModelMissing(missing)
            return
        }
        _status.value = PipelineStatus.Starting
        try {
            face = createFace()
            pose = createPose()
            objects = createObjects()
        } catch (e: RuntimeException) { // MediaPipe reports an unreadable/incompatible model this way
            Log.w(TAG, "landmarker init failed: ${e.javaClass.simpleName}")
            closeLandmarkers()
            _status.value = PipelineStatus.CameraUnavailable("The pose models could not be loaded")
            return
        }
        running = true
        thermalExecutor = Executors.newSingleThreadExecutor()
        thermalMonitor.start(thermalExecutor)
        camera.start(owner, onFrame = ::analyze, onError = ::onCameraError)
    }

    override fun stop() {
        if (!running) return
        running = false
        camera.stop()
        thermalMonitor.stop()
        thermalExecutor.shutdown()
        closeLandmarkers()
        latestPose = null
        lastPhoneSeenAt = null
        _status.value = PipelineStatus.Idle
    }

    private fun onCameraError(reason: String?) {
        if (reason != null) _status.value = PipelineStatus.CameraUnavailable(reason)
        else if (_status.value is PipelineStatus.CameraUnavailable) _status.value = PipelineStatus.Starting
    }

    private fun analyze(image: ImageProxy) {
        try {
            val now = SystemClock.uptimeMillis()
            val faceRecentlySeen = now - lastFaceSeenAt < FACE_RECENT_MS || lastRunAt == 0L
            val cadence = DutyCyclePolicy.cadence(thermalMonitor.thermal.value, faceRecentlySeen, drowsySuspected)
            val interval = cadence.faceIntervalMs
            if (interval == null) {
                if (_status.value !is PipelineStatus.Paused) _status.value = PipelineStatus.Paused(thermal = true)
                return
            }
            if (now - lastRunAt < interval) return
            lastRunAt = now

            val bitmap = image.toUprightBitmap()
            try {
                val mpImage = BitmapImageBuilder(bitmap).build()
                face?.detectAsync(mpImage, now)
                if (++analysed % cadence.poseEveryNthFace == 0L) {
                    pose?.detectAsync(mpImage, now)
                    if (lookForPhone) objects?.detectAsync(mpImage, now)
                }
            } finally {
                bitmap.recycle()
            }
        } catch (e: RuntimeException) { // a failing frame must never kill the analyzer
            Log.w(TAG, "frame skipped: ${e.javaClass.simpleName}")
        } finally {
            image.close()
        }
    }

    private fun createFace() = FaceLandmarker.createFromOptions(
        context,
        FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(ModelFiles.FACE).build())
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumFaces(1)
            .setOutputFaceBlendshapes(true)
            .setOutputFacialTransformationMatrixes(true)
            .setResultListener { result, input ->
                val at = result.timestampMs()
                val raw = LandmarkAdapter.face(result)
                if (raw != null) lastFaceSeenAt = at
                // Numbers only, to tune the yawn level on a real phone: adb logcat -s CoachPipeline
                raw?.blendshapes?.get("jawOpen")?.takeIf { it >= LOG_JAW_FROM }?.let { Log.d(TAG, "jawOpen=%.2f".format(it)) }
                val metrics = MetricExtractor.extract(at, raw, latestPose, latestPoseAt.takeIf { latestPose != null }, input.width, input.height)
                // A single missed detection must not restart the count, so a sighting lasts a moment.
                val phone = lastPhoneSeenAt?.let { at - it <= PHONE_MEMORY_MS } == true
                _metrics.tryEmit(metrics.copy(phoneVisible = phone))
                reportRunning(at)
            }
            .setErrorListener { Log.w(TAG, "face landmarker: ${it.javaClass.simpleName}") }
            .build(),
    )

    private fun createPose() = PoseLandmarker.createFromOptions(
        context,
        PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(ModelFiles.POSE).build())
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumPoses(1)
            .setResultListener { result, _ ->
                latestPose = LandmarkAdapter.pose(result)
                latestPoseAt = result.timestampMs()
            }
            .setErrorListener { Log.w(TAG, "pose landmarker: ${it.javaClass.simpleName}") }
            .build(),
    )

    private fun createObjects() = ObjectDetector.createFromOptions(
        context,
        ObjectDetector.ObjectDetectorOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(ModelFiles.OBJECTS).build())
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setCategoryAllowlist(listOf("cell phone"))
            .setScoreThreshold(PHONE_SCORE)
            .setMaxResults(1)
            .setResultListener { result, _ ->
                val best = result.detections().firstOrNull()?.categories()?.firstOrNull() ?: return@setResultListener
                lastPhoneSeenAt = result.timestampMs()
                Log.d(TAG, "phone score=%.2f".format(best.score()))
            }
            .setErrorListener { Log.w(TAG, "object detector: ${it.javaClass.simpleName}") }
            .build(),
    )

    private fun reportRunning(frameAt: Long) {
        val now = SystemClock.uptimeMillis()
        val gap = if (lastResultAt == 0L) 0 else now - lastResultAt
        lastResultAt = now
        if (gap > 0) fpsEma = if (fpsEma == 0f) 1000f / gap else 0.8f * fpsEma + 0.2f * (1000f / gap)
        val inference = now - frameAt
        if (_status.value !is PipelineStatus.Running || now - lastLogAt > STATUS_EVERY_MS) {
            _status.value = PipelineStatus.Running(fpsEma, inference)
        }
        if (now - lastLogAt > LOG_EVERY_MS) {
            lastLogAt = now
            Log.d(TAG, "fps=%.1f inferenceMs=%d thermal=%s".format(fpsEma, inference, thermalMonitor.thermal.value))
        }
    }

    private fun closeLandmarkers() {
        face?.close(); face = null
        pose?.close(); pose = null
        objects?.close(); objects = null
    }

    private companion object {
        const val TAG = "CoachPipeline"
        const val FACE_RECENT_MS = 30_000L
        const val STATUS_EVERY_MS = 2_000L
        const val LOG_EVERY_MS = 10_000L
        const val LOG_JAW_FROM = 0.2f
        const val PHONE_SCORE = 0.4f
        const val PHONE_MEMORY_MS = 2_000L
    }
}
