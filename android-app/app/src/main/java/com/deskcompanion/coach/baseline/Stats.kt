package com.deskcompanion.coach.baseline

import kotlin.math.abs

fun median(values: List<Float>): Float {
    require(values.isNotEmpty()) { "median of nothing" }
    val s = values.sorted()
    val mid = s.size / 2
    return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2f
}

/** Robust spread: median absolute deviation scaled to match a standard deviation for normal data. */
fun spread(values: List<Float>): Float {
    val m = median(values)
    return median(values.map { abs(it - m) }) * 1.4826f
}

/** Width of the central 90 % of the values (5th to 95th percentile); unlike [spread] it sees two-state wobble. */
fun centralRange(values: List<Float>): Float {
    val s = values.sorted()
    fun at(p: Float) = s[((s.size - 1) * p).toInt()]
    return at(0.95f) - at(0.05f)
}
