package com.deskcompanion.robot.sensors

import kotlin.math.abs
import kotlin.math.sqrt

private const val GRAVITY = 9.81f

/** A shake is [HITS] hard accelerations within [WINDOW_MS]; one bump on the desk is not. */
class ShakeDetector {
    private val hits = ArrayDeque<Long>()
    private var quietUntil = Long.MIN_VALUE

    fun add(x: Float, y: Float, z: Float, atMs: Long): Boolean {
        if (atMs < quietUntil || abs(sqrt(x * x + y * y + z * z) - GRAVITY) < HARD) return false
        hits.addLast(atMs)
        while (hits.first() < atMs - WINDOW_MS) hits.removeFirst()
        if (hits.size < HITS) return false
        hits.clear()
        quietUntil = atMs + WINDOW_MS
        return true
    }

    private companion object {
        const val HARD = 12f
        const val HITS = 3
        const val WINDOW_MS = 1_000L
    }
}

/** Reports a change only: dark after [HOLD_MS] under [DARK_LUX], light again above [LIGHT_LUX]. */
class DarkDetector {
    private var dark = false
    private var lowSince: Long? = null

    fun add(lux: Float, atMs: Long): Boolean? {
        if (dark) {
            if (lux <= LIGHT_LUX) return null
            dark = false
            return false
        }
        if (lux >= DARK_LUX) {
            lowSince = null
            return null
        }
        val since = lowSince ?: atMs.also { lowSince = it }
        if (atMs - since < HOLD_MS) return null
        dark = true
        lowSince = null
        return true
    }

    private companion object {
        const val DARK_LUX = 10f
        const val LIGHT_LUX = 25f
        const val HOLD_MS = 3_000L
    }
}

/**
 * How far the eyes should slide on screen, -1..1, from the accelerometer's [y] axis (the phone's long side).
 * [reversed] is true for the other landscape rotation. Half of gravity already gives the full slide.
 */
fun tiltX(y: Float, reversed: Boolean): Float = ((if (reversed) -y else y) / (GRAVITY / 2)).coerceIn(-1f, 1f)
