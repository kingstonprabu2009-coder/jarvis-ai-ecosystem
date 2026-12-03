package com.kingston.jarvis.control

/** A declarative plan for a verified multi-step media request. Planning never performs device actions. */
enum class ChainedVoiceStep { OPEN_APP, SEARCH, TYPE_QUERY, PLAY }

data class ChainedVoiceCommandPlan(
    val app: String,
    val query: String,
    val steps: List<ChainedVoiceStep> = listOf(
        ChainedVoiceStep.OPEN_APP,
        ChainedVoiceStep.SEARCH,
        ChainedVoiceStep.TYPE_QUERY,
        ChainedVoiceStep.PLAY
    )
)

object ChainedVoiceCommandPlanner {
    /** Recognizes the explicit YouTube/Tanglish pattern without guessing a missing song title. */
    fun plan(input: String): ChainedVoiceCommandPlan? {
        val normalized = SpeechCommandNormalizer.normalizeCommand(input).trim().trimEnd('.', '!', '?')
        val match = Regex(
            "(?i)^(?:youtube|you tube|utube|youtub)\\s+open\\s+panni\\s+(.+?)\\s+search\\s+panni\\s+(?:type\\s+panni\\s+)?play(?:\\s+pannu)?$"
        ).matchEntire(normalized) ?: return null
        val query = match.groupValues[1].trim().trim('"', '\'')
        if (query.isBlank() || query.length > 160) return null
        return ChainedVoiceCommandPlan(app = "YouTube", query = query)
    }
}
