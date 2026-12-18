package com.deskcompanion.coach.metrics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/** Pixel-space helpers: normalized x/y are scaled by the real image size so aspect ratio never skews ratios. */
internal class PixelSpace(val width: Int, val height: Int) {
    fun dist(a: P, b: P): Float = hypot((a.x - b.x) * width, (a.y - b.y) * height)
}

internal fun toDegrees(rad: Float): Float = rad * (180f / PI.toFloat())

/** Eye aspect ratio from the six standard eye landmarks (see [FaceIdx]). */
internal fun eyeAspectRatio(px: PixelSpace, pts: List<P>, idx: IntArray): Float {
    val vertical = px.dist(pts[idx[1]], pts[idx[5]]) + px.dist(pts[idx[2]], pts[idx[4]])
    val horizontal = px.dist(pts[idx[0]], pts[idx[3]])
    return if (horizontal <= 0f) 0f else vertical / (2f * horizontal)
}

/** Magnitude of the angle between the line a-b and horizontal, in degrees (0..90). */
internal fun lineTiltDeg(px: PixelSpace, a: P, b: P): Float {
    val dx = abs((b.x - a.x) * px.width)
    val dy = abs((b.y - a.y) * px.height)
    return toDegrees(atan2(dy, dx))
}

/** MediaPipe delivers the 4x4 face pose matrix as a flat column-major array; [MetricExtractor] reads row-major. */
fun columnMajorToRowMajor(m: FloatArray): FloatArray {
    require(m.size == 16) { "expected a 4x4 matrix, got ${m.size} values" }
    return FloatArray(16) { i -> m[(i % 4) * 4 + i / 4] }
}
