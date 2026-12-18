package com.deskcompanion.coach.engine

/**
 * Time-weighted share of "true" samples over a sliding window (PERCLOS when true = eyes closed). Samples are
 * only added while observable, so absence never counts as closed eyes.
 */
class PerclosWindow(private val windowMs: Long = 60_000) {
    private class S(val t: Long, val flag: Boolean)

    private val samples = ArrayDeque<S>()

    fun add(timestampMs: Long, closed: Boolean) {
        samples.addLast(S(timestampMs, closed))
        while (samples.isNotEmpty() && timestampMs - samples.first().t > windowMs) samples.removeFirst()
    }

    /** Real time covered by the samples currently in the window. */
    val spanMs: Long get() = if (samples.size < 2) 0 else samples.last().t - samples.first().t

    fun fraction(): Float {
        var total = 0L
        var flagged = 0L
        for (i in 0 until samples.size - 1) {
            // A long gap between samples is not evidence of anything: cap what one sample can account for.
            val d = minOf(samples[i + 1].t - samples[i].t, MAX_SAMPLE_MS)
            total += d
            if (samples[i].flag) flagged += d
        }
        return if (total == 0L) 0f else flagged.toFloat() / total
    }

    private companion object {
        const val MAX_SAMPLE_MS = 1_500L
    }
}
