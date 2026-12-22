package com.kingston.jarvis.search

import com.kingston.jarvis.control.SpeechCommandNormalizer

sealed class SearchVoiceIntent {
    data class LiveSearch(val topic: String) : SearchVoiceIntent()
    data object NightOn : SearchVoiceIntent()
    data object NightOff : SearchVoiceIntent()
    data object Topics : SearchVoiceIntent()
    data class AddTopic(val topic: String) : SearchVoiceIntent()
    data class RemoveTopic(val topic: String) : SearchVoiceIntent()
    data object Approve : SearchVoiceIntent()
    data object MorningSummary : SearchVoiceIntent()
    data object More : SearchVoiceIntent()
    data object EmergencyStop : SearchVoiceIntent()

    companion object {
        private fun stripWakeWord(value: String): String =
            if (value.startsWith("jarvis ", ignoreCase = true)) value.substring(7).trim() else value.trim()

        private fun suffixAfter(value: String, prefix: String): String? =
            if (value.startsWith(prefix, ignoreCase = true)) value.substring(prefix.length).trim() else null

        fun parse(raw: String): SearchVoiceIntent? {
            // Keep the normalized original for topic payloads; lowercase only the matching copy.
            val command = stripWakeWord(SpeechCommandNormalizer.normalizeCommand(raw))
            val text = command.lowercase()
            if (text in setOf("night search on", "night mode on", "raathiri search on", "இரவு தேடல் ஆன்")) return NightOn
            if (text in setOf("night search off", "night mode off", "raathiri search off", "இரவு தேடல் ஆஃப்")) return NightOff
            if (text in setOf("morning search summary", "search summary", "raathiri summary", "காலை தேடல் சுருக்கம்")) return MorningSummary
            if (text in setOf("innum sollu", "tell me more", "search more", "இன்னும் சொல்லு")) return More
            if (text in setOf("approve search", "approve night search", "search approve", "ஒப்புதல் கொடு")) return Approve
            if (text in setOf("search topics", "list search topics", "topics list", "topic list")) return Topics

            suffixAfter(command, "search topic add ")?.let { topic ->
                return AddTopic(topic).takeIf { it.topic.isNotBlank() }
            }
            suffixAfter(command, "search topic remove ")?.let { topic ->
                return RemoveTopic(topic).takeIf { it.topic.isNotBlank() }
            }
            if (text in setOf("jarvis nillu", "nillu", "நில்லு", "நிறுத்து", "ஜார்விஸ் நில்லு", "ஜார்விஸ் நிறுத்து", "stop", "stop everything", "emergency stop")) return EmergencyStop

            val topic = when {
                text.startsWith("search ") -> suffixAfter(command, "search ").orEmpty()
                text.startsWith("thedu ") -> suffixAfter(command, "thedu ").orEmpty()
                text.startsWith("தேடு ") -> suffixAfter(command, "தேடு ").orEmpty()
                text.contains("weather") || text.contains("வானிலை") -> "weather today"
                text.contains("cricket score") || text.contains("கிரிக்கெட் ஸ்கோர்") -> "latest cricket score"
                text.contains("petrol vilai") || text.contains("petrol price") || text.contains("பெட்ரோல் விலை") -> "petrol price today"
                else -> ""
            }
            if (topic.length >= 2) return LiveSearch(topic)
            return null
        }
    }
}
