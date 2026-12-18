package com.deskcompanion.coach

import androidx.datastore.preferences.core.stringPreferencesKey
import com.deskcompanion.coach.baseline.CoachBaseline
import com.deskcompanion.coach.baseline.MetricBaseline
import com.deskcompanion.pairing.InMemoryPreferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoachStoreTest {
    private val baseline = CoachBaseline(
        ear = MetricBaseline(0.3f, 0.01f), faceWidth = MetricBaseline(0.3f, 0.005f), faceCenterX = 0.5f, faceCenterY = 0.5f,
        pitchDeg = MetricBaseline(0f, 1f), upright = MetricBaseline(0.85f, 0.02f),
        shoulderTiltDeg = MetricBaseline(2f, 1f), jawOpen = MetricBaseline(0.05f, 0.01f),
    )

    @Test fun `baseline round trips and can be cleared`() = runTest {
        val store = CoachStore(InMemoryPreferencesDataStore())
        assertNull(store.loadBaseline())
        store.saveBaseline(baseline)
        assertEquals(baseline, store.loadBaseline())
        store.clearBaseline()
        assertNull(store.loadBaseline())
    }

    @Test fun `settings default to everything off and persist`() = runTest {
        val store = CoachStore(InMemoryPreferencesDataStore())
        assertEquals(CoachSettings(monitoring = false, pcNotify = false), store.settings.first())
        store.update(CoachSettings(monitoring = true, pcNotify = true))
        assertEquals(CoachSettings(monitoring = true, pcNotify = true), store.settings.first())
    }

    @Test fun `corrupt or future baseline text is treated as no baseline`() = runTest {
        val ds = InMemoryPreferencesDataStore()
        val store = CoachStore(ds)
        ds.updateData { it.toMutablePreferences().apply { this[stringPreferencesKey("baseline_json")] = "{broken" } }
        assertNull(store.loadBaseline())
        ds.updateData { it.toMutablePreferences().apply { this[stringPreferencesKey("baseline_json")] = baseline.toJson().replace("\"version\":1", "\"version\":42") } }
        assertNull(store.loadBaseline())
    }

    @Test fun `alert rules are kept`() = kotlinx.coroutines.test.runTest {
        val store = CoachStore(InMemoryPreferencesDataStore())
        val rules = com.deskcompanion.coach.engine.AlertRules(phone = false, eyesSeconds = 5, repeatMinutes = 8)
        store.update(CoachSettings(rules = rules))
        assertEquals(rules, store.settings.first().rules)
    }
}
