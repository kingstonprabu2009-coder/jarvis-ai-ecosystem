package com.kingston.jarvis.control

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Transient, non-interactive cursor feedback owned by the enabled AccessibilityService.
 * Uses TYPE_ACCESSIBILITY_OVERLAY, so no SYSTEM_ALERT_WINDOW permission is requested.
 */
internal class JarvisCursorOverlay(private val context: Context) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var view: CursorView? = null
    private val hideTask = Runnable { hide() }

    fun show(x: Int, y: Int, label: String) {
        val action = {
            val target = view ?: run {
                val candidate = CursorView(context)
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    title = "JARVIS action cursor"
                }
                if (runCatching { windowManager.addView(candidate, params) }.isSuccess) {
                    view = candidate
                    candidate
                } else null
            }
            target?.update(x, y, label)
            handler.removeCallbacks(hideTask)
            if (target != null) handler.postDelayed(hideTask, 850L)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) action() else handler.post(action)
    }

    fun hide() {
        handler.removeCallbacks(hideTask)
        val action = {
            view?.let { current -> runCatching { windowManager.removeView(current) } }
            view = null
        }
        if (Looper.myLooper() == Looper.getMainLooper()) action() else handler.post(action)
    }

    private class CursorView(context: Context) : View(context) {
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private var centerX = -1f
        private var centerY = -1f
        private var caption = ""

        fun update(x: Int, y: Int, label: String) {
            centerX = x.toFloat()
            centerY = y.toFloat()
            caption = label.take(36)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (centerX < 0f || centerY < 0f) return
            ring.color = 0xFF42E8FF.toInt()
            dot.color = 0xFFFFFFFF.toInt()
            text.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(centerX, centerY, 28f, ring)
            canvas.drawCircle(centerX, centerY, 6f, dot)
            canvas.drawLine(centerX - 40f, centerY, centerX - 15f, centerY, ring)
            canvas.drawLine(centerX + 15f, centerY, centerX + 40f, centerY, ring)
            canvas.drawLine(centerX, centerY - 40f, centerX, centerY - 15f, ring)
            canvas.drawLine(centerX, centerY + 15f, centerX, centerY + 40f, ring)
            if (caption.isNotBlank()) {
                val x = (centerX + 36f).coerceAtMost(width - text.measureText(caption) - 12f).coerceAtLeast(12f)
                val y = (centerY + 58f).coerceAtMost(height - 16f).coerceAtLeast(40f)
                canvas.drawText(caption, x, y, text)
            }
        }
    }
}
