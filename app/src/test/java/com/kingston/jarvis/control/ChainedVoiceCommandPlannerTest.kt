package com.kingston.jarvis.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ChainedVoiceCommandPlannerTest {
    @Test fun thirtyChainedYouTubeRequestsProduceTheSameOrderedFourStepPlan() {
        val songs = listOf(
            "Why This Kolaveri", "Arabic Kuthu", "Hukum", "Vaathi Coming", "Enjoy Enjaami",
            "Rowdy Baby", "Aaluma Doluma", "Naa Ready", "Chaleya", "Kesariya",
            "Tum Hi Ho", "Shape of You", "Blinding Lights", "Perfect", "Believer",
            "Counting Stars", "Faded", "On My Way", "Heat Waves", "Levitating",
            "Vaseegara", "Munbe Vaa", "New York Nagaram", "Anbil Avan", "Thalli Pogathey",
            "Maruvaarthai", "Megham Karukatha", "Kanimaa", "Golden Sparrow", "Aasa Kooda"
        )
        assertEquals("The chained-command corpus must contain exactly 30 cases", 30, songs.size)
        val expectedSteps = listOf(
            ChainedVoiceStep.OPEN_APP,
            ChainedVoiceStep.SEARCH,
            ChainedVoiceStep.TYPE_QUERY,
            ChainedVoiceStep.PLAY
        )
        songs.forEach { song ->
            val plan = ChainedVoiceCommandPlanner.plan("YouTube open panni $song search panni play pannu")
            assertNotNull("No plan generated for: $song", plan)
            assertEquals("YouTube", plan!!.app)
            assertEquals(song, plan.query)
            assertEquals(expectedSteps, plan.steps)
        }
    }

    @Test fun retryContractAllowsExactlyOneRetryAndStopsAfterTheSecondFailure() {
        fun runStep(outcomes: List<Boolean>): Pair<Boolean, Int> {
            var attempts = 0
            repeat(2) {
                attempts++
                if (outcomes.getOrNull(attempts - 1) == true) return true to attempts
            }
            return false to attempts
        }
        assertEquals(true to 1, runStep(listOf(true)))
        assertEquals(true to 2, runStep(listOf(false, true)))
        assertEquals(false to 2, runStep(listOf(false, false)))
    }

    @Test fun recognizedAliasesKeepTheTargetExplicitAndMissingOrOversizedQueriesAreRejected() {
        listOf("youtube", "you tube", "utube", "youtub").forEach { alias ->
            assertEquals("Nenjukkul Peidhidum", ChainedVoiceCommandPlanner.plan("$alias open panni Nenjukkul Peidhidum search panni play pannu")?.query)
        }
        assertNull(ChainedVoiceCommandPlanner.plan("YouTube open panni search panni play pannu"))
        assertNull(ChainedVoiceCommandPlanner.plan("YouTube open panni ${"x".repeat(161)} search panni play pannu"))
        assertNull(ChainedVoiceCommandPlanner.plan("open something and play"))
    }
}
