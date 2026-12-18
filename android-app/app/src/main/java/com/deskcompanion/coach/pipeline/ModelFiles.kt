package com.deskcompanion.coach.pipeline

import android.content.Context
import java.io.IOException

/** MediaPipe bundles expected in `assets/` (fetched by `scripts/download-models.ps1`, not committed). */
object ModelFiles {
    const val FACE = "face_landmarker.task"
    const val POSE = "pose_landmarker_lite.task"
    const val OBJECTS = "efficientdet_lite0_int8.tflite"

    /** Names of required bundles that are not in the APK, so the Coach screen can say exactly what is missing. */
    fun missing(context: Context): List<String> = listOf(FACE, POSE, OBJECTS).filterNot { exists(context, it) }

    private fun exists(context: Context, name: String): Boolean = try {
        context.assets.open(name).close()
        true
    } catch (_: IOException) {
        false
    }
}
