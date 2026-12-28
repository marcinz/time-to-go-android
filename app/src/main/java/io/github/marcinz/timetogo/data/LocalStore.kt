// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.data

import android.content.Context
import android.util.AtomicFile
import io.github.marcinz.timetogo.core.Announcement
import io.github.marcinz.timetogo.core.ChoiceHint
import io.github.marcinz.timetogo.core.Field
import io.github.marcinz.timetogo.core.MAX_SPOKEN_CHARS
import io.github.marcinz.timetogo.core.Phase
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.Rule
import io.github.marcinz.timetogo.core.SpeechMode
import io.github.marcinz.timetogo.core.SpeechSettings
import io.github.marcinz.timetogo.core.Ticket
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

data class BootState(
    val tickets: List<Ticket> = emptyList(),
    val snooze: Int = 5,
    val vibrate: Boolean = true,
    val checked: Long = 0
)

private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
private fun JSONArray.strings() = (0 until length()).map { getString(it) }.toSet()

private fun Announcement.json() = JSONObject().apply {
    put("mode", mode.name)
    if (mode == SpeechMode.CUSTOM) put("message", message.take(MAX_SPOKEN_CHARS))
}

private fun JSONObject.announcement(): Announcement {
    val mode = SpeechMode.entries.find { it.name == optString("mode") } ?: SpeechMode.SILENT
    return if (mode == SpeechMode.CUSTOM) Announcement(mode, optString("message", "").take(MAX_SPOKEN_CHARS))
        else Announcement(mode)
}

// Only settings.json can contain speech preferences. Device-protected alarms.json must stay text-free.
private fun JSONObject.speechSettings(): SpeechSettings {
    val speech = optJSONObject("speech") ?: return SpeechSettings()
    val default = speech.optJSONObject("default")?.announcement()
    return if (default == null) SpeechSettings()
        else SpeechSettings(speech.optBoolean("enabled"), default, speech.optBoolean("repeat"))
}

private fun JSONObject.overrides(choices: JSONObject): Map<String, Announcement> {
    val saved = optJSONObject("announcements") ?: return emptyMap()
    return buildMap {
        for (id in saved.keys()) {
            if (choices.optInt(id, -1) >= 0) saved.optJSONObject(id)?.let { put(id, it.announcement()) }
        }
    }
}

// Access is serialized on the alarm worker. Retain the previous file if a write is interrupted.
private fun AtomicFile.read(): JSONObject? =
    if (!baseFile.exists() && !File(baseFile.path + ".bak").exists()) null
    else JSONObject(readFully().toString(Charsets.UTF_8))

private fun AtomicFile.write(value: JSONObject) {
    val out = startWrite()
    var committed = false
    try {
        out.write(value.toString().toByteArray())
        finishWrite(out)
        committed = true
    } finally {
        if (!committed) failWrite(out)
    }
}

class LocalStore(private val context: Context) {
    private val boot = AtomicFile(File(context.createDeviceProtectedStorageContext().noBackupFilesDir, "alarms.json"))
    private val settings get() = AtomicFile(File(context.noBackupFilesDir, "settings.json"))

    fun readPreferences(): Preferences {
        val o = settings.read() ?: return Preferences()
        val choices = o.getJSONObject("choices")
        return Preferences(
            o.getJSONArray("selected").strings(), o.getJSONArray("tags").strings(),
            choices.keys().asSequence().associateWith { choices.getInt(it) },
            o.getJSONArray("rules").objects().map {
                Rule(it.getString("id"), it.getString("phrase"), Field.valueOf(it.getString("field")),
                    it.getJSONArray("calendars").strings(), it.getInt("lead"), it.getBoolean("enabled"),
                    it.optJSONObject("announcement")?.announcement())
            },
            o.getInt("lead"), o.getInt("prep"), o.getInt("snooze"), o.getBoolean("vibrate"),
            o.optJSONArray("hints")?.objects()?.associate {
                it.getString("id") to ChoiceHint(it.getString("calendar"), it.getLong("start"), it.getBoolean("series"))
            }.orEmpty(),
            o.speechSettings(), o.overrides(choices)
        )
    }

    fun save(p: Preferences) {
        settings.write(JSONObject().apply {
            put("selected", JSONArray(p.selected))
            put("tags", JSONArray(p.privateTags))
            put("choices", JSONObject(p.choices))
            put("speech", JSONObject().apply {
                put("enabled", p.speech.enabled)
                put("default", p.speech.default.json())
                put("repeat", p.speech.repeat)
            })
            put("announcements", JSONObject().apply {
                p.announcements.forEach { (id, value) -> put(id, value.json()) }
            })
            put("hints", JSONArray(p.hints.map { (id, hint) ->
                JSONObject().apply {
                    put("id", id)
                    put("calendar", hint.calendar)
                    put("start", hint.start)
                    put("series", hint.series)
                }
            }))
            put("rules", JSONArray(p.rules.map { r ->
                JSONObject().apply {
                    put("id", r.id)
                    put("phrase", r.phrase)
                    put("field", r.field.name)
                    put("calendars", JSONArray(r.calendars))
                    put("lead", r.lead)
                    put("enabled", r.enabled)
                    put("announcement", r.announcement?.json())
                }
            }))
            put("lead", p.defaultLead)
            put("prep", p.prep)
            put("snooze", p.snooze)
            put("vibrate", p.vibrate)
        })
    }

    fun readBoot(): BootState {
        val o = boot.read() ?: return BootState()
        return BootState(o.getJSONArray("alarms").objects().map { t ->
            Ticket(t.getString("id"), t.getLong("start"), t.getLong("due"),
                t.getLong("prep"), t.getString("token"), Phase.valueOf(t.getString("phase")),
                t.getLong("snooze"), t.getBoolean("shown"), t.getLong("since"))
        }, o.getInt("interval"), o.getBoolean("vibrate"), o.getLong("checked"))
    }

    fun save(b: BootState) {
        boot.write(JSONObject().apply {
            put("interval", b.snooze)
            put("vibrate", b.vibrate)
            put("checked", b.checked)
            put("alarms", JSONArray(b.tickets.map { t ->
                JSONObject().apply {
                    put("id", t.key)
                    put("start", t.start)
                    put("due", t.due)
                    put("prep", t.prepare)
                    put("token", t.token)
                    put("phase", t.phase.name)
                    put("snooze", t.snoozeAt)
                    put("shown", t.shown)
                    put("since", t.ringingSince)
                }
            }))
        })
    }
}
