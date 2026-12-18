package com.deskcompanion.coach.pipeline

enum class Thermal {
    None, Light, Moderate, Severe;

    companion object {
        /** Maps `PowerManager.THERMAL_STATUS_*` (0 none, 1 light, 2 moderate, 3+ severe or worse). Kept free of android imports. */
        fun fromPowerManager(status: Int): Thermal = when {
            status <= 0 -> None
            status == 1 -> None
            status == 2 -> Moderate
            else -> Severe
        }
    }
}

/**
 * How often to analyse. [faceIntervalMs] null means paused; the pose landmarker runs on every
 * [poseEveryNthFace]-th analysed frame (pose changes slowly, so it needs far fewer runs than the face).
 */
data class Cadence(val faceIntervalMs: Long?, val poseEveryNthFace: Int)

/** Keeps the phone cool and the battery alive: full rate only when it is useful. */
object DutyCyclePolicy {
    fun cadence(thermal: Thermal, faceRecentlySeen: Boolean, drowsySuspected: Boolean): Cadence = when {
        thermal == Thermal.Severe -> Cadence(null, 4)
        thermal == Thermal.Moderate -> Cadence(1_000, 4)
        !faceRecentlySeen -> Cadence(1_000, Int.MAX_VALUE)
        drowsySuspected -> Cadence(166, 6)
        else -> Cadence(250, 4)
    }
}
