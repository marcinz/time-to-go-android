// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo

import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.marcinz.timetogo.alarm.Access
import io.github.marcinz.timetogo.alarm.Alerts
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.RingService
import io.github.marcinz.timetogo.core.MINUTE
import io.github.marcinz.timetogo.core.Phase
import io.github.marcinz.timetogo.data.LocalStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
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

/**
 * Use only on an isolated emulator. These checks operate real AlarmManager notifications,
 * including the exact PendingIntents offered to a connected Wear OS watch.
 */
@RunWith(AndroidJUnit4::class)
class DeliveryTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val nm get() = c.getSystemService(NotificationManager::class.java)

    @Before fun ready() {
        Assume.assumeTrue(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        assertTrue(c.packageName.endsWith(".debug"))
        Alerts.channels(c)
        val ready = CountDownLatch(1)
        Controller.refresh(c, finished = { ready.countDown() })
        assertTrue(ready.await(8, TimeUnit.SECONDS))
        assertTrue("Grant notifications and exact alarms first", Access.read(c).ready)
    }

    private fun until(label: String, timeout: Long = 5000, satisfied: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + timeout
        while (!satisfied()) {
            if (SystemClock.elapsedRealtime() >= end) fail("Timed out waiting for $label")
            SystemClock.sleep(80)
        }
    }

    private fun current() = Controller.state.value.boot.tickets.firstOrNull { it.test }
    private fun notification() = nm.activeNotifications.firstOrNull {
        it.notification.channelId == Alerts.DEPARTURES && it.tag == current()?.token
    }?.notification

    @Test fun noRemoteOrWriteAccess() {
        @Suppress("DEPRECATION")
        val list = c.packageManager.getPackageInfo(c.packageName, PackageManager.GET_PERMISSIONS)
            .requestedPermissions.orEmpty()
        for (forbidden in listOf("INTERNET", "WRITE_CALENDAR", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION"))
            assertFalse(forbidden, "android.permission.$forbidden" in list)
    }

    @Test fun notificationActionsActOnlyOnCurrentRing() {
        try {
            Controller.test(c)
            until("test scheduled") { current()?.armed == true }
            val first = current()!!
            until("alarm notification", 23000) { notification() != null && RingService.running }
            val started = current()!!
            assertEquals(Phase.RINGING, started.phase)
            assertTrue(started.ringingSince - first.due in 0..10000)
            val card = notification()!!
            assertEquals(0, card.flags and (Notification.FLAG_LOCAL_ONLY or Notification.FLAG_ONGOING_EVENT))
            assertEquals(Notification.CATEGORY_ALARM, card.category)
            assertNotNull(card.publicVersion)
            assertEquals(Access.read(c).fullScreen, card.fullScreenIntent != null)
            assertNotNull(card.contentIntent)
            assertNull("Swiping away a card cannot send a stop command", card.deleteIntent)
            assertEquals(Notification.VISIBILITY_PRIVATE, card.visibility)
            val posted = nm.activeNotifications.single {
                it.tag == first.token && it.notification.channelId == Alerts.DEPARTURES
            }
            nm.cancel(posted.tag, posted.id)
            until("card dismissed") { notification() == null }
            SystemClock.sleep(450)
            assertTrue(current()?.active == true && RingService.running)
            assertTrue(nm.activeNotifications.any { it.id == Alerts.FOREGROUND_ID })
            val snooze = card.actions.single { it.title.startsWith("Snooze") }.actionIntent
            val stop = card.actions.single { it.title == "Stop" }.actionIntent
            val pressedAt = System.currentTimeMillis()
            snooze.send()
            until("snoozed and stopped") { current()?.phase == Phase.SNOOZED && !RingService.running }
            val second = current()!!
            assertNotEquals(first.token, second.token)
            assertTrue(second.snoozeAt - pressedAt - Controller.state.value.boot.snooze * MINUTE in 0..5000)
            stop.send()
            snooze.send()
            val done = CountDownLatch(1)
            Controller.refresh(c, finished = { done.countDown() })
            assertTrue(done.await(8, TimeUnit.SECONDS))
            assertEquals(second, current())
            Controller.test(c)
            until("new test") { current()?.phase == Phase.WAITING }
            until("second ring", 23000) { notification() != null && RingService.running }
            stop.send()
            SystemClock.sleep(400)
            assertTrue(current()?.active == true)
            notification()!!.actions.single { it.title == "Stop" }.actionIntent.send()
            until("stopped") { current() == null && !RingService.running }
            assertTrue(nm.activeNotifications.none { it.tag == first.token || it.tag == second.token })
        } finally {
            Controller.cancelTest(c)
        }
    }

    @Test fun bootStoreHasNoCalendarText() {
        val base = c.createDeviceProtectedStorageContext().noBackupFilesDir
        val path = java.io.File(base, "alarms.json")
        val contents = path.readText()
        val state = Controller.state.value
        assertFalse(contents.contains("@"))
        for (r in state.rows) {
            if (r.event.title.length > 4) assertFalse(contents.contains(r.event.title))
            if (r.event.location.length > 4) assertFalse(contents.contains(r.event.location))
        }
        assertEquals(state.boot, LocalStore(c).readBoot())
        assertEquals(state.prefs, LocalStore(c).readPreferences())
    }
}
