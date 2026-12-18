package com.deskcompanion.project

import com.deskcompanion.core.protocol.ActionInfo
import com.deskcompanion.core.protocol.ProjectInfo
import com.deskcompanion.core.protocol.ProtocolCodec
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.deck.ButtonStatus
import com.deskcompanion.testing.FakeServerConnection
import com.deskcompanion.testing.MainDispatcherRule
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ProjectViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val vscode = ActionInfo("proj_vscode", "VS Code", "script", "project")
    private val project = ProjectInfo("demo", "main", 2, 1, 0, 1_700_000_000L, "first")

    @Test fun `the project frames are decoded`() {
        val update = ProtocolCodec.decode(
            """{"v":1,"type":"project.update","payload":{"name":"demo","branch":"main","changed":2,"ahead":1,"behind":0,"lastCommitAt":1700000000,"lastSubject":"first","actions":[{"id":"proj_vscode","label":"VS Code","icon":"script","category":"project"}]}}""",
        )
        assertEquals(ServerMessage.ProjectUpdate(project, listOf(vscode)), update)
        val pull = ProtocolCodec.decode("""{"v":1,"type":"project.pull.result","payload":{"result":"updated"}}""")
        assertEquals(ServerMessage.PullResult("updated"), pull)
    }

    @Test fun `the screen subscribes while shown`() = runTest(main.dispatcher) {
        val connection = FakeServerConnection()
        val vm = ProjectViewModel(connection) { "r1" }
        vm.onVisible(true)
        assertTrue(connection.sent.last().contains("\"project.subscribe\""))
        vm.onVisible(false)
        assertTrue(connection.sent.last().contains("\"project.unsubscribe\""))
    }

    @Test fun `keys run on the PC and report back`() = runTest(main.dispatcher) {
        val connection = FakeServerConnection()
        val vm = ProjectViewModel(connection) { "r1" }
        vm.uiState.launchIn(backgroundScope)
        runCurrent()
        connection.emit(ServerMessage.ProjectUpdate(project, listOf(vscode)))
        runCurrent()
        assertEquals(project, vm.uiState.value.project)
        vm.onKey("proj_vscode")
        runCurrent()
        assertTrue(connection.sent.last().contains("\"proj_vscode\""))
        assertEquals(ButtonStatus.Pending, vm.uiState.value.keys.single().status)
        connection.emit(ServerMessage.ActionResult("r1", true, null))
        runCurrent()
        assertEquals(ButtonStatus.Success, vm.uiState.value.keys.single().status)
    }

    @Test fun `a pull is sent once and its outcome is shown`() = runTest(main.dispatcher) {
        val connection = FakeServerConnection()
        val vm = ProjectViewModel(connection) { "r1" }
        vm.uiState.launchIn(backgroundScope)
        runCurrent()
        vm.onPull()
        vm.onPull()
        runCurrent()
        assertEquals(1, connection.sent.count { it.contains("\"project.pull\"") })
        assertTrue(vm.uiState.value.pulling)
        connection.emit(ServerMessage.PullResult("up_to_date"))
        runCurrent()
        assertEquals("Already up to date", vm.uiState.value.pullMessage)
    }
}
