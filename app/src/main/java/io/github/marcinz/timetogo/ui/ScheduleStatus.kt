// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.ScreenState
import io.github.marcinz.timetogo.alarm.SystemAlarms
import io.github.marcinz.timetogo.core.MINUTE
import io.github.marcinz.timetogo.core.Ticket

@Composable
internal fun RingingCard(s: ScreenState, t: Ticket, now: Long) {
    val c = LocalContext.current
    SheetCard {
        Text("Alarm ringing", style = MaterialTheme.typography.headlineSmall)
        Text(s.title(t))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (t.maySnooze(now, s.boot.snooze)) FilledTonalButton(
                onClick = { Controller.dispatch(c, SystemAlarms.SNOOZE, t.token) }) {
                Text("Snooze " + s.boot.snooze + " min")
            }
            Button(onClick = { Controller.dispatch(c, SystemAlarms.STOP, t.token) }) { Text("Stop") }
        }
    }
}

@Composable
internal fun ScheduleStatus(s: ScreenState, now: Long, showStatus: Boolean, testing: Boolean, gate: (Gate) -> Unit) {
    val c = LocalContext.current
    val missing = remember(s.prefs, s.rows, now / MINUTE) { s.prefs.unmatched(s.rows, now) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        s.warning?.let { warning -> Advisory(warning) { Controller.refresh(c) } }
        if (showStatus) AlarmReadinessLine(s, now, testing, gate)
        if (s.access.calendar && s.warning == null && missing.isNotEmpty()) {
            val first = missing.first()
            val at = dayLabel(first.start, now) + " " + c.clock(first.start)
            val count = if (missing.size == 1) "One saved choice has" else "${missing.size} saved choices have"
            Advisory("$count no matching event ($at). If it was rebooked, check the new event below.")
        }
    }
}

@Composable
private fun AlarmReadinessLine(s: ScreenState, now: Long, testing: Boolean, gate: (Gate) -> Unit) {
    val a = s.access
    when {
        !a.notifications -> Advisory("Alarms paused. Allow notifications and the Time to leave channel.") {
            gate(Gate.ALERTS)
        }
        !a.exact -> Advisory("Alarms paused. Allow Alarms & reminders for exact timing.") { gate(Gate.ALARMS) }
        a.volume == 0 -> Advisory("Alarm volume is zero. Turn it up to hear departures.") { gate(Gate.VOLUME) }
        !a.alarmPopup -> Advisory("Allow pop-ups on Time to leave to see alarm controls.") { gate(Gate.POPUP) }
        !a.fullScreen -> Advisory("Allow full-screen alarms to see controls on the lock screen.") {
            gate(Gate.FULL_SCREEN)
        }
        a.quiet -> Advisory("A quiet mode is on. Check whether alarms are allowed.") { gate(Gate.QUIET) }
        s.prefs.prep > 0 && !a.preparation ->
            Advisory("Get ready notifications are off. Departure alarms are still on.") { gate(Gate.PREP) }
        s.boot.checked > 0L -> LastChecked(s.boot.checked, now, testing)
    }
}

@Composable
private fun LastChecked(checked: Long, now: Long, testing: Boolean) {
    val c = LocalContext.current
    val day = if (localDate(now) == localDate(checked)) "" else dayLabel(checked, now) + " "
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Detail("Calendar checked " + day + c.clock(checked), Modifier.weight(1f))
        TextButton(onClick = {
            if (testing) Controller.cancelTest(c) else Controller.test(c)
        }) { Text(if (testing) "Cancel test" else "Test alarm") }
    }
}
