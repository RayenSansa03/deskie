package com.deskcompanion.coach

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.deskcompanion.coach.baseline.FailureReason
import com.deskcompanion.coach.engine.CoachAlertKind
import com.deskcompanion.coach.pipeline.PipelineStatus
import com.deskcompanion.focus.alerts.AlertContent
import com.deskcompanion.focus.alerts.AlertSink
import com.deskcompanion.pairing.InMemoryPreferencesDataStore
import com.deskcompanion.testing.FakeFrameSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CoachControllerTest {
    private class RecordingAlerts : AlertSink {
        val posted = mutableListOf<AlertContent>()
        override fun post(content: AlertContent) { posted += content }
        fun kinds() = posted.filterIsInstance<AlertContent.Coach>().map { it.kind }
    }

    private class RecordingPc(var connected: Boolean = true) : PcNotifier {
        val sent = mutableListOf<Pair<String, String>>()
        override fun notify(title: String, body: String): Boolean {
            if (!connected) return false
            sent += title to body
            return true
        }
    }

    private class Env(scope: kotlinx.coroutines.CoroutineScope) {
        val source = FakeFrameSource()
        val store = CoachStore(InMemoryPreferencesDataStore())
        val alerts = RecordingAlerts()
        val pc = RecordingPc()
        var now = 0L
        val owner = object : LifecycleOwner {
            override val lifecycle: Lifecycle = LifecycleRegistry.createUnsafe(this).also { it.currentState = Lifecycle.State.RESUMED }
        }
        val controller = CoachController(source, store, alerts, pc, scope) { now }.also { it.start(); it.attach(owner) }
    }

    private fun TestScope.env() = Env(backgroundScope)

    private fun good(from: Long, to: Long) = frames(from, to) { t, _ -> frame(t) }
    private fun slouched(from: Long, to: Long) = frames(from, to) { t, _ -> frame(t, upright = 0.55f) }

    private suspend fun Env.calibrate(from: Long = 0): Long {
        controller.startCalibration()
        source.emitAll(frames(from, from + 13_250) { t, i -> frame(t, width = 0.30f + wobble(i, 0.002f)) })
        return from + 13_250
    }

    @Test fun `calibration waits three seconds before capturing`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        e.controller.startCalibration()
        e.source.emitAll(frames(0, 2_750) { t, _ -> frame(t, width = 0.60f) })
        assertEquals(0f, e.controller.ui.value.calibration!!.progress, 0f)
        assertEquals(1, e.controller.ui.value.calibration!!.getReadySeconds)
        e.source.emitAll(frames(3_000, 13_250) { t, i -> frame(t, width = 0.30f + wobble(i, 0.002f)) })
        assertNull(e.controller.ui.value.calibration)
        assertEquals(0.30f, e.store.loadBaseline()!!.faceWidth.median, 0.01f)
    }

    @Test fun `monitoring is off by default and the camera never starts`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        assertEquals(0, e.source.startCount)
        assertFalse(e.controller.ui.value.settings.monitoring)
    }

    @Test fun `switching monitoring on starts the source and off stops it`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        assertTrue(e.source.running)
        e.controller.setMonitoring(false)
        assertFalse(e.source.running)
    }

    @Test fun `without a baseline only a break alert is possible`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        e.source.emitAll(slouched(0, 120_000))
        assertTrue(e.alerts.posted.isEmpty())
        assertFalse(e.controller.ui.value.state.calibrated)
    }

    @Test fun `calibration success stores the baseline and later slouching alerts exactly once`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        val end = e.calibrate()
        assertNotNull(e.store.loadBaseline())
        assertNull(e.controller.ui.value.calibration)
        e.source.emitAll(slouched(end + 250, end + 90_000))
        assertEquals(listOf(CoachAlertKind.Posture), e.alerts.kinds())
    }

    @Test fun `calibration without a face fails and keeps the previous baseline`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        val end = e.calibrate()
        val before = e.store.loadBaseline()
        e.controller.startCalibration()
        e.source.emitAll(frames(end + 250, end + 13_500) { t, _ -> frame(t, present = false) })
        assertEquals(FailureReason.NoFace, e.controller.ui.value.calibration?.failure)
        assertEquals(before, e.store.loadBaseline())
        e.controller.cancelCalibration()
        assertNull(e.controller.ui.value.calibration)
    }

    @Test fun `calibration reports progress and whether a face is visible`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        e.controller.startCalibration()
        e.source.emitAll(frames(0, 8_000) { t, i -> frame(t, width = 0.30f + wobble(i, 0.002f)) })
        val c = e.controller.ui.value.calibration!!
        assertEquals(0.5f, c.progress, 0.05f)
        assertTrue(c.faceVisible)
    }

    @Test fun `starting a calibration turns monitoring on`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.startCalibration()
        assertTrue(e.controller.ui.value.settings.monitoring)
        assertTrue(e.source.running)
    }

    @Test fun `snooze suppresses alerts until it ends`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        val end = e.calibrate()
        e.now = end
        e.controller.snooze(minutes = 1)
        e.source.emitAll(slouched(end + 250, end + 55_000))
        assertTrue(e.alerts.posted.isEmpty())
        e.source.emitAll(slouched(end + 55_250, end + 130_000))
        assertEquals(listOf(CoachAlertKind.Posture), e.alerts.kinds())
    }

    @Test fun `pc notification is sent only when enabled and connected`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        val end = e.calibrate()
        e.source.emitAll(slouched(end + 250, end + 40_000))
        assertTrue(e.pc.sent.isEmpty())
        e.controller.setPcNotify(true)
        e.source.emitAll(good(end + 40_250, end + 700_000))
        e.source.emitAll(slouched(end + 700_250, end + 740_000))
        assertEquals(1, e.pc.sent.size)
        assertEquals("Desk Companion", e.pc.sent[0].first)
        assertEquals(coachAlertText(CoachAlertKind.Posture), e.pc.sent[0].second)
    }

    @Test fun `pc notification failure when disconnected does not break the local alert`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.pc.connected = false
        e.controller.setMonitoring(true)
        e.controller.setPcNotify(true)
        val end = e.calibrate()
        e.source.emitAll(slouched(end + 250, end + 40_000))
        assertEquals(1, e.alerts.kinds().size)
    }

    @Test fun `permission denied status reaches the ui`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.source.status.value = PipelineStatus.PermissionDenied
        assertEquals(PipelineStatus.PermissionDenied, e.controller.ui.value.status)
    }

    @Test fun `clearing the baseline stops judging posture`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        val end = e.calibrate()
        e.controller.clearBaseline()
        assertNull(e.store.loadBaseline())
        e.source.emitAll(slouched(end + 250, end + 90_000))
        assertTrue(e.alerts.posted.isEmpty())
    }

    @Test fun `saved baseline and settings are restored on start`() = runTest(UnconfinedTestDispatcher()) {
        val first = env()
        first.controller.setMonitoring(true)
        first.calibrate()
        val second = Env(backgroundScope).also { } // fresh controller over its own store: nothing restored
        assertFalse(second.controller.ui.value.settings.monitoring)
        val baseline = first.store.loadBaseline()!!
        second.store.saveBaseline(baseline)
        second.store.update(CoachSettings(monitoring = true, pcNotify = false))
        val third = CoachController(second.source, second.store, second.alerts, second.pc, backgroundScope) { 0 }.also { it.start(); it.attach(second.owner) }
        assertTrue(third.ui.value.settings.monitoring)
        assertTrue(second.source.running)
    }

    @Test fun `break acknowledged resets the countdown`() = runTest(UnconfinedTestDispatcher()) {
        val e = env()
        e.controller.setMonitoring(true)
        e.source.emitAll(frames(0, 300_000, stepMs = 1_000) { t, _ -> frame(t) })
        assertTrue(e.controller.ui.value.state.workedMs > 200_000)
        e.now = 300_000
        e.controller.acknowledgeBreak()
        e.source.emit(frame(301_000))
        assertTrue(e.controller.ui.value.state.workedMs < 3_000)
    }
}
