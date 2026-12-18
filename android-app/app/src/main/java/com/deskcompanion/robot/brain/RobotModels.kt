package com.deskcompanion.robot.brain

import com.deskcompanion.focus.alerts.AlertContent

enum class Expression {
    Neutral, Happy, Annoyed, Content, Dizzy, Startled, Squint, Focused, Dancing, Asleep,
    Wink, CrossEyed, EyeRoll, LookAround,
    Worried, Surprised, Yawning, Suspicious, Sleepy, LookingAway, Celebrating, Sweating,
}

val BORED_FACES = listOf(Expression.Wink, Expression.CrossEyed, Expression.EyeRoll, Expression.LookAround)

enum class RobotMode { App, Idle }

/** [alertId] is the alert to dismiss or snooze; null for the robot's own remarks. */
data class Bubble(val text: String, val alertId: Long?, val snoozable: Boolean)

enum class Dance { Bounce, Sway, Equalizer, Winks }

data class RobotState(
    val dance: Dance = Dance.Bounce,
    val expression: Expression = Expression.Neutral,
    /** Where the eyes look, -1..1, right and down positive. */
    val gazeX: Float = 0f,
    val gazeY: Float = 0f,
    /** Lean from tilting the phone, -1..1. */
    val lean: Float = 0f,
    val blinking: Boolean = false,
    val bubble: Bubble? = null,
    val mode: RobotMode = RobotMode.App,
)

sealed interface RobotEvent {
    data object Tick : RobotEvent

    data object Tap : RobotEvent
    data object LongPress : RobotEvent
    data object SwipeUp : RobotEvent
    data object AppTouch : RobotEvent

    data object Shake : RobotEvent
    data object HandNear : RobotEvent
    data class Tilt(val x: Float) : RobotEvent
    data class Dark(val dark: Boolean) : RobotEvent

    data class Alert(val id: Long, val content: AlertContent) : RobotEvent
    data object AlertGone : RobotEvent

    /** The user tapped away one of the robot's own remarks. */
    data object BubbleDismissed : RobotEvent

    data class Music(val playing: Boolean, val title: String? = null) : RobotEvent

    data class Battery(val percent: Int, val charging: Boolean) : RobotEvent

    /** PC processor load; null when there is no live number. */
    data class Cpu(val percent: Int?) : RobotEvent

    /** Local date (days since 1970) and hour, for the greetings. */
    data class Time(val day: Long, val hour: Int) : RobotEvent
    data class ForegroundApp(val name: String?) : RobotEvent

    /** Whether the coach camera is watching; without it "no face" means nothing. */
    data class Camera(val on: Boolean) : RobotEvent

    /** Face centre in the raw (unmirrored) camera picture, 0..1. */
    data class Face(val x: Float, val y: Float) : RobotEvent
    data object FaceLost : RobotEvent

    /** A dialog, a running key or calibration: stay in the app. */
    data class Busy(val busy: Boolean) : RobotEvent

    /** [idleDelayMs] null means never go idle by itself. */
    data class Settings(val idleDelayMs: Long?, val calm: Boolean, val faceTracking: Boolean) : RobotEvent
}
