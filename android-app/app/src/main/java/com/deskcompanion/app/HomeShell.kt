package com.deskcompanion.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.Surface
import androidx.compose.ui.util.lerp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcompanion.coach.ui.CoachScreen
import com.deskcompanion.coach.ui.CoachViewModel
import com.deskcompanion.core.theme.DeskColors
import com.deskcompanion.core.theme.Motion
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import com.deskcompanion.core.ui.ActionButton
import com.deskcompanion.deck.ButtonStatus
import com.deskcompanion.deck.ConnectionStatus
import com.deskcompanion.deck.DeckScreen
import com.deskcompanion.deck.DeckViewModel
import com.deskcompanion.focus.PcViewModel
import com.deskcompanion.project.ProjectScreen
import com.deskcompanion.project.ProjectViewModel
import com.deskcompanion.robot.RobotViewModel
import com.deskcompanion.robot.brain.Bubble
import com.deskcompanion.robot.brain.RobotEvent
import com.deskcompanion.robot.brain.RobotMode
import com.deskcompanion.robot.eyes.RobotEyes
import com.deskcompanion.robot.ui.RobotSettingsSection
import com.deskcompanion.robot.ui.SpeechBubble
import com.deskcompanion.robot.ui.idleGestures
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private enum class Destination(val label: String, val icon: ImageVector) {
    Deck("Deck", Icons.Filled.Dashboard),
    Project("Project", Icons.Filled.Code),
    Coach("Coach", Icons.Filled.SelfImprovement),
}

/**
 * Landscape shell. In the app, a left column holds the robot's small eyes, the three tabs and the PC link;
 * when idle the eyes fill the screen. One pair of eyes slides between the two.
 */
@Composable
fun HomeShell(serverName: String, onForget: () -> Unit, modifier: Modifier = Modifier) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var destination by rememberSaveable { mutableStateOf(Destination.Deck) }
    // Created here, not inside the tabs, so the clock and the camera keep running across tabs and while idle.
    val deckViewModel: DeckViewModel = hiltViewModel()
    val pcViewModel: PcViewModel = hiltViewModel()
    val coachViewModel: CoachViewModel = hiltViewModel()
    val projectViewModel: ProjectViewModel = hiltViewModel()
    val robot: RobotViewModel = hiltViewModel()
    val deck by deckViewModel.uiState.collectAsStateWithLifecycle()
    val project by projectViewModel.uiState.collectAsStateWithLifecycle()
    // Only what changes the layout is observed here; the gaze and blinks are read by the eyes while drawing.
    val idle by remember(robot) { robot.state.map { it.mode == RobotMode.Idle }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(false)
    val bubbleNow by remember(robot) { robot.state.map { it.bubble }.distinctUntilChanged() }
        .collectAsStateWithLifecycle(null)
    val settings by robot.settings.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        coachViewModel.attach(lifecycleOwner)
        onDispose { coachViewModel.detach(lifecycleOwner) }
    }
    LifecycleStartEffect(robot) {
        robot.onForeground(true)
        onStopOrDispose { robot.onForeground(false) }
    }

    // A dialog or a key still running keeps the app open.
    val busy = showSettings || deck.confirming != null || project.pulling ||
        (deck.buttons + deck.autoButtons + project.keys).any { it.status == ButtonStatus.Pending }
    LaunchedEffect(busy) { robot.onBusy(busy) }

    var touching by remember { mutableStateOf(false) }
    // A bubble never appears under a finger: it waits for the finger to lift.
    var shownBubble by remember { mutableStateOf<Bubble?>(null) }
    LaunchedEffect(bubbleNow, touching) {
        if (bubbleNow == null || !touching) shownBubble = bubbleNow
    }

    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(idle) {
        if (idle && settings.hintsShown < HINT_TIMES) {
            hint = true
            robot.update(settings.copy(hintsShown = settings.hintsShown + 1))
            delay(HINT_MS)
        }
        hint = false
    }

    val toFull by animateFloatAsState(if (idle) 1f else 0f, tween(TRANSITION_MS), label = "eyes")
    val tabState = rememberSaveableStateHolder()

    Box(
        modifier.fillMaxSize().background(DeskColors.Background).pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val pressed = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                    if (pressed != touching) {
                        touching = pressed
                        robot.on(RobotEvent.AppTouch)
                    }
                }
            }
        },
    ) {
        AnimatedVisibility(!idle, enter = fadeIn(tween(TRANSITION_MS)), exit = fadeOut(tween(TRANSITION_MS))) {
            Row(Modifier.fillMaxSize()) {
                SidePanel(
                    destination = destination,
                    onDestination = { destination = it },
                    onSettings = { showSettings = true },
                    connection = { ConnectionStatus(deck.connection, compact = true) },
                )
                Crossfade(destination, Modifier.weight(1f).fillMaxHeight(), animationSpec = tween(Motion.BASE_MS), label = "tab") { tab ->
                    tabState.SaveableStateProvider(tab) {
                        when (tab) {
                            Destination.Deck -> DeckScreen(
                                viewModel = deckViewModel,
                                onRepair = onForget,
                                headerStart = { HomeClock(pcViewModel) },
                                headerEnd = { HomeGlance(coachViewModel, onOpenCoach = { destination = Destination.Coach }) },
                            )
                            Destination.Project -> ProjectScreen(projectViewModel, pcViewModel)
                            Destination.Coach -> CoachScreen(viewModel = coachViewModel)
                        }
                    }
                }
            }
        }

        if (idle) {
            Box(
                Modifier.fillMaxSize().idleGestures(robot::on).semantics { contentDescription = "Robot face. Swipe up to open the app." },
            )
        }

        RobotEyes(
            state = { robot.state.value },
            color = settings.eyes,
            // Size and position are read while laying out, so the slide does not recompose anything.
            modifier = Modifier.layout { measurable, constraints ->
                val width = lerp(Sizes.Panel.roundToPx(), constraints.maxWidth, toFull)
                val height = lerp(Sizes.Touch.roundToPx(), constraints.maxHeight, toFull)
                val eyes = measurable.measure(Constraints.fixed(width, height))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    eyes.place(0, lerp(Space.S.roundToPx(), 0, toFull))
                }
            },
        )

        shownBubble?.let { bubble ->
            SpeechBubble(
                bubble,
                onDismiss = robot::onBubbleDismiss,
                onSnooze = robot::onBubbleSnooze,
                modifier = if (idle) {
                    Modifier.align(Alignment.TopEnd).padding(Space.M)
                } else {
                    Modifier.align(Alignment.TopStart).padding(start = Sizes.Panel, top = Space.S)
                },
            )
        }

        if (hint) {
            Text(
                "Swipe up",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomCenter).padding(Space.L).graphicsLayer { alpha = toFull },
            )
        }
    }

    if (showSettings) {
        // Not an AlertDialog: its title and margins would leave too little height for the settings on a landscape phone.
        Dialog(onDismissRequest = { showSettings = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxWidth(0.92f), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(Space.L), verticalArrangement = Arrangement.spacedBy(Space.S)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.S)) {
                        Column(Modifier.weight(1f)) {
                            Text(serverName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Unpair to connect another PC. You will need its QR code.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { showSettings = false }, modifier = Modifier.height(Sizes.Touch)) {
                            Text("Close", style = MaterialTheme.typography.labelLarge)
                        }
                        ActionButton("Unpair", { showSettings = false; onForget() })
                    }
                    RobotSettingsSection(settings, robot::update)
                }
            }
        }
    }
}

/** Below the small eyes: the tabs, then the PC link and settings. */
@Composable
private fun SidePanel(
    destination: Destination,
    onDestination: (Destination) -> Unit,
    onSettings: () -> Unit,
    connection: @Composable () -> Unit,
) {
    Column(
        Modifier.width(Sizes.Panel).fillMaxHeight().padding(vertical = Space.S),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The eyes are drawn over this spot, so they can slide out to full screen.
        Spacer(Modifier.height(Sizes.Touch))
        Destination.entries.forEach { TabItem(it, selected = it == destination, onClick = { onDestination(it) }) }
        Spacer(Modifier.weight(1f))
        connection()
        IconButton(onClick = onSettings, modifier = Modifier.size(Sizes.Touch)) {
            Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TabItem(destination: Destination, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(if (selected) colors.primary else Color.Transparent, tween(Motion.FAST_MS), label = "tabBg")
    val content = if (selected) colors.onPrimary else colors.onSurfaceVariant
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.S)
            .height(Sizes.Touch)
            .background(background, MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(destination.icon, contentDescription = null, tint = content, modifier = Modifier.size(Sizes.Icon))
        Text(destination.label, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
    }
}

private const val TRANSITION_MS = 400
private const val HINT_MS = 2_000L
private const val HINT_TIMES = 3
