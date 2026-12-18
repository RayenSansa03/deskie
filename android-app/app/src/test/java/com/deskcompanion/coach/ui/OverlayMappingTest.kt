package com.deskcompanion.coach.ui

import com.deskcompanion.coach.metrics.P
import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayMappingTest {
    @Test fun `points are mirrored like the preview`() {
        val (x, y) = mapToPreview(P(0.25f, 0.5f), viewWidth = 400f, viewHeight = 300f, aspect = 4f / 3f)
        assertEquals(300f, x, 0.01f)
        assertEquals(150f, y, 0.01f)
    }

    @Test fun `a taller view crops the sides around the centre`() {
        val (x, y) = mapToPreview(P(0.5f, 0.25f), viewWidth = 300f, viewHeight = 300f, aspect = 4f / 3f)
        assertEquals(150f, x, 0.01f)
        assertEquals(75f, y, 0.01f)
        assertEquals(350f, mapToPreview(P(0f, 0f), 300f, 300f, 4f / 3f).first, 0.01f)
    }

    @Test fun `a wider view crops top and bottom`() {
        val (_, y) = mapToPreview(P(0.5f, 0f), viewWidth = 400f, viewHeight = 200f, aspect = 4f / 3f)
        assertEquals(-50f, y, 0.01f)
    }
}
