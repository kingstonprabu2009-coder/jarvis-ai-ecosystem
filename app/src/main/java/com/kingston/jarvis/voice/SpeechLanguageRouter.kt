package com.kingston.jarvis.voice

/** Splits speech-only text into Tamil and English runs while leaving UI subtitles untouched. */
data class SpeechSegment(val tamil: Boolean, val text: String)

object SpeechLanguageRouter {
    private val tokenPattern = Regex("[\\p{L}\\p{M}]+(?:[-'][\\p{L}\\p{M}]+)*|[0-9][0-9,]*(?:\\.[0-9]+)?|[.,!?;:]+")
    private val tamilSuffixes = mapOf("ku" to "க்கு", "kku" to "க்கு", "la" to "ல", "le" to "ல", "oda" to "ஓட", "udaiya" to "உடைய", "um" to "உம்", "ah" to "ஆ", "na" to "னா", "dhaan" to "தான்", "than" to "தான்", "kka" to "க்க")
    private val acronyms = mapOf("AI" to "A I", "API" to "A P I", "CPU" to "C P U", "GPU" to "G P U", "URL" to "U R L", "USB" to "U S B", "OTP" to "O T P", "SMS" to "S M S", "WiFi" to "Wi Fi", "RAM" to "R A M", "GB" to "G B", "MB" to "M B", "PDF" to "P D F", "APK" to "A P K", "HTTP" to "H T T P", "HTTPS" to "H T T P S")

    fun split(input: String): List<SpeechSegment> {
        var text = input
            .replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]|\\{[^}]*\\}"), " ")
            .replace(Regex("https?://\\S+|www\\.\\S+"), " ")
            .replace("₹", " rupees ")
            .replace(Regex("([0-9][0-9,]*)%"), "$1 percent")
            .replace(Regex("\\b([0-9]{1,2}):([0-9]{2})\\b"), "$1 $2")
        acronyms.forEach { (key, spoken) -> text = text.replace(Regex("\\b${Regex.escape(key)}\\b"), spoken) }
        // Emoji, control symbols and markup are not spoken; punctuation is retained for prosody.
        text = text.replace(Regex("[^\\p{L}\\p{M}0-9, .!?;:'’\\-]"), " ")
        val raw = tokenPattern.findAll(text).map { it.value }.toList()
        val result = mutableListOf<SpeechSegment>()
        var previousTamil = false
        raw.forEach { token ->
            if (token.all { it in ".,!?:;" }) {
                if (result.isNotEmpty()) {
                    val last = result.removeAt(result.lastIndex)
                    result += last.copy(text = last.text.trimEnd() + token)
                }
                return@forEach
            }
            val parts = token.split('-').filter { it.isNotBlank() }
            parts.forEachIndexed { index, part ->
                val tamilScript = part.any { it in '\u0B80'..'\u0BFF' }
                val tamilRoman = TamilSpeechText.isTamilTransliteration(part)
                val suffix = index > 0 && tamilSuffixes.containsKey(part.lowercase())
                val isNumber = part.firstOrNull()?.isDigit() == true
                val tamil = tamilScript || tamilRoman || suffix || (isNumber && previousTamil)
                val spoken = when {
                    tamilScript -> part
                    tamilRoman -> TamilSpeechText.toTamilToken(part)
                    suffix -> tamilSuffixes.getValue(part.lowercase())
                    isNumber -> numberWords(part, tamil)
                    else -> part
                }
                append(result, tamil, spoken)
                previousTamil = tamil
            }
        }
        return result.filter { it.text.isNotBlank() }
    }

    private fun append(out: MutableList<SpeechSegment>, tamil: Boolean, word: String) {
        if (out.isNotEmpty() && out.last().tamil == tamil) {
            val last = out.removeAt(out.lastIndex)
            out += last.copy(text = last.text + " " + word)
        } else out += SpeechSegment(tamil, word)
    }

    private fun numberWords(raw: String, tamil: Boolean): String {
        val value = raw.replace(",", "").toLongOrNull() ?: return raw
        if (tamil) return TamilSpeechText.forSpeech(value.toString())
        val small = arrayOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
        val tens = arrayOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
        fun underThousand(n: Long): String = when {
            n < 20 -> small[n.toInt()]
            n < 100 -> tens[(n / 10).toInt()] + if (n % 10 == 0L) "" else " " + small[(n % 10).toInt()]
            else -> small[(n / 100).toInt()] + " hundred" + if (n % 100 == 0L) "" else " " + underThousand(n % 100)
        }
        return when {
            value < 1000 -> underThousand(value)
            value < 1_000_000 -> underThousand(value / 1000) + " thousand" + if (value % 1000 == 0L) "" else " " + underThousand(value % 1000)
            else -> value.toString().map { small[it.digitToInt()] }.joinToString(" ")
        }
    }
}
