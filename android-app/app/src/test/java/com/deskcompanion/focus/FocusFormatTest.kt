package com.deskcompanion.focus

import org.junit.Assert.assertEquals
import org.junit.Test

class FocusFormatTest {
    @Test
    fun countdown_is_mm_ss_and_rounds_up() {
        assertEquals("25:00", formatCountdown(25 * 60_000L))
        assertEquals("04:59", formatCountdown(4 * 60_000L + 59_000L - 500))
        assertEquals("00:01", formatCountdown(1))
        assertEquals("00:00", formatCountdown(0))
    }
}
