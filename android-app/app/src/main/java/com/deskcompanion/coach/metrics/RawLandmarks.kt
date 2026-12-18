package com.deskcompanion.coach.metrics

/** A landmark in normalized image coordinates (0..1 across width and height). */
data class P(val x: Float, val y: Float, val z: Float = 0f)

/** One face as MediaPipe reports it: 478 landmarks, named blendshape scores, optional 4x4 row-major pose matrix. */
class RawFace(val landmarks: List<P>, val blendshapes: Map<String, Float>, val transform: FloatArray?)

/** One body pose: 33 landmarks with per-landmark visibility in 0..1. */
class RawPose(val landmarks: List<P>, val visibility: List<Float>)

/** Standard FaceMesh indices. Eye order: outer corner, two upper lid, inner corner, two lower lid (EAR p1..p6). */
object FaceIdx {
    val RIGHT_EYE = intArrayOf(33, 160, 158, 133, 153, 144)
    val LEFT_EYE = intArrayOf(362, 385, 387, 263, 373, 380)
    const val NOSE_TIP = 1
    const val FACE_LEFT = 234
    const val FACE_RIGHT = 454
}

/** Standard BlazePose indices. */
object PoseIdx {
    const val NOSE = 0
    const val LEFT_SHOULDER = 11
    const val RIGHT_SHOULDER = 12
}
