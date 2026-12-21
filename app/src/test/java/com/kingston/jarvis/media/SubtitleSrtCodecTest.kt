package com.kingston.jarvis.media

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleSrtCodecTest {
    @Test
    fun parsesNumberedAndUnnumberedCuesWithCommaOrDotMilliseconds() {
        val raw = """1
00:00:01,250 --> 00:00:02,500
First caption

00:00:03.000 --> 00:00:04.125
Second caption"""
        val parsed = SubtitleSrtCodec.parse(raw)
        assertEquals(2, parsed.size)
        assertEquals(1_250L, parsed[0].startMs)
        assertEquals(2_500L, parsed[0].endMs)
        assertEquals(3_000L, parsed[1].startMs)
        assertEquals("Second caption", parsed[1].text)
    }

    @Test
    fun stripsMarkupAndControlCharactersAsPlainText() {
        val raw = "1\n00:00:00,000 --> 00:00:01,000\n<b>Hello</b>" + '\u0000' + " world"
        val parsed = SubtitleSrtCodec.parse(raw)
        assertEquals("Hello world", parsed.single().text)
    }

    @Test
    fun rejectsInvalidOrNonIncreasingTimestampsAndEmptyCueText() {
        assertThrows(IllegalArgumentException::class.java) {
            SubtitleSrtCodec.parse("""1
00:00:02,000 --> 00:00:01,000
Backwards""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SubtitleSrtCodec.parse("""1
00:00:00,000 --> 00:00:01,000
""")
        }
        assertThrows(IllegalArgumentException::class.java) {
            SubtitleSrtCodec.parse("""1
00:90:00,000 --> 00:90:01,000
Bad time""")
        }
    }

    @Test
    fun enforcesFileCueAndCueTextLimits() {
        assertThrows(IllegalArgumentException::class.java) {
            SubtitleSrtCodec.parse("x".repeat(SubtitleSrtCodec.MAX_FILE_BYTES + 1))
        }
        val longText = "x".repeat(SubtitleSrtCodec.MAX_TEXT_CHARS + 1)
        assertThrows(IllegalArgumentException::class.java) {
            SubtitleSrtCodec.parse("""1
00:00:00,000 --> 00:00:01,000
$longText""")
        }
        val tooMany = (1..(SubtitleSrtCodec.MAX_CUES + 1)).joinToString("\n\n") { index ->
            "$index\n00:00:00,000 --> 00:00:01,000\nCue $index"
        }
        assertThrows(IllegalArgumentException::class.java) { SubtitleSrtCodec.parse(tooMany) }
    }

    @Test
    fun boundedStreamReadRejectsInvalidUtf8() {
        assertThrows(Exception::class.java) {
            SubtitleSrtCodec.readUtf8Bounded(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28)))
        }
    }

    @Test
    fun boundedStreamReadStopsBeforeOversizedFileIsLoaded() {
        val bytes = ByteArray(SubtitleSrtCodec.MAX_FILE_BYTES + 1) { 'x'.code.toByte() }
        assertThrows(IllegalArgumentException::class.java) {
            SubtitleSrtCodec.readUtf8Bounded(ByteArrayInputStream(bytes))
        }
    }

    @Test
    fun encodeAndParseRoundTripClipLocalCaptions() {
        val captions = listOf(
            TimedCaption("Tamil caption", 0L, 1_250L),
            TimedCaption("Second line", 2_000L, 3_500L),
        )
        val encoded = SubtitleSrtCodec.encode(captions)
        val parsed = SubtitleSrtCodec.parse(encoded)
        assertEquals(captions.map { it.text to (it.startMs to it.endMs) }, parsed.map { it.text to (it.startMs to it.endMs) })
        assertTrue(encoded.contains("00:00:00,000 --> 00:00:01,250"))
    }

    @Test
    fun mergePreservesExistingAndDeduplicatesImportedCues() {
        val existing = TimedCaption("Hello", 0L, 1_000L)
        val duplicate = TimedCaption("hello", 0L, 1_000L)
        val newCaption = TimedCaption("Next", 1_000L, 2_000L)
        val merged = SubtitleSrtCodec.merge(listOf(existing), listOf(duplicate, newCaption))
        assertEquals(2, merged.size)
        assertEquals(listOf("Hello", "Next"), merged.map { it.text })
    }

    @Test
    fun emptyExportIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { SubtitleSrtCodec.encode(emptyList()) }
    }
}
