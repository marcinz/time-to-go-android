// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.alarm

import android.content.Context
import android.content.Intent
import io.github.marcinz.timetogo.core.*
import io.github.marcinz.timetogo.data.*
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
        enqueue(c, restore = restore, finished = finished)

    fun edit(c: Context, rearm: Set<String> = emptySet(), update: (Preferences) -> Preferences) =
        enqueue(c, rearm = rearm, update = update)

    fun test(c: Context) = enqueue(c, action = "test")
    fun cancelTest(c: Context) = enqueue(c, action = "cancelTest")

    fun dispatch(c: Context, action: String, token: String?, finished: () -> Unit = {}) =
        enqueue(c, action = action, token = token, finished = finished)

    private fun enqueue(
        context: Context, action: String = "refresh", token: String? = null, restore: Boolean = false,
        rearm: Set<String> = emptySet(), update: ((Preferences) -> Preferences)? = null, finished: () -> Unit = {}
    ) {
        val c = context.applicationContext
        serial.execute {
            try {
                reconcile(c, action, token, restore, rearm, update)
            } catch (_: Exception) {
                // Do not log exceptions containing calendar queries, accounts or event text.
                mutable.value = mutable.value.copy(loaded = true, scheduled = false,
                    warning = "Couldn’t confirm the alarm schedule. Check storage and refresh.")
            } finally {
                finished()
            }
        }
    }

    private fun reconcile(
        c: Context, action: String, token: String?, restore: Boolean, rearm: Set<String>,
        update: ((Preferences) -> Preferences)?
    ) {
        Alerts.channels(c)
        val store = LocalStore(c)
        val old = store.readBoot()
        val unlocked = c.unlocked()
        val access = Access.read(c)
        val before = mutable.value
        var rows = before.rows
        var calendars = before.calendars
        var checked = old.checked
        var warning = before.warning
        var tickets = old.tickets
        var prefs = if (unlocked) store.readPreferences() else Preferences(snooze = old.snooze, vibrate = old.vibrate)
        if (update != null && unlocked) {
            prefs = update(prefs)
            store.save(prefs)
        }

        // User controls must not wait for a provider query. The unique, immutable token
        // binds each notification action to just the alarm that produced it.
        val control = action == SystemAlarms.STOP || action == SystemAlarms.SNOOZE || action == SystemAlarms.EXPIRY
        val delivery = action == SystemAlarms.LEAVE || action == SystemAlarms.PREP
        val offlineAction = control || action == "test" || action == "cancelTest"
        if (!offlineAction && unlocked) {
            warning = null
            if (access.calendar) {
                runCatching {
                    if (prefs.selected.isEmpty()) RefreshJob.cancel(c) else RefreshJob.register(c)
                }.onFailure { warning = "Background refresh is unavailable. Open the app to refresh." }
                try {
                    val snapshot = CalendarReader.read(c.contentResolver, prefs, System.currentTimeMillis(),
                        if (delivery) 1900 else 4300)
                    checked = System.currentTimeMillis()
                    rows = snapshot.rows
                    calendars = snapshot.calendars
                    val tracked = prefs.trackChoices(rows, checked)
                    if (tracked != prefs) {
                        store.save(tracked)
                        prefs = tracked
                    }
                    tickets = Schedule.reconcile(rows, tickets, checked, prefs.prep, rearm)
                } catch (_: SecurityException) {
                    rows = emptyList()
                    calendars = emptyList()
                    tickets = tickets.filter { it.test }
                    warning = "Calendar access is unavailable. Check permission and refresh."
                } catch (_: Exception) {
                    warning = "Calendar unavailable. Using the last schedule until the next successful check."
                    if (update != null) {
                        // A private skip or a disabled calendar takes effect even during a failed read.
                        rows = rows.filter { it.event.calendar in prefs.selected }
                            .map { Row(it.event, Selector.choose(it.event, prefs)) }
                        val affected = before.rows.map { it.event.key }.toSet()
                        tickets = Schedule.reconcile(rows, tickets, System.currentTimeMillis(), prefs.prep, rearm) +
                            tickets.filter { !it.test && it.key !in affected && it.phase != Phase.DONE }
                    }
                }
            } else {
                RefreshJob.cancel(c)
                calendars = emptyList()
                rows = emptyList()
                checked = 0
                tickets = tickets.filter { it.test }
            }
        }
        val now = System.currentTimeMillis()
        if (restore) {
            tickets = tickets.map { t ->
                if (!t.active) t
                else if (now - t.ringingSince in 0 until RING_LIMIT)
                    t.copy(phase = Phase.SNOOZED, snoozeAt = now + 1500L)
                else t.stop()
            }
        }
        val prepAlerts = mutableListOf<Ticket>()
        if (control && token != null) {
            tickets = Schedule.transition(tickets, token) { t ->
                when {
                    action == SystemAlarms.STOP && (t.active || t.phase == Phase.SNOOZED) -> t.stop()
                    action == SystemAlarms.SNOOZE -> t.snooze(now, prefs.snooze)
                    action == SystemAlarms.EXPIRY && t.active -> t.stop()
                    else -> t
                }
            }
        } else if (action == "test" || action == "cancelTest") {
            tickets = tickets.filterNot { it.test }
            if (action == "test" && access.ready) tickets += Schedule.test(now)
        }
        if (access.ready) {
            // A rescan can race the preparation broadcast. Claim it here before
            // replacing the old system alarm. Only the exact LEAVE broadcast rings.
            tickets = tickets.map { t ->
                when {
                    action == SystemAlarms.LEAVE && t.armed && t.wakeAt <= now -> t.ring(now)
                    t.needsPreparation(now) && access.preparation -> t.copy(shown = true).also { prepAlerts += it }
                    else -> t
                }
            }
        }
        tickets = Schedule.prune(tickets, now)
        val nextBoot = BootState(tickets, prefs.snooze, prefs.vibrate, checked)
        if (nextBoot != old) store.save(nextBoot)
        val scheduled = SystemAlarms.replace(c, tickets, access, now)
        if (access.ready && !scheduled) warning = "Couldn’t schedule an exact alarm. Check Alarms & reminders."
        val next = ScreenState(prefs, calendars, rows, nextBoot, access, true, warning, scheduled)
        mutable.value = next
        val previous = old.tickets.associateBy { it.token }
        val current = tickets.associateBy { it.token }
        previous.values.forEach { t ->
            val new = current[t.token]
            if (new == null || new.phase != t.phase || t.prepare != new.prepare || t.shown && !new.shown)
                Alerts.clear(c, t)
        }
        prepAlerts.forEach { Alerts.prepare(c, it, next) }
        if (next.active.any { previous[it.token]?.active != true }) {
            val intent = Intent(c, RingService::class.java)
            try {
                RingService.markStarting()
                c.startForegroundService(intent)
            } catch (_: IllegalStateException) {
                RingService.clearRequest()
                // The OS may have withdrawn a background exemption. Keep actionable controls.
                next.active.forEach { Alerts.ring(c, it, next) }
                mutable.value = next.copy(warning = "Android blocked alarm playback. Check alarm access.")
            }
        }
        if (unlocked && !offlineAction && !delivery && next.active.isNotEmpty() &&
            !RingService.running && !RingService.isStarting() && !restore) {
            // A recoverable process death may leave an in-progress alarm in the boot store.
            // Re-enter through AlarmManager so that Android grants the alarm firing exemption.
            val recovered = nextBoot.copy(tickets = tickets.map { t ->
                if (!t.active) t else if (now - t.ringingSince in 0 until RING_LIMIT)
                    t.copy(phase = Phase.SNOOZED, snoozeAt = now + 1000L) else t.stop()
            })
            store.save(recovered)
            SystemAlarms.replace(c, recovered.tickets, access, now)
            mutable.value = next.copy(boot = recovered)
        }
    }
}
