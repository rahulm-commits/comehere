package com.example

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.call.*
import com.example.data.*
import com.example.model.MainTab
import com.example.model.PlatoGameType
import com.example.model.PublicProfile
import com.example.ui.MainViewModel
import com.example.ui.components.KnectTopBar
import com.example.ui.games.CarromBoardDialog
import com.example.ui.games.CarromHubDialog
import com.example.ui.games.PlatoGameDialog
import com.example.ui.modals.*
import com.example.ui.screens.*
import com.example.ui.theme.*
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        private const val ACTION_PIP_TOGGLE_MUTE = "com.example.call.PIP_TOGGLE_MUTE"
        private const val ACTION_PIP_END_CALL = "com.example.call.PIP_END_CALL"
    }

    private var autoAnswerSignal by mutableIntStateOf(0)

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val manager = CallSessionManager.getInstance(applicationContext)
            when (intent?.action) {
                ACTION_PIP_TOGGLE_MUTE -> manager.toggleMute()
                ACTION_PIP_END_CALL -> manager.endActiveCall("ended")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerPipReceiver()
        handleIncomingCallIntent(intent)
        setContent {
            KnectTheme {
                KnectRootApp(
                    autoAnswerSignal = autoAnswerSignal,
                    supportsPip = supportsPictureInPicture(),
                    onUpdatePipParams = { state -> updateCallPipParams(state) },
                    onEnterPip = { enterCallPip(CallSessionManager.getInstance(applicationContext).uiState.value) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingCallIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        CallSessionManager.getInstance(applicationContext).onHostActivityStarted()
    }

    override fun onStop() {
        super.onStop()
        val inPip = isInPictureInPictureMode
        CallSessionManager.getInstance(applicationContext)
            .onHostActivityStopped(isChangingConfigurations = isChangingConfigurations, isInPip = inPip)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            val state = CallSessionManager.getInstance(applicationContext).uiState.value
            if (state.hasLiveCall && state.mode == CallMode.VIDEO && state.status != CallStatus.RINGING && !state.isScreenMinimized) {
                enterCallPip(state)
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: android.content.res.Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        CallSessionManager.getInstance(applicationContext).setPipMode(isInPictureInPictureMode)
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(pipActionReceiver) }
        super.onDestroy()
    }

    private fun registerPipReceiver() {
        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_TOGGLE_MUTE)
            addAction(ACTION_PIP_END_CALL)
        }
        ContextCompat.registerReceiver(
            this,
            pipActionReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    private fun handleIncomingCallIntent(intent: Intent?) {
        if (intent == null) return
        val manager = CallSessionManager.getInstance(applicationContext)
        if (intent.getBooleanExtra(ActiveCallForegroundService.EXTRA_OPEN_ACTIVE_CALL, false)) {
            manager.restoreCallScreen()
        }
        if (intent.getBooleanExtra(ActiveCallForegroundService.EXTRA_AUTO_ANSWER, false)) {
            intent.removeExtra(ActiveCallForegroundService.EXTRA_AUTO_ANSWER)
            autoAnswerSignal++
        }
    }

    private fun supportsPictureInPicture(): Boolean {
        return packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    private fun buildPipParams(state: ActiveCallUiState): PictureInPictureParams {
        val muteIntent = PendingIntent.getBroadcast(
            this,
            2001,
            Intent(ACTION_PIP_TOGGLE_MUTE).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hangupIntent = PendingIntent.getBroadcast(
            this,
            2002,
            Intent(ACTION_PIP_END_CALL).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val muteTitle = if (state.isMuted) getString(R.string.call_action_unmute) else getString(R.string.call_action_mute)
        val muteIcon = Icon.createWithResource(
            this,
            if (state.isMuted) android.R.drawable.ic_lock_silent_mode_off else android.R.drawable.ic_lock_silent_mode
        )
        val hangupIcon = Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel)

        val actions = listOf(
            RemoteAction(muteIcon, muteTitle, muteTitle, muteIntent),
            RemoteAction(hangupIcon, getString(R.string.call_action_hangup), getString(R.string.call_action_hangup), hangupIntent)
        )

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(9, 16))
            .setActions(actions)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val autoEnter = state.hasLiveCall &&
                state.mode == CallMode.VIDEO &&
                !state.status.isTerminal &&
                state.status != CallStatus.RINGING &&
                !state.isScreenMinimized
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun updateCallPipParams(state: ActiveCallUiState) {
        if (!supportsPictureInPicture()) return
        runCatching {
            setPictureInPictureParams(buildPipParams(state))
        }
    }

    private fun enterCallPip(state: ActiveCallUiState) {
        if (!supportsPictureInPicture() || !state.hasLiveCall) return
        runCatching {
            enterPictureInPictureMode(buildPipParams(state))
        }
    }
}

@Composable
private fun KnectRootApp(
    autoAnswerSignal: Int,
    supportsPip: Boolean,
    onUpdatePipParams: (ActiveCallUiState) -> Unit,
    onEnterPip: () -> Unit
) {
    val context = LocalContext.current
    val appContext = context.applicationContext

    val authRepo = remember { AuthRepository(appContext) }
    val knectRepo = remember { KnectRepository(appContext) }
    val carromRepo = remember { CarromRepository(knectRepo.db) }
    val moderationRepo = remember { ModerationRepository(knectRepo.db) }
    val callManager = remember { CallSessionManager.getInstance(appContext) }

    val currentUser by authRepo.authStateFlow.collectAsStateWithLifecycle(initialValue = authRepo.currentUser())
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val signedInUser = currentUser?.takeIf { it.isEmailVerified }

    LaunchedEffect(signedInUser?.uid) {
        val uid = signedInUser?.uid
        if (uid != null) {
            callManager.bindUser(uid)
        } else {
            callManager.unbindUser()
        }
    }

    if (signedInUser == null) {
        AuthLandingScreen(
            isSigningIn = isSigningIn,
            errorMessage = authError,
            onGoogleSignIn = {
                if (isSigningIn) return@AuthLandingScreen
                scope.launch {
                    isSigningIn = true
                    authError = null
                    authRepo.signInWithGoogle(context)
                        .onFailure { err -> authError = err.localizedMessage ?: "Sign-in failed" }
                    isSigningIn = false
                }
            }
        )
    } else {
        key(signedInUser.uid) {
            val vm: MainViewModel = viewModel(
                key = signedInUser.uid,
                factory = viewModelFactory {
                    initializer {
                        MainViewModel(
                            uid = signedInUser.uid,
                            email = signedInUser.email ?: "",
                            displayNameSeed = signedInUser.displayName ?: "Member",
                            knectRepo = knectRepo,
                            carromRepo = carromRepo,
                            moderationRepo = moderationRepo
                        )
                    }
                }
            )
            AuthenticatedKnectShell(
                vm = vm,
                callManager = callManager,
                autoAnswerSignal = autoAnswerSignal,
                supportsPip = supportsPip,
                onUpdatePipParams = onUpdatePipParams,
                onEnterPip = onEnterPip,
                initialName = signedInUser.displayName ?: "",
                initialPhoto = signedInUser.photoUrl?.toString() ?: "",
                onSignOut = {
                    callManager.unbindUser()
                    scope.launch { authRepo.signOut() }
                }
            )
        }
    }
}

@Composable
private fun AuthenticatedKnectShell(
    vm: MainViewModel,
    callManager: CallSessionManager,
    autoAnswerSignal: Int,
    supportsPip: Boolean,
    onUpdatePipParams: (ActiveCallUiState) -> Unit,
    onEnterPip: () -> Unit,
    initialName: String,
    initialPhoto: String,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val ui by vm.state.collectAsStateWithLifecycle()
    val callState by callManager.uiState.collectAsStateWithLifecycle()
    val localVideoTrack by callManager.localVideoTrackFlow.collectAsStateWithLifecycle()
    val remoteVideoTrack by callManager.remoteVideoTrackFlow.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingPermissionModel by remember { mutableStateOf<CallPermissionUiModel?>(null) }
    var activePermRequest by remember { mutableStateOf<PendingCallRequest?>(null) }

    fun proceedWithCallRequest(req: PendingCallRequest) {
        val camOk = CallPermissionHelper.hasCameraPermission(context)
        if (req.isUpgradingVideo) {
            if (camOk) callManager.toggleLocalVideo(true)
            return
        }
        if (req.isAnsweringIncoming) {
            callManager.acceptIncomingCall(cameraGranted = camOk)
        } else {
            val target = req.peer ?: return
            val me = ui.myProfile ?: return
            callManager.startOutgoingCall(
                me = me,
                peer = target,
                mode = req.mode,
                cameraGranted = camOk
            )
        }
    }

    fun requestCallWithPermissions(req: PendingCallRequest) {
        if (req.peer?.isStarter == true) {
            vm.showToast("Live P2P calling is available with signed-in members.")
            return
        }
        // Do not re-request permissions if an existing session with this call is already active
        if (!req.isAnsweringIncoming && !req.isUpgradingVideo && callState.hasLiveCall) {
            callManager.restoreCallScreen()
            if (req.peer != null && callState.peerUid != req.peer.uid) {
                vm.showToast("Already on a call with ${callState.peerName}. End it before calling someone else.")
            }
            return
        }

        val check = CallPermissionHelper.inspectForCall(context, req)
        if (check == null) {
            proceedWithCallRequest(req)
        } else {
            activePermRequest = req
            pendingPermissionModel = check
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val req = activePermRequest ?: return@rememberLauncherForActivityResult
        if (CallPermissionHelper.hasMicPermission(context)) {
            val hasCam = CallPermissionHelper.hasCameraPermission(context)
            if (req.mode == CallMode.VIDEO && !hasCam) {
                // Re-inspect so user can either open settings for Camera or continue Audio-Only
                pendingPermissionModel = CallPermissionHelper.inspectForCall(context, req)
            } else {
                pendingPermissionModel = null
                activePermRequest = null
                proceedWithCallRequest(req)
            }
        } else {
            pendingPermissionModel = CallPermissionHelper.inspectForCall(context, req)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        val pending = pendingPermissionModel
        val req = activePermRequest
        if (pending != null && req != null) {
            val updated = CallPermissionHelper.inspectForCall(context, req)
            if (updated == null) {
                pendingPermissionModel = null
                activePermRequest = null
                proceedWithCallRequest(req)
            } else {
                pendingPermissionModel = updated
            }
        }
    }

    LaunchedEffect(autoAnswerSignal) {
        if (autoAnswerSignal > 0 && callState.hasLiveCall && callState.isIncoming && callState.status == CallStatus.RINGING) {
            requestCallWithPermissions(
                PendingCallRequest(
                    peer = null,
                    mode = callState.mode,
                    isAnsweringIncoming = true
                )
            )
        }
    }

    LaunchedEffect(
        callState.hasLiveCall,
        callState.mode,
        callState.status,
        callState.isMuted,
        callState.isScreenMinimized
    ) {
        onUpdatePipParams(callState)
    }

    LaunchedEffect(ui.toastMessage, ui.errorMessage) {
        val msg = ui.errorMessage ?: ui.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
            vm.clearBannerMessages()
        }
    }

    if (callState.hasLiveCall && callState.isInPipMode) {
        ActiveCallOverlay(
            state = callState,
            eglContext = callManager.getEglBaseContext(),
            localTrack = localVideoTrack,
            remoteTrack = remoteVideoTrack,
            supportsPip = supportsPip,
            onMinimize = callManager::minimizeCallInApp,
            onEnterPip = onEnterPip,
            onAcceptIncoming = {
                requestCallWithPermissions(PendingCallRequest(mode = callState.mode, isAnsweringIncoming = true))
            },
            onDeclineIncoming = callManager::declineIncomingCall,
            onToggleMute = callManager::toggleMute,
            onToggleSpeaker = callManager::toggleSpeaker,
            onToggleVideo = {
                val hasCam = CallPermissionHelper.hasCameraPermission(context)
                if (!callState.isLocalVideoEnabled && !hasCam) {
                    requestCallWithPermissions(PendingCallRequest(mode = CallMode.VIDEO, isAnsweringIncoming = false))
                } else {
                    callManager.toggleLocalVideo(hasCam)
                }
            },
            onSwitchCamera = callManager::switchCamera,
            onRetryIce = callManager::triggerIceRestart,
            onEndCall = { callManager.endActiveCall("ended") },
            onDismissError = callManager::clearErrorNotice
        )
        return
    }

    when {
        ui.isLoadingProfile -> {
            Box(
                modifier = Modifier.fillMaxSize().background(KnectBackground),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = KnectViolet)
            }
        }

        ui.banDoc != null -> {
            BannedScreen(ban = ui.banDoc!!, onSignOut = onSignOut)
        }

        ui.needsOnboarding -> {
            OnboardingScreen(
                initialName = initialName,
                initialPhotoUrl = initialPhoto,
                isSaving = ui.isSaving,
                errorMessage = ui.errorMessage,
                onCompressPhoto = { uri -> vm.compressPickedPhoto(uri) },
                onComplete = { displayName, username, age, location, bio, socialHandle, socialPlatform, photoUrl, photos, interests, isDiscoverable ->
                    vm.saveUserProfile(
                        displayName, username, age, location, bio,
                        socialHandle, socialPlatform, photoUrl, photos, interests, isDiscoverable
                    )
                },
                onSignOut = onSignOut
            )
        }

        else -> {
            var showSearch by remember { mutableStateOf(false) }
            var showCoins by remember { mutableStateOf(false) }
            var showProfileEdit by remember { mutableStateOf(false) }
            var showAdmin by remember { mutableStateOf(false) }
            var showMessageAccess by remember { mutableStateOf(false) }
            var fullProfileTarget by remember { mutableStateOf<PublicProfile?>(null) }
            var readOnlyOwnerTarget by remember { mutableStateOf<PublicProfile?>(null) }
            var showCarromBoard by remember { mutableStateOf(false) }
            var showCarromHub by remember { mutableStateOf(false) }
            var activePlatoGame by remember { mutableStateOf<PlatoGameType?>(null) }

            val unreadChatCount = remember(ui.conversations, ui.uid) {
                ui.conversations.count {
                    ui.uid !in it.hiddenForUids && it.lastSenderId != ui.uid && it.lastMessageSeenAt == null
                }
            }
            val pendingReactions = ui.pendingIncomingReactionsCount
            val pendingFriends = ui.incomingFriendRequests.size
            val sharedAccessCount = ui.grantsSent.count { it.status == "granted" }

            Box(modifier = Modifier.fillMaxSize().background(KnectBackground)) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useNavRail = maxWidth >= 600.dp

                    Scaffold(
                        containerColor = KnectBackground,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            KnectTopBar(
                                myProfile = ui.myProfile,
                                coins = ui.myPrivate?.coins ?: 150,
                                isAdmin = ui.isAdmin,
                                onOpenSearch = { showSearch = true },
                                onOpenCoins = { showCoins = true },
                                onOpenAdmin = { showAdmin = true },
                                onOpenProfile = { showProfileEdit = true }
                            )
                        },
                        bottomBar = {
                            if (!useNavRail) {
                                KnectBottomBar(
                                    selected = ui.selectedTab,
                                    unreadChats = unreadChatCount,
                                    pendingReactions = pendingReactions,
                                    pendingFriends = pendingFriends,
                                    onSelect = vm::selectTab
                                )
                            }
                        }
                    ) { innerPadding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            if (callState.hasLiveCall && callState.isScreenMinimized) {
                                ActiveCallMinimizedBar(
                                    state = callState,
                                    onRestore = callManager::restoreCallScreen,
                                    onToggleMute = callManager::toggleMute,
                                    onEndCall = { callManager.endActiveCall("ended") }
                                )
                            }

                            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                if (useNavRail) {
                                    KnectNavRail(
                                        selected = ui.selectedTab,
                                        unreadChats = unreadChatCount,
                                        pendingReactions = pendingReactions,
                                        pendingFriends = pendingFriends,
                                        onSelect = vm::selectTab
                                    )
                                    VerticalDivider(color = KnectOutlineSubtle)
                                }

                                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                    when (ui.selectedTab) {
                                        MainTab.SWIPE -> SwipeScreen(
                                            deck = ui.discoverDeck,
                                            onSwipe = vm::swipeProfile,
                                            onSendReaction = vm::sendPhotoReaction,
                                            onAddFriend = vm::addFriend,
                                            onOpenMessage = vm::openChatWith,
                                            onViewFullProfile = { fullProfileTarget = it },
                                            onResetPasses = vm::resetPassedProfiles
                                        )

                                        MainTab.CHAT -> ChatScreen(
                                            myUid = ui.uid,
                                            conversations = ui.conversations,
                                            allKnownProfiles = ui.allKnownProfiles,
                                            activeConversationId = ui.activeConversationId,
                                            pendingAccessCount = ui.pendingAccessGrantsCount,
                                            sharedAccessCount = sharedAccessCount,
                                            messagesFlowProvider = vm::messagesFlow,
                                            onSelectConversation = vm::openConversation,
                                            onMarkSeen = vm::markConversationSeen,
                                            onSendMessage = { otherUid, text, mediaUrl, replyPreview ->
                                                vm.sendChatMessage(otherUid, text, mediaUrl, replyPreview)
                                            },
                                            onSendSticker = vm::sendStickerMessage,
                                            onEditMessage = vm::editChatMessage,
                                            onDeleteMessage = vm::deleteChatMessage,
                                            onToggleReaction = vm::toggleMessageReaction,
                                            onClearChat = vm::clearChatForMe,
                                            onCompressPhoto = vm::compressPickedPhoto,
                                            onCallPeer = { peer, mode ->
                                                requestCallWithPermissions(
                                                    PendingCallRequest(
                                                        peer = peer,
                                                        mode = CallMode.fromRaw(mode),
                                                        isAnsweringIncoming = false
                                                    )
                                                )
                                            },
                                            onViewProfile = { fullProfileTarget = it },
                                            onOpenMessageAccess = { showMessageAccess = true },
                                            onReportChat = { peerUid, convoId, summary, reason ->
                                                vm.submitReport(peerUid, "chat", convoId, summary, reason)
                                            }
                                        )

                                        MainTab.REACTIONS -> ReactionsScreen(
                                            incoming = ui.incomingReactions,
                                            sent = ui.sentReactions,
                                            allKnownProfiles = ui.allKnownProfiles,
                                            onReveal = vm::revealReaction,
                                            onAccept = vm::acceptReaction,
                                            onDismiss = vm::dismissReaction,
                                            onOpenProfile = { fullProfileTarget = it }
                                        )

                                        MainTab.FRIENDS -> FriendsScreen(
                                            pendingRequests = ui.incomingFriendRequests,
                                            friends = ui.acceptedFriends,
                                            onRespondRequest = vm::respondFriendRequest,
                                            onMessageFriend = vm::openChatWith,
                                            onCallFriend = { peer, mode ->
                                                requestCallWithPermissions(
                                                    PendingCallRequest(
                                                        peer = peer,
                                                        mode = CallMode.fromRaw(mode),
                                                        isAnsweringIncoming = false
                                                    )
                                                )
                                            },
                                            onViewProfile = { fullProfileTarget = it },
                                            onRemoveFriend = vm::removeFriend
                                        )

                                        MainTab.LIVE -> LiveAndGamesScreen(
                                            liveRooms = ui.liveRooms,
                                            carromProfile = ui.carromProfile,
                                            carromVault = ui.carromVault,
                                            onCreateLiveRoom = vm::createLiveRoom,
                                            onLaunchCarromBoard = { showCarromBoard = true },
                                            onOpenCarromHub = {
                                                vm.refreshCarromMeta()
                                                showCarromHub = true
                                            },
                                            onLaunchPlatoGame = { activePlatoGame = it }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- Active Call Full-Screen Overlay (stays inside Activity window for seamless PiP) ----
                if (callState.hasLiveCall && !callState.isScreenMinimized) {
                    ActiveCallOverlay(
                        state = callState,
                        eglContext = callManager.getEglBaseContext(),
                        localTrack = localVideoTrack,
                        remoteTrack = remoteVideoTrack,
                        supportsPip = supportsPip,
                        onMinimize = callManager::minimizeCallInApp,
                        onEnterPip = onEnterPip,
                        onAcceptIncoming = {
                            requestCallWithPermissions(
                                PendingCallRequest(
                                    peer = null,
                                    mode = callState.mode,
                                    isAnsweringIncoming = true
                                )
                            )
                        },
                        onDeclineIncoming = callManager::declineIncomingCall,
                        onToggleMute = callManager::toggleMute,
                        onToggleSpeaker = callManager::toggleSpeaker,
                        onToggleVideo = {
                            val hasCam = CallPermissionHelper.hasCameraPermission(context)
                            if (!callState.isLocalVideoEnabled && !hasCam) {
                                requestCallWithPermissions(
                                    PendingCallRequest(
                                        mode = CallMode.VIDEO,
                                        isUpgradingVideo = true
                                    )
                                )
                            } else {
                                callManager.toggleLocalVideo(hasCam)
                            }
                        },
                        onSwitchCamera = callManager::switchCamera,
                        onRetryIce = callManager::triggerIceRestart,
                        onEndCall = { callManager.endActiveCall("ended") },
                        onDismissError = callManager::clearErrorNotice
                    )
                }
            }

            // ---- Call Permission Rationale / Settings Recovery Dialog ----
            pendingPermissionModel?.let { permModel ->
                CallPermissionRationaleDialog(
                    model = permModel,
                    onRequestPermissions = {
                        val toAsk = CallPermissionHelper.permissionsToRequest(permModel)
                        CallPermissionHelper.markPermissionsAsked(context, toAsk.toList())
                        permLauncher.launch(toAsk)
                    },
                    onOpenSettings = {
                        CallPermissionHelper.openAppSettings(context)
                    },
                    onContinueAudioOnly = {
                        val fallbackReq = permModel.request.copy(mode = CallMode.AUDIO)
                        pendingPermissionModel = null
                        activePermRequest = null
                        proceedWithCallRequest(fallbackReq)
                    },
                    onDismiss = {
                        pendingPermissionModel = null
                        activePermRequest = null
                    }
                )
            }

            // ---- Existing Modals & Game Overlays ----

            if (showProfileEdit) {
                ProfileEditDialog(
                    profile = ui.myProfile,
                    email = ui.email,
                    isSaving = ui.isSaving,
                    onCompressPhoto = vm::compressPickedPhoto,
                    onSave = vm::saveUserProfile,
                    onSignOut = {
                        showProfileEdit = false
                        onSignOut()
                    },
                    onClose = { showProfileEdit = false }
                )
            }

            fullProfileTarget?.let { target ->
                val grant = ui.grantsSent.firstOrNull { it.ownerUid == target.uid }
                FullProfileDialog(
                    profile = target,
                    myUid = ui.uid,
                    grantSent = grant,
                    onMessage = vm::openChatWith,
                    onCall = { peer, mode ->
                        requestCallWithPermissions(
                            PendingCallRequest(
                                peer = peer,
                                mode = CallMode.fromRaw(mode),
                                isAnsweringIncoming = false
                            )
                        )
                    },
                    onAddFriend = vm::addFriend,
                    onRequestAccess = { ownerUid -> vm.requestMessageAccess(ownerUid) },
                    onOpenReadOnlyChats = { owner -> readOnlyOwnerTarget = owner },
                    onReport = { targetUid, reason ->
                        vm.submitReport(targetUid, "profile", targetUid, target.displayName, reason)
                    },
                    onClose = { fullProfileTarget = null }
                )
            }

            if (showSearch) {
                SearchUsersDialog(
                    allProfiles = ui.allDiscoverProfiles,
                    myUid = ui.uid,
                    onSelectProfile = { fullProfileTarget = it },
                    onMessage = vm::openChatWith,
                    onClose = { showSearch = false }
                )
            }

            if (showCoins) {
                CoinsAndBoostDialog(
                    coins = ui.myPrivate?.coins ?: 150,
                    isBoosted = ui.myProfile?.isBoosted == true,
                    onClaimDaily = vm::claimDailyAppCoins,
                    onBoostProfile = vm::boostMyProfile,
                    onClose = { showCoins = false }
                )
            }

            if (showMessageAccess) {
                MessageAccessDialog(
                    myUid = ui.uid,
                    grantsReceived = ui.grantsReceived,
                    grantsSent = ui.grantsSent,
                    allKnownProfiles = ui.allKnownProfiles,
                    onGrantAccess = vm::grantMessageAccess,
                    onDeclineAccess = vm::declineMessageAccess,
                    onRevokeAccess = vm::revokeMessageAccess,
                    onRequestAccess = vm::requestMessageAccess,
                    onOpenReadOnlyChats = { owner -> readOnlyOwnerTarget = owner },
                    onClose = { showMessageAccess = false }
                )
            }

            readOnlyOwnerTarget?.let { owner ->
                ReadOnlyMessagesDialog(
                    owner = owner,
                    allKnownProfiles = ui.allKnownProfiles,
                    conversationsFlow = vm.ownerReadOnlyConversationsFlow(owner.uid),
                    messagesFlowProvider = vm::messagesFlow,
                    onClose = { readOnlyOwnerTarget = null }
                )
            }

            if (showAdmin && ui.isAdmin) {
                AdminConsoleDialog(
                    myUid = ui.uid,
                    loadDashboard = vm::loadAdminDashboard,
                    onResolveReport = vm::adminResolveReport,
                    onToggleBan = vm::adminToggleBan,
                    onGrantModerator = vm::adminGrantModerator,
                    onClose = { showAdmin = false }
                )
            }

            if (showCarromBoard) {
                CarromBoardDialog(
                    profile = ui.carromProfile,
                    onRecordOutcome = vm::recordCarromOutcome,
                    onClose = { showCarromBoard = false }
                )
            }

            if (showCarromHub) {
                CarromHubDialog(
                    profile = ui.carromProfile,
                    vault = ui.carromVault,
                    leaderboard = ui.carromLeaderboard,
                    history = ui.carromHistory,
                    onClaimDaily = vm::claimDailyCarromReward,
                    onBuyOrEquip = vm::buyOrEquipCarromCosmetic,
                    onPlayNow = { showCarromBoard = true },
                    onClose = { showCarromHub = false }
                )
            }

            activePlatoGame?.let { game ->
                PlatoGameDialog(
                    game = game,
                    onClose = { activePlatoGame = null }
                )
            }
        }
    }
}

@Composable
private fun KnectBottomBar(
    selected: MainTab,
    unreadChats: Int,
    pendingReactions: Int,
    pendingFriends: Int,
    onSelect: (MainTab) -> Unit
) {
    NavigationBar(containerColor = KnectSurface, tonalElevation = 0.dp) {
        MainTab.entries.forEach { tab ->
            val badge = when (tab) {
                MainTab.CHAT -> unreadChats
                MainTab.REACTIONS -> pendingReactions
                MainTab.FRIENDS -> pendingFriends
                else -> 0
            }
            val (icon, labelRes) = tabIconAndLabel(tab)
            NavigationBarItem(
                selected = selected == tab,
                onClick = { onSelect(tab) },
                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}"),
                icon = {
                    BadgedBox(
                        badge = {
                            if (badge > 0) {
                                Badge(containerColor = KnectRose) { Text(badge.toString()) }
                            }
                        }
                    ) {
                        Icon(icon, contentDescription = stringResource(labelRes))
                    }
                },
                label = { Text(stringResource(labelRes), maxLines = 1) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = KnectVioletBright,
                    selectedTextColor = KnectVioletBright,
                    indicatorColor = KnectVioletContainer,
                    unselectedIconColor = KnectOnSurfaceVariant,
                    unselectedTextColor = KnectOnSurfaceVariant
                )
            )
        }
    }
}

@Composable
private fun KnectNavRail(
    selected: MainTab,
    unreadChats: Int,
    pendingReactions: Int,
    pendingFriends: Int,
    onSelect: (MainTab) -> Unit
) {
    NavigationRail(containerColor = KnectSurface) {
        MainTab.entries.forEach { tab ->
            val badge = when (tab) {
                MainTab.CHAT -> unreadChats
                MainTab.REACTIONS -> pendingReactions
                MainTab.FRIENDS -> pendingFriends
                else -> 0
            }
            val (icon, labelRes) = tabIconAndLabel(tab)
            NavigationRailItem(
                selected = selected == tab,
                onClick = { onSelect(tab) },
                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}"),
                icon = {
                    BadgedBox(
                        badge = {
                            if (badge > 0) {
                                Badge(containerColor = KnectRose) { Text(badge.toString()) }
                            }
                        }
                    ) {
                        Icon(icon, contentDescription = stringResource(labelRes))
                    }
                },
                label = { Text(stringResource(labelRes), maxLines = 1) }
            )
        }
    }
}

private fun tabIconAndLabel(tab: MainTab) = when (tab) {
    MainTab.SWIPE -> Icons.Filled.Explore to R.string.nav_discover
    MainTab.CHAT -> Icons.Filled.ChatBubble to R.string.nav_chat
    MainTab.REACTIONS -> Icons.Filled.Favorite to R.string.nav_reactions
    MainTab.FRIENDS -> Icons.Filled.Group to R.string.nav_friends
    MainTab.LIVE -> Icons.Filled.SportsEsports to R.string.nav_live
}
