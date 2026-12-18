package com.deskcompanion.deck

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.deskcompanion.core.network.ConnectionState
import com.deskcompanion.core.protocol.ActionInfo
import com.deskcompanion.core.theme.DeskTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Runs on a device/emulator: `./gradlew connectedDebugAndroidTest`. */
class DeckScreenTest {
    @get:Rule val rule = createComposeRule()

    private val mute = ActionInfo("mute_mic", "Mute mic", "mic_off", "audio")

    private class RecordingActions : DeckActions {
        val clicked = mutableListOf<String>()
        override fun onButtonClick(id: String) { clicked += id }
        override fun onConfirm() = Unit
        override fun onDismissConfirm() = Unit
        override fun onCategorySelected(category: String?) = Unit
    }

    private fun show(state: DeckUiState, actions: DeckActions = RecordingActions()) =
        rule.setContent { DeskTheme { DeckContent(uiState = state, actions = actions) } }

    @Test
    fun tile_meets_the_72dp_touch_target_minimum() {
        show(DeckUiState(buttons = listOf(DeckButton(mute)), connection = ConnectionState.Connected))
        rule.onNodeWithText("Mute mic").assertHeightIsAtLeast(72.dp)
    }

    @Test
    fun tile_click_reports_its_action_id_when_connected() {
        val actions = RecordingActions()
        show(DeckUiState(buttons = listOf(DeckButton(mute)), connection = ConnectionState.Connected), actions)
        rule.onNodeWithText("Mute mic").assertIsEnabled().performClick()
        assertEquals(listOf("mute_mic"), actions.clicked)
    }

    @Test
    fun tiles_are_disabled_while_not_connected() {
        show(DeckUiState(buttons = listOf(DeckButton(mute)), connection = ConnectionState.Failed("lost")))
        rule.onNodeWithText("Mute mic").assertIsNotEnabled()
    }
}
