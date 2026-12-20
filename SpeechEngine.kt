package com.example.engine

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.model.SupportedLanguage

data class SpeechCallbacks(
    val onReadyForSpeech: () -> Unit,
    val onRmsChanged: (Float) -> Unit,
    val onPartialResult: (String) -> Unit,
    val onFinalResult: (String) -> Unit,
    val onError: (errorCode: Int, isRecoverableSilence: Boolean, message: String) -> Unit
)

class SpeechEngine(context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var isListeningActive = false
    private var currentCallbacks: SpeechCallbacks? = null

    val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening(language: SupportedLanguage, callbacks: SpeechCallbacks) {
        mainHandler.post {
            stopAndDestroyInternal()
            currentCallbacks = callbacks

            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                callbacks.onError(
                    -1,
                    false,
                    "Speech recognition service is unavailable on this device."
                )
                return@post
            }

            try {
                val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
                recognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListeningActive = true
                        currentCallbacks?.onReadyForSpeech()
                    }

                    override fun onBeginningOfSpeech() {
                        isListeningActive = true
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        currentCallbacks?.onRmsChanged(normalized)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        currentCallbacks?.onRmsChanged(0f)
                    }

                    override fun onError(error: Int) {
                        isListeningActive = false
                        val recoverable = error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                            error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                        val msg = mapErrorMessage(error)
                        Log.d(TAG, "SpeechRecognizer error=$error ($msg), recoverable=$recoverable")
                        currentCallbacks?.onError(error, recoverable, msg)
                    }

                    override fun onResults(results: Bundle?) {
                        isListeningActive = false
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            currentCallbacks?.onFinalResult(text)
                        } else {
                            currentCallbacks?.onError(
                                SpeechRecognizer.ERROR_NO_MATCH,
                                true,
                                "No speech detected"
                            )
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim().orEmpty()
                        if (text.isNotEmpty()) {
                            currentCallbacks?.onPartialResult(text)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.bcp47)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.bcp47)
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, true)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
                }

                isListeningActive = true
                sr.startListening(intent)
            } catch (e: Exception) {
                isListeningActive = false
                Log.e(TAG, "Failed to start SpeechRecognizer", e)
                callbacks.onError(
                    -2,
                    false,
                    e.localizedMessage ?: "Failed to start speech recognizer"
                )
            }
        }
    }

    fun stopAndDestroy() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stopAndDestroyInternal()
        } else {
            mainHandler.post { stopAndDestroyInternal() }
        }
    }

    private fun stopAndDestroyInternal() {
        currentCallbacks = null
        isListeningActive = false
        val existing = recognizer ?: return
        recognizer = null
        try {
            existing.stopListening()
        } catch (_: Exception) {
        }
        try {
            existing.cancel()
        } catch (_: Exception) {
        }
        try {
            existing.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Error destroying SpeechRecognizer", e)
        }
    }

    private fun mapErrorMessage(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_CLIENT -> "Speech client error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
        SpeechRecognizer.ERROR_NETWORK -> "Network error during speech recognition"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "Listening for speech..."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Recognizer busy, retrying..."
        SpeechRecognizer.ERROR_SERVER -> "Speech service temporarily unavailable"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard"
        else -> "Speech recognition error ($error)"
    }

    private companion object {
        const val TAG = "SpeechEngine"
    }
}
