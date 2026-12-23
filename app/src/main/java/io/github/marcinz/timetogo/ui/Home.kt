// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.ScreenState
import io.github.marcinz.timetogo.alarm.SystemAlarms
import kotlinx.coroutines.delay

private const val SECOND_MS = 1_000L
private const val SCHEDULE_REFRESH_MS = 5_000L
private enum class Tab(val label: String) { EVENTS("Schedule"), RULES("Rules"), SETTINGS("Settings") }

@Composable
fun Home(s: ScreenState) {
    val gate = gateLauncher()
    var tab by rememberSaveable { mutableStateOf(Tab.EVENTS) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val testing = s.next?.test == true
    LaunchedEffect(testing) {
        while (true) {
            now = System.currentTimeMillis()
            delay(if (testing) SECOND_MS else SCHEDULE_REFRESH_MS)
        }
    }
    BackHandler(tab != Tab.EVENTS) { tab = Tab.EVENTS }
    Scaffold(
        topBar = { ScheduleToolbar() },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 0.dp, windowInsets = NavigationBarDefaults.windowInsets) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(tab == t, onClick = { tab = t }, icon = {
                        Icon(when (t) {
                            Tab.EVENTS -> Icons.Rounded.CalendarMonth
                            Tab.RULES -> Icons.Rounded.Tune
                            Tab.SETTINGS -> Icons.Rounded.Settings
                        }, null)
                    }, label = { Text(t.label) })
                }
            }
        }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                when {
                    !s.loaded -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    tab == Tab.EVENTS -> SchedulePage(s, now, gate) { tab = Tab.SETTINGS }
                    tab == Tab.RULES -> RulesPage(s, gate) { tab = Tab.SETTINGS }
                    else -> SettingsPage(s, now, gate)
                }
            }
        }
    }
}

@Composable
private fun ScheduleToolbar() {
    val c = LocalContext.current
    var refreshing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().statusBarsPadding()
        .padding(start = 20.dp, end = 10.dp, top = 7.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(Pine, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Alarm, null, tint = Mint, modifier = Modifier.size(23.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text("Time to Go", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        IconButton(onClick = {
            refreshing = true
            Controller.refresh(c, finished = { c.mainExecutor.execute { refreshing = false } })
        }, enabled = !refreshing) {
            if (refreshing) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Icon(Icons.Rounded.Refresh, "Refresh calendar")
        }
    }
}

@Composable
fun SwitchLine(label: String, description: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleableCompat(checked, onChange),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (!description.isNullOrBlank()) Detail(description)
        }
        Switch(checked, null)
    }
}

private fun Modifier.toggleableCompat(checked: Boolean, onChange: (Boolean) -> Unit): Modifier =
    semantics(mergeDescendants = true) { stateDescription = if (checked) "On" else "Off" }
        .clickable(role = androidx.compose.ui.semantics.Role.Switch) { onChange(!checked) }

@Composable
fun RingScreen(s: ScreenState, locked: Boolean) {
    val c = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(SECOND_MS)
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 26.dp, vertical = 30.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(72.dp).background(Pine, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Alarm, null, tint = Mint, modifier = Modifier.size(38.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text("Time to Go", color = Mint, style = MaterialTheme.typography.titleMedium)
            Text(c.clock(now), fontSize = 54.sp, lineHeight = 62.sp, fontWeight = FontWeight.Medium,
                letterSpacing = (-2).sp)
            for (ticket in s.active) {
                Spacer(Modifier.height(24.dp))
                SheetCard(Modifier.widthIn(max = 490.dp)) {
                    Text(if (ticket.test) "Test alarm" else "Leave now", style = MaterialTheme.typography.headlineSmall)
                    if (!ticket.test && !locked) {
                        Text(s.title(ticket), style = MaterialTheme.typography.titleMedium)
                        Detail("Starts " + c.clock(ticket.start))
                    }
                    if (ticket.maySnooze(now, s.boot.snooze)) {
                        FilledTonalButton(
                            onClick = { Controller.dispatch(c, SystemAlarms.SNOOZE, ticket.token) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                            Icon(Icons.Rounded.Snooze, null)
                            Spacer(Modifier.width(10.dp))
                            Text("Snooze " + s.boot.snooze + " min", fontSize = 18.sp)
                        }
                    }
                    Button(onClick = { Controller.dispatch(c, SystemAlarms.STOP, ticket.token) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                        Icon(Icons.Rounded.Stop, null)
                        Spacer(Modifier.width(10.dp))
                        Text("Stop", fontSize = 18.sp)
                    }
                }
            }
        }
    }
}
