package com.deskcompanion.coach

import com.deskcompanion.coach.metrics.FrameMetrics

/** Synthetic numeric frames for tests; defaults describe a calm, well-seated user. */
fun frame(
    ts: Long,
    present: Boolean = true,
    ear: Float? = 0.30f,
    jaw: Float? = 0.05f,
    pitch: Float? = 0f,
    width: Float? = 0.30f,
    cx: Float? = 0.5f,
    cy: Float? = 0.5f,
    upright: Float? = 0.85f,
    tilt: Float? = 2f,
    poseAge: Long? = 0L,
) = if (present) {
    FrameMetrics(ts, true, ear, jaw, pitch, width, cx, cy, upright, tilt, poseAge)
} else {
    FrameMetrics(ts, false, null, null, null, null, null, null, upright, tilt, poseAge)
}

/** A frame every [stepMs] from [fromMs] (inclusive) to [toMs] (inclusive); [build] gets (timestamp, index). */
fun frames(fromMs: Long, toMs: Long, stepMs: Long = 250, build: (Long, Int) -> FrameMetrics): List<FrameMetrics> =
    generateSequence(fromMs) { it + stepMs }.takeWhile { it <= toMs }.mapIndexed { i, t -> build(t, i) }.toList()

/** Tiny deterministic wobble so "steady" data still has a non-zero spread. */
fun wobble(i: Int, amp: Float): Float = ((i % 3) - 1) * amp
