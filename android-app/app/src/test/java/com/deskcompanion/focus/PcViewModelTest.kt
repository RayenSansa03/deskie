package com.deskcompanion.focus

import androidx.lifecycle.viewModelScope
import com.deskcompanion.core.protocol.PcStats
import com.deskcompanion.testing.FakeStatsRepository
import com.deskcompanion.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class PcViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test
    fun the_clock_ticks_and_stats_flow_through() = runTest(main.dispatcher) {
        var clock = 1_734_200_000_000L
        val stats = FakeStatsRepository()
        val vm = PcViewModel(stats, { clock }, ZoneOffset.UTC)
        vm.uiState.launchIn(backgroundScope)
        runCurrent()
        assertNull(vm.uiState.value.stats)
        val before = vm.uiState.value.now

        val sample = PcStats(10, null, 4.0, 16.0, null)
        stats.stats.value = sample
        clock += 60_000
        advanceTimeBy(1_100)

        assertEquals(sample, vm.uiState.value.stats)
        assertEquals(60_000, java.time.Duration.between(before, vm.uiState.value.now).toMillis())
        vm.viewModelScope.cancel()
    }
}
