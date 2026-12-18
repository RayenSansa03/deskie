package com.deskcompanion.focus.alerts

import com.deskcompanion.coach.CoachController
import com.deskcompanion.coach.CoachStore
import com.deskcompanion.coach.PcNotifier
import com.deskcompanion.coach.engine.CoachAlertKind
import com.deskcompanion.core.protocol.ServerMessage
import com.deskcompanion.pairing.InMemoryPreferencesDataStore
import com.deskcompanion.testing.FakeFrameSource
import com.deskcompanion.testing.FakeStatsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AlertCenterTest {
    private fun TestScope.center(repo: FakeStatsRepository = FakeStatsRepository()) =
        AlertCenter(repo, backgroundScope).also { it.start() }

    private fun process(name: String) = AlertContent.ProcessFinished(name, 60)

    private fun AlertCenter.shownName() = (current.value?.content as? AlertContent.ProcessFinished)?.name

    @Test
    fun a_process_finished_event_becomes_the_current_alert() = runTest {
        val repo = FakeStatsRepository()
        val center = center(repo)
        runCurrent()
        repo.emit(ServerMessage.ProcessFinished("train.py", 4312, 14400))
        runCurrent()
        assertEquals(AlertContent.ProcessFinished("train.py", 14400), center.current.value?.content)
    }

    @Test
    fun a_second_alert_waits_until_the_first_is_dismissed() = runTest {
        val center = center()
        center.post(process("a"))
        center.post(process("b"))
        assertEquals("a", center.shownName())
        center.dismiss(center.current.value!!.id)
        assertEquals("b", center.shownName())
        center.dismiss(center.current.value!!.id)
        assertNull(center.current.value)
    }

    @Test
    fun alerts_dismiss_themselves_after_30_seconds() = runTest {
        val center = center()
        center.post(process("a"))
        center.post(process("b"))
        advanceTimeBy(29_999)
        assertEquals("a", center.shownName())
        advanceTimeBy(2)
        assertEquals("b", center.shownName())
        advanceTimeBy(30_001)
        assertNull(center.current.value)
    }

    @Test
    fun the_oldest_queued_alert_is_dropped_beyond_five() = runTest {
        val center = center()
        (1..7).forEach { center.post(process("n$it")) } // n1 shown, queue n2..n7 -> n2 dropped
        val order = mutableListOf<String?>()
        repeat(6) {
            order += center.shownName()
            center.dismiss(center.current.value!!.id)
        }
        assertEquals(listOf("n1", "n3", "n4", "n5", "n6", "n7"), order)
        assertNull(center.current.value)
    }

    @Test
    fun dismissing_with_a_stale_id_does_nothing() = runTest {
        val center = center()
        center.post(process("a"))
        val staleId = center.current.value!!.id
        center.dismiss(999)
        assertEquals("a", center.shownName())
        center.dismiss(staleId)
        center.post(process("b"))
        center.dismiss(staleId)
        assertEquals("b", center.shownName())
    }

    @Test
    fun runtime_is_formatted_for_humans() {
        assertEquals("45 s", formatRuntime(45))
        assertEquals("12 min", formatRuntime(12 * 60 + 20))
        assertEquals("4 h 0 min", formatRuntime(4 * 3600))
        assertEquals("1 h 5 min", formatRuntime(3600 + 5 * 60 + 59))
    }

    @Test
    fun a_coach_alert_waits_behind_a_process_alert() = runTest {
        val center = center()
        center.post(process("a"))
        center.post(AlertContent.Coach(CoachAlertKind.Posture))
        assertEquals("a", center.shownName())
        center.dismiss(center.current.value!!.id)
        assertEquals(AlertContent.Coach(CoachAlertKind.Posture), center.current.value?.content)
    }

    @Test
    fun only_posture_style_coach_alerts_offer_a_30_minute_snooze() = runTest {
        val center = center()
        fun snoozeOf(content: AlertContent): Int? {
            center.post(content)
            return center.current.value!!.snoozeMinutes.also { center.dismiss(center.current.value!!.id) }
        }
        assertEquals(30, snoozeOf(AlertContent.Coach(CoachAlertKind.Posture)))
        assertEquals(30, snoozeOf(AlertContent.Coach(CoachAlertKind.Drowsy)))
        assertNull(snoozeOf(AlertContent.Coach(CoachAlertKind.Break)))
        assertNull(snoozeOf(process("a")))
    }

    @Test
    fun snoozing_a_coach_alert_snoozes_the_coach_and_dismisses_it_once() = runTest {
        val center = center()
        val coach = CoachController(FakeFrameSource(), CoachStore(InMemoryPreferencesDataStore()), center, NoPc, backgroundScope) { 0L }
        val vm = AlertViewModel(center, coach)
        center.post(AlertContent.Coach(CoachAlertKind.Posture))
        val alert = center.current.value!!
        vm.snooze(alert)
        assertNull(center.current.value)
        assertEquals(true, coach.ui.value.snoozed)
        vm.snooze(alert) // a second tap on the same, already gone alert changes nothing
        assertNull(center.current.value)
    }

    private object NoPc : PcNotifier {
        override fun notify(title: String, body: String) = false
    }
}
