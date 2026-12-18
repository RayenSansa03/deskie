package com.deskcompanion.coach.ui

import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcompanion.coach.metrics.Marks
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Live mirror image of the front camera with the tracked points drawn on top. The preview is attached only
 * while this composable is on screen; analysis does not depend on it.
 */
@Composable
fun CameraPreview(onPreview: (Preview.SurfaceProvider?) -> Unit, marks: Marks?, color: Color, modifier: Modifier = Modifier) {
    val requests = remember { MutableStateFlow<SurfaceRequest?>(null) }
    DisposableEffect(Unit) {
        onPreview(Preview.SurfaceProvider { requests.value = it })
        onDispose {
            onPreview(null)
            requests.value = null
        }
    }
    val request by requests.collectAsStateWithLifecycle()
    Box(modifier) {
        request?.let { CameraXViewfinder(surfaceRequest = it, modifier = Modifier.matchParentSize()) }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics {}) {
            if (marks == null) return@Canvas
            fun place(x: Int, list: List<com.deskcompanion.coach.metrics.P>): Offset {
                val (px, py) = mapToPreview(list[x], size.width, size.height, marks.aspect)
                return Offset(px, py)
            }
            marks.face.indices.forEach { drawCircle(color, radius = (Space.S / 2).toPx(), center = place(it, marks.face)) }
            if (marks.shoulders.size == 2) {
                drawLine(color, place(0, marks.shoulders), place(1, marks.shoulders), strokeWidth = (Sizes.Stroke * 2).toPx())
                marks.shoulders.indices.forEach { drawCircle(color, radius = Space.S.toPx(), center = place(it, marks.shoulders)) }
            }
        }
    }
}
