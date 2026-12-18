package com.deskcompanion.coach

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.deskcompanion.coach.baseline.CoachBaseline
import com.deskcompanion.coach.engine.AlertRules
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Persists the calibration baseline (numbers only) and the coach switches. */
class CoachStore(private val dataStore: DataStore<Preferences>) {
    private val data: Flow<Preferences> =
        dataStore.data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

    val settings: Flow<CoachSettings> = data.map {
        CoachSettings(it[MONITORING] ?: false, it[PC_NOTIFY] ?: false, it[SHOW_PREVIEW] ?: true, readRules(it))
    }

    private fun readRules(p: Preferences): AlertRules {
        val d = AlertRules()
        val off = p[ALERTS_OFF].orEmpty()
        return AlertRules(
            posture = "posture" !in off, eyes = "eyes" !in off, tired = "tired" !in off,
            yawn = "yawn" !in off, phone = "phone" !in off, breaks = "breaks" !in off,
            postureSeconds = p[POSTURE_SECONDS] ?: d.postureSeconds,
            eyesSeconds = p[EYES_SECONDS] ?: d.eyesSeconds,
            phoneSeconds = p[PHONE_SECONDS] ?: d.phoneSeconds,
            repeatMinutes = p[REPEAT_MINUTES] ?: d.repeatMinutes,
        )
    }

    suspend fun update(settings: CoachSettings) {
        dataStore.edit {
            it[MONITORING] = settings.monitoring
            it[PC_NOTIFY] = settings.pcNotify
            it[SHOW_PREVIEW] = settings.showPreview
            val r = settings.rules
            it[ALERTS_OFF] = listOfNotNull(
                "posture".takeUnless { _ -> r.posture }, "eyes".takeUnless { _ -> r.eyes },
                "tired".takeUnless { _ -> r.tired }, "yawn".takeUnless { _ -> r.yawn },
                "phone".takeUnless { _ -> r.phone }, "breaks".takeUnless { _ -> r.breaks },
            ).toSet()
            it[POSTURE_SECONDS] = r.postureSeconds
            it[EYES_SECONDS] = r.eyesSeconds
            it[PHONE_SECONDS] = r.phoneSeconds
            it[REPEAT_MINUTES] = r.repeatMinutes
        }
    }

    suspend fun loadBaseline(): CoachBaseline? = data.first()[BASELINE]?.let(CoachBaseline::fromJson)

    suspend fun saveBaseline(baseline: CoachBaseline) {
        dataStore.edit { it[BASELINE] = baseline.toJson() }
    }

    suspend fun clearBaseline() {
        dataStore.edit { it.remove(BASELINE) }
    }

    private companion object {
        val BASELINE = stringPreferencesKey("baseline_json")
        val MONITORING = booleanPreferencesKey("monitoring")
        val PC_NOTIFY = booleanPreferencesKey("pc_notify")
        val SHOW_PREVIEW = booleanPreferencesKey("show_preview")
        val ALERTS_OFF = stringSetPreferencesKey("alerts_off")
        val POSTURE_SECONDS = intPreferencesKey("posture_seconds")
        val EYES_SECONDS = intPreferencesKey("eyes_seconds")
        val PHONE_SECONDS = intPreferencesKey("phone_seconds")
        val REPEAT_MINUTES = intPreferencesKey("repeat_minutes")
    }
}
