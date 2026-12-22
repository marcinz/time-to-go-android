// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.alarm

import android.app.AlarmManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.CalendarContract
import io.github.marcinz.timetogo.core.MINUTE

private const val DELIVERY_TIMEOUT_MS = 12_000L

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val pending = goAsync()
        val lock = context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TimeToGo:delivery")
        lock.acquire(DELIVERY_TIMEOUT_MS)
        Controller.dispatch(context, action, intent.data?.lastPathSegment) {
            if (lock.isHeld) lock.release()
            pending.finish()
        }
    }
}

class RestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_LOCKED_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED)) return
        val pending = goAsync()
        Controller.refresh(context, restore = intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED, finished = { pending.finish() })
    }
}

class RefreshJob : JobService() {
    private val running = mutableSetOf<JobParameters>()
    override fun onStartJob(params: JobParameters): Boolean {
        running += params
        // Content trigger jobs are one-shot. Give the replacement a different ID and
        // register it before querying, so an edit during the read is also observed.
        if (params.jobId != PERIODIC) register(this, params.jobId)
        Controller.refresh(this, finished = {
            mainExecutor.execute {
                if (running.remove(params)) jobFinished(params, false)
            }
        })
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params)
        return params.jobId == PERIODIC
    }
    companion object {
        private const val CHANGE_DELAY_MS = 750L
        private const val MAX_CHANGE_DELAY_MS = 3_000L
        private const val REFRESH_INTERVAL = 30 * MINUTE
        private const val CHANGES_A = 32
        private const val CHANGES_B = 33
        private const val PERIODIC = 34
        fun register(c: Context, replacing: Int = 0) {
            if (!c.unlocked()) return
            val scheduler = c.getSystemService(JobScheduler::class.java)
            val component = ComponentName(c, RefreshJob::class.java)
            val active = scheduler.allPendingJobs.map { it.id }.toSet() - replacing
            if (CHANGES_A !in active && CHANGES_B !in active) {
                val id = if (replacing == CHANGES_A) CHANGES_B else CHANGES_A
                val watch = JobInfo.TriggerContentUri(CalendarContract.CONTENT_URI,
                    JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS)
                scheduler.schedule(JobInfo.Builder(id, component).addTriggerContentUri(watch)
                    .setTriggerContentUpdateDelay(CHANGE_DELAY_MS)
                    .setTriggerContentMaxDelay(MAX_CHANGE_DELAY_MS).build())
            }
            if (PERIODIC !in active) scheduler.schedule(JobInfo.Builder(PERIODIC, component)
                .setPeriodic(REFRESH_INTERVAL).setPersisted(true).build())
        }
        fun cancel(c: Context) {
            val scheduler = c.getSystemService(JobScheduler::class.java)
            listOf(CHANGES_A, CHANGES_B, PERIODIC).forEach(scheduler::cancel)
        }
    }
}
