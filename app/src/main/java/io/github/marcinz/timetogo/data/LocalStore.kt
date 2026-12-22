// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.data

import android.content.Context
import android.util.AtomicFile
import io.github.marcinz.timetogo.core.ChoiceHint
import io.github.marcinz.timetogo.core.Field
import io.github.marcinz.timetogo.core.Phase
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.Rule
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
                    it.getJSONArray("calendars").strings(), it.getInt("lead"), it.getBoolean("enabled"))
            },
            o.getInt("lead"), o.getInt("prep"), o.getInt("snooze"), o.getBoolean("vibrate"),
            o.optJSONArray("hints")?.objects()?.associate {
                it.getString("id") to ChoiceHint(it.getString("calendar"), it.getLong("start"), it.getBoolean("series"))
            }.orEmpty()
        )
    }

    fun save(p: Preferences) {
        settings.write(JSONObject().apply {
            put("selected", JSONArray(p.selected))
            put("tags", JSONArray(p.privateTags))
            put("choices", JSONObject(p.choices))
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
