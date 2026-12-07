package com.kingston.jarvis.search

sealed class DatasetVoiceIntent {
    data object Approve:DatasetVoiceIntent()
    data object Reject:DatasetVoiceIntent()
    data object Summary:DatasetVoiceIntent()
    data object Stop:DatasetVoiceIntent()
    companion object {
        fun parse(raw:String):DatasetVoiceIntent? {
            val s=raw.lowercase().replace(Regex("[^\\\\p{L}\\\\p{N} ]")," ").replace(Regex("\\\\s+")," ").trim()
            if(listOf("data approve pannu","approve data","approve dataset","dataset approve pannu","தரவை அனுமதி").any{s.contains(it)})return Approve
            if(listOf("indha dataset vendaam","dataset vendaam","reject dataset","data reject pannu","வேண்டாம் இந்த dataset").any{s.contains(it)})return Reject
            if(listOf("data summary sollu","dataset summary","data summary","தரவு சுருக்கம்").any{s.contains(it)})return Summary
            if(listOf("stop dataset download","cancel data download","dataset download stop").any{s.contains(it)})return Stop
            return null
        }
    }
}
