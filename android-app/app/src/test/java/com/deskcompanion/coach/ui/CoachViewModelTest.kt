package com.deskcompanion.coach.ui

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.deskcompanion.coach.CoachController
import com.deskcompanion.coach.CoachStore
import com.deskcompanion.coach.PcNotifier
import com.deskcompanion.coach.baseline.FailureReason
import com.deskcompanion.coach.engine.CoachState
import com.deskcompanion.coach.frame
import com.deskcompanion.coach.frames
import com.deskcompanion.coach.pipeline.PipelineStatus
import com.deskcompanion.coach.wobble
import com.deskcompanion.focus.alerts.AlertContent
import com.deskcompanion.focus.alerts.AlertSink
import com.deskcompanion.pairing.InMemoryPreferencesDataStore
import com.deskcompanion.testing.FakeFrameSource
import com.deskcompanion.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoachViewModelTest {
    @get:Rule val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private class Env(scope: kotlinx.coroutines.CoroutineScope) {
        val source = FakeFrameSource()
        val sink = object : AlertSink { override fun post(content: AlertContent) {} }
        val pc = object : PcNotifier { override fun notify(title: String, body: String) = false }
        val controller = CoachController(source, CoachStore(InMemoryPreferencesDataStore()), sink, pc, scope) { 0L }.also { it.start() }
        val vm = CoachViewModel(controller)
        val owner = object : LifecycleOwner {
            override val lifecycle: Lifecycle = LifecycleRegistry.createUnsafe(this).also { it.currentState = Lifecycle.State.RESUMED }
        }.also { vm.attach(it) }
    }

    private fun run(block: suspend Env.() -> Unit) = runTest(main.dispatcher) { Env(backgroundScope).block() }

    @Test fun `monitoring defaults to off and switching it on starts the camera`() = run {
        assertFalse(vm.uiState.value.monitoring)
        vm.onMonitoringChange(true)
        assertTrue(vm.uiState.value.monitoring)
        assertTrue(source.running)
    }

    @Test fun `pc notification switch is off by default and follows the user`() = run {
        assertFalse(vm.uiState.value.pcNotify)
        vm.onPcNotifyChange(true)
        assertTrue(vm.uiState.value.pcNotify)
    }

    @Test fun `a refused permission shows the denied state and keeps monitoring off`() = run {
        vm.onPermissionResult(false)
        assertEquals(CoachSetup.PermissionDenied, vm.uiState.value.setup)
        assertFalse(vm.uiState.value.monitoring)
        vm.onPermissionResult(true)
        assertEquals(CoachSetup.Ready, vm.uiState.value.setup)
        assertTrue(vm.uiState.value.monitoring)
    }

    @Test fun `a permission revoked later is reported by the pipeline and shown the same way`() = run {
        source.status.value = PipelineStatus.PermissionDenied
        assertEquals(CoachSetup.PermissionDenied, vm.uiState.value.setup)
    }

    @Test fun `missing models camera trouble and a warm phone each get their own state`() = run {
        source.status.value = PipelineStatus.ModelMissing(listOf("face_landmarker.task"))
        assertEquals(CoachSetup.ModelMissing(listOf("face_landmarker.task")), vm.uiState.value.setup)
        source.status.value = PipelineStatus.CameraUnavailable("in use")
        assertEquals(CoachSetup.CameraUnavailable("in use"), vm.uiState.value.setup)
        source.status.value = PipelineStatus.Paused(thermal = true)
        assertEquals(CoachSetup.PhoneWarm, vm.uiState.value.setup)
        source.status.value = PipelineStatus.Running(4f, 30)
        assertEquals(CoachSetup.Ready, vm.uiState.value.setup)
    }

    @Test fun `calibration shows a guided countdown while capturing`() = run {
        vm.onCalibrate()
        source.emitAll(frames(0, 8_000) { t, i -> frame(t, width = 0.30f + wobble(i, 0.002f)) })
        val c = vm.uiState.value.calibration as CalibrationPanelState.Guiding
        assertEquals(5, c.secondsLeft)
        assertTrue(c.faceVisible)
        assertEquals(0.5f, c.progress, 0.05f)
    }

    @Test fun `a failed calibration explains what to do`() = run {
        vm.onCalibrate()
        source.emitAll(frames(0, 13_500) { t, _ -> frame(t, present = false) })
        val failed = vm.uiState.value.calibration as CalibrationPanelState.Failed
        assertEquals(calibrationFailureText(FailureReason.NoFace), failed.message)
        vm.onCancelCalibration()
        assertNull(vm.uiState.value.calibration)
    }

    @Test fun `every failure reason has distinct helpful text`() {
        val texts = FailureReason.entries.map(::calibrationFailureText)
        assertEquals(texts.size, texts.toSet().size)
        assertTrue(texts.all { it.isNotBlank() && !it.contains('!') })
    }

    @Test fun `the recalibration banner follows the engine suggestion`() {
        val base = com.deskcompanion.coach.CoachUiState()
        assertFalse(base.toScreenState(false).recalibrateSuggested)
        val suggested = base.copy(state = CoachState.Initial.copy(recalibrateSuggested = true))
        assertTrue(suggested.toScreenState(false).recalibrateSuggested)
    }

    @Test fun `snooze and break acknowledgement reach the controller`() = run {
        vm.onSnooze(30)
        assertTrue(vm.uiState.value.snoozed)
        vm.onBreakDone() // must not throw with no frames yet
    }

    @Test fun `forgetting the calibration marks the coach uncalibrated`() = run {
        vm.onMonitoringChange(true)
        vm.onCalibrate()
        source.emitAll(frames(0, 13_250) { t, i -> frame(t, width = 0.30f + wobble(i, 0.002f)) })
        source.emit(frame(13_500))
        assertTrue(vm.uiState.value.calibrated)
        vm.onClearBaseline()
        assertFalse(vm.uiState.value.calibrated)
    }
}
