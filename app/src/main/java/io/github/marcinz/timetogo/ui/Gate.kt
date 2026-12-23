// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.marcinz.timetogo.alarm.Alerts
import io.github.marcinz.timetogo.alarm.Controller

enum class Gate { CALENDAR, ALERTS, ALARMS, FULL_SCREEN, VOLUME, QUIET, PREP, DEPARTURES, APP }

fun Context.openSetting(gate: Gate) {
    val app = "package:$packageName".toUri()
    val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
    val target = when (gate) {
        Gate.ALERTS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        Gate.ALARMS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app) else details
        Gate.FULL_SCREEN -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app) else details
        Gate.VOLUME -> Intent(Settings.ACTION_SOUND_SETTINGS)
        Gate.QUIET -> Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS)
        Gate.PREP, Gate.DEPARTURES -> Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, if (gate == Gate.PREP) Alerts.PREPARATION else Alerts.DEPARTURES)
        else -> details
    }
    runCatching { startActivity(target) }.onFailure { startActivity(details) }
}

@Composable
internal fun gateLauncher(): (Gate) -> Unit {
    val c = LocalContext.current
    val pending = remember { mutableStateOf<Gate?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted && pending.value == Gate.CALENDAR) {
            Toast.makeText(c, "Calendar access is off. You can allow it later.", Toast.LENGTH_LONG).show()
        }
        pending.value = null
        Controller.refresh(c)
    }
    return { gate ->
        val requested = when {
            gate == Gate.CALENDAR -> Manifest.permission.READ_CALENDAR
            gate == Gate.ALERTS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                Manifest.permission.POST_NOTIFICATIONS
            else -> null
        }
        if (requested != null && c.shouldRequest(requested)) {
            pending.value = gate
            c.getSharedPreferences(ONBOARDING, Context.MODE_PRIVATE).edit { putBoolean(requested, true) }
            launcher.launch(requested)
        } else c.openSetting(gate)
    }
}

private const val ONBOARDING = "onboarding"

private fun Context.shouldRequest(permission: String): Boolean {
    if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return false
    val history = getSharedPreferences(ONBOARDING, Context.MODE_PRIVATE)
    return !history.getBoolean(permission, false) ||
        (this as? Activity)?.shouldShowRequestPermissionRationale(permission) == true
}
