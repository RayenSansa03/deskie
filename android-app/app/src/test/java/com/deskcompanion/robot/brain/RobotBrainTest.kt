package com.deskcompanion.robot.brain

import com.deskcompanion.coach.engine.CoachAlertKind
import com.deskcompanion.focus.alerts.AlertContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RobotBrainTest {
    private var now = 1_000_000L
    private val brain = RobotBrain({ now }, Random(1))
    private val state get() = brain.state.value

    private fun send(event: RobotEvent) = brain.on(event)

    /** Advances time in 100 ms steps, as the app does. */
    private fun pass(ms: Long) {
        val end = now + ms
        while (now < end) {
            now += 100
            send(RobotEvent.Tick)
        }
    }

    private fun alert(kind: CoachAlertKind, id: Long = 1) = send(RobotEvent.Alert(id, AlertContent.Coach(kind)))

    @Test fun `each coach alert has its own face and bubble`() {
        val expected = mapOf(
            CoachAlertKind.Posture to (Expression.Worried to "Sit up straight!"),
            CoachAlertKind.TooClose to (Expression.Worried to "A bit too close!"),
            CoachAlertKind.EyesClosed to (Expression.Surprised to "Hey, wake up!"),
            CoachAlertKind.Yawn to (Expression.Yawning to "Sleepy?"),
            CoachAlertKind.Phone to (Expression.Suspicious to "Back to work?"),
            CoachAlertKind.Drowsy to (Expression.Sleepy to "Time for a break?"),
            CoachAlertKind.Break to (Expression.LookingAway to "Look far away for 20 s"),
        )
        expected.entries.forEachIndexed { i, (kind, face) ->
            alert(kind, i.toLong())
            assertEquals(face.first, state.expression)
            assertEquals(face.second, state.bubble?.text)
        }
    }

    @Test fun `a finished program is celebrated`() {
        send(RobotEvent.Alert(1, AlertContent.ProcessFinished("train.py", 90)))
        assertEquals(Expression.Celebrating, state.expression)
        assertEquals("train.py is done!", state.bubble?.text)
    }

    @Test fun `only posture-style alerts offer a snooze`() {
        alert(CoachAlertKind.Posture)
        assertTrue(state.bubble!!.snoozable)
        alert(CoachAlertKind.Break, 2)
        assertFalse(state.bubble!!.snoozable)
    }

    @Test fun `an alert outranks touch, shake and music until it is gone`() {
        send(RobotEvent.Music(true))
        alert(CoachAlertKind.Posture)
        send(RobotEvent.Tap)
        send(RobotEvent.Shake)
        assertEquals(Expression.Worried, state.expression)
        send(RobotEvent.AlertGone)
        pass(5_000)
        assertNull(state.bubble)
        assertEquals(Expression.Dancing, state.expression)
    }

    @Test fun `one tap giggles, many fast taps annoy, a long press is petting`() {
        send(RobotEvent.Tap)
        assertEquals(Expression.Happy, state.expression)
        repeat(3) { now += 150; send(RobotEvent.Tap) }
        assertEquals(Expression.Annoyed, state.expression)
        pass(4_000)
        send(RobotEvent.LongPress)
        assertEquals(Expression.Content, state.expression)
        pass(3_000)
        assertEquals(Expression.Neutral, state.expression)
    }

    @Test fun `sensors make it dizzy, startled or squinting`() {
        send(RobotEvent.Shake)
        assertEquals(Expression.Dizzy, state.expression)
        pass(2_100)
        assertEquals(Expression.Neutral, state.expression)
        send(RobotEvent.HandNear)
        assertEquals(Expression.Startled, state.expression)
        pass(2_000)
        send(RobotEvent.Dark(true))
        assertEquals(Expression.Squint, state.expression)
        assertEquals("Too dark, I can't see you well", state.bubble?.text)
        pass(8_000)
        assertNull(state.bubble)
        send(RobotEvent.Dark(false))
        send(RobotEvent.Dark(true))
        assertNull("the dark remark is made once, not on every flicker", state.bubble)
    }

    @Test fun `music dances and VS Code focuses`() {
        send(RobotEvent.ForegroundApp("VS Code"))
        assertEquals(Expression.Focused, state.expression)
        send(RobotEvent.Music(true))
        assertEquals(Expression.Dancing, state.expression)
        send(RobotEvent.Music(false))
        assertEquals(Expression.Focused, state.expression)
    }

    @Test fun `it leaves the app after the idle delay and a swipe brings it back`() {
        assertEquals(RobotMode.App, state.mode)
        pass(29_000)
        assertEquals(RobotMode.App, state.mode)
        pass(2_000)
        assertEquals(RobotMode.Idle, state.mode)
        send(RobotEvent.SwipeUp)
        assertEquals(RobotMode.App, state.mode)
    }

    @Test fun `a touch in the app restarts the idle delay`() {
        pass(20_000)
        send(RobotEvent.AppTouch)
        pass(20_000)
        assertEquals(RobotMode.App, state.mode)
    }

    @Test fun `it never goes idle while busy or when set to never`() {
        send(RobotEvent.Busy(true))
        pass(120_000)
        assertEquals(RobotMode.App, state.mode)
        send(RobotEvent.Busy(false))
        pass(31_000)
        assertEquals(RobotMode.Idle, state.mode)
        send(RobotEvent.SwipeUp)
        send(RobotEvent.Settings(idleDelayMs = null, calm = false, faceTracking = true))
        pass(600_000)
        assertEquals(RobotMode.App, state.mode)
    }

    @Test fun `it falls asleep when nothing happens and wakes on touch`() {
        pass(3 * 60_000 + 1_000L)
        assertEquals(Expression.Asleep, state.expression)
        send(RobotEvent.Tap)
        assertNotEquals(Expression.Asleep, state.expression)
    }

    @Test fun `with the camera on it sleeps only when the face is gone`() {
        send(RobotEvent.Camera(true))
        send(RobotEvent.Face(0.5f, 0.5f))
        pass(5 * 60_000L)
        assertNotEquals(Expression.Asleep, state.expression)
        send(RobotEvent.FaceLost)
        pass(2 * 60_000 + 1_000L)
        assertEquals(Expression.Asleep, state.expression)
        send(RobotEvent.Face(0.5f, 0.5f))
        assertNotEquals(Expression.Asleep, state.expression)
    }

    @Test fun `an alert wakes it`() {
        pass(4 * 60_000L)
        alert(CoachAlertKind.EyesClosed)
        assertEquals(Expression.Surprised, state.expression)
    }

    @Test fun `it blinks every few seconds`() {
        var blinks = 0
        var was = false
        repeat(300) {
            pass(100)
            if (state.blinking && !was) blinks++
            was = state.blinking
        }
        assertTrue("$blinks blinks in 30 s", blinks in 5..15)
    }

    @Test fun `bored faces appear after a while but not in calm mode`() {
        val seen = mutableSetOf<Expression>()
        repeat(1_200) { pass(100); seen += state.expression }
        assertTrue(seen.any { it in BORED_FACES })

        val calm = RobotBrain({ now }, Random(1))
        calm.on(RobotEvent.Settings(30_000, calm = true, faceTracking = true))
        calm.on(RobotEvent.Music(true))
        val calmSeen = mutableSetOf<Expression>()
        repeat(1_200) { now += 100; calm.on(RobotEvent.Tick); calmSeen += calm.state.value.expression }
        assertEquals(setOf(Expression.Neutral), calmSeen)
    }

    @Test fun `eyes follow the face like a mirror and smoothly`() {
        send(RobotEvent.Camera(true))
        send(RobotEvent.Face(0.1f, 0.5f)) // left in the raw picture = the user's right
        val first = state.gazeX
        assertTrue(first > 0f)
        repeat(20) { send(RobotEvent.Face(0.1f, 0.5f)) }
        assertTrue(state.gazeX > first)
        assertTrue(state.gazeX <= 1f)
    }

    @Test fun `without a face the eyes wander`() {
        val seen = mutableSetOf<Float>()
        repeat(200) { pass(100); seen += state.gazeX }
        assertTrue(seen.size > 2)
    }

    @Test fun `tilting leans the eyes`() {
        send(RobotEvent.Tilt(1f))
        assertEquals(1f, state.lean, 0.001f)
    }
}
