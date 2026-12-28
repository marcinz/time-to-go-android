// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo

import io.github.marcinz.timetogo.alarm.RingAnnouncements
import io.github.marcinz.timetogo.alarm.SpeechResult
import io.github.marcinz.timetogo.alarm.SpokenAlarm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RingAnnouncementsTest {
    private val first = SpokenAlarm("first", "Bring the guitar", repeat = false)
    private val second = SpokenAlarm("second", "Time to leave", repeat = true)
    private val calls = mutableListOf<String>()
    private val waits = Channel<Long>(Channel.UNLIMITED)
    private val resume = Channel<Unit>(Channel.UNLIMITED)
    private var time = 0L

    private fun CoroutineScope.player(play: suspend () -> SpeechResult) =
        RingAnnouncements(this, { words ->
            calls += words
            play()
        }, now = { time }, pause = { ms ->
            waits.send(ms)
            resume.receive()
            time += ms
        })

    private fun checkPlayback(test: suspend CoroutineScope.() -> Unit) = runBlocking {
        withTimeout(2_000L, test)
    }

    @Test fun ringFirstThenSpeakOnceEvenAfterRepeatedRefresh() = checkPlayback {
        val player = player { SpeechResult.SPOKEN }
        player.update(listOf(first))
        assertEquals(1_800L, waits.receive())
        assertTrue(calls.isEmpty())
        resume.send(Unit)
        yield()
        player.update(listOf(first))
        yield()
        assertTrue(waits.tryReceive().isFailure)
        assertEquals(listOf(first.words), calls)
    }

    @Test fun repeatsAreThirtySecondsApartUntilStopped() = checkPlayback {
        val player = player { time += 4_000L; SpeechResult.SPOKEN }
        player.update(listOf(second))
        assertEquals(1_800L, waits.receive())
        resume.send(Unit)
        assertEquals(26_000L, waits.receive())
        resume.send(Unit)
        assertEquals(26_000L, waits.receive())
        player.update(emptyList())
        resume.send(Unit)
        yield()
        assertEquals(listOf(second.words, second.words), calls)
    }

    @Test fun stopDuringInitialRingSuppressesSpeechAndSnoozeGetsANewTurn() = checkPlayback {
        val player = player { SpeechResult.SPOKEN }
        player.update(listOf(first))
        waits.receive()
        player.update(emptyList())
        player.update(listOf(first.copy(token = "snoozed")))
        waits.receive()
        resume.send(Unit)
        yield()
        assertEquals(listOf(first.words), calls)
    }

    @Test fun simultaneousAlarmsDoNotTalkOverEachOtherAndCancelIndependently() = checkPlayback {
        var stopped = 0
        val player = player {
            try {
                awaitCancellation()
            } finally {
                stopped++
            }
        }
        player.update(listOf(first, second))
        repeat(2) { waits.receive() }
        repeat(2) { resume.send(Unit) }
        yield()
        assertEquals(listOf(first.words), calls)
        player.update(listOf(second))
        yield()
        yield()
        assertEquals(1, stopped)
        assertEquals(listOf(first.words, second.words), calls)
        player.update(emptyList())
        yield()
        assertEquals(2, stopped)
    }

    @Test fun missingVoicesAndFailuresDoNotRetryOverTheRingtone() = checkPlayback {
        for (result in listOf(SpeechResult.NO_VOICE, SpeechResult.FAILED)) {
            val player = player { result }
            player.update(listOf(second))
            waits.receive()
            resume.send(Unit)
            yield()
            player.update(listOf(second))
            yield()
            assertTrue(waits.tryReceive().isFailure)
        }
        assertEquals(listOf(second.words, second.words), calls)
    }
}
