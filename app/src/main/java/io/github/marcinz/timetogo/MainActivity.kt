// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo

import android.app.KeyguardManager
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.marcinz.timetogo.alarm.Access
import io.github.marcinz.timetogo.alarm.Alerts
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.ui.GoTheme
import io.github.marcinz.timetogo.ui.Home
import io.github.marcinz.timetogo.ui.RingScreen

private const val RESCAN_DEBOUNCE_MS = 450L

class MainActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val update = Runnable { Controller.refresh(this) }
    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            handler.removeCallbacks(update)
            handler.postDelayed(update, RESCAN_DEBOUNCE_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Alerts.channels(this)
        setContent {
            GoTheme {
                val state by Controller.state.collectAsStateWithLifecycle()
                Home(state)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (Access.read(this).calendar)
            runCatching { contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer) }
        Controller.refresh(this)
    }

    override fun onPause() {
        handler.removeCallbacks(update)
        contentResolver.unregisterContentObserver(observer)
        super.onPause()
    }
}

class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_SECURE)
        if (!Controller.state.value.loaded) Controller.refresh(this)
        setContent {
            val state by Controller.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.loaded, state.active) {
                if (state.loaded && state.active.isEmpty()) finishAndRemoveTask()
            }
            GoTheme(dark = true) {
                RingScreen(state, getSystemService(KeyguardManager::class.java).isDeviceLocked)
            }
        }
    }
}
