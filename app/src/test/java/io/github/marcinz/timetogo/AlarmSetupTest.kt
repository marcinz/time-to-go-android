// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo

import io.github.marcinz.timetogo.alarm.Access
import io.github.marcinz.timetogo.ui.Gate
import io.github.marcinz.timetogo.ui.nextStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmSetupTest {
    @Test fun notificationsThenExactAlarmsOnFirstUse() {
        val initial = Access(calendar = true)
        assertEquals(Gate.ALERTS, initial.nextStep?.gate)
        val allowed = initial.copy(appNotifications = true)
        assertFalse(allowed.ready)
        assertEquals(Gate.ALARMS, allowed.nextStep?.gate)
        val complete = allowed.copy(exact = true)
        assertTrue(complete.ready)
        assertNull(complete.nextStep)
    }

    @Test fun blockedCategoryOpensThatCategoryOnceAppNotificationsAreOn() {
        val bothOff = Access(exact = true, departureChannel = false)
        assertEquals(Gate.ALERTS, bothOff.nextStep?.gate)
        val categoryOff = bothOff.copy(appNotifications = true)
        assertFalse(categoryOff.notifications)
        assertEquals(Gate.DEPARTURES, categoryOff.nextStep?.gate)
        assertTrue(categoryOff.copy(departureChannel = true).ready)
    }

    @Test fun everySchedulingBlockerHasAnActionAndOptionalSettingsNeverBlock() {
        val options = listOf(false, true)
        for (notifications in options) for (channel in options) for (alarms in options) {
            val access = Access(appNotifications = notifications, departureChannel = channel, exact = alarms)
            assertEquals(alarms && notifications && channel, access.ready)
            assertEquals(access.ready, access.nextStep == null)
            val others = access.copy(calendar = true, volume = 4, quiet = true, fullScreen = true,
                alarmPopup = true, preparation = true)
            assertEquals(access.nextStep, others.nextStep)
        }
    }
}
