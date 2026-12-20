package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.model.SupportedLanguage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

class TtsEngine(context: Context) {

    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private val readyDeferred = CompletableDeferred<Boolean>()
    private val pendingUtterances = ConcurrentHashMap<String, () -> Unit>()

    init {
        try {
            tts = TextToSpeech(appContext) { status ->
                val ok = status == TextToSpeech.SUCCESS
                if (ok) {
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            utteranceId?.let { pendingUtterances.remove(it)?.invoke() }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            utteranceId?.let { pendingUtterances.remove(it)?.invoke() }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            Log.w(TAG, "TTS error=$errorCode for $utteranceId")
                            utteranceId?.let { pendingUtterances.remove(it)?.invoke() }
                        }
                    })
                } else {
                    Log.e(TAG, "TextToSpeech init failed with status=$status")
                }
                if (!readyDeferred.isCompleted) {
                    readyDeferred.complete(ok)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to construct TextToSpeech", e)
            if (!readyDeferred.isCompleted) {
                readyDeferred.complete(false)
            }
        }
    }

    suspend fun awaitReady(): Boolean {
        return withTimeoutOrNull(5000L) { readyDeferred.await() } ?: false
    }

    suspend fun checkLanguageStatus(language: SupportedLanguage): Int {
        if (!awaitReady()) return TextToSpeech.LANG_NOT_SUPPORTED
        return tts?.isLanguageAvailable(language.locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
    }

    suspend fun speakAndWait(text: String, language: SupportedLanguage): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (!awaitReady()) return false

        val engine = tts ?: return false
        val langResult = engine.setLanguage(language.locale)
        if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            Log.w(TAG, "TTS language missing/unsupported: ${language.bcp47} (code=$langResult)")
            return false
        }

        engine.setSpeechRate(1.0f)
        val utteranceId = UUID.randomUUID().toString()

        val completed = withTimeoutOrNull(25_000L) {
            suspendCancellableCoroutine<Boolean> { continuation ->
                pendingUtterances[utteranceId] = {
                    if (continuation.isActive) {
                        continuation.resume(true)
                    }
                }
                continuation.invokeOnCancellation {
                    pendingUtterances.remove(utteranceId)
                    try {
                        engine.stop()
                    } catch (_: Exception) {
                    }
                }
                val params = Bundle().apply {
                    putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, utteranceId)
                }
                val queued = engine.speak(trimmed, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
                if (queued != TextToSpeech.SUCCESS) {
                    pendingUtterances.remove(utteranceId)
                    if (continuation.isActive) {
                        continuation.resume(false)
                    }
                }
            }
        }

        pendingUtterances.remove(utteranceId)
        return completed ?: false
    }

    fun stop() {
        val callbacks = pendingUtterances.values.toList()
        pendingUtterances.clear()
        callbacks.forEach { it.invoke() }
        try {
            tts?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping TTS", e)
        }
    }

    fun shutdown() {
        stop()
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Error shutting down TTS", e)
        }
        tts = null
    }

    private companion object {
        const val TAG = "TtsEngine"
    }
}
