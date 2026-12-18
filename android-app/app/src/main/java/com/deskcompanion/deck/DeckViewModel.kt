package com.deskcompanion.deck

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.core.protocol.ActionInfo
import com.deskcompanion.core.protocol.ProtocolCodec
import com.deskcompanion.core.protocol.ServerMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.util.UUID
import javax.inject.Inject

@Stable
interface DeckActions {
    fun onButtonClick(id: String)
    fun onConfirm()
    fun onDismissConfirm()
    fun onCategorySelected(category: String?)
    fun onAutoSelected() {}
    /** The Auto section came on or off screen: the PC only reports while it is shown. */
    fun onAutoVisible(visible: Boolean) {}
    fun onMediaCommand(command: String) {}
}

@HiltViewModel
class DeckViewModel internal constructor(
    private val connection: ServerConnection,
    sharedFeed: PcContextSubscription? = null,
    private val newRequestId: () -> String,
) : ViewModel(), DeckActions {

    @Inject constructor(connection: ServerConnection, feed: PcContextSubscription) :
        this(connection, feed, { UUID.randomUUID().toString() })

    private val contextFeed = sharedFeed ?: PcContextSubscription(connection, viewModelScope)
    private val runner = ActionRunner(connection, viewModelScope, newRequestId)
    private val statuses = runner.statuses
    private val confirmingId = MutableStateFlow<String?>(null)
    private val selectedCategory = MutableStateFlow<String?>(null)
    private val auto = MutableStateFlow(Auto())
    private var autoVisible = false

    private data class Auto(
        val selected: Boolean = false,
        val app: String? = null,
        val actions: List<ActionInfo> = emptyList(),
        val song: Song? = null,
    )


    private val deck = combine(
        connection.catalog, connection.state, statuses, confirmingId, selectedCategory,
    ) { catalog, connectionState, statusById, confirming, category ->
        val buttons = catalog.map { DeckButton(it, statusById[it.id] ?: ButtonStatus.Idle) }
        DeckUiState(buttons, connectionState, buttons.firstOrNull { it.info.id == confirming }, category)
    }

    val uiState: StateFlow<DeckUiState> = combine(deck, auto, statuses, confirmingId) { base, a, statusById, confirming ->
        val autoButtons = a.actions.map { DeckButton(it, statusById[it.id] ?: ButtonStatus.Idle) }
        base.copy(
            confirming = base.confirming ?: autoButtons.firstOrNull { it.info.id == confirming },
            autoSelected = a.selected,
            autoApp = a.app,
            autoButtons = autoButtons,
            song = a.song,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeckUiState())

    init {
        // Results and drops must be handled for the ViewModel's whole life, whether or not the UI is collecting.
        connection.messages.onEach(::onServerMessage).launchIn(viewModelScope)
        connection.state.onEach {
            if (it != ConnectionState.Connected) {
                auto.update { a -> a.copy(app = null, actions = emptyList(), song = null) }
            }
        }.launchIn(viewModelScope)
    }

    override fun onButtonClick(id: String) {
        val button = (connection.catalog.value + auto.value.actions).firstOrNull { it.id == id } ?: return
        if (connection.state.value != ConnectionState.Connected) return
        if (statuses.value[id] == ButtonStatus.Pending) return
        if (button.confirm) confirmingId.value = id else runner.run(id)
    }

    override fun onConfirm() {
        val id = confirmingId.value ?: return
        confirmingId.value = null
        if (connection.state.value == ConnectionState.Connected && statuses.value[id] != ButtonStatus.Pending) runner.run(id)
    }

    override fun onDismissConfirm() {
        confirmingId.value = null
    }

    override fun onCategorySelected(category: String?) {
        selectedCategory.value = category
        auto.update { it.copy(selected = false) }
    }

    override fun onAutoSelected() = auto.update { it.copy(selected = true) }

    override fun onAutoVisible(visible: Boolean) {
        if (visible == autoVisible) return
        autoVisible = visible
        if (visible) contextFeed.acquire() else contextFeed.release()
    }

    override fun onMediaCommand(command: String) {
        connection.send(ProtocolCodec.mediaControl(command))
    }

    private fun onServerMessage(message: ServerMessage) {
        when (message) {
            is ServerMessage.ContextUpdate -> auto.update { it.copy(app = message.app, actions = message.actions) }
            is ServerMessage.MediaUpdate -> auto.update {
                it.copy(song = message.title?.let { title -> Song(title, message.artist.orEmpty(), message.playing, message.art) })
            }
            else -> Unit
        }
    }

}
