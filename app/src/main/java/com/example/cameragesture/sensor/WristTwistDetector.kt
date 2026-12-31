package com.example.cameragesture.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

class WristTwistDetector(
    context: Context,
    private val onGestureDetected: () -> Unit
) : SensorEventListener {

    enum class Sensitivity(val thresholdRadSec: Float) {
        LOW(4.2f),
        MEDIUM(3.0f),
        HIGH(2.0f)
    }

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    var sensitivity: Sensitivity = Sensitivity.MEDIUM

    private var lastDirection = 0
    private var reversalCount = 0
    private var lastReversalTimestamp: Long = 0
    private var lastGestureTimestamp: Long = 0
    private var currentAccelForce = 0.0f

    private val gestureCooldownMs = 1500L
    private val maxInterTwistDelayMs = 750L

    fun start(delay: Int = SensorManager.SENSOR_DELAY_FASTEST) {
        gyroscope?.let {
            sensorManager.registerListener(this, it, delay)
        }
        accelerometer?.let {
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
        currentAccelForce = 0.0f
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return

        if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
            val ax = event.values[0]
            val ay = event.values[1]
            val az = event.values[2]
            currentAccelForce = sqrt(ax * ax + ay * ay + az * az) - SensorManager.GRAVITY_EARTH
            return
        }

        if (event.sensor.type != Sensor.TYPE_GYROSCOPE) return

        val now = event.timestamp / 1_000_000
        if (now - lastGestureTimestamp < gestureCooldownMs) return

        val gx = abs(event.values[0])
        val gy = event.values[1]
        val gz = abs(event.values[2])

        if (now - lastReversalTimestamp > maxInterTwistDelayMs) resetState()

        val absGy = abs(gy)
        if (absGy < sensitivity.thresholdRadSec || absGy < 1.2f * maxOf(gx, gz)) return

        val direction = if (gy > 0) 1 else -1
        if (direction == lastDirection) return

        val timeSinceLastReversal = now - lastReversalTimestamp

        if (lastReversalTimestamp == 0L || timeSinceLastReversal in 20..maxInterTwistDelayMs) {
            lastDirection = direction
            lastReversalTimestamp = now
            reversalCount++

            val requiredReversals = if (absGy > 4.5f) 3 else 4

            if (reversalCount >= requiredReversals) {
                lastGestureTimestamp = now
                resetState()
                onGestureDetected()
            }
        } else {
            lastDirection = direction
            lastReversalTimestamp = now
            reversalCount = 1
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
