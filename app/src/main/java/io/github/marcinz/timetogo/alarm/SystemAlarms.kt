// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.alarm

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.UserManager
import io.github.marcinz.timetogo.MainActivity
import io.github.marcinz.timetogo.core.Ticket

data class Access(
    val calendar: Boolean = false,
    val exact: Boolean = false,
    val appNotifications: Boolean = false,
    val departureChannel: Boolean = true,
    val fullScreen: Boolean = false,
    val volume: Int = 0,
    val quiet: Boolean = false,
    val preparation: Boolean = false,
    val alarmPopup: Boolean = false
) {
    val notifications get() = appNotifications && departureChannel
    val ready get() = exact && notifications
    companion object {
        fun read(c: Context): Access {
            val nm = c.getSystemService(NotificationManager::class.java)
            fun importance(id: String) =
                nm.getNotificationChannel(id)?.importance ?: NotificationManager.IMPORTANCE_DEFAULT
            val alarm = importance(Alerts.DEPARTURES)
            return Access(
                calendar = c.checkSelfPermission(Manifest.permission.READ_CALENDAR) ==
                    PackageManager.PERMISSION_GRANTED,
                exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
                appNotifications = nm.areNotificationsEnabled(),
                departureChannel = alarm != NotificationManager.IMPORTANCE_NONE,
                fullScreen = Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE ||
                    nm.canUseFullScreenIntent(),
                volume = c.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM),
                quiet = nm.currentInterruptionFilter !in setOf(NotificationManager.INTERRUPTION_FILTER_ALL,
                    NotificationManager.INTERRUPTION_FILTER_UNKNOWN),
                preparation = importance(Alerts.PREPARATION) != NotificationManager.IMPORTANCE_NONE,
                alarmPopup = alarm >= NotificationManager.IMPORTANCE_HIGH
            )
        }
    }
}

fun Context.unlocked() = getSystemService(UserManager::class.java).isUserUnlocked

object SystemAlarms {
    const val LEAVE = "leave"
    const val PREP = "prepare"
    const val STOP = "stop"
    const val SNOOZE = "snooze"
    const val EXPIRY = "expiry"
    private const val MIN_SCHEDULING_DELAY_MS = 150L
    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun action(c: Context, action: String, token: String = "next"): PendingIntent {
        val intent = Intent(c, AlarmReceiver::class.java).apply {
            this.action = action
            data = Uri.Builder().scheme("timetogo").authority("alarm").appendPath(token).build()
        }
        return PendingIntent.getBroadcast(c, 0, intent, FLAGS)
    }

    fun home(c: Context): PendingIntent = PendingIntent.getActivity(c, 0,
        Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), FLAGS)

    // Schedule the nearest of each kind. A broadcast consumes every due item and arms
    // the next one. This avoids Android's per-app alarm limit for broad calendar rules.
    fun replace(c: Context, list: List<Ticket>, access: Access, now: Long): Boolean {
        val am = c.getSystemService(AlarmManager::class.java)
        val departure = action(c, LEAVE)
        val preparation = action(c, PREP)
        val next = list.filter { it.armed }.minOfOrNull { it.wakeAt }
        val prep = list.mapNotNull { it.nextPrep(now) }.minOrNull()
        if (!access.ready) {
            am.cancel(departure)
            am.cancel(preparation)
            return false
        }
        return try {
            if (next != null) {
                val time = next.coerceAtLeast(now + MIN_SCHEDULING_DELAY_MS)
                am.setAlarmClock(AlarmManager.AlarmClockInfo(time, home(c)), departure)
            } else am.cancel(departure)
            if (prep != null && access.preparation) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prep, preparation)
            } else am.cancel(preparation)
            true
        } catch (_: SecurityException) {
            am.cancel(departure)
            am.cancel(preparation)
            false
        }
    }
}
