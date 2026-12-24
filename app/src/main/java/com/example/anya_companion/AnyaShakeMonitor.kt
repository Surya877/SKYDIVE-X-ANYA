package com.example.anya_companion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Real Android Accelerometer monitor (zero-permission normal hardware sensor).
 * Detects vigorous phone shaking to trigger Anya's dizzy/fainted "Stop!!!" reaction.
 * Always started only while actively visible or while the user-started overlay is running.
 */
class AnyaShakeMonitor(
    context: Context,
    private val onHeavyShake: () -> Unit,
) : SensorEventListener {

    private val sensorManager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val detector = ShakeDetectorMath()

    private val _isAvailable = MutableStateFlow(accelerometer != null)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _intensity = MutableStateFlow(0f)
    val intensity: StateFlow<Float> = _intensity.asStateFlow()

    @Volatile private var registered = false

    fun start() {
        if (registered || accelerometer == null || sensorManager == null) return
        detector.reset()
        registered = sensorManager.registerListener(
            this,
            accelerometer,
            SensorManager.SENSOR_DELAY_GAME,
        )
    }

    fun stop() {
        if (!registered || sensorManager == null) return
        sensorManager.unregisterListener(this)
        registered = false
        _intensity.value = 0f
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || event.values.size < 3) return
        val (triggered, strength) = detector.onSample(
            x = event.values[0],
            y = event.values[1],
            z = event.values[2],
            nowMs = SystemClock.elapsedRealtime(),
        )
        _intensity.value = strength
        if (triggered) {
            onHeavyShake()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
