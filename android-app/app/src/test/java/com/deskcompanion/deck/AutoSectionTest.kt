package com.deskcompanion.deck

import com.deskcompanion.core.protocol.ActionInfo
import com.deskcompanion.core.protocol.ProtocolCodec
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.testing.FakeServerConnection
import com.deskcompanion.testing.MainDispatcherRule
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AutoSectionTest {
    @get:Rule val main = MainDispatcherRule()

    private val save = ActionInfo("code_save", "Save", "folder", "auto")

    @Test fun `the program and song frames are decoded`() {
        val context = ProtocolCodec.decode(
            """{"v":1,"type":"context.update","payload":{"app":"VS Code","actions":[{"id":"code_save","label":"Save","icon":"folder","category":"auto"}]}}""",
        )
        assertEquals(ServerMessage.ContextUpdate("VS Code", listOf(save)), context)
        val media = ProtocolCodec.decode(
            """{"v":1,"type":"media.update","payload":{"title":"Song","artist":"Band","playing":true,"art":null}}""",
        )
        assertEquals(ServerMessage.MediaUpdate("Song", "Band", true, null), media)
    }

    @Test fun `opening the section subscribes and leaving it unsubscribes`() = runTest(main.dispatcher) {
        val connection = FakeServerConnection()
        val vm = DeckViewModel(connection) { "r1" }
        vm.onAutoVisible(true)
        runCurrent()
        assertTrue(connection.sent.last().contains("\"context.subscribe\""))
        vm.onAutoVisible(false)
        runCurrent()
        assertTrue(connection.sent.last().contains("\"context.unsubscribe\""))
    }

    @Test fun `keys of the front program can be run and the song is shown`() = runTest(main.dispatcher) {
        val connection = FakeServerConnection()
        val vm = DeckViewModel(connection) { "r1" }
        vm.uiState.launchIn(backgroundScope)
        runCurrent()
        connection.emit(ServerMessage.ContextUpdate("VS Code", listOf(save)))
        connection.emit(ServerMessage.MediaUpdate("Song", "Band", true, null))
        runCurrent()
        assertEquals("VS Code", vm.uiState.value.autoApp)
        assertEquals("Song", vm.uiState.value.song?.title)
        vm.onButtonClick("code_save")
        assertTrue(connection.sent.last().contains("\"code_save\""))
        vm.onMediaCommand("next")
        assertTrue(connection.sent.last().contains("\"media.control\""))
        connection.emit(ServerMessage.MediaUpdate(null, null, false, null))
        runCurrent()
        assertNull(vm.uiState.value.song)
    }
}
