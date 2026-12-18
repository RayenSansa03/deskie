package com.deskcompanion.coach.baseline

/**
 * Every tuning knob of the coach in one place. They are starting values chosen from the design spec and are
 * meant to be adjusted after watching the coach on the real phone and desk.
 */
object CoachConstants {
    /** How many baseline spreads away a metric must be to count as a deviation. */
    const val K = 3f
    /** Hysteresis: a deviation clears only once back inside this many spreads. */
    const val HYSTERESIS_K = 1.5f

    // Floors so an unnaturally steady calibration cannot create a hair trigger.
    const val UPRIGHT_SPREAD_FLOOR = 0.04f
    const val TILT_SPREAD_FLOOR_DEG = 2.5f
    const val WIDTH_SPREAD_FLOOR_FRACTION = 0.03f

    /** Eyes count as closed below this fraction of the calibrated open-eye EAR. */
    const val EAR_CLOSED_RATIO = 0.70f
    const val PERCLOS_LIMIT = 0.15f
    const val PERCLOS_WINDOW_MS = 60_000L
    const val PERCLOS_MIN_SAMPLE_MS = 30_000L

    /** A yawn is the jaw opening this far beyond its calibrated resting value... */
    const val YAWN_JAW_RISE = 0.35f
    /** ...but the level never goes above this, however restless the calibration was. */
    const val YAWN_JAW_MAX = 0.6f
    const val YAWN_HOLD_MS = 1_500L

    /** How long a bad posture (slouch, tilt, too close) must last before it is worth saying. */
    const val DWELL_MS = 10_000L
    /** Eyes shut this long in a row; a blink is far shorter. */
    const val EYES_CLOSED_HOLD_MS = 2_000L
    const val PHONE_HOLD_MS = 3_000L
    /** The same alert does not come back sooner than this. */
    const val COOLDOWN_MS = 60_000L

    const val BREAK_NUDGE_MS = 20 * 60_000L
    const val AWAY_RESET_MS = 5 * 60_000L

    /** Face centre/width shift (fraction of image / of baseline width) that suggests the camera moved. */
    const val DRIFT = 0.15f
    const val DRIFT_WINDOW_MS = 120_000L

    /** Pose data older than this is ignored for posture decisions. */
    const val POSE_MAX_AGE_MS = 3_000L

    const val CALIBRATION_MS = 10_000L
    const val CALIBRATION_MIN_FACE_RATIO = 0.7f
    const val CALIBRATION_MIN_FRAMES = 15
    /** Calibration is rejected when the central 90 % of face widths spans more than this fraction of the median. */
    const val CALIBRATION_MAX_WIDTH_RANGE = 0.20f
}
