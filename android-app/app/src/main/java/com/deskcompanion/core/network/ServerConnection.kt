package com.deskcompanion.core.network

import com.deskcompanion.core.protocol.ActionInfo
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.pairing.PairedServer
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState

    /** The server accepted our `hello`; actions can be sent. */
    data object Connected : ConnectionState

    /** Connection lost or refused for a reason that may pass; retried unless [reason] is terminal. */
    data class Failed(val reason: String) : ConnectionState

    /** The PC rejected our device token: the phone must be paired again. Never retried. */
    data object Unauthorized : ConnectionState
}

/** The single authenticated link to the paired PC. */
interface ServerConnection {
    val state: StateFlow<ConnectionState>

    /** Every decoded frame from the PC (no replay: use [catalog] for the button list). */
    val messages: SharedFlow<ServerMessage>

    /** Latest `actions.list`; empty while disconnected. Kept here so late subscribers never miss it. */
    val catalog: StateFlow<List<ActionInfo>>

    fun start(server: PairedServer)
    fun send(text: String): Boolean
    fun stop()
}
