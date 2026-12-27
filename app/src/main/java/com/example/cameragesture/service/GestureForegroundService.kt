package com.example.cameragesture.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.example.cameragesture.R
import com.example.cameragesture.data.PreferencesRepository
import com.example.cameragesture.flashlight.FlashlightManager
import com.example.cameragesture.sensor.ChopGestureDetector
import com.example.cameragesture.sensor.WristTwistDetector
import com.example.cameragesture.ui.MainActivity

class GestureForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "gesture_service_channel"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "com.example.cameragesture.action.START"
        const val ACTION_STOP = "com.example.cameragesture.action.STOP"
        const val ACTION_UPDATE_CONFIG = "com.example.cameragesture.action.UPDATE_CONFIG"
        const val ACTION_TOGGLE_FLASHLIGHT = "com.example.cameragesture.action.TOGGLE_FLASHLIGHT"

        fun startService(context: Context) {
            val intent = Intent(context, GestureForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) {
            val intent = Intent(context, GestureForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun updateConfig(context: Context) {
            val intent = Intent(context, GestureForegroundService::class.java).apply {
                action = ACTION_UPDATE_CONFIG
            }
            context.startService(intent)
        }

        fun toggleFlashlightDirect(context: Context) {
            val intent = Intent(context, GestureForegroundService::class.java).apply {
                action = ACTION_TOGGLE_FLASHLIGHT
            }
            context.startService(intent)
        }
    }

    private lateinit var twistDetector: WristTwistDetector
    private lateinit var chopDetector: ChopGestureDetector
    private lateinit var flashlightManager: FlashlightManager
    private lateinit var prefs: PreferencesRepository

    private var wakeLock: PowerManager.WakeLock? = null
    private var isScreenOn = true

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOn = false
                    adjustSensorSamplingRate()
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOn = true
                    adjustSensorSamplingRate()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesRepository(this)
        flashlightManager = FlashlightManager(this)

        twistDetector = WristTwistDetector(this) {
            onTwistGestureTriggered()
        }

        chopDetector = ChopGestureDetector(this) {
            onChopGestureTriggered()
        }

        acquireWakeLock()
        registerScreenStateReceiver()
        createNotificationChannel()
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MotoGesture:PartialWakeLock"
            ).apply {
                setReferenceCounted(false)
            }
        }
        if (wakeLock?.isHeld == false) {
            wakeLock?.acquire(10 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
    }

    private fun registerScreenStateReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(screenStateReceiver, filter)
    }

    private fun unregisterScreenStateReceiver() {
        try {
            unregisterReceiver(screenStateReceiver)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopDetectors()
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_FLASHLIGHT -> {
                flashlightManager.toggleTorch()
                if (prefs.isVibrationEnabled()) triggerVibration()
                return START_STICKY
            }
            ACTION_UPDATE_CONFIG -> {
                applyConfig()
            }
            else -> {
                applyConfig()
                startInForeground()
            }
        }
        return START_STICKY
    }

    private fun applyConfig() {
        val twistSens = prefs.getSensitivity()
        twistDetector.sensitivity = WristTwistDetector.Sensitivity.valueOf(twistSens)

        val chopSens = prefs.getFlashlightSensitivity()
        chopDetector.sensitivity = ChopGestureDetector.Sensitivity.valueOf(chopSens)

        adjustSensorSamplingRate()
    }

    private fun adjustSensorSamplingRate() {
        stopDetectors()

        if (!prefs.isServiceEnabled()) return

        val delay = if (isScreenOn) SensorManager.SENSOR_DELAY_GAME else SensorManager.SENSOR_DELAY_UI

        if (prefs.isServiceEnabled()) {
            twistDetector.start(delay)
        }
        if (prefs.isFlashlightGestureEnabled()) {
            chopDetector.start(delay)
        }
    }

    private fun stopDetectors() {
        twistDetector.stop()
        chopDetector.stop()
    }

    private fun startInForeground() {
        val notification = createNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            startForeground(NOTIFICATION_ID, notification, serviceType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notificación de Moto-Gesture"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(getString(R.string.notification_text))
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun onTwistGestureTriggered() {
        if (prefs.isVibrationEnabled()) triggerVibration()
        launchCamera()
    }

    private fun onChopGestureTriggered() {
        if (prefs.isVibrationEnabled()) triggerVibration()
        flashlightManager.toggleTorch()
    }

    private fun triggerVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                val vibrator = vibratorManager.defaultVibrator
                vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(150)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun launchCamera() {
        val cameraIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        try {
            startActivity(cameraIntent)
        } catch (e: Exception) {
            try {
                val fallbackIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                startActivity(fallbackIntent)
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopDetectors()
        unregisterScreenStateReceiver()
        releaseWakeLock()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
