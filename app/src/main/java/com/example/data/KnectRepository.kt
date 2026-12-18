package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.R
import com.example.model.*
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

class KnectRepository(
    private val context: Context,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    }

    fun deterministicPairId(uidA: String, uidB: String): String =
        listOf(uidA, uidB).sorted().joinToString("_")

    fun sortedPair(uidA: String, uidB: String): List<String> =
        listOf(uidA, uidB).sorted()

    fun messageAccessGrantId(ownerUid: String, viewerUid: String): String =
        "${ownerUid}__${viewerUid}"

    // ---- Flows ----

    fun observeUserPrivate(uid: String): Flow<UserPrivate?> = callbackFlow {
        val reg = db.collection("usersPrivate").document(uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                trySend(snap?.toUserPrivate())
            }
        awaitClose { reg.remove() }
    }

    fun observeMyProfile(uid: String): Flow<PublicProfile?> = callbackFlow {
        val reg = db.collection("publicProfiles").document(uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                trySend(snap?.toPublicProfile())
            }
        awaitClose { reg.remove() }
    }

    fun observeDiscoverProfiles(): Flow<List<PublicProfile>> = callbackFlow {
        val reg = db.collection("publicProfiles")
            .whereEqualTo("isDiscoverable", true)
            .limit(100)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toPublicProfile() }.orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeMySwipes(uid: String): Flow<List<SwipeRecord>> = callbackFlow {
        val reg = db.collection("swipes")
            .whereEqualTo("fromUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                trySend(snap?.documents?.mapNotNull { it.toSwipeRecord() }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    fun observeIncomingReactions(uid: String): Flow<List<ReactionRecord>> = callbackFlow {
        val reg = db.collection("reactions")
            .whereEqualTo("toUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toReactionRecord() }
                    ?.sortedByDescending { it.createdAt?.seconds ?: 0L }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeSentReactions(uid: String): Flow<List<ReactionRecord>> = callbackFlow {
        val reg = db.collection("reactions")
            .whereEqualTo("fromUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toReactionRecord() }
                    ?.sortedByDescending { it.createdAt?.seconds ?: 0L }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeFriendships(uid: String): Flow<List<FriendshipRecord>> = callbackFlow {
        val reg = db.collection("friendships")
            .whereArrayContains("participants", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toFriendshipRecord() }
                    ?.sortedByDescending { it.updatedAt?.seconds ?: 0L }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeConversations(uid: String): Flow<List<ConversationRecord>> = callbackFlow {
        val reg = db.collection("conversations")
            .whereArrayContains("participants", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toConversationRecord() }
                    ?.sortedByDescending { it.updatedAt?.seconds ?: 0L }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeMessages(conversationId: String): Flow<List<MessageRecord>> = callbackFlow {
        val reg = db.collection("conversations")
            .document(conversationId)
            .collection("messages")
            .orderBy("createdAt", Query.Direction.ASCENDING)
            .limit(200)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toMessageRecord() }
                    ?.sortedBy { it.clientSentAt ?: (it.createdAt?.seconds?.times(1000) ?: Long.MAX_VALUE) }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeOwnerConversationsReadOnly(ownerUid: String): Flow<List<ConversationRecord>> = callbackFlow {
        val reg = db.collection("conversations")
            .whereArrayContainsAny("participants", listOf(ownerUid))
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toConversationRecord() }
                    ?.sortedByDescending { it.updatedAt?.seconds ?: 0L }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeStickers(uid: String): Flow<List<StickerRecord>> = callbackFlow {
        val reg = db.collection("userStickers")
            .whereEqualTo("ownerUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val list = snap?.documents?.mapNotNull { it.toStickerRecord() }
                    ?.sortedByDescending { it.lastUsedMs }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { reg.remove() }
    }

    fun observeGrantsReceived(uid: String): Flow<List<MessageAccessGrantRecord>> = callbackFlow {
        val reg = db.collection("messageAccessGrants")
            .whereEqualTo("ownerUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                trySend(snap?.documents?.mapNotNull { it.toMessageAccessGrantRecord() }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    fun observeGrantsSent(uid: String): Flow<List<MessageAccessGrantRecord>> = callbackFlow {
        val reg = db.collection("messageAccessGrants")
            .whereEqualTo("viewerUid", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                trySend(snap?.documents?.mapNotNull { it.toMessageAccessGrantRecord() }.orEmpty())
            }
        awaitClose { reg.remove() }
    }

    suspend fun fetchPublicProfile(uid: String): PublicProfile? {
        if (uid.startsWith("community_")) {
            return StarterCatalog.STARTER_PROFILES.firstOrNull { it.uid == uid }
        }
        return runCatching {
            db.collection("publicProfiles").document(uid).get().await().toPublicProfile()
        }.getOrNull()
    }

    // ---- Onboarding & Profile ----

    suspend fun ensureUserPrivate(uid: String, email: String): Result<UserPrivate> {
        return try {
            val docRef = db.collection("usersPrivate").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                val existing = snap.toUserPrivate()
                if (existing != null) return Result.success(existing)
            }
            val safeEmail = email.trim().ifBlank { "${uid.take(8)}@knect.app" }.take(254)
            val payload = mapOf(
                "uid" to uid,
                "email" to safeEmail,
                "coins" to 150L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(UserPrivate(uid = uid, email = safeEmail, coins = 150))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun saveProfile(
        uid: String,
        displayName: String,
        username: String,
        age: Int,
        location: String,
        bio: String,
        socialHandle: String,
        socialPlatform: String,
        photoUrl: String,
        photos: List<String>,
        interests: List<String>,
        isDiscoverable: Boolean,
        isBoosted: Boolean,
        isNew: Boolean
    ): Result<Unit> {
        return try {
            val cleanName = displayName.trim().ifBlank { "Member" }.take(60)
            val cleanUsername = username.trim().lowercase()
                .replace(Regex("[^a-z0-9._]"), "")
                .ifBlank { "user_${uid.take(6)}" }
                .let { if (it.length < 2) "${it}_k" else it }
                .take(32)
            val cleanAge = age.coerceIn(18, 99).toLong()
            val cleanPhotos = photos.filter { it.isNotBlank() }.take(5).ifEmpty {
                listOf(photoUrl.ifBlank { "res://portrait_1" })
            }
            val primaryPhoto = photoUrl.ifBlank { cleanPhotos.first() }.take(350000)
            val cleanInterests = interests.map { it.trim().take(32) }.filter { it.isNotEmpty() }.take(8)
            val cleanPlatform = if (socialPlatform in listOf("instagram", "snapchat", "none")) socialPlatform else "none"

            val docRef = db.collection("publicProfiles").document(uid)
            if (isNew) {
                val createMap = mapOf(
                    "uid" to uid,
                    "displayName" to cleanName,
                    "username" to cleanUsername,
                    "age" to cleanAge,
                    "location" to location.trim().take(80),
                    "bio" to bio.trim().take(300),
                    "socialHandle" to socialHandle.trim().removePrefix("@").take(50),
                    "socialPlatform" to cleanPlatform,
                    "photoUrl" to primaryPhoto,
                    "photos" to cleanPhotos,
                    "interests" to cleanInterests,
                    "isDiscoverable" to isDiscoverable,
                    "isBoosted" to isBoosted,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(createMap).await()
            } else {
                val updateMap = mapOf(
                    "displayName" to cleanName,
                    "username" to cleanUsername,
                    "age" to cleanAge,
                    "location" to location.trim().take(80),
                    "bio" to bio.trim().take(300),
                    "socialHandle" to socialHandle.trim().removePrefix("@").take(50),
                    "socialPlatform" to cleanPlatform,
                    "photoUrl" to primaryPhoto,
                    "photos" to cleanPhotos,
                    "interests" to cleanInterests,
                    "isDiscoverable" to isDiscoverable,
                    "isBoosted" to isBoosted,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updateMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun touchLastSeen(uid: String) {
        runCatching {
            db.collection("publicProfiles").document(uid).update(
                mapOf(
                    "lastSeenAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun addCoins(uid: String, currentCoins: Int, delta: Int): Result<Int> {
        return try {
            val nextCoins = (currentCoins + delta).coerceIn(0, 1_000_000)
            db.collection("usersPrivate").document(uid).update(
                mapOf(
                    "coins" to nextCoins.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(nextCoins)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun boostProfile(uid: String, currentCoins: Int, cost: Int = 50): Result<Int> {
        if (currentCoins < cost) {
            return Result.failure(IllegalStateException("You need $cost coins to boost your profile."))
        }
        return try {
            val nextCoins = (currentCoins - cost).coerceAtLeast(0)
            val batch = db.batch()
            batch.update(
                db.collection("usersPrivate").document(uid),
                mapOf(
                    "coins" to nextCoins.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("publicProfiles").document(uid),
                mapOf(
                    "isBoosted" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(nextCoins)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ---- Swipes & Reactions ----

    suspend fun recordSwipe(fromUid: String, toUid: String, direction: String): Result<Unit> {
        if (fromUid == toUid || toUid.startsWith("community_")) return Result.success(Unit)
        return try {
            val docId = "${fromUid}_${toUid}"
            val docRef = db.collection("swipes").document(docId)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "fromUid" to fromUid,
                        "toUid" to toUid,
                        "direction" to if (direction == "like") "like" else "pass",
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearPassedSwipes(swipes: List<SwipeRecord>): Result<Unit> {
        return try {
            val passes = swipes.filter { it.direction == "pass" }
            if (passes.isEmpty()) return Result.success(Unit)
            val batch = db.batch()
            passes.take(100).forEach { swipe ->
                batch.delete(db.collection("swipes").document(swipe.id))
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendReaction(
        fromProfile: PublicProfile,
        toProfile: PublicProfile,
        kind: String,
        emoji: String,
        message: String,
        targetPhotoUrl: String
    ): Result<Unit> {
        if (fromProfile.uid == toProfile.uid) return Result.success(Unit)
        if (toProfile.isStarter) return Result.success(Unit)
        return try {
            db.collection("reactions").add(
                mapOf(
                    "fromUid" to fromProfile.uid,
                    "fromName" to fromProfile.displayName.take(60).ifBlank { "Member" },
                    "fromPhoto" to fromProfile.photoUrl.take(350000),
                    "toUid" to toProfile.uid,
                    "targetPhotoUrl" to targetPhotoUrl.take(350000),
                    "kind" to kind,
                    "message" to message.trim().take(240),
                    "emoji" to emoji.trim().take(16),
                    "revealed" to false,
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revealReaction(reactionId: String): Result<Unit> {
        return try {
            db.collection("reactions").document(reactionId).update(
                mapOf(
                    "revealed" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun acceptReaction(reaction: ReactionRecord, myProfile: PublicProfile): Result<String> {
        return try {
            db.collection("reactions").document(reaction.id).update(
                mapOf(
                    "revealed" to true,
                    "status" to "accepted",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val convId = ensureConversation(
                myUid = myProfile.uid,
                otherUid = reaction.fromUid,
                initialMsg = if (reaction.message.isNotBlank()) reaction.message else "Accepted your reaction ${reaction.emoji}".trim()
            ).getOrThrow()
            Result.success(convId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun dismissReaction(reactionId: String): Result<Unit> {
        return try {
            db.collection("reactions").document(reactionId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ---- Friendships ----

    suspend fun sendFriendRequest(myProfile: PublicProfile, target: PublicProfile): Result<Unit> {
        if (myProfile.uid == target.uid || target.isStarter) return Result.success(Unit)
        return try {
            val pairId = deterministicPairId(myProfile.uid, target.uid)
            val docRef = db.collection("friendships").document(pairId)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                docRef.set(
                    mapOf(
                        "participants" to sortedPair(myProfile.uid, target.uid),
                        "requesterId" to myProfile.uid,
                        "recipientId" to target.uid,
                        "status" to "pending",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun respondFriendRequest(friendship: FriendshipRecord, accept: Boolean): Result<Unit> {
        return try {
            db.collection("friendships").document(friendship.id).update(
                mapOf(
                    "status" to if (accept) "accepted" else "declined",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeFriendship(friendshipId: String): Result<Unit> {
        return try {
            db.collection("friendships").document(friendshipId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ---- Conversations & Messages ----

    suspend fun ensureConversation(
        myUid: String,
        otherUid: String,
        initialMsg: String = "Say hi!"
    ): Result<String> {
        return try {
            val pairId = deterministicPairId(myUid, otherUid)
            val docRef = db.collection("conversations").document(pairId)
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "participants" to sortedPair(myUid, otherUid),
                        "lastMessage" to initialMsg.trim().ifBlank { "Say hi!" }.take(500),
                        "lastSenderId" to myUid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val hidden = (snap.get("hiddenForUids") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
                if (myUid in hidden) {
                    docRef.update(
                        mapOf(
                            "hiddenForUids" to hidden.filter { it != myUid }
                        )
                    ).await()
                }
            }
            Result.success(pairId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendMessage(
        myUid: String,
        otherUid: String,
        text: String,
        mediaUrl: String = "",
        replyPreview: String? = null,
        isForwarded: Boolean = false,
        callEvent: String? = null,
        isSticker: Boolean = false,
        stickerName: String? = null,
        stickerAudioUrl: String? = null
    ): Result<String> {
        val cleanText = text.trim().take(1000)
        val cleanMedia = mediaUrl.trim().take(350000)
        if (cleanText.isEmpty() && cleanMedia.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cannot send an empty message"))
        }
        return try {
            val pairId = deterministicPairId(myUid, otherUid)
            val convoRef = db.collection("conversations").document(pairId)
            val convoSnap = convoRef.get().await()
            val preview = when {
                callEvent != null -> "Call update"
                isSticker -> "Sticker: ${stickerName ?: "Reaction"}"
                cleanMedia.isNotEmpty() && cleanText.isEmpty() -> "Photo"
                else -> cleanText
            }.take(500)

            // Ensure parent conversation exists BEFORE message create (rules check exists() on parent!)
            if (!convoSnap.exists()) {
                convoRef.set(
                    mapOf(
                        "participants" to sortedPair(myUid, otherUid),
                        "lastMessage" to preview,
                        "lastSenderId" to myUid,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                convoRef.update(
                    mapOf(
                        "lastMessage" to preview,
                        "lastSenderId" to myUid,
                        "hiddenForUids" to emptyList<String>(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val participants = sortedPair(myUid, otherUid)
            val msgMap = mutableMapOf<String, Any>(
                "conversationId" to pairId,
                "participants" to participants,
                "senderId" to myUid,
                "text" to cleanText,
                "mediaUrl" to cleanMedia,
                "clientSentAt" to System.currentTimeMillis(),
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!replyPreview.isNullOrBlank()) {
                msgMap["replyPreview"] = replyPreview.trim().take(200)
            }
            if (isForwarded) {
                msgMap["isForwarded"] = true
            }
            if (!callEvent.isNullOrBlank()) {
                msgMap["callEvent"] = callEvent.take(160)
            }
            if (isSticker) {
                msgMap["isSticker"] = true
                if (!stickerName.isNullOrBlank()) msgMap["stickerName"] = stickerName.take(60)
                if (!stickerAudioUrl.isNullOrBlank()) msgMap["stickerAudioUrl"] = stickerAudioUrl.take(220000)
            }

            convoRef.collection("messages").add(msgMap).await()
            Result.success(pairId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun markConversationSeen(conversation: ConversationRecord, myUid: String) {
        if (conversation.lastSenderId == myUid) return
        if (conversation.lastMessageSeenAt != null) return
        runCatching {
            val updates = mutableMapOf<String, Any>(
                "lastMessageSeenAt" to FieldValue.serverTimestamp()
            )
            if (conversation.lastMessageDeliveredAt == null) {
                updates["lastMessageDeliveredAt"] = FieldValue.serverTimestamp()
            }
            db.collection("conversations").document(conversation.id).update(updates).await()
        }
    }

    suspend fun editMessage(conversationId: String, messageId: String, newText: String): Result<Unit> {
        val clean = newText.trim().take(1000)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Message cannot be empty"))
        return try {
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to clean,
                        "editedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteMessageForEveryone(
        conversationId: String,
        message: MessageRecord,
        myUid: String
    ): Result<Unit> {
        return try {
            val updates = mutableMapOf<String, Any>(
                "text" to "",
                "mediaUrl" to "",
                "deletedForEveryone" to true,
                "deletedAt" to FieldValue.serverTimestamp(),
                "archivedText" to message.text.take(1000),
                "archivedMediaUrl" to message.mediaUrl.take(350000),
                "deletedByUid" to myUid
            )
            if (!message.stickerAudioUrl.isNullOrEmpty()) {
                updates["stickerAudioUrl"] = ""
            }
            db.collection("conversations").document(conversationId)
                .collection("messages").document(message.id)
                .update(updates)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun toggleMessageReaction(
        conversationId: String,
        message: MessageRecord,
        myUid: String,
        emoji: String
    ): Result<Unit> {
        return try {
            val current = message.reactions[myUid]
            val msgRef = db.collection("conversations").document(conversationId)
                .collection("messages").document(message.id)
            if (current == emoji) {
                msgRef.update("reactions.$myUid", FieldValue.delete()).await()
            } else {
                msgRef.update("reactions.$myUid", emoji.take(16)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun clearConversationForMe(conversation: ConversationRecord, myUid: String): Result<Unit> {
        return try {
            val nextHidden = (conversation.hiddenForUids + myUid).distinct().take(2)
            db.collection("conversations").document(conversation.id).update(
                mapOf(
                    "hiddenForUids" to nextHidden,
                    "clearedAtByUid.$myUid" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ---- Stickers ----

    suspend fun saveCustomSticker(
        ownerUid: String,
        name: String,
        packName: String,
        imageUrl: String,
        isFavorite: Boolean = true
    ): Result<Unit> {
        return try {
            db.collection("userStickers").add(
                mapOf(
                    "ownerUid" to ownerUid,
                    "name" to name.trim().ifBlank { "Sticker" }.take(60),
                    "packName" to packName.trim().ifBlank { "My Stickers" }.take(48),
                    "imageUrl" to imageUrl.take(220000),
                    "audioUrl" to "",
                    "isFavorite" to isFavorite,
                    "lastUsedMs" to System.currentTimeMillis(),
                    "source" to "created",
                    "tags" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ---- Read-Only Message Access Grants ----

    suspend fun requestMessageAccess(
        ownerUid: String,
        viewerUid: String,
        existingGrant: MessageAccessGrantRecord?,
        note: String = ""
    ): Result<Unit> {
        if (ownerUid.isBlank() || viewerUid.isBlank() || ownerUid == viewerUid) {
            return Result.failure(IllegalArgumentException("Invalid user selected"))
        }
        return try {
            val grantId = messageAccessGrantId(ownerUid, viewerUid)
            val cleanNote = note.trim().take(160)
            val ref = db.collection("messageAccessGrants").document(grantId)
            if (existingGrant == null) {
                val payload = mutableMapOf<String, Any>(
                    "ownerUid" to ownerUid,
                    "viewerUid" to viewerUid,
                    "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (cleanNote.isNotEmpty()) payload["note"] = cleanNote
                ref.set(payload).await()
            } else if (existingGrant.status == "declined" || existingGrant.status == "revoked") {
                ref.update(
                    mapOf(
                        "status" to "pending",
                        "note" to cleanNote,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun grantMessageAccess(
        ownerUid: String,
        viewerUid: String,
        existingGrant: MessageAccessGrantRecord?
    ): Result<Unit> {
        if (ownerUid.isBlank() || viewerUid.isBlank() || ownerUid == viewerUid) {
            return Result.failure(IllegalArgumentException("Invalid viewer"))
        }
        return try {
            val grantId = messageAccessGrantId(ownerUid, viewerUid)
            val grantRef = db.collection("messageAccessGrants").document(grantId)
            val indexRef = db.collection("messageAccessViewerIndex").document(viewerUid)
            val indexSnap = indexRef.get().await()
            val batch = db.batch()
            if (existingGrant == null) {
                batch.set(
                    grantRef,
                    mapOf(
                        "ownerUid" to ownerUid,
                        "viewerUid" to viewerUid,
                        "status" to "granted",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "grantedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    grantRef,
                    mapOf(
                        "status" to "granted",
                        "grantedAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            if (!indexSnap.exists()) {
                batch.set(
                    indexRef,
                    mapOf(
                        "uid" to viewerUid,
                        "ownerUids" to listOf(ownerUid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    indexRef,
                    mapOf(
                        "ownerUids" to FieldValue.arrayUnion(ownerUid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun declineMessageAccess(ownerUid: String, viewerUid: String): Result<Unit> {
        return try {
            val grantId = messageAccessGrantId(ownerUid, viewerUid)
            db.collection("messageAccessGrants").document(grantId).update(
                mapOf(
                    "status" to "declined",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revokeMessageAccess(
        ownerUid: String,
        viewerUid: String,
        currentStatus: String
    ): Result<Unit> {
        return try {
            val grantId = messageAccessGrantId(ownerUid, viewerUid)
            val grantRef = db.collection("messageAccessGrants").document(grantId)
            val indexRef = db.collection("messageAccessViewerIndex").document(viewerUid)
            val batch = db.batch()
            batch.update(
                grantRef,
                mapOf(
                    "status" to "revoked",
                    "revokedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            if (currentStatus == "granted") {
                val indexSnap = indexRef.get().await()
                if (indexSnap.exists()) {
                    batch.update(
                        indexRef,
                        mapOf(
                            "ownerUids" to FieldValue.arrayRemove(ownerUid),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ---- Photo Compression Helper (no broad storage permission; works with PickVisualMedia URI) ----

    suspend fun compressUriToDataUrl(uri: Uri, maxChars: Int = 240_000): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: return@withContext Result.failure(IllegalStateException("Could not read selected photo"))
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                val maxSide = 720
                var sample = 1
                while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val rawBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    ?: return@withContext Result.failure(IllegalStateException("Unsupported image format"))
                val scale = minOf(
                    1f,
                    maxSide.toFloat() / maxOf(1, maxOf(rawBitmap.width, rawBitmap.height))
                )
                val scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        rawBitmap,
                        (rawBitmap.width * scale).toInt().coerceAtLeast(1),
                        (rawBitmap.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else rawBitmap

                var quality = 82
                var dataUrl = ""
                while (quality >= 38) {
                    val out = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    val encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                    val candidate = "data:image/jpeg;base64,$encoded"
                    dataUrl = candidate
                    if (candidate.length <= maxChars) break
                    quality -= 12
                }
                if (scaled !== rawBitmap) scaled.recycle()
                rawBitmap.recycle()
                if (dataUrl.length > maxChars) {
                    return@withContext Result.failure(IllegalStateException("Image is too large even after compression"))
                }
                Result.success(dataUrl)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}

// ---- Explicit Snapshot Mappers ----

fun DocumentSnapshot.toUserPrivate(): UserPrivate? {
    if (!exists()) return null
    return UserPrivate(
        uid = getString("uid") ?: id,
        email = getString("email") ?: "",
        coins = (getLong("coins") ?: 150L).toInt(),
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt")
    )
}

fun DocumentSnapshot.toPublicProfile(): PublicProfile? {
    if (!exists()) return null
    val photosList = (get("photos") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
    val interestsList = (get("interests") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
    val primaryPhoto = getString("photoUrl") ?: photosList.firstOrNull() ?: "res://portrait_1"
    return PublicProfile(
        uid = getString("uid") ?: id,
        displayName = getString("displayName") ?: "Member",
        username = getString("username") ?: "member",
        age = (getLong("age") ?: 20L).toInt(),
        location = getString("location") ?: "",
        bio = getString("bio") ?: "",
        socialHandle = getString("socialHandle") ?: "",
        socialPlatform = getString("socialPlatform") ?: "none",
        photoUrl = primaryPhoto,
        photos = if (photosList.isNotEmpty()) photosList else listOf(primaryPhoto),
        videoUrl = getString("videoUrl"),
        interests = interestsList,
        isDiscoverable = getBoolean("isDiscoverable") ?: true,
        isBoosted = getBoolean("isBoosted") ?: false,
        lastSeenAt = getTimestamp("lastSeenAt"),
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt"),
        isStarter = false
    )
}

fun DocumentSnapshot.toSwipeRecord(): SwipeRecord? {
    if (!exists()) return null
    return SwipeRecord(
        id = id,
        fromUid = getString("fromUid") ?: "",
        toUid = getString("toUid") ?: "",
        direction = getString("direction") ?: "pass",
        createdAt = getTimestamp("createdAt")
    )
}

fun DocumentSnapshot.toReactionRecord(): ReactionRecord? {
    if (!exists()) return null
    return ReactionRecord(
        id = id,
        fromUid = getString("fromUid") ?: "",
        fromName = getString("fromName") ?: "Member",
        fromPhoto = getString("fromPhoto") ?: "",
        toUid = getString("toUid") ?: "",
        targetPhotoUrl = getString("targetPhotoUrl") ?: "",
        kind = getString("kind") ?: "photo_reaction",
        message = getString("message") ?: "",
        emoji = getString("emoji") ?: "",
        revealed = getBoolean("revealed") ?: false,
        status = getString("status") ?: "pending",
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt")
    )
}

fun DocumentSnapshot.toFriendshipRecord(): FriendshipRecord? {
    if (!exists()) return null
    val parts = (get("participants") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
    return FriendshipRecord(
        id = id,
        participants = parts,
        requesterId = getString("requesterId") ?: "",
        recipientId = getString("recipientId") ?: "",
        status = getString("status") ?: "pending",
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt")
    )
}

fun DocumentSnapshot.toConversationRecord(): ConversationRecord? {
    if (!exists()) return null
    val parts = (get("participants") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
    val hidden = (get("hiddenForUids") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
    val clearedRaw = (get("clearedAtByUid") as? Map<*, *>).orEmpty()
    val cleared = buildMap {
        clearedRaw.forEach { (k, v) ->
            if (k is String && v is Timestamp) put(k, v)
        }
    }
    return ConversationRecord(
        id = id,
        participants = parts,
        lastMessage = getString("lastMessage") ?: "",
        lastSenderId = getString("lastSenderId") ?: "",
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt"),
        lastMessageDeliveredAt = getTimestamp("lastMessageDeliveredAt"),
        lastMessageSeenAt = getTimestamp("lastMessageSeenAt"),
        hiddenForUids = hidden,
        clearedAtByUid = cleared
    )
}

fun DocumentSnapshot.toMessageRecord(): MessageRecord? {
    if (!exists()) return null
    val parts = (get("participants") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
    val hidden = (get("hiddenForUids") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
    val reactsRaw = (get("reactions") as? Map<*, *>).orEmpty()
    val reacts = buildMap {
        reactsRaw.forEach { (k, v) ->
            if (k is String && v is String) put(k, v)
        }
    }
    return MessageRecord(
        id = id,
        conversationId = getString("conversationId") ?: "",
        participants = parts,
        senderId = getString("senderId") ?: "",
        text = getString("text") ?: "",
        mediaUrl = getString("mediaUrl") ?: "",
        clientSentAt = getLong("clientSentAt"),
        createdAt = getTimestamp("createdAt"),
        deliveredAt = getTimestamp("deliveredAt"),
        seenAt = getTimestamp("seenAt"),
        editedAt = getTimestamp("editedAt"),
        deletedForEveryone = getBoolean("deletedForEveryone") ?: false,
        deletedAt = getTimestamp("deletedAt"),
        deletedByUid = getString("deletedByUid") ?: "",
        deletedByAdmin = getBoolean("deletedByAdmin") ?: false,
        archivedText = getString("archivedText") ?: "",
        archivedMediaUrl = getString("archivedMediaUrl") ?: "",
        hiddenForUids = hidden,
        replyPreview = getString("replyPreview"),
        isForwarded = getBoolean("isForwarded") ?: false,
        callEvent = getString("callEvent"),
        isSticker = getBoolean("isSticker") ?: false,
        stickerName = getString("stickerName"),
        stickerAudioUrl = getString("stickerAudioUrl"),
        reactions = reacts
    )
}

fun DocumentSnapshot.toStickerRecord(): StickerRecord? {
    if (!exists()) return null
    return StickerRecord(
        id = id,
        ownerUid = getString("ownerUid") ?: "",
        name = getString("name") ?: "Sticker",
        packName = getString("packName") ?: "My Stickers",
        imageUrl = getString("imageUrl") ?: "",
        audioUrl = getString("audioUrl") ?: "",
        isFavorite = getBoolean("isFavorite") ?: false,
        lastUsedMs = getLong("lastUsedMs") ?: 0L,
        source = getString("source") ?: "saved",
        tags = (get("tags") as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt")
    )
}

fun DocumentSnapshot.toMessageAccessGrantRecord(): MessageAccessGrantRecord? {
    if (!exists()) return null
    return MessageAccessGrantRecord(
        id = id,
        ownerUid = getString("ownerUid") ?: "",
        viewerUid = getString("viewerUid") ?: "",
        status = getString("status") ?: "pending",
        note = getString("note") ?: "",
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt"),
        grantedAt = getTimestamp("grantedAt"),
        revokedAt = getTimestamp("revokedAt")
    )
}
