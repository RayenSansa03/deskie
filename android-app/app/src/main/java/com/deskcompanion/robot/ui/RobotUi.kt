package com.deskcompanion.robot.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.deskcompanion.core.theme.AppTheme
import com.deskcompanion.core.theme.DeskColors
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import com.deskcompanion.robot.RobotSettings
import com.deskcompanion.robot.EyeColor
import com.deskcompanion.robot.brain.Bubble
import com.deskcompanion.robot.brain.RobotEvent

/** The full-screen face: tap to play, hold to pet, swipe up to open the app. */
fun Modifier.idleGestures(onEvent: (RobotEvent) -> Unit): Modifier = this
    .pointerInput(Unit) {
        detectTapGestures(onTap = { onEvent(RobotEvent.Tap) }, onLongPress = { onEvent(RobotEvent.LongPress) })
    }
    .pointerInput(Unit) {
        var travelled = 0f
        detectVerticalDragGestures(
            onDragStart = { travelled = 0f },
            onDragEnd = { if (travelled < -Sizes.Swipe.toPx()) onEvent(RobotEvent.SwipeUp) },
            onVerticalDrag = { _, dy -> travelled += dy },
        )
    }

/** One line, one header row tall, so it never sits on a key; tapping it dismisses it. */
@Composable
fun SpeechBubble(bubble: Bubble, onDismiss: () -> Unit, onSnooze: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onDismiss,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(Sizes.Stroke, MaterialTheme.colorScheme.primary),
        modifier = modifier.widthIn(max = Sizes.Camera * 2).semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(
            Modifier.heightIn(min = Sizes.Touch).padding(horizontal = Space.M),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.M),
        ) {
            Text(
                bubble.text,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (bubble.snoozable) {
                AssistChip(onClick = onSnooze, label = { Text("Snooze 30m", style = MaterialTheme.typography.labelLarge) })
            }
        }
    }
}

/** The robot's switches, inside the settings dialog. */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun RobotSettingsSection(settings: RobotSettings, onChange: (RobotSettings) -> Unit) {
    // Two columns: the phone is wide and short, so one long column would hide half of it.
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.L)) {
        Column(Modifier.weight(0.96f), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Toggle("Calm mode", settings.calm) { onChange(settings.copy(calm = it)) }
            Toggle("Sensor reactions", settings.sensors) { onChange(settings.copy(sensors = it)) }
            Toggle("Eyes follow my face", settings.faceTracking) { onChange(settings.copy(faceTracking = it)) }
            Text("Full-screen eyes after", style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                RobotSettings.IDLE_CHOICES.forEach { seconds ->
                    Choice(if (seconds == 0) "Off" else "$seconds s", settings.idleSeconds == seconds) {
                        onChange(settings.copy(idleSeconds = seconds))
                    }
                }
            }
        }
        Column(Modifier.weight(1.04f), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Text("Theme colour", style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(SWATCH_GAP), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                AppTheme.entries.forEach { choice ->
                    Swatch(choice.name, choice.accent, settings.theme == choice) { onChange(settings.copy(theme = choice)) }
                }
            }
            Text("Eye colour", style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(SWATCH_GAP), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                Choice("Like theme", settings.eyeColor == null) { onChange(settings.copy(eyeColor = null)) }
                EyeColor.entries.forEach { choice ->
                    Swatch(choice.name, choice.color, settings.eyeColor == choice) { onChange(settings.copy(eyeColor = choice)) }
                }
            }
        }
    }
}

/** A round colour button with a tick when chosen; the colour's name is what a screen reader says. */
@Composable
private fun Swatch(name: String, color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(SWATCH)
            .clip(CircleShape)
            .background(color)
            .border(Sizes.Stroke, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(Icons.Filled.Check, contentDescription = null, tint = DeskColors.OnAccent)
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(SWATCH), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Space.S)) { content() }
}

@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        modifier = Modifier.height(SWATCH),
    )
}

private val SWATCH = 48.dp
private val SWATCH_GAP = 6.dp
