package com.deskcompanion.coach.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DutyCyclePolicyTest {
    private fun c(t: Thermal = Thermal.None, face: Boolean = true, drowsy: Boolean = false) =
        DutyCyclePolicy.cadence(t, face, drowsy)

    @Test fun `normal use is four frames a second with pose every fourth face frame`() {
        assertEquals(Cadence(250, 4), c())
        assertEquals(Thermal.None, Thermal.fromPowerManager(0))
        assertEquals(Thermal.None, Thermal.fromPowerManager(1))
    }

    @Test fun `no face for a while drops to one frame a second face only`() {
        assertEquals(Cadence(1_000, Int.MAX_VALUE), c(face = false))
    }

    @Test fun `suspected drowsiness raises the rate to six frames a second`() {
        assertEquals(Cadence(166, 6), c(drowsy = true))
    }

    @Test fun `moderate thermal slows to one frame a second`() {
        assertEquals(Cadence(1_000, 4), c(Thermal.Moderate))
        assertEquals(Cadence(1_000, 4), c(Thermal.Moderate, drowsy = true))
        assertEquals(Thermal.Moderate, Thermal.fromPowerManager(2))
    }

    @Test fun `severe thermal pauses analysis whatever else is going on`() {
        assertNull(c(Thermal.Severe).faceIntervalMs)
        assertNull(c(Thermal.Severe, face = false, drowsy = true).faceIntervalMs)
        assertEquals(Thermal.Severe, Thermal.fromPowerManager(3))
        assertEquals(Thermal.Severe, Thermal.fromPowerManager(6))
    }
}
