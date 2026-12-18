package com.deskcompanion.robot

import androidx.lifecycle.viewModelScope
import com.deskcompanion.coach.CoachController
import com.deskcompanion.coach.CoachStore
import com.deskcompanion.coach.PcNotifier
import com.deskcompanion.coach.engine.CoachAlertKind
import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.deck.PcContextSubscription
import com.deskcompanion.focus.alerts.AlertCenter
import com.deskcompanion.focus.alerts.AlertContent
import com.deskcompanion.pairing.InMemoryPreferencesDataStore
import com.deskcompanion.robot.brain.Expression
import com.deskcompanion.robot.brain.RobotEvent
import com.deskcompanion.core.protocol.PcStats
import kotlinx.coroutines.test.advanceTimeBy
import com.deskcompanion.testing.FakeFrameSource
import com.deskcompanion.testing.FakeServerConnection
import com.deskcompanion.testing.FakeStatsRepository
import com.deskcompanion.testing.MainDispatcherRule
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class RobotViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private val connection = FakeServerConnection()
    private val store = RobotStore(InMemoryPreferencesDataStore())

    private class Env(val vm: RobotViewModel, val alerts: AlertCenter, val coach: CoachController)
    private val pcStats = FakeStatsRepository()

    private fun robotTest(block: suspend TestScope.(Env) -> Unit) = runTest(main.dispatcher) {
        val alerts = AlertCenter(FakeStatsRepository(), backgroundScope)
        val coach = CoachController(FakeFrameSource(), CoachStore(InMemoryPreferencesDataStore()), alerts, NoPc, backgroundScope) { 0L }
        val vm = RobotViewModel(
            alerts, coach, connection, PcContextSubscription(connection, backgroundScope), store, pcStats,
            sensorEvents = kotlinx.coroutines.flow.emptyFlow(), clock = { testScheduler.currentTime }, random = Random(1),
        )
        runCurrent()
        block(Env(vm, alerts, coach))
        vm.viewModelScope.cancel()
    }

    private object NoPc : PcNotifier {
        override fun notify(title: String, body: String) = false
    }

    @Test fun settings_round_trip() = runTest {
        val saved = RobotSettings(calm = true, idleSeconds = 0, sensors = false, faceTracking = false, eyeColor = EyeColor.Amber)
        store.update(saved)
        assertEquals(saved, store.current())
    }

    @Test fun a_coach_alert_becomes_a_bubble_and_tapping_it_dismisses() = robotTest { env ->
        env.alerts.post(AlertContent.Coach(CoachAlertKind.Posture))
        runCurrent()
        assertEquals("Sit up straight!", env.vm.state.value.bubble?.text)
        env.vm.onBubbleDismiss()
        runCurrent()
        assertNull(env.vm.state.value.bubble)
        assertNull(env.alerts.current.value)
    }

    @Test fun the_snooze_chip_uses_the_coach_mute() = robotTest { env ->
        env.alerts.post(AlertContent.Coach(CoachAlertKind.Posture))
        runCurrent()
        env.vm.onBubbleSnooze()
        runCurrent()
        assertTrue(env.coach.ui.value.snoozed)
        assertNull(env.vm.state.value.bubble)
    }

    @Test fun a_busy_pc_and_a_low_battery_reach_the_face() = robotTest { env ->
        env.vm.onForeground(true)
        pcStats.stats.value = PcStats(95, null, 1.0, 2.0, null)
        advanceTimeBy(5_300)
        assertEquals(Expression.Sweating, env.vm.state.value.expression)
        pcStats.stats.value = null
        runCurrent()
        env.vm.on(RobotEvent.Battery(10, charging = false))
        assertEquals("Battery low", env.vm.state.value.bubble?.text)
        env.vm.onForeground(false)
    }

    @Test fun music_and_vs_code_from_the_pc_change_the_face() = robotTest { env ->
        env.vm.onForeground(true)
        assertTrue(connection.sent.any { it.contains("\"context.subscribe\"") })
        connection.emit(ServerMessage.ContextUpdate("VS Code", emptyList()))
        runCurrent()
        assertEquals(Expression.Focused, env.vm.state.value.expression)
        connection.emit(ServerMessage.MediaUpdate("Song", "Band", true, null))
        runCurrent()
        assertEquals(Expression.Dancing, env.vm.state.value.expression)
        connection.state.value = ConnectionState.Disconnected
        runCurrent()
        assertEquals(Expression.Neutral, env.vm.state.value.expression)
        env.vm.onForeground(false)
    }
}

class RobotLookTest {
    private val dataStore = InMemoryPreferencesDataStore()
    private val store = RobotStore(dataStore)

    @Test fun eyes_follow_the_theme_unless_a_colour_is_chosen() {
        val pink = RobotSettings(theme = com.deskcompanion.core.theme.AppTheme.Pink)
        assertNull(pink.eyeColor)
        assertEquals(com.deskcompanion.core.theme.AppTheme.Pink.accent, pink.eyes)
        assertEquals(EyeColor.White.color, pink.copy(eyeColor = EyeColor.White).eyes)
    }

    @Test fun the_look_survives_a_restart() = kotlinx.coroutines.test.runTest {
        val saved = RobotSettings(theme = com.deskcompanion.core.theme.AppTheme.Violet, eyeColor = EyeColor.Amber)
        store.update(saved)
        assertEquals(saved, store.current())
    }

    @Test fun older_eye_choices_still_load() = kotlinx.coroutines.test.runTest {
        val key = androidx.datastore.preferences.core.stringPreferencesKey("eye_color")
        for ((old, expected) in mapOf("Ice" to null, "Rose" to EyeColor.Pink, "Mint" to EyeColor.Green, "White" to EyeColor.White)) {
            dataStore.edit { it[key] = old }
            assertEquals(old, expected, store.current().eyeColor)
        }
    }
}
