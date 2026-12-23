// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ContentUris
import android.content.ContentValues
import android.os.Build
import android.os.SystemClock
import android.provider.CalendarContract
import android.provider.CalendarContract.Attendees as A
import android.provider.CalendarContract.Calendars as C
import android.provider.CalendarContract.Events as E
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.marcinz.timetogo.alarm.Alerts
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.SystemAlarms
import io.github.marcinz.timetogo.core.DAY
import io.github.marcinz.timetogo.core.Field
import io.github.marcinz.timetogo.core.MINUTE
import io.github.marcinz.timetogo.core.Origin
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.Rule
import io.github.marcinz.timetogo.data.CalendarReader
import io.github.marcinz.timetogo.data.LocalStore
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// Shell permissions belong to the test harness on a disposable virtual device only.
// The application itself never requests permission to edit a calendar.
@RunWith(AndroidJUnit4::class)
class CalendarProviderTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val cr = app.contentResolver
    private val shell = instrumentation.uiAutomation
    private val account = "fixture-" + UUID.randomUUID() + "@example.invalid"
    private val uri = C.CONTENT_URI.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(C.ACCOUNT_NAME, account)
        .appendQueryParameter(C.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()
    private val syncEvents = E.CONTENT_URI.buildUpon()
        .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
        .appendQueryParameter(C.ACCOUNT_NAME, account)
        .appendQueryParameter(C.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL).build()
    private var calendar = -1L
    private val now = System.currentTimeMillis() / 1000 * 1000
    private val start = now + 3 * DAY
    private lateinit var p: Preferences

    @Before fun createFixture() {
        Assume.assumeTrue(Build.HARDWARE in setOf("ranchu", "goldfish") && app.packageName.endsWith(".debug"))
        shell.adoptShellPermissionIdentity(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        calendar = ContentUris.parseId(cr.insert(uri, ContentValues().apply {
            put(C.ACCOUNT_NAME, account)
            put(C.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(C.OWNER_ACCOUNT, account)
            put(C.NAME, "test")
            put(C.CALENDAR_DISPLAY_NAME, "Fixture")
            put(C.CALENDAR_ACCESS_LEVEL, C.CAL_ACCESS_OWNER)
            put(C.SYNC_EVENTS, 1)
            put(C.VISIBLE, 1)
            put(C.CALENDAR_TIME_ZONE, "UTC")
            put(C.CALENDAR_COLOR, -65536)
        })!!)
        val key = CalendarReader.read(cr, Preferences(), now).calendars.single { it.id == calendar }.key
        p = Preferences(selected = setOf(key), privateTags = setOf(key))
    }

    @After fun removeFixture() {
        if (calendar >= 0) {
            try { cr.delete(ContentUris.withAppendedId(uri, calendar), null, null) }
            finally { shell.dropShellPermissionIdentity() }
        } else if (Build.HARDWARE in setOf("ranchu", "goldfish")) shell.dropShellPermissionIdentity()
    }

    private fun add(owned: Boolean = true, recurring: Boolean = false, custom: ContentValues.() -> Unit = {}): Long {
        val values = ContentValues().apply {
            put(E.CALENDAR_ID, calendar)
            put(E._SYNC_ID, if (recurring) "fixture-series" else UUID.randomUUID().toString())
            put(E.TITLE, "Lesson")
            put(E.DESCRIPTION, "Notes\n#alarm30")
            put(E.DTSTART, start)
            put(E.EVENT_TIMEZONE, "UTC")
            put(E.ORGANIZER, if (owned) account else "teacher@example.invalid")
            put(E.IS_ORGANIZER, if (owned) 1 else 0)
            put(E.HAS_ATTENDEE_DATA, 1)
            put(E.STATUS, E.STATUS_CONFIRMED)
            if (recurring) {
                put(E.DURATION, "PT45M")
                put(E.RRULE, "FREQ=WEEKLY;COUNT=3")
            } else put(E.DTEND, start + 45 * MINUTE)
            custom()
        }
        return ContentUris.parseId(cr.insert(syncEvents, values)!!)
    }

    private fun guest(id: Long, email: String) = cr.insert(A.CONTENT_URI, ContentValues().apply {
        put(A.EVENT_ID, id)
        put(A.ATTENDEE_EMAIL, email)
        put(A.ATTENDEE_TYPE, A.TYPE_REQUIRED)
        put(A.ATTENDEE_RELATIONSHIP, A.RELATIONSHIP_ATTENDEE)
        put(A.ATTENDEE_STATUS, A.ATTENDEE_STATUS_ACCEPTED)
    })!!

    private fun rows() = CalendarReader.read(cr, p, now).rows

    private fun settle() {
        val ready = CountDownLatch(1)
        Controller.refresh(app, finished = { ready.countDown() })
        assertTrue(ready.await(10, TimeUnit.SECONDS))
        assertNull(Controller.state.value.warning)
    }

    @Test fun missingAlarmAccessCancelsTheTriggerButKeepsTheSavedChoice() {
        val store = LocalStore(app)
        val original = store.readPreferences()
        val alarms = app.getSystemService(AlarmManager::class.java)
        add()
        val key = rows().single().event.key
        val due = start - 15 * MINUTE
        try {
            Controller.edit(app) { p.setChoice(key, 15) }
            settle()
            val access = Controller.state.value.access
            assertTrue(access.ready)
            // Simulate each denial without revoking permissions from the running test process.
            for (blocked in listOf(access.copy(appNotifications = false), access.copy(departureChannel = false),
                access.copy(exact = false))) {
                assertEquals(due, alarms.nextAlarmClock.triggerTime)
                assertFalse(SystemAlarms.replace(app, store.readBoot().tickets, blocked, now))
                assertNotEquals(app.packageName, alarms.nextAlarmClock?.showIntent?.creatorPackage)
                assertEquals(15, store.readPreferences().choices[key])
                settle()
                assertEquals(due, alarms.nextAlarmClock.triggerTime)
            }
        } finally {
            Controller.edit(app) { original }
            settle()
        }
    }

    @Test fun preparationDismissalAndCalendarChangesReachAlarmManager() {
        val original = LocalStore(app).readPreferences()
        val due = now + 5 * MINUTE + 6500
        val whenToStart = due + 30 * MINUTE
        val id = add {
            put(E.DTSTART, whenToStart)
            put(E.DTEND, whenToStart + 45 * MINUTE)
        }
        val item = ContentUris.withAppendedId(syncEvents, id)
        val alarms = app.getSystemService(AlarmManager::class.java)
        val notices = app.getSystemService(NotificationManager::class.java)
        try {
            Controller.edit(app) { p.copy(prep = 5) }
            settle()
            val t = Controller.state.value.next!!
            assertEquals(due, t.due)
            assertEquals(due, alarms.nextAlarmClock.triggerTime)
            fun prepared() = notices.activeNotifications.firstOrNull {
                it.tag == t.token && it.notification.channelId == Alerts.PREPARATION
            }
            val limit = SystemClock.elapsedRealtime() + 15000
            while (prepared() == null && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(100)
            val notice = requireNotNull(prepared()) { "Get ready notification did not arrive" }
            assertTrue(System.currentTimeMillis() >= t.prepare)
            assertFalse(Controller.state.value.next!!.active)
            notices.cancel(notice.tag, notice.id)
            settle()
            assertNull(prepared())
            assertTrue(Controller.state.value.next!!.shown)
            assertEquals(due, alarms.nextAlarmClock.triggerTime)
            cr.update(item, ContentValues().apply {
                put(E.DTSTART, whenToStart + 15 * MINUTE)
                put(E.DTEND, whenToStart + 60 * MINUTE)
            }, null, null)
            settle()
            val changed = Controller.state.value.next!!
            assertNotEquals(t.token, changed.token)
            assertFalse(changed.shown)
            assertEquals(t.prepare + 15 * MINUTE, changed.prepare)
            assertEquals(due + 15 * MINUTE, alarms.nextAlarmClock.triggerTime)
            cr.update(item, ContentValues().apply { put(E.STATUS, E.STATUS_CANCELED) }, null, null)
            settle()
            assertNull(Controller.state.value.next)
            assertNotEquals(app.packageName, alarms.nextAlarmClock?.showIntent?.creatorPackage)
        } finally {
            Controller.edit(app) { original }
            settle()
        }
    }

    @Test fun privateTagStopsWhenGuestIsAdded() {
        val id = add()
        val row = rows().single()
        assertEquals(Origin.TAG, row.selection.origin)
        assertEquals("#alarm30", row.event.description)
        assertEquals(start - 30 * MINUTE, row.selection.time(row.event))
        guest(id, "guest@example.invalid")
        val shared = rows().single()
        assertFalse(shared.selection.enabled)
        assertNotNull(shared.selection.tagWarning)
    }

    @Test fun malformedTagCannotBecomeValidByTruncation() {
        add { put(E.DESCRIPTION, "#alarm30" + " ".repeat(120) + "ignore this") }
        val row = rows().single()
        assertFalse(row.selection.enabled)
        assertNotNull(row.selection.tagWarning)
        assertFalse(row.event.description.contains("ignore this"))
    }

    @Test fun publicEventsCannotUseTagsEvenOnAnOwnerCalendar() {
        add { put(E.ACCESS_LEVEL, E.ACCESS_PUBLIC) }
        val row = rows().single()
        assertFalse(row.selection.enabled)
        assertNotNull(row.selection.tagWarning)
    }

    @Test fun invitationRequiresAcceptanceAndCannotSupplyTags() {
        val id = add(owned = false)
        p = p.copy(rules = listOf(Rule("r", "Lesson", Field.TITLE, p.selected, 20)))
        assertFalse(rows().single().selection.enabled)
        val invitation = guest(id, account)
        assertEquals(Origin.RULE, rows().single().selection.origin)
        cr.update(invitation, ContentValues().apply { put(A.ATTENDEE_STATUS, A.ATTENDEE_STATUS_TENTATIVE) }, null, null)
        assertFalse(rows().single().selection.enabled)
        cr.update(invitation, ContentValues().apply { put(A.ATTENDEE_STATUS, A.ATTENDEE_STATUS_DECLINED) }, null, null)
        assertTrue(rows().isEmpty())
    }

    @Test fun movedExceptionRetainsPrivateOverrideAndSeries() {
        val master = add(recurring = true)
        val original = rows()
        assertEquals(3, original.size)
        val first = original.first().event
        p = p.setChoice(first.series!!, 45).setChoice(first.key, 15)
        val moved = start - DAY + 15 * MINUTE
        val exception = add {
            put(E.ORIGINAL_ID, master)
            put(E.ORIGINAL_SYNC_ID, "fixture-series")
            put(E.ORIGINAL_INSTANCE_TIME, start)
            put(E.ORIGINAL_ALL_DAY, 0)
            put(E.DTSTART, moved)
            put(E.DTEND, moved + 45 * MINUTE)
        }
        val later = rows()
        if (later.size != 3) {
            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(builder, now - DAY)
            ContentUris.appendId(builder, now + 45 * DAY)
            val raw = cr.query(builder.build(), arrayOf(E.CALENDAR_ID, CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.BEGIN, E.ORIGINAL_ID, E.ORIGINAL_INSTANCE_TIME,
                E.RRULE, E.STATUS), "calendar_id=?", arrayOf(calendar.toString()), null)!!
                .use { android.database.DatabaseUtils.dumpCursorToString(it) }
            val masters = cr.query(E.CONTENT_URI, arrayOf(E._ID, E.DTSTART, E.RRULE, E.ORIGINAL_ID,
                E.ORIGINAL_INSTANCE_TIME, E.STATUS), "calendar_id=?", arrayOf(calendar.toString()), null)!!
                .use { android.database.DatabaseUtils.dumpCursorToString(it) }
            fail("Expected three dates. Provider output: $raw events: $masters")
        }
        assertEquals(first.key, later.first().event.key)
        assertEquals(moved - 15 * MINUTE, later.first().selection.time(later.first().event))
        assertEquals(45, later[1].selection.lead)
        cr.update(ContentUris.withAppendedId(syncEvents, exception),
            ContentValues().apply { put(E.STATUS, E.STATUS_CANCELED) }, null, null)
        assertEquals(2, rows().size)
        assertTrue(rows().none { it.event.key == first.key })
    }

    @Test fun ignoreAllDayAndExcludedCalendars() {
        add {
            put(E.ALL_DAY, 1)
            put(E.DTSTART, start / DAY * DAY)
            put(E.DTEND, start / DAY * DAY + DAY)
        }
        assertTrue(rows().isEmpty())
        add()
        assertEquals(1, rows().size)
        p = p.copy(selected = emptySet())
        assertTrue(rows().isEmpty())
    }
}
