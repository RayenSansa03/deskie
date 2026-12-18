package com.deskcompanion.robot.brain

import com.deskcompanion.coach.engine.CoachAlertKind
import com.deskcompanion.focus.alerts.AlertContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class RobotExtrasTest {
    private var now = 1_000_000L
    private val brain = RobotBrain({ now }, Random(1))
    private val state get() = brain.state.value

    private fun send(event: RobotEvent) = brain.on(event)

    private fun pass(ms: Long) {
        val end = now + ms
        while (now < end) {
            now += 100
            send(RobotEvent.Tick)
        }
    }

    private fun goIdle() = pass(31_000)

    @Test fun `the dance changes with the song and every ten seconds and never repeats`() {
        send(RobotEvent.Music(true, "one"))
        var last = state.dance
        send(RobotEvent.Music(true, "two"))
        assertNotEquals(last, state.dance)
        val seen = mutableSetOf(state.dance)
        repeat(20) {
            last = state.dance
            pass(10_000)
            assertNotEquals(last, state.dance)
            seen += state.dance
        }
        assertEquals(Dance.entries.toSet(), seen)
    }

    @Test fun `a new song title is shown on the full screen only`() {
        send(RobotEvent.Music(true, "Blue"))
        assertNull(state.bubble)
        goIdle()
        send(RobotEvent.Music(true, "Red"))
        assertEquals("♪ Red", state.bubble?.text)
        pass(5_100)
        assertNull(state.bubble)
    }

    @Test fun `calm mode shows no song title`() {
        send(RobotEvent.Settings(30_000, calm = true, faceTracking = true))
        goIdle()
        send(RobotEvent.Music(true, "Red"))
        assertNull(state.bubble)
    }

    @Test fun `a low battery makes tired eyes and plugging in makes them happy`() {
        send(RobotEvent.Battery(20, charging = false))
        assertEquals(Expression.Sleepy, state.expression)
        assertEquals("Battery low", state.bubble?.text)
        send(RobotEvent.Battery(20, charging = true))
        assertEquals(Expression.Happy, state.expression)
        pass(7_000)
        assertNull(state.bubble)
        assertNotEquals(Expression.Sleepy, state.expression)
    }

    @Test fun `opening the app already on charge is not a plug in`() {
        send(RobotEvent.Battery(80, charging = true))
        assertEquals(Expression.Neutral, state.expression)
    }

    @Test fun `a busy PC makes it sweat after five seconds until it cools down`() {
        send(RobotEvent.Cpu(90))
        pass(4_000)
        assertNotEquals(Expression.Sweating, state.expression)
        pass(1_100)
        assertEquals(Expression.Sweating, state.expression)
        send(RobotEvent.Cpu(75))
        pass(200)
        assertEquals(Expression.Sweating, state.expression)
        send(RobotEvent.Cpu(60))
        assertNotEquals(Expression.Sweating, state.expression)
    }

    @Test fun `it says good morning once a day when someone is there`() {
        send(RobotEvent.Time(day = 10, hour = 8))
        assertNull(state.bubble)
        send(RobotEvent.AppTouch)
        assertEquals("Good morning!", state.bubble?.text)
        pass(7_000)
        send(RobotEvent.AppTouch)
        assertNull(state.bubble)
        send(RobotEvent.Time(day = 11, hour = 9))
        send(RobotEvent.AppTouch)
        assertEquals("Good morning!", state.bubble?.text)
    }

    @Test fun `good night is one greeting across midnight`() {
        send(RobotEvent.Time(day = 10, hour = 23))
        send(RobotEvent.AppTouch)
        assertEquals("Good night", state.bubble?.text)
        pass(7_000)
        send(RobotEvent.Time(day = 11, hour = 1))
        send(RobotEvent.AppTouch)
        assertNull(state.bubble)
    }

    @Test fun `alerts come before the new reactions`() {
        send(RobotEvent.Battery(10, charging = false))
        send(RobotEvent.Alert(1, AlertContent.Coach(CoachAlertKind.Posture)))
        assertEquals(Expression.Worried, state.expression)
        assertEquals("Sit up straight!", state.bubble?.text)
    }
}
