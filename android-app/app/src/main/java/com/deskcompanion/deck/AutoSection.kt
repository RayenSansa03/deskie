package com.deskcompanion.deck

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import com.deskcompanion.core.ui.EmptyState

/** The song on the left, the keys of the program in front on the PC on the right. */
@Composable
fun AutoSection(uiState: DeckUiState, actions: DeckActions, modifier: Modifier = Modifier) {
    // The PC only watches the front program while this section is on screen.
    DisposableEffect(actions) {
        actions.onAutoVisible(true)
        onDispose { actions.onAutoVisible(false) }
    }
    Row(modifier.fillMaxSize().padding(vertical = Space.S), horizontalArrangement = Arrangement.spacedBy(Space.M)) {
        NowPlaying(uiState.song, actions, Modifier.width(Sizes.Camera).fillMaxHeight())
        ProgramKeys(uiState, actions, Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
private fun NowPlaying(song: Song?, actions: DeckActions, modifier: Modifier) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        if (song == null) {
            EmptyState(Icons.Filled.MusicOff, "No music playing on the PC.")
            return@Surface
        }
        val cover = remember(song.art) { decodeCover(song.art) }
        Column(
            Modifier.padding(Space.S),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Space.S),
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val shape = Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true)
                if (cover != null) {
                    Image(cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = shape.clip(MaterialTheme.shapes.small))
                } else {
                    Box(shape, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.MusicNote, contentDescription = null, modifier = Modifier.size(Sizes.IconLarge))
                    }
                }
            }
            Text(
                if (song.artist.isBlank()) song.title else "${song.title}, ${song.artist}",
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Transport(Icons.Filled.SkipPrevious, "Previous song") { actions.onMediaCommand("prev") }
                Transport(if (song.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (song.playing) "Pause" else "Play") {
                    actions.onMediaCommand("play_pause")
                }
                Transport(Icons.Filled.SkipNext, "Next song") { actions.onMediaCommand("next") }
            }
        }
    }
}

@Composable
private fun Transport(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(Sizes.Touch)) {
        Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(Sizes.IconLarge))
    }
}

@Composable
private fun ProgramKeys(uiState: DeckUiState, actions: DeckActions, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.S)) {
        val app = uiState.autoApp
        if (app == null) {
            EmptyState(Icons.Filled.Widgets, "No keys for the program in front on your PC. Open VS Code, a browser or Spotify.")
            return@Column
        }
        Text(app, style = MaterialTheme.typography.titleLarge)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = Sizes.TileMinWidth),
            horizontalArrangement = Arrangement.spacedBy(Space.S),
            verticalArrangement = Arrangement.spacedBy(Space.S),
            contentPadding = PaddingValues(bottom = Space.S),
        ) {
            items(uiState.autoButtons, key = { it.info.id }) { button ->
                DeckButtonTile(button, enabled = uiState.isConnected, onClick = { actions.onButtonClick(button.info.id) })
            }
        }
    }
}

/** A cover we cannot read is simply not shown. */
private fun decodeCover(art: String?): ImageBitmap? {
    if (art == null) return null
    val bytes = try {
        Base64.decode(art, Base64.DEFAULT)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
}
