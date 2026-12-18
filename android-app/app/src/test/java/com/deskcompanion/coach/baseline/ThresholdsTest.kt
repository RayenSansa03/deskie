package com.deskcompanion.coach.baseline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThresholdsTest {
    private fun baseline(spread: Float = 0f, upright: MetricBaseline? = MetricBaseline(0.85f, spread)) = CoachBaseline(
        ear = MetricBaseline(0.30f, spread), faceWidth = MetricBaseline(0.30f, spread),
        faceCenterX = 0.5f, faceCenterY = 0.5f, pitchDeg = MetricBaseline(0f, spread),
        upright = upright, shoulderTiltDeg = MetricBaseline(2f, spread), jawOpen = MetricBaseline(0.05f, spread),
    )

    @Test fun `a perfectly steady baseline still has non zero margins`() {
        val t = Thresholds(baseline(spread = 0f))
        assertTrue(t.slouchBelow!! < 0.85f)
        assertTrue(t.tooCloseAbove > 0.30f)
        assertTrue(t.tiltBeyondDeg!! > 2f)
    }

    @Test fun `hysteresis clear levels sit between baseline and trigger`() {
        val t = Thresholds(baseline(spread = 0.02f))
        assertTrue(t.slouchClear!! > t.slouchBelow!!)
        assertTrue(t.slouchClear!! < 0.85f)
        assertTrue(t.tooCloseClear < t.tooCloseAbove)
        assertTrue(t.tooCloseClear > 0.30f)
        assertTrue(t.tiltClearDeg!! < t.tiltBeyondDeg!!)
    }

    @Test fun `eyes count as closed below seventy percent of the baseline EAR`() {
        assertEquals(0.21f, Thresholds(baseline()).earClosed, 0.001f)
    }

    @Test fun `no pose baseline means no slouch or tilt thresholds`() {
        val t = Thresholds(baseline().copy(upright = null, shoulderTiltDeg = null))
        assertNull(t.slouchBelow); assertNull(t.slouchClear); assertNull(t.tiltBeyondDeg)
    }

    private fun yawnJaw(rest: Float, spread: Float) =
        Thresholds(baseline().copy(jawOpen = MetricBaseline(rest, spread))).yawnJaw

    @Test fun `yawn jaw level follows the resting jaw`() {
        assertEquals(0.40f, yawnJaw(rest = 0.05f, spread = 0.01f), 0.001f)
        assertEquals(0.50f, yawnJaw(rest = 0.15f, spread = 0.01f), 0.001f)
    }

    @Test fun `yawn jaw level never exceeds the ceiling`() {
        assertEquals(CoachConstants.YAWN_JAW_MAX, yawnJaw(rest = 0.40f, spread = 0.01f), 0.001f)
        assertEquals(CoachConstants.YAWN_JAW_MAX, yawnJaw(rest = 0.05f, spread = 0.30f), 0.001f)
    }
}
