package com.deskcompanion.pairing

import com.deskcompanion.testing.FakePairingRepository
import com.deskcompanion.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun vm(repo: FakePairingRepository = FakePairingRepository()) = PairingViewModel(repo) { "Galaxy S21 FE" } to repo

    @Test
    fun valid_qr_triggers_pair_and_ends_idle() = runTest(main.dispatcher) {
        val (vm, repo) = vm()

        vm.onQrScanned("""{"h":"192.168.1.20","p":8765,"t":"tok"}""")
        assertEquals(PairingUiState.Pairing, vm.uiState.value)
        runCurrent()

        assertEquals(listOf(PairingPayload("192.168.1.20", 8765, "tok", null) to "Galaxy S21 FE"), repo.pairCalls)
        assertEquals(PairingUiState.Idle, vm.uiState.value)
    }

    @Test
    fun invalid_qr_shows_error_and_does_not_call_repository() = runTest(main.dispatcher) {
        val (vm, repo) = vm()
        vm.onQrScanned("https://example.com/not-ours"); runCurrent()
        assertTrue(vm.uiState.value is PairingUiState.Error)
        assertTrue(repo.pairCalls.isEmpty())
    }

    @Test
    fun pairing_failure_shows_the_failure_message() = runTest(main.dispatcher) {
        val repo = FakePairingRepository().apply { pairResult = Result.failure(PairingFailure.InvalidOrExpiredToken()) }
        val (vm, _) = vm(repo)
        vm.onQrScanned("""{"h":"h","p":1,"t":"t"}"""); runCurrent()
        assertEquals(PairingUiState.Error(PairingFailure.InvalidOrExpiredToken().message!!), vm.uiState.value)
    }

    @Test
    fun manual_entry_validates_port_and_blank_fields() = runTest(main.dispatcher) {
        val (vm, repo) = vm()
        listOf(
            Triple("192.168.1.2", "abc", "t"),
            Triple("192.168.1.2", "0", "t"),
            Triple("192.168.1.2", "99999", "t"),
            Triple("", "8765", "t"),
            Triple("192.168.1.2", "8765", "  "),
        ).forEach { (h, p, t) ->
            vm.onManualEntry(h, p, t); runCurrent()
            assertTrue("should reject $h/$p/$t", vm.uiState.value is PairingUiState.Error)
        }
        assertTrue(repo.pairCalls.isEmpty())

        vm.onManualEntry(" 192.168.1.2 ", "8765", " tok "); runCurrent()
        assertEquals(PairingPayload("192.168.1.2", 8765, "tok", null), repo.pairCalls.single().first)
    }

    @Test
    fun scans_are_ignored_while_pairing_is_in_progress() = runTest(main.dispatcher) {
        val (vm, repo) = vm()
        vm.onQrScanned("""{"h":"h","p":1,"t":"t"}""")
        vm.onQrScanned("""{"h":"h2","p":2,"t":"t2"}"""); runCurrent()
        assertEquals(1, repo.pairCalls.size)
    }

    @Test
    fun scan_started_clears_error_and_cancel_returns_to_idle() = runTest(main.dispatcher) {
        val (vm, _) = vm()
        vm.onQrScanned("garbage"); runCurrent()
        vm.onScanStarted()
        assertEquals(PairingUiState.Scanning, vm.uiState.value)
        vm.onScanCancelled()
        assertEquals(PairingUiState.Idle, vm.uiState.value)
    }

    @Test
    fun scanner_failure_is_reported() = runTest(main.dispatcher) {
        val (vm, _) = vm()
        vm.onScanFailed("Google Play services missing")
        assertEquals(PairingUiState.Error("Could not open the scanner: Google Play services missing"), vm.uiState.value)
    }
}
