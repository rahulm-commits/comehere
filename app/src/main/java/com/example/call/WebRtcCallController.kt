package com.example.call

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.PowerManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import org.webrtc.*
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

class WebRtcCallController(
    private val context: Context,
    private val callbacks: Callbacks
) {
    interface Callbacks {
        fun onIceCandidateGenerated(candidate: IceCandidate)
        fun onIceStateChanged(state: PeerConnection.IceConnectionState)
        fun onConnectionStateChanged(state: PeerConnection.PeerConnectionState)
        fun onLocalVideoTrackChanged(track: VideoTrack?)
        fun onRemoteVideoTrackChanged(track: VideoTrack?)
        fun onNetworkChangedDuringCall()
        fun onAudioFocusLostTransiently(lost: Boolean)
    }

    companion object {
        private const val TAG = "WebRtcCallController"
        private val factoryInitLock = Any()
        @Volatile
        private var isWebRtcInitialized = false
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    val eglBase: EglBase = EglBase.create()
    private var audioDeviceModule: JavaAudioDeviceModule? = null
    private var factory: PeerConnectionFactory? = null
    private var peerConnection: PeerConnection? = null

    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var cameraCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private val _localTrackFlow = MutableStateFlow<VideoTrack?>(null)
    val localTrackFlow: StateFlow<VideoTrack?> = _localTrackFlow.asStateFlow()

    private val _remoteTrackFlow = MutableStateFlow<VideoTrack?>(null)
    val remoteTrackFlow: StateFlow<VideoTrack?> = _remoteTrackFlow.asStateFlow()

    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val pendingIceCandidates = mutableListOf<IceCandidate>()
    private var remoteDescriptionApplied = false
    private var isCameraCapturing = false
    private var isFrontCamera = true
    private var isDisposed = AtomicBoolean(false)

    private val iceServers = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun1.l.google.com:19302").createIceServer(),
        PeerConnection.IceServer.builder("stun:stun2.l.google.com:19302").createIceServer()
    )

    private fun ensureFactory(): PeerConnectionFactory {
        factory?.let { return it }
        synchronized(factoryInitLock) {
            if (!isWebRtcInitialized) {
                PeerConnectionFactory.initialize(
                    PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                        .setEnableInternalTracer(false)
                        .createInitializationOptions()
                )
                isWebRtcInitialized = true
            }
        }
        val adm = JavaAudioDeviceModule.builder(context.applicationContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        audioDeviceModule = adm

        val encoderFactory = DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true)
        val decoderFactory = DefaultVideoDecoderFactory(eglBase.eglBaseContext)
        return PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setVideoEncoderFactory(encoderFactory)
            .setVideoDecoderFactory(decoderFactory)
            .createPeerConnectionFactory()
            .also { factory = it }
    }

    fun startSession(
        enableAudio: Boolean,
        enableVideo: Boolean,
        speakerOn: Boolean
    ) {
        isDisposed.set(false)
        remoteDescriptionApplied = false
        pendingIceCandidates.clear()

        acquireWakeLock()
        configureCallAudio(speakerOn)
        registerNetworkMonitor()

        val pcf = ensureFactory()
        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
            iceTransportsType = PeerConnection.IceTransportsType.ALL
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
        }

        val pc = pcf.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onSignalingChange(newState: PeerConnection.SignalingState?) {}

            override fun onIceConnectionChange(newState: PeerConnection.IceConnectionState?) {
                if (newState != null && !isDisposed.get()) {
                    callbacks.onIceStateChanged(newState)
                }
            }

            override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
                if (newState != null && !isDisposed.get()) {
                    callbacks.onConnectionStateChanged(newState)
                }
            }

            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(newState: PeerConnection.IceGatheringState?) {}

            override fun onIceCandidate(candidate: IceCandidate?) {
                if (candidate != null && !isDisposed.get()) {
                    callbacks.onIceCandidateGenerated(candidate)
                }
            }

            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}

            override fun onAddStream(stream: MediaStream?) {
                val track = stream?.videoTracks?.firstOrNull()
                if (track != null && !isDisposed.get()) {
                    _remoteTrackFlow.value = track
                    callbacks.onRemoteVideoTrackChanged(track)
                }
            }

            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(dc: DataChannel?) {}
            override fun onRenegotiationNeeded() {}

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack && !isDisposed.get()) {
                    _remoteTrackFlow.value = track
                    callbacks.onRemoteVideoTrackChanged(track)
                }
            }

            override fun onTrack(transceiver: RtpTransceiver?) {
                val track = transceiver?.receiver?.track()
                if (track is VideoTrack && !isDisposed.get()) {
                    _remoteTrackFlow.value = track
                    callbacks.onRemoteVideoTrackChanged(track)
                }
            }
        }) ?: throw IllegalStateException("Failed to initialize WebRTC PeerConnection")

        peerConnection = pc

        if (enableAudio) {
            val aConstraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("googEchoCancellation", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googAutoGainControl", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("googNoiseSuppression", "true"))
            }
            val aSource = pcf.createAudioSource(aConstraints)
            val aTrack = pcf.createAudioTrack("ARDAMSa0", aSource)
            aTrack.setEnabled(true)
            audioSource = aSource
            localAudioTrack = aTrack
            pc.addTrack(aTrack, listOf("ARDAMS"))
        }

        if (enableVideo) {
            attachCameraTrack(pcf, pc)
        }
    }

    private fun attachCameraTrack(pcf: PeerConnectionFactory, pc: PeerConnection) {
        val capturer = createCameraCapturer() ?: return
        cameraCapturer = capturer
        val helper = SurfaceTextureHelper.create("KnectCaptureThread", eglBase.eglBaseContext)
        surfaceTextureHelper = helper
        val vSource = pcf.createVideoSource(capturer.isScreencast)
        videoSource = vSource
        capturer.initialize(helper, context.applicationContext, vSource.capturerObserver)
        val vTrack = pcf.createVideoTrack("ARDAMSv0", vSource)
        vTrack.setEnabled(true)
        localVideoTrack = vTrack
        _localTrackFlow.value = vTrack
        callbacks.onLocalVideoTrackChanged(vTrack)
        pc.addTrack(vTrack, listOf("ARDAMS"))
        startCameraCapture()
    }

    private fun createCameraCapturer(): CameraVideoCapturer? {
        val enumerator = Camera2Enumerator(context.applicationContext)
        val names = enumerator.deviceNames
        val preferred = names.firstOrNull { enumerator.isFrontFacing(it) }
            ?: names.firstOrNull()
            ?: return null
        isFrontCamera = enumerator.isFrontFacing(preferred)
        return enumerator.createCapturer(preferred, null)
    }

    fun startCameraCapture() {
        val capturer = cameraCapturer ?: return
        if (isCameraCapturing) return
        executor.execute {
            runCatching {
                capturer.startCapture(720, 1280, 24)
                isCameraCapturing = true
                localVideoTrack?.setEnabled(true)
            }.onFailure {
                Log.w(TAG, "Unable to start camera capture: ${it.localizedMessage}")
            }
        }
    }

    fun pauseCameraCaptureForBackground() {
        val capturer = cameraCapturer ?: return
        if (!isCameraCapturing) return
        // Only stop camera hardware frames when backgrounded outside PiP; keep track & PeerConnection intact!
        executor.execute {
            runCatching {
                capturer.stopCapture()
                isCameraCapturing = false
            }.onFailure {
                Log.w(TAG, "Unable to pause camera capture: ${it.localizedMessage}")
            }
        }
    }

    fun setMuted(muted: Boolean) {
        localAudioTrack?.setEnabled(!muted)
    }

    fun setLocalVideoEnabled(enabled: Boolean) {
        val pc = peerConnection
        val pcf = factory
        if (enabled && localVideoTrack == null && pc != null && pcf != null) {
            attachCameraTrack(pcf, pc)
            return
        }
        localVideoTrack?.setEnabled(enabled)
        if (enabled) startCameraCapture() else pauseCameraCaptureForBackground()
    }

    fun switchCamera(onSwitched: (Boolean) -> Unit) {
        val capturer = cameraCapturer ?: return
        capturer.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
            override fun onCameraSwitchDone(front: Boolean) {
                isFrontCamera = front
                onSwitched(front)
            }

            override fun onCameraSwitchError(errorDescription: String?) {
                Log.w(TAG, "Camera switch failed: $errorDescription")
            }
        })
    }

    fun setSpeakerphone(enabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (enabled) {
                val speaker = audioManager.availableCommunicationDevices
                    .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (speaker != null) {
                    audioManager.setCommunicationDevice(speaker)
                }
            } else {
                val earpieceOrBt = audioManager.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                        it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                if (earpieceOrBt != null) {
                    audioManager.setCommunicationDevice(earpieceOrBt)
                } else {
                    audioManager.clearCommunicationDevice()
                }
            }
        } else {
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = enabled
        }
    }

    suspend fun createOffer(iceRestart: Boolean = false): Result<String> =
        suspendCancellableCoroutine { cont ->
            val pc = peerConnection
            if (pc == null) {
                cont.resume(Result.failure(IllegalStateException("PeerConnection unavailable")))
                return@suspendCancellableCoroutine
            }
            val constraints = MediaConstraints().apply {
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                if (iceRestart) {
                    mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true"))
                }
            }
            pc.createOffer(object : SdpObserver {
                override fun onCreateSuccess(sdp: SessionDescription?) {
                    if (sdp == null) {
                        if (cont.isActive) cont.resume(Result.failure(IllegalStateException("Empty offer SDP")))
                        return
                    }
                    pc.setLocalDescription(object : SdpObserver {
                        override fun onSetSuccess() {
                            if (cont.isActive) cont.resume(Result.success(sdp.description))
                        }

                        override fun onSetFailure(err: String?) {
                            if (cont.isActive) cont.resume(Result.failure(IllegalStateException(err ?: "setLocalDescription failed")))
                        }

                        override fun onCreateSuccess(p0: SessionDescription?) {}
                        override fun onCreateFailure(p0: String?) {}
                    }, sdp)
                }

                override fun onCreateFailure(err: String?) {
                    if (cont.isActive) cont.resume(Result.failure(IllegalStateException(err ?: "createOffer failed")))
                }

                override fun onSetSuccess() {}
                override fun onSetFailure(p0: String?) {}
            }, constraints)
        }

    suspend fun applyOfferAndCreateAnswer(offerSdp: String): Result<String> =
        suspendCancellableCoroutine { cont ->
            val pc = peerConnection
            if (pc == null) {
                cont.resume(Result.failure(IllegalStateException("PeerConnection unavailable")))
                return@suspendCancellableCoroutine
            }
            val remoteOffer = SessionDescription(SessionDescription.Type.OFFER, offerSdp)
            pc.setRemoteDescription(object : SdpObserver {
                override fun onSetSuccess() {
                    remoteDescriptionApplied = true
                    flushPendingIceCandidates()
                    val constraints = MediaConstraints().apply {
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
                        mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", "true"))
                    }
                    pc.createAnswer(object : SdpObserver {
                        override fun onCreateSuccess(answer: SessionDescription?) {
                            if (answer == null) {
                                if (cont.isActive) cont.resume(Result.failure(IllegalStateException("Empty answer SDP")))
                                return
                            }
                            pc.setLocalDescription(object : SdpObserver {
                                override fun onSetSuccess() {
                                    if (cont.isActive) cont.resume(Result.success(answer.description))
                                }

                                override fun onSetFailure(err: String?) {
                                    if (cont.isActive) cont.resume(Result.failure(IllegalStateException(err ?: "setLocalDescription failed")))
                                }

                                override fun onCreateSuccess(p0: SessionDescription?) {}
                                override fun onCreateFailure(p0: String?) {}
                            }, answer)
                        }

                        override fun onCreateFailure(err: String?) {
                            if (cont.isActive) cont.resume(Result.failure(IllegalStateException(err ?: "createAnswer failed")))
                        }

                        override fun onSetSuccess() {}
                        override fun onSetFailure(p0: String?) {}
                    }, constraints)
                }

                override fun onSetFailure(err: String?) {
                    if (cont.isActive) cont.resume(Result.failure(IllegalStateException(err ?: "setRemoteDescription offer failed")))
                }

                override fun onCreateSuccess(p0: SessionDescription?) {}
                override fun onCreateFailure(p0: String?) {}
            }, remoteOffer)
        }

    suspend fun applyRemoteAnswer(answerSdp: String): Result<Unit> =
        suspendCancellableCoroutine { cont ->
            val pc = peerConnection
            if (pc == null) {
                cont.resume(Result.failure(IllegalStateException("PeerConnection unavailable")))
                return@suspendCancellableCoroutine
            }
            val remoteAnswer = SessionDescription(SessionDescription.Type.ANSWER, answerSdp)
            pc.setRemoteDescription(object : SdpObserver {
                override fun onSetSuccess() {
                    remoteDescriptionApplied = true
                    flushPendingIceCandidates()
                    if (cont.isActive) cont.resume(Result.success(Unit))
                }

                override fun onSetFailure(err: String?) {
                    if (cont.isActive) cont.resume(Result.failure(IllegalStateException(err ?: "setRemoteDescription answer failed")))
                }

                override fun onCreateSuccess(p0: SessionDescription?) {}
                override fun onCreateFailure(p0: String?) {}
            }, remoteAnswer)
        }

    fun addRemoteIceCandidate(sdpMid: String, sdpMLineIndex: Int, sdp: String) {
        val candidate = IceCandidate(sdpMid, sdpMLineIndex, sdp)
        if (!remoteDescriptionApplied || peerConnection == null) {
            pendingIceCandidates.add(candidate)
        } else {
            peerConnection?.addIceCandidate(candidate)
        }
    }

    private fun flushPendingIceCandidates() {
        val pc = peerConnection ?: return
        val copy = pendingIceCandidates.toList()
        pendingIceCandidates.clear()
        copy.forEach { pc.addIceCandidate(it) }
    }

    private fun configureCallAudio(speakerOn: Boolean) {
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        setSpeakerphone(speakerOn)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener { change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                    AudioManager.AUDIOFOCUS_LOSS -> callbacks.onAudioFocusLostTransiently(true)
                    AudioManager.AUDIOFOCUS_GAIN -> callbacks.onAudioFocusLostTransiently(false)
                }
            }
            .build()
        audioFocusRequest = req
        audioManager.requestAudioFocus(req)
    }

    private fun releaseCallAudio() {
        runCatching {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = AudioManager.MODE_NORMAL
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val lock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "knect:ActiveCallWakeLock"
        )
        lock.setReferenceCounted(false)
        lock.acquire(4 * 60 * 60 * 1000L)
        wakeLock = lock
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
            wakeLock = null
        }
    }

    private fun registerNetworkMonitor() {
        if (networkCallback != null) return
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!isDisposed.get()) callbacks.onNetworkChangedDuringCall()
            }

            override fun onLost(network: Network) {
                if (!isDisposed.get()) callbacks.onNetworkChangedDuringCall()
            }
        }
        networkCallback = cb
        runCatching { connectivityManager.registerNetworkCallback(request, cb) }
    }

    private fun unregisterNetworkMonitor() {
        networkCallback?.let { cb ->
            runCatching { connectivityManager.unregisterNetworkCallback(cb) }
        }
        networkCallback = null
    }

    fun endSession() {
        if (!isDisposed.compareAndSet(false, true)) return
        unregisterNetworkMonitor()
        _localTrackFlow.value = null
        _remoteTrackFlow.value = null
        pendingIceCandidates.clear()
        remoteDescriptionApplied = false

        val oldCapturer = cameraCapturer
        val oldWasCapturing = isCameraCapturing
        cameraCapturer = null
        isCameraCapturing = false

        val oldHelper = surfaceTextureHelper
        surfaceTextureHelper = null

        val oldVideoTrack = localVideoTrack
        localVideoTrack = null

        val oldVideoSource = videoSource
        videoSource = null

        val oldAudioTrack = localAudioTrack
        localAudioTrack = null

        val oldAudioSource = audioSource
        audioSource = null

        val oldPc = peerConnection
        peerConnection = null

        executor.execute {
            runCatching {
                if (oldWasCapturing) oldCapturer?.stopCapture()
            }
            runCatching { oldCapturer?.dispose() }
            runCatching { oldHelper?.dispose() }
            runCatching { oldVideoTrack?.dispose() }
            runCatching { oldVideoSource?.dispose() }
            runCatching { oldAudioTrack?.dispose() }
            runCatching { oldAudioSource?.dispose() }
            runCatching { oldPc?.close() }
            runCatching { oldPc?.dispose() }
        }

        releaseCallAudio()
        releaseWakeLock()
    }

    fun releaseAll() {
        endSession()
        executor.execute {
            runCatching { audioDeviceModule?.release() }
            audioDeviceModule = null
            runCatching { factory?.dispose() }
            factory = null
            runCatching { eglBase.release() }
        }
        executor.shutdown()
    }
}
