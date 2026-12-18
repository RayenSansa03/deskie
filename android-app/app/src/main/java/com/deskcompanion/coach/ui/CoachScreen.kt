package com.deskcompanion.coach.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Preview
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcompanion.coach.engine.AlertRules
import com.deskcompanion.coach.engine.FatigueLevel
import com.deskcompanion.core.theme.Motion
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import com.deskcompanion.core.ui.ActionButton
import com.deskcompanion.focus.formatCountdown

private const val PRIVACY = "Camera frames never leave this phone and are never saved."

/** Stateful wrapper: owns the camera-permission dialog and the trip to system settings. */
@Composable
fun CoachScreen(viewModel: CoachViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    fun hasCamera() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasCamera()) }
    // The permission can change in system settings while the app is in the background.
    LifecycleResumeEffect(Unit) {
        granted = hasCamera()
        onPauseOrDispose {}
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        viewModel.onPermissionResult(it)
    }
    CoachContent(
        state = state,
        actions = viewModel,
        onAllowCamera = { launcher.launch(Manifest.permission.CAMERA) },
        onOpenSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        },
        modifier = modifier,
        hasCamera = granted,
    )
}

/**
 * Left: the mirror with the posture state on it. Right: three numbers, replaced by calibration or settings
 * while those are open. The camera is never asked for before the user has read why.
 */
@Composable
fun CoachContent(
    state: CoachScreenState,
    actions: CoachActions,
    onAllowCamera: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    hasCamera: Boolean = true,
) {
    if (!hasCamera || state.setup == CoachSetup.PermissionDenied) {
        PermissionExplanation(onAllowCamera, onOpenSettings.takeIf { state.setup == CoachSetup.PermissionDenied }, modifier)
        return
    }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    Row(modifier.fillMaxSize().padding(start = Space.M, end = Space.M, top = Space.M), horizontalArrangement = Arrangement.spacedBy(Space.M)) {
        Column(Modifier.weight(1.4f), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Mirror(state, actions, Modifier.weight(1f).fillMaxWidth())
            Controls(state, actions, onSettings = { settingsOpen = !settingsOpen })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            SetupNotice(state.setup)
            val calibration = state.calibration
            when {
                calibration != null -> CalibrationPanel(
                    calibration,
                    onRetry = actions::onCalibrate,
                    onCancel = actions::onCancelCalibration,
                    showDots = !state.showPreview,
                )
                settingsOpen -> SettingsPanel(state, actions, onClose = { settingsOpen = false })
                else -> {
                    if (state.recalibrateSuggested) RecalibrateBanner(actions)
                    PostureCard(state)
                    FatigueCard(state)
                    BreakCard(state, actions)
                }
            }
        }
    }
}

@Composable
private fun Mirror(state: CoachScreenState, actions: CoachActions, modifier: Modifier = Modifier) {
    val look = postureLook(state.monitoring, state.posture)
    val edge by animateColorAsState(look.color, tween(Motion.BASE_MS), label = "edge")
    Box(
        modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(Sizes.Stroke, edge, MaterialTheme.shapes.large),
    ) {
        when {
            !state.monitoring -> Message(Icons.Filled.SelfImprovement, PRIVACY) {
                ActionButton("Start coach", { actions.onMonitoringChange(true) })
            }
            !state.showPreview -> Message(Icons.Filled.VisibilityOff, "Preview hidden. The coach is still watching.") {
                ActionButton("Show preview", { actions.onShowPreviewChange(true) })
            }
            state.setup == CoachSetup.Ready -> CameraPreview(actions::onPreview, state.marks, edge, Modifier.fillMaxSize())
        }
        if (state.monitoring) {
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(Space.S)
                    .background(MaterialTheme.colorScheme.background, MaterialTheme.shapes.small)
                    .padding(Space.S)
                    .semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Space.S),
            ) {
                Icon(look.icon, contentDescription = null, tint = look.color, modifier = Modifier.size(Sizes.Icon))
                Text(if (state.presence) look.label else "I can't see you", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun Message(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, action: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(Space.M),
        verticalArrangement = Arrangement.spacedBy(Space.S, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(Sizes.IconLarge), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        action()
    }
}

@Composable
private fun Controls(state: CoachScreenState, actions: CoachActions, onSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.S)) {
        SwitchRow("Monitor", state.monitoring, actions::onMonitoringChange)
        ActionButton(if (state.calibrated) "Recalibrate" else "Calibrate", actions::onCalibrate, Modifier.weight(1f))
        IconButton(onClick = { actions.onShowPreviewChange(!state.showPreview) }, modifier = Modifier.size(Sizes.Touch)) {
            Icon(
                if (state.showPreview) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                contentDescription = if (state.showPreview) "Hide preview" else "Show preview",
            )
        }
        IconButton(onClick = onSettings, modifier = Modifier.size(Sizes.Touch)) {
            Icon(Icons.Filled.Tune, contentDescription = "Coach settings")
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.heightIn(min = Sizes.Touch).toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.S),
    ) {
        Switch(checked = checked, onCheckedChange = null)
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SettingsPanel(state: CoachScreenState, actions: CoachActions, onClose: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.M), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
                IconButton(onClick = onClose, modifier = Modifier.size(Sizes.Touch)) {
                    Icon(Icons.Filled.Close, contentDescription = "Close settings")
                }
            }
            AlertSettings(state.rules, actions::onRulesChange)
            SwitchRow("Also notify my PC", state.pcNotify, actions::onPcNotifyChange, Modifier.fillMaxWidth())
            if (state.calibrated) {
                TextButton(onClick = actions::onClearBaseline, modifier = Modifier.heightIn(min = Sizes.Touch)) {
                    Text("Forget calibration", style = MaterialTheme.typography.labelLarge)
                }
            }
            Text(PRIVACY, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One switch per alert; tapping a delay moves to the next choice. */
@Composable
private fun AlertSettings(rules: AlertRules, onChange: (AlertRules) -> Unit) {
    AlertRow("Posture", rules.posture, { onChange(rules.copy(posture = it)) }, "after ${rules.postureSeconds} s") {
        onChange(rules.copy(postureSeconds = next(AlertRules.POSTURE_SECONDS, rules.postureSeconds)))
    }
    AlertRow("Eyes closed", rules.eyes, { onChange(rules.copy(eyes = it)) }, "after ${rules.eyesSeconds} s") {
        onChange(rules.copy(eyesSeconds = next(AlertRules.EYES_SECONDS, rules.eyesSeconds)))
    }
    AlertRow("Phone", rules.phone, { onChange(rules.copy(phone = it)) }, "after ${rules.phoneSeconds} s") {
        onChange(rules.copy(phoneSeconds = next(AlertRules.PHONE_SECONDS, rules.phoneSeconds)))
    }
    AlertRow("Yawn", rules.yawn, { onChange(rules.copy(yawn = it)) })
    AlertRow("Tiredness", rules.tired, { onChange(rules.copy(tired = it)) })
    AlertRow("Breaks", rules.breaks, { onChange(rules.copy(breaks = it)) })
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Repeat an alert", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
        Choice("every ${rules.repeatMinutes} min") {
            onChange(rules.copy(repeatMinutes = next(AlertRules.REPEAT_MINUTES, rules.repeatMinutes)))
        }
    }
}

/** The choice after [current], wrapping around. */
private fun next(choices: List<Int>, current: Int): Int = choices[(choices.indexOf(current) + 1) % choices.size]

@Composable
private fun AlertRow(label: String, on: Boolean, onToggle: (Boolean) -> Unit, delay: String? = null, onDelay: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SwitchRow(label, on, onToggle, Modifier.weight(1f))
        if (delay != null) Choice(delay, onDelay)
    }
}

@Composable
private fun Choice(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, shape = MaterialTheme.shapes.small, modifier = Modifier.height(Sizes.Touch)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PermissionExplanation(onAllowCamera: () -> Unit, onOpenSettings: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(Space.L),
        verticalArrangement = Arrangement.spacedBy(Space.M, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(Sizes.IconLarge), tint = MaterialTheme.colorScheme.primary)
        Text("The coach watches your posture with the front camera.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Text(PRIVACY, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(Space.S)) {
            ActionButton("Allow camera", onAllowCamera)
            if (onOpenSettings != null) {
                OutlinedButton(onClick = onOpenSettings, shape = MaterialTheme.shapes.small, modifier = Modifier.height(Sizes.Touch)) {
                    Text("Open app settings", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun StatCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Column(Modifier.padding(horizontal = Space.M, vertical = Space.S)) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { heading() },
            )
            content()
        }
    }
}

@Composable
private fun Detail(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PostureCard(state: CoachScreenState) {
    StatCard("Posture score") {
        Text(state.postureScore?.toString() ?: "--", style = MaterialTheme.typography.headlineLarge)
        when {
            !state.monitoring -> Detail("Coach is off")
            !state.calibrated -> Detail("Calibrate first")
            state.snoozed -> Detail("Alerts snoozed")
        }
    }
}

@Composable
private fun FatigueCard(state: CoachScreenState) {
    val known = state.monitoring && state.calibrated
    StatCard("Fatigue") {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.S)) {
            Text(
                when {
                    !known -> "--"
                    state.fatigue == FatigueLevel.Alert -> "Alert"
                    state.fatigue == FatigueLevel.Tired -> "Tired"
                    else -> "Drowsy"
                },
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.alignByBaseline(),
            )
            if (known) {
                Text(
                    "eyes closed ${state.perclosPercent} %",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
    }
}

@Composable
private fun BreakCard(state: CoachScreenState, actions: CoachActions) {
    StatCard("Since last break") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(formatCountdown(state.workedMs), style = MaterialTheme.typography.headlineLarge)
                Detail("Next in ${formatCountdown(state.nextBreakInMs)}")
            }
            TextButton(onClick = actions::onBreakDone, modifier = Modifier.height(Sizes.Touch)) {
                Text("I took a break", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SetupNotice(setup: CoachSetup) {
    val (title, help) = when (setup) {
        CoachSetup.Ready, CoachSetup.PermissionDenied -> return
        is CoachSetup.ModelMissing ->
            "Model files are missing." to "Run scripts/download-models.ps1 on your PC, then reinstall. Missing: ${setup.files.joinToString()}"
        is CoachSetup.CameraUnavailable -> "The camera is not available." to "${setup.reason}. Close other camera apps."
        CoachSetup.PhoneWarm -> "Paused while the phone cools down." to "It resumes by itself."
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.M), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
            Text(help, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun RecalibrateBanner(actions: CoachActions) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Space.M), verticalArrangement = Arrangement.spacedBy(Space.S)) {
            Text("The phone seems to have moved.", style = MaterialTheme.typography.bodyLarge)
            ActionButton("Recalibrate now", actions::onCalibrate)
        }
    }
}
