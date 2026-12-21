package com.kingston.jarvis.media

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Strict, local-only SRT codec for the existing clip-local TimedCaption model. */
object SubtitleSrtCodec {
    const val MAX_FILE_CHARS = 500_000
    const val MAX_FILE_BYTES = 512_000
    const val MAX_CUES = 500
    const val MAX_TEXT_CHARS = 500
    const val MAX_DURATION_MS = 4L * 60L * 60L * 1000L

    private val timestampPattern = Regex("^(?:(\\d{2}):)?(\\d{2}):(\\d{2})[,.](\\d{3})$")
    private val markupPattern = Regex("<[^>]{0,200}>")
    private val controlPattern = Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]")

    fun readUtf8Bounded(input: InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8_192)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= MAX_FILE_BYTES) { "SRT file exceeds 500 KB byte limit." }
            output.write(buffer, 0, count)
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return decoder.decode(ByteBuffer.wrap(output.toByteArray())).toString()
    }

    fun parse(raw: String): List<TimedCaption> {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_FILE_BYTES) { "SRT file exceeds 500 KB byte limit." }
        require(raw.length <= MAX_FILE_CHARS) { "SRT file exceeds 500 KB text limit." }
        val normalized = raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').trim()
        require(normalized.isNotBlank()) { "SRT file is empty." }
        val blocks = normalized.split(Regex("\\n\\s*\\n+")).filter { it.isNotBlank() }
        require(blocks.size in 1..MAX_CUES) { "SRT must contain 1 to $MAX_CUES subtitle cues." }
        return blocks.map { block ->
            val lines = block.lines().map(String::trim)
            val timingIndex = lines.indexOfFirst { it.contains("-->") }
            require(timingIndex >= 0) { "SRT cue is missing a timestamp line." }
            val timing = lines[timingIndex].split("-->", limit = 2)
            require(timing.size == 2) { "SRT timestamp line is invalid." }
            val startMs = parseTimestamp(timing[0].trim().substringBefore(' '))
            val endMs = parseTimestamp(timing[1].trim().substringBefore(' '))
            require(endMs > startMs) { "SRT cue end must be after its start." }
            require(endMs <= MAX_DURATION_MS) { "SRT cue exceeds the four-hour timeline limit." }
            val text = sanitizeText(lines.drop(timingIndex + 1))
            require(text.isNotBlank()) { "SRT cue text is empty." }
            require(text.length <= MAX_TEXT_CHARS) { "SRT cue text exceeds $MAX_TEXT_CHARS characters." }
            TimedCaption(text = text, startMs = startMs, endMs = endMs, animation = "FADE")
        }.sortedBy { it.startMs }
    }

    fun encode(captions: List<TimedCaption>): String {
        require(captions.isNotEmpty()) { "Selected clip has no timed captions to export." }
        require(captions.size <= MAX_CUES) { "Cannot export more than $MAX_CUES subtitle cues." }
        val ordered = captions.sortedBy { it.startMs }
        require(ordered.all { it.startMs >= 0L && it.endMs > it.startMs && it.endMs <= MAX_DURATION_MS && it.text.isNotBlank() && it.text.length <= MAX_TEXT_CHARS }) {
            "Caption timeline contains invalid timestamps or text."
        }
        return ordered.mapIndexed { index, caption ->
            "${index + 1}\n${formatTimestamp(caption.startMs)} --> ${formatTimestamp(caption.endMs)}\n${sanitizeText(caption.text.lines())}"
        }.joinToString("\n\n", postfix = if (ordered.isEmpty()) "" else "\n")
    }

    fun merge(existing: List<TimedCaption>, imported: List<TimedCaption>): List<TimedCaption> {
        val merged = (existing + imported)
            .distinctBy { "${it.startMs}|${it.endMs}|${it.text.trim().lowercase()}" }
            .sortedBy { it.startMs }
        require(merged.size <= MAX_CUES) { "Merged subtitle track exceeds $MAX_CUES cues." }
        require(merged.all { it.startMs >= 0L && it.endMs > it.startMs && it.endMs <= MAX_DURATION_MS && it.text.isNotBlank() && it.text.length <= MAX_TEXT_CHARS }) {
            "Merged subtitle track contains invalid cues."
        }
        return merged
    }

    private fun parseTimestamp(value: String): Long {
        val match = timestampPattern.matchEntire(value) ?: throw IllegalArgumentException("Invalid SRT timestamp: $value")
        val hours = match.groupValues[1].takeIf { it.isNotBlank() }?.toLong() ?: 0L
        val minutes = match.groupValues[2].toLong()
        val seconds = match.groupValues[3].toLong()
        val millis = match.groupValues[4].toLong()
        require(minutes in 0..59 && seconds in 0..59 && millis in 0..999) { "SRT timestamp component is out of range." }
        val total = (((hours * 60L + minutes) * 60L + seconds) * 1000L) + millis
        require(total <= MAX_DURATION_MS) { "SRT timestamp exceeds the four-hour timeline limit." }
        return total
    }

    private fun formatTimestamp(valueMs: Long): String {
        val safe = valueMs.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe / 60_000L) % 60L
        val seconds = (safe / 1_000L) % 60L
        val millis = safe % 1_000L
        return "%02d:%02d:%02d,%03d".format(java.util.Locale.US, hours, minutes, seconds, millis)
    }

    private fun sanitizeText(lines: List<String>): String = lines
        .joinToString("\n")
        .replace(markupPattern, " ")
        .replace(controlPattern, " ")
        .lines()
        .map { it.replace(Regex("[ \\t]+"), " ").trim() }
        .filter { it.isNotBlank() }
        .joinToString("\n")
        .trim()
}
