package com.deskcompanion.deck

import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.ui.graphics.vector.ImageVector
import com.deskcompanion.R

/** Logos for the tools that have one, or null to use [iconFor]. */
@DrawableRes
fun brandIconFor(name: String): Int? = when (name) {
    "spotify" -> R.drawable.ic_brand_spotify
    "github" -> R.drawable.ic_brand_github
    "colab" -> R.drawable.ic_brand_colab
    "kaggle" -> R.drawable.ic_brand_kaggle
    else -> null
}

/** Maps the `icon` name from actions.yaml to a drawable; unknown names fall back to a bolt. */
fun iconFor(name: String): ImageVector = when (name) {
    "lock" -> Icons.Filled.Lock
    "mic" -> Icons.Filled.Mic
    "mic_off" -> Icons.Filled.MicOff
    "play", "play_pause" -> Icons.Filled.PlayArrow
    "skip_next" -> Icons.Filled.SkipNext
    "skip_previous" -> Icons.Filled.SkipPrevious
    "volume_up" -> Icons.AutoMirrored.Filled.VolumeUp
    "volume_down" -> Icons.AutoMirrored.Filled.VolumeDown
    "volume_off" -> Icons.AutoMirrored.Filled.VolumeOff
    "desktop" -> Icons.Filled.DesktopWindows
    "folder" -> Icons.Filled.Folder
    "app" -> Icons.Filled.Apps
    "script" -> Icons.Filled.Terminal
    else -> Icons.Filled.Bolt
}
