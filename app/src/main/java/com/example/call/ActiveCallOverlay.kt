package com.example.call

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.ui.components.KnectAvatar
import com.example.ui.theme.*
import org.webrtc.EglBase
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack

@Composable
fun ActiveCallMinimizedBar(
    state: ActiveCallUiState,
    onRestore: () -> Unit,
    onToggleMute: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clickable(onClick = onRestore)
            .testTag("call_minimized_bar"),
        shape = RoundedCornerShape(18.dp),
        color = KnectVioletContainer,
        border = BorderStroke(1.dp, KnectVioletBright.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KnectAvatar(
                photoUrl = state.peerPhoto,
                displayName = state.peerName,
                size = 38.dp,
                isOnline = state.status == CallStatus.ACTIVE
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.peerName.ifBlank { "Member" },
                    style = MaterialTheme.typography.titleSmall,
                    color = KnectOnBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = when (state.status) {
                    CallStatus.ACTIVE -> "${formatDuration(state.durationSec)} · Tap to return"
                    CallStatus.RECONNECTING -> "Reconnecting audio…"
                    CallStatus.CONNECTING -> "Connecting…"
                    CallStatus.RINGING -> if (state.isIncoming) "Incoming call…" else "Ringing…"
                    else -> "Call active"
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.status == CallStatus.RECONNECTING) KnectGold else KnectEmerald,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onToggleMute,
                modifier = Modifier.testTag("call_bar_mute_button")
            ) {
                Icon(
                    imageVector = if (state.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                    contentDescription = if (state.isMuted) stringResource(R.string.call_action_unmute) else stringResource(R.string.call_action_mute),
                    tint = if (state.isMuted) KnectRose else KnectOnBackground
                )
            }
            IconButton(
                onClick = onEndCall,
                modifier = Modifier.testTag("call_bar_end_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.CallEnd,
                    contentDescription = stringResource(R.string.call_action_hangup),
                    tint = KnectRose
                )
            }
        }
    }
}

@Composable
fun ActiveCallOverlay(
    state: ActiveCallUiState,
    eglContext: EglBase.Context?,
    localTrack: VideoTrack?,
    remoteTrack: VideoTrack?,
    supportsPip: Boolean,
    onMinimize: () -> Unit,
    onEnterPip: () -> Unit,
    onAcceptIncoming: () -> Unit,
    onDeclineIncoming: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleVideo: () -> Unit,
    onSwitchCamera: () -> Unit,
    onRetryIce: () -> Unit,
    onEndCall: () -> Unit,
    onDismissError: () -> Unit
) {
    if (!state.isInPipMode) {
        BackHandler(enabled = state.hasLiveCall) {
            if (!(state.isIncoming && state.status == CallStatus.RINGING)) {
                onMinimize()
            }
        }
    }

    if (state.isInPipMode) {
        PipCallStage(
            state = state,
            eglContext = eglContext,
            remoteTrack = remoteTrack
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KnectBackground)
            .safeDrawingPadding()
            .testTag("active_call_overlay")
    ) {
        val showRemoteVideo = remoteTrack != null && state.mode == CallMode.VIDEO && state.isPeerVideoEnabled
        if (showRemoteVideo && eglContext != null) {
            WebRtcVideoSurface(
                videoTrack = remoteTrack,
                eglContext = eglContext,
                mirror = false,
                isOverlay = false,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                KnectBackground.copy(alpha = 0.72f),
                                Color.Transparent,
                                Color.Transparent,
                                KnectBackground.copy(alpha = 0.85f)
                            )
                        )
                    )
            )
        } else {
            // Audio / camera-paused / connecting stage
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(KnectVioletContainer.copy(alpha = 0.65f), KnectBackground)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    KnectAvatar(
                        photoUrl = state.peerPhoto,
                        displayName = state.peerName,
                        size = 112.dp,
                        isBoosted = state.status == CallStatus.ACTIVE || state.status == CallStatus.RINGING,
                        isOnline = state.status == CallStatus.ACTIVE
                    )
                    Text(
                        text = state.peerName.ifBlank { "Member" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = KnectOnBackground,
                        fontWeight = FontWeight.SemiBold
                    )
                    val stageStatus = when (state.status) {
                        CallStatus.RINGING -> if (state.isIncoming) {
                            "Incoming ${state.mode.raw} call"
                        } else {
                            "Calling…"
                        }
                        CallStatus.CONNECTING -> "Connecting encrypted media…"
                        CallStatus.ACTIVE -> formatDuration(state.durationSec)
                        CallStatus.RECONNECTING -> stringResource(R.string.call_reconnecting_banner)
                        else -> state.status.raw
                    }
                    Text(
                        text = stageStatus,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (state.status == CallStatus.RECONNECTING) KnectGold else KnectOnSurfaceVariant
                    )
                    if (state.isPeerMuted) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = KnectSurfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Filled.MicOff, contentDescription = null, tint = KnectRose, modifier = Modifier.size(16.dp))
                                Text("${state.peerName} is muted", style = MaterialTheme.typography.labelMedium, color = KnectOnSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Top Bar (Minimize + Status + PiP)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onMinimize,
                modifier = Modifier.testTag("call_minimize_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.call_action_minimize),
                    tint = KnectOnBackground
                )
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = KnectSurface.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, KnectOutlineSubtle)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (state.mode == CallMode.VIDEO) Icons.Filled.Videocam else Icons.Filled.Call,
                        contentDescription = null,
                        tint = KnectEmerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (state.status == CallStatus.ACTIVE) {
                            "${state.peerName} · ${formatDuration(state.durationSec)}"
                        } else {
                            state.peerName
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = KnectOnBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (supportsPip && state.mode == CallMode.VIDEO && state.status != CallStatus.RINGING) {
                IconButton(
                    onClick = onEnterPip,
                    modifier = Modifier.testTag("call_pip_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PictureInPictureAlt,
                        contentDescription = stringResource(R.string.call_action_pip),
                        tint = KnectOnBackground
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(48.dp))
            }
        }

        // Local self-view preview card
        if (state.isLocalVideoEnabled && !state.isCameraPausedInBackground && localTrack != null && eglContext != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 68.dp, end = 16.dp)
                    .width(108.dp)
                    .height(152.dp),
                shape = RoundedCornerShape(18.dp),
                color = KnectSurface,
                border = BorderStroke(1.5.dp, KnectVioletBright)
            ) {
                WebRtcVideoSurface(
                    videoTrack = localTrack,
                    eglContext = eglContext,
                    mirror = state.isFrontCamera,
                    isOverlay = true,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp))
                )
            }
        }

        // Status / Error / Reconnecting banners
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            state.statusNote?.let { note ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = KnectSurfaceContainerHigh.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, KnectOutlineSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(note, style = MaterialTheme.typography.bodySmall, color = KnectOnBackground)
                        if (state.status == CallStatus.RECONNECTING && state.isCaller) {
                            TextButton(
                                onClick = onRetryIce,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Retry", color = KnectGold)
                            }
                        }
                    }
                }
            }

            state.errorNotice?.let { err ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = KnectRoseContainer,
                    border = BorderStroke(1.dp, KnectRose.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(err, style = MaterialTheme.typography.bodySmall, color = KnectOnBackground, modifier = Modifier.weight(1f))
                        IconButton(onClick = onDismissError) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = KnectOnBackground)
                        }
                    }
                }
            }

            if (state.isIncoming && state.status == CallStatus.RINGING) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onDeclineIncoming,
                        colors = ButtonDefaults.buttonColors(containerColor = KnectRose),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.heightIn(min = 56.dp).testTag("call_decline_button")
                    ) {
                        Icon(Icons.Filled.CallEnd, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.call_action_decline))
                    }
                    Button(
                        onClick = onAcceptIncoming,
                        colors = ButtonDefaults.buttonColors(containerColor = KnectEmerald),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.heightIn(min = 56.dp).testTag("call_answer_button")
                    ) {
                        Icon(
                            imageVector = if (state.mode == CallMode.VIDEO) Icons.Filled.Videocam else Icons.Filled.Call,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.call_action_answer))
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = KnectSurface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, KnectOutlineSubtle)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CallControlPillButton(
                            icon = if (state.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                            label = if (state.isMuted) stringResource(R.string.call_action_unmute) else stringResource(R.string.call_action_mute),
                            active = state.isMuted,
                            activeColor = KnectRose,
                            testTag = "call_mute_button",
                            onClick = onToggleMute
                        )
                        CallControlPillButton(
                            icon = Icons.AutoMirrored.Filled.VolumeUp,
                            label = stringResource(R.string.call_action_speaker),
                            active = state.isSpeakerOn,
                            activeColor = KnectViolet,
                            testTag = "call_speaker_button",
                            onClick = onToggleSpeaker
                        )
                        CallControlPillButton(
                            icon = if (state.isLocalVideoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                            label = stringResource(R.string.call_action_camera),
                            active = state.isLocalVideoEnabled,
                            activeColor = KnectViolet,
                            testTag = "call_camera_button",
                            onClick = onToggleVideo
                        )
                        if (state.isLocalVideoEnabled && !state.isCameraPausedInBackground) {
                            CallControlPillButton(
                                icon = Icons.Filled.Cameraswitch,
                                label = "Flip",
                                active = false,
                                activeColor = KnectViolet,
                                testTag = "call_flip_camera_button",
                                onClick = onSwitchCamera
                            )
                        }
                        Surface(
                            onClick = onEndCall,
                            shape = CircleShape,
                            color = KnectRose,
                            modifier = Modifier.size(56.dp).testTag("call_end_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.CallEnd,
                                    contentDescription = stringResource(R.string.call_action_hangup),
                                    tint = KnectOnViolet
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PipCallStage(
    state: ActiveCallUiState,
    eglContext: EglBase.Context?,
    remoteTrack: VideoTrack?
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KnectBackground)
            .testTag("call_pip_stage"),
        contentAlignment = Alignment.Center
    ) {
        if (remoteTrack != null && eglContext != null && state.isPeerVideoEnabled) {
            WebRtcVideoSurface(
                videoTrack = remoteTrack,
                eglContext = eglContext,
                mirror = false,
                isOverlay = false,
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp),
                shape = RoundedCornerShape(8.dp),
                color = KnectBackground.copy(alpha = 0.7f)
            ) {
                Text(
                    text = "${state.peerName} · ${formatDuration(state.durationSec)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = KnectOnBackground,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                KnectAvatar(
                    photoUrl = state.peerPhoto,
                    displayName = state.peerName,
                    size = 48.dp,
                    isOnline = state.status == CallStatus.ACTIVE
                )
                Text(
                    text = "${state.peerName} · ${formatDuration(state.durationSec)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = KnectOnBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CallControlPillButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (active) activeColor else KnectSurfaceContainerHigh,
            modifier = Modifier.size(48.dp).testTag(testTag)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = KnectOnViolet,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = KnectOnSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun WebRtcVideoSurface(
    videoTrack: VideoTrack?,
    eglContext: EglBase.Context,
    mirror: Boolean,
    isOverlay: Boolean,
    modifier: Modifier = Modifier
) {
    var rendererRef by remember { mutableStateOf<SurfaceViewRenderer?>(null) }

    DisposableEffect(rendererRef, videoTrack) {
        val renderer = rendererRef
        if (renderer != null && videoTrack != null) {
            runCatching { videoTrack.addSink(renderer) }
        }
        onDispose {
            if (renderer != null && videoTrack != null) {
                runCatching { videoTrack.removeSink(renderer) }
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            SurfaceViewRenderer(ctx).apply {
                init(eglContext, null)
                setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                setEnableHardwareScaler(true)
                setMirror(mirror)
                setZOrderMediaOverlay(isOverlay)
                rendererRef = this
            }
        },
        update = { view ->
            view.setMirror(mirror)
            if (rendererRef !== view) rendererRef = view
        },
        onRelease = { view ->
            runCatching { videoTrack?.removeSink(view) }
            runCatching { view.release() }
            if (rendererRef === view) rendererRef = null
        }
    )
}

private fun formatDuration(seconds: Long): String {
    val mm = seconds / 60L
    val ss = seconds % 60L
    return "%02d:%02d".format(mm, ss)
}
