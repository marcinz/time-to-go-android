// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.ui

import android.content.Context
import android.text.format.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date

private const val MILLIS_PER_SECOND = 1_000L
private const val MINUTES_PER_HOUR = 60
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR

fun secondsLeft(at: Long, now: Long) = ((at - now).coerceAtLeast(0) + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND

fun Context.clock(instant: Long): String = DateFormat.getTimeFormat(this).format(Date(instant))
fun localDate(instant: Long): LocalDate = Instant.ofEpochMilli(instant).atZone(ZoneId.systemDefault()).toLocalDate()
fun dayLabel(instant: Long, now: Long = System.currentTimeMillis()): String {
    val d = localDate(instant)
    return when (d) {
        localDate(now) -> "Today"
        localDate(now).plusDays(1) -> "Tomorrow"
        else -> d.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
    }
}
fun leadText(n: Int) = when {
    n == 0 -> "At start"
    n == MINUTES_PER_HOUR -> "1 hour early"
    n == MINUTES_PER_DAY -> "1 day early"
    n > MINUTES_PER_HOUR && n % MINUTES_PER_HOUR == 0 -> (n / MINUTES_PER_HOUR).toString() + " hours early"
    else -> "$n min early"
}
