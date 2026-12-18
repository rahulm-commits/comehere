package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import com.example.model.*
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class KnectUiState(
    val uid: String = "",
    val email: String = "",
    val isLoadingProfile: Boolean = true,
    val myPrivate: UserPrivate? = null,
    val myProfile: PublicProfile? = null,
    val needsOnboarding: Boolean = false,
    val banDoc: ModerationBanDoc? = null,
    val isAdmin: Boolean = false,
    val allDiscoverProfiles: List<PublicProfile> = emptyList(),
    val swipes: List<SwipeRecord> = emptyList(),
    val incomingReactions: List<ReactionRecord> = emptyList(),
    val sentReactions: List<ReactionRecord> = emptyList(),
    val friendships: List<FriendshipRecord> = emptyList(),
    val conversations: List<ConversationRecord> = emptyList(),
    val stickers: List<StickerRecord> = emptyList(),
    val grantsReceived: List<MessageAccessGrantRecord> = emptyList(),
    val grantsSent: List<MessageAccessGrantRecord> = emptyList(),
    val peerCache: Map<String, PublicProfile> = emptyMap(),
    val carromProfile: CarromProfileDoc? = null,
    val carromVault: CarromVaultDoc? = null,
    val carromLeaderboard: List<CarromProfileDoc> = emptyList(),
    val carromHistory: List<CarromMatchHistoryDoc> = emptyList(),
    val liveRooms: List<LiveRoomLocal> = defaultRooms(),
    val selectedTab: MainTab = MainTab.SWIPE,
    val activeConversationId: String? = null,
    val toastMessage: String? = null,
    val errorMessage: String? = null,
    val isSaving: Boolean = false
) {
    val allKnownProfiles: Map<String, PublicProfile>
        get() = buildMap {
            StarterCatalog.STARTER_PROFILES.forEach { put(it.uid, it) }
            allDiscoverProfiles.forEach { put(it.uid, it) }
            peerCache.forEach { (k, v) -> put(k, v) }
            myProfile?.let { put(it.uid, it) }
        }

    val discoverDeck: List<PublicProfile>
        get() {
            val swipedIds = swipes.map { it.toUid }.toSet()
            val friendIds = friendships.flatMap { it.participants }.toSet()
            val real = allDiscoverProfiles
                .filter { it.uid != uid && it.uid !in swipedIds && it.uid !in friendIds }
                .sortedByDescending { it.isBoosted }
            val starters = StarterCatalog.STARTER_PROFILES
                .filter { it.uid !in swipedIds && it.uid !in friendIds }
            return real + starters
        }

    val pendingIncomingReactionsCount: Int
        get() = incomingReactions.count { it.status == "pending" }

    val acceptedFriends: List<Pair<FriendshipRecord, PublicProfile>>
        get() = friendships.filter { it.status == "accepted" }.mapNotNull { fr ->
            val otherUid = fr.participants.firstOrNull { it != uid } ?: return@mapNotNull null
            val profile = allKnownProfiles[otherUid] ?: PublicProfile(
                uid = otherUid,
                displayName = "Member",
                username = otherUid.take(8),
                photoUrl = "res://portrait_2"
            )
            fr to profile
        }

    val incomingFriendRequests: List<Pair<FriendshipRecord, PublicProfile>>
        get() = friendships.filter { it.status == "pending" && it.recipientId == uid }.mapNotNull { fr ->
            val profile = allKnownProfiles[fr.requesterId] ?: PublicProfile(
                uid = fr.requesterId,
                displayName = "Member",
                username = fr.requesterId.take(8),
                photoUrl = "res://portrait_3"
            )
            fr to profile
        }

    val pendingAccessGrantsCount: Int
        get() = grantsReceived.count { it.status == "pending" }

    companion object {
        fun defaultRooms() = listOf(
            LiveRoomLocal("room_late_night_lofi", "Late Night Lo-Fi & Chill", "audio", "community_hana", "Hana", "res://portrait_3", 6),
            LiveRoomLocal("room_film_club", "35mm Film & Rooftops", "video", "community_lucas", "Lucas", "res://portrait_2", 4),
            LiveRoomLocal("room_guitar_jam", "Acoustic Jam & Trivia", "audio", "community_malik", "Malik", "res://portrait_4", 9)
        )
    }
}

class MainViewModel(
    private val uid: String,
    private val email: String,
    private val displayNameSeed: String,
    private val knectRepo: KnectRepository,
    private val carromRepo: CarromRepository,
    private val moderationRepo: ModerationRepository
) : ViewModel() {

    private val _state = MutableStateFlow(KnectUiState(uid = uid, email = email))
    val state: StateFlow<KnectUiState> = _state.asStateFlow()

    init {
        bootstrap()
    }

    private fun bootstrap() {
        viewModelScope.launch {
            knectRepo.ensureUserPrivate(uid, email)
            val isAdmin = AuthRepository.isBootstrapAdminEmail(email) || moderationRepo.checkIsAdmin(
                com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
            )
            _state.update { it.copy(isAdmin = isAdmin) }
        }

        // 1. User Private
        viewModelScope.launch {
            knectRepo.observeUserPrivate(uid)
                .catch { handleFlowError(it) }
                .collect { priv ->
                    _state.update { it.copy(myPrivate = priv) }
                }
        }

        // 2. My Profile
        viewModelScope.launch {
            knectRepo.observeMyProfile(uid)
                .catch { handleFlowError(it) }
                .collect { profile ->
                    _state.update {
                        it.copy(
                            myProfile = profile,
                            needsOnboarding = profile == null,
                            isLoadingProfile = false
                        )
                    }
                    if (profile != null) {
                        knectRepo.touchLastSeen(uid)
                        ensureCarromLoaded(profile)
                    }
                }
        }

        // 3. Ban Status
        viewModelScope.launch {
            moderationRepo.observeBanStatus(uid)
                .catch { handleFlowError(it) }
                .collect { ban ->
                    _state.update { it.copy(banDoc = ban) }
                }
        }

        // 4. Discover Profiles
        viewModelScope.launch {
            knectRepo.observeDiscoverProfiles()
                .catch { handleFlowError(it) }
                .collect { list ->
                    _state.update { it.copy(allDiscoverProfiles = list) }
                }
        }

        // 5. Swipes
        viewModelScope.launch {
            knectRepo.observeMySwipes(uid)
                .catch { handleFlowError(it) }
                .collect { list ->
                    _state.update { it.copy(swipes = list) }
                }
        }

        // 6. Incoming + Sent Reactions
        viewModelScope.launch {
            knectRepo.observeIncomingReactions(uid)
                .catch { handleFlowError(it) }
                .collect { list ->
                    _state.update { it.copy(incomingReactions = list) }
                    hydrateMissingPeers(list.map { it.fromUid })
                }
        }
        viewModelScope.launch {
            knectRepo.observeSentReactions(uid)
                .catch { handleFlowError(it) }
                .collect { list ->
                    _state.update { it.copy(sentReactions = list) }
                    hydrateMissingPeers(list.map { it.toUid })
                }
        }

        // 7. Friendships
        viewModelScope.launch {
            knectRepo.observeFriendships(uid)
                .catch { handleFlowError(it) }
                .collect { list ->
                    _state.update { it.copy(friendships = list) }
                    hydrateMissingPeers(list.flatMap { it.participants })
                }
        }

        // 8. Conversations
        viewModelScope.launch {
            knectRepo.observeConversations(uid)
                .catch { handleFlowError(it) }
                .collect { list ->
                    _state.update { it.copy(conversations = list) }
                    hydrateMissingPeers(list.flatMap { it.participants })
                }
        }

        // 9. Stickers
        viewModelScope.launch {
            knectRepo.observeStickers(uid)
                .catch { handleFlowError(it) }
                .collect { list ->
                    _state.update { it.copy(stickers = list) }
                }
        }

        // 10. Message Access Grants
        viewModelScope.launch {
            knectRepo.observeGrantsReceived(uid)
                .catch { handleFlowError(it) }
                .collect { list ->
                    _state.update { it.copy(grantsReceived = list) }
                    hydrateMissingPeers(list.map { it.viewerUid })
                }
        }
        viewModelScope.launch {
            knectRepo.observeGrantsSent(uid)
                .catch { handleFlowError(it) }
                .collect { list ->
                    _state.update { it.copy(grantsSent = list) }
                    hydrateMissingPeers(list.map { it.ownerUid })
                }
        }
    }

    private fun handleFlowError(err: Throwable) {
        if (err is CancellationException) throw err
        val msg = when (err) {
            is FirebaseFirestoreException -> "Sync issue (${err.code.name}): ${err.localizedMessage ?: "retry shortly"}"
            else -> err.localizedMessage ?: "Connection error"
        }
        _state.update { it.copy(isLoadingProfile = false, errorMessage = msg) }
    }

    private fun hydrateMissingPeers(candidateUids: List<String>) {
        val known = _state.value.allKnownProfiles
        val missing = candidateUids.distinct()
            .filter { it.isNotBlank() && it != uid && it !in known && !it.startsWith("community_") }
            .take(15)
        if (missing.isEmpty()) return
        viewModelScope.launch {
            val fetched = mutableMapOf<String, PublicProfile>()
            for (peerId in missing) {
                knectRepo.fetchPublicProfile(peerId)?.let { fetched[peerId] = it }
            }
            if (fetched.isNotEmpty()) {
                _state.update { it.copy(peerCache = it.peerCache + fetched) }
            }
        }
    }

    private fun ensureCarromLoaded(profile: PublicProfile) {
        if (_state.value.carromProfile != null) return
        viewModelScope.launch {
            carromRepo.ensureCarromAccount(profile).onSuccess { (cp, cv) ->
                _state.update { it.copy(carromProfile = cp, carromVault = cv) }
            }
            refreshCarromMeta()
        }
    }

    fun refreshCarromMeta() {
        viewModelScope.launch {
            val board = carromRepo.fetchLeaderboard()
            val history = carromRepo.fetchMatchHistory(uid)
            _state.update { it.copy(carromLeaderboard = board, carromHistory = history) }
        }
    }

    fun selectTab(tab: MainTab) {
        _state.update { it.copy(selectedTab = tab) }
    }

    fun openConversation(conversationId: String?) {
        _state.update {
            it.copy(
                activeConversationId = conversationId,
                selectedTab = if (conversationId != null) MainTab.CHAT else it.selectedTab
            )
        }
    }

    fun clearBannerMessages() {
        _state.update { it.copy(toastMessage = null, errorMessage = null) }
    }

    fun showToast(msg: String) {
        _state.update { it.copy(toastMessage = msg) }
    }

    fun saveUserProfile(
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
        isDiscoverable: Boolean
    ) {
        viewModelScope.launch {
            _state.update { it.copy(isSaving = true, errorMessage = null) }
            val isNew = _state.value.myProfile == null
            val boosted = _state.value.myProfile?.isBoosted ?: false
            knectRepo.saveProfile(
                uid = uid,
                displayName = displayName.ifBlank { displayNameSeed },
                username = username,
                age = age,
                location = location,
                bio = bio,
                socialHandle = socialHandle,
                socialPlatform = socialPlatform,
                photoUrl = photoUrl,
                photos = photos,
                interests = interests,
                isDiscoverable = isDiscoverable,
                isBoosted = boosted,
                isNew = isNew
            ).onSuccess {
                _state.update { it.copy(isSaving = false, toastMessage = if (isNew) "Welcome to Knect!" else "Profile updated") }
            }.onFailure { err ->
                _state.update { it.copy(isSaving = false, errorMessage = err.localizedMessage ?: "Failed to save profile") }
            }
        }
    }

    suspend fun compressPickedPhoto(uri: Uri): Result<String> = knectRepo.compressUriToDataUrl(uri)

    fun swipeProfile(target: PublicProfile, isLike: Boolean) {
        val me = _state.value.myProfile ?: return
        viewModelScope.launch {
            knectRepo.recordSwipe(uid, target.uid, if (isLike) "like" else "pass")
            if (isLike) {
                if (target.isStarter) {
                    _state.update { it.copy(toastMessage = "Liked ${target.displayName}!") }
                } else {
                    knectRepo.sendReaction(
                        fromProfile = me,
                        toProfile = target,
                        kind = "photo_reaction",
                        emoji = "❤️",
                        message = "Liked your profile",
                        targetPhotoUrl = target.photoUrl
                    )
                    _state.update { it.copy(toastMessage = "Sent like to ${target.displayName}") }
                }
            }
        }
    }

    fun sendPhotoReaction(target: PublicProfile, emoji: String, message: String) {
        val me = _state.value.myProfile ?: return
        viewModelScope.launch {
            knectRepo.recordSwipe(uid, target.uid, "like")
            knectRepo.sendReaction(
                fromProfile = me,
                toProfile = target,
                kind = if (message.isNotBlank()) "message" else "photo_reaction",
                emoji = emoji,
                message = message,
                targetPhotoUrl = target.photoUrl
            ).onSuccess {
                _state.update { it.copy(toastMessage = "Reaction sent to ${target.displayName}") }
            }.onFailure { err ->
                _state.update { it.copy(errorMessage = err.localizedMessage) }
            }
        }
    }

    fun resetPassedProfiles() {
        viewModelScope.launch {
            knectRepo.clearPassedSwipes(_state.value.swipes)
                .onSuccess { _state.update { it.copy(toastMessage = "Passed profiles refreshed") } }
        }
    }

    fun revealReaction(reactionId: String) {
        viewModelScope.launch { knectRepo.revealReaction(reactionId) }
    }

    fun acceptReaction(reaction: ReactionRecord) {
        val me = _state.value.myProfile ?: return
        viewModelScope.launch {
            knectRepo.acceptReaction(reaction, me)
                .onSuccess { convId ->
                    _state.update {
                        it.copy(
                            activeConversationId = convId,
                            selectedTab = MainTab.CHAT,
                            toastMessage = "Chat opened with ${reaction.fromName}"
                        )
                    }
                }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun dismissReaction(reactionId: String) {
        viewModelScope.launch { knectRepo.dismissReaction(reactionId) }
    }

    fun addFriend(target: PublicProfile) {
        val me = _state.value.myProfile ?: return
        viewModelScope.launch {
            if (target.isStarter) {
                _state.update { it.copy(toastMessage = "Starter profile ${target.displayName} is showcase-only. Add live members to chat & play!") }
                return@launch
            }
            knectRepo.sendFriendRequest(me, target)
                .onSuccess { _state.update { it.copy(toastMessage = "Friend request sent to ${target.displayName}") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun respondFriendRequest(friendship: FriendshipRecord, accept: Boolean) {
        viewModelScope.launch {
            knectRepo.respondFriendRequest(friendship, accept)
                .onSuccess {
                    _state.update {
                        it.copy(toastMessage = if (accept) "Friend request accepted!" else "Request declined")
                    }
                }
        }
    }

    fun removeFriend(friendshipId: String) {
        viewModelScope.launch {
            knectRepo.removeFriendship(friendshipId)
                .onSuccess { _state.update { it.copy(toastMessage = "Friend removed") } }
        }
    }

    fun openChatWith(peer: PublicProfile) {
        if (peer.isStarter) {
            _state.update { it.copy(toastMessage = "${peer.displayName} is a featured showcase profile. Pick a live member from Search or Discover to DM!") }
            return
        }
        viewModelScope.launch {
            knectRepo.ensureConversation(uid, peer.uid)
                .onSuccess { convId ->
                    _state.update {
                        it.copy(
                            peerCache = it.peerCache + (peer.uid to peer),
                            activeConversationId = convId,
                            selectedTab = MainTab.CHAT
                        )
                    }
                }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun boostMyProfile() {
        val coins = _state.value.myPrivate?.coins ?: 0
        viewModelScope.launch {
            knectRepo.boostProfile(uid, coins, cost = 50)
                .onSuccess { _state.update { it.copy(toastMessage = "Profile boosted to top of Discover!") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun claimDailyAppCoins() {
        val coins = _state.value.myPrivate?.coins ?: 0
        viewModelScope.launch {
            knectRepo.addCoins(uid, coins, 100)
                .onSuccess { _state.update { it.copy(toastMessage = "+100 Knect Coins added!") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun logCallEvent(peer: PublicProfile, mode: String) {
        if (peer.isStarter) {
            _state.update { it.copy(toastMessage = "Live P2P calling is available with signed-in members.") }
            return
        }
        viewModelScope.launch {
            knectRepo.sendMessage(
                myUid = uid,
                otherUid = peer.uid,
                text = "Started a $mode call",
                callEvent = "$mode|completed|0|$uid"
            ).onSuccess { convId ->
                _state.update {
                    it.copy(
                        activeConversationId = convId,
                        selectedTab = MainTab.CHAT,
                        toastMessage = "Call logged to chat (cross-device WebRTC media requires signaling server)"
                    )
                }
            }
        }
    }

    fun createLiveRoom(title: String, mode: String, isPrivate: Boolean) {
        val me = _state.value.myProfile ?: return
        val newRoom = LiveRoomLocal(
            id = "room_${System.currentTimeMillis()}",
            title = title.trim().ifBlank { "${me.displayName}'s Room" }.take(60),
            mode = mode,
            hostUid = me.uid,
            hostName = me.displayName,
            hostPhoto = me.photoUrl,
            participantCount = 1,
            isPrivate = isPrivate
        )
        _state.update { it.copy(liveRooms = listOf(newRoom) + it.liveRooms) }
    }

    // ---- Messages Flow & Mutations ----

    fun messagesFlow(conversationId: String): Flow<List<MessageRecord>> =
        knectRepo.observeMessages(conversationId)

    fun ownerReadOnlyConversationsFlow(ownerUid: String): Flow<List<ConversationRecord>> =
        knectRepo.observeOwnerConversationsReadOnly(ownerUid)

    fun markConversationSeen(conversation: ConversationRecord) {
        viewModelScope.launch { knectRepo.markConversationSeen(conversation, uid) }
    }

    fun sendChatMessage(
        otherUid: String,
        text: String,
        mediaUrl: String = "",
        replyPreview: String? = null
    ) {
        viewModelScope.launch {
            knectRepo.sendMessage(uid, otherUid, text, mediaUrl, replyPreview)
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun sendStickerMessage(otherUid: String, name: String, imageUrl: String, audioUrl: String) {
        viewModelScope.launch {
            knectRepo.sendMessage(
                myUid = uid,
                otherUid = otherUid,
                text = "",
                mediaUrl = imageUrl,
                isSticker = true,
                stickerName = name,
                stickerAudioUrl = audioUrl
            )
        }
    }

    fun editChatMessage(conversationId: String, messageId: String, newText: String) {
        viewModelScope.launch {
            knectRepo.editMessage(conversationId, messageId, newText)
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun deleteChatMessage(conversationId: String, message: MessageRecord) {
        viewModelScope.launch {
            knectRepo.deleteMessageForEveryone(conversationId, message, uid)
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun toggleMessageReaction(conversationId: String, message: MessageRecord, emoji: String) {
        viewModelScope.launch {
            knectRepo.toggleMessageReaction(conversationId, message, uid, emoji)
        }
    }

    fun clearChatForMe(conversation: ConversationRecord) {
        viewModelScope.launch {
            knectRepo.clearConversationForMe(conversation, uid)
                .onSuccess { _state.update { it.copy(activeConversationId = null, toastMessage = "Chat cleared") } }
        }
    }

    // ---- Message Access Grants ----

    fun requestMessageAccess(ownerUid: String, note: String = "") {
        val existing = _state.value.grantsSent.firstOrNull { it.ownerUid == ownerUid }
        viewModelScope.launch {
            knectRepo.requestMessageAccess(ownerUid, uid, existing, note)
                .onSuccess { _state.update { it.copy(toastMessage = "Read-only access request sent") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun grantMessageAccess(viewerUid: String) {
        val existing = _state.value.grantsReceived.firstOrNull { it.viewerUid == viewerUid }
        viewModelScope.launch {
            knectRepo.grantMessageAccess(uid, viewerUid, existing)
                .onSuccess { _state.update { it.copy(toastMessage = "Read-only message access granted") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun declineMessageAccess(viewerUid: String) {
        viewModelScope.launch {
            knectRepo.declineMessageAccess(uid, viewerUid)
                .onSuccess { _state.update { it.copy(toastMessage = "Request declined") } }
        }
    }

    fun revokeMessageAccess(ownerUid: String, viewerUid: String, currentStatus: String) {
        viewModelScope.launch {
            knectRepo.revokeMessageAccess(ownerUid, viewerUid, currentStatus)
                .onSuccess { _state.update { it.copy(toastMessage = "Access revoked") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    // ---- Carrom Arena ----

    fun claimDailyCarromReward() {
        val vault = _state.value.carromVault ?: return
        viewModelScope.launch {
            carromRepo.claimDailyReward(uid, vault)
                .onSuccess { (updated, reward) ->
                    _state.update {
                        it.copy(carromVault = updated, toastMessage = "+$reward Carrom Coins claimed!")
                    }
                }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun buyOrEquipCarromCosmetic(isStriker: Boolean, itemId: String, price: Int) {
        val prof = _state.value.carromProfile ?: return
        val vault = _state.value.carromVault ?: return
        viewModelScope.launch {
            carromRepo.buyOrEquipCosmetic(uid, isStriker, itemId, price, vault, prof)
                .onSuccess { (np, nv) ->
                    _state.update {
                        it.copy(carromProfile = np, carromVault = nv, toastMessage = "Equipped!")
                    }
                }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun recordCarromOutcome(
        matchId: String,
        mode: String,
        ruleset: String,
        didWin: Boolean,
        myPocketed: Int,
        coveredQueen: Boolean,
        shotsCount: Int,
        durationSec: Int,
        winnerName: String,
        summary: String
    ) {
        val prof = _state.value.carromProfile ?: return
        val vault = _state.value.carromVault ?: return
        viewModelScope.launch {
            carromRepo.recordMatchOutcome(
                uid = uid, matchId = matchId, mode = mode, ruleset = ruleset,
                didWin = didWin, myPocketed = myPocketed, coveredQueen = coveredQueen,
                shotsCount = shotsCount, durationSec = durationSec,
                winnerName = winnerName, summary = summary, profile = prof, vault = vault
            ).onSuccess { (np, nv) ->
                _state.update {
                    it.copy(carromProfile = np, carromVault = nv)
                }
                refreshCarromMeta()
            }
        }
    }

    // ---- Reporting & Moderation ----

    fun submitReport(
        targetUid: String,
        category: String,
        contextId: String,
        contextSummary: String,
        reason: String
    ) {
        viewModelScope.launch {
            moderationRepo.submitModerationReport(uid, targetUid, category, contextId, contextSummary, reason)
                .onSuccess { _state.update { it.copy(toastMessage = "Report submitted to moderation") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    suspend fun loadAdminDashboard() = Triple(
        moderationRepo.fetchAdminReports(),
        moderationRepo.fetchAllProfiles(),
        Triple(
            moderationRepo.fetchBans(),
            moderationRepo.fetchAdmins(),
            moderationRepo.fetchAuditLogs()
        )
    )

    fun adminResolveReport(reportId: String, status: String, note: String) {
        viewModelScope.launch {
            moderationRepo.updateReportStatus(reportId, status, uid, email, note)
                .onSuccess { _state.update { it.copy(toastMessage = "Report marked $status") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun adminToggleBan(targetUid: String, displayName: String, ban: Boolean, reason: String) {
        viewModelScope.launch {
            moderationRepo.setUserBan(targetUid, displayName, ban, reason, uid, email)
                .onSuccess { _state.update { it.copy(toastMessage = if (ban) "User suspended" else "Ban lifted") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }

    fun adminGrantModerator(targetUid: String, targetEmail: String, targetName: String) {
        viewModelScope.launch {
            moderationRepo.grantAdminRole(targetUid, targetEmail, targetName, uid, email)
                .onSuccess { _state.update { it.copy(toastMessage = "Moderator access granted") } }
                .onFailure { err -> _state.update { it.copy(errorMessage = err.localizedMessage) } }
        }
    }
}
