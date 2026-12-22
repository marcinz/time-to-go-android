// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.alarm

import android.content.Context
import io.github.marcinz.timetogo.core.Phase
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.RING_LIMIT
import io.github.marcinz.timetogo.core.Row
import io.github.marcinz.timetogo.core.Schedule
import io.github.marcinz.timetogo.core.Selector
import io.github.marcinz.timetogo.core.Ticket
import io.github.marcinz.timetogo.data.BootState
import io.github.marcinz.timetogo.data.CalendarReader
import io.github.marcinz.timetogo.data.LocalStore

internal const val TEST = "test"
internal const val CANCEL_TEST = "cancelTest"
private const val DELIVERY_QUERY_MS = 1_900L
private const val REFRESH_QUERY_MS = 4_300L
private const val RESTORE_DELAY_MS = 1_500L
private const val RECOVERY_DELAY_MS = 1_000L

internal data class Request(
    val action: String = "refresh",
    val token: String? = null,
    val restore: Boolean = false,
    val rearm: Set<String> = emptySet(),
    val update: ((Preferences) -> Preferences)? = null
) {
    val delivery get() = action == SystemAlarms.LEAVE || action == SystemAlarms.PREP
    val control get() = action == SystemAlarms.STOP || action == SystemAlarms.SNOOZE || action == SystemAlarms.EXPIRY
    val offline get() = control || action == TEST || action == CANCEL_TEST
}

// Each request runs on Controller's serial executor. Never keep a pending calendar read
// or a partially updated list of tickets across requests.
internal class ScheduleUpdate(
    private val context: Context,
    private val request: Request,
    private val before: ScreenState
) {
    private val store = LocalStore(context)
    val old = store.readBoot()
    val prepAlerts = mutableListOf<Ticket>()
    private val unlocked = context.unlocked()
    private val access = Access.read(context)
    private var rows = before.rows
    private var calendars = before.calendars
    private var checked = old.checked
    private var warning = before.warning
    private var tickets = old.tickets
    private var prefs = if (unlocked) store.readPreferences()
        else Preferences(snooze = old.snooze, vibrate = old.vibrate)

    fun apply(): ScreenState {
        if (unlocked && request.update != null) {
            prefs = request.update(prefs)
            store.save(prefs)
        }
        // Phone and watch controls never wait for a new provider query.
        if (unlocked && !request.offline) refreshCalendar()
        val now = System.currentTimeMillis()
        when {
            request.restore -> recoverPlayback(now, RESTORE_DELAY_MS)
            request.offline -> handleCommand(now)
            !request.delivery && unlocked && playbackInterrupted() -> recoverPlayback(now, RECOVERY_DELAY_MS)
        }
        if (access.ready) tickets = tickets.map { deliver(it, now) }
        tickets = Schedule.prune(tickets, now)
        val boot = BootState(tickets, prefs.snooze, prefs.vibrate, checked)
        if (boot != old) store.save(boot)
        val scheduled = SystemAlarms.replace(context, tickets, access, now)
        if (access.ready && !scheduled) warning = "Couldn’t schedule an exact alarm. Check Alarms & reminders."
        return ScreenState(prefs, calendars, rows, boot, access, true, warning, scheduled)
    }

    private fun refreshCalendar() {
        warning = null
        if (!access.calendar) {
            RefreshJob.cancel(context)
            clearCalendar()
            return
        }
        runCatching {
            if (prefs.selected.isEmpty()) RefreshJob.cancel(context) else RefreshJob.register(context)
        }.onFailure { warning = "Background refresh is unavailable. Open the app to refresh." }

        val timeout = if (request.delivery) DELIVERY_QUERY_MS else REFRESH_QUERY_MS
        val snapshot = runCatching {
            CalendarReader.read(context.contentResolver, prefs, System.currentTimeMillis(), timeout)
        }.getOrElse { failure ->
            when (failure) {
                is SecurityException -> {
                    clearCalendar()
                    warning = "Calendar access is unavailable. Check permission and refresh."
                }
                is Exception -> useSavedSchedule()
                else -> throw failure
            }
            return
        }
        checked = System.currentTimeMillis()
        rows = snapshot.rows
        calendars = snapshot.calendars
        val tracked = prefs.trackChoices(rows, checked)
        if (tracked != prefs) {
            store.save(tracked)
            prefs = tracked
        }
        tickets = Schedule.reconcile(rows, tickets, checked, prefs.prep, request.rearm)
    }

    private fun clearCalendar() {
        rows = emptyList()
        calendars = emptyList()
        checked = 0
        tickets = tickets.filter { it.test }
    }

    private fun useSavedSchedule() {
        warning = "Calendar unavailable. Using the last schedule until the next successful check."
        if (request.update == null) return
        // Apply a skip or calendar change even if the provider is temporarily unavailable.
        val affected = rows.mapTo(mutableSetOf()) { it.event.key }
        rows = rows.filter { it.event.calendar in prefs.selected }
            .map { Row(it.event, Selector.choose(it.event, prefs)) }
        val unchanged = tickets.filter { !it.test && it.key !in affected && it.phase != Phase.DONE }
        tickets = Schedule.reconcile(rows, tickets, System.currentTimeMillis(), prefs.prep, request.rearm) + unchanged
    }

    private fun playbackInterrupted() =
        tickets.any { it.active } && !RingService.running && !RingService.isStarting()

    // Re-enter through AlarmManager after a reboot or process death so Android grants
    // the background playback exemption for the new delivery.
    private fun recoverPlayback(now: Long, delay: Long) {
        tickets = tickets.map { ticket ->
            when {
                !ticket.active -> ticket
                now - ticket.ringingSince in 0 until RING_LIMIT ->
                    ticket.copy(phase = Phase.SNOOZED, snoozeAt = now + delay)
                else -> ticket.stop()
            }
        }
    }

    private fun handleCommand(now: Long) {
        if (request.control) {
            // A delayed watch tap may act only on the delivery that sent it.
            val token = request.token ?: return
            tickets = Schedule.transition(tickets, token) { ticket ->
                when (request.action) {
                    SystemAlarms.STOP -> if (ticket.active || ticket.phase == Phase.SNOOZED) ticket.stop() else ticket
                    SystemAlarms.SNOOZE -> ticket.snooze(now, prefs.snooze)
                    SystemAlarms.EXPIRY -> if (ticket.active) ticket.stop() else ticket
                    else -> ticket
                }
            }
        } else {
            tickets = tickets.filterNot { it.test }
            if (request.action == TEST && access.ready) tickets += Schedule.test(now)
        }
    }

    // A refresh can race a prep broadcast. Claim a reminder once before replacing
    // the system alarm. Only the exact LEAVE broadcast may start ringing.
    private fun deliver(ticket: Ticket, now: Long) = when {
        request.action == SystemAlarms.LEAVE && ticket.armed && ticket.wakeAt <= now -> ticket.ring(now)
        ticket.needsPreparation(now) && access.preparation -> ticket.copy(shown = true).also { prepAlerts += it }
        else -> ticket
    }
}
