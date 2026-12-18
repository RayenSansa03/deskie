package com.deskcompanion.focus

import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.protocol.GpuStats
import com.deskcompanion.core.protocol.PcStats
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.pairing.PairedServer
import com.deskcompanion.testing.FakeServerConnection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StatsRepositoryTest {
    private val sample = PcStats(34, null, 18.2, 32.0, GpuStats(97, 9.1, 12.0, 72))

    private fun subscribeFrames(connection: FakeServerConnection) =
        connection.sent.count { "\"stats.subscribe\"" in it && "\"intervalMs\":1000" in it }

    @Test
    fun subscribes_once_when_connected() = runTest(UnconfinedTestDispatcher()) {
        val connection = FakeServerConnection(ConnectionState.Connected)
        ConnectionStatsRepository(connection, backgroundScope, intervalMs = 1000).start()
        assertEquals(1, subscribeFrames(connection))
    }

    @Test
    fun subscribes_again_after_every_reconnect() = runTest(UnconfinedTestDispatcher()) {
        val connection = FakeServerConnection(ConnectionState.Connecting)
        ConnectionStatsRepository(connection, backgroundScope, intervalMs = 1000).start()
        assertEquals(0, subscribeFrames(connection))
        connection.state.value = ConnectionState.Connected
        connection.state.value = ConnectionState.Failed("drop")
        connection.state.value = ConnectionState.Connecting
        connection.state.value = ConnectionState.Connected
        assertEquals(2, subscribeFrames(connection))
    }

    @Test
    fun stats_are_exposed_then_cleared_when_the_connection_drops() = runTest(UnconfinedTestDispatcher()) {
        val connection = FakeServerConnection(ConnectionState.Connected)
        val repo = ConnectionStatsRepository(connection, backgroundScope, intervalMs = 1000).also { it.start() }
        assertNull(repo.stats.value)
        connection.emit(ServerMessage.Stats(sample))
        assertEquals(sample, repo.stats.value)
        connection.state.value = ConnectionState.Failed("drop")
        assertNull(repo.stats.value)
    }

    @Test
    fun a_late_stats_frame_after_the_drop_is_not_shown_as_live() = runTest(UnconfinedTestDispatcher()) {
        val connection = FakeServerConnection(ConnectionState.Failed("drop"))
        val repo = ConnectionStatsRepository(connection, backgroundScope, intervalMs = 1000).also { it.start() }
        connection.emit(ServerMessage.Stats(sample))
        assertNull(repo.stats.value)
    }

    @Test
    fun process_finished_events_are_re_emitted_and_other_messages_ignored() = runTest(UnconfinedTestDispatcher()) {
        val connection = FakeServerConnection(ConnectionState.Connected)
        val repo = ConnectionStatsRepository(connection, backgroundScope, intervalMs = 1000).also { it.start() }
        val seen = mutableListOf<ServerMessage.ProcessFinished>()
        backgroundScope.launch { repo.processFinished.collect { seen += it } }
        connection.emit(ServerMessage.Pong)
        connection.emit(ServerMessage.ProcessFinished("train.py", 4312, 14400))
        assertEquals(listOf(ServerMessage.ProcessFinished("train.py", 4312, 14400)), seen)
    }
}
