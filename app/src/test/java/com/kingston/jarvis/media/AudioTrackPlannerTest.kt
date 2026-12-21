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
    fun panBoundsClampAndNonFiniteValuesReturnCenter() {
        assertEquals(-1f, AudioTrackPlanner.normalizedPan(-4f))
        assertEquals(1f, AudioTrackPlanner.normalizedPan(4f))
        assertEquals(0f, AudioTrackPlanner.normalizedPan(Float.NaN))
        assertEquals(0f, AudioTrackPlanner.normalizedPan(Float.POSITIVE_INFINITY))
    }

    @Test
    fun stereoBalanceAttenuatesOppositeChannelWithoutBoosting() {
        assertEquals(listOf(1f, 0f, 0f, 0.5f), AudioTrackPlanner.balanceCoefficients(2, 1f, -0.5f)!!.toList())
        assertEquals(listOf(0.5f, 0f, 0f, 1f), AudioTrackPlanner.balanceCoefficients(2, 1f, 0.5f)!!.toList())
    }

    @Test
    fun balanceCombinesWithTrackGainAndPreservesCenterAndSurroundChannels() {
        assertEquals(listOf(0.8f, 0f, 0f, 0.4f), AudioTrackPlanner.balanceCoefficients(2, 0.8f, -0.5f)!!.toList())
        // 5.1 layout: L/R are panned; center, LFE and both surround channels stay centered.
        assertEquals(listOf(
            1f, 0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 0f, 1f, 0f,
            0f, 0f, 0f, 0f, 0f, 1f
        ), AudioTrackPlanner.balanceCoefficients(6, 1f, -1f)!!.toList())
    }

    @Test
    fun monoSourcesRemainCenteredForAnyPanValue() {
        assertEquals(listOf(0.7f), AudioTrackPlanner.balanceCoefficients(1, 0.7f, 1f)!!.toList())
        assertEquals(listOf(0.7f), AudioTrackPlanner.balanceCoefficients(1, 0.7f, -1f)!!.toList())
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
