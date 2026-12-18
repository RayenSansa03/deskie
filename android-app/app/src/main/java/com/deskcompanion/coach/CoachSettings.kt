package com.deskcompanion.coach

import com.deskcompanion.coach.engine.AlertRules

/** Everything off until the user opts in: the camera never starts on its own. */
data class CoachSettings(
    val monitoring: Boolean = false,
    val pcNotify: Boolean = false,
    val showPreview: Boolean = true,
    val rules: AlertRules = AlertRules(),
)
