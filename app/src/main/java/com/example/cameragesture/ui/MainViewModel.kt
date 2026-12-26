package com.example.cameragesture.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import com.example.cameragesture.data.PreferencesRepository
import com.example.cameragesture.sensor.WristTwistDetector
import com.example.cameragesture.service.GestureForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MainUiState(
    val isServiceEnabled: Boolean = true,
    val sensitivity: WristTwistDetector.Sensitivity = WristTwistDetector.Sensitivity.MEDIUM,
    val isVibrationEnabled: Boolean = true,
    val isOverlayPermissionGranted: Boolean = false,
    val isBatteryOptimizationIgnored: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = PreferencesRepository(application)

    private val _uiState = MutableStateFlow(
        MainUiState(
            isServiceEnabled = prefs.isServiceEnabled(),
            sensitivity = WristTwistDetector.Sensitivity.valueOf(prefs.getSensitivity()),
            isVibrationEnabled = prefs.isVibrationEnabled()
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        checkPermissions()
    }

    fun checkPermissions() {
        val context = getApplication<Application>()
        val hasOverlay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val isIgnoringBattery = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        } else {
            true
        }

        _uiState.update {
            it.copy(
                isOverlayPermissionGranted = hasOverlay,
                isBatteryOptimizationIgnored = isIgnoringBattery
            )
        }
    }

    fun toggleService(enabled: Boolean) {
        val context = getApplication<Application>()
        prefs.setServiceEnabled(enabled)
        _uiState.update { it.copy(isServiceEnabled = enabled) }

        if (enabled) {
            GestureForegroundService.startService(context)
        } else {
            GestureForegroundService.stopService(context)
        }
    }

    fun setSensitivity(sensitivity: WristTwistDetector.Sensitivity) {
        val context = getApplication<Application>()
        prefs.setSensitivity(sensitivity.name)
        _uiState.update { it.copy(sensitivity = sensitivity) }

        if (uiState.value.isServiceEnabled) {
            GestureForegroundService.updateSensitivity(context)
        }
    }

    fun toggleVibration(enabled: Boolean) {
        prefs.setVibrationEnabled(enabled)
        _uiState.update { it.copy(isVibrationEnabled = enabled) }
    }

    fun openOverlaySettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }

    fun openBatteryOptimizationSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}")
            ).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            try {
                context.startActivity(intent)
            } catch (e: Exception) {
                val fallbackIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(fallbackIntent)
            }
        }
    }

    fun openXiaomiAutostartSettings(context: Context) {
        try {
            val intent = Intent().apply {
                component = android.content.ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        }
    }
}
