package com.deskcompanion.deck

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.theme.DeskColors
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import com.deskcompanion.core.ui.ActionButton
import com.deskcompanion.core.ui.EmptyState

@Composable
fun DeckScreen(
    viewModel: DeckViewModel = hiltViewModel(),
    modifier: Modifier = Modifier,
    onRepair: () -> Unit = {},
    headerStart: @Composable RowScope.() -> Unit = {},
    headerEnd: @Composable RowScope.() -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    DeckContent(uiState, viewModel, modifier, onRepair, headerStart, headerEnd)
}

@Composable
fun DeckContent(
    uiState: DeckUiState,
    actions: DeckActions,
    modifier: Modifier = Modifier,
    onRepair: () -> Unit = {},
    headerStart: @Composable RowScope.() -> Unit = {},
    headerEnd: @Composable RowScope.() -> Unit = {},
) {
    Column(modifier.fillMaxSize().padding(start = Space.M, end = Space.M, top = Space.S)) {
        // One line for the glance items and the category filter: the screen is short in landscape.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.M)) {
            headerStart()
            Box(Modifier.weight(1f)) {
                CategoryChips(uiState, actions)
            }
            headerEnd()
        }
        if (uiState.autoSelected && uiState.isConnected) {
            AutoSection(uiState, actions)
        } else if (uiState.buttons.isEmpty()) {
            EmptyDeck(uiState.connection, onRepair)
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = Sizes.TileMinWidth),
                horizontalArrangement = Arrangement.spacedBy(Space.S),
                verticalArrangement = Arrangement.spacedBy(Space.S),
                contentPadding = PaddingValues(vertical = Space.S),
            ) {
                items(uiState.visibleButtons, key = { it.info.id }) { button ->
                    DeckButtonTile(
                        button = button,
                        enabled = uiState.isConnected,
                        onClick = { actions.onButtonClick(button.info.id) },
                    )
                }
            }
        }
    }
    uiState.confirming?.let { ConfirmDialog(it, actions) }
}

@Composable
private fun CategoryChips(uiState: DeckUiState, actions: DeckActions) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Space.S)) {
        item {
            FilterChip(
                selected = uiState.autoSelected,
                onClick = actions::onAutoSelected,
                label = { Text("Auto", style = MaterialTheme.typography.labelLarge) },
                modifier = Modifier.height(Sizes.Touch),
            )
        }
        item {
            FilterChip(
                selected = !uiState.autoSelected && uiState.selectedCategory == null,
                onClick = { actions.onCategorySelected(null) },
                label = { Text("All", style = MaterialTheme.typography.labelLarge) },
                modifier = Modifier.height(Sizes.Touch),
            )
        }
        items(uiState.categories) { category ->
            FilterChip(
                selected = !uiState.autoSelected && uiState.selectedCategory == category,
                onClick = { actions.onCategorySelected(category) },
                label = { Text(category.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelLarge) },
                modifier = Modifier.height(Sizes.Touch),
            )
        }
    }
}

/** The PC link, shown in the bottom bar on every tab. */
@Composable
fun ConnectionStatus(connection: ConnectionState, modifier: Modifier = Modifier, compact: Boolean = false) {
    val (text, color, icon) = when (connection) {
        ConnectionState.Connected -> Triple("Connected", DeskColors.Good, Icons.Filled.Cloud)
        ConnectionState.Connecting -> Triple("Connecting…", DeskColors.Warn, Icons.Filled.Sync)
        is ConnectionState.Failed -> Triple("Reconnecting…", DeskColors.Warn, Icons.Filled.Sync)
        ConnectionState.Unauthorized -> Triple("Pair again", DeskColors.Bad, Icons.Filled.LinkOff)
        ConnectionState.Disconnected -> Triple("Offline", DeskColors.TextMuted, Icons.Filled.CloudOff)
    }
    if (compact) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(Sizes.Icon))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 1)
        }
        return
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.S)) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(Sizes.Icon))
        Text(text, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
    }
}

@Composable
private fun EmptyDeck(connection: ConnectionState, onRepair: () -> Unit) {
    when (connection) {
        ConnectionState.Connected -> EmptyState(Icons.Filled.GridView, "No buttons yet. Add them in actions.yaml on the PC.")
        ConnectionState.Unauthorized ->
            EmptyState(Icons.Filled.LinkOff, "The PC no longer knows this phone.", actionLabel = "Pair again", onAction = onRepair)
        else -> EmptyState(Icons.Filled.CloudOff, "Waiting for the PC. Is the server running?")
    }
}

@Composable
private fun ConfirmDialog(button: DeckButton, actions: DeckActions) {
    AlertDialog(
        onDismissRequest = actions::onDismissConfirm,
        title = { Text("${button.info.label}?", style = MaterialTheme.typography.titleLarge) },
        text = { Text("This runs on your PC right away.", style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { ActionButton("Run", actions::onConfirm) },
        dismissButton = {
            TextButton(onClick = actions::onDismissConfirm, modifier = Modifier.height(Sizes.Touch)) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}
