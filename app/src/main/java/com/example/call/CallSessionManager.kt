package com.example.call

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.data.KnectRepository
import com.example.model.PublicProfile
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.PeerConnection
import org.webrtc.VideoTrack
import java.util.UUID

class CallSessionManager private constructor(private val appContext: Context) {

    companion object {
        private const val TAG = "CallSessionManager"
        @Volatile
        private var instance: CallSessionManager? = null

        fun getInstance(context: Context): CallSessionManager {
            return instance ?: synchronized(this) {
                instance ?: CallSessionManager(context.applicationContext).also { instance = it }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val signalingRepo = CallSignalingRepository(appContext)
    private val knectRepo = KnectRepository(appContext)

    private val _uiState = MutableStateFlow(ActiveCallUiState())
    val uiState: StateFlow<ActiveCallUiState> = _uiState.asStateFlow()

    private var rtcController: WebRtcCallController? = null
    private var incomingListenerJob: Job? = null
    private var activeCallListenerJob: Job? = null
    private var candidateListenerJob: Job? = null
    private var durationTickerJob: Job? = null
    private var reconnectWatchdogJob: Job? = null

    private var boundUid: String? = null
    private var activeSessionDoc: CallSessionDoc? = null
    private val seenRemoteCandidateIds = HashSet<String>()
    private var appliedAnswerSdp: String = ""
    private var appliedOfferEpoch: Int = -1
    private var appliedOfferSdp: String = ""
    private var connectedWallClock: Long? = null
    private var isAppInForeground = true
    private var hasLoggedTerminalChatEvent = false

    val localVideoTrackFlow: MutableStateFlow<VideoTrack?> = MutableStateFlow(null)
    val remoteVideoTrackFlow: MutableStateFlow<VideoTrack?> = MutableStateFlow(null)

    fun getEglBaseContext(): EglBase.Context? = rtcController?.eglBase?.eglBaseContext

    fun connectedWallClockMs(): Long? = connectedWallClock

    fun bindUser(uid: String) {
        if (boundUid == uid && incomingListenerJob?.isActive == true) return
        if (boundUid != null && boundUid != uid) {
            unbindUser()
        }
        boundUid = uid
        incomingListenerJob?.cancel()
        incomingListenerJob = scope.launch {
            signalingRepo.observeMyCalls(uid)
                .catch { Log.w(TAG, "Incoming calls flow error: ${it.localizedMessage}") }
                .collect { calls ->
                    val currentId = _uiState.value.callId
                    val newestIncoming = calls.firstOrNull {
                        !it.status.isTerminal &&
                            it.calleeUid == uid &&
                            it.status == CallStatus.RINGING
                    }
                    if (currentId == null && newestIncoming != null) {
                        handleIncomingRingingSession(uid, newestIncoming)
                    } else if (currentId != null) {
                        val matching = calls.firstOrNull { it.callId == currentId }
                        if (matching != null) {
                            onRemoteSessionSnapshot(uid, matching)
                        }
                    }
                }
        }
    }

    fun unbindUser() {
        incomingListenerJob?.cancel()
        incomingListenerJob = null
        boundUid = null
        if (_uiState.value.hasLiveCall) {
            endActiveCall("signed_out")
        } else {
            resetLocalCallState()
        }
    }

    fun startOutgoingCall(
        me: PublicProfile,
        peer: PublicProfile,
        mode: CallMode,
        cameraGranted: Boolean
    ) {
        val current = _uiState.value
        if (current.hasLiveCall) {
            // Prevent duplicate call sessions — reopen existing call if targeting same peer or notify user
            _uiState.update {
                it.copy(
                    isScreenMinimized = false,
                    statusNote = if (it.peerUid == peer.uid) {
                        "Restored active call with ${it.peerName}"
                    } else {
                        "Already on a call with ${it.peerName}. End it before starting a new call."
                    }
                )
            }
            return
        }

        val effectiveMode = if (mode == CallMode.VIDEO && !cameraGranted) CallMode.AUDIO else mode
        val callId = "call_${me.uid.take(8)}_${peer.uid.take(8)}_${UUID.randomUUID().toString().take(8)}"

        prepareController(
            enableAudio = true,
            enableVideo = effectiveMode == CallMode.VIDEO,
            speakerOn = effectiveMode == CallMode.VIDEO
        )

        hasLoggedTerminalChatEvent = false
        appliedAnswerSdp = ""
        appliedOfferEpoch = 0
        appliedOfferSdp = ""
        seenRemoteCandidateIds.clear()
        connectedWallClock = null

        _uiState.value = ActiveCallUiState(
            callId = callId,
            isIncoming = false,
            isCaller = true,
            mode = effectiveMode,
            status = CallStatus.RINGING,
            myUid = me.uid,
            peerUid = peer.uid,
            peerName = peer.displayName.ifBlank { "Member" },
            peerPhoto = peer.photoUrl,
            isMuted = false,
            isSpeakerOn = effectiveMode == CallMode.VIDEO,
            isLocalVideoEnabled = effectiveMode == CallMode.VIDEO,
            isFrontCamera = true,
            isScreenMinimized = false,
            statusNote = "Calling ${peer.displayName}…"
        )
        syncForegroundServiceNotification()

        scope.launch {
            val offerResult = rtcController?.createOffer(iceRestart = false)
                ?: Result.failure(IllegalStateException("WebRTC unavailable"))
            val offerSdp = offerResult.getOrNull()
            if (offerSdp == null) {
                failAndTeardown("Could not start call media: ${offerResult.exceptionOrNull()?.localizedMessage ?: "error"}")
                return@launch
            }
            appliedOfferSdp = offerSdp
            signalingRepo.createOutgoingCall(
                callId = callId,
                me = me,
                peer = peer,
                mode = effectiveMode,
                offerSdp = offerSdp,
                localVideoEnabled = effectiveMode == CallMode.VIDEO
            ).onSuccess { doc ->
                activeSessionDoc = doc
                attachCallObservers(callId, me.uid)
            }.onFailure { err ->
                failAndTeardown("Call signaling failed: ${err.localizedMessage ?: "retry"}")
            }
        }
    }

    private fun handleIncomingRingingSession(myUid: String, doc: CallSessionDoc) {
        if (_uiState.value.hasLiveCall) return
        activeSessionDoc = doc
        hasLoggedTerminalChatEvent = false
        appliedAnswerSdp = ""
        appliedOfferEpoch = -1
        appliedOfferSdp = ""
        seenRemoteCandidateIds.clear()
        connectedWallClock = null

        _uiState.value = ActiveCallUiState(
            callId = doc.callId,
            isIncoming = true,
            isCaller = false,
            mode = doc.mode,
            status = CallStatus.RINGING,
            myUid = myUid,
            peerUid = doc.peerUidFor(myUid),
            peerName = doc.peerNameFor(myUid),
            peerPhoto = doc.peerPhotoFor(myUid),
            isMuted = false,
            isSpeakerOn = doc.mode == CallMode.VIDEO,
            isLocalVideoEnabled = doc.mode == CallMode.VIDEO,
            isPeerMuted = doc.isPeerMuted(myUid),
            isPeerVideoEnabled = doc.isPeerVideoEnabled(myUid),
            isScreenMinimized = false
        )
        attachCallObservers(doc.callId, myUid)
        syncForegroundServiceNotification()
    }

    fun acceptIncomingCall(cameraGranted: Boolean) {
        val doc = activeSessionDoc ?: return
        val current = _uiState.value
        if (current.callId != doc.callId || !current.isIncoming) return
        if (current.status != CallStatus.RINGING) {
            // Already accepted — avoid restarting or re-requesting mic!
            restoreCallScreen()
            return
        }

        val useVideo = current.mode == CallMode.VIDEO && cameraGranted
        val effectiveMode = if (current.mode == CallMode.VIDEO && !cameraGranted) CallMode.AUDIO else current.mode
        prepareController(
            enableAudio = true,
            enableVideo = useVideo,
            speakerOn = effectiveMode == CallMode.VIDEO
        )
        _uiState.update {
            it.copy(
                mode = effectiveMode,
                status = CallStatus.CONNECTING,
                isLocalVideoEnabled = useVideo,
                isSpeakerOn = effectiveMode == CallMode.VIDEO,
                isScreenMinimized = false,
                statusNote = "Connecting…"
            )
        }
        syncForegroundServiceNotification()

        scope.launch {
            val offerSdp = doc.offerSdp
            if (offerSdp.isBlank()) {
                failAndTeardown("Missing call offer from peer")
                return@launch
            }
            appliedOfferEpoch = doc.iceEpoch
            appliedOfferSdp = offerSdp
            val answerRes = rtcController?.applyOfferAndCreateAnswer(offerSdp)
                ?: Result.failure(IllegalStateException("WebRTC unavailable"))
            val answerSdp = answerRes.getOrNull()
            if (answerSdp == null) {
                failAndTeardown("Failed to answer call: ${answerRes.exceptionOrNull()?.localizedMessage ?: "error"}")
                return@launch
            }
            appliedAnswerSdp = answerSdp
            signalingRepo.acceptIncomingCall(doc.callId, answerSdp, useVideo)
                .onFailure { err ->
                    failAndTeardown("Could not send answer: ${err.localizedMessage}")
                }
        }
    }

    fun declineIncomingCall() {
        val callId = _uiState.value.callId ?: return
        val doc = activeSessionDoc
        scope.launch {
            signalingRepo.updateCallStatus(callId, CallStatus.DECLINED, "declined")
            logTerminalCallMessage(doc, CallStatus.DECLINED, 0L)
            resetLocalCallState()
        }
    }

    fun endActiveCall(reason: String = "ended") {
        val current = _uiState.value
        val callId = current.callId ?: run {
            ActiveCallForegroundService.stop(appContext)
            return
        }
        val doc = activeSessionDoc
        val duration = current.durationSec
        val targetStatus = if (current.status == CallStatus.RINGING && current.isCaller) {
            CallStatus.MISSED
        } else {
            CallStatus.ENDED
        }
        scope.launch {
            signalingRepo.updateCallStatus(callId, targetStatus, reason)
            logTerminalCallMessage(doc, targetStatus, duration)
            resetLocalCallState()
        }
    }

    fun restoreCallScreen() {
        if (!_uiState.value.hasLiveCall) return
        _uiState.update { it.copy(isScreenMinimized = false, errorNotice = null) }
    }

    fun minimizeCallInApp() {
        if (!_uiState.value.hasLiveCall) return
        _uiState.update { it.copy(isScreenMinimized = true) }
    }

    fun setPipMode(inPip: Boolean) {
        if (!_uiState.value.hasLiveCall) return
        _uiState.update { it.copy(isInPipMode = inPip, isScreenMinimized = false) }
        if (inPip && _uiState.value.isLocalVideoEnabled) {
            rtcController?.startCameraCapture()
            _uiState.update { it.copy(isCameraPausedInBackground = false) }
            syncForegroundServiceNotification()
        }
    }

    fun onHostActivityStopped(isChangingConfigurations: Boolean, isInPip: Boolean) {
        if (isChangingConfigurations || isInPip) return
        isAppInForeground = false
        val current = _uiState.value
        if (!current.hasLiveCall) return
        // CRITICAL: Never close PeerConnection or stop AudioTrack when going to background!
        // Only adapt camera hardware frames if video is active outside PiP.
        if (current.mode == CallMode.VIDEO && current.isLocalVideoEnabled) {
            rtcController?.pauseCameraCaptureForBackground()
            _uiState.update {
                it.copy(
                    isCameraPausedInBackground = true,
                    statusNote = "Camera paused in background · Audio active"
                )
            }
            syncForegroundServiceNotification()
        }
    }

    fun onHostActivityStarted() {
        isAppInForeground = true
        val current = _uiState.value
        if (!current.hasLiveCall) return
        val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
            appContext,
            android.Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (!hasMic && current.status != CallStatus.RINGING) {
            _uiState.update {
                it.copy(
                    errorNotice = "Microphone permission was revoked in Android Settings. Grant Microphone access to transmit audio."
                )
            }
        }
        if (current.mode == CallMode.VIDEO && current.isLocalVideoEnabled && current.isCameraPausedInBackground) {
            val hasCam = androidx.core.content.ContextCompat.checkSelfPermission(
                appContext,
                android.Manifest.permission.CAMERA
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (hasCam) {
                rtcController?.startCameraCapture()
                _uiState.update {
                    it.copy(
                        isCameraPausedInBackground = false,
                        statusNote = if (current.status == CallStatus.ACTIVE) null else it.statusNote
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isLocalVideoEnabled = false,
                        isCameraPausedInBackground = false,
                        errorNotice = "Camera permission was revoked in Settings. Continuing audio-only."
                    )
                }
            }
            syncForegroundServiceNotification()
        }
    }

    fun toggleMute() {
        val current = _uiState.value
        if (!current.hasLiveCall) return
        val nextMuted = !current.isMuted
        rtcController?.setMuted(nextMuted)
        _uiState.update { it.copy(isMuted = nextMuted) }
        syncForegroundServiceNotification()
        val cid = current.callId ?: return
        scope.launch {
            signalingRepo.syncMediaFlags(cid, current.isCaller, nextMuted, current.isLocalVideoEnabled)
        }
    }

    fun toggleSpeaker() {
        val current = _uiState.value
        if (!current.hasLiveCall) return
        val nextSpeaker = !current.isSpeakerOn
        rtcController?.setSpeakerphone(nextSpeaker)
        _uiState.update { it.copy(isSpeakerOn = nextSpeaker) }
    }

    fun toggleLocalVideo(cameraGranted: Boolean) {
        val current = _uiState.value
        if (!current.hasLiveCall) return
        if (!current.isLocalVideoEnabled && !cameraGranted) {
            _uiState.update { it.copy(errorNotice = "Camera permission is required to enable video.") }
            return
        }
        val nextVideo = !current.isLocalVideoEnabled
        rtcController?.setLocalVideoEnabled(nextVideo)
        val nextMode = if (nextVideo) CallMode.VIDEO else current.mode
        _uiState.update {
            it.copy(
                mode = nextMode,
                isLocalVideoEnabled = nextVideo,
                isCameraPausedInBackground = false
            )
        }
        syncForegroundServiceNotification()
        val cid = current.callId ?: return
        scope.launch {
            signalingRepo.syncMediaFlags(cid, current.isCaller, current.isMuted, nextVideo)
        }
    }

    fun switchCamera() {
        rtcController?.switchCamera { front ->
            _uiState.update { it.copy(isFrontCamera = front) }
        }
    }

    fun triggerIceRestart() {
        val current = _uiState.value
        val doc = activeSessionDoc ?: return
        if (!current.hasLiveCall || !current.isCaller) return
        val cid = current.callId ?: return
        val nextEpoch = doc.iceEpoch + 1
        _uiState.update { it.copy(status = CallStatus.RECONNECTING, statusNote = "Reconnecting ICE…") }
        syncForegroundServiceNotification()
        scope.launch {
            rtcController?.createOffer(iceRestart = true)?.onSuccess { sdp ->
                appliedOfferEpoch = nextEpoch
                appliedOfferSdp = sdp
                signalingRepo.publishIceRestartOffer(cid, sdp, nextEpoch)
            }
        }
    }

    fun clearErrorNotice() {
        _uiState.update { it.copy(errorNotice = null) }
    }

    private fun prepareController(enableAudio: Boolean, enableVideo: Boolean, speakerOn: Boolean) {
        rtcController?.endSession()
        localVideoTrackFlow.value = null
        remoteVideoTrackFlow.value = null
        val controller = WebRtcCallController(appContext, object : WebRtcCallController.Callbacks {
            override fun onIceCandidateGenerated(candidate: IceCandidate) {
                val doc = activeSessionDoc ?: return
                val myUid = _uiState.value.myUid
                if (myUid.isBlank()) return
                scope.launch {
                    signalingRepo.sendIceCandidate(
                        callId = doc.callId,
                        participantUids = doc.participantUids,
                        senderUid = myUid,
                        sdpMid = candidate.sdpMid ?: "0",
                        sdpMLineIndex = candidate.sdpMLineIndex,
                        candidate = candidate.sdp,
                        epoch = doc.iceEpoch
                    )
                }
            }

            override fun onIceStateChanged(state: PeerConnection.IceConnectionState) {
                scope.launch { handleIceStateChange(state) }
            }

            override fun onConnectionStateChanged(state: PeerConnection.PeerConnectionState) {
                scope.launch {
                    if (state == PeerConnection.PeerConnectionState.CONNECTED) {
                        markCallActiveIfNeeded()
                    } else if (state == PeerConnection.PeerConnectionState.DISCONNECTED) {
                        handleTransientIceDisconnect()
                    }
                }
            }

            override fun onLocalVideoTrackChanged(track: VideoTrack?) {
                localVideoTrackFlow.value = track
            }

            override fun onRemoteVideoTrackChanged(track: VideoTrack?) {
                remoteVideoTrackFlow.value = track
            }

            override fun onNetworkChangedDuringCall() {
                scope.launch {
                    val cur = _uiState.value
                    if (cur.hasLiveCall && (cur.status == CallStatus.RECONNECTING || cur.iceConnectionState == "DISCONNECTED" || cur.iceConnectionState == "FAILED")) {
                        if (cur.isCaller) triggerIceRestart()
                    }
                }
            }

            override fun onAudioFocusLostTransiently(lost: Boolean) {
                scope.launch {
                    if (_uiState.value.hasLiveCall) {
                        _uiState.update {
                            it.copy(
                                statusNote = if (lost) "Audio focus interrupted by system" else null
                            )
                        }
                    }
                }
            }
        })
        rtcController = controller
        controller.startSession(enableAudio = enableAudio, enableVideo = enableVideo, speakerOn = speakerOn)
    }

    private fun attachCallObservers(callId: String, myUid: String) {
        activeCallListenerJob?.cancel()
        activeCallListenerJob = scope.launch {
            signalingRepo.observeCall(callId)
                .catch { Log.w(TAG, "Call doc flow error: ${it.localizedMessage}") }
                .collect { doc ->
                    if (doc != null) onRemoteSessionSnapshot(myUid, doc)
                }
        }
        candidateListenerJob?.cancel()
        candidateListenerJob = scope.launch {
            signalingRepo.observeCandidates(callId, myUid)
                .catch { Log.w(TAG, "Candidate flow error: ${it.localizedMessage}") }
                .collect { list ->
                    list.forEach { cand ->
                        if (cand.senderUid != myUid && seenRemoteCandidateIds.add(cand.id)) {
                            rtcController?.addRemoteIceCandidate(
                                sdpMid = cand.sdpMid,
                                sdpMLineIndex = cand.sdpMLineIndex,
                                sdp = cand.candidate
                            )
                        }
                    }
                }
        }
    }

    private fun onRemoteSessionSnapshot(myUid: String, doc: CallSessionDoc) {
        activeSessionDoc = doc
        if (doc.status.isTerminal) {
            if (!hasLoggedTerminalChatEvent && doc.isCaller(myUid)) {
                logTerminalCallMessage(doc, doc.status, _uiState.value.durationSec)
            }
            resetLocalCallState(terminalReason = doc.status.raw)
            return
        }

        _uiState.update {
            it.copy(
                isPeerMuted = doc.isPeerMuted(myUid),
                isPeerVideoEnabled = doc.isPeerVideoEnabled(myUid)
            )
        }

        // Caller applies remote answer when callee accepts or after ICE restart
        if (doc.isCaller(myUid) && doc.answerSdp.isNotBlank() && doc.answerSdp != appliedAnswerSdp) {
            appliedAnswerSdp = doc.answerSdp
            scope.launch {
                rtcController?.applyRemoteAnswer(doc.answerSdp)
                _uiState.update { it.copy(status = CallStatus.CONNECTING, statusNote = "Connecting media…") }
                syncForegroundServiceNotification()
            }
        }

        // Callee handles ICE restart offer from caller
        if (!doc.isCaller(myUid) && doc.iceEpoch > appliedOfferEpoch && appliedOfferEpoch >= 0 && doc.offerSdp.isNotBlank() && doc.offerSdp != appliedOfferSdp) {
            appliedOfferEpoch = doc.iceEpoch
            appliedOfferSdp = doc.offerSdp
            appliedAnswerSdp = ""
            _uiState.update { it.copy(status = CallStatus.RECONNECTING, statusNote = "Reconnecting peer…") }
            scope.launch {
                rtcController?.applyOfferAndCreateAnswer(doc.offerSdp)?.onSuccess { ans ->
                    appliedAnswerSdp = ans
                    signalingRepo.publishIceRestartAnswer(doc.callId, ans)
                }
            }
        }
    }

    private fun handleIceStateChange(state: PeerConnection.IceConnectionState) {
        _uiState.update { it.copy(iceConnectionState = state.name) }
        when (state) {
            PeerConnection.IceConnectionState.CONNECTED,
            PeerConnection.IceConnectionState.COMPLETED -> {
                reconnectWatchdogJob?.cancel()
                markCallActiveIfNeeded()
            }
            PeerConnection.IceConnectionState.DISCONNECTED -> {
                handleTransientIceDisconnect()
            }
            PeerConnection.IceConnectionState.FAILED -> {
                if (_uiState.value.isCaller) {
                    triggerIceRestart()
                } else {
                    _uiState.update {
                        it.copy(
                            status = CallStatus.RECONNECTING,
                            statusNote = "Connection lost — waiting for ICE recovery…"
                        )
                    }
                    syncForegroundServiceNotification()
                }
            }
            else -> {}
        }
    }

    private fun markCallActiveIfNeeded() {
        val current = _uiState.value
        if (!current.hasLiveCall) return
        if (connectedWallClock == null) {
            connectedWallClock = System.currentTimeMillis()
            startDurationTicker()
        }
        if (current.status != CallStatus.ACTIVE) {
            _uiState.update {
                it.copy(
                    status = CallStatus.ACTIVE,
                    connectedAtElapsedMs = SystemClock.elapsedRealtime(),
                    statusNote = if (it.isCameraPausedInBackground) "Camera paused in background · Audio active" else null
                )
            }
            syncForegroundServiceNotification()
            val cid = current.callId ?: return
            if (current.isCaller) {
                scope.launch { signalingRepo.updateCallStatus(cid, CallStatus.ACTIVE) }
            }
        }
    }

    private fun handleTransientIceDisconnect() {
        val current = _uiState.value
        if (!current.hasLiveCall) return
        _uiState.update {
            it.copy(
                status = CallStatus.RECONNECTING,
                statusNote = "Reconnecting call audio & ICE…"
            )
        }
        syncForegroundServiceNotification()
        reconnectWatchdogJob?.cancel()
        reconnectWatchdogJob = scope.launch {
            delay(3500L)
            val after = _uiState.value
            if (after.hasLiveCall && after.status == CallStatus.RECONNECTING && after.isCaller) {
                triggerIceRestart()
            }
        }
    }

    private fun startDurationTicker() {
        durationTickerJob?.cancel()
        val baseElapsed = SystemClock.elapsedRealtime()
        durationTickerJob = scope.launch {
            while (isActive && _uiState.value.hasLiveCall) {
                val secs = ((SystemClock.elapsedRealtime() - baseElapsed) / 1000L).coerceAtLeast(0L)
                _uiState.update { it.copy(durationSec = secs) }
                delay(1000L)
            }
        }
    }

    private fun logTerminalCallMessage(doc: CallSessionDoc?, status: CallStatus, durationSec: Long) {
        if (hasLoggedTerminalChatEvent || doc == null) return
        val myUid = _uiState.value.myUid
        if (myUid.isBlank() || doc.peerUidFor(myUid).isBlank()) return
        hasLoggedTerminalChatEvent = true
        val label = when (status) {
            CallStatus.DECLINED -> "Declined ${doc.mode.raw} call"
            CallStatus.MISSED -> "Missed ${doc.mode.raw} call"
            else -> if (durationSec > 0L) {
                val mm = durationSec / 60
                val ss = durationSec % 60
                "${doc.mode.raw.replaceFirstChar { it.uppercase() }} call · %02d:%02d".format(mm, ss)
            } else {
                "Ended ${doc.mode.raw} call"
            }
        }
        scope.launch {
            knectRepo.sendMessage(
                myUid = myUid,
                otherUid = doc.peerUidFor(myUid),
                text = label,
                callEvent = "${doc.mode.raw}|${status.raw}|$durationSec|$myUid"
            )
        }
    }

    private fun syncForegroundServiceNotification() {
        ActiveCallForegroundService.syncNotification(
            context = appContext,
            state = _uiState.value,
            connectedWallClockMs = connectedWallClock
        )
    }

    private fun failAndTeardown(message: String) {
        val cid = _uiState.value.callId
        if (cid != null) {
            scope.launch { signalingRepo.updateCallStatus(cid, CallStatus.ENDED, "error") }
        }
        resetLocalCallState(error = message)
    }

    private fun resetLocalCallState(terminalReason: String = "", error: String? = null) {
        activeCallListenerJob?.cancel()
        activeCallListenerJob = null
        candidateListenerJob?.cancel()
        candidateListenerJob = null
        durationTickerJob?.cancel()
        durationTickerJob = null
        reconnectWatchdogJob?.cancel()
        reconnectWatchdogJob = null

        rtcController?.endSession()
        localVideoTrackFlow.value = null
        remoteVideoTrackFlow.value = null
        activeSessionDoc = null
        seenRemoteCandidateIds.clear()
        appliedAnswerSdp = ""
        appliedOfferEpoch = -1
        appliedOfferSdp = ""
        connectedWallClock = null
        ActiveCallForegroundService.stop(appContext)

        _uiState.value = ActiveCallUiState(
            myUid = boundUid ?: "",
            status = CallStatus.ENDED,
            endReason = terminalReason,
            errorNotice = error
        )
    }
}
