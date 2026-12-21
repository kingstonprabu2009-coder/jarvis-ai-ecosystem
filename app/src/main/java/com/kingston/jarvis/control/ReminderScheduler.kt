package com.kingston.jarvis.control

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.kingston.jarvis.MainActivity
import com.kingston.jarvis.R
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Persistent one-shot reminders. WorkManager restores scheduled work after process/device restart. */
data class ScheduledReminder(val id: String, val text: String, val atMs: Long, val workName: String)

object ReminderRecordPolicy {
    fun pending(records: List<ScheduledReminder>, nowMs: Long): List<ScheduledReminder> =
        records.filter { it.id.isNotBlank() && it.text.isNotBlank() && it.atMs > nowMs && it.workName.isNotBlank() }
            .distinctBy { it.id }.sortedBy { it.atMs }.take(100)

    fun without(records: List<ScheduledReminder>, id: String): List<ScheduledReminder> =
        records.filterNot { it.id == id }
}

object ReminderScheduler {
    private const val CHANNEL_ID = "jarvis_reminders"
    private const val KEY_REMINDERS = "scheduled_reminders"
    private const val INPUT_TEXT = "reminder_text"
    private const val INPUT_ID = "reminder_id"

    fun schedule(context: Context, text: String, hour: Int, minute: Int, dayOffset: Int): String {
        require(hour in 0..23 && minute in 0..59 && dayOffset in 0..30)
        val safeText = text.trim().take(120)
        require(safeText.isNotBlank())
        val now = ZonedDateTime.now()
        val target = try { ReminderTimePolicy.target(now, dayOffset, hour, minute) }
        catch (_: IllegalArgumentException) { return "Andha local time DST change nala exist aagala; vera time choose pannunga." }
        if (!ReminderTimePolicy.isFuture(now, target)) {
            return "Andha time already pass aagiduchu; reminder schedule pannala. Future time sollunga."
        }
        val delayMillis = Duration.between(now, target).toMillis().coerceAtLeast(1_000L)
        val id = UUID.randomUUID().toString()
        val workName = "jarvis_reminder_$id"
        val request = OneTimeWorkRequestBuilder<ReminderNotificationWorker>()
            .setInputData(Data.Builder().putString(INPUT_TEXT, safeText).putString(INPUT_ID, id).build())
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(workName, ExistingWorkPolicy.REPLACE, request)
        val prefs = context.getSharedPreferences("jarvis_daily_commands_v1", Context.MODE_PRIVATE)
        synchronized(ReminderScheduler) {
            val records = readRecords(prefs).filterNot { it.id == id }.toMutableList()
            records += ScheduledReminder(id, safeText, target.toInstant().toEpochMilli(), workName)
            prefs.edit().putString(KEY_REMINDERS, encodeRecords(records.takeLast(100)))
                .putString("undo_kind", "reminder").putString("undo_work_name", workName).apply()
        }
        val notificationsAllowed = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
        val dateText = target.toLocalDate().toString()
        return if (notificationsAllowed) "Reminder schedule panniten: $dateText ${"%02d:%02d".format(hour, minute)}. Notification varum."
        else "Reminder schedule panniten: $dateText ${"%02d:%02d".format(hour, minute)}. Aana notifications OFF; Android settings-la notifications enable pannunga."
    }

    fun listPending(context: Context, nowMs: Long = System.currentTimeMillis()): List<ScheduledReminder> {
        val prefs = context.getSharedPreferences("jarvis_daily_commands_v1", Context.MODE_PRIVATE)
        return synchronized(ReminderScheduler) { ReminderRecordPolicy.pending(readRecords(prefs), nowMs) }
    }

    fun cancel(context: Context, id: String): Boolean {
        val prefs = context.getSharedPreferences("jarvis_daily_commands_v1", Context.MODE_PRIVATE)
        synchronized(ReminderScheduler) {
            val records = readRecords(prefs)
            val target = records.firstOrNull { it.id == id } ?: return false
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(target.workName)
            val editor = prefs.edit().putString(KEY_REMINDERS, encodeRecords(ReminderRecordPolicy.without(records, id)))
            if (prefs.getString("undo_work_name", null) == target.workName) {
                editor.remove("undo_work_name").remove("undo_kind")
            }
            editor.apply()
            return true
        }
    }

    fun cancelLast(context: Context): Boolean {
        val prefs = context.getSharedPreferences("jarvis_daily_commands_v1", Context.MODE_PRIVATE)
        val name = prefs.getString("undo_work_name", null) ?: return false
        synchronized(ReminderScheduler) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(name)
            val records = readRecords(prefs).filterNot { it.workName == name }
            prefs.edit().putString(KEY_REMINDERS, encodeRecords(records)).remove("undo_work_name").remove("undo_kind").apply()
        }
        return true
    }

    internal fun markDelivered(context: Context, id: String) {
        val prefs = context.getSharedPreferences("jarvis_daily_commands_v1", Context.MODE_PRIVATE)
        synchronized(ReminderScheduler) {
            val records = readRecords(prefs)
            val delivered = records.firstOrNull { it.id == id }
            val editor = prefs.edit().putString(KEY_REMINDERS, encodeRecords(ReminderRecordPolicy.without(records, id)))
            if (delivered != null && prefs.getString("undo_work_name", null) == delivered.workName) {
                editor.remove("undo_work_name").remove("undo_kind")
            }
            editor.apply()
        }
    }

    private fun readRecords(prefs: android.content.SharedPreferences): List<ScheduledReminder> = runCatching {
        val array = JSONArray(prefs.getString(KEY_REMINDERS, "[]") ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val row = array.optJSONObject(i) ?: return@mapNotNull null
            ScheduledReminder(row.optString("id"), row.optString("text"), row.optLong("at_ms"), row.optString("work_name"))
        }
    }.getOrDefault(emptyList())

    private fun encodeRecords(records: List<ScheduledReminder>): String = JSONArray().apply {
        records.takeLast(100).forEach { row ->
            put(JSONObject().put("id", row.id).put("text", row.text).put("at_ms", row.atMs).put("work_name", row.workName))
        }
    }.toString()

    internal fun showNotification(context: Context, text: String, id: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "JARVIS reminders", NotificationManager.IMPORTANCE_DEFAULT))
        }
        val openApp = PendingIntent.getActivity(
            context, id.hashCode(), Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jarvis)
            .setContentTitle("JARVIS Reminder")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try { NotificationManagerCompat.from(context).notify(id.hashCode(), notification) }
        catch (_: SecurityException) { /* Permission may be revoked after scheduling. */ }
    }
}

internal object ReminderTimePolicy {
    fun target(now: ZonedDateTime, dayOffset: Int, hour: Int, minute: Int): ZonedDateTime {
        require(dayOffset in 0..30 && hour in 0..23 && minute in 0..59)
        val localTarget = now.toLocalDate().plusDays(dayOffset.toLong()).atTime(hour, minute)
        val validOffsets = now.zone.rules.getValidOffsets(localTarget)
        require(validOffsets.isNotEmpty()) { "Selected local time does not exist because of a daylight-saving transition." }
        // During an overlap, choose the earlier valid offset deterministically.
        return ZonedDateTime.ofLocal(localTarget, now.zone, validOffsets.first())
    }

    /** Same-day reminders must not silently become immediate notifications when their time passed. */
    fun isFuture(now: ZonedDateTime, target: ZonedDateTime): Boolean = target.isAfter(now)
}

class ReminderNotificationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val text = inputData.getString("reminder_text")?.take(120)?.takeIf { it.isNotBlank() } ?: return Result.failure()
        val id = inputData.getString("reminder_id") ?: this.id.toString()
        ReminderScheduler.showNotification(applicationContext, text, id)
        ReminderScheduler.markDelivered(applicationContext, id)
        return Result.success()
    }
}
