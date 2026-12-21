package com.kingston.jarvis.control

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kingston.jarvis.MainActivity
import java.util.concurrent.atomic.AtomicBoolean

/** User-consented local-only screen observation. Frames are never uploaded or persisted here. */
class ScreenCaptureService : Service() {
    companion object {
        const val ACTION_START = "com.kingston.jarvis.action.SCREEN_CAPTURE_START"
        const val ACTION_STOP = "com.kingston.jarvis.action.SCREEN_CAPTURE_STOP"
        private const val CHANNEL_ID = "jarvis_screen_capture"
        private const val NOTIFICATION_ID = 4112

        @Volatile var isActive: Boolean = false
            private set
        @Volatile var latestFrame: Bitmap? = null
            private set
        @Volatile var frameListener: ((Bitmap) -> Unit)? = null
        @Volatile var statusListener: ((String) -> Unit)? = null

        fun start(context: Context, resultCode: Int, resultData: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_START
                putExtra("result_code", resultCode)
                putExtra("result_data", resultData)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ScreenCaptureService::class.java).setAction(ACTION_STOP))
        }

        private fun reportStatus(value: String) { statusListener?.invoke(value) }
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var lastFrameAtMs = 0L
    private val stopping = AtomicBoolean(false)

    override fun onCreate() {
        super.onCreate()
        val channel = NotificationChannel(CHANNEL_ID, "JARVIS screen sharing", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Visible notification and STOP control while JARVIS observes the screen."
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture("Screen sharing stopped.")
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) return START_NOT_STICKY
        if (isActive) {
            reportStatus("Screen sharing is already active.")
            return START_NOT_STICKY
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent.getIntExtra("result_code", 0)
        val resultData = intent.getParcelableExtra<Intent>("result_data")
        if (resultCode != android.app.Activity.RESULT_OK || resultData == null) {
            stopCapture("Screen sharing consent data was missing.")
            return START_NOT_STICKY
        }

        runCatching {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            beginCapture()
        }.onFailure { error ->
            stopCapture("Screen capture could not start: ${error.message ?: "Android rejected the session"}.")
        }
        return START_NOT_STICKY
    }

    private fun beginCapture() {
        val activeProjection = projection ?: error("MediaProjection unavailable")
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val density = metrics.densityDpi.coerceAtLeast(1)

        captureThread = HandlerThread("JarvisScreenCapture").apply { start() }
        captureHandler = Handler(captureThread!!.looper)
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader!!.setOnImageAvailableListener({ reader ->
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastFrameAtMs < 900L) {
                reader.acquireLatestImage()?.close()
                return@setOnImageAvailableListener
            }
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val frame = image.toBitmapFrame() ?: return@setOnImageAvailableListener
                lastFrameAtMs = now
                val scaled = if (frame.width > 720) {
                    val newHeight = (frame.height * (720f / frame.width)).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(frame, 720, newHeight, true).also { if (it !== frame) frame.recycle() }
                } else frame
                latestFrame = scaled
                frameListener?.invoke(scaled)
                reportStatus("LIVE · local screen preview active · ${scaled.width}×${scaled.height}")
            } catch (error: Exception) {
                reportStatus("Screen frame read failed: ${error.message ?: "unknown error"}")
            } finally {
                image.close()
            }
        }, captureHandler)

        activeProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopCapture("Android ended the screen-sharing session.") }
        }, Handler(mainLooper))

        virtualDisplay = activeProjection.createVirtualDisplay(
            "JARVIS-screen-observer", width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, captureHandler
        )
        isActive = true
        reportStatus("Screen sharing active · local preview only · tap STOP to end.")
    }

    private fun Image.toBitmapFrame(): Bitmap? {
        val plane = planes.firstOrNull() ?: return null
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride <= 0 || rowStride <= 0) return null
        val rowPadding = rowStride - pixelStride * width
        val paddedWidth = width + (rowPadding / pixelStride).coerceAtLeast(0)
        val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
        val buffer = plane.buffer
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        val cropped = Bitmap.createBitmap(padded, 0, 0, width, height)
        if (cropped !== padded) padded.recycle()
        return cropped
    }

    private fun buildNotification(): android.app.Notification {
        val stopIntent = Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP)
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
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("JARVIS screen sharing is active")
            .setContentText("Screen frames stay on this device · tap STOP to end")
            .setContentIntent(openPending)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .addAction(0, "STOP", stopPending)
            .build()
    }

    private fun stopCapture(reason: String) {
        if (!stopping.compareAndSet(false, true)) return
        isActive = false
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.stop() }
        projection = null
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
        latestFrame = null
        reportStatus(reason)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (!stopping.get()) stopCapture("Screen sharing ended.")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
