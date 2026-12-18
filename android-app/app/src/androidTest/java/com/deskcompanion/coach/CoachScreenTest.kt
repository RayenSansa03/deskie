package com.deskcompanion.coach

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.deskcompanion.coach.engine.FatigueLevel
import com.deskcompanion.coach.ui.CalibrationPanelState
import com.deskcompanion.coach.ui.CoachActions
import com.deskcompanion.coach.ui.CoachContent
import com.deskcompanion.coach.ui.CoachScreenState
import com.deskcompanion.coach.ui.CoachSetup
import com.deskcompanion.core.theme.DeskTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Runs on a device (connectedDebugAndroidTest). */
class CoachScreenTest {
    @get:Rule val rule = createComposeRule()

    private class Recorder : CoachActions {
        val calls = mutableListOf<String>()
        override fun onMonitoringChange(on: Boolean) { calls += "monitoring:$on" }
        override fun onPcNotifyChange(on: Boolean) { calls += "pc:$on" }
        override fun onCalibrate() { calls += "calibrate" }
        override fun onCancelCalibration() { calls += "cancel" }
        override fun onBreakDone() { calls += "break" }
        override fun onSnooze(minutes: Int) { calls += "snooze:$minutes" }
        override fun onClearBaseline() { calls += "clear" }
        override fun onPermissionResult(granted: Boolean) { calls += "permission:$granted" }
    }

    private val base = CoachScreenState(
        monitoring = false, pcNotify = false, setup = CoachSetup.Ready, calibrated = false, presence = false,
        postureScore = null, fatigue = FatigueLevel.Alert, perclosPercent = 0, nextBreakInMs = 20 * 60_000L,
        recalibrateSuggested = false, snoozed = false, calibration = null,
    )

    private fun show(state: CoachScreenState, actions: CoachActions = Recorder(), onAllow: () -> Unit = {}, onSettings: () -> Unit = {}) =
        rule.setContent { DeskTheme { CoachContent(state, actions, onAllow, onSettings) } }

    @Test fun fresh_install_offers_to_start_and_states_the_privacy_promise() {
        show(base)
        rule.onNodeWithText("Calibrate").assertExists()
        rule.onNodeWithText("Start coach").assertExists()
        rule.onNodeWithText("Camera frames never leave this phone and are never saved.").assertExists()
    }

    @Test fun denied_permission_offers_both_fixes() {
        var allowed = 0
        var settings = 0
        show(base.copy(setup = CoachSetup.PermissionDenied), onAllow = { allowed++ }, onSettings = { settings++ })
        rule.onNodeWithText("Allow camera").performClick()
        rule.onNodeWithText("Open app settings").performClick()
        assertEquals(1, allowed)
        assertEquals(1, settings)
    }

    @Test fun missing_models_name_the_files() {
        show(base.copy(setup = CoachSetup.ModelMissing(listOf("face_landmarker.task"))))
        rule.onNodeWithText("Model files are missing.").assertExists()
    }

    @Test fun calibration_shows_countdown_and_whether_the_face_is_visible() {
        show(base.copy(calibration = CalibrationPanelState.Guiding(7, 0.3f, false, null, null, null)))
        rule.onNodeWithText("Sit the way you want to sit… 7 s").assertExists()
        rule.onNodeWithText("I can't see you").assertExists()
    }

    @Test fun break_button_and_switch_call_back() {
        val actions = Recorder()
        show(base, actions)
        rule.onNodeWithText("I took a break").performScrollTo().performClick()
        rule.onNodeWithText("Monitor").performClick()
        assertEquals(listOf("break", "monitoring:true"), actions.calls)
    }

    @Test fun recalibration_banner_appears_when_suggested() {
        show(base.copy(calibrated = true, recalibrateSuggested = true))
        rule.onNodeWithText("The phone seems to have moved.").assertExists()
    }
}
