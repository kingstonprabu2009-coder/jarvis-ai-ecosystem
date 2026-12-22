package com.kingston.jarvis.control

/** Deterministic, offline parser for common safe device commands. Unknown speech is not an action. */
enum class DeviceCommandType {
    STOP, STOP_SCROLL, BACK, HOME, RECENTS, SCROLL_UP, SCROLL_DOWN, MOVE_LEFT, MOVE_RIGHT, MOVE_UP, MOVE_DOWN,
    TAP, TYPE_TEXT, READ_SCREEN, READ_DASHBOARD, SHOW_APP_DASHBOARD, VOLUME_UP, VOLUME_DOWN, MUTE, BRIGHTNESS, OPEN_APP,
    OPEN_AND_PLAY, PLAY_LAST, PAUSE_MEDIA, SEARCH_WEB, SEARCH_MUSIC, SEARCH_VIDEO, BLOCKED, CONFIRM_REQUIRED, CLARIFY, UNDO
}

data class DeviceCommand(val type: DeviceCommandType, val value: String = "")

object DeviceCommandParser {
    fun parse(input: String, installedAppNames: Collection<String> = emptyList()): List<DeviceCommand>? {
        // Apply safety policy to the untouched utterance before phonetic correction can
        // turn sensitive words (for example, "bank" into "back") into another token.
        if (com.kingston.jarvis.security.SafetyPolicy.isFinancialIntent(input) ||
            com.kingston.jarvis.security.SafetyPolicy.isRestrictedIntent(input)) {
            return listOf(DeviceCommand(DeviceCommandType.BLOCKED))
        }
        if (com.kingston.jarvis.security.SafetyPolicy.requiresConfirmation(input)) {
            return listOf(DeviceCommand(DeviceCommandType.CONFIRM_REQUIRED))
        }
        youtubeSongQuery(input)?.let { query -> return listOf(DeviceCommand(DeviceCommandType.CLARIFY, "YouTube-ல் '$query' song தேடட்டுமா?")) }
        TamilPhoneticCorrection.ambiguousSongSuggestion(input)?.let { return listOf(DeviceCommand(DeviceCommandType.CLARIFY, it)) }
        val raw = SpeechCommandNormalizer.normalizeCommand(input)
        if (raw.isEmpty()) return null
        if (raw.equals("stop", true) || raw.equals("jarvis stop", true) || raw.equals("jarvis, stop", true) || raw.equals("jarvis nillu", true) || raw.equals("jarvis niruthu", true) || raw.equals("nillu", true) || raw.equals("niruthu", true) || raw.equals("நிறுத்து", true)) {
            return listOf(DeviceCommand(DeviceCommandType.STOP))
        }
        val clean = applyCorrection(raw.replace(Regex("(?i)^jarvis[, ]+"), "").trim())
        if (clean.isEmpty()) return null
        dashboardAppRequest(clean, installedAppNames)?.let { return listOf(DeviceCommand(DeviceCommandType.SHOW_APP_DASHBOARD, it)) }
        Regex("(?i)^(?:open|launch)\\s+(yout|you|inst|spot|spotif|chro|chrom)$").find(clean)?.let { match ->
            val suggestion = when (match.groupValues[1].lowercase()) {
                "yout", "you" -> "YouTube"
                "inst", "insta" -> "Instagram"
                "spot", "spotif" -> "Spotify"
                else -> "Chrome"
            }
            return listOf(DeviceCommand(DeviceCommandType.CLARIFY, "$suggestion open pannattuma?"))
        }
        if (com.kingston.jarvis.security.SafetyPolicy.isFinancialIntent(clean) || com.kingston.jarvis.security.SafetyPolicy.isRestrictedIntent(clean)) return listOf(DeviceCommand(DeviceCommandType.BLOCKED))
        if (com.kingston.jarvis.security.SafetyPolicy.requiresConfirmation(clean)) return listOf(DeviceCommand(DeviceCommandType.CONFIRM_REQUIRED))

        if (clean.equals("open something and play",true) || clean.equals("open something play",true)) return listOf(DeviceCommand(DeviceCommandType.OPEN_AND_PLAY))
        Regex("(?i)^search and play video(?: for)?\\s+(.+)$").find(clean)?.let { return listOf(DeviceCommand(DeviceCommandType.SEARCH_VIDEO,it.groupValues[1].trim())) }
        Regex("(?i)^(?:search(?: the)? web for|search for|google)\\s+(.+)$").find(clean)?.let { return listOf(DeviceCommand(DeviceCommandType.SEARCH_WEB,it.groupValues[1].trim())) }
        val parts = splitCommands(clean)
        if (parts.isEmpty()) return null
        val parsed = parts.map { parseOne(it, installedAppNames) ?: return null }
        return parsed
    }


    /** Extracts an explicit song query; execution is deferred until the Live confirmation turn. */
    fun youtubeSongQuery(input: String): String? {
        val normalized = SpeechCommandNormalizer.normalizeCommand(input).trim().trimEnd('.', '!', '?')
        val match = Regex("(?i)^play\\s+(.+?)\\s+song$").matchEntire(normalized) ?: return null
        val query = match.groupValues[1].trim().trim('"', '\'')
        return query.takeIf { it.isNotBlank() && it.length <= 160 && it.lowercase() !in setOf("a", "the", "some") }
    }

    /** A spoken correction replaces the immediately preceding command; the resulting full chain is safety-checked again. */
    private fun applyCorrection(input:String):String {
        val marker=Regex("(?i)\\b(?:actually|i mean|i meant|no(?:,?\\s+instead)?|rather|correction|make that)\\b").findAll(input).lastOrNull()?:return input
        val correction=input.substring(marker.range.last+1).trim().trimStart(',',':','-')
        val prefix=splitCommands(input.substring(0,marker.range.first)).filterNot{it.equals("no",true)}
        val correctedParts=splitCommands(correction)
        if(correctedParts.isEmpty()||correctedParts.any{parseOne(it)==null})return input
        val kept=if(prefix.isEmpty())emptyList() else prefix.dropLast(1)
        return (kept+correctedParts).joinToString(" then ")
    }

    private fun splitCommands(input:String):List<String> = input.split(Regex("(?i)\\s*(?:\\band then\\b|\\bthen\\b|\\band\\s+(?=(?:scroll|move|swipe|go|open|tap|play|pause|stop|search|volume|mute|back|home|read|set|brightness|leave|close|exit|recents?)\\b)|\\bpanni\\b|பிறகு|அப்புறம்|[,;])\\s*"))
        .map{it.trim()}.filter{it.isNotEmpty()}

    private val knownApps = linkedMapOf(
        "youtube" to "YouTube", "you tube" to "YouTube", "utube" to "YouTube",
        "instagram" to "Instagram", "insta gram" to "Instagram", "insta" to "Instagram",
        "spotify" to "Spotify", "spot ify" to "Spotify", "chrome" to "Chrome",
        "meesho" to "Meesho", "mee sho" to "Meesho", "youtube studio" to "YouTube Studio", "yt studio" to "YouTube Studio",
        "whatsapp" to "WhatsApp", "whats app" to "WhatsApp", "telegram" to "Telegram",
        "facebook" to "Facebook", "gmail" to "Gmail", "capcut" to "CapCut",
        "maps" to "Maps", "google maps" to "Google Maps", "camera" to "Camera",
        "gallery" to "Gallery", "phone" to "Phone", "messages" to "Messages", "message" to "Messages",
        "settings" to "Settings", "calculator" to "Calculator"
    )

    private fun exactAppName(value: String, installedAppNames: Collection<String> = emptyList()): String? {
        val key = value.trim().lowercase().removeSuffix(" app").trim().replace(Regex("\\s+"), " ")
        knownApps[key]?.let { return it }
        return installedAppNames.firstOrNull { it.trim().lowercase().replace(Regex("\\s+"), " ") == key }?.trim()
    }

    private fun canonicalAppName(value: String, installedAppNames: Collection<String> = emptyList()): String? {
        val key = value.trim().lowercase().removeSuffix(" app").trim().replace(Regex("\\s+"), " ")
        exactAppName(value, installedAppNames)?.let { return it }
        val dynamic = installedAppNames.map { it.trim() }.filter { it.isNotEmpty() }
            .map { it to levenshtein(key, it.lowercase().replace(Regex("\\s+"), " ")) }
            .minByOrNull { it.second }
        if (dynamic != null && dynamic.second <= 1) return dynamic.first
        val nearest = knownApps.entries.map { it.key to levenshtein(key, it.key) }.minByOrNull { it.second } ?: return null
        return when {
            nearest.second <= 1 -> nearest.first.let { knownApps[it] }
            else -> null
        }
    }

    private fun dashboardAppRequest(input: String, installedAppNames: Collection<String>): String? {
        val value = input.trim()
        if (Regex("(?i)^read\\b").containsMatchIn(value)) return null
        val engagement = Regex("(?i)^(.+?)\\s+(?:engagement|engagement rate|tips|comments)\\s+(?:kaattu|kaatu|kattu|show|please|evvalo|evvalavu)$").matchEntire(value)
        if (engagement != null) return canonicalAppName(engagement.groupValues[1], installedAppNames) ?: engagement.groupValues[1]
        val suffix = "(?:\\s+(?:screen|show|kaattu|kaatu|kattu))?"
        val forMatch = Regex("(?i)^(?:(?:show|open|go to|navigate to)\\s+)?(?:the\\s+)?(?:dashboard|insights|analytics|statistics)\\s+(?:for|of)\\s+(.+?)$suffix$").matchEntire(value)
        val appFirst = Regex("(?i)^(?:(?:show|open|go to|navigate to)\\s+)?(.+?)\\s+(?:dashboard|insights|analytics|statistics)$suffix$").matchEntire(value)
        val requested = when {
            forMatch != null -> forMatch.groupValues[1].trim()
            appFirst != null -> appFirst.groupValues[1].trim()
            Regex("(?i)^(?:show|open|go to|navigate to)?\\s*(?:dashboard|insights|analytics|statistics)$suffix$").matches(value) -> ""
            else -> return null
        }.removeSuffix(" app").trim()
        if (requested.isBlank() || requested in setOf("this app", "current app", "indha app", "intha app", "this", "current")) return ""
        return canonicalAppName(requested, installedAppNames) ?: requested
    }

    private fun nearestAppSuggestion(value: String): String? = knownApps.entries
        .map { it.value to levenshtein(value.trim().lowercase().removeSuffix(" app"), it.key) }
        .minByOrNull { it.second }?.takeIf { it.second <= 2 }?.first

    private fun levenshtein(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 2) return 3
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1); current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            previous = current
        }
        return previous[b.length]
    }

    private fun parseOne(input: String, installedAppNames: Collection<String> = emptyList()): DeviceCommand? {
        val s = input.lowercase().trim().trimEnd('.', '!', '?')
        if (s in setOf("undo", "undo that", "undo it")) return DeviceCommand(DeviceCommandType.UNDO)
        if (s in setOf("stop scroll", "stop scrolling", "scroll stop")) return DeviceCommand(DeviceCommandType.STOP_SCROLL)
        if (s in setOf("stop", "cancel", "niruthu", "நிறுத்து")) return DeviceCommand(DeviceCommandType.STOP)
        if (s in setOf("back", "go back", "back po", "pinnaadi po", "திரும்பு")) return DeviceCommand(DeviceCommandType.BACK)
        if (s in setOf("home", "go home", "home ku po", "வீடு", "leave jarvis app", "close jarvis app", "close jarvis", "exit jarvis", "leave this app", "leave app", "exit app", "minimize app", "veliya po", "app vittu veliya po")) return DeviceCommand(DeviceCommandType.HOME)
        if (s in setOf("recents", "recent apps", "show recents", "recent")) return DeviceCommand(DeviceCommandType.RECENTS)
        if (s == "scroll") return DeviceCommand(DeviceCommandType.CLARIFY, "Scroll up-aa, down-aa?")
        if (s in setOf("scroll down", "scroll more", "more down", "down", "innum keezha", "konjam keezha", "கீழே")) return DeviceCommand(DeviceCommandType.SCROLL_DOWN)
        if (s in setOf("scroll up", "more up", "up", "konjam mela", "மேலே")) return DeviceCommand(DeviceCommandType.SCROLL_UP)
        if (s in setOf("move left", "swipe left", "left")) return DeviceCommand(DeviceCommandType.MOVE_LEFT)
        if (s in setOf("move right", "swipe right", "right")) return DeviceCommand(DeviceCommandType.MOVE_RIGHT)
        if (s in setOf("move up", "swipe up")) return DeviceCommand(DeviceCommandType.MOVE_UP)
        if (s in setOf("move down", "swipe down")) return DeviceCommand(DeviceCommandType.MOVE_DOWN)
        if (s in setOf("read screen", "what is on screen", "what is on this screen", "what do you see", "describe screen", "screen summary", "summarize screen", "screen la enna irukku", "screen la enna theriyudhu")) return DeviceCommand(DeviceCommandType.READ_SCREEN)
        if (s in setOf("read dashboard", "dashboard read", "read insights", "read instagram insights", "read analytics", "analytics read", "instagram dashboard", "show instagram dashboard", "instagram dashboard show", "instagram insights", "show dashboard")) return DeviceCommand(DeviceCommandType.READ_DASHBOARD)
        if (s in setOf("open app", "app open")) return DeviceCommand(DeviceCommandType.CLARIFY, "Endha app open pannanum?")
        if (s in setOf("editing", "edit", "edit video", "video editing")) return DeviceCommand(DeviceCommandType.CLARIFY, "CapCut open pannattuma?")
        if (s != "insta") exactAppName(s, installedAppNames)?.let { return DeviceCommand(DeviceCommandType.OPEN_APP, it) }
        if (s in setOf("play song", "song play", "youtube song play", "youtube la song play", "play song on youtube", "பாட்டு போடு", "பாடல் போடு")) return DeviceCommand(DeviceCommandType.CLARIFY, "எந்த பாட்டை தேடணும்?")
        if (s in setOf("search youtube", "youtube search", "search on youtube")) return DeviceCommand(DeviceCommandType.CLARIFY, "YouTube-ல் என்ன தேடணும்?")
        Regex("(?i)^(?:youtube\\s+search|search\\s+on\\s+youtube)\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.SEARCH_VIDEO, it.groupValues[1].trim()) }
        if (s in setOf("volume up", "increase volume", "sound up", "saththam athigama")) return DeviceCommand(DeviceCommandType.VOLUME_UP)
        if (s in setOf("volume down", "decrease volume", "sound down", "saththam kammi")) return DeviceCommand(DeviceCommandType.VOLUME_DOWN)
        if (s in setOf("mute", "mute volume", "silent")) return DeviceCommand(DeviceCommandType.MUTE)
        if (s in setOf("stop music", "pause music", "pause", "pause it", "stop it", "music pause")) return DeviceCommand(DeviceCommandType.PAUSE_MEDIA)
        if (s in setOf("play", "play that", "play it", "adha play pannu", "and play", "play last") || Regex("(?i)^(?:indha|andha|this|that).*?(?:song|paattu).*play.*$").matches(s)) return DeviceCommand(DeviceCommandType.PLAY_LAST)
        if (s in setOf("open something and play", "open something play", "play something", "play music")) return DeviceCommand(DeviceCommandType.OPEN_AND_PLAY)
        if (s == "tap that" || s == "tap it") return DeviceCommand(DeviceCommandType.TAP, "")
        Regex("(?i)^tap\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.TAP, it.groupValues[1].trim()) }
        if (s in setOf("type", "type pannu", "டைப்")) return DeviceCommand(DeviceCommandType.CLARIFY, "Enna text type pannanum?")
        Regex("(?i)^type(?:\\s+pannu)?\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.TYPE_TEXT, it.groupValues[1].trim()) }
        Regex("(?i)^(?:set )?brightness(?: to)?\\s+([0-9]{1,3})%?$|^brightness\\s+([0-9]{1,3})%?$").find(input)?.let {
            val value = (it.groupValues[1].ifBlank { it.groupValues[2] }.toIntOrNull() ?: return null).coerceIn(0, 100)
            return DeviceCommand(DeviceCommandType.BRIGHTNESS, value.toString())
        }
        // Specific media-search intents must precede the generic SEARCH_WEB fallback.
        Regex("(?i)^search (?:and play )?(?:a )?video(?: for)?\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.SEARCH_VIDEO, it.groupValues[1].trim()) }
        Regex("(?i)^(?:video|youtube) search\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.SEARCH_VIDEO, it.groupValues[1].trim()) }
        Regex("(?i)^youtube(?:-la| la) search\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.SEARCH_VIDEO, it.groupValues[1].trim()) }
        Regex("(?i)^(?:youtube\\s+search|search\\s+on\\s+youtube)\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.SEARCH_VIDEO, it.groupValues[1].trim()) }
        Regex("(?i)^play video\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.SEARCH_VIDEO, it.groupValues[1].trim()) }
        Regex("(?i)^(?:search(?: the)? web for|search for|google)\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.SEARCH_WEB, it.groupValues[1].trim()) }
        Regex("(?i)^search\\s+(.+)$").find(input)?.let { return DeviceCommand(DeviceCommandType.SEARCH_WEB, it.groupValues[1].trim()) }
        Regex("(?i)^play\\s+(.+)$").find(input)?.let {
            val query = it.groupValues[1].trim()
            if (query in setOf("that", "it", "last", "this")) return DeviceCommand(DeviceCommandType.PLAY_LAST)
            if (query in setOf("music", "something")) return DeviceCommand(DeviceCommandType.OPEN_AND_PLAY)
            return DeviceCommand(DeviceCommandType.SEARCH_MUSIC, query)
        }
        Regex("(?i)^open (?:app )?(.+)$").find(input)?.let {
            val requested = it.groupValues[1].trim().removeSuffix(" app")
            if (requested.isBlank() || requested in setOf("something","anything")) return null
            canonicalAppName(requested, installedAppNames)?.let { app -> return DeviceCommand(DeviceCommandType.OPEN_APP, app) }
            val suggestion = nearestAppSuggestion(requested)
            return DeviceCommand(DeviceCommandType.CLARIFY, suggestion?.let { "$it open pannattuma?" } ?: "I couldn't confidently identify '$requested'. Which app should I open?")
        }
        Regex("(?i)^(.+)\\s+open$").find(input)?.let { match ->
            val requested = match.groupValues[1].trim()
            canonicalAppName(requested, installedAppNames)?.let { return DeviceCommand(DeviceCommandType.OPEN_APP, it) }
            val suggestion = nearestAppSuggestion(requested)
            return DeviceCommand(DeviceCommandType.CLARIFY, suggestion?.let { "$it open pannattuma?" } ?: "I couldn't confidently identify '$requested'. Which app should I open?")
        }
        return null
    }
}
