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
import com.kingston.jarvis.MainActivity
import com.kingston.jarvis.R

/** Visible notice for actions that are intentionally held for human review. It never executes them. */
object ActionApprovalNotifier {
    private const val CHANNEL_ID = "jarvis_action_approvals"
    private const val NOTIFICATION_ID = 4201

    fun post(context: Context, requestedAction: String): Boolean {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val notifications = NotificationManagerCompat.from(app)
        if (!notifications.areNotificationsEnabled()) return false

        if (Build.VERSION.SDK_INT >= 26) {
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "JARVIS action approvals",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Notifies when JARVIS pauses an action for your review." }
            )
        }

        val openIntent = Intent(app, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            app,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        val safeLabel = requestedAction.trim().replace(Regex("\\s+"), " ").take(120)
        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("JARVIS approval required")
            .setContentText("${safeLabel.ifBlank { "An external action" }} · paused for your review")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "Requested: ${safeLabel.ifBlank { "External action" }}. JARVIS did not execute it. Open JARVIS to review; this notice does not approve or perform the action."
            ))
            .setContentIntent(pendingIntent)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("JARVIS approval required")
                .setContentText("An action is paused for review. Nothing was executed.")
                .build())
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return runCatching { notifications.notify(NOTIFICATION_ID, notification); true }.getOrDefault(false)
    }
}
