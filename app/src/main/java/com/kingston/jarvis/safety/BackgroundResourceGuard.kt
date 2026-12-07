package com.kingston.jarvis.safety

import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** Shared stop gate for background work when battery or device thermal state is unsafe. */
object BackgroundResourceGuard {
    fun stopReason(context: Context): String? {
        val battery = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val percent = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (percent in 0..19) return "battery kammi, nillunen"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val thermal = runCatching { power?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE }.getOrDefault(PowerManager.THERMAL_STATUS_NONE)
            if (thermal >= PowerManager.THERMAL_STATUS_SEVERE) return "device heat adhigam, background velai nillunen"
        }
        return null
    }
}
