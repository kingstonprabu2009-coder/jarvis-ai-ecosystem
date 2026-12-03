package com.kingston.jarvis.control

/** Conservative, command-context typo normalization; unknown words are left untouched. */
object FuzzyCommandIntentNormalizer {
    private val explicit = mapOf(
        "opne" to "open", "oppen" to "open", "serch" to "search", "seach" to "search",
        "plaay" to "play", "plai" to "play", "taip" to "type", "tyep" to "type"
    )
    private val targets = listOf("open", "search", "play", "type")

    fun normalize(input: String): String {
        var value = input.trim()
            .replace("வாட்ஸ்அப்", "WhatsApp").replace("வாட்ஸ் அப்", "WhatsApp")
            .replace("டெலிகிராம்", "Telegram").replace("ஃபேஸ்புக்", "Facebook")
            .replace("ஜிமெயில்", "Gmail").replace("கேப்கட்", "CapCut")
            .replace("தேடு", "search").replace("சர்ச்", "search")
            .replace("ப்ளே", "play").replace("டைப்", "type")
            .replace("பண்ணி", "panni")
        value = Regex("\\S+").replace(value) { token ->
            val raw = token.value
            val core = raw.trim(',', '.', '!', '?', ':', ';')
            val lower = core.lowercase()
            val corrected = explicit[lower] ?: targets.firstOrNull { target ->
                lower.length >= 4 && levenshtein(lower, target) == 1
            } ?: return@replace raw
            raw.replace(core, corrected)
        }
        return value.replace(Regex("\\s+"), " ")
    }

    private fun levenshtein(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 1) return 2
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            previous = current
        }
        return previous[b.length]
    }
}
