package com.deskcompanion.coach.pipeline

import android.content.Context
import android.os.PowerManager
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Tracks the phone's thermal status so the pipeline can slow down or pause before it overheats. */
internal class ThermalMonitor(context: Context) {
    private val power = context.getSystemService(PowerManager::class.java)
    private val _thermal = MutableStateFlow(Thermal.None)
    val thermal: StateFlow<Thermal> = _thermal.asStateFlow()

    private val listener = PowerManager.OnThermalStatusChangedListener { _thermal.value = Thermal.fromPowerManager(it) }

    fun start(executor: Executor) {
        _thermal.value = Thermal.fromPowerManager(power.currentThermalStatus)
        power.addThermalStatusListener(executor, listener)
    }

    fun stop() = power.removeThermalStatusListener(listener)
}
