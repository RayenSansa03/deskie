package com.deskcompanion.coach.metrics

import kotlin.math.abs
import kotlin.math.atan2

/** Turns raw landmarks into [FrameMetrics]. Pure: no Android types, no image data. */
object MetricExtractor {
    private const val MIN_POSE_VISIBILITY = 0.5f

    /** Face sides, nose tip and the outer and inner eye corners: enough to see that tracking works. */
    private val OVERLAY_FACE = intArrayOf(FaceIdx.FACE_LEFT, FaceIdx.FACE_RIGHT, FaceIdx.NOSE_TIP, 33, 133, 362, 263)

    fun extract(
        timestampMs: Long,
        face: RawFace?,
        pose: RawPose?,
        poseTimestampMs: Long?,
        imageWidth: Int,
        imageHeight: Int,
    ): FrameMetrics {
        val px = PixelSpace(imageWidth, imageHeight)
        val poseMetrics = pose?.let { poseMetrics(px, it) }
        val poseAge = if (pose != null && poseTimestampMs != null) timestampMs - poseTimestampMs else null

        if (face == null) {
            return FrameMetrics(
                timestampMs, false, null, null, null, null, null, null,
                poseMetrics?.first, poseMetrics?.second, poseAge,
            )
        }
        val pts = face.landmarks
        val ear = (eyeAspectRatio(px, pts, FaceIdx.RIGHT_EYE) + eyeAspectRatio(px, pts, FaceIdx.LEFT_EYE)) / 2f
        val left = pts[FaceIdx.FACE_LEFT]
        val right = pts[FaceIdx.FACE_RIGHT]
        return FrameMetrics(
            timestampMs = timestampMs,
            facePresent = true,
            ear = ear,
            jawOpen = face.blendshapes["jawOpen"],
            pitchDeg = face.transform?.takeIf { it.size == 16 }?.let { pitchOf(it) },
            faceWidth = abs(left.x - right.x),
            faceCenterX = (left.x + right.x) / 2f,
            faceCenterY = (left.y + right.y) / 2f,
            upright = poseMetrics?.first,
            shoulderTiltDeg = poseMetrics?.second,
            poseAgeMs = poseAge,
            marks = Marks(
                face = OVERLAY_FACE.map { pts[it] },
                shoulders = if (poseMetrics == null) emptyList() else listOf(pose.landmarks[PoseIdx.LEFT_SHOULDER], pose.landmarks[PoseIdx.RIGHT_SHOULDER]),
                aspect = imageWidth.toFloat() / imageHeight,
            ),
        )
    }

    /** Rotation about the x axis from a row-major 4x4 matrix: atan2(R[2][1], R[2][2]). */
    private fun pitchOf(m: FloatArray): Float = toDegrees(atan2(m[2 * 4 + 1], m[2 * 4 + 2]))

    /** (upright, tilt) or null when nose or either shoulder is not clearly visible. */
    private fun poseMetrics(px: PixelSpace, pose: RawPose): Pair<Float, Float>? {
        val ids = intArrayOf(PoseIdx.NOSE, PoseIdx.LEFT_SHOULDER, PoseIdx.RIGHT_SHOULDER)
        if (pose.landmarks.size <= ids.max() || ids.any { pose.visibility.getOrElse(it) { 0f } < MIN_POSE_VISIBILITY }) return null
        val nose = pose.landmarks[PoseIdx.NOSE]
        val ls = pose.landmarks[PoseIdx.LEFT_SHOULDER]
        val rs = pose.landmarks[PoseIdx.RIGHT_SHOULDER]
        val width = px.dist(ls, rs)
        if (width <= 0f) return null
        val midY = (ls.y + rs.y) / 2f
        val upright = abs(midY - nose.y) * px.height / width
        return upright to lineTiltDeg(px, rs, ls)
    }
}
