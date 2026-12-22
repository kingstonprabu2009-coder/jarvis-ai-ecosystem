package com.kingston.jarvis.search

import org.junit.Assert.*
import org.junit.Test

class SearchVoiceIntentTest {
    @Test fun recognizesLiveAndNightSearchCommands(){
        assertEquals(SearchVoiceIntent.LiveSearch("tamil speech"),SearchVoiceIntent.parse("search tamil speech"))
        assertEquals(SearchVoiceIntent.NightOn,SearchVoiceIntent.parse("night search on"))
        assertEquals(SearchVoiceIntent.NightOff,SearchVoiceIntent.parse("night search off"))
    }

    @Test fun tamilSearchPhraseRetainsCombiningMarksAndResolvesAsLiveSearch() {
        assertEquals(SearchVoiceIntent.LiveSearch("பூனைகள்"), SearchVoiceIntent.parse("தேடு பூனைகள்"))
    }

    @Test fun specificSearchManagementCommandsAreNotCapturedByGenericLiveSearch() {
        assertEquals(SearchVoiceIntent.AddTopic("Tamil technology"), SearchVoiceIntent.parse("search topic add Tamil technology"))
        assertEquals(SearchVoiceIntent.RemoveTopic("Tamil technology"), SearchVoiceIntent.parse("search topic remove Tamil technology"))
        assertEquals(SearchVoiceIntent.LiveSearch("news"), SearchVoiceIntent.parse("search news"))
        assertEquals(SearchVoiceIntent.LiveSearch("பூனைகள்"), SearchVoiceIntent.parse("தேடு பூனைகள்"))
    }

    @Test fun emergencyStopIncludesTamilAndTanglish(){
        assertEquals(SearchVoiceIntent.EmergencyStop,SearchVoiceIntent.parse("Jarvis nillu"))
        assertEquals(SearchVoiceIntent.EmergencyStop,SearchVoiceIntent.parse("ஜார்விஸ் நில்லு"))
        assertEquals(SearchVoiceIntent.EmergencyStop, SearchVoiceIntent.parse("நிறுத்து"))
    }
}
