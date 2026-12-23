// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.marcinz.timetogo.alarm.Access

internal enum class AlarmStep(val gate: Gate, val action: String, val explanation: String) {
    NOTIFICATIONS(Gate.ALERTS, "Allow notifications",
        "Allow notifications so Time to Go can show Snooze and Stop when an alarm rings."),
    DEPARTURES(Gate.DEPARTURES, "Open notification settings",
        "Turn on “Show notifications” for “Time to leave”, then return here."),
    EXACT(Gate.ALARMS, "Open alarm settings",
        "In Android, turn on “Allow setting alarms and reminders” for Time to Go, then return here.")
}

// Use Android's actual state on return, including when a dialog was dismissed without a decision.
internal val Access.nextStep: AlarmStep?
    get() = when {
        !appNotifications -> AlarmStep.NOTIFICATIONS
        !departureChannel -> AlarmStep.DEPARTURES
        !exact -> AlarmStep.EXACT
        else -> null
    }

private const val BLOCKED = "Alarms won’t ring yet"

@Composable
private fun SetupInstructions(step: AlarmStep, access: Access) {
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(step.explanation)
        if (step == AlarmStep.NOTIFICATIONS && !access.departureChannel) {
            Text("Next, turn on “Time to leave”.", style = MaterialTheme.typography.bodyMedium)
        } else if (step != AlarmStep.EXACT && !access.exact) {
            Text("Next, allow Alarms & reminders.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun AlarmSetupCard(access: Access, gate: (Gate) -> Unit, summary: String? = null) {
    val step = access.nextStep ?: return
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(24.dp), color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.AlarmOff, null)
                Text(BLOCKED, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            }
            if (summary != null) Text(summary, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            SetupInstructions(step, access)
            Button(onClick = { gate(step.gate) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(step.action)
            }
        }
    }
}

// Saving or tapping a blocked alarm can show guidance. Only a second, explicit tap opens Android.
@Composable
internal fun rememberFinishSetup(access: Access, gate: (Gate) -> Unit): () -> Unit {
    var visible by rememberSaveable(access.ready) { mutableStateOf(false) }
    val step = access.nextStep
    if (visible && step != null) {
        AlertDialog(
            onDismissRequest = { visible = false },
            title = { Text(BLOCKED) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) { SetupInstructions(step, access) }
            },
            confirmButton = { Button(onClick = { gate(step.gate) }) { Text(step.action) } },
            dismissButton = { TextButton(onClick = { visible = false }) { Text("Finish later") } }
        )
    }
    return { visible = !access.ready }
}
