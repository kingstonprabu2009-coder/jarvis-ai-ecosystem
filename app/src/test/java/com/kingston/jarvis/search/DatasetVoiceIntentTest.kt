package com.kingston.jarvis.search

import org.junit.Assert.assertEquals
import org.junit.Test

class DatasetVoiceIntentTest {
    @Test fun parsesApproveRejectAndSummary(){
        assertEquals(DatasetVoiceIntent.Approve,DatasetVoiceIntent.parse("data approve pannu"))
        assertEquals(DatasetVoiceIntent.Reject,DatasetVoiceIntent.parse("indha dataset vendaam"))
        assertEquals(DatasetVoiceIntent.Summary,DatasetVoiceIntent.parse("data summary sollu"))
    }
    @Test fun emergencyStopRemainsOwnedByGlobalStopHandler(){
        assertEquals(null,DatasetVoiceIntent.parse("Jarvis nillu"))
    }
}
