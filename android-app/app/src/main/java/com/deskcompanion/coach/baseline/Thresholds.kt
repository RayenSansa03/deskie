package com.deskcompanion.coach.baseline

import kotlin.math.max
import kotlin.math.min

/** Baseline-relative trigger and clear levels. Spreads are floored so a steady calibration is not a hair trigger. */
class Thresholds(baseline: CoachBaseline) {
    private val k = CoachConstants.K
    private val h = CoachConstants.HYSTERESIS_K

    val earClosed: Float = baseline.ear.median * CoachConstants.EAR_CLOSED_RATIO

    private val uprightSpread = baseline.upright?.let { max(it.spread, CoachConstants.UPRIGHT_SPREAD_FLOOR) }
    val slouchBelow: Float? = baseline.upright?.let { it.median - k * uprightSpread!! }
    val slouchClear: Float? = baseline.upright?.let { it.median - h * uprightSpread!! }

    private val tiltSpread = baseline.shoulderTiltDeg?.let { max(it.spread, CoachConstants.TILT_SPREAD_FLOOR_DEG) }
    val tiltBeyondDeg: Float? = baseline.shoulderTiltDeg?.let { it.median + k * tiltSpread!! }
    val tiltClearDeg: Float? = baseline.shoulderTiltDeg?.let { it.median + h * tiltSpread!! }

    private val widthSpread = max(baseline.faceWidth.spread, baseline.faceWidth.median * CoachConstants.WIDTH_SPREAD_FLOOR_FRACTION)
    val tooCloseAbove: Float = baseline.faceWidth.median + k * widthSpread
    val tooCloseClear: Float = baseline.faceWidth.median + h * widthSpread

    val yawnJaw: Float = min(
        CoachConstants.YAWN_JAW_MAX,
        baseline.jawOpen.median + max(CoachConstants.YAWN_JAW_RISE, k * baseline.jawOpen.spread),
    )
}
