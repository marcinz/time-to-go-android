// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.core

const val MAX_SPOKEN_CHARS = 140

// A null override follows the default. SILENT still rings, even when the default speaks.
enum class SpeechMode { SILENT, GENERIC, TITLE, TITLE_TIME, CUSTOM }

data class Announcement(val mode: SpeechMode, val message: String = "") {
    fun words(title: String, startsAt: String, startingNow: Boolean = false): String? {
        val name = title.spokenText()
        val named = name.isNotEmpty() && name != "Untitled event"
        return when {
            mode == SpeechMode.SILENT -> null
            mode == SpeechMode.CUSTOM -> message.spokenText().ifBlank { null }
            mode == SpeechMode.GENERIC || !named -> "It’s time to leave."
            startingNow -> "$name starts now."
            mode == SpeechMode.TITLE_TIME -> "$name starts $startsAt. Time to go."
            else -> "Time to leave for $name."
        }
    }
}

// Bound both calendar-supplied titles and private messages. Keep control characters out of requests.
private val breaks = Regex("[\\s\\p{Cc}\\p{Cf}]+")
private fun String.spokenText() = take(MAX_SPOKEN_CHARS).dropLastWhile { it.isHighSurrogate() }
    .replace(breaks, " ").trim()

data class SpeechSettings(
    val enabled: Boolean = false,
    val default: Announcement = Announcement(SpeechMode.GENERIC),
    val repeat: Boolean = false
) {
    fun resolve(override: Announcement?): Announcement? =
        (override ?: default).takeIf { enabled && it.mode != SpeechMode.SILENT }
}
