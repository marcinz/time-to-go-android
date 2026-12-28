// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.alarm

import android.content.Context
import android.os.SystemClock
import android.text.format.DateFormat
import io.github.marcinz.timetogo.core.Row
import io.github.marcinz.timetogo.core.Ticket
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val FIRST_RING_MS = 1_800L
private const val REPEAT_MS = 30_000L

internal data class SpokenAlarm(val token: String, val words: String, val repeat: Boolean)

// Compare with the departure date, including in a preview for a future event.
internal fun Context.spokenStart(start: Long, at: Long = System.currentTimeMillis()): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    val date = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
    val prefix = if (date == day.plusDays(1)) "tomorrow " else ""
    return prefix + "at " + DateFormat.getTimeFormat(this).format(Date(start))
}

// Never read stale calendar text after a failed refresh, revoked access or a reboot.
private fun ScreenState.freshRow(ticket: Ticket): Row? {
    if (!access.calendar || warning != null) return null
    return find(ticket.key)?.takeIf {
        it.event.start == ticket.start && it.selection.time(it.event) == ticket.due
    }
}

internal fun ScreenState.spokenAlarms(startLabel: (Long) -> String): List<SpokenAlarm> {
    val settings = prefs.speech
    if (!settings.enabled) return emptyList()
    return active.mapNotNull { ticket ->
        val row = if (ticket.test) null else freshRow(ticket) ?: return@mapNotNull null
        val announcement = settings.resolve(row?.selection?.announcement) ?: return@mapNotNull null
        val startingNow = ticket.test || ticket.due == ticket.start
        val words = announcement.words(row?.event?.title ?: "Test alarm", startLabel(ticket.start), startingNow)
        words?.let { SpokenAlarm(ticket.token, it, settings.repeat) }
    }
}

// One job per delivery, including completed one-shots. A state refresh must not replay them.
// The same cancellation path handles phone buttons, mirrored watch actions and the alarm timeout.
internal class RingAnnouncements(
    private val scope: CoroutineScope,
    private val speak: suspend (String) -> SpeechResult,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val pause: suspend (Long) -> Unit = { delay(it) }
) {
    private val jobs = mutableMapOf<SpokenAlarm, Job>()
    private val speaker = Mutex()

    fun update(active: List<SpokenAlarm>) {
        for (removed in jobs.keys - active.toSet()) jobs.remove(removed)?.cancel()
        for (alarm in active) {
            jobs.getOrPut(alarm) { scope.launch { announce(alarm) } }
        }
    }

    private suspend fun announce(alarm: SpokenAlarm) {
        pause(FIRST_RING_MS)
        do {
            val next = speaker.withLock {
                val started = now()
                if (speak(alarm.words) != SpeechResult.SPOKEN || !alarm.repeat) return
                started + REPEAT_MS
            }
            pause((next - now()).coerceAtLeast(0L))
        } while (true)
    }
}
