// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.data

import android.content.ContentResolver
import android.content.ContentUris
import android.database.Cursor
import android.os.CancellationSignal
import android.provider.CalendarContract.Attendees as A
import android.provider.CalendarContract.Calendars as C
import android.provider.CalendarContract.Instances as I
import android.text.Html
import io.github.marcinz.timetogo.core.CalendarRef
import io.github.marcinz.timetogo.core.DAY
import io.github.marcinz.timetogo.core.MINUTE
import io.github.marcinz.timetogo.core.Occurrence
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.RING_LIMIT
import io.github.marcinz.timetogo.core.Reply
import io.github.marcinz.timetogo.core.Row
import io.github.marcinz.timetogo.core.Selector
import io.github.marcinz.timetogo.core.opaqueId
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

const val LOOKAHEAD = 45

data class CalendarSnapshot(val calendars: List<CalendarRef>, val rows: List<Row>)

private data class Source(val ref: CalendarRef, val owner: String, val fullAccess: Boolean)
private data class Candidate(val event: Occurrence, val eventId: Long, val parent: Long?, val checkSolo: Boolean)
private const val GUEST_BATCH_SIZE = 200
private const val MAX_TAG_CHARS = 10 // #alarm followed by at most four digits.

private fun Cursor.text(column: String) = getString(getColumnIndexOrThrow(column)).orEmpty()
private fun Cursor.id(column: String) = getLong(getColumnIndexOrThrow(column))
private fun Cursor.code(column: String) = getInt(getColumnIndexOrThrow(column))
private fun Cursor.number(column: String): Long? {
    val index = getColumnIndexOrThrow(column)
    return if (isNull(index)) null else getLong(index)
}
private fun placeholders(size: Int) = List(size) { "?" }.joinToString()

object CalendarReader {
    private val deadline = Executors.newSingleThreadScheduledExecutor()

    // Query a bounded window of expanded instances. The provider is the authority on DST,
    // moved dates, deleted instances and expansion of recurrence rules.
    fun read(content: ContentResolver, p: Preferences, now: Long, timeout: Long = 4500): CalendarSnapshot {
        val signal = CancellationSignal()
        val cancel = deadline.schedule({ signal.cancel() }, timeout, TimeUnit.MILLISECONDS)
        try {
            val sources = calendars(content, signal)
            val selected = sources.filter { it.ref.key in p.selected }.associateBy { it.ref.id }
            val candidates = if (selected.isEmpty()) emptyList() else occurrences(content, selected, now, p, signal)
            val toCheck = candidates.filter { it.checkSolo }
            val guestEvents = findGuests(content, toCheck, signal)
            val rows = candidates.distinctBy { it.event.key }.map {
                val verified = it.checkSolo && it.eventId !in guestEvents && it.parent !in guestEvents
                val event = it.event.copy(verifiedSolo = verified)
                Row(event, Selector.choose(event, p))
            }
            return CalendarSnapshot(sources.map { it.ref }, rows)
        } finally {
            cancel.cancel(false)
        }
    }

    private fun calendars(cr: ContentResolver, signal: CancellationSignal) = buildList {
        val fields = arrayOf(C._ID, C.CALENDAR_DISPLAY_NAME, C.ACCOUNT_NAME, C.ACCOUNT_TYPE,
            C.OWNER_ACCOUNT, C.CALENDAR_ACCESS_LEVEL)
        checkNotNull(cr.query(C.CONTENT_URI, fields, null, null, C.CALENDAR_DISPLAY_NAME, signal)).use { c ->
            while (c.moveToNext()) {
                val id = c.id(C._ID)
                val account = c.text(C.ACCOUNT_NAME)
                val owner = c.text(C.OWNER_ACCOUNT)
                val key = opaqueId("cal", c.text(C.ACCOUNT_TYPE), account, owner, id)
                val name = c.text(C.CALENDAR_DISPLAY_NAME).ifBlank { "Calendar $id" }
                val ref = CalendarRef(id, key, name, account)
                add(Source(ref, owner, c.code(C.CALENDAR_ACCESS_LEVEL) >= C.CAL_ACCESS_OWNER))
            }
        }
    }

    private fun occurrences(
        cr: ContentResolver, calendars: Map<Long, Source>, now: Long, p: Preferences, signal: CancellationSignal
    ) = buildList {
        val range = I.CONTENT_URI.buildUpon()
        ContentUris.appendId(range, now - RING_LIMIT - MINUTE)
        ContentUris.appendId(range, now + LOOKAHEAD * DAY)
        val fields = arrayOf(I.CALENDAR_ID, I.EVENT_ID, I.BEGIN, I.TITLE, I.EVENT_LOCATION, I.DESCRIPTION,
            I.STATUS, I.ALL_DAY, I.ORIGINAL_ID, I.ORIGINAL_INSTANCE_TIME, I.RRULE, I.RDATE,
            I.IS_ORGANIZER, I.ORGANIZER, I.SELF_ATTENDEE_STATUS, I.ACCESS_LEVEL)
        val args = calendars.keys.map { it.toString() }.toTypedArray()
        val where = I.CALENDAR_ID + " IN (" + placeholders(args.size) + ") AND " + I.ALL_DAY + "=0"
        checkNotNull(cr.query(range.build(), fields, where, args, I.BEGIN + " ASC", signal)).use { c ->
            while (c.moveToNext()) {
                val source = calendars[c.id(I.CALENDAR_ID)] ?: continue
                c.candidate(source, p, now)?.let { add(it) }
            }
        }
    }

    private fun Cursor.candidate(source: Source, prefs: Preferences, now: Long): Candidate? {
        val start = id(I.BEGIN)
        if (start < now - RING_LIMIT - MINUTE || code(I.ALL_DAY) != 0 ||
            number(I.STATUS) == I.STATUS_CANCELED.toLong()) return null

        val cal = source.ref.key
        val eventId = id(I.EVENT_ID)
        val parent = number(I.ORIGINAL_ID)
        val series = seriesKey(cal, eventId, parent)
        val key = if (series == null) opaqueId("single", cal, eventId)
            else opaqueId("date", series, number(I.ORIGINAL_INSTANCE_TIME) ?: start)
        val organizer = text(I.ORGANIZER)
        val matchesOwner = organizer.isNotBlank() && source.owner.equals(organizer, ignoreCase = true)
        val owner = isOrganizer(source, organizer, matchesOwner)
        val lines = tagLines(text(I.DESCRIPTION))
        val event = Occurrence(
            key, cal, series, start, text(I.TITLE).ifBlank { "Untitled event" },
            text(I.EVENT_LOCATION), lines, owner, reply()
        )
        val trusted = owner && matchesOwner && source.fullAccess
        val checkTags = trusted && cal in prefs.privateTags && code(I.ACCESS_LEVEL) != I.ACCESS_PUBLIC
        return if (event.available) Candidate(event, eventId, parent, checkTags && lines.isNotBlank()) else null
    }

    private fun Cursor.seriesKey(calendar: String, eventId: Long, parent: Long?): String? {
        val recurring = parent != null || text(I.RRULE).isNotBlank() || text(I.RDATE).isNotBlank()
        return if (recurring) opaqueId("series", calendar, parent ?: eventId) else null
    }

    private fun Cursor.isOrganizer(source: Source, organizer: String, matchesOwner: Boolean): Boolean {
        val flag = number(I.IS_ORGANIZER)
        val self = flag == 1L || (flag == null && matchesOwner)
        return self && (organizer.isBlank() || matchesOwner || source.ref.account.equals(organizer, true))
    }

    private fun Cursor.reply() = when (code(I.SELF_ATTENDEE_STATUS)) {
        A.ATTENDEE_STATUS_ACCEPTED -> Reply.ACCEPTED
        A.ATTENDEE_STATUS_DECLINED -> Reply.DECLINED
        A.ATTENDEE_STATUS_TENTATIVE -> Reply.TENTATIVE
        else -> Reply.UNKNOWN
    }

    // Two matches suffice to reject ambiguous tags. Never retain the rest of the description.
    private fun tagLines(description: String): String {
        if (!description.contains("#alarm", true)) return ""
        val plain = if ('<' in description && '>' in description)
            Html.fromHtml(description, Html.FROM_HTML_MODE_COMPACT).toString() else description
        return plain.lineSequence().filter { it.trimStart().startsWith("#alarm", true) }
            .take(2).joinToString("\n") { line ->
                // Truncation could turn a malformed line into a valid command.
                line.trim().takeIf { it.length <= MAX_TAG_CHARS } ?: "#alarm?"
            }
    }

    // Query guest data only when a private tag would have an effect. Include the series
    // parent because a moved instance may have no attendee rows of its own.
    private fun findGuests(cr: ContentResolver, rows: List<Candidate>, signal: CancellationSignal): Set<Long> {
        val ids = rows.flatMap { listOfNotNull(it.eventId, it.parent) }.distinct()
        return buildSet {
            for (batch in ids.chunked(GUEST_BATCH_SIZE)) {
                val where = A.EVENT_ID + " IN (" + placeholders(batch.size) + ")"
                val args = batch.map { it.toString() }.toTypedArray()
                val cursor = cr.query(A.CONTENT_URI, arrayOf(A.EVENT_ID, A.ATTENDEE_RELATIONSHIP),
                    where, args, null, signal)
                if (cursor == null) { addAll(batch); continue }
                cursor.use {
                    while (it.moveToNext()) {
                        if (it.code(A.ATTENDEE_RELATIONSHIP) != A.RELATIONSHIP_ORGANIZER) add(it.id(A.EVENT_ID))
                    }
                }
            }
        }
    }
}
