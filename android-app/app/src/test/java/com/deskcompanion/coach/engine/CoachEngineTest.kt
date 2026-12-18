package com.deskcompanion.coach.engine

import com.deskcompanion.coach.baseline.CoachBaseline
import com.deskcompanion.coach.baseline.MetricBaseline
import com.deskcompanion.coach.frame
import com.deskcompanion.coach.frames
import com.deskcompanion.coach.metrics.FrameMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachEngineTest {
    private fun near(e: Long, a: Long, tol: Long) = assertTrue("expected $e within $tol, was $a", kotlin.math.abs(e - a) <= tol)

    private val baseline = CoachBaseline(
        ear = MetricBaseline(0.30f, 0.01f), faceWidth = MetricBaseline(0.30f, 0.005f),
        faceCenterX = 0.5f, faceCenterY = 0.5f, pitchDeg = MetricBaseline(0f, 1f),
        upright = MetricBaseline(0.85f, 0.02f), shoulderTiltDeg = MetricBaseline(2f, 1f),
        jawOpen = MetricBaseline(0.05f, 0.01f),
    )

    private class Run(val engine: CoachEngine) {
        val events = mutableListOf<CoachEvent>()
        var last: CoachState? = null
        fun feed(list: List<FrameMetrics>) = list.forEach { m ->
            val out = engine.update(m)
            events += out.events
            last = out.state
        }
        fun kinds(kind: CoachAlertKind) = events.filter { it.kind == kind }
    }

    private fun run(b: CoachBaseline? = baseline) = Run(CoachEngine(b))
    private fun good(from: Long, to: Long) = frames(from, to) { t, _ -> frame(t) }
    private fun slouched(from: Long, to: Long) = frames(from, to) { t, _ -> frame(t, upright = 0.60f) }

    @Test fun `posture state goes from good to warning to bad`() {
        val r = run(); r.feed(good(0, 5_000))
        assertEquals(PostureStatus.Good, r.last!!.posture)
        r.feed(slouched(5_250, 8_000))
        assertEquals(PostureStatus.Warning, r.last!!.posture)
        r.feed(slouched(8_250, 16_000))
        assertEquals(PostureStatus.Bad, r.last!!.posture)
        r.feed(good(16_250, 18_000))
        assertEquals(PostureStatus.Good, r.last!!.posture)
    }

    @Test fun `posture state is unknown without a baseline or without a face`() {
        val uncalibrated = run(null); uncalibrated.feed(good(0, 1_000))
        assertEquals(PostureStatus.Unknown, uncalibrated.last!!.posture)
        val r = run(); r.feed(good(0, 1_000)); r.feed(listOf(frame(1_250, present = false)))
        assertEquals(PostureStatus.Unknown, r.last!!.posture)
    }

    @Test fun `steady posture produces no events`() {
        val r = run(); r.feed(good(0, 120_000))
        assertTrue(r.events.isEmpty())
        assertEquals(100, r.last!!.postureScore)
        assertEquals(FatigueLevel.Alert, r.last!!.fatigue)
        assertTrue(r.last!!.presence)
    }

    @Test fun `a long slouch yields exactly one posture event after the dwell`() {
        val r = run()
        r.feed(good(0, 10_000)); r.feed(slouched(10_250, 400_000))
        val posture = r.kinds(CoachAlertKind.Posture)
        assertEquals(1, posture.size)
        assertTrue("fired at ${posture[0].atMs}", posture[0].atMs in 19_000..22_000)
        assertTrue(r.last!!.postureScore!! < 100)
    }

    @Test fun `slouching again inside the cooldown stays quiet`() {
        val r = run()
        r.feed(slouched(0, 15_000)); r.feed(good(15_250, 40_000)); r.feed(slouched(40_250, 65_000))
        assertEquals(1, r.kinds(CoachAlertKind.Posture).size)
    }

    @Test fun `slouching again after the cooldown alerts again`() {
        val r = run()
        r.feed(slouched(0, 40_000)); r.feed(good(40_250, 600_000)); r.feed(slouched(600_250, 650_000))
        assertEquals(2, r.kinds(CoachAlertKind.Posture).size)
    }

    @Test fun `shoulder tilt beyond the limit raises a posture event`() {
        val r = run()
        r.feed(frames(0, 40_000) { t, _ -> frame(t, tilt = 15f) })
        assertEquals(1, r.kinds(CoachAlertKind.Posture).size)
    }

    @Test fun `leaning toward the screen raises a too close event`() {
        val r = run()
        r.feed(frames(0, 40_000) { t, _ -> frame(t, width = 0.36f) })
        assertEquals(1, r.kinds(CoachAlertKind.TooClose).size)
    }

    @Test fun `stale pose data never triggers posture`() {
        val r = run()
        r.feed(frames(0, 120_000) { t, _ -> frame(t, upright = 0.5f, poseAge = 5_000) })
        assertTrue(r.kinds(CoachAlertKind.Posture).isEmpty())
    }

    @Test fun `drowsy eyes raise one drowsy event and the fatigue state`() {
        val r = run()
        // 3 of every 8 frames closed => ~37 % PERCLOS
        r.feed(frames(0, 120_000) { t, i -> frame(t, ear = if (i % 8 < 3) 0.05f else 0.30f) })
        assertEquals(1, r.kinds(CoachAlertKind.Drowsy).size)
        assertEquals(FatigueLevel.Drowsy, r.last!!.fatigue)
        assertTrue(r.last!!.perclos > 0.15f)
    }

    @Test fun `normal blinking is not drowsiness`() {
        val r = run()
        r.feed(frames(0, 180_000) { t, i -> frame(t, ear = if (i % 20 == 0) 0.05f else 0.30f) })
        assertTrue(r.kinds(CoachAlertKind.Drowsy).isEmpty())
    }

    @Test fun `only a yawn held for one and a half seconds fires`() {
        val r = run()
        r.feed(good(0, 10_000))
        r.feed(frames(10_250, 11_000) { t, _ -> frame(t, jaw = 0.9f) })   // 1 s
        r.feed(good(11_250, 20_000))
        assertTrue(r.kinds(CoachAlertKind.Yawn).isEmpty())
        r.feed(frames(20_250, 22_500) { t, _ -> frame(t, jaw = 0.9f) })   // 2.25 s
        assertEquals(1, r.kinds(CoachAlertKind.Yawn).size)
    }

    @Test fun `a moderate yawn well above the resting jaw fires`() {
        val r = run()
        r.feed(good(0, 10_000))
        r.feed(frames(10_250, 12_500) { t, _ -> frame(t, jaw = 0.5f) })
        assertEquals(1, r.kinds(CoachAlertKind.Yawn).size)
    }

    @Test fun `talking does not count as a yawn`() {
        val r = run()
        r.feed(frames(0, 60_000) { t, i -> frame(t, jaw = if (i % 4 == 0) 0.05f else 0.3f) })
        assertTrue(r.kinds(CoachAlertKind.Yawn).isEmpty())
    }

    @Test fun `absence raises nothing and shows presence false`() {
        val r = run()
        r.feed(good(0, 30_000)); r.feed(frames(30_250, 210_000) { t, _ -> frame(t, present = false) })
        assertTrue(r.events.isEmpty())
        assertFalse(r.last!!.presence)
        r.feed(good(210_250, 260_000))
        assertTrue(r.events.isEmpty())
        assertTrue(r.last!!.presence)
    }

    @Test fun `absence restarts a pending posture dwell`() {
        val r = run()
        r.feed(slouched(0, 8_000))
        r.feed(frames(20_250, 200_000) { t, _ -> frame(t, present = false) })
        r.feed(slouched(200_250, 208_000))
        assertTrue(r.events.isEmpty())
        r.feed(slouched(208_250, 215_000))
        assertEquals(1, r.kinds(CoachAlertKind.Posture).size)
    }

    @Test fun `without a baseline there are no posture or fatigue events`() {
        val r = run(null)
        r.feed(slouched(0, 120_000))
        r.feed(frames(120_250, 240_000) { t, i -> frame(t, ear = if (i % 8 < 3) 0.05f else 0.30f, jaw = 0.9f) })
        assertTrue(r.events.isEmpty())
        assertFalse(r.last!!.calibrated)
        assertNull(r.last!!.postureScore)
    }

    @Test fun `snooze suppresses events until it ends`() {
        val r = run()
        r.engine.snooze(100_000)
        r.feed(slouched(0, 99_000))
        assertTrue(r.events.isEmpty())
        r.feed(slouched(99_250, 160_000))
        assertEquals(1, r.kinds(CoachAlertKind.Posture).size)
    }

    @Test fun `setting a new baseline resets state`() {
        val r = run()
        r.feed(slouched(0, 40_000))
        r.engine.setBaseline(baseline)
        r.feed(slouched(40_250, 49_000))
        assertEquals(1, r.kinds(CoachAlertKind.Posture).size) // dwell restarted, not yet fired again
    }

    @Test fun `camera drift suggests recalibration`() {
        val r = run()
        r.feed(frames(0, 130_000, stepMs = 1_000) { t, _ -> frame(t, cx = 0.75f) })
        assertTrue(r.last!!.recalibrateSuggested)
    }

    @Test fun `twenty minutes at the desk raises one break event even without a baseline`() {
        val r = run(null)
        r.feed(frames(0, 21 * 60_000L, stepMs = 1_000) { t, _ -> frame(t) })
        assertEquals(1, r.kinds(CoachAlertKind.Break).size)
    }

    @Test fun `next break countdown follows worked time and acknowledging resets it`() {
        val r = run()
        r.feed(frames(0, 300_000, stepMs = 1_000) { t, _ -> frame(t) })
        near(300_000L, r.last!!.workedMs, 2_000)
        near(15 * 60_000L, r.last!!.nextBreakInMs, 2_000)
        r.engine.acknowledgeBreak(300_000)
        r.feed(listOf(frame(301_000)))
        assertTrue(r.last!!.workedMs < 2_000)
    }

    @Test fun `break nudges ignore snooze`() {
        val r = run()
        r.engine.snooze(Long.MAX_VALUE)
        r.feed(frames(0, 21 * 60_000L, stepMs = 1_000) { t, _ -> frame(t) })
        assertEquals(1, r.kinds(CoachAlertKind.Break).size)
    }

    @Test fun `posture alerts after ten seconds`() {
        val r = run()
        r.feed(good(0, 5_000)); r.feed(slouched(5_250, 20_000))
        near(15_250, r.kinds(CoachAlertKind.Posture).single().atMs, 500)
    }

    @Test fun `eyes shut for two seconds alert but a blink does not`() {
        val r = run()
        r.feed(good(0, 5_000)); r.feed(frames(5_250, 5_750) { t, _ -> frame(t, ear = 0.10f) }); r.feed(good(6_000, 10_000))
        assertTrue(r.kinds(CoachAlertKind.EyesClosed).isEmpty())
        r.feed(frames(10_250, 13_000) { t, _ -> frame(t, ear = 0.10f) })
        near(12_250, r.kinds(CoachAlertKind.EyesClosed).single().atMs, 250)
    }

    @Test fun `a phone held for three seconds alerts even before calibration`() {
        val r = run(null)
        r.feed(frames(0, 2_000) { t, _ -> frame(t).copy(phoneVisible = true) }); r.feed(good(2_250, 5_000))
        assertTrue(r.kinds(CoachAlertKind.Phone).isEmpty())
        r.feed(frames(5_250, 9_000) { t, _ -> frame(t).copy(phoneVisible = true) })
        near(8_250, r.kinds(CoachAlertKind.Phone).single().atMs, 250)
    }

    @Test fun `an alert can come back after one minute`() {
        val r = run()
        r.feed(slouched(0, 15_000)); r.feed(good(15_250, 75_000)); r.feed(slouched(75_250, 90_000))
        assertEquals(2, r.kinds(CoachAlertKind.Posture).size)
    }

    @Test fun `a switched off alert stays silent`() {
        val r = run(); r.engine.setRules(AlertRules(posture = false))
        r.feed(slouched(0, 40_000))
        assertTrue(r.events.isEmpty())
    }

    @Test fun `the chosen delay is used`() {
        val r = run(); r.engine.setRules(AlertRules(postureSeconds = 30))
        r.feed(slouched(0, 29_000))
        assertTrue(r.events.isEmpty())
        r.feed(slouched(29_250, 31_000))
        assertEquals(1, r.kinds(CoachAlertKind.Posture).size)
    }

    @Test fun `the chosen repeat interval is used`() {
        val r = run(); r.engine.setRules(AlertRules(repeatMinutes = 3))
        r.feed(slouched(0, 15_000)); r.feed(good(15_250, 75_000)); r.feed(slouched(75_250, 90_000))
        assertEquals(1, r.kinds(CoachAlertKind.Posture).size)
    }
}
