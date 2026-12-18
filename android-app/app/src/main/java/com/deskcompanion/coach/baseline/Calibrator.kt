package com.deskcompanion.coach.baseline

import com.deskcompanion.coach.metrics.FrameMetrics

enum class FailureReason { NoFace, TooFewFrames, Unstable }

sealed interface CalibrationResult {
    data class Success(val baseline: CoachBaseline) : CalibrationResult
    data class Failure(val reason: FailureReason) : CalibrationResult
}

/** Collects frames while the user sits well, then derives a [CoachBaseline] (median + robust spread). */
class Calibrator(
    private val durationMs: Long = CoachConstants.CALIBRATION_MS,
    private val minFaceRatio: Float = CoachConstants.CALIBRATION_MIN_FACE_RATIO,
    private val minFrames: Int = CoachConstants.CALIBRATION_MIN_FRAMES,
) {
    private val all = ArrayList<FrameMetrics>()

    fun add(m: FrameMetrics) {
        all += m
    }

    /** 0..1 of the guided capture, measured on frame timestamps. */
    val progress: Float
        get() = if (all.size < 2) 0f else ((all.last().timestampMs - all.first().timestampMs).toFloat() / durationMs).coerceIn(0f, 1f)

    fun result(): CalibrationResult {
        if (all.size < minFrames || all.last().timestampMs - all.first().timestampMs < durationMs * 0.9f) {
            return CalibrationResult.Failure(FailureReason.TooFewFrames)
        }
        val face = all.filter { it.facePresent && it.ear != null && it.faceWidth != null && it.faceCenterX != null && it.faceCenterY != null && it.pitchDeg != null && it.jawOpen != null }
        if (face.size.toFloat() / all.size < minFaceRatio || face.size < minFrames) {
            return CalibrationResult.Failure(FailureReason.NoFace)
        }
        val widths = face.map { it.faceWidth!! }
        val widthMedian = median(widths)
        if (centralRange(widths) > widthMedian * CoachConstants.CALIBRATION_MAX_WIDTH_RANGE) {
            return CalibrationResult.Failure(FailureReason.Unstable)
        }
        fun base(values: List<Float>) = MetricBaseline(median(values), spread(values))
        val withPose = face.filter { it.upright != null && it.shoulderTiltDeg != null }
        val poseOk = withPose.size * 2 >= face.size
        return CalibrationResult.Success(
            CoachBaseline(
                ear = base(face.map { it.ear!! }),
                faceWidth = base(widths),
                faceCenterX = median(face.map { it.faceCenterX!! }),
                faceCenterY = median(face.map { it.faceCenterY!! }),
                pitchDeg = base(face.map { it.pitchDeg!! }),
                upright = if (poseOk) base(withPose.map { it.upright!! }) else null,
                shoulderTiltDeg = if (poseOk) base(withPose.map { it.shoulderTiltDeg!! }) else null,
                jawOpen = base(face.map { it.jawOpen!! }),
            ),
        )
    }
}
