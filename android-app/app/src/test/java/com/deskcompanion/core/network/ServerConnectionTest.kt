package com.deskcompanion.core.network

import com.deskcompanion.pairing.PairedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** Real sockets against MockWebServer, real time, tiny backoff: deterministic by awaiting states. */
class ServerConnectionTest {
    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope
    private val backoffAttempts = CopyOnWriteArrayList<Int>()

    @Before fun setUp() {
        server = MockWebServer().also { it.start() }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }

    @After fun tearDown() {
        scope.cancel()
        runCatching { server.close() }
    }

    private fun connection() = OkHttpServerConnection(
        client = OkHttpClient(),
        scope = scope,
        appVersion = "1.0",
        backoffMs = { attempt -> backoffAttempts += attempt; 30L },
    )

    private fun paired() = PairedServer(server.hostName, server.port, "dev-token", "RAYEN-PC")

    private suspend fun OkHttpServerConnection.await(target: ConnectionState) =
        withTimeout(5_000) { state.first { it == target } }

    /** Server that answers the first frame (`hello`) with [onHello]. */
    private fun upgrade(received: MutableList<String> = CopyOnWriteArrayList(), onHello: (WebSocket) -> Unit): MockResponse =
        MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                received += text
                if (received.size == 1) onHello(webSocket)
            }
        }).build()

    private fun helloOk(ws: WebSocket) {
        ws.send("""{"v":1,"type":"hello.ok","payload":{"serverName":"RAYEN-PC","catalogVersion":7}}""")
        ws.send("""{"v":1,"type":"actions.list","payload":{"actions":[{"id":"mute_mic","label":"Mute mic","icon":"mic_off","category":"audio","confirm":false}]}}""")
    }

    @Test
    fun backoff_doubles_from_one_second_and_caps_at_thirty() {
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 16000L, 30000L, 30000L), (0..6).map(::defaultBackoffMs))
        assertEquals(30000L, defaultBackoffMs(500))
    }

    @Test
    fun connects_sends_hello_and_reaches_Connected_on_HelloOk() = runBlocking {
        val received = CopyOnWriteArrayList<String>()
        server.enqueue(upgrade(received, ::helloOk))
        val conn = connection()

        conn.start(paired())
        conn.await(ConnectionState.Connected)

        assertTrue(received.first().contains("\"type\":\"hello\"") && received.first().contains("dev-token"))
        withTimeout(5_000) { conn.catalog.first { it.isNotEmpty() } }
        assertEquals("mute_mic", conn.catalog.value.single().id)
        conn.stop()
    }

    @Test
    fun hello_error_or_close_4401_goes_Unauthorized_and_does_not_retry() = runBlocking {
        server.enqueue(upgrade { ws ->
            ws.send("""{"v":1,"type":"hello.error","payload":{"code":"bad_token"}}""")
            ws.close(4401, "unauthorized")
        })
        val conn = connection()

        conn.start(paired())
        conn.await(ConnectionState.Unauthorized)
        delay(300) // a retry (30 ms backoff) would have shown up by now

        assertEquals(1, server.requestCount)
        assertEquals(ConnectionState.Unauthorized, conn.state.value)
        assertTrue(backoffAttempts.isEmpty())
        conn.stop()
    }

    @Test
    fun close_4401_without_hello_error_is_also_Unauthorized() = runBlocking {
        server.enqueue(upgrade { ws -> ws.close(4401, "unauthorized") })
        val conn = connection()
        conn.start(paired())
        conn.await(ConnectionState.Unauthorized)
        conn.stop()
    }

    @Test
    fun protocol_mismatch_is_terminal_Failed_not_Unauthorized() = runBlocking {
        server.enqueue(upgrade { ws ->
            ws.send("""{"v":1,"type":"hello.error","payload":{"code":"protocol"}}""")
            ws.close(4400, "protocol")
        })
        val conn = connection()
        conn.start(paired())
        withTimeout(5_000) { conn.state.first { it is ConnectionState.Failed } }
        delay(200)
        assertEquals(1, server.requestCount)
        assertTrue(conn.state.value is ConnectionState.Failed)
        conn.stop()
    }

    @Test
    fun server_drop_triggers_reconnect_with_backoff() = runBlocking {
        server.enqueue(upgrade { ws -> helloOk(ws); ws.close(1001, "going away") })
        server.enqueue(upgrade(onHello = ::helloOk))
        val conn = connection()

        conn.start(paired())
        withTimeout(5_000) { conn.state.first { it is ConnectionState.Failed } } // dropped
        conn.await(ConnectionState.Connected) // reconnected

        assertEquals(2, server.requestCount)
        assertEquals(0, backoffAttempts.first())
        conn.stop()
    }

    @Test
    fun stop_cancels_reconnects() = runBlocking {
        repeat(10) { server.enqueue(MockResponse.Builder().code(500).build()) }
        val conn = connection()

        conn.start(paired())
        withTimeout(5_000) { conn.state.first { it is ConnectionState.Failed } }
        conn.stop()
        val countAfterStop = server.requestCount
        delay(300)

        assertEquals(countAfterStop, server.requestCount)
        assertEquals(ConnectionState.Disconnected, conn.state.value)
    }

    @Test
    fun send_returns_false_when_not_connected_and_true_when_connected() = runBlocking {
        val received = CopyOnWriteArrayList<String>()
        server.enqueue(upgrade(received, ::helloOk))
        val conn = connection()
        assertFalse(conn.send("x"))

        conn.start(paired())
        conn.await(ConnectionState.Connected)
        assertTrue(conn.send("""{"v":1,"type":"ping","payload":{}}"""))
        withTimeout(5_000) { while (received.size < 2) delay(10) }
        assertTrue(received[1].contains("ping"))

        conn.stop()
        assertFalse(conn.send("x"))
    }
}
