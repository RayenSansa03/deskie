package com.deskcompanion.core.theme

import androidx.compose.ui.graphics.Color

/** "Console" palette: true black (OLED pixels off), two grey surfaces, one ice-blue accent. */
object DeskColors {
    val Background = Color.Black
    val Surface = Color(0xFF15181D)
    val SurfaceHigh = Color(0xFF222730)
    val Text = Color(0xFFEEF1F5)
    val TextMuted = Color(0xFF9AA3AF)
    val Accent = Color(0xFF8AB4FF)
    val OnAccent = Color(0xFF00142E)

    // Reserved for state (posture, connection, errors); never used as decoration.
    val Good = Color(0xFF4ADE80)
    val Warn = Color(0xFFFBBF24)
    val Bad = Color(0xFFFF6B6B)

    // A warm colour for the robot's eyes, besides the theme colours and the text colour.
    val EyeAmber = Color(0xFFFFC861)
}
