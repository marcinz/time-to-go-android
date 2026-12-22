// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.core.content.edit
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.marcinz.timetogo.alarm.*
import kotlinx.coroutines.delay

enum class Gate { CALENDAR, ALERTS, ALARMS, FULL_SCREEN, VOLUME, QUIET, PREP, POPUP, APP }

fun Context.openSetting(gate: Gate) {
    val app = "package:$packageName".toUri()
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
    val target = when (gate) {
        Gate.ALERTS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        Gate.ALARMS -> if (Build.VERSION.SDK_INT >= 31)
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app) else details
        Gate.FULL_SCREEN -> if (Build.VERSION.SDK_INT >= 34)
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app) else details
        Gate.VOLUME -> Intent(Settings.ACTION_SOUND_SETTINGS)
        Gate.QUIET -> Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
        Gate.PREP, Gate.POPUP -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, if (gate == Gate.PREP) Alerts.PREPARATION else Alerts.DEPARTURES)
        else -> details
    }
    runCatching { startActivity(target) }.onFailure { startActivity(details) }
}

@Composable
private fun gateLauncher(): (Gate) -> Unit {
    val c = LocalContext.current
    val pending = remember { mutableStateOf<Gate?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && pending.value != null) {
            Toast.makeText(c, "Access is off. You can change it in App info.", Toast.LENGTH_LONG).show()
        }
        pending.value = null
        Controller.refresh(c)
    }
    return { gate ->
        val requested = when {
            gate == Gate.CALENDAR -> Manifest.permission.READ_CALENDAR
            gate == Gate.ALERTS && Build.VERSION.SDK_INT >= 33 -> Manifest.permission.POST_NOTIFICATIONS
            else -> null
        }
        val history = c.getSharedPreferences("onboarding", Context.MODE_PRIVATE)
        if (requested != null && c.checkSelfPermission(requested) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            (!history.getBoolean(requested, false) || (c as? Activity)?.shouldShowRequestPermissionRationale(requested) == true)) {
            pending.value = gate
            history.edit { putBoolean(requested, true) }
            launcher.launch(requested)
        } else c.openSetting(gate)
    }
}

private enum class Tab(val label: String) { EVENTS("Schedule"), RULES("Rules"), SETTINGS("Settings") }

@Composable
fun Home(s: ScreenState) {
    val c = LocalContext.current
    val gate = gateLauncher()
    var tab by rememberSaveable { mutableStateOf(Tab.EVENTS) }
    var refreshing by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val testing = s.next?.test == true
    LaunchedEffect(testing) {
        while (true) {
            now = System.currentTimeMillis()
            delay(if (testing) 1000 else 5000)
        }
    }
    BackHandler(tab != Tab.EVENTS) { tab = Tab.EVENTS }
    Scaffold(
        topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 10.dp, top = 7.dp, bottom = 8.dp),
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
        },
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
                    tab == Tab.RULES -> RulesPage(s) { tab = Tab.SETTINGS }
                    else -> SettingsPage(s, now, gate)
                }
            }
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
        while (true) { now = System.currentTimeMillis(); delay(1000L) }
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
