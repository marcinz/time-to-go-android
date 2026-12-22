package io.github.marcinz.timetogo.core

import java.util.UUID

const val MINUTE = 60_000L
const val DAY = 24 * 60 * MINUTE
const val SKIP = -1
const val MAX_LEAD = 1440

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
    val enabled: Boolean = true
) {
    fun matches(event: Occurrence): Boolean {
        if (!enabled || !event.ruleEligible || event.calendar !in calendars ||
            phrase.isBlank() || lead !in 0..MAX_LEAD) return false
        return (field != Field.LOCATION && event.title.contains(phrase.trim(), ignoreCase = true)) ||
            (field != Field.TITLE && event.location.contains(phrase.trim(), ignoreCase = true))
    }
}

data class Preferences(
    val selected: Set<String> = emptySet(),
    val privateTags: Set<String> = emptySet(),
    val choices: Map<String, Int> = emptyMap(),
    val rules: List<Rule> = emptyList(),
    val defaultLead: Int = 30,
    val prep: Int = 0,
    val snooze: Int = 5,
    val vibrate: Boolean = true
) {
    fun setChoice(key: String, lead: Int?): Preferences {
        require(lead == null || lead in SKIP..MAX_LEAD)
        return copy(choices = if (lead == null) choices - key else choices + (key to lead))
    }
}

enum class Origin { DATE, SERIES, TAG, RULE, NONE }
data class Selection(
    val lead: Int?,
    val origin: Origin,
    val reason: String,
    val tagWarning: String? = null
) {
    val skipped get() = lead == SKIP
    val enabled get() = lead != null && lead >= 0
    fun time(event: Occurrence): Long? = lead?.takeIf { it >= 0 }?.let { event.start - it * MINUTE }
}

object Selector {
    private val tagLine = Regex("#alarm([0-9]{1,4})", RegexOption.IGNORE_CASE)
    private fun manual(lead: Int, series: Boolean, warning: String?): Selection {
        val scope = if (series) "Entire series" else "Set on phone"
        return Selection(lead, if (series) Origin.SERIES else Origin.DATE,
            if (lead == SKIP) if (series) "Series off" else "Skipped" else scope, warning)
    }

    fun choose(e: Occurrence, p: Preferences): Selection {
        if (!e.available || e.calendar !in p.selected) return Selection(null, Origin.NONE, "Unavailable")
        val tags = e.description.lineSequence().map { it.trim() }
            .filter { it.startsWith("#alarm", ignoreCase = true) }.take(2).toList()
        val minutes = tags.singleOrNull()?.let { tagLine.matchEntire(it) }
            ?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..MAX_LEAD }
        val warning = when {
            tags.isEmpty() -> null
            !e.owner || !e.verifiedSolo -> "Tag ignored on a shared or unverified event"
            e.calendar !in p.privateTags -> "Private tags are off for this calendar"
            tags.size > 1 -> "Multiple tags ignored. Use one #alarm line."
            minutes == null -> "Invalid tag. Try #alarm30 on a line by itself."
            else -> null
        }
        p.choices[e.key]?.let { return manual(it, false, warning) }
        e.series?.let { key -> p.choices[key]?.let { return manual(it, true, warning) } }
        if (warning == null && minutes != null) return Selection(minutes, Origin.TAG, "Calendar tag #alarm$minutes")
        val winner = p.rules.filter { it.matches(e) }.maxByOrNull { it.lead }
        if (winner != null) return Selection(winner.lead, Origin.RULE, "Rule · " + winner.phrase, warning)
        return Selection(null, Origin.NONE, "Off", warning)
    }
}

data class Row(val event: Occurrence, val selection: Selection)
