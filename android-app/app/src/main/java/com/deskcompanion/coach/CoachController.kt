package com.deskcompanion.coach

import androidx.camera.core.Preview
import androidx.lifecycle.LifecycleOwner
import com.deskcompanion.coach.metrics.Marks
import com.deskcompanion.coach.metrics.P
import com.deskcompanion.coach.baseline.CalibrationResult
import com.deskcompanion.coach.baseline.Calibrator
import com.deskcompanion.coach.baseline.FailureReason
import com.deskcompanion.coach.engine.AlertRules
import com.deskcompanion.coach.engine.CoachAlertKind
import com.deskcompanion.coach.engine.CoachEngine
import com.deskcompanion.coach.engine.CoachEvent
import com.deskcompanion.coach.engine.CoachState
import com.deskcompanion.coach.metrics.FrameMetrics
import com.deskcompanion.coach.pipeline.FrameSource
import com.deskcompanion.coach.pipeline.PipelineStatus
import com.deskcompanion.focus.alerts.AlertContent
import com.deskcompanion.focus.alerts.AlertSink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Guided calibration as the UI sees it. [failure] set means the capture was rejected. */
data class CalibrationUi(
    val progress: Float,
    val failure: FailureReason?,
    val faceVisible: Boolean,
    /** Where the face is in the frame (0..1), so the panel can show a dot instead of any image. */
    val faceX: Float? = null,
    val faceY: Float? = null,
    val faceWidth: Float? = null,
    /** Seconds left to get into position; 0 once frames are being captured. */
    val getReadySeconds: Int = 0,
)

data class CoachUiState(
    val status: PipelineStatus = PipelineStatus.Idle,
    val state: CoachState = CoachState.Initial,
    val calibration: CalibrationUi? = null,
    val settings: CoachSettings = CoachSettings(),
    val snoozed: Boolean = false,
    /** Points of the last analysed frame, for the overlay only; never stored. */
    val marks: Marks? = null,
    /** Frames are arriving, so "no face" really means nobody is there. */
    val watching: Boolean = false,
    /** Centre of the face in the raw picture, 0..1; null when none. */
    val face: P? = null,
)

/**
 * Wires camera frames -> [CoachEngine] -> alerts. Monitoring is opt-in and follows the attached lifecycle;
 * every alert goes to the phone overlay and, if enabled and connected, to the PC as a toast.
 * [clock] must be the same clock the frames are stamped with (uptime millis in production).
 */
class CoachController(
    private val source: FrameSource,
    private val store: CoachStore,
    private val alerts: AlertSink,
    private val pcNotifier: PcNotifier,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) {
    private val lock = Any()
    private val engine = CoachEngine(null)
    private var calibrator: Calibrator? = null
    private var snoozeUntilMs = 0L
    private var captureFromMs = 0L
    @Volatile private var owner: LifecycleOwner? = null

    private val _ui = MutableStateFlow(CoachUiState())
    val ui: StateFlow<CoachUiState> = _ui.asStateFlow()

    /** Begin collecting. Called once, from the DI provider. */
    fun start() {
        scope.launch {
            val baseline = store.loadBaseline()
            synchronized(lock) { engine.setBaseline(baseline) }
            store.settings.collect { settings ->
                synchronized(lock) { engine.setRules(settings.rules) }
                source.setPhoneDetection(settings.rules.phone)
                _ui.update { it.copy(settings = settings) }
                reconcile()
            }
        }
        scope.launch { source.metrics.collect(::onMetrics) }
        scope.launch { source.status.collect { s -> _ui.update { it.copy(status = s) } } }
    }

    /** Where to draw the camera image; null hides it while analysis carries on. */
    fun setPreview(provider: Preview.SurfaceProvider?) = source.setPreview(provider)

    fun setShowPreview(on: Boolean) {
        scope.launch { store.update(_ui.value.settings.copy(showPreview = on)) }
    }

    /** The camera follows this lifecycle (the Activity); it pauses by itself whenever the app is not visible. */
    fun attach(owner: LifecycleOwner) {
        this.owner = owner
        reconcile()
    }

    fun detach(owner: LifecycleOwner) {
        if (this.owner === owner) {
            this.owner = null
            source.stop()
        }
    }

    /** Re-evaluates whether the camera should run, e.g. after the user granted the permission. */
    fun refresh() = reconcile()

    fun setMonitoring(on: Boolean) {
        scope.launch { store.update(_ui.value.settings.copy(monitoring = on)) }
    }

    fun setPcNotify(on: Boolean) {
        scope.launch { store.update(_ui.value.settings.copy(pcNotify = on)) }
    }

    fun setRules(rules: AlertRules) {
        scope.launch { store.update(_ui.value.settings.copy(rules = rules)) }
    }

    fun startCalibration() {
        synchronized(lock) {
            calibrator = Calibrator()
            captureFromMs = clock() + GET_READY_MS
        }
        _ui.update { it.copy(calibration = CalibrationUi(0f, null, false, getReadySeconds = (GET_READY_MS / 1000).toInt())) }
        if (!_ui.value.settings.monitoring) setMonitoring(true)
    }

    fun cancelCalibration() {
        synchronized(lock) { calibrator = null }
        _ui.update { it.copy(calibration = null) }
    }

    fun snooze(minutes: Int) {
        val until = clock() + minutes * 60_000L
        synchronized(lock) {
            snoozeUntilMs = until
            engine.snooze(until)
        }
        _ui.update { it.copy(snoozed = true) }
    }

    fun acknowledgeBreak() = synchronized(lock) { engine.acknowledgeBreak(clock()) }

    fun clearBaseline() {
        synchronized(lock) { engine.setBaseline(null) }
        _ui.update { it.copy(state = it.state.copy(calibrated = false, postureScore = null, recalibrateSuggested = false)) }
        scope.launch { store.clearBaseline() }
    }

    private fun reconcile() {
        val o = owner
        if (_ui.value.settings.monitoring && o != null) {
            source.start(o)
        } else {
            source.stop()
            _ui.update { it.copy(marks = null, watching = false, face = null) }
        }
    }

    private fun onMetrics(m: FrameMetrics) {
        val x = m.faceCenterX
        val y = m.faceCenterY
        val face = if (m.facePresent && x != null && y != null) P(x, y) else null
        _ui.update { it.copy(marks = m.marks, watching = true, face = face) }
        val cal = synchronized(lock) { calibrator }
        if (cal != null) {
            calibrate(cal, m)
            return
        }
        val out = synchronized(lock) { engine.update(m) }
        _ui.update { it.copy(state = out.state, snoozed = clock() < snoozeUntilMs) }
        source.setDrowsySuspected(out.state.perclos > DROWSY_HINT)
        out.events.forEach(::raise)
    }

    private fun calibrate(cal: Calibrator, m: FrameMetrics) {
        // Time to sit back after tapping the button: reaching for the phone must not be part of the baseline.
        val waitMs = synchronized(lock) { captureFromMs } - m.timestampMs
        if (waitMs > 0) {
            val seconds = ((waitMs + 999) / 1000).toInt()
            _ui.update {
                it.copy(calibration = CalibrationUi(0f, null, m.facePresent, m.faceCenterX, m.faceCenterY, m.faceWidth, seconds))
            }
            return
        }
        cal.add(m)
        if (cal.progress < 1f) {
            _ui.update { it.copy(calibration = CalibrationUi(cal.progress, null, m.facePresent, m.faceCenterX, m.faceCenterY, m.faceWidth)) }
            return
        }
        when (val result = cal.result()) {
            is CalibrationResult.Success -> {
                synchronized(lock) {
                    calibrator = null
                    engine.setBaseline(result.baseline)
                }
                _ui.update { it.copy(calibration = null) }
                scope.launch { store.saveBaseline(result.baseline) }
            }
            is CalibrationResult.Failure -> {
                synchronized(lock) { calibrator = null }
                _ui.update { it.copy(calibration = CalibrationUi(1f, result.reason, false)) }
            }
        }
    }

    private fun raise(event: CoachEvent) {
        alerts.post(AlertContent.Coach(event.kind))
        if (_ui.value.settings.pcNotify) pcNotifier.notify(PC_TITLE, coachAlertText(event.kind))
    }

    private companion object {
        const val PC_TITLE = "Desk Companion"
        const val DROWSY_HINT = 0.08f
        const val GET_READY_MS = 3_000L
    }
}
