package com.deskcompanion.deck

import com.deskcompanion.core.di.ApplicationScope
import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.core.protocol.ProtocolCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The PC's "front program and music" feed, shared by the Auto section and the robot: it stays on while
 * anyone holds it, and is asked for again after a reconnect.
 */
@Singleton
class PcContextSubscription @Inject constructor(
    private val connection: ServerConnection,
    @ApplicationScope scope: CoroutineScope,
) {
    private var holders = 0

    init {
        connection.state.drop(1).onEach {
            if (it == ConnectionState.Connected && synchronized(this) { holders > 0 }) {
                connection.send(ProtocolCodec.contextSubscribe())
            }
        }.launchIn(scope)
    }

    @Synchronized
    fun acquire() {
        if (holders++ == 0) connection.send(ProtocolCodec.contextSubscribe())
    }

    @Synchronized
    fun release() {
        if (holders > 0 && --holders == 0) connection.send(ProtocolCodec.contextUnsubscribe())
    }
}
