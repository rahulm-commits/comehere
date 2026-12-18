package com.example.model

import com.google.firebase.Timestamp

enum class MainTab {
    SWIPE, CHAT, REACTIONS, FRIENDS, LIVE
}

enum class SocialPlatform(val raw: String) {
    INSTAGRAM("instagram"),
    SNAPCHAT("snapchat"),
    NONE("none");

    companion object {
        fun fromRaw(raw: String?): SocialPlatform = when (raw) {
            "instagram" -> INSTAGRAM
            "snapchat" -> SNAPCHAT
            else -> NONE
        }
    }
}

data class UserPrivate(
    val uid: String = "",
    val email: String = "",
    val coins: Int = 150,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class PublicProfile(
    val uid: String = "",
    val displayName: String = "",
    val username: String = "",
    val age: Int = 20,
    val location: String = "",
    val bio: String = "",
    val socialHandle: String = "",
    val socialPlatform: String = "none",
    val photoUrl: String = "",
    val photos: List<String> = emptyList(),
    val videoUrl: String? = null,
    val interests: List<String> = emptyList(),
    val isDiscoverable: Boolean = true,
    val isBoosted: Boolean = false,
    val lastSeenAt: Timestamp? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
    val isStarter: Boolean = false
)

data class SwipeRecord(
    val id: String = "",
    val fromUid: String = "",
    val toUid: String = "",
    val direction: String = "like",
    val createdAt: Timestamp? = null
)

data class ReactionRecord(
    val id: String = "",
    val fromUid: String = "",
    val fromName: String = "",
    val fromPhoto: String = "",
    val toUid: String = "",
    val targetPhotoUrl: String = "",
    val kind: String = "photo_reaction", // message | photo_reaction | added_you | social_share
    val message: String = "",
    val emoji: String = "",
    val revealed: Boolean = false,
    val status: String = "pending", // pending | accepted | dismissed
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class FriendshipRecord(
    val id: String = "",
    val participants: List<String> = emptyList(),
    val requesterId: String = "",
    val recipientId: String = "",
    val status: String = "pending", // pending | accepted | declined
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class ConversationRecord(
    val id: String = "",
    val participants: List<String> = emptyList(),
    val lastMessage: String = "",
    val lastSenderId: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
    val lastMessageDeliveredAt: Timestamp? = null,
    val lastMessageSeenAt: Timestamp? = null,
    val hiddenForUids: List<String> = emptyList(),
    val clearedAtByUid: Map<String, Timestamp> = emptyMap()
)

data class MessageRecord(
    val id: String = "",
    val conversationId: String = "",
    val participants: List<String> = emptyList(),
    val senderId: String = "",
    val text: String = "",
    val mediaUrl: String = "",
    val clientSentAt: Long? = null,
    val createdAt: Timestamp? = null,
    val deliveredAt: Timestamp? = null,
    val seenAt: Timestamp? = null,
    val editedAt: Timestamp? = null,
    val deletedForEveryone: Boolean = false,
    val deletedAt: Timestamp? = null,
    val deletedByUid: String = "",
    val deletedByAdmin: Boolean = false,
    val archivedText: String = "",
    val archivedMediaUrl: String = "",
    val hiddenForUids: List<String> = emptyList(),
    val replyPreview: String? = null,
    val isForwarded: Boolean = false,
    val callEvent: String? = null,
    val isSticker: Boolean = false,
    val stickerName: String? = null,
    val stickerAudioUrl: String? = null,
    val reactions: Map<String, String> = emptyMap()
)

data class StickerRecord(
    val id: String = "",
    val ownerUid: String = "",
    val name: String = "",
    val packName: String = "",
    val imageUrl: String = "",
    val audioUrl: String = "",
    val isFavorite: Boolean = false,
    val lastUsedMs: Long = 0L,
    val source: String = "saved",
    val tags: List<String> = emptyList(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class MessageAccessGrantRecord(
    val id: String = "",
    val ownerUid: String = "",
    val viewerUid: String = "",
    val status: String = "pending", // pending | granted | declined | revoked
    val note: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
    val grantedAt: Timestamp? = null,
    val revokedAt: Timestamp? = null
)

data class AdminRoleDoc(
    val uid: String = "",
    val email: String = "",
    val displayName: String = "",
    val grantedByUid: String = "",
    val createdAt: Timestamp? = null
)

data class ModerationBanDoc(
    val uid: String = "",
    val displayName: String = "",
    val reason: String = "",
    val status: String = "active", // banned | active
    val bannedByUid: String = "",
    val bannedByEmail: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class ModerationReportDoc(
    val id: String = "",
    val reporterUid: String = "",
    val targetUid: String = "",
    val category: String = "profile", // chat | live | reaction | profile | carrom
    val contextId: String = "",
    val contextSummary: String = "",
    val reason: String = "",
    val status: String = "open", // open | resolved | dismissed
    val reviewedByUid: String = "",
    val resolutionNote: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

data class ModerationLogDoc(
    val id: String = "",
    val adminUid: String = "",
    val adminEmail: String = "",
    val action: String = "",
    val targetType: String = "report",
    val targetId: String = "",
    val details: String = "",
    val createdAt: Timestamp? = null
)

data class LiveRoomLocal(
    val id: String,
    val title: String,
    val mode: String, // "video" | "audio" | "screen"
    val hostUid: String,
    val hostName: String,
    val hostPhoto: String,
    val participantCount: Int,
    val isPrivate: Boolean = false
)

sealed interface AppBootstrapState {
    data object Loading : AppBootstrapState
    data object SignedOut : AppBootstrapState
    data object NeedsOnboarding : AppBootstrapState
    data class Banned(val ban: ModerationBanDoc) : AppBootstrapState
    data class Ready(val uid: String) : AppBootstrapState
}
