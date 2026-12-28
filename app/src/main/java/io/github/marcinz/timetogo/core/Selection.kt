// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.core

import java.util.UUID

const val MINUTE = 60_000L
const val DAY = 24 * 60 * MINUTE
const val SKIP = -1
const val MAX_LEAD = 1440
private const val CHOICE_RETENTION = 7 * DAY

// IDs scope all choices to one calendar. No titles, addresses or account names go to the boot store.
fun opaqueId(vararg parts: Any): String =
    UUID.nameUUIDFromBytes(parts.joinToString("\u0000").toByteArray()).toString()

data class CalendarRef(val id: Long, val key: String, val name: String, val account: String)
enum class Reply { ACCEPTED, TENTATIVE, DECLINED, UNKNOWN }
enum class Field(val label: String) { TITLE("Title"), LOCATION("Location"), EITHER("Either") }

data class Occurrence(
    val key: String,
    val calendar: String,
    val series: String?,
    val start: Long,
    val title: String,
    val location: String = "",
    val description: String = "",
    val owner: Boolean = false,
    val reply: Reply = Reply.UNKNOWN,
    val verifiedSolo: Boolean = false,
    val cancelled: Boolean = false,
    val allDay: Boolean = false
) {
    val available get() = !allDay && !cancelled && (owner || reply != Reply.DECLINED)
    val ruleEligible get() = available && (owner || reply == Reply.ACCEPTED)
}

data class Rule(
    val id: String,
    val phrase: String,
    val field: Field,
    val calendars: Set<String>,
    val lead: Int,
    val enabled: Boolean = true,
    val announcement: Announcement? = null
) {
    fun matches(event: Occurrence): Boolean {
        val configured = enabled && phrase.isNotBlank() && lead in 0..MAX_LEAD
        if (!configured || !event.ruleEligible || event.calendar !in calendars) return false
        val query = phrase.trim()
        return when (field) {
            Field.TITLE -> event.title.contains(query, ignoreCase = true)
            Field.LOCATION -> event.location.contains(query, ignoreCase = true)
            Field.EITHER -> event.title.contains(query, true) || event.location.contains(query, true)
        }
    }
}

// Remember only the last known time and calendar for private choices. If the
// provider replaces an event, never guess that another appointment is the same.
data class ChoiceHint(val calendar: String, val start: Long, val series: Boolean)

data class Preferences(
    val selected: Set<String> = emptySet(),
    val privateTags: Set<String> = emptySet(),
    val choices: Map<String, Int> = emptyMap(),
    val rules: List<Rule> = emptyList(),
    val defaultLead: Int = 30,
    val prep: Int = 0,
    val snooze: Int = 5,
    val vibrate: Boolean = true,
    val hints: Map<String, ChoiceHint> = emptyMap(),
    val speech: SpeechSettings = SpeechSettings(),
    val announcements: Map<String, Announcement> = emptyMap()
) {
    fun setChoice(key: String, lead: Int?, announcement: Announcement? = announcements[key]): Preferences {
        require(lead == null || lead in SKIP..MAX_LEAD)
        return copy(choices = if (lead == null) choices - key else choices + (key to lead),
            hints = if (lead == null) hints - key else hints,
            announcements = if (lead == null || lead == SKIP || announcement == null) announcements - key
                else announcements + (key to announcement))
    }

    fun trackChoices(rows: List<Row>, now: Long): Preferences {
        if (choices.isEmpty()) return copy(hints = emptyMap(), announcements = emptyMap())
        val seen = mutableMapOf<String, ChoiceHint>()
        for ((event) in rows) {
            if (event.key in choices) seen[event.key] = ChoiceHint(event.calendar, event.start, false)
            val series = event.series ?: continue
            if (series in choices && event.start > now && event.start < (seen[series]?.start ?: Long.MAX_VALUE))
                seen[series] = ChoiceHint(event.calendar, event.start, true)
        }
        val latest = hints.filterKeys { it in choices } + seen
        // Discard old single-date choices after a grace period for late sync.
        val past = latest.filterValues { !it.series && it.start < now - CHOICE_RETENTION }.keys
        return copy(choices = choices - past, hints = latest - past, announcements = announcements - past)
    }

    fun unmatched(rows: List<Row>, now: Long): List<ChoiceHint> {
        if (hints.isEmpty()) return emptyList()
        val linked = buildSet {
            for ((e) in rows) {
                add(e.key)
                e.series?.let { add(it) }
            }
        }
        return hints.filter { (id, hint) ->
            hint.calendar in selected && hint.start > now && id !in linked && id in choices
        }.values.sortedBy { it.start }
    }
}

enum class Origin { DATE, SERIES, TAG, RULE, NONE }
data class Selection(
    val lead: Int?,
    val origin: Origin,
    val reason: String,
    val tagWarning: String? = null,
    val announcement: Announcement? = null
) {
    val skipped get() = lead == SKIP
    val enabled get() = lead != null && lead >= 0
    fun time(event: Occurrence): Long? = lead?.takeIf { it >= 0 }?.let { event.start - it * MINUTE }
}

object Selector {
    private val tagLine = Regex("#alarm([0-9]{1,4})", RegexOption.IGNORE_CASE)
    private fun manual(lead: Int, series: Boolean, warning: String?): Selection {
        val reason = when {
            lead == SKIP -> if (series) "Series off" else "Skipped"
            series -> "Entire series"
            else -> "Set on phone"
        }
        return Selection(lead, if (series) Origin.SERIES else Origin.DATE, reason, warning)
    }

    private data class Tag(val minutes: Int?, val warning: String?)

    private fun parseTag(e: Occurrence, p: Preferences): Tag {
        val tags = e.description.lineSequence().map { it.trim() }
            .filter { it.startsWith("#alarm", ignoreCase = true) }.take(2).toList()
        val minutes = tags.singleOrNull()?.let { tagLine.matchEntire(it) }
            ?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..MAX_LEAD }
        val warning = when {
            tags.isEmpty() -> null
            !e.owner || !e.verifiedSolo -> "Tag ignored on a shared or unverified event"
            e.calendar !in p.privateTags -> "Reading tags is off for this calendar"
            tags.size > 1 -> "Multiple tags ignored. Use one #alarm line."
            minutes == null -> "Invalid tag. Try #alarm30 on a line by itself."
            else -> null
        }
        return Tag(minutes.takeIf { warning == null }, warning)
    }

    fun choose(e: Occurrence, p: Preferences): Selection {
        if (!e.available || e.calendar !in p.selected) return Selection(null, Origin.NONE, "Unavailable")
        val tag = parseTag(e, p)
        val date = p.choices[e.key]
        val series = e.series?.let { p.choices[it] }
        return when {
            date != null -> manual(date, false, tag.warning).copy(announcement = p.announcements[e.key])
            series != null -> manual(series, true, tag.warning).copy(announcement = p.announcements[e.series])
            tag.minutes != null -> Selection(tag.minutes, Origin.TAG, "Calendar tag #alarm" + tag.minutes)
            else -> fromRules(e, p.rules, tag.warning)
        }
    }

    private fun fromRules(event: Occurrence, rules: List<Rule>, warning: String?): Selection {
        val winner = rules.filter { it.matches(event) }.maxByOrNull { it.lead }
        return if (winner == null) Selection(null, Origin.NONE, "Off", warning)
        else Selection(winner.lead, Origin.RULE, "Rule · " + winner.phrase, warning, winner.announcement)
    }
}

data class Row(val event: Occurrence, val selection: Selection)
