package com.kingston.jarvis.control

/** Conservative offline Tamil/English/Thanglish dashboard follow-up recognition. */
enum class DashboardVoiceIntent {
    OPEN_HOLOGRAM, TIPS, COMMENTS, MORE, REFRESH, STOP;

    companion object {
        private fun compact(value:String)=value.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N} ]")," ").replace(Regex("\\s+")," ").trim()
        private fun nearAny(value:String, aliases:Set<String>):Boolean {
            if(value in aliases) return true
            val words=value.split(' ').filter{it.isNotBlank()}
            return words.any { word -> aliases.any { alias ->
                alias.length>=4 && word.length>=4 && kotlin.math.abs(alias.length-word.length)<=1 && distance(word,alias)==1
            }}
        }
        private fun distance(a:String,b:String):Int {
            var previous=IntArray(b.length+1){it}
            for(i in a.indices){val current=IntArray(b.length+1);current[0]=i+1;for(j in b.indices)current[j+1]=minOf(current[j]+1,previous[j+1]+1,previous[j]+if(a[i]==b[j])0 else 1);previous=current}
            return previous[b.length]
        }
        fun parse(input:String):DashboardVoiceIntent? {
            val normalized=SpeechCommandNormalizer.normalizeCommand(input)
            val variants=listOf(compact(input),compact(normalized)).map{it.removePrefix("jarvis ").trim()}.distinct()
            if(variants.any{it in setOf("open hologram","hologram open","hologram open pannu","hologram dashboard","open hologram dashboard","hud open","hud open pannu","ஹோலோகிராம் திற","ஹோலோகிராம் ஓபன் பண்ணு")}) return OPEN_HOLOGRAM
            if(variants.any{it in setOf("nillu","niruthu","stop","cancel background","stop background","வேலை நிறுத்து","நிறுத்து","நில்லு","ஜார்விஸ் நிறுத்து","ஜார்விஸ் நில்லு")}) return STOP
            if(variants.any{it in setOf("refresh","refresh pannu","refresh dashboard","dashboard refresh","update dashboard","புதுப்பி","ரிஃப்ரெஷ் பண்ணு")}) return REFRESH
            if(variants.any{it in setOf("innum sollu","innum detail sollu","tell me more","more details","explain more","மேலும் சொல்","இன்னும் சொல்லு")}) return MORE
            if(variants.any{it.contains("comment") || it.contains("karuthugal") || it.contains("enna solraanga") || it.contains("enna solranga") || it.contains("கருத்து") || it.contains("கமெண்ட்")}) return COMMENTS
            if(variants.any{nearAny(it,setOf("tips","tip","suggestions","suggestion","குறிப்பு","டிப்ஸ்")) || it.contains("valarchi idea") || it.contains("tips kudu")}) return TIPS
            return null
        }
    }
}
