package com.kingston.jarvis.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTrackPlannerTest {
    @Test fun compositedTrackCountIgnoresEmptyTracks(){
        assertEquals(2,VideoTrackPlanner.compositedTrackCount(3,listOf(2,0,1)))
        assertEquals(0,VideoTrackPlanner.compositedTrackCount(0,listOf(0,0)))
    }

    @Test fun timedCaptionAnimationsStayHiddenOutsideTheirWindowAndFadeInside() {
        val caption=TimedCaption("Hello",500L,2500L,"POP")
        assertEquals(0f,TimedCaptionPlanner.state(caption,400L).alpha,0f)
        assertEquals(0f,TimedCaptionPlanner.state(caption,2600L).alpha,0f)
        val mid=TimedCaptionPlanner.state(caption,1000L)
        assertTrue(mid.alpha>0.9f)
        assertTrue(mid.scale in 0.99f..1f)
    }

    @Test fun fadeTransitionStartsAndEndsAtBlack() {
        assertEquals(1f,TransitionPlanner.blackAlpha(0L,4000L,500L,500L),0f)
        assertEquals(0f,TransitionPlanner.blackAlpha(1000L,4000L,500L,500L),0f)
        assertEquals(1f,TransitionPlanner.blackAlpha(4000L,4000L,500L,500L),0f)
    }
}
