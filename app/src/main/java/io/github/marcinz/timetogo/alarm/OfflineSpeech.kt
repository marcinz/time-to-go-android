// SPDX-FileCopyrightText: 2026 Marcin Zalewski
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.marcinz.timetogo.alarm

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class SpeechResult { SPOKEN, NO_VOICE, FAILED }

private const val SETUP_TIMEOUT_MS = 6_000L
private const val PLAYBACK_TIMEOUT_MS = 20_000L
private const val UTTERANCE = "announcement"

private val Voice.offline: Boolean
    get() = !isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in features

internal fun offlineVoice(preferred: Voice?, available: Set<Voice>): Voice? {
    val locale = preferred?.locale ?: Locale.getDefault()
    val installed = available.filter { it.offline }
    return preferred?.takeIf { it.offline && it in installed }
        ?: installed.firstOrNull { it.locale == locale }
        ?: installed.firstOrNull { it.locale.language == locale.language }
        ?: installed.firstOrNull { it.locale.language == Locale.ENGLISH.language }
}

// Never ask the engine to install a voice or use its unspecified fallback.
private fun TextToSpeech.configure(): Boolean {
    val candidate = offlineVoice(voice, voices.orEmpty()) ?: return false
    return setVoice(candidate) == TextToSpeech.SUCCESS &&
        voice?.let { it.offline && it.name == candidate.name } == true
}

private class SpeechProgress(private val playing: (Boolean) -> Unit) : UtteranceProgressListener() {
    private val main = Handler(Looper.getMainLooper())
    val finished = CompletableDeferred<SpeechResult>()

    override fun onStart(utteranceId: String?) {
        main.post { if (finished.isActive) playing(true) }
    }

    override fun onDone(utteranceId: String?) {
        finished.complete(SpeechResult.SPOKEN)
    }

    @Deprecated("Kept for speech engines that report the original callback")
    override fun onError(utteranceId: String?) {
        finished.complete(SpeechResult.FAILED)
    }

    override fun onError(utteranceId: String?, errorCode: Int) {
        finished.complete(SpeechResult.FAILED)
    }

    override fun onStop(utteranceId: String?, interrupted: Boolean) {
        finished.complete(SpeechResult.FAILED)
    }
}

// Each utterance owns its engine binding. Late callbacks cannot lower a later alarm's volume.
internal class OfflineSpeech(context: Context) {
    private val app = context.applicationContext
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()

    suspend fun speak(words: String, playing: (Boolean) -> Unit = {}): SpeechResult =
        withContext(Dispatchers.Main.immediate) {
            try {
                val service = Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE)
                val available = withContext(Dispatchers.IO) {
                    app.packageManager.queryIntentServices(service, 0).isNotEmpty()
                }
                if (available) speakOnce(words, playing) else SpeechResult.NO_VOICE
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A broken or missing speech engine must never interrupt the ringtone. Never log the words.
                SpeechResult.FAILED
            } finally {
                playing(false)
            }
        }

    private suspend fun speakOnce(words: String, playing: (Boolean) -> Unit): SpeechResult {
        val initialized = CompletableDeferred<Int>()
        val progress = SpeechProgress(playing)
        val engine = TextToSpeech(app) { initialized.complete(it) }
        try {
            val ready = withTimeoutOrNull(SETUP_TIMEOUT_MS) {
                initialized.await() == TextToSpeech.SUCCESS && withContext(Dispatchers.IO) { engine.configure() }
            }
            return when {
                ready != true -> SpeechResult.NO_VOICE
                engine.setAudioAttributes(attributes) != TextToSpeech.SUCCESS -> SpeechResult.FAILED
                engine.setOnUtteranceProgressListener(progress) != TextToSpeech.SUCCESS -> SpeechResult.FAILED
                engine.speak(words, TextToSpeech.QUEUE_FLUSH, null, UTTERANCE) != TextToSpeech.SUCCESS ->
                    SpeechResult.FAILED
                else -> withTimeoutOrNull(PLAYBACK_TIMEOUT_MS) { progress.finished.await() } ?: SpeechResult.FAILED
            }
        } finally {
            progress.finished.cancel()
            runCatching { engine.stop() }
            runCatching { engine.shutdown() }
        }
    }
}
