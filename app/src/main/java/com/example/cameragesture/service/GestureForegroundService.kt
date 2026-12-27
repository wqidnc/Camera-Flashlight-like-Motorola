package com.example.cameragesture.service

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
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
        const val CAMERA_LAUNCH_CHANNEL_ID = "camera_launch_channel"
        const val NOTIFICATION_ID = 1001
        const val NOTIFICATION_ID_CAMERA = 1002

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
    private var lastCrossGestureTimestamp = 0L

    private lateinit var sensorManager: SensorManager
    private var proximitySensor: Sensor? = null
    private var isNearProximity = false

    private val proximityListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event?.sensor?.type == Sensor.TYPE_PROXIMITY) {
                val distance = event.values[0]
                val maxRange = event.sensor.maximumRange
                isNearProximity = distance < maxRange && distance < 5.0f
            }
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    override fun onCreate() {
        super.onCreate()
        prefs = PreferencesRepository(this)
        flashlightManager = FlashlightManager(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        proximitySensor = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

        twistDetector = WristTwistDetector(this) {
            onTwistGestureTriggered()
        }

        chopDetector = ChopGestureDetector(this) {
            onChopGestureTriggered()
        }

        acquireWakeLock()
        registerProximitySensor()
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
            wakeLock?.acquire()
        }
    }

    private fun releaseWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
    }

    private fun registerProximitySensor() {
        proximitySensor?.let {
            sensorManager.registerListener(proximityListener, it, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    private fun unregisterProximitySensor() {
        sensorManager.unregisterListener(proximityListener)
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
                if (prefs.isVibrationEnabled()) triggerFlashlightVibration()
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

        restartDetectors()
    }

    private fun restartDetectors() {
        stopDetectors()

        if (!prefs.isServiceEnabled()) return

        if (prefs.isServiceEnabled()) {
            twistDetector.start(SensorManager.SENSOR_DELAY_GAME)
        }
        if (prefs.isFlashlightGestureEnabled()) {
            chopDetector.start(SensorManager.SENSOR_DELAY_GAME)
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
            val manager = getSystemService(NotificationManager::class.java)

            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Notificación persistente de Moto-Gesture"
                setShowBadge(false)
            }
            manager.createNotificationChannel(serviceChannel)

            val cameraLaunchChannel = NotificationChannel(
                CAMERA_LAUNCH_CHANNEL_ID,
                "Apertura de Cámara",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Canal prioritario para abrir la cámara desde segundo plano"
                setShowBadge(true)
            }
            manager.createNotificationChannel(cameraLaunchChannel)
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
        val now = System.currentTimeMillis()
        if (isNearProximity) return
        if (now - lastCrossGestureTimestamp < 2500L) return
        lastCrossGestureTimestamp = now

        if (prefs.isVibrationEnabled()) triggerCameraVibration()
        launchCamera()
    }

    private fun onChopGestureTriggered() {
        val now = System.currentTimeMillis()
        if (isNearProximity) return
        if (now - lastCrossGestureTimestamp < 2500L) return
        lastCrossGestureTimestamp = now

        if (prefs.isVibrationEnabled()) triggerFlashlightVibration()
        flashlightManager.toggleTorch()
    }

    private fun triggerCameraVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibrator = (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 80, 60, 80), -1))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 80, 60, 80), -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(longArrayOf(0, 80, 60, 80), -1)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun triggerFlashlightVibration() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibrator = (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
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
        val keyguardManager = getSystemService(KeyguardManager::class.java)
        val isLocked = keyguardManager?.isKeyguardLocked == true

        val action = if (isLocked) {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE
        } else {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        }

        val cameraIntent = Intent(action).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            (System.currentTimeMillis() % 10000).toInt(),
            cameraIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val cameraNotification = NotificationCompat.Builder(this, CAMERA_LAUNCH_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("Moto-Gesture")
                .setContentText("Abriendo cámara...")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setFullScreenIntent(pendingIntent, true)
                .setAutoCancel(true)
                .build()

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.notify(NOTIFICATION_ID_CAMERA, cameraNotification)
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = android.app.ActivityOptions.makeBasic().apply {
                    setPendingIntentBackgroundActivityStartMode(android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                }
                pendingIntent.send(options.toBundle())
            } else {
                pendingIntent.send()
            }
        } catch (e: Exception) {
            try {
                startActivity(cameraIntent)
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        stopDetectors()
        unregisterProximitySensor()
        releaseWakeLock()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
