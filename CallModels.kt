package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CallRoomStatus(val wireValue: String) {
    WAITING("waiting"),
    CONNECTING("connecting"),
    ACTIVE("active"),
    ENDED("ended");

    companion object {
        fun fromWire(raw: String?): CallRoomStatus =
            entries.firstOrNull { it.wireValue == raw } ?: WAITING
    }
}

@Keep
@IgnoreExtraProperties
data class CallRoom(
    @DocumentId val id: String = "",
    val hostUid: String = "",
    val guestUid: String? = null,
    val participantUids: List<String> = emptyList(),
    val hostLanguage: String = LanguageCatalog.defaultPersonA.bcp47,
    val guestLanguage: String? = null,
    val status: String = CallRoomStatus.WAITING.wireValue,
    val offerSdp: String? = null,
    val offerType: String? = null,
    val answerSdp: String? = null,
    val answerType: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val parsedStatus: CallRoomStatus
        get() = CallRoomStatus.fromWire(status)
}

@Keep
@IgnoreExtraProperties
data class IceCandidateModel(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val role: String = "offer",
    val participantUids: List<String> = emptyList(),
    val sdpMid: String = "",
    val sdpMLineIndex: Long = 0L,
    val candidate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CallTurn(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val participantUids: List<String> = emptyList(),
    val sourceLanguage: String = "",
    val targetLanguage: String = "",
    val originalText: String = "",
    val translatedText: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null
)
