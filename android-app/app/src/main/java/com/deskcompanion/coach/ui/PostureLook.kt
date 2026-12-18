package com.deskcompanion.coach.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.deskcompanion.coach.engine.PostureStatus
import com.deskcompanion.core.theme.DeskColors

/** Icon and words as well as colour, so the state never depends on colour alone. */
data class PostureLook(val label: String, val color: Color, val icon: ImageVector)

fun postureLook(monitoring: Boolean, status: PostureStatus): PostureLook = when {
    !monitoring -> PostureLook("Coach off", DeskColors.TextMuted, Icons.Filled.SelfImprovement)
    status == PostureStatus.Good -> PostureLook("Good posture", DeskColors.Good, Icons.Filled.CheckCircle)
    status == PostureStatus.Warning -> PostureLook("Watch it", DeskColors.Warn, Icons.Filled.Warning)
    status == PostureStatus.Bad -> PostureLook("Sit back", DeskColors.Bad, Icons.Filled.Error)
    else -> PostureLook("Coach on", DeskColors.TextMuted, Icons.Filled.SelfImprovement)
}
