package com.deskcompanion.coach.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakTrackerTest {
    private fun near(e: Long, a: Long, tol: Long) = assertTrue("expected $e within $tol, was $a", kotlin.math.abs(e - a) <= tol)

    private val min = 60_000L

    /** One update per second from [from] to [to]; returns the number of nudges. */
    private fun run(b: BreakTracker, from: Long, to: Long, present: Boolean): Int =
        (from..to step 1_000).count { b.update(present, it) }

    @Test fun `twenty minutes of presence gives exactly one nudge`() {
        val b = BreakTracker()
        assertEquals(1, run(b, 0, 21 * min, present = true))
    }

    @Test fun `after a nudge the next one is twenty more minutes away`() {
        val b = BreakTracker()
        run(b, 0, 21 * min, present = true)
        assertTrue(b.nextInMs in 18 * min..20 * min)
        assertEquals(1, run(b, 21 * min + 1_000, 41 * min + 2_000, present = true))
    }

    @Test fun `a short absence pauses the counter without resetting it`() {
        val b = BreakTracker()
        run(b, 0, 10 * min, present = true)
        near(10 * min, b.workedMs, 2_000)
        run(b, 10 * min + 1_000, 12 * min, present = false)
        run(b, 12 * min + 1_000, 14 * min, present = true)
        near(12 * min, b.workedMs, 3_000)
    }

    @Test fun `an absence longer than five minutes resets the counter`() {
        val b = BreakTracker()
        run(b, 0, 10 * min, present = true)
        run(b, 10 * min + 1_000, 16 * min + 1_000, present = false)
        run(b, 16 * min + 2_000, 16 * min + 6_000, present = true)
        assertTrue("worked ${b.workedMs}", b.workedMs < 10_000)
    }

    @Test fun `acknowledging a break resets the counter`() {
        val b = BreakTracker()
        run(b, 0, 10 * min, present = true)
        b.acknowledge(10 * min)
        assertEquals(0L, b.workedMs)
        assertEquals(20 * min, b.nextInMs)
    }

    @Test fun `a long gap between frames counts as absence not work`() {
        val b = BreakTracker()
        b.update(true, 0)
        b.update(true, 1_000)
        b.update(true, 11 * min)
        assertTrue("worked ${b.workedMs}", b.workedMs < 2_000)
        b.update(true, 11 * min + 1_000)
        assertTrue(b.workedMs < 3_000)
    }

    @Test fun `no work is counted while absent`() {
        val b = BreakTracker()
        assertEquals(0, run(b, 0, 30 * min, present = false))
        assertEquals(0L, b.workedMs)
    }
}
