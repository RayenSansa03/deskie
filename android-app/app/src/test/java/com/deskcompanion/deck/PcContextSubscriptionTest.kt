package com.deskcompanion.deck

import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.testing.FakeServerConnection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PcContextSubscriptionTest {
    private val connection = FakeServerConnection()
    private fun count(type: String) = connection.sent.count { it.contains("\"$type\"") }

    @Test fun the_feed_stays_on_while_anyone_needs_it() = runTest {
        val feed = PcContextSubscription(connection, backgroundScope)
        runCurrent()
        feed.acquire()
        feed.acquire()
        assertEquals(1, count("context.subscribe"))
        feed.release()
        assertEquals(0, count("context.unsubscribe"))
        feed.release()
        assertEquals(1, count("context.unsubscribe"))
    }

    @Test fun it_subscribes_again_after_a_reconnect() = runTest {
        val feed = PcContextSubscription(connection, backgroundScope)
        feed.acquire()
        runCurrent()
        connection.state.value = ConnectionState.Disconnected
        runCurrent()
        connection.state.value = ConnectionState.Connected
        runCurrent()
        assertEquals(2, count("context.subscribe"))
    }
}
