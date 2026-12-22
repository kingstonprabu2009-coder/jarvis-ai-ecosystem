package com.kingston.jarvis.control

import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardVoiceIntentTest {
    @Test fun hologramOpenPhrasesResolveToTheHologramDashboardIntent() {
        listOf(
            "open hologram",
            "hologram open pannu",
            "hologram dashboard",
            "open hologram dashboard",
            "hud open pannu",
            "ஹோலோகிராம் ஓபன் பண்ணு",
            "ஹோலோகிராம் திற"
        ).forEach { phrase -> assertEquals(phrase, DashboardVoiceIntent.OPEN_HOLOGRAM, DashboardVoiceIntent.parse(phrase)) }
    }

    @Test fun hologramOpenDoesNotCaptureUnrelatedDashboardCommands() {
        assertEquals(DashboardVoiceIntent.TIPS, DashboardVoiceIntent.parse("tips kudu"))
        assertEquals(DashboardVoiceIntent.STOP, DashboardVoiceIntent.parse("stop"))
        assertEquals(null, DashboardVoiceIntent.parse("Chrome open pannu"))
    }
}
