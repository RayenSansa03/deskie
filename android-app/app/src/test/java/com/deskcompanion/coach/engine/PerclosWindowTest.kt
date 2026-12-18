package com.deskcompanion.coach.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class PerclosWindowTest {
    @Test fun `fraction is the share of closed time`() {
        val w = PerclosWindow()
        (0..40_000 step 250).forEachIndexed { i, t -> w.add(t.toLong(), closed = i % 4 == 0) }
        assertEquals(0.25f, w.fraction(), 0.03f)
    }

    @Test fun `old samples expire`() {
        val w = PerclosWindow()
        (0..30_000 step 250).forEach { w.add(it.toLong(), closed = true) }
        (90_000..150_000 step 250).forEach { w.add(it.toLong(), closed = false) }
        assertEquals(0f, w.fraction(), 0.001f)
    }

    @Test fun `a gap with no samples does not count as closed`() {
        val w = PerclosWindow()
        (0..10_000 step 250).forEach { w.add(it.toLong(), closed = false) }
        // user away for 40 s: nothing added
        (50_000..52_000 step 250).forEach { w.add(it.toLong(), closed = false) }
        assertEquals(0f, w.fraction(), 0.001f)
    }

    @Test fun `span reports how much real time the samples cover`() {
        val w = PerclosWindow()
        (0..20_000 step 250).forEach { w.add(it.toLong(), closed = false) }
        assertEquals(20_000L, w.spanMs)
    }

    @Test fun `empty window is zero`() {
        assertEquals(0f, PerclosWindow().fraction(), 0f)
    }
}
