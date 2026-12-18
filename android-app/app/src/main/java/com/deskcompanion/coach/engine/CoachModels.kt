package com.deskcompanion.coach.engine

enum class CoachAlertKind { Posture, TooClose, Drowsy, EyesClosed, Yawn, Phone, Break }

data class CoachEvent(val kind: CoachAlertKind, val atMs: Long)

enum class FatigueLevel { Alert, Tired, Drowsy }

/** Right now: fine, slipping, or slipped for long enough to correct. Unknown when it cannot be judged. */
enum class PostureStatus { Unknown, Good, Warning, Bad }

/** Everything the Coach screen shows, derived from the stream of frames. */
data class CoachState(
    val presence: Boolean,
    val calibrated: Boolean,
    /** 0-100: share of the last 5 minutes spent in good posture; null until measurable. */
    val postureScore: Int?,
    val fatigue: FatigueLevel,
    val perclos: Float,
    val workedMs: Long,
    val nextBreakInMs: Long,
    val recalibrateSuggested: Boolean,
    val posture: PostureStatus = PostureStatus.Unknown,
) {
    companion object {
        /** Shown before the first frame arrives. */
        val Initial = CoachState(
            presence = false, calibrated = false, postureScore = null, fatigue = FatigueLevel.Alert,
            perclos = 0f, workedMs = 0, nextBreakInMs = 20 * 60_000L, recalibrateSuggested = false,
        )
    }
}
