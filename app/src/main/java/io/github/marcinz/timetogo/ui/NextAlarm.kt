// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.marcinz.timetogo.alarm.ScreenState
import io.github.marcinz.timetogo.core.Phase
import io.github.marcinz.timetogo.core.Ticket

@Composable
internal fun Hero(s: ScreenState, linked: Boolean, now: Long, openAccess: () -> Unit, edit: (Ticket) -> Unit) {
    val t = s.next
    Surface(shape = RoundedCornerShape(32.dp), color = Pine, contentColor = Color.White,
        modifier = Modifier.fillMaxWidth()) {
        Box {
            Horizon(Modifier.width(126.dp).height(115.dp).align(Alignment.BottomEnd))
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Alarm, null, tint = Mint, modifier = Modifier.size(19.dp))
                    Text(nextLabel(t, s.scheduled, linked), color = Mint, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
                if (t == null) EmptyHero(linked, s.access.calendar, openAccess)
                else NextAlarm(s, t, now, edit)
            }
        }
    }
}

private fun nextLabel(t: Ticket?, scheduled: Boolean, linked: Boolean) = when {
    t != null && !scheduled -> "Alarm not scheduled"
    t?.test == true && t.phase == Phase.SNOOZED -> "Test snoozed until"
    t?.test == true -> "Test alarm"
    t?.phase == Phase.SNOOZED -> "Snoozed until"
    t != null -> "Next departure"
    linked -> "Next alarm"
    else -> "Departure alarms"
}

@Composable
private fun EmptyHero(linked: Boolean, calendar: Boolean, openAccess: () -> Unit) {
    Text(if (linked) "No alarms scheduled" else "Leave on time",
        style = MaterialTheme.typography.headlineSmall, fontSize = 29.sp, lineHeight = 34.sp)
    Spacer(Modifier.height(8.dp))
    Text(when {
        linked -> "Tap an event below to set an alarm."
        calendar -> "Pick the calendars you want to use."
        else -> CALENDAR_NOTICE
    }, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 42.dp))
    Spacer(Modifier.height(22.dp))
    if (!linked) Button(onClick = openAccess, modifier = Modifier.padding(end = 78.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Pine)) {
        Text(if (calendar) "Choose calendars" else "Allow calendar")
    } else Spacer(Modifier.height(22.dp))
}

@Composable
private fun NextAlarm(s: ScreenState, t: Ticket, now: Long, edit: (Ticket) -> Unit) {
    val c = LocalContext.current
    val slot = s.find(t.key)
    val at = t.wakeAt.coerceAtLeast(now)
    val time = if (t.test && t.phase != Phase.SNOOZED) "In " + secondsLeft(t.wakeAt, now) + " sec" else c.clock(at)
    Text(time, fontSize = 43.sp, lineHeight = 49.sp,
        fontWeight = FontWeight.Medium, letterSpacing = (-1.3).sp)
    val description = when {
        !t.test -> dayLabel(at, now) + " · " + s.title(t)
        s.scheduled -> "Your phone will ring"
        else -> "Check alarm access"
    }
    Text(description, style = MaterialTheme.typography.titleMedium, maxLines = 2,
        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = 60.dp))
    if (slot != null) Text(slot.selection.reason + " · " + leadText(slot.selection.lead ?: 0) +
        slot.selection.speechSummary(s.prefs.speech),
        color = Mint, style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(end = 78.dp, top = 4.dp))
    t.nextPrep(now)?.let { Text("Get ready at " + c.clock(it), color = Mint,
        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(end = 80.dp, top = 2.dp)) }
    Spacer(Modifier.height(14.dp))
    Button(onClick = { edit(t) }, colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Pine),
        modifier = Modifier.padding(end = 92.dp)) {
        Text(if (t.test) "Cancel test" else "Review alarm")
    }
}
