package com.deskcompanion.coach.ui

import androidx.camera.core.Preview
import androidx.compose.runtime.Stable
import com.deskcompanion.coach.engine.PostureStatus
import com.deskcompanion.coach.metrics.Marks
import com.deskcompanion.coach.metrics.P
import com.deskcompanion.coach.CoachUiState
import com.deskcompanion.coach.baseline.CoachConstants
import com.deskcompanion.coach.baseline.FailureReason
import com.deskcompanion.coach.engine.AlertRules
import com.deskcompanion.coach.engine.FatigueLevel
import com.deskcompanion.coach.pipeline.PipelineStatus
import kotlin.math.ceil
import kotlin.math.roundToInt

/** What stands between the user and a working coach, each with its own explanation and fix. */
sealed interface CoachSetup {
    data object Ready : CoachSetup
    data object PermissionDenied : CoachSetup
    data class ModelMissing(val files: List<String>) : CoachSetup
    data class CameraUnavailable(val reason: String) : CoachSetup
    data object PhoneWarm : CoachSetup
}

sealed interface CalibrationPanelState {
    data class Guiding(
        val secondsLeft: Int,
        val progress: Float,
        val faceVisible: Boolean,
        val faceX: Float?,
        val faceY: Float?,
        val faceWidth: Float?,
        val getReadySeconds: Int = 0,
    ) : CalibrationPanelState

    data class Failed(val message: String) : CalibrationPanelState
}

data class CoachScreenState(
    val monitoring: Boolean,
    val pcNotify: Boolean,
    val setup: CoachSetup,
    val calibrated: Boolean,
    val presence: Boolean,
    val postureScore: Int?,
    val fatigue: FatigueLevel,
    val perclosPercent: Int,
    val nextBreakInMs: Long,
    val recalibrateSuggested: Boolean,
    val snoozed: Boolean,
    val calibration: CalibrationPanelState?,
    val posture: PostureStatus = PostureStatus.Unknown,
    val marks: Marks? = null,
    val showPreview: Boolean = true,
    val workedMs: Long = 0,
    val rules: AlertRules = AlertRules(),
)

@Stable
interface CoachActions {
    fun onMonitoringChange(on: Boolean)
    fun onPcNotifyChange(on: Boolean)
    fun onCalibrate()
    fun onCancelCalibration()
    fun onBreakDone()
    fun onSnooze(minutes: Int)
    fun onClearBaseline()
    fun onPermissionResult(granted: Boolean)
    fun onRulesChange(rules: AlertRules) {}
    fun onShowPreviewChange(on: Boolean) {}
    fun onPreview(provider: Preview.SurfaceProvider?) {}
}

fun calibrationFailureText(reason: FailureReason): String = when (reason) {
    FailureReason.NoFace -> "I could not see your face. Check the phone's angle and the light, then try again."
    FailureReason.TooFewFrames -> "Not enough frames were captured. Keep the app open and try again."
    FailureReason.Unstable -> "You moved a lot. Sit still, the way you want to sit, and try again."
}

fun CoachUiState.toScreenState(permissionDenied: Boolean): CoachScreenState {
    val setup = when {
        permissionDenied || status is PipelineStatus.PermissionDenied -> CoachSetup.PermissionDenied
        status is PipelineStatus.ModelMissing -> CoachSetup.ModelMissing(status.files)
        status is PipelineStatus.CameraUnavailable -> CoachSetup.CameraUnavailable(status.reason)
        status is PipelineStatus.Paused -> CoachSetup.PhoneWarm
        else -> CoachSetup.Ready
    }
    val panel = calibration?.let { c ->
        if (c.failure != null) {
            CalibrationPanelState.Failed(calibrationFailureText(c.failure))
        } else {
            val left = ceil((1f - c.progress) * CoachConstants.CALIBRATION_MS / 1000f).roundToInt()
            CalibrationPanelState.Guiding(left, c.progress, c.faceVisible, c.faceX, c.faceY, c.faceWidth, c.getReadySeconds)
        }
    }
    return CoachScreenState(
        monitoring = settings.monitoring,
        pcNotify = settings.pcNotify,
        setup = setup,
        calibrated = state.calibrated,
        presence = state.presence,
        postureScore = state.postureScore,
        fatigue = state.fatigue,
        perclosPercent = (state.perclos * 100).roundToInt(),
        nextBreakInMs = state.nextBreakInMs,
        recalibrateSuggested = state.recalibrateSuggested,
        snoozed = snoozed,
        calibration = panel,
        posture = if (settings.monitoring && setup == CoachSetup.Ready) state.posture else PostureStatus.Unknown,
        marks = marks.takeIf { settings.monitoring && setup == CoachSetup.Ready },
        showPreview = settings.showPreview,
        workedMs = state.workedMs,
        rules = settings.rules,
    )
}

/** Where an image point lands on a mirrored preview that fills the view by cropping around the centre. */
fun mapToPreview(point: P, viewWidth: Float, viewHeight: Float, aspect: Float): Pair<Float, Float> {
    val width = maxOf(viewWidth, viewHeight * aspect)
    val height = width / aspect
    val x = (1f - point.x) * width - (width - viewWidth) / 2f
    val y = point.y * height - (height - viewHeight) / 2f
    return x to y
}
