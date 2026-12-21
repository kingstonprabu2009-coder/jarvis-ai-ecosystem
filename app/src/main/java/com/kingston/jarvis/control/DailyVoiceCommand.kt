package com.kingston.jarvis.control

/** Parsed daily command only. Execution must pass through the existing safety gate. */
sealed class DailyVoiceCommand {
    data class Alarm(val hour: Int, val minute: Int, val label: String = "JARVIS") : DailyVoiceCommand()
    data class Timer(val minutes: Int, val seconds: Int = 0) : DailyVoiceCommand()
    data class Reminder(val text: String, val hour: Int? = null, val minute: Int? = null, val dayOffset: Int = 1) : DailyVoiceCommand()
    data class CalendarEvent(val title: String, val dayOffset: Int, val hour: Int, val minute: Int, val durationMinutes: Int = 60) : DailyVoiceCommand()
    data class Remember(val text: String) : DailyVoiceCommand()
    data object ListTodos : DailyVoiceCommand()
    data object Undo : DailyVoiceCommand()
    data object RepeatLast : DailyVoiceCommand()
    data object Stop : DailyVoiceCommand()
    data class ConfirmCall(val contactQuery: String) : DailyVoiceCommand()
    data class ConfirmMessage(val targetQuery: String, val message: String) : DailyVoiceCommand()
    data class Media(val operation: Operation) : DailyVoiceCommand() {
        enum class Operation { NEXT, PAUSE, PLAY, VOLUME_DOWN, VOLUME_UP, REPEAT }
    }
    data class PhoneSetting(val setting: Setting, val enabled: Boolean? = null) : DailyVoiceCommand() {
        enum class Setting { WIFI, BLUETOOTH, BRIGHTNESS, VOLUME, FLASHLIGHT, DO_NOT_DISTURB }
    }
    data class QuickAnswer(val query: String) : DailyVoiceCommand()
    data object ActivitySummary : DailyVoiceCommand()
}

/** Tamil/Tanglish/English phrase matcher; deliberately emits intents, never taps UI. */
object DailyVoiceCommandParser {
    fun parse(input: String): DailyVoiceCommand? {
        val raw = input.trim()
        if (raw.isEmpty()) return null
        val s = raw.lowercase()
            .replace(Regex("\\s+"), " ")
            .replace("jarvis nillu", "stop all")
            .replace("ஜார்விஸ் நில்லு", "stop all")
            .replace("நிறுத்து", "stop all")
        if (s in setOf("stop all", "stop", "cancel everything", "ellathayum nillu", "jarvis nillu", "ஜார்விஸ் நில்லு", "நில்லு")) return DailyVoiceCommand.Stop
        if (s in setOf("undo", "idhu vendaam", "வேண்டாம்", "திரும்ப பண்ணு")) return DailyVoiceCommand.Undo
        if (s in setOf("thirumba sollu", "repeat that", "say that again", "மீண்டும் சொல்லு", "திரும்ப சொல்லு")) return DailyVoiceCommand.RepeatLast
        if (s.contains("innaiku enna pannina") || s.contains("what did you do today") || s.contains("இன்னைக்கு என்ன பண்ணின")) return DailyVoiceCommand.ActivitySummary
        if (s in setOf("naalaiku enna velai", "what are my tasks tomorrow", "என்ன வேலை")) return DailyVoiceCommand.ListTodos

        // Explicit date + 24-hour time only: never guess a calendar date or silently save.
        Regex("^(?:add calendar event|calendar event|add event)\\s+(.+?)\\s+(today|tomorrow|innaiku|naalaiku)\\s+(?:at|mani|manikku)\\s+([0-9]{1,2}):([0-9]{2})$", RegexOption.IGNORE_CASE).matchEntire(raw)?.let {
            val title = it.groupValues[1].trim()
            val dayOffset = if (it.groupValues[2].lowercase() in setOf("today", "innaiku")) 0 else 1
            val hour = it.groupValues[3].toIntOrNull() ?: -1
            val minute = it.groupValues[4].toIntOrNull() ?: -1
            if (title.isNotBlank() && hour in 0..23 && minute in 0..59) {
                return DailyVoiceCommand.CalendarEvent(title.take(120), dayOffset, hour, minute)
            }
        }

        Regex("^(?:([0-9]{1,2})\\s*)?(?:nimisham|minutes?|mins?)\\s*(?:timer|таймер)?\\s*(?:vai|set|start)?$").matchEntire(s)?.let {
            val n = it.groupValues[1].toIntOrNull() ?: return null
            if (n in 1..1440) return DailyVoiceCommand.Timer(n)
        }
        Regex("^(?:naalaiku|tomorrow)\\s+([0-9]{1,2})(?::([0-9]{2}))?\\s*(?:manikku|am|pm)?\\s+(.+?)\\s+(?:nu )?(?:ninaivu paduthu|remind me|reminder)$").matchEntire(s)?.let {
            var h=it.groupValues[1].toInt(); val m=it.groupValues[2].toIntOrNull() ?: 0
            if (s.contains(" pm") && h<12) h+=12
            if (s.contains(" am") && h==12) h=0
            if (h in 0..23 && m in 0..59) return DailyVoiceCommand.Reminder(it.groupValues[3].trim(),h,m,1)
        }
        Regex("^(?:set )?(?:an )?alarm(?:\\s+(?:for|at))?\\s+([0-9]{1,2})(?::([0-9]{2}))?\\s*(am|pm)$").matchEntire(s)?.let {
            val inputHour = it.groupValues[1].toIntOrNull() ?: -1
            val minute = it.groupValues[2].toIntOrNull() ?: 0
            val meridiem = it.groupValues[3]
            if (inputHour in 1..12 && minute in 0..59) {
                val hour = when { meridiem == "am" && inputHour == 12 -> 0; meridiem == "pm" && inputHour < 12 -> inputHour + 12; else -> inputHour }
                return DailyVoiceCommand.Alarm(hour, minute)
            }
        }
        Regex("^(?:set )?(?:an )?alarm (?:for )?([0-9]{1,2})(?::([0-9]{2}))?$").matchEntire(s)?.let {
            val h = it.groupValues[1].toInt(); val m = it.groupValues[2].toIntOrNull() ?: 0
            if (h in 0..23 && m in 0..59) return DailyVoiceCommand.Alarm(h, m)
        }
        Regex("^([0-9]{1,2})\\s*manikku\\s*(?:alarm|ezhuppu)$").matchEntire(s)?.let {
            val h = it.groupValues[1].toInt(); if (h in 0..23) return DailyVoiceCommand.Alarm(h, 0)
        }
        Regex("^(?:remember|note|idha ninaivu vachuko|இத நினைவு வச்சுக்கோ)\\s+(.+)$").matchEntire(raw)?.let {
            return DailyVoiceCommand.Remember(it.groupValues[1].trim())
        }
        Regex("^(?:call\\s+(.+)|(.+?)(?:-ku| ku|க்கு)\\s+(?:call|கால்)\\s*(?:pannu|பண்ணு)?)$", RegexOption.IGNORE_CASE).matchEntire(raw)?.let {
            val target = (it.groupValues[1].ifBlank { it.groupValues[2] }).trim()
            if (target.isNotBlank()) return DailyVoiceCommand.ConfirmCall(target)
        }
        Regex("^(?:call|[a-z ]+ku call pannu|[அ-ஹா-ூெ-ௌ்]+க்கு கால் பண்ணு)\\s*(.*)$", RegexOption.IGNORE_CASE).matchEntire(raw)?.let {
            val target = it.groupValues[1].trim().ifEmpty { it.value.removeSuffix(" call pannu").removePrefix("call ").trim() }
            if (target.isNotBlank()) return DailyVoiceCommand.ConfirmCall(target)
        }
        if (s.startsWith("whatsapp ") || s.startsWith("message ") || s.startsWith("whatsapp-la ")) {
            val body = raw.substringAfter(' ').trim()
            val split = body.split(Regex("\\s+(?:nu|to)\\s+"), limit = 2)
            if (split.size == 2 && split[0].isNotBlank() && split[1].isNotBlank()) return DailyVoiceCommand.ConfirmMessage(split[0].trim(), split[1].trim())
        }
        Regex("^(.+?)(?:-ku| ku|க்கு)\\s+(?:whatsapp|message)\\s+(.+)$", RegexOption.IGNORE_CASE).matchEntire(raw)?.let {
            return DailyVoiceCommand.ConfirmMessage(it.groupValues[1].trim(), it.groupValues[2].trim())
        }
        val media = when {
            s in setOf("next song", "adutha paattu", "அடுத்த பாட்டு") -> DailyVoiceCommand.Media.Operation.NEXT
            s in setOf("pause", "pause music", "நிறுத்து பாட்டு") -> DailyVoiceCommand.Media.Operation.PAUSE
            s in setOf("play", "play music", "பாட்டு போடு") -> DailyVoiceCommand.Media.Operation.PLAY
            s.contains("volume") && (s.contains("down") || s.contains("kammi")) -> DailyVoiceCommand.Media.Operation.VOLUME_DOWN
            s.contains("volume") && (s.contains("up") || s.contains("athigam")) -> DailyVoiceCommand.Media.Operation.VOLUME_UP
            s in setOf("repeat", "repeat song", "மீண்டும் போடு") -> DailyVoiceCommand.Media.Operation.REPEAT
            else -> null
        }
        if (media != null) return DailyVoiceCommand.Media(media)
        val setting = when {
            s.contains("wifi") -> DailyVoiceCommand.PhoneSetting.Setting.WIFI
            s.contains("bluetooth") -> DailyVoiceCommand.PhoneSetting.Setting.BLUETOOTH
            s.contains("brightness") -> DailyVoiceCommand.PhoneSetting.Setting.BRIGHTNESS
            s.contains("flashlight") || s.contains("torch") -> DailyVoiceCommand.PhoneSetting.Setting.FLASHLIGHT
            s.contains("do not disturb") || s.contains("dnd") -> DailyVoiceCommand.PhoneSetting.Setting.DO_NOT_DISTURB
            else -> null
        }
        if (setting != null) {
            val enabled = when { s.endsWith(" on") || s.endsWith(" enable") -> true; s.endsWith(" off") || s.endsWith(" disable") -> false; else -> null }
            return DailyVoiceCommand.PhoneSetting(setting, enabled)
        }
        if (s.startsWith("weather") || s.startsWith("innaiku weather") || s.startsWith("cricket score") || s.startsWith("petrol vilai") || s.startsWith("search ")) return DailyVoiceCommand.QuickAnswer(raw)
        return null
    }
}

data class CalendarEventWindow(val start: java.time.ZonedDateTime, val end: java.time.ZonedDateTime)

object CalendarEventTimePolicy {
    fun window(now: java.time.ZonedDateTime, dayOffset: Int, hour: Int, minute: Int, durationMinutes: Int): CalendarEventWindow {
        require(durationMinutes in 5..480) { "Calendar event duration must be between 5 minutes and 8 hours." }
        val start = ReminderTimePolicy.target(now, dayOffset, hour, minute)
        require(ReminderTimePolicy.isFuture(now, start)) { "Calendar event time must be in the future." }
        return CalendarEventWindow(start, start.plusMinutes(durationMinutes.toLong()))
    }
}
