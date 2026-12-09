package com.kingston.jarvis.voice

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
import androidx.core.content.ContextCompat
import com.kingston.jarvis.MainActivity

/** Visible microphone-session notification. The only persistent action is STOP. */
class LiveVoiceForegroundService : Service() {
    private var liveWakeLock: PowerManager.WakeLock? = null
    companion object {
        @Volatile internal var wakeLockHeldForTests: Boolean = false
            private set
        const val ACTION_START = "com.kingston.jarvis.action.LIVE_START"
        const val ACTION_STOP = "com.kingston.jarvis.action.LIVE_STOP"
        const val NOTIFICATION_ID = 4107
        private const val CHANNEL_ID = "jarvis_live_session"

        fun start(context: Context) {
            val intent = Intent(context, LiveVoiceForegroundService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ContextCompat.startForegroundService(context, intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LiveVoiceForegroundService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            if (!LiveSessionRuntime.requestStop()) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf(startId)
            }
            return START_NOT_STICKY
        }
        if (!LiveSessionRuntime.isActive) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        if (liveWakeLock?.isHeld != true) {
            liveWakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JARVIS:LiveVoiceSession")
                .apply { setReferenceCounted(false); acquire() }
        }
        wakeLockHeldForTests = liveWakeLock?.isHeld == true
        LiveSessionRuntime.setForegroundServiceActive(true)
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(CHANNEL_ID, "JARVIS Live session", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Visible status and STOP control while JARVIS Live uses the microphone."
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): android.app.Notification {
        val stopIntent = Intent(this, LiveVoiceForegroundService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(
            this, NOTIFICATION_ID, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            this, NOTIFICATION_ID + 1, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS Live is active")
            .setContentText("Microphone session running · tap STOP to end immediately")
            .setContentIntent(openPending)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setAutoCancel(false)
            .addAction(0, "STOP", stopPending)
            .build()
    }

    override fun onDestroy() {
        if (LiveSessionRuntime.isActive) LiveSessionRuntime.requestStop()
        liveWakeLock?.let { lock -> if (lock.isHeld) lock.release() }
        liveWakeLock = null
        wakeLockHeldForTests = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        LiveSessionRuntime.setForegroundServiceActive(false)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
