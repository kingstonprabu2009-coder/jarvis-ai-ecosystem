package com.kingston.jarvis.media

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioTrackPlannerTest {
    private fun track(name: String, gain: Float = 1f, muted: Boolean = false, soloed: Boolean = false) =
        AudioTrack(name, emptyList(), gain, muted = muted, soloed = soloed)

    @Test
    fun noSoloRendersEveryUnmutedTrack() {
        val tracks = listOf(track("music"), track("voice"), track("sfx", muted = true))
        assertEquals(listOf("music", "voice"), AudioTrackPlanner.audibleTracks(tracks).map { it.name })
    }

    @Test
    fun soloIsAdditiveAcrossMultipleTracks() {
        val tracks = listOf(track("music", soloed = true), track("voice", soloed = true), track("sfx"))
        assertEquals(listOf("music", "voice"), AudioTrackPlanner.audibleTracks(tracks).map { it.name })
    }

    @Test
    fun muteAlwaysWinsEvenWhenTrackIsSoloed() {
        val tracks = listOf(track("muted-solo", muted = true, soloed = true), track("music"), track("voice"))
        assertEquals(emptyList<String>(), AudioTrackPlanner.audibleTracks(tracks).map { it.name })
    }

    @Test
    fun unmutedSoloTracksRemainWhenAnotherSoloTrackIsMuted() {
        val tracks = listOf(track("muted-solo", muted = true, soloed = true), track("voice", soloed = true), track("music"))
        assertEquals(listOf("voice"), AudioTrackPlanner.audibleTracks(tracks).map { it.name })
    }

    @Test
    fun headroomIsCalculatedOnlyFromAudibleTracks() {
        val tracks = listOf(track("muted", gain = 1f, muted = true), track("voice", gain = 0.8f), track("music", gain = 0.8f))
        val audible = AudioTrackPlanner.audibleTracks(tracks)
        assertEquals(listOf(0.5f, 0.5f), AudioTrackPlanner.safeMixGains(audible))
    }

    @Test
    fun legacyTrackDefaultsRemainAudible() {
        val legacy = AudioTrack("Legacy SFX", emptyList())
        assertEquals(false, legacy.muted)
        assertEquals(false, legacy.soloed)
    }
}
