// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.integerArrayResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.marcinz.timetogo.R
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.ScreenState
import io.github.marcinz.timetogo.core.MAX_LEAD
import io.github.marcinz.timetogo.core.MINUTE
import io.github.marcinz.timetogo.core.Phase
import io.github.marcinz.timetogo.core.Row as Appointment
import io.github.marcinz.timetogo.core.SKIP
import io.github.marcinz.timetogo.core.Selection
import io.github.marcinz.timetogo.core.SpeechSettings

@Composable
fun Editor(
    title: String,
    onDismiss: () -> Unit,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(14.dp).widthIn(max = 520.dp).fillMaxWidth().imePadding(),
            shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface) {
            Column {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close") }
                    }
                    content()
                }
                if (footer != null) Column(Modifier.padding(20.dp, 4.dp, 20.dp, 16.dp)) { footer() }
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
        for (n in integerArrayResource(R.array.lead_minutes)) FilterChip(selected = value == n.toString(),
            onClick = { change(n.toString()) }, label = { Text(n.toString()) })
    }
    if (value.validLead() == null) Detail("Choose 0 to 1,440 minutes. Zero rings at the event start.")
}

@Composable
fun EventEditor(s: ScreenState, row: Appointment, finishSetup: () -> Unit, close: () -> Unit) {
    val c = LocalContext.current
    val e = row.event
    val t = s.boot.tickets.firstOrNull { it.key == e.key }
    val series = e.series
    var all by rememberSaveable(e.key) { mutableStateOf(false) }
    val key = if (all && series != null) series else e.key
    val manual = s.prefs.choices[key]
    var announcement by rememberAnnouncement(key, s.prefs.announcements[key])
    var minutes by rememberSaveable(key) {
        mutableStateOf(initialLead(manual, row.selection, s.prefs.defaultLead).toString())
    }
    fun save(lead: Int?) {
        val changed = if (!all || s.prefs.choices[e.key] == null) setOf(e.key) else emptySet()
        val spoken = announcement
        Controller.edit(c, changed) { it.setChoice(key, lead, spoken) }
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
            if (all && s.prefs.choices.containsKey(e.key)) {
                Advisory("This date has its own setting. Clear it to follow the series.")
            }
        }
        CurrentChoice(row.selection, s.prefs.speech)
        MinuteEditor(minutes) { minutes = it }
        val lead = minutes.validLead()
        if (lead != null) DeparturePreview(e.start - lead * MINUTE, s.prefs.prep, all, s.access.ready)
        AnnouncementField(s.prefs.speech, announcement, e, lead) { announcement = it }
        val label = alarmLabel(all, t?.phase)
        SaveAlarmButton(label, lead != null, !s.access.ready) {
            save(lead)
            finishSetup()
        }
        ChoiceActions(manual, all, series != null, ::save)
        Detail("Private to this phone. Clearing a setting restores any lower-priority choice.")
    }
}

private fun alarmLabel(all: Boolean, phase: Phase?) = when {
    all -> "Set series alarm"
    phase == Phase.DONE -> "Set alarm again"
    else -> "Set alarm"
}

@Composable
internal fun SaveAlarmButton(label: String, enabled: Boolean, needsSetup: Boolean, save: () -> Unit) {
    if (needsSetup) Advisory("Your choice will be saved. Alarms won’t ring until you finish setup.")
    Button(onClick = save, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
        Text(if (needsSetup) "Save and finish setup" else label)
    }
}

private fun initialLead(manual: Int?, current: Selection, default: Int) =
    manual?.takeIf { it >= 0 } ?: current.lead?.takeIf { it >= 0 } ?: default

@Composable
private fun CurrentChoice(choice: Selection, speech: SpeechSettings) {
    val lead = choice.lead?.takeIf { it >= 0 }
    val timing = if (lead == null) "" else " · " + leadText(lead)
    Detail("Current choice · " + choice.reason + timing + choice.speechSummary(speech))
    choice.tagWarning?.let { Detail(it) }
}

@Composable
private fun DeparturePreview(departure: Long, prep: Int, all: Boolean, ready: Boolean) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    if (departure <= now && !all) {
        Advisory(if (ready) "The departure time has passed. Setting this alarm will ring now."
            else "The departure time has passed. This alarm may ring as soon as you finish setup.")
    } else {
        Text("Leave " + dayLabel(departure).lowercase() + " at " + context.clock(departure),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        val preparation = departure - prep * MINUTE
        if (prep > 0 && preparation > now) {
            Detail("Get ready " + dayLabel(preparation).lowercase() + " at " + context.clock(preparation))
        }
    }
}

@Composable
private fun ChoiceActions(manual: Int?, all: Boolean, recurring: Boolean, save: (Int?) -> Unit) {
    if (manual != SKIP) OutlinedButton(onClick = { save(SKIP) }, modifier = Modifier.fillMaxWidth()) {
        Text(when {
            all -> "Turn off series"
            recurring -> "Skip this date"
            else -> "Turn off alarm"
        })
    }
    if (manual != null) TextButton(onClick = { save(null) }, modifier = Modifier.fillMaxWidth()) {
        Text(when {
            manual == SKIP && !all -> "Undo skip"
            all -> "Clear series setting"
            else -> "Clear phone setting"
        })
    }
}
