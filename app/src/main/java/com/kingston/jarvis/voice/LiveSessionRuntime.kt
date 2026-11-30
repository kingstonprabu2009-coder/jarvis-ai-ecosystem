package com.kingston.jarvis.voice

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Process-wide session bridge used by the foreground notification and a recreated Activity. */
object LiveSessionRuntime {
    private val main = Handler(Looper.getMainLooper())
    private val _active = MutableStateFlow(false)
    val activeState: StateFlow<Boolean> = _active

    @Volatile private var stopAction: (() -> Unit)? = null
    @Volatile private var releaseAction: (() -> Unit)? = null
    @Volatile private var activityDisposed = false
    @Volatile var foregroundServiceActive: Boolean = false
        private set

    val isActive: Boolean get() = _active.value

    @Synchronized fun activate(stop: () -> Unit, releaseWhenDisposed: () -> Unit) {
        stopAction = stop
        releaseAction = releaseWhenDisposed
        activityDisposed = false
        foregroundServiceActive = false
        _active.value = true
    }

    @Synchronized fun setForegroundServiceActive(active: Boolean) {
        foregroundServiceActive = active
    }

    @Synchronized fun markActivityDisposed() {
        if (_active.value) activityDisposed = true
    }

    fun requestStop(): Boolean {
        val action = synchronized(this) { stopAction }
        if (action == null) { deactivate(); return false }
        main.post { action.invoke() }
        return true
    }

    fun deactivate() {
        val release = synchronized(this) {
            _active.value = false
            foregroundServiceActive = false
            stopAction = null
            val action = if (activityDisposed) releaseAction else null
            releaseAction = null
            activityDisposed = false
            action
        }
        // Native model shutdown can wait for an in-flight synthesis; never block the STOP UI.
        release?.let { action -> Thread({ runCatching { action.invoke() } }, "jarvis-live-release").start() }
    }
}
