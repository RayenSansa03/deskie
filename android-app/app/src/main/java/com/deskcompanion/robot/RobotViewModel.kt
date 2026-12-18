package com.deskcompanion.robot

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deskcompanion.coach.CoachController
import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.deck.PcContextSubscription
import com.deskcompanion.focus.StatsRepository
import com.deskcompanion.focus.alerts.AlertCenter
import com.deskcompanion.robot.brain.RobotBrain
import com.deskcompanion.robot.brain.RobotEvent
import com.deskcompanion.robot.brain.RobotState
import com.deskcompanion.robot.sensors.RobotSensors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import javax.inject.Inject
import kotlin.random.Random

/** Feeds the [RobotBrain] from what the app already knows; it detects nothing itself. */
@HiltViewModel
class RobotViewModel internal constructor(
    private val alerts: AlertCenter,
    private val coach: CoachController,
    connection: ServerConnection,
    private val contextFeed: PcContextSubscription,
    private val store: RobotStore,
    stats: StatsRepository,
    private val sensorEvents: Flow<RobotEvent>,
    clock: () -> Long,
    random: Random,
    private val batteryEvents: Flow<RobotEvent> = emptyFlow(),
    private val localTime: () -> LocalDateTime = LocalDateTime::now,
) : ViewModel() {

    @Inject constructor(
        alerts: AlertCenter,
        coach: CoachController,
        connection: ServerConnection,
        contextFeed: PcContextSubscription,
        store: RobotStore,
        stats: StatsRepository,
        sensors: RobotSensors,
    ) : this(
        alerts, coach, connection, contextFeed, store, stats, sensors.events(),
        SystemClock::uptimeMillis, Random.Default, sensors.battery(),
    )

    private val brain = RobotBrain(clock, random)
    val state: StateFlow<RobotState> = brain.state
    val settings: StateFlow<RobotSettings> =
        store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, RobotSettings())

    private var foreground: Job? = null
    private var calibrating = false
    private var appBusy = false

    init {
        alerts.current.onEach { alert ->
            brain.on(if (alert == null) RobotEvent.AlertGone else RobotEvent.Alert(alert.id, alert.content))
        }.launchIn(viewModelScope)

        settings.onEach {
            val delayMs = it.idleSeconds.takeIf { s -> s > 0 }?.let { s -> s * 1_000L }
            brain.on(RobotEvent.Settings(delayMs, it.calm, it.faceTracking))
        }.launchIn(viewModelScope)

        coach.ui.map { it.watching }.distinctUntilChanged()
            .onEach { brain.on(RobotEvent.Camera(it)) }.launchIn(viewModelScope)
        coach.ui.map { it.face }.distinctUntilChanged()
            .onEach { brain.on(if (it == null) RobotEvent.FaceLost else RobotEvent.Face(it.x, it.y)) }
            .launchIn(viewModelScope)
        coach.ui.map { it.calibration != null && it.calibration.failure == null }.distinctUntilChanged()
            .onEach { calibrating = it; publishBusy() }.launchIn(viewModelScope)

        connection.messages.onEach { message ->
            when (message) {
                is ServerMessage.ContextUpdate -> brain.on(RobotEvent.ForegroundApp(message.app))
                is ServerMessage.MediaUpdate -> brain.on(RobotEvent.Music(message.playing && message.title != null, message.title))
                else -> Unit
            }
        }.launchIn(viewModelScope)
        stats.stats.map { it?.cpuUsage }.distinctUntilChanged()
            .onEach { brain.on(RobotEvent.Cpu(it)) }.launchIn(viewModelScope)

        connection.state.onEach {
            if (it != ConnectionState.Connected) {
                brain.on(RobotEvent.Music(false))
                brain.on(RobotEvent.ForegroundApp(null))
            }
        }.launchIn(viewModelScope)
    }

    /** Ticks, sensors and the PC feed run only while the app is on screen. */
    fun onForeground(visible: Boolean) {
        if (visible == (foreground != null)) return
        if (!visible) {
            foreground?.cancel()
            foreground = null
            contextFeed.release()
            return
        }
        contextFeed.acquire()
        foreground = viewModelScope.launch {
            launch {
                settings.map { it.sensors }.distinctUntilChanged().collectLatest { on ->
                    if (on) {
                        sensorEvents.collect { brain.on(it) }
                    } else {
                        brain.on(RobotEvent.Dark(false))
                        brain.on(RobotEvent.Tilt(0f))
                    }
                }
            }
            launch { batteryEvents.collect { brain.on(it) } }
            while (isActive) {
                val now = localTime()
                brain.on(RobotEvent.Time(now.toLocalDate().toEpochDay(), now.hour))
                brain.on(RobotEvent.Tick)
                delay(TICK_MS)
            }
        }
    }

    fun on(event: RobotEvent) = brain.on(event)

    fun onBusy(busy: Boolean) {
        appBusy = busy
        publishBusy()
    }

    private fun publishBusy() = brain.on(RobotEvent.Busy(appBusy || calibrating))

    fun onBubbleDismiss() {
        val id = state.value.bubble?.alertId
        if (id != null) alerts.dismiss(id) else brain.on(RobotEvent.BubbleDismissed)
    }

    /** The same 30-minute mute as before. */
    fun onBubbleSnooze() {
        val alert = alerts.current.value ?: return
        alert.snoozeMinutes?.let(coach::snooze)
        alerts.dismiss(alert.id)
    }

    fun update(settings: RobotSettings) {
        viewModelScope.launch { store.update(settings) }
    }

    private companion object {
        const val TICK_MS = 100L
    }
}
