package com.deskcompanion.core.theme

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeTest {
    private fun contrast(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Float {
        val (hi, lo) = if (a.luminance() > b.luminance()) a to b else b to a
        return (hi.luminance() + 0.05f) / (lo.luminance() + 0.05f)
    }

    @Test fun blue_stays_the_default_and_matches_the_old_accent() {
        assertEquals(DeskColors.Accent, AppTheme.Blue.accent)
    }

    @Test fun every_accent_reads_on_black_and_carries_readable_text() {
        AppTheme.entries.forEach {
            assertTrue("${it.name} on black", contrast(it.accent, DeskColors.Background) >= 7f)
            assertTrue("${it.name} text", contrast(it.accent, DeskColors.OnAccent) >= 7f)
        }
    }

    @Test fun the_accent_drives_the_main_roles_and_nothing_else_changes() {
        val pink = deskColorScheme(AppTheme.Pink.accent)
        assertEquals(AppTheme.Pink.accent, pink.primary)
        assertEquals(AppTheme.Pink.accent, pink.onSecondaryContainer)
        assertEquals(DeskColors.Background, pink.background)
        assertEquals(DeskColors.Bad, pink.error)
        assertEquals(DeskColors.Warn, pink.secondary)
    }
}
