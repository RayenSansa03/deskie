package com.deskcompanion.deck

import androidx.compose.runtime.Immutable
import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.protocol.ActionInfo

enum class ButtonStatus { Idle, Pending, Success, Error }

@Immutable
data class DeckButton(val info: ActionInfo, val status: ButtonStatus = ButtonStatus.Idle)

/** The song playing on the PC; [art] is its cover as base64, when the player provides one. */
@Immutable
data class Song(val title: String, val artist: String, val playing: Boolean, val art: String?)

@Immutable
data class DeckUiState(
    val buttons: List<DeckButton> = emptyList(),
    val connection: ConnectionState = ConnectionState.Disconnected,
    /** Button waiting for the user to confirm (destructive actions such as locking the PC). */
    val confirming: DeckButton? = null,
    /** Null means "all categories". */
    val selectedCategory: String? = null,
    /** The Auto section: keys of the program in front on the PC, and the music. */
    val autoSelected: Boolean = false,
    val autoApp: String? = null,
    val autoButtons: List<DeckButton> = emptyList(),
    val song: Song? = null,
) {
    val categories: List<String> get() = buttons.map { it.info.category }.distinct()
    val visibleButtons: List<DeckButton>
        get() = if (selectedCategory == null) buttons else buttons.filter { it.info.category == selectedCategory }
    val isConnected: Boolean get() = connection == ConnectionState.Connected
}
