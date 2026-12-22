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
import io.github.marcinz.timetogo.core.*
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

const val LOOKAHEAD = 45

data class CalendarSnapshot(val calendars: List<CalendarRef>, val rows: List<Row>)

private data class Source(val ref: CalendarRef, val owner: String, val fullAccess: Boolean)
private data class Candidate(val event: Occurrence, val eventId: Long, val parent: Long?, val checkSolo: Boolean)
private fun Cursor.text(i: Int) = getString(i).orEmpty()
private fun Cursor.number(i: Int) = if (isNull(i)) null else getLong(i)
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
                val id = c.getLong(0)
                val cal = CalendarRef(id, opaqueId("cal", c.text(3), c.text(2), c.text(4), id),
                    c.text(1).ifBlank { "Calendar $id" }, c.text(2))
                add(Source(cal, c.text(4), c.getInt(5) >= C.CAL_ACCESS_OWNER))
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
                if (c.number(6) == I.STATUS_CANCELED.toLong() || c.getInt(7) != 0) continue
                val source = calendars[c.getLong(0)] ?: continue
                val cal = source.ref.key
                val eventId = c.getLong(1)
                val start = c.getLong(2)
                if (start < now - RING_LIMIT - MINUTE) continue
                val parent = c.number(8)
                val series = if (parent != null || c.text(10).isNotBlank() || c.text(11).isNotBlank())
                    opaqueId("series", cal, parent ?: eventId) else null
                val key = if (series == null) opaqueId("single", cal, eventId)
                    else opaqueId("date", series, c.number(9) ?: start)
                val org = c.text(13)
                val matchesOwner = org.isNotBlank() && source.owner.equals(org, ignoreCase = true)
                val owner = (c.number(12) == 1L || (c.isNull(12) && matchesOwner)) &&
                    (org.isBlank() || matchesOwner || source.ref.account.equals(org, true))
                val reply = when (c.getInt(14)) {
                    A.ATTENDEE_STATUS_ACCEPTED -> Reply.ACCEPTED
                    A.ATTENDEE_STATUS_DECLINED -> Reply.DECLINED
                    A.ATTENDEE_STATUS_TENTATIVE -> Reply.TENTATIVE
                    else -> Reply.UNKNOWN
                }
                val checkTags = cal in p.privateTags && owner && source.fullAccess &&
                    c.getInt(15) != I.ACCESS_PUBLIC && matchesOwner
                // Only retain tag lines in memory, never the rest of the description.
                val desc = c.text(5)
                val lines = if (desc.contains("#alarm", true)) {
                    val plain = if (desc.contains('<') && desc.contains('>'))
                        Html.fromHtml(desc, Html.FROM_HTML_MODE_COMPACT).toString() else desc
                    plain.lineSequence().filter { it.trimStart().startsWith("#alarm", true) }
                        .take(2).joinToString("\n") { it.trim().take(100) }
                } else ""
                val event = Occurrence(key, cal, series, start, c.text(3).ifBlank { "Untitled event" },
                    c.text(4), lines, owner, reply)
                if (event.available) add(Candidate(event, eventId, parent, checkTags && lines.isNotBlank()))
            }
        }
    }

    // Query guest data only when a private tag would have an effect. Include the series
    // parent because a moved instance may have no attendee rows of its own.
    private fun findGuests(cr: ContentResolver, rows: List<Candidate>, signal: CancellationSignal): Set<Long> {
        val ids = rows.flatMap { listOfNotNull(it.eventId, it.parent) }.distinct()
        return buildSet {
            for (batch in ids.chunked(200)) {
                val where = A.EVENT_ID + " IN (" + placeholders(batch.size) + ")"
                val args = batch.map { it.toString() }.toTypedArray()
                val cursor = cr.query(A.CONTENT_URI, arrayOf(A.EVENT_ID, A.ATTENDEE_RELATIONSHIP),
                    where, args, null, signal)
                if (cursor == null) { addAll(batch); continue }
                cursor.use {
                    while (it.moveToNext()) {
                        if (it.getInt(1) != A.RELATIONSHIP_ORGANIZER) add(it.getLong(0))
                    }
                }
            }
        }
    }
}
