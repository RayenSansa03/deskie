package com.deskcompanion.coach

import com.deskcompanion.coach.engine.CoachAlertKind

/** Gentle, blame-free wording; the same text is used on the phone and in the PC toast. */
fun coachAlertText(kind: CoachAlertKind): String = when (kind) {
    CoachAlertKind.Posture -> "Sit back: your posture has slipped."
    CoachAlertKind.TooClose -> "You are close to the screen. Lean back a little."
    CoachAlertKind.Drowsy -> "You look tired. A short break could help."
    CoachAlertKind.EyesClosed -> "Your eyes are closed. Time to wake up or rest."
    CoachAlertKind.Yawn -> "You are yawning. Consider a stretch."
    CoachAlertKind.Phone -> "Phone in hand. Back to your work?"
    CoachAlertKind.Break -> "20-20-20: look 20 feet away for 20 seconds."
}
