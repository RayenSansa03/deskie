package com.deskcompanion.deck

import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.protocol.ActionInfo
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.testing.FakeServerConnection
import com.deskcompanion.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DeckViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val mute = ActionInfo("mute_mic", "Mute mic", "mic_off", "audio")
    private val lock = ActionInfo("lock_pc", "Lock PC", "lock", "system", confirm = true)
    private val next = ActionInfo("next", "Next", "skip_next", "media")

    private var ids = 0
    private fun TestScope.vm(conn: FakeServerConnection = FakeServerConnection()): Pair<DeckViewModel, FakeServerConnection> {
        conn.catalog.value = listOf(mute, lock, next)
        val vm = DeckViewModel(conn) { "req-${++ids}" }
        backgroundScope.launch { vm.uiState.collect { } } // activates stateIn (WhileSubscribed)
        runCurrent()
        return vm to conn
    }

    private fun DeckUiState.status(id: String) = buttons.first { it.info.id == id }.status
    private fun String.actionId() = Json.parseToJsonElement(this).jsonObject.getValue("payload").jsonObject.getValue("actionId").jsonPrimitive.content

    @Test
    fun actions_list_populates_buttons() = runTest(main.dispatcher) {
        val (vm, _) = vm()
        assertEquals(listOf("mute_mic", "lock_pc", "next"), vm.uiState.value.buttons.map { it.info.id })
        assertTrue(vm.uiState.value.buttons.all { it.status == ButtonStatus.Idle })
    }

    @Test
    fun click_sends_actionRun_and_sets_Pending() = runTest(main.dispatcher) {
        val (vm, conn) = vm()
        vm.onButtonClick("mute_mic"); runCurrent()
        assertEquals(1, conn.sent.size)
        assertEquals("mute_mic", conn.sent.single().actionId())
        assertTrue(conn.sent.single().contains("req-1"))
        assertEquals(ButtonStatus.Pending, vm.uiState.value.status("mute_mic"))
    }

    @Test
    fun ActionResult_ok_sets_Success_then_returns_to_Idle() = runTest(main.dispatcher) {
        val (vm, conn) = vm()
        vm.onButtonClick("mute_mic"); runCurrent()
        conn.emit(ServerMessage.ActionResult("req-1", ok = true, error = null)); runCurrent()
        assertEquals(ButtonStatus.Success, vm.uiState.value.status("mute_mic"))
        advanceTimeBy(2_000); runCurrent()
        assertEquals(ButtonStatus.Idle, vm.uiState.value.status("mute_mic"))
    }

    @Test
    fun ActionResult_error_sets_Error() = runTest(main.dispatcher) {
        val (vm, conn) = vm()
        vm.onButtonClick("mute_mic"); runCurrent()
        conn.emit(ServerMessage.ActionResult("req-1", ok = false, error = "execution_failed")); runCurrent()
        assertEquals(ButtonStatus.Error, vm.uiState.value.status("mute_mic"))
        advanceTimeBy(4_000); runCurrent()
        assertEquals(ButtonStatus.Idle, vm.uiState.value.status("mute_mic"))
    }

    @Test
    fun double_tap_while_pending_sends_only_one_request() = runTest(main.dispatcher) {
        val (vm, conn) = vm()
        vm.onButtonClick("mute_mic"); vm.onButtonClick("mute_mic"); vm.onButtonClick("mute_mic"); runCurrent()
        assertEquals(1, conn.sent.size)
    }

    @Test
    fun confirm_button_requires_confirmation_before_sending() = runTest(main.dispatcher) {
        val (vm, conn) = vm()
        vm.onButtonClick("lock_pc"); runCurrent()
        assertEquals("lock_pc", vm.uiState.value.confirming?.info?.id)
        assertTrue(conn.sent.isEmpty())

        vm.onConfirm(); runCurrent()
        assertNull(vm.uiState.value.confirming)
        assertEquals("lock_pc", conn.sent.single().actionId())
    }

    @Test
    fun dismissing_confirmation_sends_nothing() = runTest(main.dispatcher) {
        val (vm, conn) = vm()
        vm.onButtonClick("lock_pc"); vm.onDismissConfirm(); runCurrent()
        assertNull(vm.uiState.value.confirming)
        assertTrue(conn.sent.isEmpty())
    }

    @Test
    fun clicks_are_ignored_while_not_Connected() = runTest(main.dispatcher) {
        val (vm, conn) = vm(FakeServerConnection(ConnectionState.Connecting))
        vm.onButtonClick("mute_mic"); vm.onButtonClick("lock_pc"); runCurrent()
        assertTrue(conn.sent.isEmpty())
        assertNull(vm.uiState.value.confirming)
        assertEquals(ConnectionState.Connecting, vm.uiState.value.connection)
    }

    @Test
    fun pending_resets_when_connection_drops() = runTest(main.dispatcher) {
        val (vm, conn) = vm()
        vm.onButtonClick("mute_mic"); runCurrent()
        conn.state.value = ConnectionState.Failed("lost"); runCurrent()
        assertEquals(ButtonStatus.Idle, vm.uiState.value.status("mute_mic"))
    }

    @Test
    fun result_for_unknown_request_id_is_ignored() = runTest(main.dispatcher) {
        val (vm, conn) = vm()
        vm.onButtonClick("mute_mic"); runCurrent()
        conn.emit(ServerMessage.ActionResult("someone-else", ok = true, error = null)); runCurrent()
        assertEquals(ButtonStatus.Pending, vm.uiState.value.status("mute_mic"))
    }

    @Test
    fun unknown_button_id_is_ignored() = runTest(main.dispatcher) {
        val (vm, conn) = vm()
        vm.onButtonClick("format_c"); runCurrent()
        assertTrue(conn.sent.isEmpty())
    }

    @Test
    fun category_selection_filters_visible_buttons() = runTest(main.dispatcher) {
        val (vm, _) = vm()
        assertEquals(listOf("audio", "system", "media"), vm.uiState.value.categories)
        assertEquals(3, vm.uiState.value.visibleButtons.size)
        vm.onCategorySelected("system"); runCurrent()
        assertEquals(listOf("lock_pc"), vm.uiState.value.visibleButtons.map { it.info.id })
        vm.onCategorySelected(null); runCurrent()
        assertEquals(3, vm.uiState.value.visibleButtons.size)
    }
}
