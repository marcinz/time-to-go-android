// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo

import io.github.marcinz.timetogo.alarm.Access
import io.github.marcinz.timetogo.alarm.ScreenState
import io.github.marcinz.timetogo.alarm.SpokenAlarm
import io.github.marcinz.timetogo.alarm.spokenAlarms
import io.github.marcinz.timetogo.core.Announcement
import io.github.marcinz.timetogo.core.DAY
import io.github.marcinz.timetogo.core.MINUTE
import io.github.marcinz.timetogo.core.Occurrence
import io.github.marcinz.timetogo.core.Phase
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.Row
import io.github.marcinz.timetogo.core.Schedule
import io.github.marcinz.timetogo.core.Selector
import io.github.marcinz.timetogo.core.SpeechMode
import io.github.marcinz.timetogo.core.SpeechSettings
import io.github.marcinz.timetogo.core.Ticket
import io.github.marcinz.timetogo.data.BootState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmSpeechPlanTest {
    private val settings = SpeechSettings(true, Announcement(SpeechMode.TITLE_TIME), repeat = true)
    private val event = Occurrence("lesson", "personal", null, DAY, "Guitar class",
        location = "Secret location", description = "Secret description")
    private val prefs = Preferences(setOf("personal"), speech = settings).setChoice(event.key, 30)
    private val row = Row(event, Selector.choose(event, prefs))
    private val active = Ticket(event.key, event.start, event.start - 30 * MINUTE, phase = Phase.RINGING)
    private val state = ScreenState(prefs, rows = listOf(row), boot = BootState(listOf(active)),
        access = Access(calendar = true))

    private fun ScreenState.plan() = spokenAlarms { if (it == event.start) "at noon" else error("Wrong event time") }

    @Test fun freshEventSpeaksOnlyTitleAndStartTime() {
        assertEquals(listOf(SpokenAlarm(active.token, "Guitar class starts at noon. Time to go.", true)), state.plan())
        val own = row.copy(selection = row.selection.copy(announcement = Announcement(SpeechMode.CUSTOM, "Get ready")))
        assertEquals("Get ready", state.copy(rows = listOf(own)).plan().single().words)
        val quiet = own.copy(selection = own.selection.copy(announcement = Announcement(SpeechMode.SILENT)))
        assertTrue(state.copy(rows = listOf(quiet)).plan().isEmpty())
    }

    @Test fun suppressSpeechForMissingOrStaleCalendarData() {
        assertTrue(state.copy(access = Access()).plan().isEmpty())
        assertTrue(state.copy(prefs = Preferences()).plan().isEmpty())
        assertTrue(state.copy(warning = "Using a saved schedule").plan().isEmpty())
        assertTrue(state.copy(rows = emptyList()).plan().isEmpty())
        assertTrue(state.copy(rows = listOf(row.copy(event = event.copy(start = DAY * 2)))).plan().isEmpty())
        assertTrue(state.copy(rows = listOf(row.copy(selection = row.selection.copy(lead = 10)))).plan().isEmpty())
    }

    @Test fun onlySpeakWhileRingingAndUseANewDeliveryAfterSnooze() {
        val snoozed = active.snooze(active.due, 5)
        val waiting = state.copy(boot = BootState(listOf(active.stop(), snoozed, active.copy(phase = Phase.WAITING))))
        assertTrue(waiting.plan().isEmpty())
        val next = snoozed.ring(snoozed.snoozeAt)
        assertEquals(next.token, state.copy(boot = BootState(listOf(next))).plan().single().token)
    }

    @Test fun testAlarmNeverBorrowsAnEventName() {
        val test = Schedule.test(0).ring(MINUTE)
        val noCalendar = ScreenState(prefs, boot = BootState(listOf(test)))
        assertEquals("Test alarm starts now.", noCalendar.plan().single().words)
    }
}
