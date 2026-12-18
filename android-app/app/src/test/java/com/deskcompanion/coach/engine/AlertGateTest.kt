package com.deskcompanion.coach.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertGateTest {
    private val dwell = 25_000L
    private val cooldown = 480_000L

    /** Feeds a constant condition every second from [from] to [to]; returns the times at which it fired. */
    private fun run(g: AlertGate, from: Long, to: Long, active: Boolean, cleared: Boolean = !active): List<Long> =
        (from..to step 1_000).filter { g.update(active, cleared, it) }

    @Test fun `fires once after the dwell and not before`() {
        val g = AlertGate(dwell, cooldown)
        assertFalse(g.update(true, false, 0))
        assertFalse(g.update(true, false, 24_000))
        assertTrue(g.update(true, false, 25_000))
        assertFalse(g.update(true, false, 26_000))
    }

    @Test fun `a brief recovery inside the hysteresis band does not restart the dwell`() {
        val g = AlertGate(dwell, cooldown)
        g.update(true, false, 0)
        // value hovers between trigger and clear level: not active, but not cleared either
        assertFalse(g.update(false, false, 10_000))
        assertTrue(g.update(true, false, 25_000))
    }

    @Test fun `a real recovery resets the dwell`() {
        val g = AlertGate(dwell, cooldown)
        g.update(true, false, 0)
        g.update(false, true, 10_000)
        assertFalse(g.update(true, false, 25_000))
        assertTrue(g.update(true, false, 50_000))
    }

    @Test fun `stays quiet while the condition persists and until clear plus cooldown`() {
        val g = AlertGate(dwell, cooldown)
        assertEquals1(run(g, 0, 2_000_000, active = true))
    }

    @Test fun `fires again only after clearing and the cooldown`() {
        val g = AlertGate(dwell, cooldown)
        assertEquals1(run(g, 0, 60_000, active = true))
        run(g, 61_000, 70_000, active = false)               // cleared, but still cooling down
        assertTrue(run(g, 71_000, 400_000, active = true).isEmpty())
        val again = run(g, 541_000, 700_000, active = true)   // first fire at 25 s, cooldown ends at 505 s
        assertEquals1(again)
    }

    @Test fun `snooze suppresses and then lets a fresh dwell run`() {
        val g = AlertGate(dwell, cooldown)
        g.snooze(100_000)
        assertTrue(run(g, 0, 99_000, active = true).isEmpty())
        val fired = run(g, 100_000, 200_000, active = true)
        assertEquals1(fired)
        assertTrue(fired[0] >= 125_000)
    }

    @Test fun `interrupt drops a pending dwell but keeps the cooldown latch`() {
        val g = AlertGate(dwell, cooldown)
        g.update(true, false, 0)
        g.interrupt()
        assertFalse(g.update(true, false, 30_000))
        assertTrue(g.update(true, false, 55_000))
        g.interrupt()
        assertTrue(run(g, 60_000, 200_000, active = true).isEmpty())
    }

    @Test fun `zero dwell fires on the first active update`() {
        assertTrue(AlertGate(0, cooldown).update(true, false, 5))
    }

    private fun assertEquals1(l: List<Long>) = org.junit.Assert.assertEquals("fired at $l", 1, l.size)
}
