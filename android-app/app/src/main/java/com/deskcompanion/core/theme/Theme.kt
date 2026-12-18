package com.deskcompanion.core.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color

/** Every role is set, so no Material default (purple) can leak into a component. [accent] is the user's theme colour. */
internal fun deskColorScheme(accent: Color) = with(DeskColors) {
    darkColorScheme(
        primary = accent, onPrimary = OnAccent, primaryContainer = SurfaceHigh, onPrimaryContainer = Text,
        inversePrimary = accent,
        secondary = Warn, onSecondary = OnAccent, secondaryContainer = SurfaceHigh, onSecondaryContainer = accent,
        tertiary = Good, onTertiary = OnAccent, tertiaryContainer = SurfaceHigh, onTertiaryContainer = Text,
        background = Background, onBackground = Text,
        surface = Background, onSurface = Text, surfaceVariant = SurfaceHigh, onSurfaceVariant = TextMuted,
        surfaceTint = Surface, inverseSurface = Text, inverseOnSurface = Background,
        surfaceBright = SurfaceHigh, surfaceDim = Background,
        surfaceContainerLowest = Background, surfaceContainerLow = Surface, surfaceContainer = Surface,
        surfaceContainerHigh = SurfaceHigh, surfaceContainerHighest = Surface,
        error = Bad, onError = OnAccent, errorContainer = SurfaceHigh, onErrorContainer = Text,
        outline = TextMuted, outlineVariant = SurfaceHigh, scrim = Background,
    )
}

internal val DeskColorScheme = deskColorScheme(DeskColors.Accent)

/** Two radii: keys and chips are tight, cards are a step softer. */
private val DeskShapes = Shapes(
    extraSmall = RoundedCornerShape(Radius.Small), small = RoundedCornerShape(Radius.Small),
    medium = RoundedCornerShape(Radius.Large), large = RoundedCornerShape(Radius.Large),
    extraLarge = RoundedCornerShape(Radius.Large),
)

/** The app is dark-only: it lives on a dim desk, often at night. */
@Composable
fun DeskTheme(accent: Color = DeskColors.Accent, content: @Composable () -> Unit) {
    val scheme = remember(accent) { deskColorScheme(accent) }
    MaterialTheme(colorScheme = scheme, typography = DeskTypography, shapes = DeskShapes, content = content)
}
