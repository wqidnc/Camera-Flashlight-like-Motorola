package com.example.cameragesture.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs

class WristTwistDetector(
    context: Context,
    private val onGestureDetected: () -> Unit
) : SensorEventListener {

    enum class Sensitivity(val thresholdRadSec: Float) {
        LOW(4.5f),
        MEDIUM(3.5f),
        HIGH(2.5f)
    }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    var sensitivity: Sensitivity = Sensitivity.MEDIUM

    private var lastDirection = 0
    private var reversalCount = 0
    private var lastReversalTimestamp: Long = 0
    private var lastGestureTimestamp: Long = 0

    private val gestureCooldownMs = 1800L
    private val maxInterTwistDelayMs = 650L

    fun start(delay: Int = SensorManager.SENSOR_DELAY_GAME) {
        gyroscope?.let {
            sensorManager.registerListener(this, it, delay)
        }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
        resetState()
    }

    private fun resetState() {
        lastDirection = 0
        reversalCount = 0
        lastReversalTimestamp = 0
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event?.sensor?.type != Sensor.TYPE_GYROSCOPE) return

        val now = event.timestamp / 1_000_000
        if (now - lastGestureTimestamp < gestureCooldownMs) return

        val gx = abs(event.values[0])
        val gy = event.values[1]
        val gz = abs(event.values[2])

        if (now - lastReversalTimestamp > maxInterTwistDelayMs) resetState()

        if (abs(gy) < sensitivity.thresholdRadSec || abs(gy) < 1.5f * maxOf(gx, gz)) return

        val direction = if (gy > 0) 1 else -1
        if (direction == lastDirection) return

        lastDirection = direction
        lastReversalTimestamp = now
        if (++reversalCount >= 4) { // ida, vuelta, ida, vuelta
            lastGestureTimestamp = now
            resetState()
            onGestureDetected()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
