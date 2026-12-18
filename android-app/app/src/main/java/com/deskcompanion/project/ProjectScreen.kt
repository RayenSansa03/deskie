package com.deskcompanion.project

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcompanion.core.protocol.ProjectInfo
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import com.deskcompanion.core.ui.ActionButton
import com.deskcompanion.core.ui.EmptyState
import com.deskcompanion.deck.DeckButtonTile
import com.deskcompanion.focus.PcViewModel
import com.deskcompanion.focus.StatGauges

/** The project's git state and tools, with the PC's numbers underneath. */
@Composable
fun ProjectScreen(viewModel: ProjectViewModel, pc: PcViewModel, modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pcState by pc.uiState.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) {
        viewModel.onVisible(true)
        onDispose { viewModel.onVisible(false) }
    }
    Column(modifier.fillMaxSize().padding(Space.M), verticalArrangement = Arrangement.spacedBy(Space.S)) {
        ProjectContent(uiState, viewModel, Modifier.weight(1f).fillMaxWidth())
        StatGauges(pcState.stats)
    }
}

@Composable
fun ProjectContent(uiState: ProjectUiState, actions: ProjectActions, modifier: Modifier = Modifier) {
    val project = uiState.project
    if (project == null) {
        val text = if (uiState.connected) {
            "No project yet. Add a project section to actions.yaml on the PC."
        } else {
            "Waiting for the PC. Is the server running?"
        }
        Column(modifier) { EmptyState(Icons.Filled.FolderOff, text) }
        return
    }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Space.M)) {
        GitCard(project, uiState, actions, Modifier.width(Sizes.Camera).fillMaxHeight())
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = Sizes.TileMinWidth),
            horizontalArrangement = Arrangement.spacedBy(Space.S),
            verticalArrangement = Arrangement.spacedBy(Space.S),
            contentPadding = PaddingValues(bottom = Space.S),
            modifier = Modifier.weight(1f).fillMaxHeight(),
        ) {
            items(uiState.keys, key = { it.info.id }) { key ->
                DeckButtonTile(key, enabled = uiState.connected, onClick = { actions.onKey(key.info.id) })
            }
        }
    }
}

@Composable
private fun GitCard(project: ProjectInfo, uiState: ProjectUiState, actions: ProjectActions, modifier: Modifier) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(Space.M),
            verticalArrangement = Arrangement.spacedBy(Space.S),
        ) {
            Text(project.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (project.branch == null) {
                Text("This folder is not a git project.", style = MaterialTheme.typography.bodyLarge)
                return@Column
            }
            Text("Branch ${project.branch}", style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(changesText(project.changed), style = MaterialTheme.typography.bodyLarge)
            Text(remoteText(project.ahead, project.behind), style = MaterialTheme.typography.bodyMedium, color = muted)
            project.lastSubject?.let { subject ->
                val since = project.lastCommitAt?.let { DateUtils.getRelativeTimeSpanString(it * 1000).toString() }
                Text(
                    if (since == null) subject else "$since: $subject",
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            ActionButton(if (uiState.pulling) "Pulling…" else "Pull", actions::onPull, enabled = uiState.connected && !uiState.pulling)
            uiState.pullMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private fun changesText(changed: Int) = when (changed) {
    0 -> "Nothing to commit"
    1 -> "1 changed file"
    else -> "$changed changed files"
}

private fun remoteText(ahead: Int?, behind: Int?) =
    if (ahead == null || behind == null) "No online copy yet" else "$ahead to push, $behind to pull"
