package com.kingston.jarvis.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DailyToolsInputPolicyTest {
    @Test fun parsesExactTwentyFourHourTime() {
        assertEquals(0 to 0, DailyToolsInputPolicy.parseTime("00:00"))
        assertEquals(23 to 59, DailyToolsInputPolicy.parseTime("23:59"))
        assertEquals(8 to 5, DailyToolsInputPolicy.parseTime("08:05"))
    }

    @Test fun rejectsAmbiguousAndInvalidTimes() {
        assertNull(DailyToolsInputPolicy.parseTime("8:05"))
        assertNull(DailyToolsInputPolicy.parseTime("24:00"))
        assertNull(DailyToolsInputPolicy.parseTime("12:60"))
        assertNull(DailyToolsInputPolicy.parseTime("tomorrow"))
    }
}
