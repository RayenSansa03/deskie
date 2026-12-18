package com.deskcompanion.core.theme

import androidx.compose.ui.graphics.Color

/**
 * The colour the user picks for the whole app. All are light enough to read on black and to carry the dark
 * [DeskColors.OnAccent] text; state colours (good, warning, error) stay the same in every theme.
 */
enum class AppTheme(val accent: Color) {
    Blue(DeskColors.Accent),
    Pink(Color(0xFFFF8FC0)),
    Green(Color(0xFF6EE7A8)),
    Violet(Color(0xFFB69CFF)),
    Orange(Color(0xFFFFA96B)),
    Red(Color(0xFFFF7A7A)),
}
