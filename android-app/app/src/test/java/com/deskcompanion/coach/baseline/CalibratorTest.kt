package com.deskcompanion.coach.baseline

import com.deskcompanion.coach.frame
import com.deskcompanion.coach.frames
import com.deskcompanion.coach.wobble
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibratorTest {
    private fun run(c: Calibrator, from: Long = 0, to: Long = 10_000, build: (Long, Int) -> com.deskcompanion.coach.metrics.FrameMetrics) {
        frames(from, to, build = build).forEach { c.add(it) }
    }

    private fun steady(t: Long, i: Int) = frame(t, width = 0.30f + wobble(i, 0.002f), ear = 0.30f + wobble(i, 0.004f))

    @Test fun `ten seconds of steady frames succeeds with the right medians`() {
        val c = Calibrator()
        run(c, build = ::steady)
        val r = c.result() as CalibrationResult.Success
        assertEquals(0.30f, r.baseline.ear.median, 0.005f)
        assertEquals(0.30f, r.baseline.faceWidth.median, 0.005f)
        assertEquals(0.5f, r.baseline.faceCenterX, 0.001f)
        assertEquals(0.85f, r.baseline.upright!!.median, 0.001f)
        assertTrue(r.baseline.ear.spread > 0f)
        assertEquals(1f, c.progress, 0.001f)
    }

    @Test fun `progress follows elapsed frame time`() {
        val c = Calibrator()
        run(c, to = 5_000, build = ::steady)
        assertEquals(0.5f, c.progress, 0.02f)
    }

    @Test fun `only five seconds is too few frames`() {
        val c = Calibrator()
        run(c, to = 5_000, build = ::steady)
        assertEquals(CalibrationResult.Failure(FailureReason.TooFewFrames), c.result())
    }

    @Test fun `face visible only 40 percent of the time is no face`() {
        val c = Calibrator()
        run(c) { t, i -> if (i % 5 < 2) steady(t, i) else frame(t, present = false) }
        assertEquals(CalibrationResult.Failure(FailureReason.NoFace), c.result())
    }

    @Test fun `no frames at all is too few frames`() {
        assertEquals(CalibrationResult.Failure(FailureReason.TooFewFrames), Calibrator().result())
    }

    @Test fun `wobbling face width is unstable`() {
        val c = Calibrator()
        run(c) { t, i -> frame(t, width = if (i % 2 == 0) 0.22f else 0.40f) }
        assertEquals(CalibrationResult.Failure(FailureReason.Unstable), c.result())
    }

    @Test fun `pose baselines are null when pose is mostly missing`() {
        val c = Calibrator()
        run(c) { t, i -> frame(t, width = 0.30f + wobble(i, 0.002f), upright = if (i % 4 == 0) 0.85f else null, tilt = if (i % 4 == 0) 2f else null) }
        val r = c.result() as CalibrationResult.Success
        assertNull(r.baseline.upright)
        assertNull(r.baseline.shoulderTiltDeg)
    }

    @Test fun `baseline json round trips and an unknown version is rejected`() {
        val c = Calibrator()
        run(c, build = ::steady)
        val b = (c.result() as CalibrationResult.Success).baseline
        assertEquals(b, CoachBaseline.fromJson(b.toJson()))
        val future = Json.parseToJsonElement(b.toJson()).toString().replace("\"version\":1", "\"version\":99")
        assertNull(CoachBaseline.fromJson(future))
        assertNull(CoachBaseline.fromJson("not json"))
        assertNotNull(CoachBaseline.fromJson(b.toJson()))
    }

    @Test fun `median and spread of a simple list`() {
        assertEquals(3f, median(listOf(1f, 3f, 9f)), 0f)
        assertEquals(2.5f, median(listOf(1f, 2f, 3f, 4f)), 0f)
        assertEquals(0f, spread(listOf(5f, 5f, 5f)), 0f)
        assertTrue(spread(listOf(1f, 2f, 3f, 4f, 100f)) < 5f) // robust to the outlier
    }
}
