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

    private var lastDirection = 0 // 1 = positive rotation, -1 = negative rotation
    private var reversalCount = 0
    private var lastReversalTimestamp: Long = 0
    private var lastGestureTimestamp: Long = 0

    private val gestureCooldownMs = 2000L
    private val maxInterTwistDelayMs = 650L

    fun start() {
        gyroscope?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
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

        val now = System.currentTimeMillis()

        if (now - lastGestureTimestamp < gestureCooldownMs) return

        val gy = event.values[1]
        val gz = event.values[2]
        val dominantRotation = if (abs(gy) > abs(gz)) gy else gz
        val threshold = sensitivity.thresholdRadSec

        if (abs(dominantRotation) > threshold) {
            val currentDirection = if (dominantRotation > 0) 1 else -1

            if (lastDirection != 0 && currentDirection != lastDirection) {
                val timeSinceLastReversal = now - lastReversalTimestamp

                if (timeSinceLastReversal in 50..maxInterTwistDelayMs) {
                    reversalCount++
                    lastReversalTimestamp = now

                    if (reversalCount >= 2) {
                        lastGestureTimestamp = now
                        resetState()
                        onGestureDetected()
                        return
                    }
                } else {
                    reversalCount = 1
                    lastReversalTimestamp = now
                }
            } else if (lastDirection == 0) {
                lastDirection = currentDirection
                reversalCount = 1
                lastReversalTimestamp = now
            }
            lastDirection = currentDirection
        } else {
            if (lastReversalTimestamp > 0 && (now - lastReversalTimestamp > maxInterTwistDelayMs)) {
                resetState()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
