// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.OfflineSpeech
import io.github.marcinz.timetogo.alarm.SpeechResult
import io.github.marcinz.timetogo.alarm.spokenStart
import io.github.marcinz.timetogo.core.Announcement
import io.github.marcinz.timetogo.core.MAX_SPOKEN_CHARS
import io.github.marcinz.timetogo.core.MINUTE
import io.github.marcinz.timetogo.core.Occurrence
import io.github.marcinz.timetogo.core.Selection
import io.github.marcinz.timetogo.core.SpeechMode
import io.github.marcinz.timetogo.core.SpeechSettings

private const val PRIVACY_HINT = "Would you say it in a crowded elevator? Your phone will, even while locked."

internal val SpeechMode.label: String
    get() = when (this) {
        SpeechMode.SILENT -> "Ring only"
        SpeechMode.GENERIC -> "Generic"
        SpeechMode.TITLE -> "Event name"
        SpeechMode.TITLE_TIME -> "Name and time"
        SpeechMode.CUSTOM -> "Custom message"
    }

// Show the effective choice without exposing the private message on the schedule.
internal fun Selection.speechSummary(settings: SpeechSettings): String {
    if (!enabled || !settings.enabled) return ""
    return when ((announcement ?: settings.default).mode) {
        SpeechMode.SILENT -> " · Ring only"
        SpeechMode.GENERIC -> " · Generic announcement"
        SpeechMode.TITLE -> " · Speaks event name"
        SpeechMode.TITLE_TIME -> " · Speaks name and time"
        SpeechMode.CUSTOM -> " · Speaks custom message"
    }
}

private val draftSaver = listSaver<MutableState<Announcement?>, String>(
    save = { listOf(it.value?.mode?.name.orEmpty(), it.value?.message.orEmpty()) },
    restore = { saved ->
        mutableStateOf(saved[0].takeIf { it.isNotEmpty() }?.let { Announcement(SpeechMode.valueOf(it), saved[1]) })
    }
)

@Composable
internal fun rememberAnnouncement(id: String, initial: Announcement?) =
    rememberSaveable(id, saver = draftSaver) { mutableStateOf(initial) }

@Composable
private fun SpeechRow(label: String, detail: String, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(onClick = open),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(label)
            Detail(detail)
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp))
    }
}

@Composable
internal fun SpeechSettingsRow(speech: SpeechSettings) {
    val c = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val status = when {
        !speech.enabled -> "Off"
        speech.default.mode == SpeechMode.SILENT -> "Selected alarms only"
        speech.repeat -> speech.default.mode.label + " · Every 30 seconds"
        else -> speech.default.mode.label + " · Once"
    }
    SpeechRow("Spoken announcements", status) { open = true }
    if (open) {
        var enabled by rememberSaveable { mutableStateOf(speech.enabled) }
        var repeat by rememberSaveable { mutableStateOf(speech.repeat) }
        var choice by rememberAnnouncement("default", speech.default)
        Editor("Spoken announcements", { open = false }, footer = {
            Button(onClick = {
                val selected = choice?.takeIf { it.valid } ?: speech.default
                Controller.edit(c) { it.copy(speech = SpeechSettings(enabled, selected, repeat)) }
                open = false
            }, enabled = !enabled || choice?.valid == true, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }) {
            SwitchLine("Speak when alarms ring", "The ring softens during speech.",
                enabled) { enabled = it }
            if (enabled) {
                Advisory(PRIVACY_HINT)
                Label("Default for alarms")
                SpeechPicker(choice) { choice = it }
                SwitchLine("Repeat every 30 seconds", "While the alarm is ringing", repeat) { repeat = it }
                Detail("You can choose a different announcement for a date, a series or an automatic rule.")
            } else {
                Detail("Off for all alarms, including any custom messages you’ve set.")
            }
            Detail("Your phone’s speech engine receives the words. Time to Go only requests installed offline voices.")
        }
    }
}

@Composable
internal fun AnnouncementField(speech: SpeechSettings, choice: Announcement?, event: Occurrence?, lead: Int?,
                               change: (Announcement?) -> Unit) {
    if (!speech.enabled) return
    var open by rememberSaveable { mutableStateOf(false) }
    SpeechRow("Announcement", choice?.mode?.label ?: "Default · " + speech.default.mode.label) { open = true }
    if (open) {
        var draft by rememberAnnouncement("override", choice)
        Editor("Announcement", { open = false }, footer = {
            Button(onClick = { change(draft); open = false }, enabled = draft?.valid != false,
                modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }) {
            SpeechPicker(draft, speech.default, event, lead) { draft = it }
            if ((draft ?: speech.default).mode != SpeechMode.SILENT) Detail(PRIVACY_HINT)
        }
    }
}

private val Announcement.valid get() = mode != SpeechMode.CUSTOM || words("", "") != null

@Composable
private fun SpeechPicker(
    current: Announcement?,
    fallback: Announcement? = null,
    event: Occurrence? = null,
    lead: Int? = null,
    choose: (Announcement?) -> Unit
) {
    var custom by rememberSaveable { mutableStateOf(current?.message.orEmpty()) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (fallback != null) FilterChip(current == null, onClick = { choose(null) },
            label = { Text("Use default") })
        SpeechMode.entries.forEach { mode ->
            FilterChip(current?.mode == mode, onClick = {
                choose(Announcement(mode, if (mode == SpeechMode.CUSTOM) custom.trim() else ""))
            }, label = { Text(mode.label) })
        }
    }
    if (current?.mode == SpeechMode.CUSTOM) {
        OutlinedTextField(custom, onValueChange = {
            custom = it.take(MAX_SPOKEN_CHARS).dropLastWhile { ch -> ch.isHighSurrogate() }
            choose(Announcement(SpeechMode.CUSTOM, custom.trim()))
        }, modifier = Modifier.fillMaxWidth(), label = { Text("Say this") },
            placeholder = { Text("Don’t forget the guitar!") },
            supportingText = { Text("${custom.length} / $MAX_SPOKEN_CHARS") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            minLines = 2, maxLines = 4)
    }
    val effective = current ?: fallback ?: return
    if (effective.mode == SpeechMode.SILENT) {
        Detail(if (fallback == null) "Only alarms with their own spoken announcement will speak."
            else "This alarm will ring without speaking.")
    } else {
        SpeechExample(effective, event, lead, current?.mode == SpeechMode.CUSTOM)
    }
}

@Composable
private fun SpeechExample(effective: Announcement, event: Occurrence?, lead: Int?, editingMessage: Boolean) {
    val time = event?.let { LocalContext.current.spokenStart(it.start, it.start - (lead ?: 0) * MINUTE) }
    val words = effective.words(event?.title ?: "Guitar class", time ?: "at 5:30 PM", startingNow = lead == 0)
        ?: return
    if (!editingMessage) {
        val sample = event == null && effective.mode in setOf(SpeechMode.TITLE, SpeechMode.TITLE_TIME)
        Text(if (sample) "Example · “$words”" else "“$words”", style = MaterialTheme.typography.bodyLarge)
    }
    key(words) { VoicePreview(words) }
}

@Composable
private fun VoicePreview(words: String) {
    val c = LocalContext.current
    val state by Controller.state.collectAsStateWithLifecycle()
    val ringing = state.active.isNotEmpty()
    var preview by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<SpeechResult?>(null) }
    LifecycleResumeEffect(Unit) { onPauseOrDispose { preview = false } }
    LaunchedEffect(preview, ringing) {
        if (preview && !ringing) result = OfflineSpeech(c).speak(words)
        preview = false
    }
    OutlinedButton(onClick = { result = null; preview = !preview }, enabled = !ringing) {
        Icon(if (preview) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (preview) "Stop preview" else "Preview voice")
    }
    Detail(when {
        ringing -> "Stop the ringing alarm before previewing."
        result == SpeechResult.NO_VOICE -> "No offline voice available. Check Android’s text-to-speech settings " +
            "for an engine and a downloaded voice. Alarms will still ring."
        result == SpeechResult.FAILED -> "Couldn’t play the preview. Check Android’s text-to-speech settings. " +
            "Alarms will still ring."
        else -> "Uses your phone’s alarm volume."
    })
}
