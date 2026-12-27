package com.example.cameragesture.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

class ChopGestureDetector(
    context: Context,
    private val onChopDetected: () -> Unit
) : SensorEventListener {

    enum class Sensitivity(val thresholdAccel: Float) {
        LOW(18.0f),
        MEDIUM(14.0f),
        HIGH(10.5f)
    }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    var sensitivity: Sensitivity = Sensitivity.MEDIUM

    private var armed = true
    private var lastPeakTimestamp: Long = 0
    private var peakCount = 0
    private var lastGestureTimestamp: Long = 0

    private var currentGyroMagnitude = 0.0f

    private val gestureCooldownMs = 1800L
    private val maxInterChopDelayMs = 600L
    private val maxAllowedGyroRotation = 2.0f

    fun start(delay: Int = SensorManager.SENSOR_DELAY_GAME) {
        accelerometer?.let {
            sensorManager.registerListener(this, it, delay)
        }
        gyroscope?.let {
            sensorManager.registerListener(this, it, delay)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        resetState()
    }

    private fun resetState() {
        peakCount = 0
        lastPeakTimestamp = 0
        armed = true
        currentGyroMagnitude = 0.0f
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return

        if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            val gx = event.values[0]
            val gy = event.values[1]
            val gz = event.values[2]
            currentGyroMagnitude = sqrt(gx * gx + gy * gy + gz * gz)
            return
        }

        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return

        if (currentGyroMagnitude > maxAllowedGyroRotation) {
            resetState()
            return
        }

        val now = event.timestamp / 1_000_000
        if (now - lastGestureTimestamp < gestureCooldownMs) return

        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        val force = sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH

        if (force < sensitivity.thresholdAccel * 0.4f) {
            armed = true
            return
        }
        if (!armed || force < sensitivity.thresholdAccel) return
        armed = false

        val gap = now - lastPeakTimestamp
        if (gap < 150) return
        if (gap > maxInterChopDelayMs) peakCount = 0

        lastPeakTimestamp = now
        if (++peakCount >= 2) {
            lastGestureTimestamp = now
            resetState()
            onChopDetected()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
