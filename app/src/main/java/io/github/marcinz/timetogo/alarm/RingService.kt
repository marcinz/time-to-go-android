// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.alarm

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*
import io.github.marcinz.timetogo.core.RING_LIMIT
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

class RingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val published = mutableSetOf<String>()
    private var ringtone: Ringtone? = null
    private var vibrating = false
    private var focusHeld = false
    private var collecting = false
    private var wakeLock: PowerManager.WakeLock? = null
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val focus by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes).setOnAudioFocusChangeListener { }.build()
    }
    @Suppress("DEPRECATION")
    private val vibrator by lazy {
        if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
        else getSystemService(Vibrator::class.java)
    }

    override fun onCreate() {
        super.onCreate()
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        clearRequest()
        val state = Controller.state.value
        val first = state.active.firstOrNull()
        if (first == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(Alerts.FOREGROUND_ID, Alerts.service(this, first, state),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (!collecting) {
            collecting = true
            scope.launch {
                Controller.state.collectLatest { s ->
                    val active = s.active
                    if (active.isEmpty()) {
                        stopPlayback()
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collectLatest
                    }
                    startForeground(Alerts.FOREGROUND_ID, Alerts.service(this@RingService, active.first(), s),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                    for (t in active) if (published.add(t.token)) {
                        Alerts.ring(this@RingService, t, s)
                        scope.launch {
                            delay((t.ringingSince + RING_LIMIT - System.currentTimeMillis()).coerceAtLeast(1L))
                            Controller.dispatch(this@RingService, SystemAlarms.EXPIRY, t.token)
                        }
                    }
                    play(s.boot.vibrate)
                }
            }
        }
        return START_NOT_STICKY
    }

    @Suppress("DEPRECATION")
    private fun play(vibrate: Boolean) {
        if (wakeLock?.isHeld != true) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TimeToGo:alarm").apply { acquire(RING_LIMIT + 5000) }
        }
        if (ringtone == null) {
            if (!focusHeld) focusHeld = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            val alarm = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ringtone = runCatching {
                RingtoneManager.getRingtone(this, alarm)?.apply {
                    audioAttributes = attributes
                    isLooping = true
                    play()
                }
            }.getOrNull()
        }
        if (vibrate && !vibrating) {
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 480, 220, 480, 1100), 0), attributes)
            vibrating = true
        } else if (!vibrate && vibrating) {
            vibrator.cancel()
            vibrating = false
        }
    }

    private fun stopPlayback() {
        ringtone?.stop()
        ringtone = null
        if (vibrating) vibrator.cancel()
        vibrating = false
        if (wakeLock?.isHeld == true) wakeLock?.release()
        wakeLock = null
        if (focusHeld) audio.abandonAudioFocusRequest(focus)
        focusHeld = false
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        stopPlayback()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?) = null

    companion object {
        @Volatile private var requestedAt: Long? = null
        fun markStarting() { requestedAt = SystemClock.elapsedRealtime() }
        fun clearRequest() { requestedAt = null }
        fun isStarting() = requestedAt?.let { SystemClock.elapsedRealtime() - it in 0..5000L } == true

        @Volatile var running: Boolean = false
            private set
    }
}
