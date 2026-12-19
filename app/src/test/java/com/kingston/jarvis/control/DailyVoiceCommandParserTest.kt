package com.kingston.jarvis.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZonedDateTime

class DailyVoiceCommandParserTest {
    @Test fun parsesTomorrowReminderAsPersistentNextDayIntent() {
        val command = DailyVoiceCommandParser.parse("tomorrow 8:30 meeting remind me")
        assertTrue(command is DailyVoiceCommand.Reminder)
        command as DailyVoiceCommand.Reminder
        assertEquals("meeting", command.text)
        assertEquals(8, command.hour)
        assertEquals(30, command.minute)
        assertEquals(1, command.dayOffset)
    }

    @Test fun reminderTimeUsesNextLocalCalendarDayAndExactMinute() {
        val now = ZonedDateTime.parse("2026-12-19T23:45:12+05:30[Asia/Kolkata]")
        val target = ReminderTimePolicy.target(now, 1, 8, 5)
        assertEquals("2026-12-20T08:05+05:30[Asia/Kolkata]", target.toString())
    }

    @Test fun parsesTamilTomorrowReminder() {
        val command = DailyVoiceCommandParser.parse("naalaiku 9 manikku class ninaivu paduthu")
        assertTrue(command is DailyVoiceCommand.Reminder)
        command as DailyVoiceCommand.Reminder
        assertEquals("class", command.text)
        assertEquals(9, command.hour)
        assertEquals(0, command.minute)
        assertEquals(1, command.dayOffset)
    }
}
