package com.kingston.jarvis.media

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger

/** Media3 rendering runs in the dedicated :render process, away from the interactive app process. */
class IsolatedVideoRenderService : Service() {
    private var activeReply: Messenger? = null
    private var active = false
    private val incoming = Messenger(Handler(Looper.getMainLooper()) { message ->
        when (message.what) {
            MSG_START -> startRender(message.replyTo)
            MSG_CANCEL -> {
                if (active) VideoEditor.cancelCurrentExport()
                true
            }
            else -> false
        }
    })

    override fun onBind(intent: Intent?): IBinder = incoming.binder

    private fun startRender(reply: Messenger?): Boolean {
        if (reply == null) return true
        if (active || VideoEditor.isExportRunning()) {
            send(reply, MSG_RETRY, "error" to "Another export is already running in the render process.")
            return true
        }
        val project = EditProjectStore(applicationContext).loadForRender()
        if (project == null) {
            send(reply, MSG_FAILURE, "error" to "No saved edit project.")
            return true
        }
        active = true
        activeReply = reply
        runCatching {
            VideoEditor(applicationContext).exportProject(
                project,
                { status -> activeReply?.let { send(it, MSG_PROGRESS, "status" to status.take(180)) } }
            ) { export ->
                active = false
                val destination = activeReply
                activeReply = null
                if (destination != null) {
                    if (export.isSuccess) {
                        val result = export.getOrNull()
                        send(destination, MSG_SUCCESS, "output" to result?.file?.absolutePath.orEmpty(), "uri" to result?.mediaStoreUri?.toString().orEmpty())
                    } else {
                        val error = export.exceptionOrNull()?.message.orEmpty().take(180)
                        if (error.contains("Another JARVIS export", true) || error.contains("already running", true)) send(destination, MSG_RETRY, "error" to error)
                        else send(destination, MSG_FAILURE, "error" to error)
                    }
                }
            }
        }.onFailure { error ->
            active = false
            val destination = activeReply
            activeReply = null
            if (destination != null) send(destination, MSG_FAILURE, "error" to error.message.orEmpty().take(180))
        }
        return true
    }

    private fun send(target: Messenger, what: Int, vararg values: Pair<String, String>) {
        runCatching {
            val bundle = Bundle().apply { values.forEach { (key, value) -> putString(key, value) } }
            target.send(Message.obtain(null, what).apply { data = bundle })
        }
    }

    override fun onDestroy() {
        if (active && VideoEditor.isExportRunning()) VideoEditor.cancelCurrentExport()
        active = false
        activeReply = null
        super.onDestroy()
    }

    companion object {
        const val MSG_START = 1
        const val MSG_CANCEL = 2
        const val MSG_PROGRESS = 3
        const val MSG_SUCCESS = 4
        const val MSG_FAILURE = 5
        const val MSG_RETRY = 6
    }
}
