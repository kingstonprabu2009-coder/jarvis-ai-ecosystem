package com.kingston.jarvis.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Durable WorkManager coordinator; the actual Media3 render executes in the isolated :render process. */
class VideoRenderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    @Volatile private var remote: Messenger? = null
    @Volatile private var serviceConnection: ServiceConnection? = null
    @Volatile private var activeDone: CountDownLatch? = null
    @Volatile private var activeResult: AtomicReference<Result?>? = null

    override fun doWork(): Result {
        val queuedAt = inputData.getLong("queued_at", 0L)
        VideoExportJournal(applicationContext).completedOutputPath(queuedAt)?.let { output ->
            return Result.success(Data.Builder().putString("output", output).build())
        }
        val done = CountDownLatch(1)
        val result = AtomicReference<Result?>(null)
        activeDone = done
        activeResult = result
        val callbackThread = HandlerThread("JARVIS-render-result").apply { start() }
        val callback = Messenger(Handler(callbackThread.looper) { message ->
            when (message.what) {
                IsolatedVideoRenderService.MSG_PROGRESS -> setProgressAsync(Data.Builder().putString("status", message.data.getString("status").orEmpty()).build())
                IsolatedVideoRenderService.MSG_SUCCESS -> {
                    result.set(Result.success(Data.Builder().putString("output", message.data.getString("output").orEmpty()).putString("uri", message.data.getString("uri").orEmpty()).build()))
                    done.countDown()
                }
                IsolatedVideoRenderService.MSG_FAILURE -> {
                    result.set(Result.failure(Data.Builder().putString("error", message.data.getString("error").orEmpty().take(180)).build()))
                    done.countDown()
                }
                IsolatedVideoRenderService.MSG_RETRY -> {
                    result.set(Result.retry())
                    done.countDown()
                }
            }
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (!RenderWorkerGate.mayStart(isStopped, result.get() != null)) {
                    result.compareAndSet(null, Result.failure())
                    done.countDown()
                    return
                }
                runCatching {
                    val target = Messenger(binder ?: throw IllegalStateException("Render service binder missing"))
                    remote = target
                    val message = Message.obtain(null, IsolatedVideoRenderService.MSG_START)
                    message.replyTo = callback
                    target.send(message)
                }.onFailure {
                    result.set(Result.retry())
                    done.countDown()
                }
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                if (result.get() == null) {
                    result.set(Result.retry())
                    done.countDown()
                }
                remote = null
            }
        }
        serviceConnection = connection
        val bound = runCatching {
            applicationContext.bindService(Intent(applicationContext, IsolatedVideoRenderService::class.java), connection, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
        if (!bound) {
            callbackThread.quitSafely()
            serviceConnection = null
            activeDone = null
            activeResult = null
            return Result.retry()
        }
        val finished = try { done.await(MAX_RENDER_WAIT_MINUTES, TimeUnit.MINUTES) } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!finished || isStopped) {
            cancelRemoteRender()
            unbind(connection)
            callbackThread.quitSafely()
            activeDone = null
            activeResult = null
            return if (isStopped) Result.failure() else Result.retry()
        }
        unbind(connection)
        callbackThread.quitSafely()
        activeDone = null
        activeResult = null
        return result.get() ?: Result.retry()
    }

    private fun cancelRemoteRender() {
        runCatching { remote?.send(Message.obtain(null, IsolatedVideoRenderService.MSG_CANCEL)) }
    }

    private fun unbind(connection: ServiceConnection) {
        runCatching { applicationContext.unbindService(connection) }
        if (serviceConnection === connection) serviceConnection = null
        remote = null
    }

    override fun onStopped() {
        cancelRemoteRender()
        activeResult?.compareAndSet(null, Result.failure())
        activeDone?.countDown()
        serviceConnection?.let(::unbind)
        super.onStopped()
    }

    companion object {
        const val UNIQUE_NAME = "jarvis_background_video_render"
        private const val MAX_RENDER_WAIT_MINUTES = 9L
        fun enqueue(context: Context, project: VideoEditProject): Boolean {
            val manager = WorkManager.getInstance(context.applicationContext)
            val active = manager.getWorkInfosForUniqueWork(UNIQUE_NAME).get().any { !it.state.isFinished }
            if (active) return false
            EditProjectStore(context).saveRenderSnapshot(project)
            val request = OneTimeWorkRequestBuilder<VideoRenderWorker>().setInputData(Data.Builder().putLong("queued_at", System.currentTimeMillis()).build()).build()
            manager.enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
            return true
        }
        fun cancel(context: Context) { WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_NAME) }
    }
}
