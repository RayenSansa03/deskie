package com.deskcompanion.robot.brain

import com.deskcompanion.coach.engine.CoachAlertKind
import com.deskcompanion.focus.alerts.AlertContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

/**
 * The robot's personality: events in, one [RobotState] out. No Android, injected clock and randomness.
 * Call from one thread; [RobotEvent.Tick] about every 100 ms drives everything that happens by itself.
 */
class RobotBrain(private val clock: () -> Long, private val random: Random) {
    private val start = clock()

    private var mode = RobotMode.App
    private var lastTouch = start
    private var lastEvent = start
    private var busy = false
    private var idleDelayMs: Long? = 30_000
    private var calm = false
    private var faceTracking = true

    private var alert: RobotEvent.Alert? = null
    private var reaction: Expression? = null
    private var reactionUntil = 0L
    private var taps = ArrayDeque<Long>()
    private var music = false
    private var song: String? = null
    private var dance = Dance.Bounce
    private var nextDance = 0L

    private var batteryLow = false
    private var charging: Boolean? = null
    private var cpu = 0
    private var cpuHighSince: Long? = null
    private var hot = false

    private var time: RobotEvent.Time? = null
    private var greetedMorning: Long? = null
    private var greetedNight: Long? = null
    private var app: String? = null

    private var camera = false
    private var faceSeen = false
    private var faceLostAt = start
    private var faceX = 0f
    private var faceY = 0f
    private var wanderX = 0f
    private var wanderY = 0f
    private var nextWander = start + 2_000
    private var lean = 0f

    private var dark = false
    private var remark: String? = null
    private var remarkUntil = 0L
    private var remarkIdleOnly = false
    private var lastDarkRemark: Long? = null

    private var nextBlink = start + 3_000
    private var blinkUntil = 0L
    private var bored: Expression? = null
    private var boredUntil = 0L
    private var nextBored = 0L
    private var asleep = false

    private val _state = MutableStateFlow(RobotState())
    val state: StateFlow<RobotState> = _state.asStateFlow()

    fun on(event: RobotEvent) {
        val now = clock()
        when (event) {
            RobotEvent.Tick -> tick(now)
            RobotEvent.Tap -> {
                touched(now)
                taps.addLast(now)
                while (taps.first() < now - FAST_TAPS_MS) taps.removeFirst()
                react(if (taps.size >= ANNOYING_TAPS) Expression.Annoyed else Expression.Happy, REACTION_MS, now)
                greet(now)
            }
            RobotEvent.LongPress -> {
                touched(now)
                react(Expression.Content, PETTING_MS, now)
            }
            RobotEvent.SwipeUp -> {
                touched(now)
                mode = RobotMode.App
            }
            RobotEvent.AppTouch -> {
                touched(now)
                greet(now)
            }
            RobotEvent.Shake -> {
                wake(now)
                react(Expression.Dizzy, DIZZY_MS, now)
            }
            RobotEvent.HandNear -> {
                wake(now)
                react(Expression.Startled, STARTLED_MS, now)
            }
            is RobotEvent.Tilt -> lean = event.x.coerceIn(-1f, 1f)
            is RobotEvent.Dark -> darkness(event.dark, now)
            is RobotEvent.Alert -> {
                wake(now)
                alert = event
            }
            RobotEvent.AlertGone -> {
                if (alert != null) lastEvent = now
                alert = null
            }
            RobotEvent.BubbleDismissed -> remarkUntil = 0
            is RobotEvent.Music -> {
                val newSong = event.playing && event.title != null && event.title != song
                if (event.playing != music) wake(now)
                if (newSong) {
                    song = event.title
                    if (!calm) say("\u266a ${event.title}", SONG_REMARK_MS, now, idleOnly = true)
                }
                if (event.playing && (!music || newSong)) changeDance(now)
                music = event.playing
            }
            is RobotEvent.Battery -> battery(event, now)
            is RobotEvent.Cpu -> {
                cpu = event.percent ?: 0
                if (cpu < CPU_HIGH) cpuHighSince = null else if (cpuHighSince == null) cpuHighSince = now
                if (cpu < CPU_CALM) hot = false
            }
            is RobotEvent.Time -> time = event
            is RobotEvent.ForegroundApp -> {
                if (event.name != app) wake(now)
                app = event.name
            }
            is RobotEvent.Camera -> {
                if (event.on && !camera) faceLostAt = now
                camera = event.on
                if (!camera) faceSeen = false
            }
            is RobotEvent.Face -> face(event, now)
            RobotEvent.FaceLost -> if (faceSeen) {
                faceSeen = false
                faceLostAt = now
            }
            is RobotEvent.Busy -> {
                if (busy && !event.busy) lastTouch = now
                busy = event.busy
            }
            is RobotEvent.Settings -> {
                idleDelayMs = event.idleDelayMs
                calm = event.calm
                faceTracking = event.faceTracking
                if (calm) bored = null
            }
        }
        publish(now)
    }

    private fun touched(now: Long) {
        lastTouch = now
        wake(now)
    }

    private fun wake(now: Long) {
        lastEvent = now
        asleep = false
        bored = null
        faceLostAt = now
    }

    private fun react(expression: Expression, forMs: Long, now: Long) {
        reaction = expression
        reactionUntil = now + forMs
    }

    private fun darkness(isDark: Boolean, now: Long) {
        if (isDark == dark) return
        dark = isDark
        val last = lastDarkRemark
        if (isDark && (last == null || now - last >= DARK_REMARK_COOLDOWN_MS)) {
            wake(now)
            lastDarkRemark = now
            say(TOO_DARK, DARK_REMARK_MS, now)
        }
    }

    private fun face(event: RobotEvent.Face, now: Long) {
        if (!faceSeen && asleep) wake(now)
        faceSeen = true
        greet(now)
        // Mirrored: the user's right is on the left of the raw picture.
        val x = ((0.5f - event.x) * 2 * FACE_GAIN).coerceIn(-1f, 1f)
        val y = ((event.y - 0.5f) * 2 * FACE_GAIN).coerceIn(-1f, 1f)
        faceX += (x - faceX) * SMOOTHING
        faceY += (y - faceY) * SMOOTHING
    }

    private fun tick(now: Long) {
        if (reaction != null && now >= reactionUntil) reaction = null
        if (music && now >= nextDance) changeDance(now)
        cpuHighSince?.let { if (now - it >= CPU_HOLD_MS) hot = true }

        if (now >= nextBlink) {
            blinkUntil = now + BLINK_MS
            nextBlink = now + random.nextLong(2_000, 6_000)
        }
        if (now >= nextWander) {
            wanderX = random.nextInt(-6, 7) / 10f
            wanderY = random.nextInt(-3, 4) / 10f
            nextWander = now + random.nextLong(1_500, 4_000)
        }

        val delay = idleDelayMs
        if (mode == RobotMode.App && !busy && delay != null && now - lastTouch >= delay) mode = RobotMode.Idle

        val nothingFor = now - lastEvent
        val dancing = music && !calm
        asleep = alert == null && !dancing && when {
            camera -> !faceSeen && now - faceLostAt >= NO_FACE_SLEEP_MS
            else -> nothingFor >= SLEEP_MS
        }

        if (bored != null && now >= boredUntil) bored = null
        if (!calm && !asleep && alert == null && nothingFor >= BORED_MS && now >= nextBored) {
            bored = BORED_FACES[random.nextInt(BORED_FACES.size)]
            boredUntil = now + BORED_FACE_MS
            nextBored = now + random.nextLong(20_000, 40_000)
        }
    }

    private fun publish(now: Long) {
        val expression = alert?.let { faceFor(it.content) }
            ?: reaction.takeIf { now < reactionUntil }
            ?: when {
                asleep -> Expression.Asleep
                dark -> Expression.Squint
                hot -> Expression.Sweating
                music && !calm -> Expression.Dancing
                batteryLow -> Expression.Sleepy
                app == FOCUS_APP -> Expression.Focused
                else -> bored ?: Expression.Neutral
            }
        val following = camera && faceSeen && faceTracking
        _state.value = RobotState(
            expression = expression,
            gazeX = if (following) faceX else wanderX,
            gazeY = if (following) faceY else wanderY,
            lean = lean,
            blinking = now < blinkUntil && !asleep,
            bubble = bubble(now),
            mode = mode,
            dance = dance,
        )
    }

    private fun bubble(now: Long): Bubble? {
        val current = alert
        if (current != null) {
            val content = current.content
            val snoozable = content is AlertContent.Coach && content.kind != CoachAlertKind.Break
            return Bubble(textFor(content), current.id, snoozable)
        }
        val text = remark?.takeIf { now < remarkUntil && !(remarkIdleOnly && mode == RobotMode.App) }
        return text?.let { Bubble(it, null, false) }
    }

    private fun say(text: String, forMs: Long, now: Long, idleOnly: Boolean = false) {
        remark = text
        remarkUntil = now + forMs
        remarkIdleOnly = idleOnly
    }

    private fun changeDance(now: Long) {
        val others = Dance.entries - dance
        dance = others[random.nextInt(others.size)]
        nextDance = now + DANCE_MS
    }

    private fun battery(event: RobotEvent.Battery, now: Long) {
        // The first reading is the state we start in, not the charger being plugged in.
        if (charging == false && event.charging) {
            wake(now)
            react(Expression.Happy, PETTING_MS, now)
        }
        charging = event.charging
        val low = !event.charging && event.percent <= BATTERY_LOW
        if (low && !batteryLow) say(LOW_BATTERY, DARK_REMARK_MS, now)
        batteryLow = low
    }

    private fun greet(now: Long) {
        val t = time ?: return
        if (calm) return
        if (t.hour in MORNING) {
            if (greetedMorning == t.day) return
            greetedMorning = t.day
            say("Good morning!", DARK_REMARK_MS, now)
        } else if (t.hour >= NIGHT_FROM || t.hour < NIGHT_UNTIL) {
            val night = if (t.hour < NIGHT_UNTIL) t.day - 1 else t.day
            if (greetedNight == night) return
            greetedNight = night
            say("Good night", DARK_REMARK_MS, now)
        }
    }

    private fun faceFor(content: AlertContent) = when (content) {
        is AlertContent.ProcessFinished -> Expression.Celebrating
        is AlertContent.Coach -> when (content.kind) {
            CoachAlertKind.Posture, CoachAlertKind.TooClose -> Expression.Worried
            CoachAlertKind.EyesClosed -> Expression.Surprised
            CoachAlertKind.Yawn -> Expression.Yawning
            CoachAlertKind.Phone -> Expression.Suspicious
            CoachAlertKind.Drowsy -> Expression.Sleepy
            CoachAlertKind.Break -> Expression.LookingAway
        }
    }

    private fun textFor(content: AlertContent) = when (content) {
        is AlertContent.ProcessFinished -> "${content.name} is done!"
        is AlertContent.Coach -> when (content.kind) {
            CoachAlertKind.Posture -> "Sit up straight!"
            CoachAlertKind.TooClose -> "A bit too close!"
            CoachAlertKind.EyesClosed -> "Hey, wake up!"
            CoachAlertKind.Yawn -> "Sleepy?"
            CoachAlertKind.Phone -> "Back to work?"
            CoachAlertKind.Drowsy -> "Time for a break?"
            CoachAlertKind.Break -> "Look far away for 20 s"
        }
    }

    private companion object {
        const val FOCUS_APP = "VS Code"
        const val TOO_DARK = "Too dark, I can't see you well"
        const val REACTION_MS = 1_500L
        const val PETTING_MS = 2_500L
        const val DIZZY_MS = 2_000L
        const val STARTLED_MS = 800L
        const val FAST_TAPS_MS = 1_500L
        const val ANNOYING_TAPS = 4
        const val BLINK_MS = 150L
        const val SLEEP_MS = 3 * 60_000L
        const val NO_FACE_SLEEP_MS = 2 * 60_000L
        const val BORED_MS = 90_000L
        const val BORED_FACE_MS = 2_500L
        const val DARK_REMARK_MS = 6_000L
        const val DARK_REMARK_COOLDOWN_MS = 10 * 60_000L
        const val SMOOTHING = 0.25f
        const val LOW_BATTERY = "Battery low"
        const val BATTERY_LOW = 20
        const val SONG_REMARK_MS = 5_000L
        const val DANCE_MS = 10_000L
        const val CPU_HIGH = 85
        const val CPU_CALM = 70
        const val CPU_HOLD_MS = 5_000L
        val MORNING = 5..11
        const val NIGHT_FROM = 23
        const val NIGHT_UNTIL = 5
        const val FACE_GAIN = 1.6f
    }
}
