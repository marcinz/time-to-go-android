// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.alarm

import android.content.Context
import android.content.Intent
import io.github.marcinz.timetogo.core.CalendarRef
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.Row
import io.github.marcinz.timetogo.core.Ticket
import io.github.marcinz.timetogo.data.BootState
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ScreenState(
    val prefs: Preferences = Preferences(),
    val calendars: List<CalendarRef> = emptyList(),
    val rows: List<Row> = emptyList(),
    val boot: BootState = BootState(),
    val access: Access = Access(),
    val loaded: Boolean = false,
    val warning: String? = null,
    val scheduled: Boolean = false
) {
    val active get() = boot.tickets.filter { it.active }
    val next get() = boot.tickets.filter { it.armed }.minByOrNull { it.wakeAt }
    fun find(key: String) = rows.firstOrNull { it.event.key == key }
    fun title(ticket: Ticket) = if (ticket.test) "Test alarm" else find(ticket.key)?.event?.title ?: "Time to leave"
}

object Controller {
    private val serial = Executors.newSingleThreadExecutor()
    private val mutable = MutableStateFlow(ScreenState())
    val state = mutable.asStateFlow()

    fun refresh(c: Context, restore: Boolean = false, finished: () -> Unit = {}) =
        enqueue(c, Request(restore = restore), finished)

    fun edit(c: Context, rearm: Set<String> = emptySet(), update: (Preferences) -> Preferences) =
        enqueue(c, Request(rearm = rearm, update = update))

    fun test(c: Context) = enqueue(c, Request(TEST))
    fun cancelTest(c: Context) = enqueue(c, Request(CANCEL_TEST))

    fun dispatch(c: Context, action: String, token: String?, finished: () -> Unit = {}) =
        enqueue(c, Request(action, token), finished)

    private fun enqueue(context: Context, request: Request, finished: () -> Unit = {}) {
        val c = context.applicationContext
        serial.execute {
            try {
                Alerts.channels(c)
                val change = ScheduleUpdate(c, request, mutable.value)
                val next = change.apply()
                mutable.value = next
                publish(c, next, change)
            } catch (_: Exception) {
                // Do not log exceptions containing calendar queries, accounts or event text.
                mutable.value = mutable.value.copy(loaded = true, scheduled = false,
                    warning = "Couldn’t confirm the alarm schedule. Check storage and refresh.")
            } finally {
                finished()
            }
        }
    }

    private fun publish(c: Context, next: ScreenState, change: ScheduleUpdate) {
        val previous = change.old.tickets.associateBy { it.token }
        val current = next.boot.tickets.associateBy { it.token }
        for (ticket in previous.values) {
            val replacement = current[ticket.token]
            if (replacement == null || ticket.needsClear(replacement)) Alerts.clear(c, ticket)
        }
        change.prepAlerts.forEach { Alerts.prepare(c, it, next) }
        if (next.active.any { previous[it.token]?.active != true }) startPlayback(c, next)
    }

    private fun Ticket.needsClear(new: Ticket) =
        phase != new.phase || prepare != new.prepare || (shown && !new.shown)

    private fun startPlayback(c: Context, next: ScreenState) {
        try {
            RingService.markStarting()
            c.startForegroundService(Intent(c, RingService::class.java))
        } catch (_: IllegalStateException) {
            RingService.clearRequest()
            // The OS may have withdrawn a background exemption. Keep actionable controls.
            next.active.forEach { Alerts.ring(c, it, next) }
            mutable.value = next.copy(warning = "Android blocked alarm playback. Check alarm access.")
        }
    }
}
