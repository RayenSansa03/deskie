package com.deskcompanion.coach.pipeline

import com.deskcompanion.coach.metrics.P
import com.deskcompanion.coach.metrics.RawFace
import com.deskcompanion.coach.metrics.RawPose
import com.deskcompanion.coach.metrics.columnMajorToRowMajor
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult

/** Copies MediaPipe results into the plain numeric types the pure coach logic uses. */
internal object LandmarkAdapter {
    fun face(result: FaceLandmarkerResult): RawFace? {
        val landmarks = result.faceLandmarks().firstOrNull() ?: return null
        val blend = result.faceBlendshapes().orElse(null)?.firstOrNull()
            ?.associate { it.categoryName() to it.score() } ?: emptyMap()
        val matrix = result.facialTransformationMatrixes().orElse(null)?.firstOrNull()
            ?.takeIf { it.size == 16 }?.let(::columnMajorToRowMajor)
        return RawFace(landmarks.map { P(it.x(), it.y(), it.z()) }, blend, matrix)
    }

    fun pose(result: PoseLandmarkerResult): RawPose? {
        val landmarks = result.landmarks().firstOrNull() ?: return null
        return RawPose(
            landmarks.map { P(it.x(), it.y(), it.z()) },
            landmarks.map { it.visibility().orElse(0f) },
        )
    }
}
