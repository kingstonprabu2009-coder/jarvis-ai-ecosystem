package com.kingston.jarvis.voice

/** Keeps display/subtitle text untouched and prepares a clean, Tamil-script TTS-only string. */
object TamilSpeechText {
    private val tamilWords = mapOf(
        "naan" to "நான்", "nan" to "நான்", "na" to "நான்", "nee" to "நீ", "neenga" to "நீங்கள்",
        "neengal" to "நீங்கள்", "unga" to "உங்க", "ungal" to "உங்கள்", "en" to "என்", "enna" to "என்ன",
        "ennaku" to "எனக்கு", "enakku" to "எனக்கு", "epdi" to "எப்படி", "eppadi" to "எப்படி",
        "iruka" to "இருக்கா", "irukku" to "இருக்கு", "irukken" to "இருக்கேன்", "irukkinga" to "இருக்கீங்க",
        "irukinga" to "இருக்கீங்க", "sollu" to "சொல்லு", "solu" to "சொல்லு", "sollunga" to "சொல்லுங்க",
        "sollunga" to "சொல்லுங்க", "solli" to "சொல்லி", "venum" to "வேணும்", "vendam" to "வேண்டாம்",
        "pannu" to "பண்ணு", "pannunga" to "பண்ணுங்க", "pannuren" to "பண்ணுறேன்", "panren" to "பண்றேன்",
        "seri" to "சரி", "sari" to "சரி", "aama" to "ஆமா", "ama" to "ஆமா", "illa" to "இல்ல",
        "illai" to "இல்லை", "romba" to "ரொம்ப", "konjam" to "கொஞ்சம்", "ippo" to "இப்போ",
        "ippa" to "இப்ப", "innaiku" to "இன்னைக்கு", "indru" to "இன்று", "naalaiku" to "நாளைக்கு",
        "nalai" to "நாளை", "inga" to "இங்க", "inge" to "இங்கே", "anga" to "அங்க", "ange" to "அங்கே",
        "vandhu" to "வந்து", "vanthu" to "வந்து", "poga" to "போக", "po" to "போ", "paaru" to "பாரு",
        "parunga" to "பாருங்க", "nalla" to "நல்ல", "nallaa" to "நல்லா", "irundha" to "இருந்தா",
        "irundhu" to "இருந்து", "aachu" to "ஆச்சு", "mudiyum" to "முடியும்", "mudiyala" to "முடியல",
        "yen" to "ஏன்", "edhu" to "எது", "ethu" to "எது", "yaaru" to "யாரு", "eppo" to "எப்போ",
        "evlo" to "எவ்வளவு", "evalavu" to "எவ்வளவு", "unakku" to "உனக்கு", "ungalukku" to "உங்களுக்கு",
        "thanni" to "தண்ணி", "saapdu" to "சாப்பிடு", "sapdu" to "சாப்பிடு", "saapten" to "சாப்பிட்டேன்",
        "nandri" to "நன்றி", "vanakkam" to "வணக்கம்", "kadha" to "கதை", "pesu" to "பேசு",
        "pesunga" to "பேசுங்க", "kelu" to "கேளு", "kettu" to "கேட்டு", "theriyum" to "தெரியும்",
        "theriyala" to "தெரியல", "puriyala" to "புரியல", "puriyuthu" to "புரியுது", "puriyudhu" to "புரியுது", "idhu" to "இது", "ithu" to "இது", "panra" to "பண்ற", "pannalam" to "பண்ணலாம்"
    )

    /** Corrects the common Tamil ASR rendering of the product name before commands/history are handled. */
    fun normalizeAsrTranscript(input:String):String = com.kingston.jarvis.control.SpeechCommandNormalizer.correctForDisplay(input)

    /** Public token helpers for the multilingual router; display/subtitle text is never modified. */
    fun isTamilTransliteration(token: String): Boolean = tamilWords.containsKey(token.lowercase().trim()) || VoiceLexiconData.thunglishWords().containsKey(token.lowercase().trim())
    fun toTamilToken(token: String): String = tamilWords[token.lowercase().trim()] ?: VoiceLexiconData.thunglishWords()[token.lowercase().trim()] ?: token

    // Explicit readings for names and technical terms commonly spoken by JARVIS.
    // Unknown words are not silently guessed; extend this reviewed lexicon from pronunciation tests.
    private val englishPronunciationOverrides = mapOf(
        "kingston" to "கிங்ஸ்டன்", "uses" to "யூசஸ்", "on" to "ஆன்", "piper" to "பைப்பர்", "rasa" to "ரசா",
        "chatgpt" to "சாட்ஜிபிடி", "openai" to "ஓபன் ஏ ஐ", "cloudflare" to "கிளவுட்ஃப்ளேர்",
        "github" to "கிட்ஹப்", "termux" to "டெர்மக்ஸ்", "poco" to "போகோ",
        "xiaomi" to "சியோமி", "meesho" to "மீஷோ", "youtube" to "யூடியூப்",
        "sketchware" to "ஸ்கெட்ச்வேர்", "gemini" to "ஜெமினி", "kling" to "க்ளிங்",
        "jarvis" to "ஜார்விஸ்", "android" to "ஆண்ட்ராய்டு", "whatsapp" to "வாட்ஸ்அப்",
        "google" to "கூகுள்", "sherpa" to "ஷெர்பா", "onnx" to "ஓ என் என் எக்ஸ்",
        "neuron" to "நியூரான்", "worker" to "வொர்க்கர்", "emulator" to "எமுலேட்டர்",
        "accessibility" to "அக்செசிபிலிட்டி", "notification" to "நோட்டிஃபிகேஷன்",
        "streaming" to "ஸ்ட்ரீமிங்", "latency" to "லேட்டன்சி", "benchmark" to "பெஞ்ச்மார்க்",
        "multilingual" to "மல்டிலிங்குவல்", "workspace" to "வொர்க்ஸ்பேஸ்", "api" to "ஏ பி ஐ",
        "https" to "எச் டி டி பி எஸ்", "http" to "எச் டி டி பி", "wifi" to "வைஃபை",
        "gpu" to "ஜி பி யூ", "cpu" to "சி பி யூ", "apk" to "ஏ பி கே",
        "sha256" to "எஸ் எச் ஏ இருநூற்று ஐம்பத்தாறு"
    )

    private val englishWords = mapOf(
        "hello" to "ஹலோ", "hi" to "ஹாய்", "hey" to "ஹேய்", "how" to "ஹவ்", "are" to "ஆர்", "you" to "யூ",
        "good" to "குட்", "morning" to "மார்னிங்", "afternoon" to "ஆஃப்டர்நூன்", "evening" to "ஈவ்னிங்",
        "night" to "நைட்", "please" to "ப்ளீஸ்", "thank" to "தேங்க்", "thanks" to "தேங்க்ஸ்",
        "welcome" to "வெல்கம்", "jarvis" to "ஜார்விஸ்", "cloud" to "கிளவுட்", "brain" to "பிரெயின்",
        "voice" to "வாய்ஸ்", "start" to "ஸ்டார்ட்", "stop" to "ஸ்டாப்", "listen" to "லிசன்",
        "listening" to "லிசனிங்", "speak" to "ஸ்பீக்", "speaking" to "ஸ்பீக்கிங்", "reply" to "ரிப்ளை",
        "answer" to "ஆன்சர்", "help" to "ஹெல்ப்", "internet" to "இன்டர்நெட்", "network" to "நெட்வொர்க்",
        "error" to "எரர்", "today" to "டுடே", "tomorrow" to "டுமாரோ", "yes" to "யெஸ்", "no" to "நோ",
        "okay" to "ஓகே", "ok" to "ஓகே", "what" to "வாட்", "need" to "நீட்", "name" to "நேம்",
        "my" to "மை", "is" to "இஸ்", "your" to "யோர்", "i" to "ஐ", "can" to "கேன்", "do" to "டூ",
        "this" to "திஸ்", "that" to "தாட்", "time" to "டைம்", "number" to "நம்பர்", "price" to "பிரைஸ்",
        "rupees" to "ரூபீஸ்", "app" to "ஆப்", "phone" to "ஃபோன்", "computer" to "கம்ப்யூட்டர்",
        "settings" to "செட்டிங்ஸ்", "message" to "மெசேஜ்", "send" to "செண்ட்", "ai" to "ஏ ஐ",
        "api" to "ஏ பி ஐ", "url" to "யூ ஆர் எல்", "cpu" to "சி பி யூ", "wifi" to "வைஃபை",
        "google" to "கூகுள்", "whatsapp" to "வாட்ஸ்அப்", "android" to "ஆண்ட்ராய்டு", "offline" to "ஆஃப்லைன்",
        "online" to "ஆன்லைன்", "free" to "ஃப்ரீ", "limit" to "லிமிட்", "daily" to "டெய்லி", "update" to "அப்டேட்", "at" to "அட்", "costs" to "காஸ்ட்ஸ்", "cost" to "காஸ்ட்", "the" to "தி", "and" to "அண்ட்", "for" to "ஃபார்", "from" to "ஃப்ரம்", "with" to "வித்", "will" to "வில்", "not" to "நாட்", "please" to "ப்ளீஸ்", "okay" to "ஓகே", "can" to "கேன்", "tell" to "டெல்", "me" to "மீ", "about" to "அபௌட்", "weather" to "வெதர்", "news" to "நியூஸ்", "music" to "மியூசிக்", "video" to "வீடியோ", "photo" to "ஃபோட்டோ", "file" to "ஃபைல்", "download" to "டவுன்லோட்", "upload" to "அப்லோட்", "connected" to "கனெக்டட்", "connection" to "கனெக்ஷன்", "working" to "வொர்க்கிங்", "ready" to "ரெடி", "done" to "டன்", "failed" to "ஃபெயில்ட்", "success" to "சக்சஸ்", "have" to "ஹேவ்", "a" to "அ", "now" to "நவ்", "request" to "ரிக்வெஸ்ட்", "complete" to "கம்ப்ளீட்", "see" to "சீ", "meet" to "மீட்", "ah" to "ஆ", "have" to "ஹேவ்"
    )

    private val smallNumbers = arrayOf("பூஜ்ஜியம்", "ஒன்று", "இரண்டு", "மூன்று", "நான்கு", "ஐந்து", "ஆறு", "ஏழு", "எட்டு", "ஒன்பது")
    private val tens = arrayOf("", "பத்து", "இருபது", "முப்பது", "நாற்பது", "ஐம்பது", "அறுபது", "எழுபது", "எண்பது", "தொண்ணூறு")
    private val teens = arrayOf("பத்து", "பதினொன்று", "பன்னிரண்டு", "பதின்மூன்று", "பதினான்கு", "பதினைந்து", "பதினாறு", "பதினேழு", "பதினெட்டு", "பத்தொன்பது")
    private val units = arrayOf("", "ஒன்று", "இரண்டு", "மூன்று", "நான்கு", "ஐந்து", "ஆறு", "ஏழு", "எட்டு", "ஒன்பது")

    fun forSpeech(input: String): String {
        var text = input
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\[[^\\]]*\\]"), " ")
            .replace(Regex("\\{[^}]*\\}"), " ")
            .replace(Regex("https?://\\S+|www\\.\\S+"), " ")
            .replace(Regex("[\\uD800-\\uDBFF][\\uDC00-\\uDFFF]"), " ")
        text = text.replace(Regex("₹\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")) {
            val amount = it.groupValues[1].replace(",", "").split(".")
            val rupees = numberWords(amount[0].toLongOrNull() ?: 0L)
            if (amount.size == 2) "$rupees ரூபாய் ${numberWords(amount[1].toLongOrNull() ?: 0L)} பைசா" else "$rupees ரூபாய்"
        }
        text = text.replace(Regex("\\b([0-9]{1,2}):([0-9]{2})\\b")) { "${numberWords(it.groupValues[1].toLong())} மணி ${numberWords(it.groupValues[2].toLong())}" }
        text = text.replace(Regex("\\b([0-9]+)%")) { "${numberWords(it.groupValues[1].toLong())} சதவீதம்" }
        text = text.replace(Regex("\\b([0-9]+)\\.([0-9]+)\\b")) { "${numberWords(it.groupValues[1].toLong())} புள்ளி ${numberWords(it.groupValues[2].toLong())}" }
        text = text.replace(Regex("\\b[0-9]+\\b")) { numberWords(it.value.toLongOrNull() ?: 0L) }
        text = text.replace(Regex("\\bJARVIS\\b"), "ஜார்விஸ்").replace(Regex("\\bOK\\b"), "ஓகே")
        text = text.replace(Regex("\\b[A-Z]{2,5}\\b")) { token ->
            val key = token.value.lowercase()
            englishPronunciationOverrides[key] ?: VoiceLexiconData.englishPronunciations()[key] ?: VoiceLexiconData.appNames()[key] ?: englishWords[key] ?: run {
                val letters = mapOf('A' to "ஏ", 'B' to "பி", 'C' to "சி", 'D' to "டி", 'E' to "ஈ", 'F' to "எஃப்", 'G' to "ஜி", 'H' to "எச்", 'I' to "ஐ", 'J' to "ஜே", 'K' to "கே", 'L' to "எல்", 'M' to "எம்", 'N' to "என்", 'O' to "ஓ", 'P' to "பி", 'Q' to "க்யூ", 'R' to "ஆர்", 'S' to "எஸ்", 'T' to "டி", 'U' to "யூ", 'V' to "வி", 'W' to "டபிள்யூ", 'X' to "எக்ஸ்", 'Y' to "வை", 'Z' to "ஸெட்")
                token.value.mapNotNull { letters[it] }.joinToString(" ")
            }
        }
        text = text.replace(Regex("[^\\p{L}\\p{M}\\s.,!?;:]"), " ")
        text = text.split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ") { token ->
            val key = token.lowercase().trim('.', ',', '!', '?', ';', ':', '\'', '’', '/')
            val mapped = tamilWords[key] ?: VoiceLexiconData.thunglishWords()[key] ?: englishPronunciationOverrides[key] ?: VoiceLexiconData.englishPronunciations()[key] ?: VoiceLexiconData.appNames()[key] ?: englishWords[key]
            if (mapped == null) token else token.replace(Regex("^[.,!?;:'’/]+|[.,!?;:'’/]+$"), "")
                .let { mapped + token.takeLastWhile { c -> c in ".,!?:;/'’" } }
        }.replace(Regex("\\s+([.,!?;:])"), "$1").trim()
        return text
    }

    private fun numberWords(value: Long): String {
        if (value < 0) return "மைனஸ் ${numberWords(-value)}"
        if (value < 10) return smallNumbers[value.toInt()]
        if (value < 20) return teens[(value - 10).toInt()]
        if (value < 100) {
            val ten = value / 10
            val unit = value % 10
            return if (unit == 0L) tens[ten.toInt()] else "${tens[ten.toInt()]} ${units[unit.toInt()]}"
        }
        if (value < 1000) {
            val hundred = when (value / 100) { 1L -> "நூறு"; 2L -> "இருநூறு"; 3L -> "முந்நூறு"; 4L -> "நானூறு"; 5L -> "ஐநூறு"; 6L -> "அறுநூறு"; 7L -> "எழுநூறு"; 8L -> "எண்ணூறு"; else -> "ஒன்பதுநூறு" }
            return hundred + if (value % 100 == 0L) "" else " ${numberWords(value % 100)}"
        }
        if (value < 100000) return "${numberWords(value / 1000)} ஆயிரம்" + if (value % 1000 == 0L) "" else " ${numberWords(value % 1000)}"
        if (value < 10000000) return "${numberWords(value / 100000)} லட்சம்" + if (value % 100000 == 0L) "" else " ${numberWords(value % 100000)}"
        return value.toString().mapNotNull { it.digitToIntOrNull()?.let { digit -> smallNumbers[digit] } }.joinToString(" ")
    }
}
