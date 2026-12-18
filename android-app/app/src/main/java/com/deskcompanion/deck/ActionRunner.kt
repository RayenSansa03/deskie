package com.deskcompanion.deck

import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.core.protocol.ProtocolCodec
import com.deskcompanion.core.protocol.ServerMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Sends actions to the PC and tracks each key's pending, done or failed state. Main thread only. */
class ActionRunner(
    private val connection: ServerConnection,
    private val scope: CoroutineScope,
    private val newRequestId: () -> String,
) {
    private val _statuses = MutableStateFlow<Map<String, ButtonStatus>>(emptyMap())
    val statuses: StateFlow<Map<String, ButtonStatus>> = _statuses.asStateFlow()

    /** request id → action id for requests awaiting `action.result`. */
    private val inFlight = mutableMapOf<String, String>()

    init {
        // Results and drops must be handled for the owner's whole life, whether or not the UI is collecting.
        connection.messages.onEach { message ->
            if (message is ServerMessage.ActionResult) {
                val actionId = inFlight.remove(message.id) ?: return@onEach
                showResult(actionId, if (message.ok) ButtonStatus.Success else ButtonStatus.Error)
            }
        }.launchIn(scope)
        connection.state.onEach { if (it != ConnectionState.Connected) dropPending() }.launchIn(scope)
    }

    fun run(actionId: String) {
        val requestId = newRequestId()
        if (connection.send(ProtocolCodec.actionRun(requestId, actionId))) {
            inFlight[requestId] = actionId
            setStatus(actionId, ButtonStatus.Pending)
        } else {
            showResult(actionId, ButtonStatus.Error)
        }
    }

    private fun dropPending() {
        inFlight.clear()
        _statuses.update { map -> map.filterValues { it != ButtonStatus.Pending } }
    }

    private fun showResult(actionId: String, status: ButtonStatus) {
        setStatus(actionId, status)
        scope.launch {
            delay(if (status == ButtonStatus.Success) SUCCESS_VISIBLE_MS else ERROR_VISIBLE_MS)
            // Only clear our own result; a newer press may already have moved on.
            _statuses.update { if (it[actionId] == status) it - actionId else it }
        }
    }

    private fun setStatus(actionId: String, status: ButtonStatus) = _statuses.update { it + (actionId to status) }

    private companion object {
        const val SUCCESS_VISIBLE_MS = 1_500L
        const val ERROR_VISIBLE_MS = 3_000L
    }
}
