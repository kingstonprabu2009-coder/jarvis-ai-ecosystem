package com.kingston.jarvis.search

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.kingston.jarvis.MainActivity
import com.kingston.jarvis.R
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class DailyNewsWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val store = DailyNewsStore(applicationContext)
        if (!store.enabled() || store.privateMode()) return Result.success()
        val power = applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (power.isInteractive || com.kingston.jarvis.safety.BackgroundResourceGuard.pauseAndQueueSpeech(applicationContext)) {
            return if (runAttemptCount < 3) Result.retry() else finishAndSchedule(store, "Phone active; news collection deferred.")
        }
        return try {
            val previousIds = store.latestItems().mapTo(mutableSetOf()) { it.id }
            val items = DailyNewsRepository().collect(store.topics()) {
                !isStopped && store.enabled() && !store.privateMode() && !power.isInteractive &&
                    !com.kingston.jarvis.safety.BackgroundResourceGuard.pauseAndQueueSpeech(applicationContext)
            }
            if (isStopped || !store.enabled() || store.privateMode()) return Result.success()
            val added = store.save(items)
            val latest = store.latestItems()
            store.setStatus(if (items.isEmpty()) "No matching Tamil RSS items found; source/network may be unavailable." else "Collected $added new item(s); ${latest.size} saved within 14-day retention.")
            if (added > 0) DailyNewsNotifier.show(applicationContext, latest.filter { it.id !in previousIds })
            DailyNewsScheduler.scheduleNext(applicationContext)
            Result.success()
        } catch (_: Exception) {
            if (runAttemptCount < 2) Result.retry()
            else finishAndSchedule(store, "News fetch failed; will try again at the next scheduled time.")
        }
    }

    private fun finishAndSchedule(store: DailyNewsStore, message: String): Result {
        store.setStatus(message)
        if (store.enabled() && !store.privateMode()) DailyNewsScheduler.scheduleNext(applicationContext)
        return Result.success()
    }
}

object DailyNewsScheduler {
    const val UNIQUE_WORK = "jarvis-daily-news-background-v1"

    fun enable(context: Context) = schedule(context, ExistingWorkPolicy.REPLACE)
    fun ensureScheduled(context: Context) {
        val store = DailyNewsStore(context)
        if (store.enabled() && !store.privateMode()) schedule(context, ExistingWorkPolicy.KEEP)
    }
    fun scheduleNext(context: Context) = schedule(context, ExistingWorkPolicy.APPEND_OR_REPLACE)

    private fun schedule(context: Context, policy: ExistingWorkPolicy) {
        val app = context.applicationContext
        val store = DailyNewsStore(app)
        if (!store.enabled() || store.privateMode()) {
            disable(app)
            return
        }
        val time = DailyNewsPolicy.parseTime(store.dailyTime()) ?: return
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (store.wifiOnly()) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(store.batteryNotLow())
            .setRequiresCharging(store.chargingOnly())
            .setRequiresDeviceIdle(true)
            .build()
        val delay = DailyNewsPolicy.nextRunDelayMillis(ZonedDateTime.now(), time)
        val request = OneTimeWorkRequestBuilder<DailyNewsWorker>()
            .setConstraints(constraints)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .addTag(UNIQUE_WORK)
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork(UNIQUE_WORK, policy, request)
    }

    fun disable(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK)
    }
}

private object DailyNewsNotifier {
    private const val CHANNEL = "jarvis_daily_news_silent_v1"
    private const val NOTIFICATION_ID = 73021

    fun show(context: Context, items: List<DailyNewsItem>) {
        val allowed = Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!allowed || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "JARVIS Daily News · Silent", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
                enableVibration(false)
                enableLights(false)
                setShowBadge(false)
            }
        )
        val digest = DailyNewsPolicy.tamilDigest(items)
        val intent = PendingIntent.getActivity(
            context, NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("JARVIS · இன்றைய செய்திகள்")
            .setContentText(items.firstOrNull()?.title ?: "புதிய செய்திகள் சேமிக்கப்பட்டன")
            .setStyle(NotificationCompat.BigTextStyle().bigText(digest))
            .setContentIntent(intent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }
}
