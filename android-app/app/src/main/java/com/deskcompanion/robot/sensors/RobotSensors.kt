package com.deskcompanion.robot.sensors

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.view.Surface
import android.view.WindowManager
import com.deskcompanion.robot.brain.RobotEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import javax.inject.Inject
import kotlin.math.abs

/**
 * Accelerometer, proximity and light as robot events. The sensors are registered only while the flow is
 * collected; a phone without one of them simply never sends that reaction.
 */
class RobotSensors @Inject constructor(@ApplicationContext private val context: Context) {
    fun events(): Flow<RobotEvent> = callbackFlow {
        val manager = context.getSystemService(SensorManager::class.java)
        val windows = context.getSystemService(WindowManager::class.java)
        val shake = ShakeDetector()
        val dark = DarkDetector()
        var near = false
        var lean = 0f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val now = SystemClock.uptimeMillis()
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        val (x, y, z) = event.values
                        if (shake.add(x, y, z, now)) trySend(RobotEvent.Shake)
                        @Suppress("DEPRECATION")
                        val reversed = windows.defaultDisplay.rotation == Surface.ROTATION_270
                        val tilt = tiltX(y, reversed)
                        if (abs(tilt - lean) > TILT_STEP) {
                            lean = tilt
                            trySend(RobotEvent.Tilt(tilt))
                        }
                    }
                    Sensor.TYPE_PROXIMITY -> {
                        val isNear = event.values[0] < minOf(event.sensor.maximumRange, NEAR_CM)
                        if (isNear && !near) trySend(RobotEvent.HandNear)
                        near = isNear
                    }
                    Sensor.TYPE_LIGHT -> dark.add(event.values[0], now)?.let { trySend(RobotEvent.Dark(it)) }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_PROXIMITY, Sensor.TYPE_LIGHT)
            .mapNotNull { manager.getDefaultSensor(it) }
            .forEach { manager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        awaitClose { manager.unregisterListener(listener) }
    }

    /** Charge level and whether it is on power; the current state arrives at once. */
    fun battery(): Flow<RobotEvent> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level < 0 || scale <= 0) return
                val charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                trySend(RobotEvent.Battery(level * 100 / scale, charging))
            }
        }
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        awaitClose { context.unregisterReceiver(receiver) }
    }

    private companion object {
        const val NEAR_CM = 5f
        const val TILT_STEP = 0.1f
    }
}
