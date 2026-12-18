package com.deskcompanion.coach.baseline

import com.deskcompanion.coach.metrics.FrameMetrics
import kotlin.math.abs

/**
 * Suggests recalibration when, over a full window, the face sits steadily somewhere else than at calibration
 * (the phone was probably nudged). Medians make brief head movements irrelevant.
 */
class DriftDetector(
    private val baseline: CoachBaseline,
    private val windowMs: Long = CoachConstants.DRIFT_WINDOW_MS,
) {
    private class Sample(val t: Long, val cx: Float, val cy: Float, val w: Float)

    private val window = ArrayDeque<Sample>()

    /** Feed every frame; returns whether recalibration is currently suggested. */
    fun update(m: FrameMetrics): Boolean {
        if (m.facePresent && m.faceCenterX != null && m.faceCenterY != null && m.faceWidth != null) {
            window.addLast(Sample(m.timestampMs, m.faceCenterX, m.faceCenterY, m.faceWidth))
        }
        while (window.isNotEmpty() && m.timestampMs - window.first().t > windowMs) window.removeFirst()
        if (window.size < 2 || window.last().t - window.first().t < windowMs * 0.9f) return false

        val cx = window.map { it.cx }
        val cy = window.map { it.cy }
        val w = window.map { it.w }
        val steady = spread(cx) < STEADY_SPREAD && spread(cy) < STEADY_SPREAD
        if (!steady) return false
        val moved = abs(median(cx) - baseline.faceCenterX) > CoachConstants.DRIFT ||
            abs(median(cy) - baseline.faceCenterY) > CoachConstants.DRIFT
        val resized = abs(median(w) - baseline.faceWidth.median) > baseline.faceWidth.median * CoachConstants.DRIFT * 2
        return moved || resized
    }

    private companion object {
        const val STEADY_SPREAD = 0.05f
    }
}
