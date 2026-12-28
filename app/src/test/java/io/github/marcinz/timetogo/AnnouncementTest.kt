// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo

import io.github.marcinz.timetogo.core.Announcement
import io.github.marcinz.timetogo.core.DAY
import io.github.marcinz.timetogo.core.Field
import io.github.marcinz.timetogo.core.MAX_SPOKEN_CHARS
import io.github.marcinz.timetogo.core.Occurrence
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.Row
import io.github.marcinz.timetogo.core.Rule
import io.github.marcinz.timetogo.core.SKIP
import io.github.marcinz.timetogo.core.Selector
import io.github.marcinz.timetogo.core.SpeechMode
import io.github.marcinz.timetogo.core.SpeechSettings
import io.github.marcinz.timetogo.ui.speechSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementTest {
    private val generic = Announcement(SpeechMode.GENERIC)
    private val silent = Announcement(SpeechMode.SILENT)
    private val title = Announcement(SpeechMode.TITLE)
    private val timed = Announcement(SpeechMode.TITLE_TIME)
    private val custom = Announcement(SpeechMode.CUSTOM, "Bring the guitar!")
    private val event = Occurrence("date", "personal", "series", DAY, "Guitar class", owner = true,
        description = "#alarm40", verifiedSolo = true)
    private val selected = setOf("personal")
    private val settings = SpeechSettings(enabled = true)
    private val early = Rule("early", "Guitar", Field.TITLE, selected, 45, announcement = custom)
    private val later = early.copy(id = "later", lead = 20, announcement = title)
    private val prefs = Preferences(selected = selected, rules = listOf(later, early), speech = settings)

    private fun effective(p: Preferences) = p.speech.resolve(Selector.choose(event, p).announcement)

    @Test fun speechRequiresExplicitConsentEvenWhenAnOverrideExists() {
        assertNull(Preferences().speech.resolve(null))
        assertNull(effective(prefs.copy(speech = SpeechSettings())))
        assertEquals(generic, settings.resolve(null))
        assertNull(settings.resolve(silent))
        assertNull(settings.copy(default = silent).resolve(null))
        assertEquals(title, settings.copy(default = silent).resolve(title))
    }

    @Test fun genericAndCustomNeverIncludeCalendarDetails() {
        assertEquals("It’s time to leave.", generic.words(event.title, "at noon"))
        assertEquals("Bring the guitar!", custom.words(event.title, "at noon"))
        assertNull(silent.words(event.title, "at noon"))
        assertNull(custom.copy(message = "\t \u200D\n").words(event.title, "at noon"))
    }

    @Test fun namedMessagesUseTheStartTimeAndHandleUntitledOrZeroLead() {
        assertEquals("Time to leave for Guitar class.", title.words(event.title, "at noon"))
        assertEquals("Guitar class starts at noon. Time to go.", timed.words(event.title, "at noon"))
        assertEquals("Guitar class starts now.", timed.words(event.title, "at noon", startingNow = true))
        assertEquals("It’s time to leave.", timed.words("Untitled event", "at noon"))
        assertEquals("It’s time to leave.", title.words(" \n ", "at noon"))
    }

    @Test fun boundAndNormalizeTextWithoutCuttingASurrogatePair() {
        val prefix = "a".repeat(MAX_SPOKEN_CHARS - 1)
        assertEquals(prefix, custom.copy(message = prefix + "🎸!").words("", ""))
        assertEquals("Time to leave for Guitar class.", title.words(" Guitar \n\t\u200Eclass\u0000", ""))
    }

    @Test fun announcementFollowsTheWinningAlarmIncludingTies() {
        assertEquals(custom, effective(prefs))
        assertEquals(title, effective(prefs.copy(rules = listOf(later.copy(lead = early.lead), early))))
        val tagged = prefs.copy(privateTags = selected)
        assertEquals(generic, effective(tagged))
        val series = tagged.setChoice("series", 20, timed)
        assertEquals(timed, effective(series))
        val date = series.setChoice("date", 10, silent)
        assertNull(effective(date))
        assertEquals(generic, effective(date.setChoice("date", 10, null)))
        assertEquals(timed, effective(date.setChoice("date", null)))
    }

    @Test fun previewsIdentifyTheActualModeWithoutRevealingPrivateWords() {
        val selection = Selector.choose(event, prefs)
        assertEquals(" · Speaks custom message", selection.speechSummary(settings))
        assertEquals(" · Ring only", selection.copy(announcement = silent).speechSummary(settings))
        assertEquals("", selection.copy(lead = SKIP).speechSummary(settings))
        assertEquals("", selection.speechSummary(SpeechSettings()))
    }

    @Test fun forgetPrivateMessagesWhenTheirAlarmIsSkippedClearedOrExpired() {
        val date = prefs.setChoice("date", 30, custom)
        assertTrue(date.setChoice("date", null).announcements.isEmpty())
        assertTrue(date.setChoice("date", SKIP).announcements.isEmpty())
        val rows = listOf(Row(event, Selector.choose(event, date)))
        val tracked = date.setChoice("series", 10, title).trackChoices(rows, 0)
        val expired = tracked.trackChoices(emptyList(), event.start + 8 * DAY)
        assertEquals(mapOf("series" to title), expired.announcements)
    }
}
