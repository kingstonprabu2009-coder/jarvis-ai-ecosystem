package com.kingston.jarvis.control

/** Narrow, offline aliases for dashboard follow-up speech; unknown phrases stay unclassified. */
enum class DashboardVoiceIntent {
    TIPS, COMMENTS, MORE, REFRESH, STOP;

    companion object {
        fun parse(input:String):DashboardVoiceIntent? {
            val s=SpeechCommandNormalizer.normalizeCommand(input).lowercase().trim()
                .replace(Regex("[?!.,]+$"),"").replace(Regex("\\s+")," ")
            val clean=s.removePrefix("jarvis ").trim()
            if(clean in setOf("nillu","niruthu","stop","cancel background","stop background","வேலை நிறுத்து","நிறுத்து")) return STOP
            if(clean in setOf("refresh pannu","refresh dashboard","dashboard refresh","update dashboard","புதுப்பி")) return REFRESH
            if(clean in setOf("innum sollu","innum detail sollu","tell me more","more details","explain more","மேலும் சொல்")) return MORE
            if(clean.contains("comment") || clean.contains("karuthugal") || clean.contains("enna solraanga")) return COMMENTS
            if(Regex("(?i)\\b(tips?|suggestions?)\\b").containsMatchIn(clean) || clean.contains("valarchi idea")) return TIPS
            return null
        }
    }
}
