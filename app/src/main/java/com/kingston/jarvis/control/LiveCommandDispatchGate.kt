package com.kingston.jarvis.control

/** De-duplicates one utterance arriving through both transcription and model tool-call paths.
 * Separate identical utterances remain separate commands.
 */
class LiveCommandDispatchGate(
    private val windowMs: Long = 6_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private enum class Source { TRANSCRIPT, TOOL_CALL }
    private data class Entry(val key: String, val source: Source, val atMs: Long)
    private val pending = mutableListOf<Entry>()

    @Synchronized
    fun acceptTranscript(command: String): Boolean = accept(command, Source.TRANSCRIPT)

    @Synchronized
    fun acceptToolCall(command: String): Boolean = accept(command, Source.TOOL_CALL)

    private fun accept(command: String, source: Source): Boolean {
        val key = canonicalKey(command)
        if (key.isBlank()) return true
        val now = clockMs()
        pending.removeAll { now - it.atMs > windowMs || now < it.atMs }
        val counterpart = pending.indexOfFirst { it.key == key && it.source != source }
        if (counterpart >= 0) {
            pending.removeAt(counterpart)
            return false
        }
        pending += Entry(key, source, now)
        while (pending.size > 64) pending.removeAt(0)
        return true
    }

    private fun canonicalKey(input: String): String {
        ChainedVoiceCommandPlanner.plan(input)?.let { plan ->
            return "CHAIN:" + plan.app.lowercase() + ":" + plan.query.lowercase().trim()
        }
        val commands = DeviceCommandParser.parse(input)
        if (commands?.any { it.type == DeviceCommandType.CONFIRM_REQUIRED } == true) {
            return SpeechCommandNormalizer.normalizeCommand(input).lowercase().trim()
                .replace(Regex("\\s+"), " ")
        }
        if (!commands.isNullOrEmpty()) {
            return commands.joinToString("|") { command ->
                command.type.name + ":" + command.value.trim().lowercase().replace(Regex("\\s+"), " ")
            }
        }
        return SpeechCommandNormalizer.normalizeCommand(input)
            .lowercase().trim().replace(Regex("\\s+"), " ")
    }
}
