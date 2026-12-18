package com.deskcompanion.coach.engine

import com.deskcompanion.coach.baseline.CoachBaseline
import com.deskcompanion.coach.baseline.CoachConstants
import com.deskcompanion.coach.baseline.DriftDetector
import com.deskcompanion.coach.baseline.Thresholds
import com.deskcompanion.coach.metrics.FrameMetrics
import kotlin.math.roundToInt

/**
 * The coach's brain: consumes [FrameMetrics] one at a time and returns the current [CoachState] plus any
 * [CoachEvent]s. Pure and deterministic (time comes from the frames), so it is tested with synthetic sequences.
 * Without a baseline only presence is tracked: no posture or fatigue judgement is possible yet.
 */
class CoachEngine(baseline: CoachBaseline?) {
    class Output(val state: CoachState, val events: List<CoachEvent>)

    private var baseline: CoachBaseline? = baseline
    private var th: Thresholds? = null
    private var drift: DriftDetector? = null
    private var snoozeUntil = 0L
    private var rules = AlertRules()

    private lateinit var postureGate: AlertGate
    private lateinit var closeGate: AlertGate
    private lateinit var drowsyGate: AlertGate
    private lateinit var yawnGate: AlertGate
    private lateinit var eyesGate: AlertGate
    private lateinit var phoneGate: AlertGate
    private lateinit var perclos: PerclosWindow
    private lateinit var badPosture: PerclosWindow
    private var slouchActive = false
    private var tiltActive = false
    private var closeActive = false
    private var lastYawnAt: Long? = null
    private var poorSince: Long? = null
    private var posture = PostureStatus.Unknown

    private var recalibrate = false
    private val breaks = BreakTracker()

    init {
        reset()
    }

    /** New delays restart the timers; readings already gathered are kept. */
    fun setRules(r: AlertRules) {
        if (r == rules) return
        rules = r
        buildGates()
    }

    fun setBaseline(b: CoachBaseline?) {
        baseline = b
        reset()
    }

    /** The user took the break (or dismissed the nudge): start the next 20 minutes from now. */
    fun acknowledgeBreak(nowMs: Long) = breaks.acknowledge(nowMs)

    fun snooze(untilMs: Long) {
        snoozeUntil = untilMs
        listOf(postureGate, closeGate, drowsyGate, yawnGate, eyesGate, phoneGate).forEach { it.snooze(untilMs) }
    }

    private fun reset() {
        val c = CoachConstants
        th = baseline?.let { Thresholds(it) }
        drift = baseline?.let { DriftDetector(it) }
        perclos = PerclosWindow(c.PERCLOS_WINDOW_MS)
        badPosture = PerclosWindow(SCORE_WINDOW_MS)
        slouchActive = false; tiltActive = false; closeActive = false
        lastYawnAt = null
        poorSince = null
        posture = PostureStatus.Unknown
        recalibrate = false
        buildGates()
    }

    private fun buildGates() {
        val c = CoachConstants
        val cooldown = rules.repeatMinutes * 60_000L
        postureGate = AlertGate(rules.postureSeconds * 1000L, cooldown)
        closeGate = AlertGate(rules.postureSeconds * 1000L, cooldown)
        drowsyGate = AlertGate(0, cooldown)
        yawnGate = AlertGate(c.YAWN_HOLD_MS, cooldown)
        eyesGate = AlertGate(rules.eyesSeconds * 1000L, cooldown)
        phoneGate = AlertGate(rules.phoneSeconds * 1000L, cooldown)
        snooze(snoozeUntil)
    }

    fun update(m: FrameMetrics): Output {
        val events = ArrayList<CoachEvent>()
        val now = m.timestampMs
        val t = th

        // Breaks matter even before calibration, and a snooze never hides them.
        if (breaks.update(m.facePresent, now)) events += CoachEvent(CoachAlertKind.Break, now)

        // A phone in the picture needs no calibration.
        if (phoneGate.update(m.phoneVisible, !m.phoneVisible, now)) events += CoachEvent(CoachAlertKind.Phone, now)

        if (t != null) {
            recalibrate = drift?.update(m) ?: false
            if (m.facePresent) evaluate(m, t, events) else interruptGates()
        }
        return Output(state(m), events.filter { rules.allows(it.kind) })
    }

    private fun interruptGates() {
        postureGate.interrupt(); closeGate.interrupt(); drowsyGate.interrupt(); yawnGate.interrupt(); eyesGate.interrupt()
        poorSince = null
        posture = PostureStatus.Unknown
    }

    private fun evaluate(m: FrameMetrics, t: Thresholds, events: MutableList<CoachEvent>) {
        val now = m.timestampMs

        // Posture: needs a fresh pose; otherwise we simply do not know.
        val upright = m.upright
        val poseFresh = upright != null && (m.poseAgeMs ?: Long.MAX_VALUE) <= CoachConstants.POSE_MAX_AGE_MS
        var posturePoor = false
        if (poseFresh) {
            t.slouchBelow?.let { below -> slouchActive = hysteresis(slouchActive, upright!! < below, upright >= t.slouchClear!!) }
            val tilt = m.shoulderTiltDeg
            if (tilt != null && t.tiltBeyondDeg != null) {
                tiltActive = hysteresis(tiltActive, tilt > t.tiltBeyondDeg, tilt <= t.tiltClearDeg!!)
            }
            posturePoor = slouchActive || tiltActive
            if (postureGate.update(posturePoor, !posturePoor, now)) events += CoachEvent(CoachAlertKind.Posture, now)
        } else {
            postureGate.interrupt()
        }

        // Leaning in towards the screen.
        val width = m.faceWidth
        if (width != null) {
            closeActive = hysteresis(closeActive, width > t.tooCloseAbove, width <= t.tooCloseClear)
            if (closeGate.update(closeActive, !closeActive, now)) events += CoachEvent(CoachAlertKind.TooClose, now)
        }
        badPosture.add(now, posturePoor || closeActive)

        val poor = posturePoor || closeActive
        val since = if (poor) poorSince ?: now else null
        poorSince = since
        posture = when {
            since != null -> if (now - since >= STATUS_BAD_AFTER_MS) PostureStatus.Bad else PostureStatus.Warning
            poseFresh -> PostureStatus.Good
            else -> PostureStatus.Unknown
        }

        // Eyes shut right now, as opposed to the slow PERCLOS measure below.
        val ear = m.ear
        if (ear == null) {
            eyesGate.interrupt()
        } else {
            val shut = ear < t.earClosed
            if (eyesGate.update(shut, !shut, now)) events += CoachEvent(CoachAlertKind.EyesClosed, now)
        }

        // Drowsiness: PERCLOS over the last minute, only once enough of it has been observed.
        m.ear?.let { perclos.add(now, it < t.earClosed) }
        val p = perclos.fraction()
        val enough = perclos.spanMs >= CoachConstants.PERCLOS_MIN_SAMPLE_MS
        val drowsy = enough && p > CoachConstants.PERCLOS_LIMIT
        if (drowsyGate.update(drowsy, p <= CoachConstants.PERCLOS_LIMIT * 0.67f, now)) {
            events += CoachEvent(CoachAlertKind.Drowsy, now)
        }

        // Yawn: wide-open jaw held for a moment.
        val jaw = m.jawOpen
        if (jaw != null) {
            if (yawnGate.update(jaw >= t.yawnJaw, jaw < t.yawnJaw * 0.7f, now)) {
                lastYawnAt = now
                events += CoachEvent(CoachAlertKind.Yawn, now)
            }
        }
    }

    /** A value that trips at one level but only releases at a different, safer one. */
    private fun hysteresis(wasActive: Boolean, trips: Boolean, released: Boolean) = if (wasActive) !released else trips

    private fun state(m: FrameMetrics): CoachState {
        val p = perclos.fraction()
        val enough = perclos.spanMs >= CoachConstants.PERCLOS_MIN_SAMPLE_MS
        val fatigue = when {
            enough && p > CoachConstants.PERCLOS_LIMIT -> FatigueLevel.Drowsy
            (enough && p > CoachConstants.PERCLOS_LIMIT / 2) || lastYawnAt?.let { m.timestampMs - it < RECENT_YAWN_MS } == true -> FatigueLevel.Tired
            else -> FatigueLevel.Alert
        }
        val score = if (th == null || badPosture.spanMs == 0L) null else (100 - 100 * badPosture.fraction()).roundToInt()
        return CoachState(
            presence = m.facePresent,
            calibrated = th != null,
            postureScore = score,
            fatigue = fatigue,
            perclos = p,
            workedMs = breaks.workedMs,
            nextBreakInMs = breaks.nextInMs,
            recalibrateSuggested = recalibrate,
            posture = posture,
        )
    }

    private companion object {
        const val SCORE_WINDOW_MS = 5 * 60_000L
        const val STATUS_BAD_AFTER_MS = 8_000L
        const val RECENT_YAWN_MS = 5 * 60_000L
    }
}
