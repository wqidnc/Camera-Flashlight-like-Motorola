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

    var sensitivity: Sensitivity = Sensitivity.MEDIUM

    private var lastPeakTimestamp: Long = 0
    private var peakCount = 0
    private var lastGestureTimestamp: Long = 0

    private val gestureCooldownMs = 1500L
    private val maxInterChopDelayMs = 600L

    fun start(delay: Int = SensorManager.SENSOR_DELAY_GAME) {
        accelerometer?.let {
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
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_ACCELEROMETER) return

        val now = System.currentTimeMillis()
        if (now - lastGestureTimestamp < gestureCooldownMs) return

        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        val accelMagnitude = sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH

        if (accelMagnitude > sensitivity.thresholdAccel) {
            val timeSinceLastPeak = now - lastPeakTimestamp

            if (lastPeakTimestamp == 0L || timeSinceLastPeak in 60..maxInterChopDelayMs) {
                peakCount++
                lastPeakTimestamp = now

                if (peakCount >= 2) {
                    lastGestureTimestamp = now
                    resetState()
                    onChopDetected()
                }
            } else {
                peakCount = 1
                lastPeakTimestamp = now
            }
        } else {
            if (lastPeakTimestamp > 0 && (now - lastPeakTimestamp > maxInterChopDelayMs)) {
                resetState()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
