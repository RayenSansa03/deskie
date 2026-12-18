package com.deskcompanion.coach.engine

import com.deskcompanion.coach.baseline.CoachConstants

/** What the user chose on the phone: which alerts speak, how long a condition must last, and how often. */
data class AlertRules(
    val posture: Boolean = true,
    val eyes: Boolean = true,
    val tired: Boolean = true,
    val yawn: Boolean = true,
    val phone: Boolean = true,
    val breaks: Boolean = true,
    val postureSeconds: Int = (CoachConstants.DWELL_MS / 1000).toInt(),
    val eyesSeconds: Int = (CoachConstants.EYES_CLOSED_HOLD_MS / 1000).toInt(),
    val phoneSeconds: Int = (CoachConstants.PHONE_HOLD_MS / 1000).toInt(),
    val repeatMinutes: Int = (CoachConstants.COOLDOWN_MS / 60_000).toInt(),
) {
    fun allows(kind: CoachAlertKind): Boolean = when (kind) {
        CoachAlertKind.Posture, CoachAlertKind.TooClose -> posture
        CoachAlertKind.EyesClosed -> eyes
        CoachAlertKind.Drowsy -> tired
        CoachAlertKind.Yawn -> yawn
        CoachAlertKind.Phone -> phone
        CoachAlertKind.Break -> breaks
    }

    companion object {
        val POSTURE_SECONDS = listOf(5, 10, 20, 30)
        val EYES_SECONDS = listOf(1, 2, 3, 5)
        val PHONE_SECONDS = listOf(3, 5, 10, 20)
        val REPEAT_MINUTES = listOf(1, 3, 8)
    }
}
