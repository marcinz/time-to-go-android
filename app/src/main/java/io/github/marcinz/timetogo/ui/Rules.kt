// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.ScreenState
import io.github.marcinz.timetogo.core.*
import java.util.UUID

@Composable
fun RulesPage(s: ScreenState, settings: () -> Unit) {
    val c = LocalContext.current
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    val calendars = s.calendars.filter { it.key in s.prefs.selected }
    val now = System.currentTimeMillis()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 24.dp),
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
                    }
                    val source = calendars.filter { it.key in rule.calendars }.joinToString { it.name }
                    Detail(source.ifBlank { "No selected calendars" })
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
        RuleEditor(s, s.prefs.rules.firstOrNull { it.id == id }, calendars) { editId = null }
    }
}

@Composable
private fun RuleEditor(s: ScreenState, existing: Rule?, calendars: List<CalendarRef>, close: () -> Unit) {
    val c = LocalContext.current
    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    var phrase by rememberSaveable { mutableStateOf(existing?.phrase.orEmpty()) }
    var field by rememberSaveable { mutableStateOf(existing?.field ?: Field.TITLE) }
    var minutes by rememberSaveable { mutableStateOf((existing?.lead ?: s.prefs.defaultLead).toString()) }
    var chosen by rememberSaveable { mutableStateOf((existing?.calendars ?: s.prefs.selected).toList()) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val rule = Rule(id, phrase.trim(), field, chosen.toSet(), minutes.validLead() ?: -1)
    val valid = rule.phrase.isNotEmpty() && rule.lead >= 0 && chosen.any { it in s.prefs.selected }
    val now = System.currentTimeMillis()
    val matches = s.rows.filter { it.event.start > now && rule.matches(it.event) }
    val preview = s.prefs.copy(rules = s.prefs.rules.filterNot { it.id == id } + rule)
    Editor(if (existing == null) "Add rule" else "Edit rule", close) {
        Label("Match a phrase in")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Field.entries.forEach { item ->
                FilterChip(field == item, onClick = { field = item }, label = { Text(item.label) })
            }
        }
        OutlinedTextField(value = phrase, onValueChange = { phrase = it.take(120) },
            singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("Contains") },
            placeholder = { Text("Guitar class") })
        Label("On these calendars")
        for (cal in calendars) {
            val selected = cal.key in chosen
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = {
                    chosen = if (it) chosen + cal.key else chosen - cal.key
                }), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(selected, null)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(cal.name)
                    if (cal.account != cal.name) Detail(cal.account)
                }
            }
        }
        MinuteEditor(minutes) { minutes = it }
        if (valid) {
            HorizontalDivider()
            Label("Preview · " + matches.size + " matches")
            if (matches.isEmpty()) Detail("No upcoming matches yet. The rule will still apply to new events.")
            for (entry in matches.take(5)) {
                val e = entry.event
                val actual = Selector.choose(e, preview)
                val at = actual.time(e)
                Text(e.title)
                Detail((if (at == null) "Off" else if (at <= now) "Rings now" else dayLabel(at) + " · " + c.clock(at)) +
                    " · " + actual.reason)
            }
            if (matches.size > 5) Detail("And " + (matches.size - 5) + " more")
            if (existing?.enabled == false) Detail("Preview assumes the rule is on. Saving keeps it paused.")
        }
        Button(enabled = valid, onClick = {
            Controller.edit(c) { p ->
                val updated = rule.copy(enabled = existing?.enabled ?: true)
                p.copy(rules = if (existing == null) p.rules + updated
                    else p.rules.map { if (it.id == id) updated else it })
            }
            close()
        }, modifier = Modifier.fillMaxWidth()) { Text("Save rule") }
        if (existing != null) {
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
    }
}
