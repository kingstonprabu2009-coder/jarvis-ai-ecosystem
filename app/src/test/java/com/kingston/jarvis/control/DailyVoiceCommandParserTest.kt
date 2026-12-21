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

    @Test fun rejectsReminderTargetThatAlreadyPassed() {
        val now = ZonedDateTime.parse("2026-12-19T09:00:00+05:30[Asia/Kolkata]")
        val passedToday = ReminderTimePolicy.target(now, 0, 8, 30)
        val futureTomorrow = ReminderTimePolicy.target(now, 1, 8, 30)
        assertEquals(false, ReminderTimePolicy.isFuture(now, passedToday))
        assertEquals(true, ReminderTimePolicy.isFuture(now, futureTomorrow))
    }

    @Test fun parsesExplicitCalendarEventWithoutGuessingDateOrTime() {
        val command = DailyVoiceCommandParser.parse("Add calendar event Team Review tomorrow at 14:30")
        assertTrue(command is DailyVoiceCommand.CalendarEvent)
        command as DailyVoiceCommand.CalendarEvent
        assertEquals("Team Review", command.title)
        assertEquals(1, command.dayOffset)
        assertEquals(14, command.hour)
        assertEquals(30, command.minute)
    }

    @Test fun rejectsAmbiguousOrInvalidCalendarEventTime() {
        assertEquals(null, DailyVoiceCommandParser.parse("add event Team Review tomorrow"))
        assertEquals(null, DailyVoiceCommandParser.parse("add event Team Review today at 25:90"))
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
