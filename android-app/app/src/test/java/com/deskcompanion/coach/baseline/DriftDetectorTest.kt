package com.deskcompanion.coach.baseline

import com.deskcompanion.coach.frame
import com.deskcompanion.coach.frames
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriftDetectorTest {
    private val baseline = CoachBaseline(
        ear = MetricBaseline(0.30f, 0.01f), faceWidth = MetricBaseline(0.30f, 0.005f),
        faceCenterX = 0.5f, faceCenterY = 0.5f, pitchDeg = MetricBaseline(0f, 1f),
        upright = null, shoulderTiltDeg = null, jawOpen = MetricBaseline(0.05f, 0.01f),
    )

    private fun feed(d: DriftDetector, from: Long, to: Long, cx: Float, cy: Float = 0.5f): Boolean {
        var last = false
        frames(from, to, stepMs = 1_000) { t, _ -> frame(t, cx = cx, cy = cy) }.forEach { last = d.update(it) }
        return last
    }

    @Test fun `fires once the whole window sits away from the baseline`() {
        val d = DriftDetector(baseline)
        assertTrue(feed(d, 0, 125_000, cx = 0.72f))
    }

    @Test fun `does not fire before the window is full`() {
        assertFalse(feed(DriftDetector(baseline), 0, 60_000, cx = 0.72f))
    }

    @Test fun `ordinary short head movement does not fire`() {
        val d = DriftDetector(baseline)
        feed(d, 0, 90_000, cx = 0.5f)
        assertFalse(feed(d, 91_000, 120_000, cx = 0.72f))
        assertFalse(feed(d, 121_000, 200_000, cx = 0.5f))
    }

    @Test fun `normal posture never fires`() {
        assertFalse(feed(DriftDetector(baseline), 0, 300_000, cx = 0.52f))
    }

    @Test fun `absent frames are ignored`() {
        val d = DriftDetector(baseline)
        frames(0, 200_000, stepMs = 1_000) { t, _ -> frame(t, present = false) }.forEach { assertFalse(d.update(it)) }
    }
}
