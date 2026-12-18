package com.deskcompanion.robot.eyes

import com.deskcompanion.robot.brain.Expression
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EyeParamsTest {
    @Test fun `every expression stays within drawable limits`() {
        Expression.entries.forEach { e ->
            val p = paramsFor(e)
            listOf(p.left, p.right).forEach {
                assertTrue("$e width", it.width in 0.2f..1.4f)
                assertTrue("$e height", it.height in 0.05f..1.4f)
                assertTrue("$e lids", it.upperLid in 0f..1f && it.lowerLid in 0f..1f)
            }
        }
    }

    @Test fun `faces differ from neutral`() {
        Expression.entries.filter { it != Expression.Neutral && it != Expression.LookAround }.forEach {
            assertNotEquals("$it", paramsFor(Expression.Neutral), paramsFor(it))
        }
    }

    @Test fun `moving between faces starts and ends exactly`() {
        val a = paramsFor(Expression.Neutral)
        val b = paramsFor(Expression.Surprised)
        assertEquals(a.left, lerp(a, b, 0f).left)
        assertEquals(b.left, lerp(a, b, 1f).left)
        assertEquals((a.left.height + b.left.height) / 2, lerp(a, b, 0.5f).left.height, 0.001f)
    }
}
