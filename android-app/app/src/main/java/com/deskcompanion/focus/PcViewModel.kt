package com.deskcompanion.focus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deskcompanion.core.protocol.PcStats
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

data class PcUiState(
    val now: LocalDateTime,
    /** Null means the PC is offline: gauges must not show old numbers as live. */
    val stats: PcStats?,
) {
    companion object {
        fun initial(): PcUiState = PcUiState(LocalDateTime.now(), null)
    }
}

/** The time and the PC's numbers, for the PC tab and the Deck's clock. */
@HiltViewModel
class PcViewModel internal constructor(
    stats: StatsRepository,
    clock: () -> Long,
    zone: ZoneId,
    tickMs: Long = 1000,
) : ViewModel() {

    @Inject constructor(stats: StatsRepository) : this(stats, System::currentTimeMillis, ZoneId.systemDefault())

    private val now = flow {
        while (true) {
            emit(LocalDateTime.ofInstant(Instant.ofEpochMilli(clock()), zone))
            delay(tickMs)
        }
    }

    val uiState: StateFlow<PcUiState> = combine(now, stats.stats, ::PcUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PcUiState.initial())
}
