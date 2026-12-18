package com.deskcompanion.coach.engine

/**
 * Decides when a continuously-true condition deserves ONE alert: it must hold for [dwellMs], after which the
 * gate stays latched until the condition has cleared and [cooldownMs] has passed. Time only arrives as arguments.
 */
class AlertGate(private val dwellMs: Long, private val cooldownMs: Long) {
    private var pendingSince: Long? = null
    private var latched = false
    private var firedAt = 0L
    private var clearedSinceFire = false
    private var snoozeUntil = 0L

    /**
     * @param active the condition is currently violated (callers apply their own trigger level)
     * @param cleared the condition is back inside the hysteresis band, i.e. definitely over
     */
    fun update(active: Boolean, cleared: Boolean, nowMs: Long): Boolean {
        if (nowMs < snoozeUntil) {
            pendingSince = null
            return false
        }
        if (latched) {
            if (cleared) clearedSinceFire = true
            if (clearedSinceFire && nowMs - firedAt >= cooldownMs) latched = false else return false
        }
        val since = pendingSince
        if (since == null) {
            if (!active) return false
            pendingSince = nowMs
        } else if (!active && cleared) {
            pendingSince = null
            return false
        }
        if (nowMs - pendingSince!! >= dwellMs) {
            latched = true
            clearedSinceFire = false
            firedAt = nowMs
            pendingSince = null
            return true
        }
        return false
    }

    fun snooze(untilMs: Long) {
        snoozeUntil = untilMs
    }

    /** Observation was lost (user away, stale data): forget a half-finished dwell, keep the latch. */
    fun interrupt() {
        pendingSince = null
    }
}
