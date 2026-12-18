package com.deskcompanion.testing

import com.deskcompanion.core.protocol.PcStats
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.focus.StatsRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

class FakeStatsRepository : StatsRepository {
    override val stats = MutableStateFlow<PcStats?>(null)
    private val events = MutableSharedFlow<ServerMessage.ProcessFinished>(extraBufferCapacity = 16)
    override val processFinished: SharedFlow<ServerMessage.ProcessFinished> = events

    suspend fun emit(event: ServerMessage.ProcessFinished) = events.emit(event)
}
