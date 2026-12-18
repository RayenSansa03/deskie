package com.deskcompanion.app

import com.deskcompanion.pairing.PairedServer
import com.deskcompanion.testing.FakePairingRepository
import com.deskcompanion.testing.FakeServerConnection
import com.deskcompanion.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private val server = PairedServer("192.168.1.20", 8765, "dev-token", "RAYEN-PC")

    private fun TestScope.vm(repo: FakePairingRepository, conn: FakeServerConnection): AppViewModel {
        val vm = AppViewModel(repo, conn)
        backgroundScope.launch { vm.uiState.collect { } }
        runCurrent()
        return vm
    }

    @Test
    fun app_start_goes_to_home_when_already_paired_and_starts_the_connection() = runTest(main.dispatcher) {
        val conn = FakeServerConnection()
        val vm = vm(FakePairingRepository(server), conn)
        assertEquals(AppUiState.Paired(server), vm.uiState.value)
        assertEquals(server, conn.started)
    }

    @Test
    fun app_start_goes_to_pairing_when_not_paired() = runTest(main.dispatcher) {
        val conn = FakeServerConnection()
        val vm = vm(FakePairingRepository(null), conn)
        assertEquals(AppUiState.NeedsPairing, vm.uiState.value)
        assertTrue(conn.started == null)
    }

    @Test
    fun pairing_starts_the_connection_and_forgetting_stops_it() = runTest(main.dispatcher) {
        val repo = FakePairingRepository(null)
        val conn = FakeServerConnection()
        val vm = vm(repo, conn)

        repo.pair(com.deskcompanion.pairing.PairingPayload("h", 1, "t", null), "phone"); runCurrent()
        assertTrue(vm.uiState.value is AppUiState.Paired)
        assertTrue(conn.started != null)

        vm.onForget(); runCurrent()
        assertEquals(AppUiState.NeedsPairing, vm.uiState.value)
        assertTrue(conn.stopped)
    }
}
