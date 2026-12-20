package com.example.ui.call

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CallSignalingRepository
import com.example.data.LanguagePreferencesRepository
import com.example.engine.SpeechCallbacks
import com.example.engine.SpeechEngine
import com.example.engine.TranslationEngine
import com.example.engine.TtsEngine
import com.example.model.CallRoom
import com.example.model.CallRoomStatus
import com.example.model.CallTurn
import com.example.model.LanguageCatalog
import com.example.model.SessionPhase
import com.example.model.SupportedLanguage
import com.example.webrtc.WebRtcCallEngine
import com.example.webrtc.WebRtcLinkState
import com.example.webrtc.WebRtcTurnMessage
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface RecentRoomsState {
    data object Loading : RecentRoomsState
    data class Success(val rooms: List<CallRoom>) : RecentRoomsState
    data class Error(val message: String) : RecentRoomsState
}

data class InternetCallUiState(
    val myLanguage: SupportedLanguage = LanguageCatalog.defaultPersonA,
    val peerLanguage: SupportedLanguage? = null,
    val joinCodeInput: String = "",
    val isBusy: Boolean = false,
    val activeRoom: CallRoom? = null,
    val isHost: Boolean = false,
    val isCallActive: Boolean = false,
    val isMicActive: Boolean = false,
    val linkState: WebRtcLinkState = WebRtcLinkState.IDLE,
    val phase: SessionPhase = SessionPhase.IDLE,
    val statusMessage: String = "Create a call code or join a friend's room.",
    val partialTranscript: String = "",
    val rmsLevel: Float = 0f,
    val elapsedSeconds: Long = 0L,
    val turns: List<CallTurn> = emptyList(),
    val warningBanner: String? = null,
    val errorMessage: String? = null
)

class InternetCallViewModel(
    private val context: Context,
    private val currentUserId: String,
    private val signalingRepo: CallSignalingRepository,
    private val preferencesRepository: LanguagePreferencesRepository,
    private val translationEngine: TranslationEngine,
    private val speechEngine: SpeechEngine,
    private val ttsEngine: TtsEngine
) : ViewModel() {

    private val _uiState = MutableStateFlow(InternetCallUiState())
    val uiState: StateFlow<InternetCallUiState> = _uiState.asStateFlow()

    val recentRooms: StateFlow<RecentRoomsState> = signalingRepo.observeMyRecentRooms(currentUserId)
        .map<List<CallRoom>, RecentRoomsState> { rooms -> RecentRoomsState.Success(rooms) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing recent rooms", rootError)
            emit(RecentRoomsState.Error(rootError.localizedMessage ?: "Unable to load recent calls"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = RecentRoomsState.Loading
        )

    private var roomJob: Job? = null
    private var candidatesJob: Job? = null
    private var turnsJob: Job? = null
    private var timerJob: Job? = null
    private var restartListenJob: Job? = null
    private var pipelineStartJob: Job? = null
    private var webRtcEngine: WebRtcCallEngine? = null

    private var hasStartedPeerConnection = false
    private var hasAppliedRemoteSdp = false
    private var hasStartedTranslationLoop = false
    private var isHandlingAudioTurn = false

    private val seenCandidateIds = mutableSetOf<String>()
    private val spokenTurnIds = mutableSetOf<String>()
    private val localSentFingerprints = mutableSetOf<String>()
    private val pendingPeerTurns = ArrayDeque<CallTurn>()
    private var isSpeakingPeerTurn = false

    init {
        viewModelScope.launch {
            preferencesRepository.preferences.collect { prefs ->
                _uiState.update { state ->
                    if (state.isCallActive) state else state.copy(myLanguage = prefs.callLanguage)
                }
            }
        }
    }

    fun selectMyLanguage(language: SupportedLanguage) {
        viewModelScope.launch {
            preferencesRepository.saveCallLanguage(language)
            _uiState.update { it.copy(myLanguage = language, errorMessage = null) }
        }
    }

    fun onJoinCodeChanged(raw: String) {
        val cleaned = raw.uppercase().filter { it.isLetterOrDigit() }.take(8)
        _uiState.update { it.copy(joinCodeInput = cleaned, errorMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun createCall() {
        if (_uiState.value.isBusy || _uiState.value.isCallActive) return
        val myLang = _uiState.value.myLanguage
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }

        viewModelScope.launch {
            val result = signalingRepo.createRoom(myLang.bcp47)
            result.onSuccess { room ->
                enterCallSession(room = room, isHost = true)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = err.localizedMessage ?: "Failed to create call room."
                    )
                }
            }
        }
    }

    fun joinCall(codeOverride: String? = null) {
        if (_uiState.value.isBusy || _uiState.value.isCallActive) return
        val code = (codeOverride ?: _uiState.value.joinCodeInput).trim().uppercase()
        if (code.length < 4) {
            _uiState.update { it.copy(errorMessage = "Enter a valid 6-character call code.") }
            return
        }
        val myLang = _uiState.value.myLanguage
        _uiState.update { it.copy(isBusy = true, errorMessage = null) }

        viewModelScope.launch {
            val result = signalingRepo.joinRoom(code, myLang.bcp47)
            result.onSuccess { room ->
                enterCallSession(room = room, isHost = room.hostUid == currentUserId)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = err.localizedMessage ?: "Could not join room $code."
                    )
                }
            }
        }
    }

    private fun enterCallSession(room: CallRoom, isHost: Boolean) {
        resetInternalFlags()
        val peerLang = if (isHost) {
            room.guestLanguage?.let { LanguageCatalog.findByBcp47(it) }
        } else {
            LanguageCatalog.findByBcp47(room.hostLanguage)
        }

        _uiState.update {
            it.copy(
                isBusy = false,
                activeRoom = room,
                isHost = isHost,
                isCallActive = true,
                isMicActive = false,
                peerLanguage = peerLang,
                linkState = WebRtcLinkState.IDLE,
                phase = SessionPhase.PREPARING_MODELS,
                statusMessage = if (isHost && room.guestUid == null) {
                    "Waiting for peer to join with code ${room.id}..."
                } else {
                    "Establishing WebRTC signaling..."
                },
                partialTranscript = "",
                rmsLevel = 0f,
                elapsedSeconds = 0L,
                turns = emptyList(),
                warningBanner = null,
                errorMessage = null
            )
        }

        startTimer()
        observeActiveRoom(room.id)
        observeRoomCandidates(room.id)
        observeRoomTurns(room.id)
    }

    fun endCall() {
        val roomId = _uiState.value.activeRoom?.id
        val wasCallActive = _uiState.value.isCallActive

        // Release mic & audio immediately
        speechEngine.stopAndDestroy()
        ttsEngine.stop()
        webRtcEngine?.close()
        webRtcEngine = null

        roomJob?.cancel()
        candidatesJob?.cancel()
        turnsJob?.cancel()
        timerJob?.cancel()
        restartListenJob?.cancel()
        pipelineStartJob?.cancel()
        resetInternalFlags()

        _uiState.update {
            it.copy(
                activeRoom = null,
                isCallActive = false,
                isMicActive = false,
                isBusy = false,
                peerLanguage = null,
                linkState = WebRtcLinkState.IDLE,
                phase = SessionPhase.IDLE,
                partialTranscript = "",
                rmsLevel = 0f,
                statusMessage = if (wasCallActive) "Call ended. Microphone released." else it.statusMessage
            )
        }

        if (roomId != null && wasCallActive) {
            viewModelScope.launch {
                withContext(NonCancellable) {
                    signalingRepo.endRoom(roomId)
                }
            }
        }
    }

    private fun observeActiveRoom(roomId: String) {
        roomJob?.cancel()
        roomJob = viewModelScope.launch {
            signalingRepo.observeRoom(roomId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Room listener failed", fsErr ?: error)
                    _uiState.update {
                        it.copy(warningBanner = (fsErr ?: error).localizedMessage ?: "Signaling error")
                    }
                }
                .collect { room ->
                    if (room == null) return@collect
                    _uiState.update { state ->
                        val isHost = state.isHost
                        val peerLang = if (isHost) {
                            room.guestLanguage?.let { LanguageCatalog.findByBcp47(it) }
                        } else {
                            LanguageCatalog.findByBcp47(room.hostLanguage)
                        }
                        state.copy(activeRoom = room, peerLanguage = peerLang)
                    }

                    if (room.parsedStatus == CallRoomStatus.ENDED && _uiState.value.isCallActive) {
                        _uiState.update { it.copy(statusMessage = "Peer ended the call.") }
                        endCall()
                        return@collect
                    }

                    val isHost = _uiState.value.isHost
                    // Start WebRTC once BOTH participants are in room.participantUids
                    if (room.participantUids.size == 2 && !hasStartedPeerConnection) {
                        hasStartedPeerConnection = true
                        startWebRtcHandshake(room, isHost)
                    }

                    // Host receives Answer SDP
                    if (isHost && hasStartedPeerConnection && !hasAppliedRemoteSdp && !room.answerSdp.isNullOrBlank()) {
                        hasAppliedRemoteSdp = true
                        webRtcEngine?.applyRemoteAnswerSdp(room.answerSdp)
                    }

                    // Guest receives Offer SDP
                    if (!isHost && hasStartedPeerConnection && !hasAppliedRemoteSdp && !room.offerSdp.isNullOrBlank()) {
                        hasAppliedRemoteSdp = true
                        val answerSdp = webRtcEngine?.acceptOfferAndCreateAnswerSdp(room.offerSdp)
                        if (answerSdp != null) {
                            signalingRepo.saveAnswer(room.id, answerSdp)
                        }
                    }

                    // Start automatic hands-free translation pipeline once peer language is known
                    val peerLang = _uiState.value.peerLanguage
                    if (room.participantUids.size == 2 && peerLang != null && !hasStartedTranslationLoop) {
                        hasStartedTranslationLoop = true
                        startTranslationPipeline(_uiState.value.myLanguage, peerLang)
                    }
                }
        }
    }

    private fun startWebRtcHandshake(room: CallRoom, isHost: Boolean) {
        val role = if (isHost) "offer" else "answer"
        val engine = WebRtcCallEngine(
            context = context,
            onLocalIceCandidate = { sdpMid, sdpMLineIndex, candidate ->
                val activeRoom = _uiState.value.activeRoom ?: return@WebRtcCallEngine
                if (activeRoom.participantUids.size < 2) return@WebRtcCallEngine
                viewModelScope.launch {
                    signalingRepo.addIceCandidate(
                        roomId = activeRoom.id,
                        role = role,
                        participantUids = activeRoom.participantUids,
                        sdpMid = sdpMid,
                        sdpMLineIndex = sdpMLineIndex,
                        candidate = candidate
                    )
                }
            },
            onLinkStateChanged = { link ->
                _uiState.update { state ->
                    val banner = if (link == WebRtcLinkState.FAILED) {
                        "Direct P2P blocked by firewall/NAT (no paid TURN relay). Translated turns continue syncing via Firestore."
                    } else state.warningBanner
                    state.copy(linkState = link, warningBanner = banner)
                }
                if (link == WebRtcLinkState.CONNECTED && isHost) {
                    viewModelScope.launch { signalingRepo.markRoomActive(room.id) }
                }
            },
            onDataChannelTurn = { msg ->
                val turn = CallTurn(
                    id = msg.id,
                    senderUid = msg.senderUid,
                    participantUids = room.participantUids,
                    sourceLanguage = msg.sourceLanguage,
                    targetLanguage = msg.targetLanguage,
                    originalText = msg.originalText,
                    translatedText = msg.translatedText
                )
                handleIncomingTurn(turn)
            }
        )
        webRtcEngine = engine
        val ok = engine.startPeerConnection(createDataChannelAsHost = isHost)
        if (!ok) {
            _uiState.update {
                it.copy(
                    linkState = WebRtcLinkState.FAILED,
                    warningBanner = "WebRTC initialization failed; using Firestore signaling channel for translated turns."
                )
            }
            return
        }

        if (isHost) {
            viewModelScope.launch {
                val offerSdp = engine.createOfferSdp()
                if (offerSdp != null) {
                    signalingRepo.saveOffer(room.id, offerSdp)
                }
            }
        }
    }

    private fun observeRoomCandidates(roomId: String) {
        candidatesJob?.cancel()
        candidatesJob = viewModelScope.launch {
            signalingRepo.observeCandidates(roomId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "ICE candidate stream error", fsErr ?: error)
                }
                .collect { candidates ->
                    candidates.forEach { cand ->
                        if (cand.senderUid != currentUserId && seenCandidateIds.add(cand.id)) {
                            webRtcEngine?.addRemoteIceCandidate(
                                sdpMid = cand.sdpMid,
                                sdpMLineIndex = cand.sdpMLineIndex.toInt(),
                                candidateSdp = cand.candidate
                            )
                        }
                    }
                }
        }
    }

    private fun observeRoomTurns(roomId: String) {
        turnsJob?.cancel()
        turnsJob = viewModelScope.launch {
            signalingRepo.observeTurns(roomId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    Log.w(TAG, "Turn stream error", fsErr ?: error)
                }
                .collect { remoteTurns ->
                    _uiState.update { state ->
                        val merged = (state.turns + remoteTurns)
                            .distinctBy { it.id.ifBlank { "${it.senderUid}:${it.originalText}" } }
                            .sortedBy { it.createdAt?.toDate()?.time ?: 0L }
                        state.copy(turns = merged)
                    }
                    remoteTurns.forEach { turn ->
                        if (turn.senderUid != currentUserId) {
                            handleIncomingTurn(turn)
                        }
                    }
                }
        }
    }

    private fun startTranslationPipeline(myLang: SupportedLanguage, peerLang: SupportedLanguage) {
        pipelineStartJob?.cancel()
        pipelineStartJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    phase = SessionPhase.PREPARING_MODELS,
                    statusMessage = "Preparing ${myLang.englishName} → ${peerLang.englishName}..."
                )
            }
            if (!speechEngine.isAvailable) {
                _uiState.update {
                    it.copy(
                        warningBanner = "Android SpeechRecognizer unavailable on this device.",
                        statusMessage = "Listening unavailable"
                    )
                }
                return@launch
            }

            val modelRes = translationEngine.ensurePairReady(myLang, peerLang)
            if (modelRes.isFailure) {
                _uiState.update {
                    it.copy(
                        warningBanner = modelRes.exceptionOrNull()?.localizedMessage
                            ?: "ML Kit translation model download failed.",
                        phase = SessionPhase.ERROR
                    )
                }
                return@launch
            }

            if (_uiState.value.isCallActive) {
                startListeningForMySpeech()
            }
        }
    }

    private fun startListeningForMySpeech() {
        val state = _uiState.value
        val peerLang = state.peerLanguage ?: return
        if (!state.isCallActive || isHandlingAudioTurn || isSpeakingPeerTurn) return

        val myLang = state.myLanguage
        _uiState.update {
            it.copy(
                phase = SessionPhase.LISTENING,
                isMicActive = true,
                partialTranscript = "",
                rmsLevel = 0f,
                statusMessage = "Listening · ${myLang.englishName}"
            )
        }

        speechEngine.startListening(
            language = myLang,
            callbacks = SpeechCallbacks(
                onReadyForSpeech = {
                    if (_uiState.value.isCallActive && !isHandlingAudioTurn && !isSpeakingPeerTurn) {
                        _uiState.update { it.copy(isMicActive = true, phase = SessionPhase.LISTENING) }
                    }
                },
                onRmsChanged = { level ->
                    if (_uiState.value.isCallActive && _uiState.value.isMicActive) {
                        _uiState.update { it.copy(rmsLevel = level) }
                    }
                },
                onPartialResult = { partial ->
                    if (_uiState.value.isCallActive && !isHandlingAudioTurn) {
                        _uiState.update { it.copy(partialTranscript = partial) }
                    }
                },
                onFinalResult = { spoken ->
                    publishMySpokenTurn(myLang, peerLang, spoken)
                },
                onError = { _, isRecoverable, message ->
                    if (!_uiState.value.isCallActive || isHandlingAudioTurn || isSpeakingPeerTurn) return@SpeechCallbacks
                    _uiState.update { it.copy(isMicActive = false, rmsLevel = 0f) }
                    if (!isRecoverable) {
                        _uiState.update { it.copy(warningBanner = message) }
                    }
                    scheduleResumeListening(if (isRecoverable) 300L else 1500L)
                }
            )
        )
    }

    private fun publishMySpokenTurn(
        myLang: SupportedLanguage,
        peerLang: SupportedLanguage,
        spokenText: String
    ) {
        val room = _uiState.value.activeRoom ?: return
        if (!_uiState.value.isCallActive || isHandlingAudioTurn) return
        isHandlingAudioTurn = true
        speechEngine.stopAndDestroy()

        _uiState.update {
            it.copy(
                isMicActive = false,
                rmsLevel = 0f,
                phase = SessionPhase.TRANSLATING,
                partialTranscript = spokenText,
                statusMessage = "Translating for peer (${peerLang.englishName})..."
            )
        }

        viewModelScope.launch {
            try {
                val translated = translationEngine.translate(spokenText, myLang, peerLang)
                    .getOrElse { err ->
                        _uiState.update {
                            it.copy(warningBanner = err.localizedMessage ?: "Translation failed")
                        }
                        return@launch
                    }

                if (!_uiState.value.isCallActive) return@launch

                val turnId = UUID.randomUUID().toString()
                val fingerprint = "${currentUserId}:${spokenText.trim()}"
                localSentFingerprints.add(fingerprint)

                // Send via WebRTC DataChannel immediately for low latency
                webRtcEngine?.sendTurnOverDataChannel(
                    WebRtcTurnMessage(
                        id = turnId,
                        senderUid = currentUserId,
                        sourceLanguage = myLang.bcp47,
                        targetLanguage = peerLang.bcp47,
                        originalText = spokenText,
                        translatedText = translated
                    )
                )

                // Persist to Firestore room turns subcollection so peer always receives it
                signalingRepo.addCallTurn(
                    roomId = room.id,
                    participantUids = room.participantUids,
                    sourceLanguage = myLang.bcp47,
                    targetLanguage = peerLang.bcp47,
                    originalText = spokenText,
                    translatedText = translated
                )

                _uiState.update { state ->
                    val localTurn = CallTurn(
                        id = turnId,
                        senderUid = currentUserId,
                        participantUids = room.participantUids,
                        sourceLanguage = myLang.bcp47,
                        targetLanguage = peerLang.bcp47,
                        originalText = spokenText,
                        translatedText = translated
                    )
                    state.copy(
                        turns = (state.turns + localTurn).distinctBy { it.id },
                        partialTranscript = ""
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                isHandlingAudioTurn = false
                if (!isSpeakingPeerTurn && pendingPeerTurns.isNotEmpty()) {
                    drainPeerSpeechQueue()
                } else {
                    scheduleResumeListening(250L)
                }
            }
        }
    }

    private fun handleIncomingTurn(turn: CallTurn) {
        if (turn.senderUid == currentUserId) return
        val key = turn.id.ifBlank { "${turn.senderUid}:${turn.translatedText}" }
        if (!spokenTurnIds.add(key)) return

        _uiState.update { state ->
            val exists = state.turns.any { it.id == turn.id && turn.id.isNotBlank() }
            if (exists) state else state.copy(turns = state.turns + turn)
        }

        pendingPeerTurns.addLast(turn)
        if (!isSpeakingPeerTurn && !isHandlingAudioTurn) {
            drainPeerSpeechQueue()
        }
    }

    private fun drainPeerSpeechQueue() {
        if (isSpeakingPeerTurn || pendingPeerTurns.isEmpty() || !_uiState.value.isCallActive) return
        isSpeakingPeerTurn = true
        speechEngine.stopAndDestroy()

        viewModelScope.launch {
            try {
                while (pendingPeerTurns.isNotEmpty() && _uiState.value.isCallActive) {
                    val turn = pendingPeerTurns.removeFirst()
                    val speakLang = _uiState.value.myLanguage
                    _uiState.update {
                        it.copy(
                            isMicActive = false,
                            rmsLevel = 0f,
                            phase = SessionPhase.SPEAKING,
                            partialTranscript = turn.translatedText,
                            statusMessage = "Speaking peer (${speakLang.englishName})..."
                        )
                    }
                    ttsEngine.speakAndWait(turn.translatedText, speakLang)
                    delay(260L)
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                isSpeakingPeerTurn = false
                if (_uiState.value.isCallActive && !isHandlingAudioTurn) {
                    startListeningForMySpeech()
                }
            }
        }
    }

    private fun scheduleResumeListening(delayMs: Long) {
        restartListenJob?.cancel()
        restartListenJob = viewModelScope.launch {
            delay(delayMs)
            if (_uiState.value.isCallActive && !isHandlingAudioTurn && !isSpeakingPeerTurn) {
                startListeningForMySpeech()
            }
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (isActive && _uiState.value.isCallActive) {
                delay(1000L)
                if (_uiState.value.isCallActive) {
                    _uiState.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1L) }
                }
            }
        }
    }

    private fun resetInternalFlags() {
        hasStartedPeerConnection = false
        hasAppliedRemoteSdp = false
        hasStartedTranslationLoop = false
        isHandlingAudioTurn = false
        isSpeakingPeerTurn = false
        seenCandidateIds.clear()
        spokenTurnIds.clear()
        localSentFingerprints.clear()
        pendingPeerTurns.clear()
    }

    override fun onCleared() {
        endCall()
        ttsEngine.shutdown()
        translationEngine.closeAll()
        super.onCleared()
    }

    private companion object {
        const val TAG = "InternetCallVM"
    }
}
