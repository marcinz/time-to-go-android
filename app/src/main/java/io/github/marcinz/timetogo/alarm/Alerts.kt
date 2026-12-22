// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.alarm

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import io.github.marcinz.timetogo.R
import io.github.marcinz.timetogo.RingActivity
import io.github.marcinz.timetogo.core.Ticket
import java.util.Date

object Alerts {
    const val PREPARATION = "prepare"
    const val DEPARTURES = "departure"
    const val SERVICE = "playback"
    const val FOREGROUND_ID = 100
    private const val PREP_ID = 101
    private const val RING_ID = 102
    private const val PULSE_MS = 250L
    private const val PAUSE_MS = 120L

    fun channels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(SERVICE) != null && nm.getNotificationChannel(DEPARTURES) != null &&
            nm.getNotificationChannel(PREPARATION) != null) return
        nm.createNotificationChannels(listOf(
            NotificationChannel(DEPARTURES, "Time to leave", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alarm controls on this phone and connected watches. Sound uses alarm volume."
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, PULSE_MS, PAUSE_MS, PULSE_MS)
                setShowBadge(false)
            },
            NotificationChannel(PREPARATION, "Get ready", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Optional notification before departure"
                setShowBadge(false)
            },
            NotificationChannel(SERVICE, "Alarm playback", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Keeps the alarm running on this phone"
                setSound(null, null)
                setShowBadge(false)
            }
        ))
    }

    private fun screen(c: Context, t: Ticket): PendingIntent {
        val intent = Intent(c, RingActivity::class.java).apply {
            data = Uri.Builder().scheme("timetogo").authority("ring").appendPath(t.token).build()
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return PendingIntent.getActivity(c, 0, intent, flags)
    }

    private fun base(c: Context, channel: String, title: String, line: String) =
        NotificationCompat.Builder(c, channel)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(title).setContentText(line)
            .setColor(c.getColor(R.color.notification_accent))
            .setOnlyAlertOnce(true).setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)

    private fun NotificationCompat.Builder.actions(c: Context, t: Ticket, s: ScreenState): NotificationCompat.Builder {
        if (t.maySnooze(System.currentTimeMillis(), s.boot.snooze)) {
            addAction(R.drawable.ic_alarm, "Snooze " + s.boot.snooze + " min",
                SystemAlarms.action(c, SystemAlarms.SNOOZE, t.token))
        }
        addAction(R.drawable.ic_stop, "Stop", SystemAlarms.action(c, SystemAlarms.STOP, t.token))
        return this
    }

    fun service(c: Context, t: Ticket, s: ScreenState): Notification =
        base(c, SERVICE, "Alarm sounding", "Tap for controls")
            .setOngoing(true).setLocalOnly(true).setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(screen(c, t)).actions(c, t, s).build()

    @SuppressLint("MissingPermission") // Recheck the app and alarm channel before posting.
    fun ring(c: Context, t: Ticket, s: ScreenState) {
        if (!Access.read(c).notifications) return
        val open = screen(c, t)
        val public = base(c, DEPARTURES, "Time to leave", "Departure alarm")
            .setContentIntent(open).actions(c, t, s).build()
        val notice = base(c, DEPARTURES, if (t.test) "Test alarm" else "Leave now",
            if (t.test) "Time to Go" else s.title(t))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(open).setPublicVersion(public)
            .actions(c, t, s)
        if (s.access.fullScreen) notice.setFullScreenIntent(open, true)
        // Deliberately dismissible and bridgeable. A swipe removes only the notification.
        c.getSystemService(NotificationManager::class.java).notify(t.token, RING_ID, notice.build())
    }

    @SuppressLint("MissingPermission")
    fun prepare(c: Context, t: Ticket, s: ScreenState) {
        if (!Access.read(c).notifications) return
        val time = DateFormat.getTimeFormat(c).format(Date(t.due))
        val line = "Leave at $time"
        val notice = base(c, PREPARATION, "Get ready", s.title(t) + " · " + line)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(SystemAlarms.home(c)).setAutoCancel(true)
            .setTimeoutAfter((t.due - System.currentTimeMillis()).coerceAtLeast(1L))
            .setPublicVersion(base(c, PREPARATION, "Get ready", line).build()).build()
        c.getSystemService(NotificationManager::class.java).notify(t.token, PREP_ID, notice)
    }

    fun clear(c: Context, t: Ticket) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.cancel(t.token, PREP_ID)
        nm.cancel(t.token, RING_ID)
    }
}
