// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.core

import java.util.UUID

const val TEST_ID = "test"
const val RING_LIMIT = 10 * MINUTE
const val ARRIVAL_GRACE = MINUTE

enum class Phase { WAITING, RINGING, SNOOZED, DONE }

// Intentionally contains no calendar text or account data. A token identifies ONE delivery,
// not the whole appointment, so delayed watch taps cannot silence a later ring.
data class Ticket(
    val key: String,
    val start: Long,
    val due: Long,
    val prepare: Long = 0,
    val token: String = UUID.randomUUID().toString(),
    val phase: Phase = Phase.WAITING,
    val snoozeAt: Long = 0,
    val shown: Boolean = false,
    val ringingSince: Long = 0
) {
    val test get() = key == TEST_ID
    val wakeAt get() = if (phase == Phase.SNOOZED) snoozeAt else due
    val armed get() = phase == Phase.WAITING || phase == Phase.SNOOZED
    val active get() = phase == Phase.RINGING
    fun nextPrep(now: Long) = prepare.takeIf { phase == Phase.WAITING && !shown && it > now }
    fun needsPreparation(now: Long) =
        phase == Phase.WAITING && !shown && prepare in 1..now && due > now && now - prepare <= ARRIVAL_GRACE
    fun maySnooze(now: Long, minutes: Int) = active && minutes > 0 && (test || now + minutes * MINUTE < start)
    fun stop() = copy(phase = Phase.DONE, ringingSince = 0)
    fun snooze(now: Long, minutes: Int): Ticket {
        if (!maySnooze(now, minutes)) return this
        val next = now + minutes * MINUTE
        return copy(phase = Phase.SNOOZED, snoozeAt = next, ringingSince = 0,
            shown = true, token = UUID.randomUUID().toString(), start = if (test) next + DAY else start)
    }
    fun ring(now: Long): Ticket = when {
        !armed || now < wakeAt -> this
        test && now - wakeAt > ARRIVAL_GRACE -> stop()
        !test && now >= start && (start != wakeAt || now - start > ARRIVAL_GRACE) -> stop()
        else -> copy(phase = Phase.RINGING, ringingSince = now, shown = true)
    }
}

object Schedule {
    fun test(now: Long, delay: Long = 15_000L) = Ticket(TEST_ID, now + DAY, now + delay)

    // A missing row after a successful read cancels even a pending snooze. A failed read
    // never comes through this method. It keeps the most recent schedule intact.
    fun reconcile(rows: List<Row>, old: List<Ticket>, now: Long, prepMinutes: Int,
                  rearm: Set<String> = emptySet()): List<Ticket> {
        val known = old.associateBy { it.key }
        val next = linkedMapOf<String, Ticket>()
        for ((event, selection) in rows) {
            val prior = known[event.key]?.takeUnless { event.key in rearm }
            val due = selection.time(event) ?: continue
            val prep = if (prepMinutes > 0) due - prepMinutes * MINUTE else 0L
            ticketFor(event, prior, due, prep, now)?.let { next[event.key] = it }
        }
        // Keep acknowledgments across short provider gaps. A rescan must not rearm a
        // stopped alarm simply because its row vanished and reappeared during sync.
        old.filter { !it.test && it.phase == Phase.DONE && it.start + DAY > now && it.key !in rearm }
            .forEach { next.putIfAbsent(it.key, it) }
        known[TEST_ID]?.takeIf { it.phase != Phase.DONE }?.let { next[TEST_ID] = it }
        return next.values.sortedBy { it.wakeAt }
    }

    private fun ticketFor(event: Occurrence, prior: Ticket?, due: Long, prep: Long, now: Long): Ticket? {
        val start = event.start
        // A zero-lead alarm may arrive just after the event starts. Only retain an
        // existing ticket in that case, never create a new one for a past event.
        val atStart = prior?.due == start && now - start <= ARRIVAL_GRACE
        return when {
            start < now && prior?.active != true && !atStart -> null
            prior?.phase == Phase.DONE -> prior.copy(start = start)
            prior?.start == start && prior.due == due -> prior.updatePreparation(prep, now)
            start <= now -> null
            else -> Ticket(event.key, start, due, prep, shown = prep in 1..now)
        }
    }

    private fun Ticket.updatePreparation(prep: Long, now: Long) =
        if (prepare == prep || phase != Phase.WAITING) this
        else copy(prepare = prep, shown = prep in 1..now)

    fun transition(tickets: List<Ticket>, token: String, transform: (Ticket) -> Ticket) =
        tickets.map { if (it.token == token) transform(it) else it }

    fun prune(tickets: List<Ticket>, now: Long): List<Ticket> = tickets.filter {
        when {
            it.active -> true
            it.phase == Phase.DONE -> !it.test && it.start + DAY > now
            it.test -> now <= it.wakeAt + ARRIVAL_GRACE
            else -> now <= it.start + ARRIVAL_GRACE
        }
    }
}
