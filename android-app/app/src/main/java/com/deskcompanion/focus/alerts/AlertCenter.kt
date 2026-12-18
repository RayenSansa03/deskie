package com.deskcompanion.focus.alerts

import com.deskcompanion.coach.engine.CoachAlertKind
import com.deskcompanion.focus.StatsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where producers hand alerts over; lets tests (and the coach) post without the whole [AlertCenter]. */
interface AlertSink {
    fun post(content: AlertContent)
}

sealed interface AlertContent {
    data class Coach(val kind: CoachAlertKind) : AlertContent
    data class ProcessFinished(val name: String, val runtimeSec: Long) : AlertContent
}

data class Alert(val id: Long, val content: AlertContent) {
    /** Minutes the coach goes quiet when the user taps Snooze; null where snoozing makes no sense. */
    val snoozeMinutes: Int?
        get() = (content as? AlertContent.Coach)?.takeIf { it.kind != CoachAlertKind.Break }?.let { COACH_SNOOZE_MINUTES }

    private companion object {
        const val COACH_SNOOZE_MINUTES = 30
    }
}

/**
 * Shows one alert at a time. Later ones wait in a short queue (oldest dropped past [MAX_QUEUED] so a
 * burst can never bury the user); every alert dismisses itself after [autoDismissMs].
 */
class AlertCenter(
    private val stats: StatsRepository,
    private val scope: CoroutineScope,
    private val autoDismissMs: Long = 30_000,
) : AlertSink {
    private val lock = Any()
    private val queue = ArrayDeque<Alert>()
    private var nextId = 1L
    private var timer: Job? = null

    private val _current = MutableStateFlow<Alert?>(null)
    val current: StateFlow<Alert?> = _current.asStateFlow()

    /** Begin turning PC "process finished" events into alerts. Called once, from the DI provider. */
    fun start() {
        scope.launch {
            stats.processFinished.collect { post(AlertContent.ProcessFinished(it.name, it.runtimeSec)) }
        }
    }

    override fun post(content: AlertContent) {
        synchronized(lock) {
            val alert = Alert(nextId++, content)
            if (_current.value == null) {
                show(alert)
            } else {
                if (queue.size >= MAX_QUEUED) queue.removeFirst()
                queue.addLast(alert)
            }
        }
    }

    /** Ignored unless [id] is the alert on screen, so a late timer or double tap cannot skip the next one. */
    fun dismiss(id: Long) = synchronized(lock) {
        if (_current.value?.id != id) return@synchronized
        timer?.cancel()
        val next = queue.removeFirstOrNull()
        if (next == null) _current.value = null else show(next)
    }

    private fun show(alert: Alert) {
        _current.value = alert
        timer?.cancel()
        timer = scope.launch {
            delay(autoDismissMs)
            dismiss(alert.id)
        }
    }

    private companion object {
        const val MAX_QUEUED = 5
    }
}

fun formatRuntime(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        seconds < 60 -> "$seconds s"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}
