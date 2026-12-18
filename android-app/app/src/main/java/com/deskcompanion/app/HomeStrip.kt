package com.deskcompanion.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcompanion.coach.ui.CoachViewModel
import com.deskcompanion.coach.ui.postureLook
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import com.deskcompanion.focus.PcViewModel
import java.time.format.DateTimeFormatter

/** Time, at the start of the Deck's header line. */
@Composable
fun HomeClock(pc: PcViewModel) {
    val state by pc.uiState.collectAsStateWithLifecycle()
    Text(state.now.format(DateTimeFormatter.ofPattern("HH:mm")), style = MaterialTheme.typography.titleLarge)
}

/** How you are sitting, one tap from the coach. */
@Composable
fun HomeGlance(coach: CoachViewModel, onOpenCoach: () -> Unit) {
    val c by coach.uiState.collectAsStateWithLifecycle()
    val look = postureLook(c.monitoring, c.posture)
    Surface(onClick = onOpenCoach, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.height(Sizes.Touch).padding(horizontal = Space.M),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.S),
        ) {
            Icon(look.icon, contentDescription = null, tint = look.color, modifier = Modifier.size(Sizes.Icon))
            Text(look.label, style = MaterialTheme.typography.labelLarge)
        }
    }
}
