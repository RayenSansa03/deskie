package com.deskcompanion.coach

import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.core.protocol.ProtocolCodec

/** Mirrors a coach alert to the PC as a Windows toast. Best effort: false means it was not sent. */
interface PcNotifier {
    fun notify(title: String, body: String): Boolean
}

class ConnectionPcNotifier(private val connection: ServerConnection) : PcNotifier {
    override fun notify(title: String, body: String): Boolean {
        if (connection.state.value != ConnectionState.Connected) return false
        return connection.send(ProtocolCodec.notifyShow(title, body))
    }
}
