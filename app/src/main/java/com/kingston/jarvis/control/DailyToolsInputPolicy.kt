package com.kingston.jarvis.control

/** Strict 24-hour local time parser shared by the Alarm, Reminder and Calendar screen. */
object DailyToolsInputPolicy {
    fun parseTime(value: String): Pair<Int, Int>? {
        val match = Regex("^([0-9]{2}):([0-9]{2})$").matchEntire(value.trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        return if (hour in 0..23 && minute in 0..59) hour to minute else null
    }
}
