package com.example.cameragesture.data

import android.content.Context
import android.content.SharedPreferences

class PreferencesRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("cameragesture_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SERVICE_ENABLED = "service_enabled"
        private const val KEY_SENSITIVITY = "sensitivity"
        private const val KEY_FLASHLIGHT_GESTURE_ENABLED = "flashlight_gesture_enabled"
        private const val KEY_FLASHLIGHT_SENSITIVITY = "flashlight_sensitivity"
        private const val KEY_SCREEN_OFF_DETECTION = "screen_off_detection"
        private const val KEY_VIBRATION_ENABLED = "vibration_enabled"
    }

    fun isServiceEnabled(): Boolean = prefs.getBoolean(KEY_SERVICE_ENABLED, true)

    fun setServiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SERVICE_ENABLED, enabled).apply()
    }

    fun getSensitivity(): String = prefs.getString(KEY_SENSITIVITY, "MEDIUM") ?: "MEDIUM"

    fun setSensitivity(sensitivity: String) {
        prefs.edit().putString(KEY_SENSITIVITY, sensitivity).apply()
    }

    fun isFlashlightGestureEnabled(): Boolean = prefs.getBoolean(KEY_FLASHLIGHT_GESTURE_ENABLED, true)

    fun setFlashlightGestureEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FLASHLIGHT_GESTURE_ENABLED, enabled).apply()
    }

    fun getFlashlightSensitivity(): String = prefs.getString(KEY_FLASHLIGHT_SENSITIVITY, "MEDIUM") ?: "MEDIUM"

    fun setFlashlightSensitivity(sensitivity: String) {
        prefs.edit().putString(KEY_FLASHLIGHT_SENSITIVITY, sensitivity).apply()
    }

    fun isScreenOffDetectionEnabled(): Boolean = prefs.getBoolean(KEY_SCREEN_OFF_DETECTION, true)

    fun setScreenOffDetectionEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SCREEN_OFF_DETECTION, enabled).apply()
    }

    fun isVibrationEnabled(): Boolean = prefs.getBoolean(KEY_VIBRATION_ENABLED, true)

    fun setVibrationEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_VIBRATION_ENABLED, enabled).apply()
    }
}
