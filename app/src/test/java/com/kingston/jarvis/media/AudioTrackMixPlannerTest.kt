package com.kingston.jarvis.media

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioTrackMixPlannerTest {
    @Test fun gainIsClampedToSupportedRange() {
        assertEquals(0f, AudioTrackPlanner.normalizedGain(-0.5f), 0f)
        assertEquals(1f, AudioTrackPlanner.normalizedGain(1f), 0f)
        assertEquals(1f, AudioTrackPlanner.normalizedGain(3f), 0f)
    }

    @Test fun invalidGainFallsBackToUnity() {
        assertEquals(1f, AudioTrackPlanner.normalizedGain(Float.NaN), 0f)
        assertEquals(1f, AudioTrackPlanner.normalizedGain(Float.POSITIVE_INFINITY), 0f)
    }

    @Test fun legacyTrackDefaultsToUnityGainAndAudibleState() {
        val track = AudioTrack("Legacy", emptyList())
        assertEquals(1f, AudioTrackPlanner.normalizedGain(track.gain), 0f)
        assertEquals(false, track.muted)
        assertEquals(false, track.soloed)
    }

    @Test fun withoutSoloAllUnmutedTracksRemainAudible() {
        val tracks = listOf(
            AudioTrack("A", emptyList()),
            AudioTrack("B", emptyList(), muted = true),
            AudioTrack("C", emptyList())
        )
        assertEquals(listOf("A", "C"), AudioTrackPlanner.audibleTracks(tracks).map { it.name })
    }

    @Test fun singleAndMultipleSoloTracksAreSelectedAdditively() {
        val tracks = listOf(
            AudioTrack("A", emptyList()),
            AudioTrack("B", emptyList(), soloed = true),
            AudioTrack("C", emptyList(), soloed = true),
            AudioTrack("D", emptyList())
        )
        assertEquals(listOf("B", "C"), AudioTrackPlanner.audibleTracks(tracks).map { it.name })
        assertEquals(listOf("B"), AudioTrackPlanner.audibleTracks(tracks.map { it.copy(soloed = it.name == "B") }).map { it.name })
    }

    @Test fun muteWinsOverSoloAndMutedSoloDoesNotUnmuteOtherTracks() {
        val tracks = listOf(
            AudioTrack("A", emptyList()),
            AudioTrack("B", emptyList(), muted = true, soloed = true)
        )
        assertEquals(emptyList<String>(), AudioTrackPlanner.audibleTracks(tracks).map { it.name })
        assertEquals(emptyList<String>(), AudioTrackPlanner.audibleTracks(listOf(tracks[1])).map { it.name })
    }

    @Test fun allMutedTracksProduceNoAudibleMix() {
        val tracks = listOf(AudioTrack("A", emptyList(), muted = true), AudioTrack("B", emptyList(), muted = true))
        assertEquals(emptyList<String>(), AudioTrackPlanner.audibleTracks(tracks).map { it.name })
    }

    @Test fun headroomUsesOnlyAudibleTracks() {
        val tracks = listOf(
            AudioTrack("A", emptyList(), gain = 1f),
            AudioTrack("B", emptyList(), gain = 1f),
            AudioTrack("Muted", emptyList(), gain = 1f, muted = true)
        )
        val gains = AudioTrackPlanner.safeMixGains(AudioTrackPlanner.audibleTracks(tracks))
        assertEquals(listOf(0.5f, 0.5f), gains)
    }

    @Test fun panDefaultsToCenterAndInvalidValuesNormalizeToCenter() {
        assertEquals(0f, AudioTrackPlanner.normalizedPan(AudioTrack("Legacy", emptyList()).pan), 0f)
        assertEquals(0f, AudioTrackPlanner.normalizedPan(Float.NaN), 0f)
        assertEquals(-1f, AudioTrackPlanner.normalizedPan(-2f), 0f)
        assertEquals(1f, AudioTrackPlanner.normalizedPan(2f), 0f)
    }

    @Test fun monoBalanceRemainsCentered() {
        assertEquals(listOf(0.75f), AudioTrackPlanner.balanceCoefficients(1, 0.75f, 1f)!!.toList())
    }

    @Test fun stereoBalanceMovesOnlyLeftAndRightChannels() {
        val left = AudioTrackPlanner.balanceCoefficients(2, 1f, -1f)!!
        val right = AudioTrackPlanner.balanceCoefficients(2, 1f, 1f)!!
        assertEquals(1f, left[0], 0f)
        assertEquals(0f, left[3], 0f)
        assertEquals(0f, right[0], 0f)
        assertEquals(1f, right[3], 0f)
    }

    @Test fun multichannelBalanceLeavesCenterAndSurroundChannelsUnchanged() {
        val matrix = AudioTrackPlanner.balanceCoefficients(6, 0.8f, 1f)!!
        assertEquals(0f, matrix[0], 0f)
        assertEquals(0.8f, matrix[7], 0f)
        assertEquals(0.8f, matrix[14], 0f)
        assertEquals(0.8f, matrix[21], 0f)
        assertEquals(0.8f, matrix[28], 0f)
        assertEquals(0.8f, matrix[35], 0f)
    }
}
