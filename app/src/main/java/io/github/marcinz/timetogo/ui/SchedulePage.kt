// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAlarm
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.ScreenState
import io.github.marcinz.timetogo.core.MINUTE
import io.github.marcinz.timetogo.core.Phase
import io.github.marcinz.timetogo.core.Row as Appointment
import io.github.marcinz.timetogo.core.TEST_ID
import io.github.marcinz.timetogo.core.Ticket
import io.github.marcinz.timetogo.data.LOOKAHEAD

@Composable
fun SchedulePage(s: ScreenState, now: Long, gate: (Gate) -> Unit, settings: () -> Unit) {
    var focused by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(false) }
    val byId = remember(s.boot.tickets) { s.boot.tickets.associateBy { it.key } }
    val rows = remember(s.rows, byId, query, filter, now / MINUTE) {
        s.rows.filter { it.event.start > now && it.matchesFilter(query, filter, byId[it.event.key]) }
    }
    val linked = s.linked
    val finishSetup = rememberFinishSetup(s.access, gate)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(s.active, key = { "ring-" + it.token }) { t -> RingingCard(s, t, now) }
        item {
            ScheduleHeader(s, now, gate, settings) { focused = it }
        }
        item {
            val showStatus = linked || s.next != null
            ScheduleStatus(s, now, showStatus, byId.containsKey(TEST_ID), gate)
        }
        if (!linked) {
            item { SetupCard(settings) }
        } else {
            item { EventFilters(query, filter, { query = it }, { filter = it }) }
            if (rows.isEmpty()) item { EmptyEvents(query, filter) }
            rows.groupBy { localDate(it.event.start) }.forEach { (date, daily) ->
                item(key = "d-$date") {
                    Label(dayLabel(daily.first().event.start, now), Modifier.padding(start = 5.dp))
                }
                items(daily, key = { it.event.key }) { row ->
                    EventTile(row, byId[row.event.key], s.scheduled, finishSetup.takeUnless { s.access.ready }) {
                        focused = row.event.key
                    }
                }
            }
        }
    }
    focused?.let { id ->
        val row = s.find(id)
        if (row != null) EventEditor(s, row, finishSetup) { focused = null }
        else LaunchedEffect(id) { focused = null }
    }
}

@Composable
private fun ScheduleHeader(s: ScreenState, now: Long, gate: (Gate) -> Unit,
                           settings: () -> Unit, edit: (String) -> Unit) {
    val c = LocalContext.current
    val next = s.next
    if (!s.access.ready && (s.linked || next != null)) {
        val summary = next?.let { s.title(it) + " · " + dayLabel(it.wakeAt, now) + " " + c.clock(it.wakeAt) }
        AlarmSetupCard(s.access, gate, summary)
    } else {
        val openAccess: () -> Unit = { if (s.access.calendar) settings() else gate(Gate.CALENDAR) }
        Hero(s, s.linked, now, openAccess) { ticket ->
            when {
                ticket.test -> Controller.cancelTest(c)
                s.find(ticket.key) != null -> edit(ticket.key)
                else -> settings()
            }
        }
    }
}

private val ScreenState.linked get() = access.calendar && calendars.any { it.key in prefs.selected }

private fun Appointment.matchesFilter(query: String, alarmsOnly: Boolean, ticket: Ticket?): Boolean {
    if (alarmsOnly && ticket?.armed != true && ticket?.active != true) return false
    return query.isBlank() || event.title.contains(query, true) || event.location.contains(query, true)
}

@Composable
private fun SetupCard(settings: () -> Unit) {
    SheetCard {
        Text("Only the events you choose", style = MaterialTheme.typography.titleMedium)
        Detail("Select one date or a whole series. Add a rule for repeat trips, or put #alarm30 in a private event.")
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Symbol(Icons.Rounded.Lock)
            Detail("Read-only access. Your schedule stays on this phone.", Modifier.weight(1f))
        }
        TextButton(onClick = settings) { Text("Set up a test alarm") }
        PrivacyPolicyButton()
    }
}

@Composable
private fun EventFilters(query: String, filter: Boolean, search: (String) -> Unit, select: (Boolean) -> Unit) {
    var searching by rememberSaveable { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Upcoming", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = {
                searching = !searching
                search("")
            }) {
                Icon(if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                    if (searching) "Close search" else "Search events")
            }
        }
        if (searching) OutlinedTextField(query, search, singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
            placeholder = { Text("Search title or location") })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(selected = !filter, onClick = { select(false) }, label = { Text("All events") })
            FilterChip(selected = filter, onClick = { select(true) }, label = { Text("Alarms only") },
                leadingIcon = { Icon(Icons.Rounded.Alarm, null, Modifier.size(18.dp)) })
        }
    }
}

@Composable
private fun EmptyEvents(query: String, filter: Boolean) {
    val title = when {
        query.isNotBlank() -> "No matches"
        filter -> "No alarms selected"
        else -> "Nothing coming up"
    }
    SheetCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Detail(if (filter) "Choose All events to set a departure." else
            "Showing timed events for the next $LOOKAHEAD days. Check the calendars in Settings.")
    }
}

@Composable
private fun EventTile(row: Appointment, ticket: Ticket?, scheduled: Boolean,
                      finishSetup: (() -> Unit)?, open: () -> Unit) {
    val armed = ticket?.takeIf { it.armed }
    Surface(onClick = open, color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
        BoxWithConstraints(Modifier.padding(16.dp)) {
            if (armed != null && maxWidth < 264.dp * LocalDensity.current.fontScale) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EventDetails(row, ticket)
                    AlarmChip(armed, scheduled, finishSetup)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    EventDetails(row, ticket, Modifier.weight(1f))
                    AlarmChip(armed, scheduled, finishSetup)
                }
            }
        }
    }
}

@Composable
private fun EventDetails(row: Appointment, ticket: Ticket?, modifier: Modifier = Modifier) {
    val e = row.event
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Label(LocalContext.current.clock(e.start))
            if (e.series != null) Icon(Icons.Rounded.Repeat, "Recurring", Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        if (e.location.isNotBlank()) Text(e.location, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        eventStatus(row, ticket)?.let { Detail(it) }
    }
}

private fun eventStatus(row: Appointment, ticket: Ticket?) = when {
    ticket?.phase == Phase.DONE -> "Stopped"
    ticket?.active == true -> "Ringing"
    ticket?.phase == Phase.SNOOZED -> "Snoozed"
    ticket?.armed == true || row.selection.skipped -> row.selection.reason
    row.selection.tagWarning != null -> "Tag ignored"
    else -> null
}

@Composable
private fun AlarmChip(ticket: Ticket?, scheduled: Boolean, finishSetup: (() -> Unit)?) {
    val c = LocalContext.current
    val blocked = ticket != null && !scheduled
    val colors = MaterialTheme.colorScheme
    val fix = finishSetup.takeIf { blocked }
    val (background, content) = when {
        blocked -> colors.tertiaryContainer to colors.onTertiaryContainer
        ticket != null -> colors.primaryContainer to colors.onPrimaryContainer
        else -> colors.surfaceVariant to colors.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(18.dp),
        color = background, contentColor = content) {
        val action = if (fix == null) Modifier else Modifier
            .clickable(onClickLabel = "Finish alarm setup", role = Role.Button, onClick = fix)
            .heightIn(min = 48.dp)
        Row(action.padding(11.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            val icon = when {
                blocked -> Icons.Rounded.AlarmOff
                ticket != null -> Icons.Rounded.Alarm
                else -> Icons.Rounded.AddAlarm
            }
            Icon(icon, if (ticket != null) "Departure" else "Set alarm", Modifier.size(19.dp))
            if (ticket != null) Text(if (scheduled) c.clock(ticket.wakeAt) else "Won’t ring",
                style = MaterialTheme.typography.labelLarge)
            if (fix != null) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp))
        }
    }
}
