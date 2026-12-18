package com.deskcompanion.coach

import com.deskcompanion.coach.engine.CoachAlertKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachAlertCopyTest {
    @Test fun `every alert kind has gentle, non-empty wording`() {
        for (kind in CoachAlertKind.entries) {
            val text = coachAlertText(kind)
            assertTrue("$kind has no text", text.isNotBlank())
            assertFalse("$kind shouts: $text", text.contains('!'))
            assertFalse("$kind blames: $text", Regex("\\b(bad|wrong|lazy|stop)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text))
            assertTrue("$kind too long for a toast", text.length <= 200)
        }
    }

    @Test fun `the break alert states the 20-20-20 rule`() {
        assertEquals("20-20-20: look 20 feet away for 20 seconds.", coachAlertText(CoachAlertKind.Break))
    }

    @Test fun `all kinds have distinct text`() {
        assertEquals(CoachAlertKind.entries.size, CoachAlertKind.entries.map(::coachAlertText).toSet().size)
    }
}
