package com.kingston.jarvis.media

import org.junit.Assert.*
import org.junit.Test

class AudioMixHeadroomTest {
    @Test fun parallelTrackPeaksAreBoundedToUnity() {
        val gains = AudioTrackPlanner.safeMixGainsFromLevels(listOf(1f, 1f))
        assertEquals(1f, gains.sum(), .0001f)
        assertEquals(.5f, gains[0], .0001f)
    }
    @Test fun identityChannelMatricesAreBoundedForMonoThroughEightChannels() {
        for(channels in 1..8){
            val matrix=AudioTrackPlanner.identityCoefficients(channels,.5f)!!
            assertEquals(channels*channels,matrix.size)
            for(row in 0 until channels)for(column in 0 until channels)
                assertEquals(if(row==column).5f else 0f,matrix[row*channels+column],.0001f)
        }
        assertNull(AudioTrackPlanner.identityCoefficients(0,1f))
        assertNull(AudioTrackPlanner.identityCoefficients(9,1f))
    }
    @Test fun invalidGainIsClampedAndQuietMixIsUnchanged() {
        val gains = AudioTrackPlanner.safeMixGainsFromLevels(listOf(Float.NaN, .2f))
        assertEquals(1f, gains.sum(), .0001f)
        assertEquals(.8333333f, gains[0], .0001f)
    }
}
