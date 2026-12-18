package com.deskcompanion.testing

import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.core.protocol.ActionInfo
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.pairing.PairedServer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Hand-written test double: scripted state, records everything the code under test sends. */
class FakeServerConnection(initial: ConnectionState = ConnectionState.Connected) : ServerConnection {
    override val state = MutableStateFlow(initial)
    override val catalog = MutableStateFlow<List<ActionInfo>>(emptyList())
    private val _messages = MutableSharedFlow<ServerMessage>(extraBufferCapacity = 16)
    override val messages: SharedFlow<ServerMessage> = _messages
    val sent = mutableListOf<String>()
    var started: PairedServer? = null
    var stopped = false

    override fun start(server: PairedServer) { started = server }
    override fun stop() { stopped = true }

    override fun send(text: String): Boolean {
        if (state.value != ConnectionState.Connected) return false
        sent += text
        return true
    }

    suspend fun emit(message: ServerMessage) = _messages.emit(message)
}
