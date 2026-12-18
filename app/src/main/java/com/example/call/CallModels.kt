package com.example.call

import com.google.firebase.Timestamp

enum class CallMode(val raw: String) {
    AUDIO("audio"),
    VIDEO("video");

    companion object {
        fun fromRaw(raw: String?): CallMode = when (raw) {
            "video" -> VIDEO
            else -> AUDIO
        }
    }
}

enum class CallStatus(val raw: String) {
    RINGING("ringing"),
    CONNECTING("connecting"),
    ACTIVE("active"),
    RECONNECTING("reconnecting"),
    ENDED("ended"),
    DECLINED("declined"),
    MISSED("missed");

    val isTerminal: Boolean
        get() = this == ENDED || this == DECLINED || this == MISSED

    companion object {
        fun fromRaw(raw: String?): CallStatus =
            entries.firstOrNull { it.raw == raw } ?: ENDED
    }
}

data class CallSessionDoc(
    val callId: String = "",
    val callerUid: String = "",
    val callerName: String = "",
    val callerPhoto: String = "",
    val calleeUid: String = "",
    val calleeName: String = "",
    val calleePhoto: String = "",
    val participantUids: List<String> = emptyList(),
    val mode: CallMode = CallMode.AUDIO,
    val status: CallStatus = CallStatus.RINGING,
    val offerSdp: String = "",
    val answerSdp: String = "",
    val callerMuted: Boolean = false,
    val calleeMuted: Boolean = false,
    val callerVideoEnabled: Boolean = false,
    val calleeVideoEnabled: Boolean = false,
    val iceEpoch: Int = 0,
    val endReason: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun peerUidFor(myUid: String): String =
        if (callerUid == myUid) calleeUid else callerUid

    fun peerNameFor(myUid: String): String =
        if (callerUid == myUid) calleeName else callerName

    fun peerPhotoFor(myUid: String): String =
        if (callerUid == myUid) calleePhoto else callerPhoto

    fun isCaller(myUid: String): Boolean = callerUid == myUid

    fun isPeerMuted(myUid: String): Boolean =
        if (callerUid == myUid) calleeMuted else callerMuted

    fun isPeerVideoEnabled(myUid: String): Boolean =
        if (callerUid == myUid) calleeVideoEnabled else callerVideoEnabled
}

data class CallIceCandidateDoc(
    val id: String = "",
    val callId: String = "",
    val participantUids: List<String> = emptyList(),
    val senderUid: String = "",
    val sdpMid: String = "",
    val sdpMLineIndex: Int = 0,
    val candidate: String = "",
    val epoch: Int = 0,
    val createdAt: Timestamp? = null
)

data class ActiveCallUiState(
    val callId: String? = null,
    val isIncoming: Boolean = false,
    val isCaller: Boolean = false,
    val mode: CallMode = CallMode.AUDIO,
    val status: CallStatus = CallStatus.ENDED,
    val myUid: String = "",
    val peerUid: String = "",
    val peerName: String = "",
    val peerPhoto: String = "",
    val isMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isLocalVideoEnabled: Boolean = false,
    val isFrontCamera: Boolean = true,
    val isPeerMuted: Boolean = false,
    val isPeerVideoEnabled: Boolean = false,
    val isCameraPausedInBackground: Boolean = false,
    val isScreenMinimized: Boolean = false,
    val isInPipMode: Boolean = false,
    val connectedAtElapsedMs: Long? = null,
    val durationSec: Long = 0L,
    val iceConnectionState: String = "NEW",
    val statusNote: String? = null,
    val errorNotice: String? = null,
    val endReason: String = ""
) {
    val hasLiveCall: Boolean
        get() = callId != null && !status.isTerminal
}

enum class RuntimeHostEnvironment {
    NATIVE_ANDROID_SERVICE
}
