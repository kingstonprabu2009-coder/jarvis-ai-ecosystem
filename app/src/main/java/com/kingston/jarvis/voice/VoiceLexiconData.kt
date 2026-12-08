package com.kingston.jarvis.voice

/** Loads the single reviewed JSON lexicon shared by speech correction and ASR contextual biasing. */
object VoiceLexiconData {
    data class Correction(val wrong: String, val correct: String, val caseInsensitive: Boolean, val wakeWordOnly: Boolean)
    data class WakeWordAlias(val word: String, val script: String)
    @Volatile private var loaded = false
    @Volatile private var corrections: List<Correction> = emptyList()
    @Volatile private var thunglish: Map<String, String> = emptyMap()
    @Volatile private var english: Map<String, String> = emptyMap()
    @Volatile private var apps: Map<String, String> = emptyMap()
    @Volatile private var wakeWords: List<WakeWordAlias> = emptyList()

    @Synchronized fun loadJson(json: String) {
        corrections = objects(json, "corrections").mapNotNull { row ->
            val wrong = row["wrong"].orEmpty()
            val correct = row["correct"].orEmpty()
            if (wrong.isBlank() || correct.isBlank()) null else Correction(wrong, correct, row["caseInsensitive"] != "false", row["scope"] == "wake_word")
        }.sortedByDescending { it.wrong.length }
        thunglish = wordMap(json, "thunglish_words")
        english = wordMap(json, "english_pronunciations")
        apps = wordMap(json, "app_names")
        wakeWords = objects(json, "wake_words").mapNotNull { row -> row["word"]?.takeIf { it.isNotBlank() }?.let { WakeWordAlias(it, row["script"].orEmpty()) } }
        loaded = true
    }

    fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val stream = javaClass.classLoader?.getResourceAsStream("voice_lexicon.json")
            if (stream != null) {
                stream.bufferedReader(Charsets.UTF_8).use { loadJson(it.readText()) }
            } else {
                val sourceFile = listOf(
                    java.io.File("src/main/assets/voice_lexicon.json"),
                    java.io.File("app/src/main/assets/voice_lexicon.json")
                ).firstOrNull { it.isFile }
                if (sourceFile != null) loadJson(sourceFile.readText(Charsets.UTF_8)) else loaded = true
            }
        }
    }

    fun correctionRules(): List<Correction> { ensureLoaded(); return corrections }
    fun thunglishWords(): Map<String, String> { ensureLoaded(); return thunglish }
    fun englishPronunciations(): Map<String, String> { ensureLoaded(); return english }
    fun appNames(): Map<String, String> { ensureLoaded(); return apps }
    fun wakeWordAliases(): List<WakeWordAlias> { ensureLoaded(); return wakeWords }

    /** Tamil-script contextual bias terms derived only from the single reviewed lexicon JSON. */
    fun sherpaHotwordPhrases(): List<String> {
        ensureLoaded()
        val candidates = buildList {
            addAll(wakeWords.map { it.word })
            addAll(corrections.map { it.correct })
            addAll(apps.values)
            addAll(listOf("வாட்ஸ்அப்", "டெலிகிராம்", "ஃபேஸ்புக்", "ஜிமெயில்", "கேப்கட்"))
            addAll(thunglish.values.take(32))
            addAll(english.values.take(16))
            add("கேக்குதா")
        }
        return candidates.map { it.trim() }
            .filter { phrase -> phrase.any { it in '\u0B80'..'\u0BFF' } }
            .distinct()
            .take(120)
    }

    private fun wordMap(json: String, section: String): Map<String, String> = objects(json, section).mapNotNull { row ->
        val word = row["word"]?.lowercase()?.trim().orEmpty()
        val tamil = row["tamil"].orEmpty()
        if (word.isBlank() || tamil.isBlank()) null else word to tamil
    }.toMap()

    private fun objects(json: String, section: String): List<Map<String, String>> {
        val body = Regex("\\\"${Regex.escape(section)}\\\"\\s*:\\s*\\[(.*?)]", setOf(RegexOption.DOT_MATCHES_ALL))
            .find(json)?.groupValues?.get(1) ?: return emptyList()
        return Regex("\\{([^{}]*)\\}").findAll(body).map { match ->
            val fields = mutableMapOf<String, String>()
            Regex("\"([A-Za-z]+)\"\\s*:\\s*\"([^\"]*)\"")
                .findAll(match.groupValues[1]).forEach { field -> fields[field.groupValues[1]] = field.groupValues[2] }
            Regex("\"caseInsensitive\"\\s*:\\s*(true|false)")
                .find(match.groupValues[1])?.let { fields["caseInsensitive"] = it.groupValues[1] }
            Regex("\"scope\"\\s*:\\s*\"([^\"]*)\"")
                .find(match.groupValues[1])?.let { fields["scope"] = it.groupValues[1] }
            fields
        }.toList()
    }
}
