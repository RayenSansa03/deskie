package com.deskcompanion.core.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    @Test
    fun background_is_true_black_for_oled() {
        assertEquals(Color.Black, DeskColors.Background)
        assertEquals(Color.Black, DeskColorScheme.background)
    }

    @Test
    fun primary_text_has_high_contrast_on_background() {
        // WCAG contrast ratio = (L1 + 0.05) / (L2 + 0.05); require AAA (7:1) for 50 cm readability.
        val ratio = (DeskColors.Text.luminance() + 0.05f) / (DeskColors.Background.luminance() + 0.05f)
        assertTrue("contrast was $ratio", ratio >= 7f)
    }

    @Test
    fun body_text_is_large_enough_to_read_from_50cm() {
        assertTrue(DeskTypography.bodyLarge.fontSize.value >= 20f)
        assertTrue(DeskTypography.labelLarge.fontSize.value >= 18f)
    }
}
