package com.example.webrtc

import android.content.Context
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume

data class WebRtcTurnMessage(
    val id: String,
    val senderUid: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val originalText: String,
    val translatedText: String
)

enum class WebRtcLinkState(val label: String) {
    IDLE("Idle"),
    INITIALIZING("Preparing P2P"),
    GATHERING("Connecting"),
    CONNECTED("P2P Connected"),
    DISCONNECTED("Reconnecting"),
    FAILED("Relay Unavailable")
}

class WebRtcCallEngine(
    context: Context,
    private val onLocalIceCandidate: (sdpMid: String, sdpMLineIndex: Int, candidate: String) -> Unit,
    private val onLinkStateChanged: (WebRtcLinkState) -> Unit,
    private val onDataChannelTurn: (WebRtcTurnMessage) -> Unit
) {
    private val appContext = context.applicationContext
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null
    private var dataChannel: DataChannel? = null
    private var isInitialized = false

    private val iceServers = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer()
    )

    private fun ensureFactory(): PeerConnectionFactory {
        factory?.let { return it }
        if (!isInitialized) {
            val initOptions = PeerConnectionFactory.InitializationOptions.builder(appContext)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
            PeerConnectionFactory.initialize(initOptions)
            isInitialized = true
        }
        val created = PeerConnectionFactory.builder().createPeerConnectionFactory()
        factory = created
        return created
    }

    fun startPeerConnection(createDataChannelAsHost: Boolean): Boolean {
        return try {
            onLinkStateChanged(WebRtcLinkState.INITIALIZING)
            val pcFactory = ensureFactory()
            val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                iceTransportsType = PeerConnection.IceTransportsType.ALL
                continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            }

            val pc = pcFactory.createPeerConnection(
                rtcConfig,
                object : PeerConnection.Observer {
                    override fun onSignalingChange(newState: PeerConnection.SignalingState?) = Unit

                    override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                        val mapped = when (newState) {
                            PeerConnection.IceConnectionState.NEW -> WebRtcLinkState.INITIALIZING
                            PeerConnection.IceConnectionState.CHECKING -> WebRtcLinkState.GATHERING
                            PeerConnection.IceConnectionState.CONNECTED,
                            PeerConnection.IceConnectionState.COMPLETED -> WebRtcLinkState.CONNECTED
                            PeerConnection.IceConnectionState.DISCONNECTED -> WebRtcLinkState.DISCONNECTED
                            PeerConnection.IceConnectionState.FAILED -> WebRtcLinkState.FAILED
                            PeerConnection.IceConnectionState.CLOSED -> WebRtcLinkState.IDLE
                            null -> WebRtcLinkState.IDLE
                        }
                        onLinkStateChanged(mapped)
                    }

                    override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit

                    override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) = Unit

                    override fun onIceCandidate(candidate: IceCandidate?) {
                        candidate ?: return
                        onLocalIceCandidate(
                            candidate.sdpMid ?: "0",
                            candidate.sdpMLineIndex,
                            candidate.sdp
                        )
                    }

                    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) = Unit

                    override fun onAddStream(stream: MediaStream?) = Unit

                    override fun onRemoveStream(stream: MediaStream?) = Unit

                    override fun onDataChannel(channel: DataChannel?) {
                        if (channel != null) {
                            attachDataChannelObserver(channel)
                        }
                    }

                    override fun onRenegotiationNeeded() = Unit

                    override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) = Unit
                }
            ) ?: return false

            peerConnection = pc

            if (createDataChannelAsHost) {
                val init = DataChannel.Init().apply {
                    ordered = true
                }
                val channel = pc.createDataChannel(DATA_CHANNEL_LABEL, init)
                if (channel != null) {
                    attachDataChannelObserver(channel)
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize WebRTC PeerConnection", e)
            onLinkStateChanged(WebRtcLinkState.FAILED)
            false
        }
    }

    private fun attachDataChannelObserver(channel: DataChannel) {
        dataChannel = channel
        channel.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) = Unit

            override fun onStateChange() {
                Log.d(TAG, "DataChannel state=${channel.state()}")
                if (channel.state() == DataChannel.State.OPEN) {
                    onLinkStateChanged(WebRtcLinkState.CONNECTED)
                }
            }

            override fun onMessage(buffer: DataChannel.Buffer?) {
                val data = buffer?.data ?: return
                val bytes = ByteArray(data.remaining())
                data.get(bytes)
                val rawJson = String(bytes, StandardCharsets.UTF_8)
                parseTurnMessage(rawJson)?.let(onDataChannelTurn)
            }
        })
    }

    suspend fun createOfferSdp(): String? {
        val pc = peerConnection ?: return null
        val constraints = MediaConstraints()
        val offer = suspendCancellableCoroutine<SessionDescription?> { cont ->
            pc.createOffer(object : SdpObserverAdapter() {
                override fun onCreateSuccess(desc: SessionDescription?) {
                    if (cont.isActive) cont.resume(desc)
                }

                override fun onCreateFailure(error: String?) {
                    Log.e(TAG, "createOffer failed: $error")
                    if (cont.isActive) cont.resume(null)
                }
            }, constraints)
        } ?: return null

        val localSet = setLocalDescription(pc, offer)
        return if (localSet) offer.description else null
    }

    suspend fun acceptOfferAndCreateAnswerSdp(offerSdp: String): String? {
        val pc = peerConnection ?: return null
        val remoteDesc = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
        if (!setRemoteDescription(pc, remoteDesc)) return null

        val answer = suspendCancellableCoroutine<SessionDescription?> { cont ->
            pc.createAnswer(object : SdpObserverAdapter() {
                override fun onCreateSuccess(desc: SessionDescription?) {
                    if (cont.isActive) cont.resume(desc)
                }

                override fun onCreateFailure(error: String?) {
                    Log.e(TAG, "createAnswer failed: $error")
                    if (cont.isActive) cont.resume(null)
                }
            }, MediaConstraints())
        } ?: return null

        return if (setLocalDescription(pc, answer)) answer.description else null
    }

    suspend fun applyRemoteAnswerSdp(answerSdp: String): Boolean {
        val pc = peerConnection ?: return false
        val remoteDesc = SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
        return setRemoteDescription(pc, remoteDesc)
    }

    fun addRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, candidateSdp: String) {
        try {
            val candidate = IceCandidate(sdpMid, sdpMLineIndex, candidateSdp)
            peerConnection?.addIceCandidate(candidate)
        } catch (e: Exception) {
            Log.w(TAG, "Failed adding remote ICE candidate", e)
        }
    }

    fun sendTurnOverDataChannel(turn: WebRtcTurnMessage): Boolean {
        val channel = dataChannel ?: return false
        if (channel.state() != DataChannel.State.OPEN) return false
        return try {
            val payload = JSONObject().apply {
                put("id", turn.id)
                put("senderUid", turn.senderUid)
                put("sourceLanguage", turn.sourceLanguage)
                put("targetLanguage", turn.targetLanguage)
                put("originalText", turn.originalText)
                put("translatedText", turn.translatedText)
            }.toString()
            val bytes = payload.toByteArray(StandardCharsets.UTF_8)
            val buffer = DataChannel.Buffer(ByteBuffer.wrap(bytes), false)
            channel.send(buffer)
        } catch (e: Exception) {
            Log.w(TAG, "DataChannel send failed; falling back to Firestore", e)
            false
        }
    }

    fun close() {
        try {
            dataChannel?.unregisterObserver()
            dataChannel?.close()
            dataChannel?.dispose()
        } catch (_: Exception) {
        }
        dataChannel = null

        try {
            peerConnection?.close()
            peerConnection?.dispose()
        } catch (_: Exception) {
        }
        peerConnection = null

        try {
            factory?.dispose()
        } catch (_: Exception) {
        }
        factory = null
        onLinkStateChanged(WebRtcLinkState.IDLE)
    }

    private suspend fun setLocalDescription(pc: PeerConnection, desc: SessionDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            pc.setLocalDescription(object : SdpObserverAdapter() {
                override fun onSetSuccess() {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onSetFailure(error: String?) {
                    Log.e(TAG, "setLocalDescription failed: $error")
                    if (cont.isActive) cont.resume(false)
                }
            }, desc)
        }

    private suspend fun setRemoteDescription(pc: PeerConnection, desc: SessionDescription): Boolean =
        suspendCancellableCoroutine { cont ->
            pc.setRemoteDescription(object : SdpObserverAdapter() {
                override fun onSetSuccess() {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onSetFailure(error: String?) {
                    Log.e(TAG, "setRemoteDescription failed: $error")
                    if (cont.isActive) cont.resume(false)
                }
            }, desc)
        }

    private fun parseTurnMessage(raw: String): WebRtcTurnMessage? {
        return try {
            val json = JSONObject(raw)
            WebRtcTurnMessage(
                id = json.optString("id"),
                senderUid = json.optString("senderUid"),
                sourceLanguage = json.optString("sourceLanguage"),
                targetLanguage = json.optString("targetLanguage"),
                originalText = json.optString("originalText"),
                translatedText = json.optString("translatedText")
            ).takeIf { it.id.isNotBlank() && it.translatedText.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private open class SdpObserverAdapter : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(error: String?) = Unit
        override fun onSetFailure(error: String?) = Unit
    }

    private companion object {
        const val TAG = "WebRtcCallEngine"
        const val DATA_CHANNEL_LABEL = "lvt-turns"
    }
}
