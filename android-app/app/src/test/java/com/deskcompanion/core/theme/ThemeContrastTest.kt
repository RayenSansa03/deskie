package com.deskcompanion.core.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG AA: 4.5:1 for text, 3:1 for icons and state marks, on every surface they can sit on. */
class ThemeContrastTest {
    private val surfaces = listOf(DeskColors.Background, DeskColors.Surface, DeskColors.SurfaceHigh)

    private fun ratio(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test fun `text colours reach 4_5 on every surface`() {
        for (s in surfaces) for (c in listOf(DeskColors.Text, DeskColors.TextMuted, DeskColors.Accent, DeskColors.Bad)) {
            assertTrue("$c on $s = ${ratio(c, s)}", ratio(c, s) >= 4.5f)
        }
    }

    @Test fun `posture states reach 3 on every surface`() {
        for (s in surfaces) for (c in listOf(DeskColors.Good, DeskColors.Warn, DeskColors.Bad)) {
            assertTrue("$c on $s = ${ratio(c, s)}", ratio(c, s) >= 3f)
        }
    }

    @Test fun `text on the accent reaches 4_5`() {
        assertTrue(ratio(DeskColors.OnAccent, DeskColors.Accent) >= 4.5f)
    }
}
