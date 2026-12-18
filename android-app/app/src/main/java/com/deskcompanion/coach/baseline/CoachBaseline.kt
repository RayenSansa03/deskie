package com.deskcompanion.coach.baseline

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class MetricBaseline(val median: Float, val spread: Float)

/** The user's calibrated "good posture" numbers. Numeric only; this is all that is ever stored. */
@Serializable
data class CoachBaseline(
    val version: Int = VERSION,
    val ear: MetricBaseline,
    val faceWidth: MetricBaseline,
    val faceCenterX: Float,
    val faceCenterY: Float,
    val pitchDeg: MetricBaseline,
    val upright: MetricBaseline?,
    val shoulderTiltDeg: MetricBaseline?,
    val jawOpen: MetricBaseline,
) {
    fun toJson(): String = json.encodeToString(this)

    companion object {
        const val VERSION = 1
        private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

        /** Null for corrupt text or a version this build does not understand (the user simply recalibrates). */
        fun fromJson(text: String): CoachBaseline? = try {
            json.decodeFromString<CoachBaseline>(text).takeIf { it.version == VERSION }
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
