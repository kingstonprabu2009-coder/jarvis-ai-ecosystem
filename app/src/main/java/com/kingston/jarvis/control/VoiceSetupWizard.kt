package com.kingston.jarvis.control

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.app.NotificationManager

/** Voice-first setup checklist. Android owns all permission grants and settings changes. */
object VoiceSetupWizard {
    data class Step(val id: String, val prompt: String, val granted: Boolean, val required: Boolean = true)

    fun steps(context: Context): List<Step> {
        val app = context.applicationContext
        val mic = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val notifications = (Build.VERSION.SDK_INT < 33 || app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && androidx.core.app.NotificationManagerCompat.from(app).areNotificationsEnabled()
        val accessibility = runCatching {
            val enabled = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val component = android.content.ComponentName(app, JarvisAccessibilityService::class.java).flattenToString()
            enabled.split(':').any { it.equals(component, true) }
        }.getOrDefault(false)
        val contacts = app.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val power = app.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val unrestricted = Build.VERSION.SDK_INT < 23 || power?.isIgnoringBatteryOptimizations(app.packageName) == true
        return listOf(
            Step("mic", "Microphone permission: ${if(mic) "ready" else "App info → Permissions → Microphone allow pannunga"}", mic),
            Step("notifications", "Notifications: ${if(notifications) "ready" else "Android notification permission allow pannunga"}", notifications),
            Step("accessibility", "Accessibility: ${if(accessibility) "ready" else "Settings → Accessibility → JARVIS enable pannunga; screen-la neenga confirm pannunga"}", accessibility),
            Step("contacts", "Optional contacts access: ${if(contacts) "ready" else "Contacts lookup use pannina mattum App info → Permissions → Contacts allow pannunga"}", contacts, required = false),
            Step("write_settings", "Optional system settings access: ${if(Settings.System.canWrite(app)) "ready" else "Brightness voice command use pannina mattum allow pannunga"}", Settings.System.canWrite(app), required = false),
            Step("battery", "Optional background reliability: ${if(unrestricted) "No restrictions active" else "Background Live stable-a irukka App battery usage-la No restrictions select pannunga. Xiaomi-la Autostart-um check pannunga"}", unrestricted, required = false)
        )
    }

    fun openSettings(context: Context, step: Step) {
        val app = context.applicationContext
        val intent = when(step.id) {
            "mic", "contacts" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
            "notifications" -> if(Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName) else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
            "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            "write_settings" -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${app.packageName}"))
            "battery" -> if(Build.VERSION.SDK_INT >= 23) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
            else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.packageName}"))
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(intent)
    }
}
