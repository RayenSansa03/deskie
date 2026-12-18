package com.deskcompanion.coach

import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.testing.FakeServerConnection
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PcNotifierTest {
    @Test fun `sends a notify show frame when connected`() {
        val conn = FakeServerConnection(ConnectionState.Connected)
        assertTrue(ConnectionPcNotifier(conn).notify("Break", "Look away for 20 seconds"))
        val frame = Json.parseToJsonElement(conn.sent.single()).jsonObject
        assertEquals("notify.show", frame["type"]!!.jsonPrimitive.content)
        assertEquals("Look away for 20 seconds", frame["payload"]!!.jsonObject["body"]!!.jsonPrimitive.content)
    }

    @Test fun `sends nothing and reports false when not connected`() {
        val conn = FakeServerConnection(ConnectionState.Disconnected)
        assertFalse(ConnectionPcNotifier(conn).notify("t", "b"))
        assertTrue(conn.sent.isEmpty())
    }
}
