package com.deskcompanion.robot

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.compose.ui.graphics.Color
import com.deskcompanion.core.theme.AppTheme
import com.deskcompanion.core.theme.DeskColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

/** A colour picked for the eyes on their own; without one they follow the theme. */
enum class EyeColor(val color: Color) {
    Blue(AppTheme.Blue.accent),
    Pink(AppTheme.Pink.accent),
    Green(AppTheme.Green.accent),
    Violet(AppTheme.Violet.accent),
    Orange(AppTheme.Orange.accent),
    Red(AppTheme.Red.accent),
    Amber(DeskColors.EyeAmber),
    White(DeskColors.Text),
}

/** Choices saved by the first version of the settings; "Ice" was the default, which is now "follow the theme". */
private val OLD_EYE_NAMES = mapOf("Rose" to EyeColor.Pink, "Mint" to EyeColor.Green)

/** [idleSeconds] 0 means never go idle by itself. */
data class RobotSettings(
    val calm: Boolean = false,
    val idleSeconds: Int = 30,
    val sensors: Boolean = true,
    val faceTracking: Boolean = true,
    val theme: AppTheme = AppTheme.Blue,
    /** null: the eyes take the theme colour. */
    val eyeColor: EyeColor? = null,
    /** How many times the "swipe up" hint has been shown. */
    val hintsShown: Int = 0,
) {
    /** The colour the eyes are drawn in. */
    val eyes: Color get() = eyeColor?.color ?: theme.accent

    companion object {
        val IDLE_CHOICES = listOf(15, 30, 60, 0)
    }
}

class RobotStore(private val dataStore: DataStore<Preferences>) {
    val settings: Flow<RobotSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            val d = RobotSettings()
            RobotSettings(
                calm = p[CALM] ?: d.calm,
                idleSeconds = p[IDLE_SECONDS] ?: d.idleSeconds,
                sensors = p[SENSORS] ?: d.sensors,
                faceTracking = p[FACE] ?: d.faceTracking,
                theme = AppTheme.entries.firstOrNull { it.name == p[THEME] } ?: d.theme,
                eyeColor = p[COLOR]?.let { saved -> EyeColor.entries.firstOrNull { it.name == saved } ?: OLD_EYE_NAMES[saved] },
                hintsShown = p[HINTS] ?: 0,
            )
        }

    suspend fun current(): RobotSettings = settings.first()

    suspend fun update(settings: RobotSettings) {
        dataStore.edit {
            it[CALM] = settings.calm
            it[IDLE_SECONDS] = settings.idleSeconds
            it[SENSORS] = settings.sensors
            it[FACE] = settings.faceTracking
            it[THEME] = settings.theme.name
            if (settings.eyeColor == null) it.remove(COLOR) else it[COLOR] = settings.eyeColor.name
            it[HINTS] = settings.hintsShown
        }
    }

    private companion object {
        val CALM = booleanPreferencesKey("calm")
        val IDLE_SECONDS = intPreferencesKey("idle_seconds")
        val SENSORS = booleanPreferencesKey("sensors")
        val FACE = booleanPreferencesKey("face_tracking")
        val COLOR = stringPreferencesKey("eye_color")
        val THEME = stringPreferencesKey("theme")
        val HINTS = intPreferencesKey("hints_shown")
    }
}
