// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.marcinz.timetogo.alarm.*
import io.github.marcinz.timetogo.core.*
import io.github.marcinz.timetogo.core.Row as Appointment

@Composable
fun Editor(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(14.dp).widthIn(max = 520.dp).fillMaxWidth().imePadding(),
            shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close") }
                }
                content()
            }
        }
    }
}

fun String.validLead() = toIntOrNull()?.takeIf { it in 0..MAX_LEAD }

@Composable
fun MinuteEditor(value: String, change: (String) -> Unit) {
    OutlinedTextField(value, onValueChange = { if (it.length <= 4 && it.all(Char::isDigit)) change(it) },
        label = { Text("Minutes before event") }, singleLine = true,
        isError = value.isNotEmpty() && value.validLead() == null,
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        for (n in listOf(10, 15, 30, 45, 60)) FilterChip(selected = value == n.toString(),
            onClick = { change(n.toString()) }, label = { Text(n.toString()) })
    }
    if (value.validLead() == null) Detail("Choose 0 to 1,440 minutes. Zero rings at the event start.")
}

@Composable
fun EventEditor(s: ScreenState, row: Appointment, close: () -> Unit) {
    val c = LocalContext.current
    val e = row.event
    val t = s.boot.tickets.firstOrNull { it.key == e.key }
    val series = e.series
    var all by rememberSaveable(e.key) { mutableStateOf(false) }
    val key = if (all && series != null) series else e.key
    val manual = s.prefs.choices[key]
    var minutes by rememberSaveable(key) {
        mutableStateOf((manual?.takeIf { it >= 0 } ?: row.selection.lead?.takeIf { it >= 0 } ?: s.prefs.defaultLead).toString())
    }
    fun save(lead: Int?) {
        val changed = if (!all || s.prefs.choices[e.key] == null) setOf(e.key) else emptySet()
        Controller.edit(c, changed) { it.setChoice(key, lead) }
        close()
    }
    Editor("Departure alarm", close) {
        Text(e.title, style = MaterialTheme.typography.titleMedium)
        Detail(dayLabel(e.start) + " · " + c.clock(e.start) + " · " +
            s.calendars.firstOrNull { it.key == e.calendar }?.name.orEmpty())
        if (e.location.isNotBlank()) Detail(e.location)
        if (series != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!all, onClick = { all = false }, label = { Text("This date") })
                FilterChip(all, onClick = { all = true }, label = { Text("Entire series") })
            }
            if (all && s.prefs.choices.containsKey(e.key)) Advisory("This date has its own setting. Clear it to follow the series.")
        }
        val source = row.selection.reason
        if (row.selection.enabled) Detail("Current choice · " + source + " · " + leadText(row.selection.lead!!))
        else Detail("Current choice · " + source)
        row.selection.tagWarning?.let { Detail(it) }
        MinuteEditor(minutes) { minutes = it }
        val lead = minutes.validLead()
        if (lead != null) {
            val whenToLeave = e.start - lead * MINUTE
            val late = whenToLeave <= System.currentTimeMillis()
            val preparation = whenToLeave - s.prefs.prep * MINUTE
            if (late && !all) Advisory("The departure time has passed. Setting this alarm will ring now.")
            else {
                Text("Leave " + dayLabel(whenToLeave).lowercase() + " at " + c.clock(whenToLeave),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                if (s.prefs.prep > 0 && preparation > System.currentTimeMillis())
                    Detail("Get ready " + dayLabel(preparation).lowercase() + " at " + c.clock(preparation))
            }
        }
        Button(onClick = { save(lead) }, enabled = lead != null, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
            Text(when {
                all -> "Set series alarm"
                t?.phase == Phase.DONE -> "Set alarm again"
                else -> "Set alarm"
            })
        }
        if (manual != SKIP) OutlinedButton(onClick = { save(SKIP) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (all) "Turn off series" else if (series == null) "Turn off alarm" else "Skip this date")
        }
        if (manual != null) TextButton(onClick = { save(null) }, modifier = Modifier.fillMaxWidth()) {
            Text(when {
                manual == SKIP && !all -> "Undo skip"
                all -> "Clear series setting"
                else -> "Clear phone setting"
            })
        }
        Detail("Private to this phone. Clearing a setting restores any lower-priority choice.")
    }
}
