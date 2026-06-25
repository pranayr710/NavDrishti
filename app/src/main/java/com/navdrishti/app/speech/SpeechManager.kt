package com.navdrishti.app.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.navdrishti.app.core.AppLanguage
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume

/**
 * Offline Text-To-Speech. Speaks the assistant's single guidance sentence in
 * the chosen language. Falls back to English if the requested voice data is
 * not installed on the device.
 *
 * For continuous (hands-free) guidance, use [speakAndWait] so the next camera
 * scan only starts once the current sentence has finished — no talking over
 * itself.
 */
class SpeechManager(context: Context) {

    private var tts: TextToSpeech? = null
    @Volatile private var ready = false

    /** Invoked just before audio starts — used to fire a haptic cue. */
    var onSpeechStart: (() -> Unit)? = null

    private val idCounter = AtomicLong(0)
    // Resumed when the utterance currently being awaited finishes (or errors).
    @Volatile private var awaiting: CancellableContinuation<Unit>? = null
    @Volatile private var awaitingId: String? = null

    /** Initializes the engine. Returns true once usable. */
    suspend fun init(context: Context): Boolean = suspendCancellableCoroutine { cont ->
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (!ready) Log.e(TAG, "TTS init failed: $status")
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    onSpeechStart?.invoke()
                }
                override fun onDone(utteranceId: String?) {
                    finish(utteranceId)
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    finish(utteranceId)
                }
                override fun onError(utteranceId: String?, errorCode: Int) {
                    finish(utteranceId)
                }
            })
            if (cont.isActive) cont.resume(ready)
        }
    }

    private fun finish(utteranceId: String?) {
        if (utteranceId != null && utteranceId == awaitingId) {
            val c = awaiting
            awaiting = null
            awaitingId = null
            if (c != null && c.isActive) c.resume(Unit)
        }
    }

    /**
     * Selects the voice for [language]. Returns false (and keeps the previous
     * voice) if the language's data is missing or unsupported.
     */
    fun setLanguage(language: AppLanguage): Boolean {
        val engine = tts ?: return false
        val result = engine.setLanguage(language.locale)
        val ok = result != TextToSpeech.LANG_MISSING_DATA &&
            result != TextToSpeech.LANG_NOT_SUPPORTED
        if (!ok) {
            Log.w(TAG, "Language ${language.locale} unavailable; falling back to English")
            engine.language = Locale.ENGLISH
        }
        return ok
    }

    /** Fire-and-forget speech (e.g. announcing the selected language). */
    fun speak(text: String) {
        val engine = tts ?: return
        if (!ready || text.isBlank()) return
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, nextId())
    }

    /**
     * Speaks [text] and suspends until it has finished playing. Used by the
     * continuous loop so capture/inference for the next frame waits for the
     * current sentence to be spoken. Returns immediately if TTS is unavailable.
     */
    suspend fun speakAndWait(text: String) {
        val engine = tts ?: return
        if (!ready || text.isBlank()) return
        suspendCancellableCoroutine<Unit> { cont ->
            val id = nextId()
            awaiting = cont
            awaitingId = id
            cont.invokeOnCancellation {
                if (awaitingId == id) { awaiting = null; awaitingId = null }
                engine.stop()
            }
            val rc = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            if (rc != TextToSpeech.SUCCESS && cont.isActive) {
                awaiting = null; awaitingId = null
                cont.resume(Unit)
            }
        }
    }

    fun stop() {
        tts?.stop()
        val c = awaiting
        awaiting = null
        awaitingId = null
        if (c != null && c.isActive) c.resume(Unit)
    }

    fun shutdown() {
        stop()
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }

    private fun nextId() = "navdrishti." + idCounter.incrementAndGet()

    private companion object {
        const val TAG = "SpeechManager"
    }
}
