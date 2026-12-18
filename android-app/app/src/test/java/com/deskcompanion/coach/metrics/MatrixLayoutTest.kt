package com.deskcompanion.coach.metrics

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MatrixLayoutTest {
    @Test fun `column major data is transposed into row major`() {
        // element value = 10*row + col, stored column by column
        val columnMajor = FloatArray(16) { i -> (10 * (i % 4) + (i / 4)).toFloat() }
        val rowMajor = columnMajorToRowMajor(columnMajor)
        assertArrayEquals(FloatArray(16) { i -> (10 * (i / 4) + (i % 4)).toFloat() }, rowMajor, 0f)
    }

    @Test fun `a pitch rotation delivered column major still reads as that pitch`() {
        val a = 25f * PI.toFloat() / 180f
        // R = rotation about x: rows [1 0 0], [0 c -s], [0 s c]; MediaPipe hands it over column-major
        val rows = floatArrayOf(1f, 0f, 0f, 0f, 0f, cos(a), -sin(a), 0f, 0f, sin(a), cos(a), 0f, 0f, 0f, 0f, 1f)
        val columnMajor = FloatArray(16) { i -> rows[(i % 4) * 4 + i / 4] }
        val face = RawFace(List(478) { P(0.5f, 0.5f) }, emptyMap(), columnMajorToRowMajor(columnMajor))
        val m = MetricExtractor.extract(0, face, null, null, 640, 480)
        assertEquals(25f, m.pitchDeg!!, 0.01f)
    }

    @Test fun `anything but sixteen values is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { columnMajorToRowMajor(FloatArray(9)) }
    }
}
