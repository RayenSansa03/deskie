package com.deskcompanion.focus

/** `mm:ss`, rounded up so a running countdown never shows 00:00 before it has really ended. */
fun formatCountdown(ms: Long): String {
    val totalSeconds = (ms + 999) / 1000
    return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
