package com.deskcompanion.robot.sensors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SensorLogicTest {
    @Test fun `resting and a single bump are not a shake`() {
        val shake = ShakeDetector()
        assertEquals(false, shake.add(0f, 0f, 9.8f, 0))
        assertEquals(false, shake.add(25f, 0f, 9.8f, 100))
        assertEquals(false, shake.add(0f, 0f, 9.8f, 200))
    }

    @Test fun `three hard moves within a second are one shake`() {
        val shake = ShakeDetector()
        val hits = (0..5).map { shake.add(if (it % 2 == 0) 25f else -25f, 0f, 9.8f, it * 150L) }
        assertEquals(1, hits.count { it })
    }

    @Test fun `hard moves spread over time are not a shake`() {
        val shake = ShakeDetector()
        assertEquals(0, (0..5).count { shake.add(25f, 0f, 9.8f, it * 900L) })
    }

    @Test fun `darkness needs a while and has a gap before light returns`() {
        val dark = DarkDetector()
        assertNull(dark.add(3f, 0))
        assertNull(dark.add(3f, 2_000))
        assertEquals(true, dark.add(3f, 3_100))
        assertNull("between the two thresholds nothing changes", dark.add(18f, 4_000))
        assertEquals(false, dark.add(60f, 5_000))
    }

    @Test fun `a short shadow is not darkness`() {
        val dark = DarkDetector()
        dark.add(3f, 0)
        dark.add(60f, 1_000)
        assertNull(dark.add(3f, 3_500))
    }

    @Test fun `tilt follows gravity in both landscape directions`() {
        assertEquals(0f, tiltX(0f, reversed = false), 0.001f)
        assertEquals(1f, tiltX(9.8f, reversed = false), 0.001f)
        assertEquals(-1f, tiltX(9.8f, reversed = true), 0.001f)
        assertEquals(0.5f, tiltX(2.45f, reversed = false), 0.001f)
    }
}
