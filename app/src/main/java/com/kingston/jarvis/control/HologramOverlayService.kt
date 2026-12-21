package com.kingston.jarvis.control

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat

/** User-started, compact, non-focus-stealing HUD. It never reads the underlying app's content. */
class HologramOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var overlayView: LinearLayout? = null
    private var overlayParams: WindowManager.LayoutParams? = null
    private var sensitiveScreen = false
    private var expanded = true
    private var enabled = false
    private var voiceAnswer: String? = null
    private var voiceAnswerCard: LinearLayout? = null
    private var voiceAnswerText: TextView? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SENSITIVE_SCREEN -> {
                sensitiveScreen = intent.getBooleanExtra(EXTRA_SENSITIVE, true)
                refreshVisibility()
                return START_NOT_STICKY
            }
        }
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        enabled = true
        try {
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: RuntimeException) {
            stopSelf()
            return START_NOT_STICKY
        }
        refreshVisibility()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        enabled = false
        voiceAnswer = null
        voiceAnswerCard = null
        voiceAnswerText = null
        removeOverlay()
        if (instance === this) instance = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun refreshVisibility() {
        val shouldShow = HologramOverlayVisibilityPolicy.shouldShow(
            enabled = enabled,
            overlayPermissionGranted = Settings.canDrawOverlays(this),
            sensitiveScreen = sensitiveScreen,
        )
        if (shouldShow) attachOverlay() else {
            if (sensitiveScreen || !Settings.canDrawOverlays(this)) clearVoiceAnswer()
            removeOverlay()
        }
    }

    private fun attachOverlay() {
        if (overlayView != null) return
        val wm = windowManager ?: return
        val root = buildOverlay()
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val density = resources.displayMetrics.density
        val savedX = prefs.getInt(KEY_X, -1)
        val savedY = prefs.getInt(KEY_Y, -1)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (savedX >= 0) savedX else (resources.displayMetrics.widthPixels - (286 * density).toInt()).coerceAtLeast(0)
            y = if (savedY >= 0) savedY else (96 * density).toInt()
            title = "JARVIS hologram dashboard"
        }
        try {
            wm.addView(root, params)
            overlayView = root
            overlayParams = params
        } catch (_: RuntimeException) {
            overlayView = null
            overlayParams = null
            stopSelf()
        }
    }

    private fun removeOverlay() {
        val current = overlayView ?: return
        try {
            windowManager?.removeView(current)
        } catch (_: RuntimeException) {
            // Permission revocation or an already-removed window is an expected teardown path.
        }
        overlayView = null
        overlayParams = null
        voiceAnswerCard = null
        voiceAnswerText = null
    }

    private fun clearVoiceAnswer() {
        voiceAnswer = null
        updateVoiceAnswerCard()
    }

    private fun updateVoiceAnswerCard() {
        val display = HologramVoiceAnswerPolicy.displayText(voiceAnswer.orEmpty(), enabled, sensitiveScreen)
        voiceAnswerText?.text = display.orEmpty()
        voiceAnswerText?.contentDescription = display?.let { "JARVIS voice answer: $it" }.orEmpty()
        voiceAnswerCard?.visibility = if (display.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    private fun buildOverlay(): LinearLayout {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(11), dp(14), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(5, 24, 39), Color.rgb(8, 45, 58)),
            ).apply {
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.argb(150, 53, 232, 255))
            }
            elevation = dp(12).toFloat()
            contentDescription = "JARVIS floating hologram dashboard"
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = false
        }
        val title = TextView(this).apply {
            text = "J.A.R.V.I.S  •  HUD"
            setTextColor(Color.rgb(53, 232, 255))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            contentDescription = "Drag to move, tap to collapse or expand"
        }
        val live = TextView(this).apply {
            text = "  ● READY"
            setTextColor(Color.rgb(132, 245, 226))
            textSize = 10f
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(30), 1f))
        header.addView(live, LinearLayout.LayoutParams(dp(78), dp(30)))
        root.addView(header)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(7), 0, 0)
        }
        body.addView(infoLine("VOICE", "Standby"))
        body.addView(infoLine("AGENT", "Ready for a user command"))
        body.addView(infoLine("CREATOR", "No active render"))
        val answerCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.argb(120, 4, 25, 42))
                setStroke(dp(1), Color.argb(140, 53, 232, 255))
            }
            contentDescription = "JARVIS voice answer card"
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        val answerHeading = TextView(this).apply {
            text = "VOICE ANSWER"
            setTextColor(Color.rgb(53, 232, 255))
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
        }
        val answerText = TextView(this).apply {
            setTextColor(Color.rgb(235, 247, 252))
            textSize = 12f
            maxLines = 7
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, 0)
        }
        answerCard.addView(answerHeading)
        answerCard.addView(answerText)
        body.addView(answerCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        })
        voiceAnswerCard = answerCard
        voiceAnswerText = answerText
        updateVoiceAnswerCard()
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(9), 0, 0)
        }
        val collapse = actionText("COLLAPSE") {
            expanded = !expanded
            body.visibility = if (expanded) View.VISIBLE else View.GONE
            (it.parent as? View)?.contentDescription = if (expanded) "Collapse dashboard" else "Expand dashboard"
        }
        val stop = actionText("STOP HUD") { stopSelf() }
        actions.addView(collapse, LinearLayout.LayoutParams(dp(104), dp(36)))
        actions.addView(stop, LinearLayout.LayoutParams(dp(92), dp(36)))
        body.addView(actions)
        root.addView(body)
        body.visibility = if (expanded) View.VISIBLE else View.GONE
        header.setOnTouchListener(object : View.OnTouchListener {
            private var downX = 0f
            private var downY = 0f
            private var startX = 0
            private var startY = 0
            private var moved = false
            override fun onTouch(view: View, event: MotionEvent): Boolean {
                val params = overlayParams ?: return true
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        startX = params.x
                        startY = params.y
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downX).toInt()
                        val dy = (event.rawY - downY).toInt()
                        if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > dp(5)) moved = true
                        if (moved) {
                            params.x = (startX + dx).coerceIn(0, (resources.displayMetrics.widthPixels - (overlayView?.width ?: 0)).coerceAtLeast(0))
                            params.y = (startY + dy).coerceIn(0, (resources.displayMetrics.heightPixels - (overlayView?.height ?: 0)).coerceAtLeast(0))
                            try { overlayView?.let { windowManager?.updateViewLayout(it, params) } } catch (_: RuntimeException) {}
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (moved) getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                            .putInt(KEY_X, params.x).putInt(KEY_Y, params.y).apply()
                        else {
                            expanded = !expanded
                            body.visibility = if (expanded) View.VISIBLE else View.GONE
                        }
                        return true
                    }
                }
                return true
            }
        })
        return root
    }

    private fun infoLine(label: String, value: String): TextView = TextView(this).apply {
        text = "$label   •   $value"
        setTextColor(Color.rgb(218, 241, 250))
        textSize = 11f
        setPadding(0, 5, 0, 5)
    }

    private fun actionText(label: String, action: (View) -> Unit): TextView = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        textSize = 10f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = resources.displayMetrics.density * 9
            setColor(Color.argb(110, 21, 104, 125))
            setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), Color.argb(180, 53, 232, 255))
        }
        setOnClickListener(action)
    }

    private fun buildNotification(): Notification {
        val channel = NotificationChannel(CHANNEL_ID, "JARVIS floating HUD", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Keeps the user-enabled floating hologram dashboard available"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, HologramOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("JARVIS HUD active")
            .setContentText("Tap STOP HUD to close the floating dashboard")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "STOP HUD", stopIntent)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "jarvis_hologram_hud"
        private const val NOTIFICATION_ID = 812
        private const val PREFS = "jarvis_hologram_hud_v1"
        private const val KEY_X = "x"
        private const val KEY_Y = "y"
        private const val ACTION_STOP = "com.kingston.jarvis.hud.STOP"
        private const val ACTION_SENSITIVE_SCREEN = "com.kingston.jarvis.hud.SENSITIVE_SCREEN"
        private const val EXTRA_SENSITIVE = "com.kingston.jarvis.hud.extra.SENSITIVE"
        @Volatile private var instance: HologramOverlayService? = null

        fun isRunning(): Boolean = instance != null

        /** Updates only the already-running HUD; a voice reply never starts an overlay service. */
        fun publishVoiceAnswer(answer: String) {
            instance?.let { service ->
                val display = HologramVoiceAnswerPolicy.displayText(answer, service.enabled, service.sensitiveScreen)
                service.voiceAnswer = display
                service.updateVoiceAnswerCard()
            }
        }

        fun clearPublishedVoiceAnswer() {
            instance?.clearVoiceAnswer()
        }

        /** Called only by the existing accessibility guard; never starts the overlay service. */
        fun setSensitiveScreen(sensitive: Boolean) {
            instance?.let { service ->
                service.sensitiveScreen = sensitive
                if (sensitive) service.clearVoiceAnswer()
                service.refreshVisibility()
            }
        }
    }
}
