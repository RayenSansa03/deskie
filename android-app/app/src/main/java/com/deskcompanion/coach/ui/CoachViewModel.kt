package com.deskcompanion.coach.ui

import androidx.camera.core.Preview
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deskcompanion.coach.CoachController
import com.deskcompanion.coach.engine.AlertRules
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class CoachViewModel @Inject constructor(private val controller: CoachController) : ViewModel(), CoachActions {
    private val permissionDenied = MutableStateFlow(false)

    val uiState: StateFlow<CoachScreenState> = combine(controller.ui, permissionDenied) { ui, denied -> ui.toScreenState(denied) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, controller.ui.value.toScreenState(false))

    /** The shell attaches the Activity lifecycle so monitoring keeps running whichever tab is open. */
    fun attach(owner: LifecycleOwner) = controller.attach(owner)
    fun detach(owner: LifecycleOwner) = controller.detach(owner)

    override fun onMonitoringChange(on: Boolean) {
        if (on) permissionDenied.value = false
        controller.setMonitoring(on)
    }

    override fun onRulesChange(rules: AlertRules) = controller.setRules(rules)
    override fun onShowPreviewChange(on: Boolean) = controller.setShowPreview(on)
    override fun onPreview(provider: Preview.SurfaceProvider?) = controller.setPreview(provider)
    override fun onPcNotifyChange(on: Boolean) = controller.setPcNotify(on)
    override fun onCalibrate() = controller.startCalibration()
    override fun onCancelCalibration() = controller.cancelCalibration()
    override fun onBreakDone() = controller.acknowledgeBreak()
    override fun onSnooze(minutes: Int) = controller.snooze(minutes)
    override fun onClearBaseline() = controller.clearBaseline()

    override fun onPermissionResult(granted: Boolean) {
        permissionDenied.value = !granted
        if (granted) {
            controller.setMonitoring(true)
            controller.refresh()
        } else {
            controller.setMonitoring(false)
        }
    }
}
