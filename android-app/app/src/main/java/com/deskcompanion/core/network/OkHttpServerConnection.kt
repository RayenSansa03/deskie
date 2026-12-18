package com.deskcompanion.core.network

import com.deskcompanion.core.protocol.ActionInfo
import com.deskcompanion.core.protocol.ProtocolCodec
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.pairing.PairedServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/** 1 s, 2 s, 4 s … capped at 30 s. */
fun defaultBackoffMs(attempt: Int): Long = (1_000L shl attempt.coerceIn(0, 5)).coerceAtMost(30_000L)

private const val CLOSE_PROTOCOL = 4400
private const val CLOSE_UNAUTHORIZED = 4401

/**
 * Keeps one WebSocket to the PC alive: sends `hello`, reconnects with backoff, and stops for good
 * when the PC rejects the device token. Owns [scope] on purpose (app-lifetime, started/stopped explicitly).
 */
class OkHttpServerConnection(
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
    private val appVersion: String,
    private val backoffMs: (attempt: Int) -> Long = ::defaultBackoffMs,
) : ServerConnection {

    private sealed interface Outcome {
        data class Dropped(val reason: String) : Outcome
        data class Terminal(val state: ConnectionState) : Outcome
    }

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<ServerMessage>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val messages: SharedFlow<ServerMessage> = _messages.asSharedFlow()

    private val _catalog = MutableStateFlow<List<ActionInfo>>(emptyList())
    override val catalog: StateFlow<List<ActionInfo>> = _catalog.asStateFlow()

    @Volatile private var socket: WebSocket? = null
    private var job: Job? = null

    @Synchronized
    override fun start(server: PairedServer) {
        job?.cancel()
        socket?.cancel()
        job = scope.launch { runLoop(server) }
    }

    @Synchronized
    override fun stop() {
        job?.cancel()
        job = null
        socket?.cancel()
        socket = null
        _catalog.value = emptyList()
        _state.value = ConnectionState.Disconnected
    }

    override fun send(text: String): Boolean =
        _state.value == ConnectionState.Connected && socket?.send(text) == true

    private suspend fun runLoop(server: PairedServer) {
        var attempt = 0
        while (true) {
            _state.value = ConnectionState.Connecting
            when (val outcome = connectOnce(server, onConnected = { attempt = 0 })) {
                is Outcome.Terminal -> {
                    _catalog.value = emptyList()
                    _state.value = outcome.state
                    return
                }
                is Outcome.Dropped -> {
                    _catalog.value = emptyList()
                    _state.value = ConnectionState.Failed(outcome.reason)
                    delay(backoffMs(attempt++))
                }
            }
        }
    }

    /** Suspends until this socket ends (or the coroutine is cancelled, which cancels the socket). */
    private suspend fun connectOnce(server: PairedServer, onConnected: () -> Unit): Outcome {
        val done = CompletableDeferred<Outcome>()
        val url = HttpUrl.Builder().scheme("http").host(server.host).port(server.port).addPathSegment("ws").build()
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(ProtocolCodec.hello(server.deviceToken, appVersion))
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val message = ProtocolCodec.decode(text)
                when (message) {
                    is ServerMessage.HelloOk -> {
                        onConnected()
                        _state.value = ConnectionState.Connected
                    }
                    is ServerMessage.HelloError -> done.complete(
                        if (message.code == "protocol") {
                            Outcome.Terminal(ConnectionState.Failed("This app and the PC server speak different versions."))
                        } else {
                            Outcome.Terminal(ConnectionState.Unauthorized)
                        },
                    )
                    is ServerMessage.ActionsList -> _catalog.value = message.actions
                    else -> Unit
                }
                _messages.tryEmit(message)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                done.complete(outcomeForClose(code))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                done.complete(outcomeForClose(code))
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                done.complete(Outcome.Dropped(t.message ?: "connection failed"))
            }
        }
        val ws = client.newWebSocket(Request.Builder().url(url).build(), listener)
        socket = ws
        try {
            return done.await()
        } finally {
            ws.cancel()
            if (socket === ws) socket = null
        }
    }

    private fun outcomeForClose(code: Int): Outcome = when (code) {
        CLOSE_UNAUTHORIZED -> Outcome.Terminal(ConnectionState.Unauthorized)
        CLOSE_PROTOCOL -> Outcome.Terminal(ConnectionState.Failed("This app and the PC server speak different versions."))
        else -> Outcome.Dropped("connection closed ($code)")
    }
}
