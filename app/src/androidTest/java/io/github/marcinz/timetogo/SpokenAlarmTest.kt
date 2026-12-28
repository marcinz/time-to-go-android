// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo

import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.marcinz.timetogo.alarm.Controller
import io.github.marcinz.timetogo.alarm.OfflineSpeech
import io.github.marcinz.timetogo.alarm.SpeechResult
import io.github.marcinz.timetogo.alarm.offlineVoice
import io.github.marcinz.timetogo.core.Announcement
import io.github.marcinz.timetogo.core.Field
import io.github.marcinz.timetogo.core.Preferences
import io.github.marcinz.timetogo.core.Rule
import io.github.marcinz.timetogo.core.SpeechMode
import io.github.marcinz.timetogo.core.SpeechSettings
import io.github.marcinz.timetogo.data.LocalStore
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SpokenAlarmTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext
    private val expected = InstrumentationRegistry.getArguments().getString("expectSpeech")
    private val message = "The lesson starts at half past five. Bring the guitar and the music stand."

    @Before fun requireEmulator() {
        Assume.assumeTrue(Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
        assertTrue(c.packageName.endsWith(".debug"))
    }

    private fun refresh() {
        val done = CountDownLatch(1)
        Controller.refresh(c, finished = { done.countDown() })
        assertTrue(done.await(10, TimeUnit.SECONDS))
    }

    private fun set(prefs: Preferences) {
        Controller.edit(c) { prefs }
        refresh()
        assertEquals(prefs, LocalStore(c).readPreferences())
    }

    @Test fun speechPreferencesRoundTripWithoutChangingTheBootRecord() {
        refresh()
        val before = Controller.state.value.prefs
        val custom = Announcement(SpeechMode.CUSTOM, message)
        val rule = Rule("fixture", "Music stand", Field.TITLE, emptySet(), 15, enabled = false, announcement = custom)
        try {
            val prefs = before.copy(speech = SpeechSettings(true, custom, true), rules = before.rules + rule)
            set(prefs.setChoice("sample-date", 30, custom)
                .setChoice("sample-series", 5, Announcement(SpeechMode.SILENT)))
            val boot = File(c.createDeviceProtectedStorageContext().noBackupFilesDir, "alarms.json").readText()
            for (value in listOf(message, "speech", "announcement", "CUSTOM", "SILENT")) {
                assertFalse(boot.contains(value))
            }
        } finally {
            set(before)
        }
    }

    @Test fun rejectNetworkAndMissingVoicesEvenIfPreferred() {
        fun voice(id: String, network: Boolean = false, features: Set<String> = emptySet()) =
            Voice(id, Locale.US, Voice.QUALITY_NORMAL, Voice.LATENCY_NORMAL, network, features)
        val network = voice("online", network = true)
        val missing = voice("needs-download", features = setOf(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))
        val local = voice("installed")
        val other = voice("other")
        val unavailable = setOf(network, missing)
        assertNull(offlineVoice(network, unavailable))
        assertNull(offlineVoice(missing, unavailable))
        assertNull(offlineVoice(local, unavailable))
        assertEquals(local, offlineVoice(network, unavailable + local))
        assertEquals(local, offlineVoice(local, setOf(other, local)))
    }

    @Test fun speakAnOfflineSampleOrReportMissingData() = runBlocking {
        val playing = mutableListOf<Boolean>()
        val result = OfflineSpeech(c).speak(message) { playing += it }
        if (expected != null) assertEquals(expected, result.name)
        assertTrue(result == SpeechResult.SPOKEN || result == SpeechResult.NO_VOICE)
        assertEquals(if (result == SpeechResult.SPOKEN) listOf(true, false) else listOf(false), playing)
    }

    @Test fun cancellationRestoresTheRingtoneDuringPlayback() = runBlocking {
        val starting = CompletableDeferred<Boolean>()
        val playing = mutableListOf<Boolean>()
        val job = launch {
            OfflineSpeech(c).speak(message) {
                playing += it
                starting.complete(it)
            }
        }
        val started = withTimeout(10_000) { starting.await() }
        withTimeout(3_000) { job.cancelAndJoin() }
        if (expected != null) assertEquals(expected == SpeechResult.SPOKEN.name, started)
        assertEquals(if (started) listOf(true, false) else listOf(false), playing)
    }
}
