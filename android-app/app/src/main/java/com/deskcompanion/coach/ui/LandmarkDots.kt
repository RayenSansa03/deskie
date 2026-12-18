package com.deskcompanion.coach.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space

/**
 * Face position guide on black: a ring where the face is and a dot at its centre. It is drawn from three
 * numbers; no camera image is ever shown or kept.
 */
@Composable
fun LandmarkDots(faceX: Float?, faceY: Float?, faceWidth: Float?, modifier: Modifier = Modifier) {
    val ring = MaterialTheme.colorScheme.primary
    val frame = MaterialTheme.colorScheme.outline
    val back = MaterialTheme.colorScheme.background
    Canvas(
        modifier
            .background(back)
            .border(Sizes.Stroke, frame)
            .clearAndSetSemantics {}, // decorative: the "I can see you" line carries the meaning
    ) {
        if (faceX == null || faceY == null || faceWidth == null) return@Canvas
        val center = Offset(faceX * size.width, faceY * size.height)
        drawCircle(ring, radius = faceWidth * size.width / 2f, center = center, style = Stroke(width = Sizes.Stroke.toPx()))
        drawCircle(ring, radius = Space.S.toPx() / 2, center = center)
    }
}
