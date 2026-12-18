package com.example.call

import android.content.Context
import com.example.R
import com.example.model.PublicProfile
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class CallSignalingRepository(private val context: Context) {
    val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    }

    fun observeMyCalls(uid: String): Flow<List<CallSessionDoc>> = callbackFlow {
        val reg = db.collection("calls")
            .whereArrayContains("participantUids", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toCallSessionDoc() }
                    ?.sortedByDescending { it.updatedAt?.seconds ?: 0L }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeCall(callId: String): Flow<CallSessionDoc?> = callbackFlow {
        val reg = db.collection("calls").document(callId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                trySend(snap?.toCallSessionDoc())
            }
        awaitClose { reg.remove() }
    }

    fun observeCandidates(callId: String, myUid: String): Flow<List<CallIceCandidateDoc>> = callbackFlow {
        val reg = db.collection("calls")
            .document(callId)
            .collection("candidates")
            .whereArrayContains("participantUids", myUid)
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toCallIceCandidateDoc() }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    suspend fun createOutgoingCall(
        callId: String,
        me: PublicProfile,
        peer: PublicProfile,
        mode: CallMode,
        offerSdp: String,
        localVideoEnabled: Boolean
    ): Result<CallSessionDoc> {
        return try {
            val participants = listOf(me.uid, peer.uid)
            val payload = mapOf(
                "callId" to callId,
                "callerUid" to me.uid,
                "callerName" to me.displayName.trim().ifBlank { "Member" }.take(60),
                "callerPhoto" to me.photoUrl.take(350000),
                "calleeUid" to peer.uid,
                "calleeName" to peer.displayName.trim().ifBlank { "Member" }.take(60),
                "calleePhoto" to peer.photoUrl.take(350000),
                "participantUids" to participants,
                "mode" to mode.raw,
                "status" to CallStatus.RINGING.raw,
                "offerSdp" to offerSdp.take(24000),
                "answerSdp" to "",
                "callerMuted" to false,
                "calleeMuted" to false,
                "callerVideoEnabled" to localVideoEnabled,
                "calleeVideoEnabled" to (mode == CallMode.VIDEO),
                "iceEpoch" to 0L,
                "endReason" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("calls").document(callId).set(payload).await()
            Result.success(
                CallSessionDoc(
                    callId = callId,
                    callerUid = me.uid,
                    callerName = me.displayName.trim().ifBlank { "Member" }.take(60),
                    callerPhoto = me.photoUrl.take(350000),
                    calleeUid = peer.uid,
                    calleeName = peer.displayName.trim().ifBlank { "Member" }.take(60),
                    calleePhoto = peer.photoUrl.take(350000),
                    participantUids = participants,
                    mode = mode,
                    status = CallStatus.RINGING,
                    offerSdp = offerSdp,
                    callerVideoEnabled = localVideoEnabled,
                    calleeVideoEnabled = (mode == CallMode.VIDEO)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun acceptIncomingCall(
        callId: String,
        answerSdp: String,
        calleeVideoEnabled: Boolean
    ): Result<Unit> {
        return updateCallFields(
            callId,
            mapOf(
                "status" to CallStatus.CONNECTING.raw,
                "answerSdp" to answerSdp.take(24000),
                "calleeVideoEnabled" to calleeVideoEnabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    suspend fun updateOfferSdp(callId: String, offerSdp: String): Result<Unit> {
        return updateCallFields(
            callId,
            mapOf(
                "offerSdp" to offerSdp.take(24000),
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    suspend fun publishIceRestartOffer(
        callId: String,
        offerSdp: String,
        nextEpoch: Int
    ): Result<Unit> {
        return updateCallFields(
            callId,
            mapOf(
                "offerSdp" to offerSdp.take(24000),
                "answerSdp" to "",
                "iceEpoch" to nextEpoch.coerceIn(0, 1000).toLong(),
                "status" to CallStatus.RECONNECTING.raw,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    suspend fun publishIceRestartAnswer(
        callId: String,
        answerSdp: String
    ): Result<Unit> {
        return updateCallFields(
            callId,
            mapOf(
                "answerSdp" to answerSdp.take(24000),
                "status" to CallStatus.CONNECTING.raw,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    suspend fun updateCallStatus(
        callId: String,
        status: CallStatus,
        endReason: String = ""
    ): Result<Unit> {
        val fields = mutableMapOf<String, Any>(
            "status" to status.raw,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (endReason.isNotBlank()) {
            fields["endReason"] = endReason.take(64)
        }
        return updateCallFields(callId, fields)
    }

    suspend fun syncMediaFlags(
        callId: String,
        isCaller: Boolean,
        isMuted: Boolean,
        isVideoEnabled: Boolean
    ): Result<Unit> {
        val fields = if (isCaller) {
            mapOf(
                "callerMuted" to isMuted,
                "callerVideoEnabled" to isVideoEnabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        } else {
            mapOf(
                "calleeMuted" to isMuted,
                "calleeVideoEnabled" to isVideoEnabled,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        }
        return updateCallFields(callId, fields)
    }

    suspend fun sendIceCandidate(
        callId: String,
        participantUids: List<String>,
        senderUid: String,
        sdpMid: String,
        sdpMLineIndex: Int,
        candidate: String,
        epoch: Int
    ): Result<Unit> {
        if (candidate.isBlank()) return Result.success(Unit)
        return try {
            db.collection("calls")
                .document(callId)
                .collection("candidates")
                .add(
                    mapOf(
                        "callId" to callId,
                        "participantUids" to participantUids,
                        "senderUid" to senderUid,
                        "sdpMid" to sdpMid.take(64),
                        "sdpMLineIndex" to sdpMLineIndex.coerceIn(0, 32).toLong(),
                        "candidate" to candidate.take(2048),
                        "epoch" to epoch.coerceIn(0, 1000).toLong(),
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun updateCallFields(callId: String, fields: Map<String, Any>): Result<Unit> {
        return try {
            db.collection("calls").document(callId).update(fields).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

private fun DocumentSnapshot.toCallSessionDoc(): CallSessionDoc? {
    if (!exists()) return null
    val parts = (get("participantUids") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
    return CallSessionDoc(
        callId = getString("callId") ?: id,
        callerUid = getString("callerUid") ?: "",
        callerName = getString("callerName") ?: "Member",
        callerPhoto = getString("callerPhoto") ?: "",
        calleeUid = getString("calleeUid") ?: "",
        calleeName = getString("calleeName") ?: "Member",
        calleePhoto = getString("calleePhoto") ?: "",
        participantUids = parts,
        mode = CallMode.fromRaw(getString("mode")),
        status = CallStatus.fromRaw(getString("status")),
        offerSdp = getString("offerSdp") ?: "",
        answerSdp = getString("answerSdp") ?: "",
        callerMuted = getBoolean("callerMuted") ?: false,
        calleeMuted = getBoolean("calleeMuted") ?: false,
        callerVideoEnabled = getBoolean("callerVideoEnabled") ?: false,
        calleeVideoEnabled = getBoolean("calleeVideoEnabled") ?: false,
        iceEpoch = (getLong("iceEpoch") ?: 0L).toInt(),
        endReason = getString("endReason") ?: "",
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt")
    )
}

private fun DocumentSnapshot.toCallIceCandidateDoc(): CallIceCandidateDoc? {
    if (!exists()) return null
    val parts = (get("participantUids") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
    return CallIceCandidateDoc(
        id = id,
        callId = getString("callId") ?: "",
        participantUids = parts,
        senderUid = getString("senderUid") ?: "",
        sdpMid = getString("sdpMid") ?: "",
        sdpMLineIndex = (getLong("sdpMLineIndex") ?: 0L).toInt(),
        candidate = getString("candidate") ?: "",
        epoch = (getLong("epoch") ?: 0L).toInt(),
        createdAt = getTimestamp("createdAt")
    )
}
