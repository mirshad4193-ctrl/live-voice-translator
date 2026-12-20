package com.example.data

import android.content.Context
import com.example.R
import com.example.model.CallRoom
import com.example.model.CallRoomStatus
import com.example.model.CallTurn
import com.example.model.IceCandidateModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

class CallSignalingRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before using Internet Call.")
    }

    fun generateRoomCode(): String {
        val random = SecureRandom()
        return buildString(ROOM_CODE_LENGTH) {
            repeat(ROOM_CODE_LENGTH) {
                append(ROOM_CODE_CHARS[random.nextInt(ROOM_CODE_CHARS.length)])
            }
        }
    }

    fun isValidRoomCode(code: String): Boolean =
        code.length in 4..16 && ROOM_CODE_REGEX.matches(code)

    suspend fun createRoom(hostLanguageBcp47: String): Result<CallRoom> {
        var docPath = COLLECTION_ROOMS
        return try {
            val uid = requireUserId()
            val roomCode = generateRoomCode()
            val docRef = db.collection(COLLECTION_ROOMS).document(roomCode)
            docPath = docRef.path

            val payload = mapOf(
                "hostUid" to uid,
                "participantUids" to listOf(uid),
                "hostLanguage" to hostLanguageBcp47.take(16),
                "status" to CallRoomStatus.WAITING.wireValue,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            val snapshot = docRef.get().await()
            val room = snapshot.toObject(CallRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: CallRoom(
                    id = roomCode,
                    hostUid = uid,
                    participantUids = listOf(uid),
                    hostLanguage = hostLanguageBcp47.take(16),
                    status = CallRoomStatus.WAITING.wireValue
                )
            Result.success(room)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun joinRoom(rawRoomCode: String, guestLanguageBcp47: String): Result<CallRoom> {
        val roomCode = rawRoomCode.trim().uppercase()
        if (!isValidRoomCode(roomCode)) {
            return Result.failure(IllegalArgumentException("Enter a valid 6-character call code."))
        }
        val docPath = "$COLLECTION_ROOMS/$roomCode"
        return try {
            val uid = requireUserId()
            val docRef = db.collection(COLLECTION_ROOMS).document(roomCode)
            val snapshot = docRef.get().await()
            if (!snapshot.exists()) {
                return Result.failure(IllegalArgumentException("No active call found for code $roomCode."))
            }
            val room = snapshot.toObject(CallRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalStateException("Could not read room $roomCode."))

            if (room.parsedStatus == CallRoomStatus.ENDED) {
                return Result.failure(IllegalStateException("This call has already ended."))
            }
            if (room.hostUid == uid) {
                return Result.success(room)
            }
            if (room.guestUid != null && room.guestUid != uid) {
                return Result.failure(IllegalStateException("This call room is already full."))
            }

            if (room.guestUid == null) {
                val updates = mapOf(
                    "guestUid" to uid,
                    "guestLanguage" to guestLanguageBcp47.take(16),
                    "participantUids" to listOf(room.hostUid, uid),
                    "status" to CallRoomStatus.CONNECTING.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
            }

            val updatedSnap = docRef.get().await()
            val updatedRoom = updatedSnap.toObject(
                CallRoom::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: room.copy(
                guestUid = uid,
                guestLanguage = guestLanguageBcp47.take(16),
                participantUids = listOf(room.hostUid, uid),
                status = CallRoomStatus.CONNECTING.wireValue
            )
            Result.success(updatedRoom)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveOffer(roomId: String, sdp: String): Result<Unit> {
        val docPath = "$COLLECTION_ROOMS/$roomId"
        return try {
            requireUserId()
            require(sdp.length <= MAX_SDP_LENGTH) { "SDP offer exceeds limit." }
            db.collection(COLLECTION_ROOMS).document(roomId).update(
                mapOf(
                    "offerSdp" to sdp,
                    "offerType" to "offer",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveAnswer(roomId: String, sdp: String): Result<Unit> {
        val docPath = "$COLLECTION_ROOMS/$roomId"
        return try {
            requireUserId()
            require(sdp.length <= MAX_SDP_LENGTH) { "SDP answer exceeds limit." }
            db.collection(COLLECTION_ROOMS).document(roomId).update(
                mapOf(
                    "answerSdp" to sdp,
                    "answerType" to "answer",
                    "status" to CallRoomStatus.ACTIVE.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markRoomActive(roomId: String): Result<Unit> {
        val docPath = "$COLLECTION_ROOMS/$roomId"
        return try {
            requireUserId()
            db.collection(COLLECTION_ROOMS).document(roomId).update(
                mapOf(
                    "status" to CallRoomStatus.ACTIVE.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun endRoom(roomId: String): Result<Unit> {
        val docPath = "$COLLECTION_ROOMS/$roomId"
        return try {
            requireUserId()
            db.collection(COLLECTION_ROOMS).document(roomId).update(
                mapOf(
                    "status" to CallRoomStatus.ENDED.wireValue,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addIceCandidate(
        roomId: String,
        role: String,
        participantUids: List<String>,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String
    ): Result<Unit> {
        val docPath = "$COLLECTION_ROOMS/$roomId/$SUBCOLLECTION_CANDIDATES"
        return try {
            val uid = requireUserId()
            require(participantUids.size in 1..2 && uid in participantUids) {
                "Invalid participant list for candidate."
            }
            require(candidate.isNotBlank() && candidate.length <= 2048) {
                "Invalid ICE candidate payload."
            }
            val payload = mapOf(
                "senderUid" to uid,
                "role" to role,
                "participantUids" to participantUids,
                "sdpMid" to sdpMid.take(64),
                "sdpMLineIndex" to sdpMLineIndex.coerceIn(0, 16),
                "candidate" to candidate.take(2048),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection(COLLECTION_ROOMS)
                .document(roomId)
                .collection(SUBCOLLECTION_CANDIDATES)
                .document()
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addCallTurn(
        roomId: String,
        participantUids: List<String>,
        sourceLanguage: String,
        targetLanguage: String,
        originalText: String,
        translatedText: String
    ): Result<String> {
        val docPath = "$COLLECTION_ROOMS/$roomId/$SUBCOLLECTION_TURNS"
        return try {
            val uid = requireUserId()
            val cleanOriginal = originalText.trim().take(1000)
            val cleanTranslated = translatedText.trim().take(1000)
            require(cleanOriginal.isNotEmpty() && cleanTranslated.isNotEmpty()) {
                "Speech turn cannot be empty."
            }
            val docRef = db.collection(COLLECTION_ROOMS)
                .document(roomId)
                .collection(SUBCOLLECTION_TURNS)
                .document()
            val payload = mapOf(
                "senderUid" to uid,
                "participantUids" to participantUids,
                "sourceLanguage" to sourceLanguage.take(16),
                "targetLanguage" to targetLanguage.take(16),
                "originalText" to cleanOriginal,
                "translatedText" to cleanTranslated,
                "createdAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    fun observeRoom(roomId: String): Flow<CallRoom?> = flow {
        val uid = requireUserId()
        val path = "$COLLECTION_ROOMS/$roomId"
        emitAll(
            db.collection(COLLECTION_ROOMS)
                .document(roomId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(CallRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    logIfActiveUser(error, uid, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeCandidates(roomId: String): Flow<List<IceCandidateModel>> = flow {
        val uid = requireUserId()
        val path = "$COLLECTION_ROOMS/$roomId/$SUBCOLLECTION_CANDIDATES"
        emitAll(
            db.collection(COLLECTION_ROOMS)
                .document(roomId)
                .collection(SUBCOLLECTION_CANDIDATES)
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        IceCandidateModel::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    logIfActiveUser(error, uid, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeTurns(roomId: String): Flow<List<CallTurn>> = flow {
        val uid = requireUserId()
        val path = "$COLLECTION_ROOMS/$roomId/$SUBCOLLECTION_TURNS"
        emitAll(
            db.collection(COLLECTION_ROOMS)
                .document(roomId)
                .collection(SUBCOLLECTION_TURNS)
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CallTurn::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.createdAt?.toDate()?.time ?: 0L }
                }
                .catch { error ->
                    logIfActiveUser(error, uid, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeMyRecentRooms(userId: String): Flow<List<CallRoom>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user mismatch." }
        emitAll(
            db.collection(COLLECTION_ROOMS)
                .whereArrayContains("participantUids", uid)
                .limit(10)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CallRoom::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logIfActiveUser(error, uid, OperationType.LIST, COLLECTION_ROOMS)
                    throw error
                }
        )
    }

    private fun logIfActiveUser(
        error: Throwable,
        uid: String,
        operationType: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: error
        if (auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, operationType, path)
        }
    }

    companion object {
        const val COLLECTION_ROOMS = "call_rooms"
        const val SUBCOLLECTION_CANDIDATES = "candidates"
        const val SUBCOLLECTION_TURNS = "turns"
        private const val ROOM_CODE_LENGTH = 6
        private const val MAX_SDP_LENGTH = 16000
        private const val ROOM_CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        private val ROOM_CODE_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")
    }
}
