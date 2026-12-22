// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo

import io.github.marcinz.timetogo.core.DAY
import io.github.marcinz.timetogo.core.Field
import io.github.marcinz.timetogo.core.MINUTE
import io.github.marcinz.timetogo.core.Occurrence
import io.github.marcinz.timetogo.core.Origin
import io.github.marcinz.timetogo.core.Phase
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.Reply
import io.github.marcinz.timetogo.core.Row
import io.github.marcinz.timetogo.core.Rule
import io.github.marcinz.timetogo.core.SKIP
import io.github.marcinz.timetogo.core.Schedule
import io.github.marcinz.timetogo.core.Selector
import io.github.marcinz.timetogo.core.Ticket
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val start = ZonedDateTime.parse("2026-05-02T12:30:00-07:00[America/Los_Angeles]").toInstant().toEpochMilli()
    private val now = start - 80 * MINUTE
    private val event = Occurrence("one", "home", "weekly", start, "Guitar class", "Studio",
        "#alarm30", owner = true, verifiedSolo = true)
    private val rule = Rule("r1", "guitar", Field.TITLE, setOf("home"), 45)
    private val prefs = Preferences(setOf("home"), setOf("home"), rules = listOf(rule))
    private fun choice(e: Occurrence = event, p: Preferences = prefs) = Selector.choose(e, p)
    private fun plan(e: Occurrence = event, old: List<Ticket> = emptyList(), time: Long = now,
                     prep: Int = 10, p: Preferences = prefs) =
        Schedule.reconcile(listOf(Row(e, choice(e, p))), old, time, prep)

    @Test fun unmatchedPrivateChoiceWarnsWithoutMovingToAReplacement() {
        val saved = prefs.setChoice("one", 15).setChoice("weekly", 20)
            .trackChoices(listOf(Row(event, choice())), now)
        val replacement = event.copy(key = "new", series = null, title = "Other", description = "")
        val changed = listOf(Row(replacement, choice(replacement, saved)))
        assertNull(changed.single().selection.lead)
        assertEquals(2, saved.unmatched(changed, now).size)
        assertTrue(saved.copy(selected = emptySet()).unmatched(changed, now).isEmpty())
        assertTrue(saved.unmatched(changed, start + 1).isEmpty())
        val moved = event.copy(start = start + DAY)
        val observed = listOf(Row(moved, choice(moved, saved)))
        assertTrue(saved.unmatched(observed, now).isEmpty())
        assertEquals(start + DAY, saved.trackChoices(observed, now).hints.getValue("one").start)
        val expired = saved.trackChoices(emptyList(), start + 8 * DAY)
        assertEquals(mapOf("weekly" to 20), expired.choices)
        assertTrue(expired.setChoice("weekly", null).hints.isEmpty())
    }
    @Test fun phoneWinsEvenWhenTagAndRuleWouldBeEarlier() {
        val p = prefs.setChoice("one", 15)
        assertEquals(start - 15 * MINUTE, choice(p = p).time(event))
        assertEquals(Origin.DATE, choice(p = p).origin)
        assertEquals(30, choice(p = p.setChoice("one", null)).lead)
        assertEquals(45, choice(event.copy(description = "")).lead)
    }
    @Test fun earliestMatchingRuleWinsWithoutDuplicate() {
        val p = prefs.copy(rules = listOf(rule.copy(lead = 30), rule, rule.copy(lead = 10)))
        val t = plan(event.copy(description = ""), p = p).single()
        assertEquals(start - 45 * MINUTE, t.due)
        assertEquals(start - 55 * MINUTE, t.prepare)
        assertEquals(t, plan(event.copy(description = ""), listOf(t), p = p.copy(rules = p.rules.reversed())).single())
    }
    @Test fun skipOnlyOneDate() {
        val p = prefs.setChoice("weekly", 20).setChoice("one", SKIP)
        assertTrue(plan(p = p).isEmpty())
        assertEquals(20, choice(event.copy(key = "two"), p).lead)
        assertEquals(20, choice(p = p.setChoice("one", null)).lead)
        assertEquals(Origin.SERIES, choice(event.copy(key = "two"), p).origin)
    }
    @Test fun occurrenceOverridesSeriesSkip() {
        val p = prefs.setChoice("weekly", SKIP).setChoice("one", 10)
        assertEquals(10, choice(p = p).lead)
        assertTrue(choice(event.copy(key = "two"), p).skipped)
    }
    @Test fun onlyAcceptedInvitesQualifyForRules() {
        for (r in Reply.entries) {
            val e = event.copy(owner = false, reply = r)
            assertEquals(r == Reply.ACCEPTED, choice(e).enabled)
            assertNotEquals(Origin.TAG, choice(e).origin)
        }
        assertEquals(Origin.RULE, choice(event.copy(owner = false, reply = Reply.ACCEPTED)).origin)
    }
    @Test fun sharedOrUnverifiedTagsAreIgnoredEvenWhenOrganizer() {
        assertEquals(Origin.RULE, choice(event.copy(verifiedSolo = false)).origin)
        assertEquals(Origin.RULE, choice(p = prefs.copy(privateTags = emptySet())).origin)
        assertTrue(choice(event.copy(verifiedSolo = false)).tagWarning != null)
    }
    @Test fun requireOneValidStandaloneTag() {
        for (s in listOf("#alarm-2", "#alarm1441", "#alarm20 stuff", "try #alarm10",
            "#alarm10\n#alarm90", "#alarm1\n#alarm", "#alarm9999999999999999999")) {
            assertEquals(s, Origin.RULE, choice(event.copy(description = s)).origin)
        }
        assertEquals(0, choice(event.copy(description = "notes\r\n  #ALARM0 \r\nmore")).lead)
        assertEquals(1440, choice(event.copy(description = "#alarm1440")).lead)
    }
    @Test fun rulesStayWithinCalendarAndChosenField() {
        assertFalse(rule.matches(event.copy(calendar = "other")))
        assertFalse(rule.copy(field = Field.LOCATION).matches(event))
        assertTrue(rule.copy(phrase = "studio", field = Field.EITHER).matches(event))
        assertTrue(rule.matches(event.copy(location = "")))
        assertFalse(rule.copy(phrase = " ").matches(event))
        assertFalse(rule.copy(enabled = false).matches(event))
        assertFalse(rule.copy(lead = -1).matches(event))
    }
    @Test fun exclusionsBeatAllChoices() {
        for (e in listOf(event.copy(cancelled = true), event.copy(allDay = true),
            event.copy(owner = false, reply = Reply.DECLINED), event.copy(calendar = "other"))) {
            assertFalse(choice(e, prefs.setChoice("one", 10)).enabled)
        }
        assertFalse(choice(p = Preferences()).enabled)
    }
    @Test fun moveAndCancellationReplaceBothTimes() {
        val a = plan().single()
        val later = event.copy(start = start + 15 * MINUTE)
        val b = plan(later, listOf(a)).single()
        assertEquals(a.due + 15 * MINUTE, b.due)
        assertEquals(a.prepare + 15 * MINUTE, b.prepare)
        assertNotEquals(a.token, b.token)
        assertTrue(plan(later.copy(cancelled = true), listOf(b)).isEmpty())
        assertEquals(a, plan(old = listOf(a)).single())
    }
    @Test fun preparationIsOptionalAndDismissalDoesNotSilenceAlarm() {
        val a = plan().single().copy(shown = true)
        assertNull(a.nextPrep(now))
        assertTrue(a.ring(a.due).active)
        assertEquals(0L, plan(prep = 0).single().prepare)
        assertEquals(a, plan(old = listOf(a)).single())
    }
    @Test fun rescanCanDeliverDuePreparationOnceButNeverBackfillsANewEvent() {
        val t = plan().single()
        assertFalse(t.needsPreparation(t.prepare - 1))
        val due = plan(old = listOf(t), time = t.prepare + 1).single()
        assertTrue(due.needsPreparation(t.prepare + 1))
        assertFalse(due.copy(shown = true).needsPreparation(t.prepare + 2))
        assertFalse(due.needsPreparation(t.prepare + MINUTE + 1))
        assertFalse(plan(time = t.prepare + 1).single().needsPreparation(t.prepare + 1))
        assertFalse(plan(prep = 0).single().needsPreparation(t.prepare))
    }
    @Test fun snoozeInvalidatesOldWatchButtons() {
        val a = plan().single()
        val ringing = a.ring(a.due)
        val b = ringing.snooze(a.due, 5)
        assertEquals(a.due + 5 * MINUTE, b.wakeAt)
        assertNotEquals(a.token, b.token)
        assertEquals(b, Schedule.transition(listOf(b), a.token) { it.stop() }.single())
        assertFalse(b.ring(b.wakeAt - 1).active)
        val again = b.ring(b.wakeAt)
        assertTrue(again.active)
        assertEquals(again, again.ring(b.wakeAt + 1))
        assertFalse(again.stop().ring(b.wakeAt + 5).active)
        assertTrue(plan(event.copy(cancelled = true), listOf(b)).isEmpty())
        assertEquals(b, plan(old = listOf(b)).single())
    }
    @Test fun stoppedOccurrenceStaysStoppedOnRescanAndProviderGap() {
        val a = plan().single().stop()
        val temporary = Schedule.reconcile(emptyList(), listOf(a), now, 10)
        assertEquals(Phase.DONE, plan(old = temporary).single().phase)
        assertTrue(Schedule.reconcile(listOf(Row(event, choice())), temporary, now, 10, setOf("one")).single().armed)
    }
    @Test fun sameTimeAppointmentsHaveIndependentControls() {
        val other = event.copy(key = "two")
        val tickets = Schedule.reconcile(listOf(event, other, event).map { Row(it, choice(it)) }, emptyList(), now, 0)
        assertEquals(2, tickets.size)
        val changed = Schedule.transition(tickets, tickets.first().token) { it.stop() }
        assertTrue(changed.last().armed)
    }
    @Test fun springAndAutumnUseElapsedMinutesAcrossClockChange() {
        for (local in listOf("2026-03-08T03:15:00-07:00[America/Los_Angeles]",
            "2026-11-01T01:15:00-08:00[America/Los_Angeles]", "2026-03-03T00:10:00-08:00[America/Los_Angeles]")) {
            val startAt = ZonedDateTime.parse(local)
            val e = event.copy(start = startAt.toInstant().toEpochMilli())
            assertEquals(startAt.minusMinutes(30).toInstant().toEpochMilli(), choice(e).time(e))
        }
    }
    @Test fun lateArrivalIsBoundedAndNeverEarly() {
        val a = plan(time = start - MINUTE).single()
        assertFalse(a.ring(a.due - 1).active)
        assertTrue(a.ring(start - MINUTE).active)
        assertFalse(a.ring(start + MINUTE).active)
        assertTrue(plan(time = start + MINUTE).isEmpty())
        assertFalse(a.ring(start - MINUTE).maySnooze(start - MINUTE, 5))
    }
    @Test fun onlyAnExistingZeroLeadTicketCanUseTheArrivalGracePeriod() {
        val atStart = prefs.setChoice("one", 0)
        val waiting = plan(p = atStart)
        assertTrue(plan(time = start, p = atStart).isEmpty())
        assertTrue(plan(time = start + 1, p = atStart).isEmpty())
        val retained = plan(old = waiting, time = start + MINUTE, p = atStart).single()
        assertEquals(waiting.single().token, retained.token)
        assertTrue(retained.ring(start + MINUTE).active)
        assertTrue(plan(old = waiting, time = start + MINUTE + 1, p = atStart).isEmpty())
    }

    @Test fun onlyWaitingTicketsReceiveEditedPreparationTimes() {
        val original = plan().single()
        val updated = plan(old = listOf(original), prep = 15).single()
        assertEquals(original.token, updated.token)
        assertEquals(original.due - 15 * MINUTE, updated.prepare)
        val active = original.ring(original.due)
        val snoozed = active.snooze(original.due, 5)
        for (ticket in listOf(active, snoozed, active.stop())) {
            assertEquals(ticket, plan(old = listOf(ticket), prep = 20, time = original.due).single())
        }
    }

    @Test fun invalidTagStillExplainsWhyThePhoneOrRuleWon() {
        val malformed = event.copy(description = "#alarm30\n#alarm20")
        val manual = choice(malformed, prefs.setChoice("weekly", 10))
        assertEquals(Origin.SERIES, manual.origin)
        assertEquals(10, manual.lead)
        assertEquals(Origin.RULE, choice(malformed).origin)
        assertTrue(manual.tagWarning.orEmpty().contains("Multiple"))
    }

    @Test fun testAlarmNeedsNoCalendarAndCannotReturnHoursLater() {
        val test = Schedule.test(now)
        assertEquals(test, Schedule.reconcile(emptyList(), listOf(test), now, 10).single())
        assertTrue(Schedule.prune(listOf(test), now + DAY).isEmpty())
        assertFalse(test.ring(now + DAY).active)
    }
    @Test fun changingRsvpCancelsRuleAlarm() {
        val e = event.copy(owner = false, reply = Reply.ACCEPTED)
        val prior = plan(e)
        assertTrue(prior.isNotEmpty())
        assertTrue(plan(e.copy(reply = Reply.TENTATIVE), prior).isEmpty())
    }
}
