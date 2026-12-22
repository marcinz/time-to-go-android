// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.marcinz.timetogo.alarm.*
import io.github.marcinz.timetogo.core.*
import io.github.marcinz.timetogo.core.Row as Appointment
import io.github.marcinz.timetogo.data.LOOKAHEAD

@Composable
fun SchedulePage(s: ScreenState, now: Long, gate: (Gate) -> Unit, settings: () -> Unit) {
    val c = LocalContext.current
    var focused by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val byId = remember(s.boot.tickets) { s.boot.tickets.associateBy { it.key } }
    val rows = remember(s.rows, byId, query, filter, now / MINUTE) {
        s.rows.filter {
            it.event.start > now &&
                (!filter || byId[it.event.key]?.let { t -> t.armed || t.active } == true) &&
                (query.isBlank() || it.event.title.contains(query, true) || it.event.location.contains(query, true))
        }
    }
    val linked = s.access.calendar && s.calendars.any { it.key in s.prefs.selected }
    val missing = remember(s.prefs, s.rows, now / MINUTE) { s.prefs.unmatched(s.rows, now) }
    val openAccess: () -> Unit = { if (s.access.calendar) settings() else gate(Gate.CALENDAR) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (s.active.isNotEmpty()) {
            items(s.active, key = { "ring-" + it.token }) { t ->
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
        }
        item {
            Hero(s, linked, now, openAccess) { ticket ->
                when {
                    ticket.test -> Controller.cancelTest(c)
                    s.find(ticket.key) != null -> focused = ticket.key
                    else -> settings()
                }
            }
        }
        s.warning?.let { warning -> item { Advisory(warning) { Controller.refresh(c) } } }
        if (linked || s.next != null) {
            item {
                when {
                    !s.access.notifications -> Advisory("Alarms paused. Allow notifications and the Time to leave channel.") {
                        gate(Gate.ALERTS)
                    }
                    !s.access.exact -> Advisory("Alarms paused. Allow Alarms & reminders for exact timing.") { gate(Gate.ALARMS) }
                    s.access.volume == 0 -> Advisory("Alarm volume is zero. Turn it up to hear departures.") { gate(Gate.VOLUME) }
                    !s.access.alarmPopup -> Advisory("Allow pop-ups on Time to leave to see alarm controls.") { gate(Gate.POPUP) }
                    !s.access.fullScreen -> Advisory("Allow full-screen alarms to see controls on the lock screen.") { gate(Gate.FULL_SCREEN) }
                    s.access.quiet -> Advisory("A quiet mode is on. Check whether alarms are allowed.") { gate(Gate.QUIET) }
                    s.prefs.prep > 0 && !s.access.preparation ->
                        Advisory("Get ready notifications are off. Departure alarms are still on.") { gate(Gate.PREP) }
                    s.boot.checked > 0L -> Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Detail("Calendar checked " + (if (localDate(now) == localDate(s.boot.checked)) "" else dayLabel(s.boot.checked) + " ") +
                            c.clock(s.boot.checked), Modifier.weight(1f))
                        TextButton(onClick = {
                            if (byId.containsKey(TEST_ID)) Controller.cancelTest(c) else Controller.test(c)
                        }) { Text(if (byId.containsKey(TEST_ID)) "Cancel test" else "Test alarm") }
                    }
                }
            }
        }
        if (s.access.calendar && s.warning == null && missing.isNotEmpty()) item {
            val first = missing.first()
            val at = dayLabel(first.start, now) + " " + c.clock(first.start)
            val count = if (missing.size == 1) "One saved choice has" else "${missing.size} saved choices have"
            Advisory("$count no matching event ($at). If it was rebooked, check the new event below.")
        }
        if (!linked) {
            item {
                SheetCard {
                    Text("Only the events you choose", style = MaterialTheme.typography.titleMedium)
                    Detail("Select one date or a whole series. Add a rule for repeat trips, or put #alarm30 in a private event.")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Symbol(Icons.Rounded.Lock)
                        Detail("Read-only access. Your schedule stays on this phone.", Modifier.weight(1f))
                    }
                    TextButton(onClick = settings) { Text("Set up a test alarm") }
                }
            }
        } else {
            item {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Upcoming", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                        IconButton(onClick = { searching = !searching; query = "" }) {
                            Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                                if (searching) "Close search" else "Search events")
                        }
                    }
                    if (searching) OutlinedTextField(query, { query = it }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                        placeholder = { Text("Search title or location") })
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(selected = !filter, onClick = { filter = false }, label = { Text("All events") })
                        FilterChip(selected = filter, onClick = { filter = true }, label = { Text("Alarms only") },
                            leadingIcon = { Icon(Icons.Rounded.Alarm, null, Modifier.size(18.dp)) })
                    }
                }
            }
            if (rows.isEmpty()) item {
                SheetCard {
                    Text(if (query.isNotBlank()) "No matches" else if (filter) "No alarms selected" else "Nothing coming up",
                        style = MaterialTheme.typography.titleMedium)
                    Detail(if (filter) "Choose All events to set a departure." else
                        "Showing timed events for the next $LOOKAHEAD days. Check the calendars in Settings.")
                }
            }
            rows.groupBy { localDate(it.event.start) }.forEach { (date, daily) ->
                item(key = "d-$date") { Label(dayLabel(daily.first().event.start, now), Modifier.padding(start = 5.dp)) }
                items(daily, key = { it.event.key }) { row ->
                    EventTile(row, byId[row.event.key], s.scheduled) { focused = row.event.key }
                }
            }
        }
    }
    focused?.let { id ->
        val row = s.find(id)
        if (row != null) EventEditor(s, row) { focused = null }
        else LaunchedEffect(id) { focused = null }
    }
}

@Composable
private fun Hero(s: ScreenState, linked: Boolean, now: Long, openAccess: () -> Unit, edit: (Ticket) -> Unit) {
    val c = LocalContext.current
    val t = s.next
    val slot = t?.let { s.find(it.key) }
    Surface(shape = RoundedCornerShape(32.dp), color = Pine, contentColor = Color.White,
        modifier = Modifier.fillMaxWidth()) {
        Box {
            Horizon(Modifier.width(126.dp).height(115.dp).align(Alignment.BottomEnd))
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Alarm, null, tint = Mint, modifier = Modifier.size(19.dp))
                    val label = when {
                        t != null && !s.scheduled -> "Alarm paused"
                        t?.test == true && t.phase == Phase.SNOOZED -> "Test snoozed until"
                        t?.test == true -> "Test alarm"
                        t?.phase == Phase.SNOOZED -> "Snoozed until"
                        t != null -> "Next departure"
                        linked -> "Next alarm"
                        else -> "Departure alarms"
                    }
                    Text(label, color = Mint, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(12.dp))
                if (t == null) {
                    Text(if (linked) "No alarms scheduled" else "Leave on time",
                        style = MaterialTheme.typography.headlineSmall, fontSize = 29.sp, lineHeight = 34.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(when {
                        linked -> "Tap an event below to set an alarm."
                        s.access.calendar -> "Pick the calendars you want to use."
                        else -> "Choose which calendar events should ring when it’s time to go."
                    }, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 42.dp))
                    Spacer(Modifier.height(22.dp))
                    if (!linked) Button(onClick = openAccess, modifier = Modifier.padding(end = 78.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Pine)) {
                        Text(if (s.access.calendar) "Choose calendars" else "Allow calendar")
                    } else Spacer(Modifier.height(22.dp))
                } else {
                    val at = t.wakeAt.coerceAtLeast(now)
                    Text(if (t.test && t.phase != Phase.SNOOZED) "In " + ((t.wakeAt - now).coerceAtLeast(0) + 999) / 1000 + " sec"
                        else c.clock(at), fontSize = 43.sp, lineHeight = 49.sp,
                        fontWeight = FontWeight.Medium, letterSpacing = (-1.3).sp)
                    Text(if (t.test) if (s.scheduled) "Your phone will ring" else "Check alarm access"
                        else dayLabel(at, now) + " · " + s.title(t),
                        style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 60.dp))
                    if (slot != null) Text(slot.selection.reason + " · " + leadText(slot.selection.lead ?: 0),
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
            }
        }
    }
}

@Composable
private fun EventTile(row: Appointment, ticket: Ticket?, scheduled: Boolean, open: () -> Unit) {
    val c = LocalContext.current
    val e = row.event
    val enabled = ticket?.armed == true
    Surface(onClick = open, color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Label(c.clock(e.start))
                    if (e.series != null) Icon(Icons.Rounded.Repeat, "Recurring", Modifier.size(15.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                if (e.location.isNotBlank()) Text(e.location, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                val status = when {
                    ticket?.phase == Phase.DONE -> "Stopped"
                    ticket?.active == true -> "Ringing"
                    ticket?.phase == Phase.SNOOZED -> "Snoozed"
                    enabled || row.selection.skipped -> row.selection.reason
                    row.selection.tagWarning != null -> "Tag ignored"
                    else -> null
                }
                status?.let { Detail(it) }
            }
            Surface(shape = RoundedCornerShape(18.dp),
                color = if (enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) {
                Row(Modifier.padding(vertical = 11.dp, horizontal = 11.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(if (enabled) Icons.Rounded.Alarm else Icons.Rounded.AddAlarm,
                        if (enabled) "Departure" else "Set alarm", Modifier.size(19.dp))
                    if (ticket != null && enabled) Text(if (scheduled) c.clock(ticket.wakeAt) else "Paused",
                        style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
