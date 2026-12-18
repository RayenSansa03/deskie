package com.deskcompanion.focus

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import com.deskcompanion.core.protocol.PcStats
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space

/** A compact strip of PC numbers. Each value is written out, so nothing depends on colour or a bar. */
@Composable
fun StatGauges(stats: PcStats?, modifier: Modifier = Modifier) {
    if (stats == null) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.S)) {
            Icon(Icons.Filled.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(Sizes.Icon))
            Text("PC offline", style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.S)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.S)) {
            Stat("CPU", "${stats.cpuUsage} %", temperature(stats.cpuTempC?.toString()))
            Stat("RAM", "%.1f GB".format(stats.ramUsedGb), "of %.0f GB".format(stats.ramTotalGb))
            val gpu = stats.gpu
            if (gpu == null) {
                Stat("GPU", "—", "No NVIDIA GPU")
            } else {
                Stat("GPU", "${gpu.usage} %", temperature(gpu.tempC?.toString()))
                Stat("VRAM", "%.1f GB".format(gpu.memUsedGb), "of %.0f GB".format(gpu.memTotalGb))
            }
        }
    }
}

private fun temperature(celsius: String?) = "Temp ${celsius?.let { "$it °C" } ?: "n/a"}"

@Composable
private fun RowScope.Stat(label: String, value: String, detail: String) {
    Card(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
        Column(Modifier.padding(Space.S)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
