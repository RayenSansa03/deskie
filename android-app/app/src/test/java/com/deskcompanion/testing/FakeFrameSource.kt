package com.deskcompanion.testing

import androidx.lifecycle.LifecycleOwner
import com.deskcompanion.coach.metrics.FrameMetrics
import com.deskcompanion.coach.pipeline.FrameSource
import com.deskcompanion.coach.pipeline.PipelineStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/** Scripted camera: tests push [FrameMetrics] in and read how it was started and stopped. */
class FakeFrameSource : FrameSource {
    private val flow = MutableSharedFlow<FrameMetrics>(extraBufferCapacity = 64)
    override val metrics: Flow<FrameMetrics> = flow
    override val status = MutableStateFlow<PipelineStatus>(PipelineStatus.Idle)
    var startCount = 0
    var stopCount = 0
    var running = false
    var drowsy = false

    override fun start(owner: LifecycleOwner) { startCount++; running = true }
    override fun stop() { stopCount++; running = false }
    override fun setDrowsySuspected(value: Boolean) { drowsy = value }

    suspend fun emit(m: FrameMetrics) = flow.emit(m)
    suspend fun emitAll(list: List<FrameMetrics>) = list.forEach { flow.emit(it) }
}
