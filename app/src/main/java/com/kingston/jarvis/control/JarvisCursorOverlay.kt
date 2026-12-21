package com.kingston.jarvis.control

import android.animation.ValueAnimator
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
import android.view.animation.LinearInterpolator

/** Visible, non-interactive action feedback owned by the enabled AccessibilityService. */
internal class JarvisCursorOverlay(private val context: Context) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var view: CursorView? = null
    private var animator: ValueAnimator? = null
    private var liveActive = false
    private val hideTask = Runnable { hide() }

    fun setLiveActive(active: Boolean, x: Int, y: Int, label: String = "JARVIS LIVE") {
        runOnMain {
            if (!active) {
                hide()
            } else {
                liveActive = true
                val target = ensureView()
                if (target != null) {
                    if (!target.hasPosition()) target.update(x, y, label) else target.setCaption(label)
                }
                handler.removeCallbacks(hideTask)
            }
        }
    }

    fun show(x: Int, y: Int, label: String) {
        runOnMain {
            val target = ensureView()
            if (target != null) animateTo(target, x, y, label, 180L)
            handler.removeCallbacks(hideTask)
            if (target != null && !liveActive) handler.postDelayed(hideTask, 850L)
        }
    }

    fun animateSwipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Long, label: String = "Swipe") {
        runOnMain {
            val target = ensureView()
            if (target != null) {
                animator?.cancel()
                target.update(x1, y1, label)
                animator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = durationMs.coerceIn(100L, 1200L)
                    interpolator = LinearInterpolator()
                    addUpdateListener { value ->
                        val fraction = value.animatedValue as Float
                        target.update(
                            (x1 + (x2 - x1) * fraction).toInt(),
                            (y1 + (y2 - y1) * fraction).toInt(),
                            label
                        )
                    }
                    start()
                }
            }
            handler.removeCallbacks(hideTask)
            if (target != null && !liveActive) handler.postDelayed(hideTask, durationMs.coerceIn(100L, 1200L) + 850L)
        }
    }

    fun hide() {
        runOnMain {
            handler.removeCallbacks(hideTask)
            liveActive = false
            animator?.cancel()
            animator = null
            view?.let { current -> runCatching { windowManager.removeView(current) } }
            view = null
        }
    }

    private fun ensureView(): CursorView? {
        view?.let { return it }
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
        return if (runCatching { windowManager.addView(candidate, params) }.isSuccess) {
            view = candidate
            candidate
        } else null
    }

    private fun animateTo(target: CursorView, x: Int, y: Int, label: String, durationMs: Long) {
        animator?.cancel()
        val start = target.position() ?: (x.toFloat() to y.toFloat())
        target.setCaption(label)
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener { value ->
                val fraction = value.animatedValue as Float
                target.update(
                    (start.first + (x - start.first) * fraction).toInt(),
                    (start.second + (y - start.second) * fraction).toInt(),
                    label
                )
            }
            start()
        }
    }

    private fun runOnMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else handler.post(action)
    }

    private class CursorView(context: Context) : View(context) {
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private var centerX = -1f
        private var centerY = -1f
        private var caption = ""

        fun hasPosition() = centerX >= 0f && centerY >= 0f
        fun position(): Pair<Float, Float>? = if (hasPosition()) centerX to centerY else null
        fun setCaption(label: String) { caption = label.take(36); invalidate() }
        fun update(x: Int, y: Int, label: String) {
            centerX = x.toFloat()
            centerY = y.toFloat()
            caption = label.take(36)
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (!hasPosition()) return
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
