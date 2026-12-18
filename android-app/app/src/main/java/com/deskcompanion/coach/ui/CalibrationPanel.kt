package com.deskcompanion.coach.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space

/** Guided 10 second capture of the user's good posture, or the reason it failed. */
@Composable
fun CalibrationPanel(
    state: CalibrationPanelState,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    showDots: Boolean = true,
) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.M), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Text("Calibration", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            when (state) {
                is CalibrationPanelState.Guiding -> {
                    Text(
                        if (state.getReadySeconds > 0) "Sit back and get ready… ${state.getReadySeconds}" else "Sit the way you want to sit… ${state.secondsLeft} s",
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                        Icon(
                            if (state.faceVisible) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = if (state.faceVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            if (state.faceVisible) "I can see you" else "I can't see you",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    if (showDots) LandmarkDots(state.faceX, state.faceY, state.faceWidth, Modifier.fillMaxWidth().height(Sizes.Tile))
                    OutlinedButton(onClick = onCancel, modifier = Modifier.height(Sizes.Touch)) {
                        Text("Cancel", style = MaterialTheme.typography.labelLarge)
                    }
                }
                is CalibrationPanelState.Failed -> {
                    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                        Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(Sizes.Icon))
                        Text(state.message, style = MaterialTheme.typography.bodyLarge)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                        Button(onClick = onRetry, modifier = Modifier.height(Sizes.Touch)) {
                            Text("Try again", style = MaterialTheme.typography.labelLarge)
                        }
                        OutlinedButton(onClick = onCancel, modifier = Modifier.height(Sizes.Touch)) {
                            Text("Cancel", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}
