package com.deskcompanion.focus

import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.core.protocol.PcStats
import com.deskcompanion.core.protocol.ProtocolCodec
import com.deskcompanion.core.protocol.ServerMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Live PC numbers and "a long process finished" events, as seen through the PC connection. */
interface StatsRepository {
    /** Latest sample; null whenever the PC is not connected, so old numbers are never shown as live. */
    val stats: StateFlow<PcStats?>
    val processFinished: SharedFlow<ServerMessage.ProcessFinished>
}

class ConnectionStatsRepository(
    private val connection: ServerConnection,
    private val scope: CoroutineScope,
    private val intervalMs: Int = 1000,
) : StatsRepository {
    private val _stats = MutableStateFlow<PcStats?>(null)
    override val stats: StateFlow<PcStats?> = _stats.asStateFlow()

    private val _processFinished = MutableSharedFlow<ServerMessage.ProcessFinished>(extraBufferCapacity = 8)
    override val processFinished: SharedFlow<ServerMessage.ProcessFinished> = _processFinished.asSharedFlow()

    /** Begin following the connection. Called once, from the DI provider. */
    fun start() {
        scope.launch {
            connection.messages.collect { message ->
                when (message) {
                    is ServerMessage.Stats -> if (connection.state.value == ConnectionState.Connected) _stats.value = message.stats
                    is ServerMessage.ProcessFinished -> _processFinished.tryEmit(message)
                    else -> Unit
                }
            }
        }
        scope.launch {
            connection.state.collect { state ->
                if (state == ConnectionState.Connected) {
                    connection.send(ProtocolCodec.statsSubscribe(intervalMs)) // the server forgets us on every reconnect
                } else {
                    _stats.value = null
                }
            }
        }
    }
}
