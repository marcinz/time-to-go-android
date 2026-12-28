// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.ScreenState
import io.github.marcinz.timetogo.core.CalendarRef
import io.github.marcinz.timetogo.core.Field
import io.github.marcinz.timetogo.core.Rule
import io.github.marcinz.timetogo.core.Selector
import java.util.UUID

private const val MAX_PHRASE_LENGTH = 120
private const val PREVIEW_LIMIT = 5

@Composable
fun RulesPage(s: ScreenState, gate: (Gate) -> Unit, settings: () -> Unit) {
    val c = LocalContext.current
    val finishSetup = rememberFinishSetup(s.access, gate)
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val calendars = s.calendars.filter { it.key in s.prefs.selected }
    val now = System.currentTimeMillis()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        .padding(start = 18.dp, end = 18.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Automatic rules", style = MaterialTheme.typography.headlineSmall)
        Detail("Match events you organize and invitations you accept. If two rules match, the earliest alarm wins.")
        if (calendars.isEmpty()) {
            SheetCard {
                Symbol(Icons.Rounded.CalendarMonth)
                Text("Choose a calendar first", style = MaterialTheme.typography.titleMedium)
                Detail("You decide which calendars each rule can use.")
                Button(onClick = settings) { Text("Open settings") }
            }
        } else {
            AlarmSetupCard(s.access, gate)
            Button(onClick = { editId = "new" }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(8.dp))
                Text("Add rule")
            }
            if (s.prefs.rules.isEmpty()) SheetCard {
                Symbol(Icons.Rounded.AutoAwesome)
                Text("Try a title rule", style = MaterialTheme.typography.titleMedium)
                Text("Guitar class · 30 min early")
                Detail("This also works when the location is blank. Preview matching dates before you save.")
            }
        }
        for (rule in s.prefs.rules) {
            key(rule.id) {
                SheetCard {
                    SwitchLine(rule.phrase, rule.field.label + " · " + leadText(rule.lead), rule.enabled) { on ->
                        Controller.edit(c) { p ->
                            p.copy(rules = p.rules.map { if (it.id == rule.id) it.copy(enabled = on) else it })
                        }
                        if (on) finishSetup()
                    }
                    val source = calendars.filter { it.key in rule.calendars }.joinToString { it.name }
                    Detail(source.ifBlank { "No selected calendars" })
                    if (s.prefs.speech.enabled) rule.announcement?.let { Detail("Announcement · " + it.mode.label) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val n = s.rows.count { it.event.start > now && rule.matches(it.event) }
                        Text(if (rule.enabled) "$n upcoming " + (if (n == 1) "match" else "matches") else "Paused",
                            Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                        TextButton(onClick = { editId = rule.id }) { Text("Edit") }
                    }
                }
            }
        }
        Detail("Phone choices take priority over calendar tags. Both take priority over rules.")
    }
    editId?.let { id ->
        RuleEditor(s, s.prefs.rules.firstOrNull { it.id == id }, calendars, finishSetup) { editId = null }
    }
}

@Composable
private fun RuleEditor(s: ScreenState, existing: Rule?, calendars: List<CalendarRef>,
                       finishSetup: () -> Unit, close: () -> Unit) {
    val c = LocalContext.current
    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    var phrase by rememberSaveable { mutableStateOf(existing?.phrase.orEmpty()) }
    var field by rememberSaveable { mutableStateOf(existing?.field ?: Field.TITLE) }
    var minutes by rememberSaveable { mutableStateOf((existing?.lead ?: s.prefs.defaultLead).toString()) }
    var chosen by rememberSaveable { mutableStateOf((existing?.calendars ?: s.prefs.selected).toList()) }
    var announcement by rememberAnnouncement(id, existing?.announcement)
    val rule = Rule(id, phrase.trim(), field, chosen.toSet(), minutes.validLead() ?: -1,
        announcement = announcement)
    val valid = rule.validFor(s.prefs.selected)
    val paused = existing?.enabled == false
    Editor(if (existing == null) "Add rule" else "Edit rule", close) {
        Label("Match a phrase in")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Field.entries.forEach { item ->
                FilterChip(field == item, onClick = { field = item }, label = { Text(item.label) })
            }
        }
        OutlinedTextField(value = phrase, onValueChange = { phrase = it.take(MAX_PHRASE_LENGTH) },
            singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Contains") },
            placeholder = { Text("Guitar class") })
        CalendarPicker(calendars, chosen) { chosen = it }
        MinuteEditor(minutes) { minutes = it }
        AnnouncementField(s.prefs.speech, announcement, null, minutes.validLead()) { announcement = it }
        if (valid) RulePreview(s, rule, paused)
        SaveAlarmButton("Save rule", valid, !paused && !s.access.ready) {
            Controller.edit(c) { p ->
                val updated = rule.copy(enabled = !paused)
                p.copy(rules = if (existing == null) p.rules + updated
                    else p.rules.map { if (it.id == id) updated else it })
            }
            close()
            if (!paused) finishSetup()
        }
        if (existing != null) RemoveRule(id, close)
    }
}

private fun Rule.validFor(selected: Set<String>) =
    phrase.isNotEmpty() && lead >= 0 && calendars.any { it in selected }

@Composable
private fun CalendarPicker(calendars: List<CalendarRef>, chosen: List<String>, select: (List<String>) -> Unit) {
    Label("On these calendars")
    for (cal in calendars) {
        val selected = cal.key in chosen
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = {
                select(if (it) chosen + cal.key else chosen - cal.key)
            }), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(selected, null)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(cal.name)
                if (cal.account != cal.name) Detail(cal.account)
            }
        }
    }
}

@Composable
private fun RulePreview(s: ScreenState, rule: Rule, paused: Boolean) {
    val c = LocalContext.current
    val now = System.currentTimeMillis()
    val matches = s.rows.filter { it.event.start > now && rule.matches(it.event) }
    val rules = s.prefs.rules
    val preview = s.prefs.copy(rules = if (rules.any { it.id == rule.id })
        rules.map { if (it.id == rule.id) rule else it } else rules + rule)
    HorizontalDivider()
    Label(if (matches.size == 1) "Preview · 1 match" else "Preview · " + matches.size + " matches")
    if (matches.isEmpty()) Detail("No upcoming matches yet. The rule will still apply to new events.")
    for (entry in matches.take(PREVIEW_LIMIT)) {
        val e = entry.event
        val actual = Selector.choose(e, preview)
        val at = actual.time(e)
        Text(e.title)
        val time = when {
            at == null -> "Off"
            at <= now && !s.access.ready -> "Departure time has passed"
            at <= now -> "Rings now"
            else -> dayLabel(at) + " · " + c.clock(at)
        }
        Detail(time + " · " + actual.reason + actual.speechSummary(preview.speech))
    }
    if (matches.size > PREVIEW_LIMIT) Detail("And " + (matches.size - PREVIEW_LIMIT) + " more")
    if (paused) Detail("Preview assumes the rule is on. Saving keeps it paused.")
}

@Composable
private fun RemoveRule(id: String, close: () -> Unit) {
    val c = LocalContext.current
    var deleting by rememberSaveable { mutableStateOf(false) }
    if (deleting) {
        Text("Remove this rule and its alarms?")
        Row {
            TextButton(onClick = { deleting = false }) { Text("Keep") }
            TextButton(onClick = {
                Controller.edit(c) { p -> p.copy(rules = p.rules.filterNot { it.id == id }) }
                close()
            }) { Text("Remove rule", color = MaterialTheme.colorScheme.error) }
        }
    } else TextButton(onClick = { deleting = true }) { Text("Remove rule", color = MaterialTheme.colorScheme.error) }
}
