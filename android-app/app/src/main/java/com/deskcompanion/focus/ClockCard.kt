package com.deskcompanion.focus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.deskcompanion.core.theme.Space
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun ClockCard(now: LocalDateTime, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Space.M)) {
        Text(
            now.format(DateTimeFormatter.ofPattern("HH:mm")),
            style = MaterialTheme.typography.displayLarge,
            modifier = Modifier.alignByBaseline(),
        )
        Text(
            now.format(DateTimeFormatter.ofPattern("EEE d MMM")),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.alignByBaseline(),
        )
    }
}
