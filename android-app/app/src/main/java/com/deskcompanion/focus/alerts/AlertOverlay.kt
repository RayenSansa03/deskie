package com.deskcompanion.focus.alerts

import androidx.lifecycle.ViewModel
import com.deskcompanion.coach.CoachController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class AlertViewModel @Inject constructor(
    private val center: AlertCenter,
    private val coach: CoachController,
) : ViewModel() {
    val current: StateFlow<Alert?> = center.current
    fun dismiss(id: Long) = center.dismiss(id)

    /** Silences the coach for the alert's snooze period and closes it; a repeat tap on a gone alert does nothing. */
    fun snooze(alert: Alert) {
        if (center.current.value?.id != alert.id) return
        alert.snoozeMinutes?.let(coach::snooze)
        center.dismiss(alert.id)
    }
}
