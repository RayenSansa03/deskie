package com.deskcompanion.coach.engine

import com.deskcompanion.coach.baseline.CoachConstants

/**
 * 20-20-20 rule: counts time actually spent at the desk and nudges after [nudgeAfterMs]. Time away pauses the
 * count, and being away for [resetAfterAbsenceMs] counts as a real break. A long hole in the frame timestamps
 * (app in the background) is treated as absence, never as work.
 */
class BreakTracker(
    private val nudgeAfterMs: Long = CoachConstants.BREAK_NUDGE_MS,
    private val resetAfterAbsenceMs: Long = CoachConstants.AWAY_RESET_MS,
) {
    var workedMs: Long = 0
        private set
    val nextInMs: Long get() = (nudgeAfterMs - workedMs).coerceAtLeast(0)

    private var lastTs: Long? = null
    private var lastPresent = false
    private var awayMs = 0L

    /** Returns true once each time [nudgeAfterMs] of work has accumulated. */
    fun update(present: Boolean, nowMs: Long): Boolean {
        val prev = lastTs
        val wasPresent = lastPresent
        lastTs = nowMs
        lastPresent = present
        if (prev == null) return false

        val dt = nowMs - prev
        if (present && wasPresent && dt <= MAX_STEP_MS) {
            workedMs += dt
            awayMs = 0
        } else {
            awayMs += dt
            if (awayMs >= resetAfterAbsenceMs) workedMs = 0
        }
        if (workedMs >= nudgeAfterMs) {
            workedMs = 0
            return true
        }
        return false
    }

    fun acknowledge(nowMs: Long) {
        workedMs = 0
        awayMs = 0
        lastTs = nowMs
    }

    private companion object {
        /** A larger step between two present frames is a hole in observation, not continuous work. */
        const val MAX_STEP_MS = 5_000L
    }
}
