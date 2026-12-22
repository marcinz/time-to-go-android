// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.marcinz.timetogo.R

internal const val CALENDAR_NOTICE =
    "Time to Go reads your selected calendars, even in the background, to keep departure alarms up to date. " +
        "It cannot change your events."

@Composable
internal fun PrivacyPolicyButton() {
    var visible by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { visible = true }) { Text("Privacy policy") }
    if (visible) {
        AlertDialog(
            onDismissRequest = { visible = false },
            title = { Text("Privacy policy") },
            text = { PolicyText() },
            confirmButton = { TextButton(onClick = { visible = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun PolicyText() {
    // The public policy and the offline copy are the same file. Only headings and paragraphs are used.
    val resources = LocalResources.current
    val lines = remember(resources) {
        resources.openRawResource(R.raw.privacy).bufferedReader().use { it.readLines() }
            .filter { it.isNotBlank() && !it.startsWith("# ") }
    }
    SelectionContainer {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            lines.forEach { line ->
                if (line.startsWith("## ")) {
                    Text(line.removePrefix("## "), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                } else Text(line)
            }
        }
    }
}
