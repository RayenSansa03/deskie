package com.deskcompanion.coach.metrics

/**
 * Numbers derived from one analysed frame; the only thing the rest of the coach ever sees, so no image data
 * can travel past the extractor. Null means "not measurable in this frame".
 */
data class FrameMetrics(
    val timestampMs: Long,
    val facePresent: Boolean,
    val ear: Float?,
    val jawOpen: Float?,
    val pitchDeg: Float?,
    /** Face width as a fraction of the image width (grows as the user leans in). */
    val faceWidth: Float?,
    val faceCenterX: Float?,
    val faceCenterY: Float?,
    /** Nose-to-shoulder-line vertical distance divided by shoulder width (drops when slouching). */
    val upright: Float?,
    val shoulderTiltDeg: Float?,
    /** How old the pose used for [upright]/[shoulderTiltDeg] is; null when there is no pose. */
    val poseAgeMs: Long?,
    /** A few points for the on-screen overlay; coordinates only, never stored. */
    val marks: Marks? = null,
    /** A phone was recognised in the picture. */
    val phoneVisible: Boolean = false,
)

/** Normalized upright, unmirrored image coordinates; [aspect] is image width / height. */
data class Marks(val face: List<P>, val shoulders: List<P>, val aspect: Float)
