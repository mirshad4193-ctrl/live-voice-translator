package com.example.ui.conversation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.LanguagePreferencesRepository
import com.example.engine.SpeechCallbacks
import com.example.engine.SpeechEngine
import com.example.engine.TranslationEngine
import com.example.engine.TtsEngine
import com.example.model.LanguageCatalog
import com.example.model.SessionPhase
import com.example.model.SpeakerSlot
import com.example.model.SupportedLanguage
import com.example.model.TranscriptEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class ConversationUiState(
    val personALanguage: SupportedLanguage = LanguageCatalog.defaultPersonA,
    val personBLanguage: SupportedLanguage = LanguageCatalog.defaultPersonB,
    val isSessionActive: Boolean = false,
    val isMicActive: Boolean = false,
    val phase: SessionPhase = SessionPhase.IDLE,
    val activeSpeaker: SpeakerSlot = SpeakerSlot.PERSON_A,
    val statusMessage: String = "Select both languages, then start.",
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val elapsedSeconds: Long = 0L,
    val transcript: List<TranscriptEntry> = emptyList(),
    val downloadedMlKitCodes: Set<String> = emptySet(),
    val speechRecognitionAvailable: Boolean = true,
    val warningBanner: String? = null,
    val errorMessage: String? = null
)

class ConversationViewModel(
    private val preferencesRepository: LanguagePreferencesRepository,
    private val translationEngine: TranslationEngine,
    private val speechEngine: SpeechEngine,
    private val ttsEngine: TtsEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ConversationUiState(speechRecognitionAvailable = speechEngine.isAvailable)
    )
    val uiState: StateFlow<ConversationUiState> = _uiState.asStateFlow()

    private var sessionJob: Job? = null
    private var timerJob: Job? = null
    private var restartListeningJob: Job? = null
    private var consecutiveTimeouts = 0
    private var isProcessingTurn = false

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                _uiState.update { state ->
                    if (state.isSessionActive) state
                    else state.copy(
                        personALanguage = prefs.personA,
                        personBLanguage = prefs.personB
                    )
                }
            }
        }
        refreshDownloadedModels()
    }

    fun refreshDownloadedModels() {
        viewModelScope.launch {
            val codes = translationEngine.getDownloadedLanguageCodes()
            _uiState.update { it.copy(downloadedMlKitCodes = codes) }
        }
    }

    fun selectPersonALanguage(language: SupportedLanguage) {
        viewModelScope.launch {
            preferencesRepository.savePersonALanguage(language)
            _uiState.update { it.copy(personALanguage = language, errorMessage = null) }
        }
    }

    fun selectPersonBLanguage(language: SupportedLanguage) {
        viewModelScope.launch {
            preferencesRepository.savePersonBLanguage(language)
            _uiState.update { it.copy(personBLanguage = language, errorMessage = null) }
        }
    }

    fun swapLanguages() {
        val state = _uiState.value
        if (state.isSessionActive) return
        viewModelScope.launch {
            preferencesRepository.swapConversationLanguages(state.personALanguage, state.personBLanguage)
        }
    }

    fun startSession() {
        if (_uiState.value.isSessionActive) return

        val langA = _uiState.value.personALanguage
        val langB = _uiState.value.personBLanguage
        if (!speechEngine.isAvailable) {
            _uiState.update {
                it.copy(
                    speechRecognitionAvailable = false,
                    errorMessage = "Android SpeechRecognizer is unavailable on this device. Install or enable Google Speech Services."
                )
            }
            return
        }

        consecutiveTimeouts = 0
        isProcessingTurn = false
        _uiState.update {
            it.copy(
                isSessionActive = true,
                isMicActive = false,
                phase = SessionPhase.PREPARING_MODELS,
                activeSpeaker = SpeakerSlot.PERSON_A,
                statusMessage = if (langA.mlKitCode == langB.mlKitCode) {
                    "Preparing voice engine..."
                } else {
                    "Preparing ${langA.englishName} ↔ ${langB.englishName} models..."
                },
                partialTranscript = "",
                rmsLevel = 0f,
                elapsedSeconds = 0L,
                transcript = emptyList(),
                warningBanner = null,
                errorMessage = null
            )
        }

        startTimer()
        sessionJob?.cancel()
        sessionJob = viewModelScope.launch {
            try {
                val modelResult = translationEngine.ensureBidirectionalReady(langA, langB)
                if (modelResult.isFailure) {
                    val reason = modelResult.exceptionOrNull()?.localizedMessage
                        ?: "Could not download ML Kit translation model. Connect to internet for first-time setup."
                    _uiState.update {
                        it.copy(
                            phase = SessionPhase.ERROR,
                            statusMessage = reason,
                            errorMessage = reason,
                            isMicActive = false
                        )
                    }
                    return@launch
                }

                val updatedCodes = translationEngine.getDownloadedLanguageCodes()
                val ttsA = ttsEngine.checkLanguageStatus(langA)
                val ttsB = ttsEngine.checkLanguageStatus(langB)
                val warning = buildList {
                    if (ttsA < 0) add("${langA.englishName} voice data missing in device TTS settings")
                    if (ttsB < 0) add("${langB.englishName} voice data missing in device TTS settings")
                }.takeIf { it.isNotEmpty() }?.joinToString(" · ")

                _uiState.update {
                    it.copy(
                        downloadedMlKitCodes = updatedCodes,
                        warningBanner = warning
                    )
                }

                if (_uiState.value.isSessionActive) {
                    beginListeningForCurrentSpeaker()
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun endSession() {
        sessionJob?.cancel()
        sessionJob = null
        timerJob?.cancel()
        timerJob = null
        restartListeningJob?.cancel()
        restartListeningJob = null
        isProcessingTurn = false
        consecutiveTimeouts = 0

        // Immediately release microphone and stop audio output
        speechEngine.stopAndDestroy()
        ttsEngine.stop()

        _uiState.update {
            it.copy(
                isSessionActive = false,
                isMicActive = false,
                phase = SessionPhase.IDLE,
                partialTranscript = "",
                rmsLevel = 0f,
                statusMessage = "Session ended. Microphone released.",
                errorMessage = null
            )
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive && _uiState.value.isSessionActive) {
                delay(1000L)
                if (_uiState.value.isSessionActive) {
                    _uiState.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1L) }
                }
            }
        }
    }

    private fun beginListeningForCurrentSpeaker() {
        val state = _uiState.value
        if (!state.isSessionActive || isProcessingTurn) return

        val slot = state.activeSpeaker
        val listenLang = if (slot == SpeakerSlot.PERSON_A) state.personALanguage else state.personBLanguage
        val targetLang = if (slot == SpeakerSlot.PERSON_A) state.personBLanguage else state.personALanguage

        _uiState.update {
            it.copy(
                phase = SessionPhase.LISTENING,
                isMicActive = true,
                partialTranscript = "",
                rmsLevel = 0f,
                statusMessage = "Listening · ${listenLang.englishName}"
            )
        }

        speechEngine.startListening(
            language = listenLang,
            callbacks = SpeechCallbacks(
                onReadyForSpeech = {
                    if (_uiState.value.isSessionActive && !isProcessingTurn) {
                        _uiState.update {
                            it.copy(
                                isMicActive = true,
                                phase = SessionPhase.LISTENING,
                                statusMessage = "Listening · ${listenLang.englishName}"
                            )
                        }
                    }
                },
                onRmsChanged = { level ->
                    if (_uiState.value.isSessionActive && _uiState.value.isMicActive) {
                        _uiState.update { it.copy(rmsLevel = level) }
                    }
                },
                onPartialResult = { partial ->
                    if (_uiState.value.isSessionActive && !isProcessingTurn) {
                        _uiState.update { it.copy(partialTranscript = partial) }
                    }
                },
                onFinalResult = { spokenText ->
                    consecutiveTimeouts = 0
                    handleFinalUtterance(slot, listenLang, targetLang, spokenText)
                },
                onError = { _, isRecoverableSilence, msg ->
                    if (!_uiState.value.isSessionActive || isProcessingTurn) return@SpeechCallbacks
                    _uiState.update { it.copy(isMicActive = false, rmsLevel = 0f) }

                    if (isRecoverableSilence) {
                        consecutiveTimeouts++
                        // Automatically rotate speaker turn after 2 silent windows so either person can begin
                        val nextSlot = if (consecutiveTimeouts >= 2) {
                            consecutiveTimeouts = 0
                            if (slot == SpeakerSlot.PERSON_A) SpeakerSlot.PERSON_B else SpeakerSlot.PERSON_A
                        } else {
                            slot
                        }
                        _uiState.update { it.copy(activeSpeaker = nextSlot) }
                        scheduleNextListen(delayMs = 300L)
                    } else {
                        _uiState.update {
                            it.copy(
                                warningBanner = msg,
                                statusMessage = "$msg — retrying..."
                            )
                        }
                        scheduleNextListen(delayMs = 1500L)
                    }
                }
            )
        )
    }

    private fun handleFinalUtterance(
        speaker: SpeakerSlot,
        sourceLang: SupportedLanguage,
        targetLang: SupportedLanguage,
        spokenText: String
    ) {
        if (!_uiState.value.isSessionActive || isProcessingTurn) return
        isProcessingTurn = true

        // Stop mic immediately while translating and playing TTS to avoid echo loop
        speechEngine.stopAndDestroy()
        _uiState.update {
            it.copy(
                isMicActive = false,
                rmsLevel = 0f,
                phase = SessionPhase.TRANSLATING,
                partialTranscript = spokenText,
                statusMessage = "Translating to ${targetLang.englishName}..."
            )
        }

        viewModelScope.launch {
            try {
                val result = translationEngine.translate(spokenText, sourceLang, targetLang)
                val translated = result.getOrElse { err ->
                    _uiState.update {
                        it.copy(
                            warningBanner = err.localizedMessage ?: "Translation failed for this phrase.",
                            statusMessage = "Retrying listener..."
                        )
                    }
                    isProcessingTurn = false
                    scheduleNextListen(delayMs = 600L)
                    return@launch
                }

                if (!_uiState.value.isSessionActive) return@launch

                val entry = TranscriptEntry(
                    id = UUID.randomUUID().toString(),
                    speaker = speaker,
                    sourceLanguage = sourceLang,
                    targetLanguage = targetLang,
                    originalText = spokenText,
                    translatedText = translated
                )

                _uiState.update {
                    it.copy(
                        transcript = it.transcript + entry,
                        phase = SessionPhase.SPEAKING,
                        partialTranscript = translated,
                        statusMessage = "Speaking · ${targetLang.englishName}"
                    )
                }

                val spokeOk = ttsEngine.speakAndWait(translated, targetLang)
                if (!spokeOk && _uiState.value.isSessionActive) {
                    _uiState.update {
                        it.copy(
                            warningBanner = "Could not speak ${targetLang.englishName}. Check device Text-to-Speech voice data."
                        )
                    }
                }

                if (!_uiState.value.isSessionActive) return@launch

                // Acoustic echo tail before automatically switching to the other speaker
                delay(280L)
                val nextSpeaker = if (speaker == SpeakerSlot.PERSON_A) {
                    SpeakerSlot.PERSON_B
                } else {
                    SpeakerSlot.PERSON_A
                }
                _uiState.update { it.copy(activeSpeaker = nextSpeaker) }
                isProcessingTurn = false
                beginListeningForCurrentSpeaker()
            } catch (e: CancellationException) {
                throw e
            } finally {
                isProcessingTurn = false
            }
        }
    }

    private fun scheduleNextListen(delayMs: Long) {
        restartListeningJob?.cancel()
        restartListeningJob = viewModelScope.launch {
            delay(delayMs)
            if (_uiState.value.isSessionActive && !isProcessingTurn) {
                beginListeningForCurrentSpeaker()
            }
        }
    }

    override fun onCleared() {
        endSession()
        ttsEngine.shutdown()
        translationEngine.closeAll()
        super.onCleared()
    }
}
