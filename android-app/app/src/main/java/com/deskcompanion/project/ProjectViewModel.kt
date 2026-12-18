package com.deskcompanion.project

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.core.protocol.ActionInfo
import com.deskcompanion.core.protocol.ProjectInfo
import com.deskcompanion.core.protocol.ProtocolCodec
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.deck.ActionRunner
import com.deskcompanion.deck.ButtonStatus
import com.deskcompanion.deck.DeckButton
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

@Immutable
data class ProjectUiState(
    val project: ProjectInfo? = null,
    val keys: List<DeckButton> = emptyList(),
    val connected: Boolean = false,
    val pulling: Boolean = false,
    val pullMessage: String? = null,
)

@Stable
interface ProjectActions {
    /** The tab came on or off screen: the PC only reads the repository while it is shown. */
    fun onVisible(visible: Boolean) {}
    fun onKey(id: String) {}
    fun onPull() {}
}

@HiltViewModel
class ProjectViewModel internal constructor(
    private val connection: ServerConnection,
    private val newRequestId: () -> String,
) : ViewModel(), ProjectActions {

    @Inject constructor(connection: ServerConnection) : this(connection, { UUID.randomUUID().toString() })

    private val runner = ActionRunner(connection, viewModelScope, newRequestId)
    private val data = MutableStateFlow(Data())
    private var visible = false

    private data class Data(
        val project: ProjectInfo? = null,
        val actions: List<ActionInfo> = emptyList(),
        val pulling: Boolean = false,
        val pullMessage: String? = null,
    )

    val uiState: StateFlow<ProjectUiState> = combine(data, runner.statuses, connection.state) { d, statuses, state ->
        ProjectUiState(
            project = d.project,
            keys = d.actions.map { DeckButton(it, statuses[it.id] ?: ButtonStatus.Idle) },
            connected = state == ConnectionState.Connected,
            pulling = d.pulling,
            pullMessage = d.pullMessage,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProjectUiState())

    init {
        connection.messages.onEach { message ->
            when (message) {
                is ServerMessage.ProjectUpdate -> data.update { it.copy(project = message.project, actions = message.actions) }
                is ServerMessage.PullResult -> data.update { it.copy(pulling = false, pullMessage = pullText(message.result)) }
                else -> Unit
            }
        }.launchIn(viewModelScope)
        connection.state.onEach {
            if (it != ConnectionState.Connected) {
                data.value = Data() // old numbers must never look live
            } else if (visible) {
                connection.send(ProtocolCodec.projectSubscribe()) // the PC forgets us on every reconnect
            }
        }.launchIn(viewModelScope)
    }

    override fun onVisible(visible: Boolean) {
        if (visible == this.visible) return
        this.visible = visible
        connection.send(if (visible) ProtocolCodec.projectSubscribe() else ProtocolCodec.projectUnsubscribe())
    }

    /** Keys that ask for confirmation belong on the Deck, which has the dialog. */
    override fun onKey(id: String) {
        val key = data.value.actions.firstOrNull { it.id == id } ?: return
        if (key.confirm || runner.statuses.value[id] == ButtonStatus.Pending) return
        runner.run(id)
    }

    override fun onPull() {
        if (data.value.pulling) return
        if (connection.send(ProtocolCodec.projectPull(newRequestId()))) {
            data.update { it.copy(pulling = true, pullMessage = null) }
        }
    }

    private fun pullText(result: String) = when (result) {
        "updated" -> "Updated"
        "up_to_date" -> "Already up to date"
        "no_remote" -> "No online copy to pull from"
        else -> "Pull failed: check it on the PC"
    }
}
