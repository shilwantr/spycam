package com.example.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.MainActivity

class RecordingService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var currentMode: String = MODE_CAMERA

    companion object {
        const val CHANNEL_ID = "unmasked_active_recording_channel"
        const val NOTIFICATION_ID = 4091

        const val ACTION_START_RECORDING = "com.example.unmasked.START_RECORDING"
        const val ACTION_START_VOICE = "com.example.unmasked.START_VOICE"
        const val ACTION_START_SCREEN = "com.example.unmasked.START_SCREEN"
        const val ACTION_STOP_RECORDING = "com.example.unmasked.STOP_RECORDING"
        const val ACTION_UPDATE_TIMER = "com.example.unmasked.UPDATE_TIMER"

        const val EXTRA_DURATION_TEXT = "extra_duration_text"
        const val EXTRA_PROJECTION_RESULT_CODE = "extra_projection_result_code"
        const val EXTRA_PROJECTION_DATA = "extra_projection_data"
        const val EXTRA_RECORD_AUDIO = "extra_record_audio"

        const val MODE_CAMERA = "MODE_CAMERA"
        const val MODE_VOICE = "MODE_VOICE"
        const val MODE_SCREEN = "MODE_SCREEN"

        fun startService(context: Context) {
            startWithAction(context, ACTION_START_RECORDING)
        }

        fun startVoiceService(context: Context) {
            startWithAction(context, ACTION_START_VOICE)
        }

        fun startScreenService(
            context: Context,
            resultCode: Int,
            projectionData: Intent,
            recordAudio: Boolean
        ) {
            val intent = Intent(context, RecordingService::class.java).apply {
                action = ACTION_START_SCREEN
                putExtra(EXTRA_PROJECTION_RESULT_CODE, resultCode)
                putExtra(EXTRA_PROJECTION_DATA, projectionData)
                putExtra(EXTRA_RECORD_AUDIO, recordAudio)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        private fun startWithAction(context: Context, action: String) {
            val intent = Intent(context, RecordingService::class.java).apply {
                this.action = action
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun updateTimer(context: Context, durationText: String) {
            val intent = Intent(context, RecordingService::class.java).apply {
                action = ACTION_UPDATE_TIMER
                putExtra(EXTRA_DURATION_TEXT, durationText)
            }
            context.startService(intent)
        }

        fun stopService(context: Context) {
            val intent = Intent(context, RecordingService::class.java).apply {
                action = ACTION_STOP_RECORDING
            }
            context.startService(intent)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_RECORDING -> {
                currentMode = MODE_CAMERA
                acquireWakeLock()
                startForegroundWithNotification("00:00", getCameraForegroundType())
            }
            ACTION_START_VOICE -> {
                currentMode = MODE_VOICE
                acquireWakeLock()
                startForegroundWithNotification("00:00", getVoiceForegroundType())
            }
            ACTION_START_SCREEN -> {
                currentMode = MODE_SCREEN
                acquireWakeLock()
                val recordAudio = intent.getBooleanExtra(EXTRA_RECORD_AUDIO, true)
                startForegroundWithNotification("00:00", getScreenForegroundType(recordAudio))

                val resultCode = intent.getIntExtra(EXTRA_PROJECTION_RESULT_CODE, 0)
                val projectionData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_PROJECTION_DATA)
                }
                ScreenRecorderManager.onForegroundServiceReady(this, resultCode, projectionData)
            }
            ACTION_UPDATE_TIMER -> {
                val timerText = intent.getStringExtra(EXTRA_DURATION_TEXT) ?: "00:00"
                val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                notificationManager?.notify(NOTIFICATION_ID, buildRecordingNotification(timerText))
            }
            ACTION_STOP_RECORDING -> {
                if (RecordingManager.isRecording) {
                    RecordingManager.stopRecording()
                }
                if (VoiceRecorderManager.isRecording) {
                    VoiceRecorderManager.stopRecording(this)
                }
                if (ScreenRecorderManager.isRecording) {
                    ScreenRecorderManager.stopRecording(this)
                }
                releaseWakeLock()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun startForegroundWithNotification(durationText: String, foregroundType: Int) {
        val notification = buildRecordingNotification(durationText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, foregroundType)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun getCameraForegroundType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
        } else 0
    }

    private fun getVoiceForegroundType(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MANIFEST
        } else 0
    }

    private fun getScreenForegroundType(recordAudio: Boolean = true): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return 0
        var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (recordAudio && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        }
        return type
    }

    private fun acquireWakeLock() {
        if (wakeLock == null) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = powerManager?.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "BVR:BackgroundRecordingWakeLock"
            )?.apply {
                setReferenceCounted(false)
                acquire(6 * 60 * 60 * 1000L) // up to 6 hours safety
            }
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let {
            if (it.isHeld) {
                it.release()
            }
        }
        wakeLock = null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Background recording persists in foreground service
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Secure Recording Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows active recording status"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.createNotificationChannel(channel)
        }
    }

    private fun buildRecordingNotification(durationText: String): Notification {
        val prefs = getSharedPreferences("unmasked_prefs", Context.MODE_PRIVATE)
        val isDiscreet = prefs.getBoolean("key_discreet_notification", false)

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        val stopIntent = Intent(this, RecordingService::class.java).apply {
            action = ACTION_STOP_RECORDING
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        val title = if (isDiscreet) {
            "System Performance Monitor"
        } else {
            when (currentMode) {
                MODE_VOICE -> "Background video recorder • Audio Recorder Active"
                MODE_SCREEN -> "Background video recorder • Screen Recorder Active"
                else -> "Background video recorder • Video Recorder Active"
            }
        }

        val content = if (isDiscreet) {
            "Optimization running in background"
        } else {
            "Duration: $durationText • Tap to open app"
        }

        val iconRes = when (currentMode) {
            MODE_VOICE -> android.R.drawable.ic_btn_speak_now
            MODE_SCREEN -> android.R.drawable.ic_menu_slideshow
            else -> android.R.drawable.ic_menu_camera
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(iconRes)
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(openAppPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop", stopPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    override fun onDestroy() {
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
