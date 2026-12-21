package com.kingston.jarvis.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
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

    @Test fun daylightSavingGapIsRejectedAndOverlapUsesFirstValidOffset() {
        val zone = java.time.ZoneId.of("America/New_York")
        val beforeGap = ZonedDateTime.parse("2026-03-08T00:30:00-05:00[America/New_York]")
        try {
            ReminderTimePolicy.target(beforeGap, 0, 2, 30)
            throw AssertionError("Nonexistent local time must be rejected")
        } catch (_: IllegalArgumentException) { }
        val beforeOverlap = ZonedDateTime.parse("2026-11-01T00:30:00-04:00[America/New_York]")
        val overlap = ReminderTimePolicy.target(beforeOverlap, 0, 1, 30)
        assertEquals(java.time.ZoneOffset.ofHours(-4), overlap.offset)
        assertEquals(zone, overlap.zone)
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
    @Test fun parsesExplicitTwelveHourAlarmWithoutGuessingMeridiem() {
        assertEquals(DailyVoiceCommand.Alarm(20, 30), DailyVoiceCommandParser.parse("set alarm for 8:30 pm"))
        assertEquals(DailyVoiceCommand.Alarm(8, 5), DailyVoiceCommandParser.parse("alarm at 8:05 am"))
        assertEquals(DailyVoiceCommand.Alarm(0, 0), DailyVoiceCommandParser.parse("alarm for 12 am"))
        assertEquals(DailyVoiceCommand.Alarm(12, 15), DailyVoiceCommandParser.parse("set alarm for 12:15 pm"))
    }

    @Test fun rejectsInvalidTwelveHourAlarmValues() {
        assertEquals(null, DailyVoiceCommandParser.parse("set alarm for 13:30 pm"))
        assertEquals(null, DailyVoiceCommandParser.parse("set alarm for 8:75 am"))
    }

    @Test fun reminderRegistryListsOnlyFutureUniqueEntriesInTimeOrder() {
        val rows = listOf(
            ScheduledReminder("late", "later", 300L, "work-late"),
            ScheduledReminder("past", "past", 90L, "work-past"),
            ScheduledReminder("early", "early", 200L, "work-early"),
            ScheduledReminder("early", "duplicate", 250L, "work-duplicate")
        )
        assertEquals(listOf("early", "late"), ReminderRecordPolicy.pending(rows, 100L).map { it.id })
    }

    @Test fun reminderRegistryCanRemoveOneReminderWithoutTouchingOthers() {
        val rows = listOf(ScheduledReminder("one", "first", 200L, "work-one"), ScheduledReminder("two", "second", 300L, "work-two"))
        assertEquals(listOf("two"), ReminderRecordPolicy.without(rows, "one").map { it.id })
    }

    @Test fun calendarWindowUsesExplicitFutureTimeAndBoundedDuration() {
        val now = ZonedDateTime.parse("2026-12-21T08:00:00+05:30[Asia/Kolkata]")
        val window = CalendarEventTimePolicy.window(now, 0, 9, 15, 45)
        assertEquals(45L, java.time.Duration.between(window.start, window.end).toMinutes())
        assertEquals(now.zone, window.start.zone)
    }

    @Test fun calendarWindowRejectsPastTimeAndUnboundedDuration() {
        val now = ZonedDateTime.parse("2026-12-21T08:00:00+05:30[Asia/Kolkata]")
        assertThrows(IllegalArgumentException::class.java) { CalendarEventTimePolicy.window(now, 0, 7, 0, 60) }
        assertThrows(IllegalArgumentException::class.java) { CalendarEventTimePolicy.window(now, 1, 9, 0, 481) }
    }


}
