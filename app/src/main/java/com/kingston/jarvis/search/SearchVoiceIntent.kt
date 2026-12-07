package com.kingston.jarvis.search

import com.kingston.jarvis.control.SpeechCommandNormalizer

sealed class SearchVoiceIntent {
    data class LiveSearch(val topic:String):SearchVoiceIntent()
    data object NightOn:SearchVoiceIntent()
    data object NightOff:SearchVoiceIntent()
    data object Topics:SearchVoiceIntent()
    data class AddTopic(val topic:String):SearchVoiceIntent()
    data class RemoveTopic(val topic:String):SearchVoiceIntent()
    data object Approve:SearchVoiceIntent()
    data object MorningSummary:SearchVoiceIntent()
    data object More:SearchVoiceIntent()
    data object EmergencyStop:SearchVoiceIntent()
    companion object {
        fun parse(raw:String):SearchVoiceIntent? {
            val text=SpeechCommandNormalizer.normalizeCommand(raw).lowercase().trim().removePrefix("jarvis ").trim()
            if(text in setOf("night search on","night mode on","raathiri search on","இரவு தேடல் ஆன்"))return NightOn
            if(text in setOf("night search off","night mode off","raathiri search off","இரவு தேடல் ஆஃப்"))return NightOff
            if(text in setOf("morning search summary","search summary","raathiri summary","காலை தேடல் சுருக்கம்"))return MorningSummary
            if(text in setOf("innum sollu","tell me more","search more","இன்னும் சொல்லு"))return More
            if(text in setOf("approve search","approve night search","search approve","ஒப்புதல் கொடு"))return Approve
            if(text in setOf("search topics","list search topics","topics list","topic list"))return Topics
            if(text.startsWith("search topic add "))return AddTopic(text.removePrefix("search topic add ").trim()).takeIf{it.topic.isNotBlank()}
            if(text.startsWith("search topic remove "))return RemoveTopic(text.removePrefix("search topic remove ").trim()).takeIf{it.topic.isNotBlank()}
            if(text in setOf("jarvis nillu","nillu","நில்லு","நிறுத்து","ஜார்விஸ் நில்லு","ஜார்விஸ் நிறுத்து","stop everything","emergency stop"))return EmergencyStop
            val topic=when{
                text.startsWith("search ")->text.removePrefix("search ").trim()
                text.startsWith("thedu ")->text.removePrefix("thedu ").trim()
                text.startsWith("தேடு ")->text.removePrefix("தேடு ").trim()
                text.contains("weather") || text.contains("வானிலை")->"weather today"
                text.contains("cricket score") || text.contains("கிரிக்கெட் ஸ்கோர்")->"latest cricket score"
                text.contains("petrol vilai") || text.contains("petrol price") || text.contains("பெட்ரோல் விலை")->"petrol price today"
                else->""
            }
            if(topic.length>=2)return LiveSearch(topic)
            return null
        }
    }
}
