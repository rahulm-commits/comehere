package com.example.call

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class ActiveCallForegroundService : Service() {

    companion object {
        private const val TAG = "ActiveCallFGS"
        const val CHANNEL_ONGOING = "knect_ongoing_call"
        const val CHANNEL_INCOMING = "knect_incoming_call"
        const val NOTIFICATION_ID = 4201

        const val ACTION_START_OR_UPDATE = "com.example.call.action.START_OR_UPDATE"
        const val ACTION_TOGGLE_MUTE = "com.example.call.action.TOGGLE_MUTE"
        const val ACTION_END_CALL = "com.example.call.action.END_CALL"
        const val ACTION_DECLINE_CALL = "com.example.call.action.DECLINE_CALL"
        const val ACTION_ANSWER_CALL = "com.example.call.action.ANSWER_CALL"
        const val ACTION_STOP_SERVICE = "com.example.call.action.STOP_SERVICE"

        const val EXTRA_OPEN_ACTIVE_CALL = "extra_open_active_call"
        const val EXTRA_AUTO_ANSWER = "extra_auto_answer"

        private const val EXTRA_PEER_NAME = "extra_peer_name"
        private const val EXTRA_IS_VIDEO = "extra_is_video"
        private const val EXTRA_IS_MUTED = "extra_is_muted"
        private const val EXTRA_IS_INCOMING_RINGING = "extra_is_incoming_ringing"
        private const val EXTRA_STATUS_LABEL = "extra_status_label"
        private const val EXTRA_CONNECTED_EPOCH_MS = "extra_connected_epoch_ms"
        private const val EXTRA_CAMERA_ACTIVE = "extra_camera_active"

        fun syncNotification(
            context: Context,
            state: ActiveCallUiState,
            connectedWallClockMs: Long?
        ) {
            val appCtx = context.applicationContext
            if (!state.hasLiveCall) {
                stop(appCtx)
                return
            }
            val hasMic = ContextCompat.checkSelfPermission(
                appCtx,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED

            val isIncomingRinging = state.isIncoming && state.status == CallStatus.RINGING
            val statusLabel = when (state.status) {
                CallStatus.RINGING -> if (state.isIncoming) "Incoming ${state.mode.raw} call" else "Ringing…"
                CallStatus.CONNECTING -> "Connecting…"
                CallStatus.ACTIVE -> if (state.isMuted) "Muted · Ongoing ${state.mode.raw} call" else "Ongoing ${state.mode.raw} call"
                CallStatus.RECONNECTING -> "Reconnecting audio…"
                else -> "Call active"
            }

            if (!hasMic && isIncomingRinging) {
                // Before RECORD_AUDIO is granted, post a standard incoming call notification without microphone FGS
                ensureChannels(appCtx)
                val notif = buildCallNotification(
                    context = appCtx,
                    peerName = state.peerName.ifBlank { "Member" },
                    isVideo = state.mode == CallMode.VIDEO,
                    isMuted = state.isMuted,
                    isIncomingRinging = true,
                    statusLabel = statusLabel,
                    connectedWallClockMs = null
                )
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                runCatching { nm.notify(NOTIFICATION_ID, notif) }
                return
            }

            if (!hasMic) {
                return
            }

            val intent = Intent(appCtx, ActiveCallForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_PEER_NAME, state.peerName.ifBlank { "Member" })
                putExtra(EXTRA_IS_VIDEO, state.mode == CallMode.VIDEO)
                putExtra(EXTRA_IS_MUTED, state.isMuted)
                putExtra(EXTRA_IS_INCOMING_RINGING, isIncomingRinging)
                putExtra(EXTRA_STATUS_LABEL, statusLabel)
                putExtra(EXTRA_CONNECTED_EPOCH_MS, connectedWallClockMs ?: -1L)
                putExtra(
                    EXTRA_CAMERA_ACTIVE,
                    state.mode == CallMode.VIDEO && state.isLocalVideoEnabled && !state.isCameraPausedInBackground
                )
            }
            runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to startForegroundService: ${err.localizedMessage}")
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            runCatching { nm.cancel(NOTIFICATION_ID) }
            runCatching {
                appCtx.stopService(Intent(appCtx, ActiveCallForegroundService::class.java))
            }
        }

        fun ensureChannels(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ONGOING) == null) {
                val ongoing = NotificationChannel(
                    CHANNEL_ONGOING,
                    context.getString(R.string.call_channel_ongoing_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Keeps active voice and video calls connected in the background"
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(ongoing)
            }
            if (nm.getNotificationChannel(CHANNEL_INCOMING) == null) {
                val incoming = NotificationChannel(
                    CHANNEL_INCOMING,
                    context.getString(R.string.call_channel_incoming_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Incoming Knect voice and video calls"
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(incoming)
            }
        }

        private fun buildCallNotification(
            context: Context,
            peerName: String,
            isVideo: Boolean,
            isMuted: Boolean,
            isIncomingRinging: Boolean,
            statusLabel: String,
            connectedWallClockMs: Long?
        ): Notification {
            val openCallIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                putExtra(EXTRA_OPEN_ACTIVE_CALL, true)
            }
            val openPendingIntent = PendingIntent.getActivity(
                context,
                1001,
                openCallIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val person = Person.Builder()
                .setName(peerName)
                .setImportant(true)
                .build()

            val channelId = if (isIncomingRinging) CHANNEL_INCOMING else CHANNEL_ONGOING

            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(if (isVideo) android.R.drawable.presence_video_online else android.R.drawable.sym_action_call)
                .setContentTitle(peerName)
                .setContentText(statusLabel)
                .setContentIntent(openPendingIntent)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(!isIncomingRinging)
                .setPriority(NotificationCompat.PRIORITY_HIGH)

            if (isIncomingRinging) {
                val declineIntent = PendingIntent.getService(
                    context,
                    1002,
                    Intent(context, ActiveCallForegroundService::class.java).apply {
                        action = ACTION_DECLINE_CALL
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val answerActivityIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                    putExtra(EXTRA_OPEN_ACTIVE_CALL, true)
                    putExtra(EXTRA_AUTO_ANSWER, true)
                }
                val answerPendingIntent = PendingIntent.getActivity(
                    context,
                    1003,
                    answerActivityIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.setStyle(
                    NotificationCompat.CallStyle.forIncomingCall(person, declineIntent, answerPendingIntent)
                        .setIsVideo(isVideo)
                )
                builder.setFullScreenIntent(openPendingIntent, true)
            } else {
                val hangupIntent = PendingIntent.getService(
                    context,
                    1004,
                    Intent(context, ActiveCallForegroundService::class.java).apply {
                        action = ACTION_END_CALL
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val muteIntent = PendingIntent.getService(
                    context,
                    1005,
                    Intent(context, ActiveCallForegroundService::class.java).apply {
                        action = ACTION_TOGGLE_MUTE
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val muteLabel = if (isMuted) {
                    context.getString(R.string.call_action_unmute)
                } else {
                    context.getString(R.string.call_action_mute)
                }
                val muteIcon = if (isMuted) {
                    android.R.drawable.ic_lock_silent_mode_off
                } else {
                    android.R.drawable.ic_lock_silent_mode
                }
                builder.setStyle(
                    NotificationCompat.CallStyle.forOngoingCall(person, hangupIntent)
                        .setIsVideo(isVideo)
                )
                builder.addAction(muteIcon, muteLabel, muteIntent)
                builder.addAction(
                    android.R.drawable.ic_menu_view,
                    context.getString(R.string.call_action_return),
                    openPendingIntent
                )
                if (connectedWallClockMs != null && connectedWallClockMs > 0L) {
                    builder.setWhen(connectedWallClockMs)
                    builder.setUsesChronometer(true)
                }
            }

            return builder.build()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = CallSessionManager.getInstance(applicationContext)
        when (intent?.action) {
            ACTION_TOGGLE_MUTE -> {
                manager.toggleMute()
                val current = manager.uiState.value
                if (current.hasLiveCall) {
                    promoteForeground(
                        peerName = current.peerName.ifBlank { "Member" },
                        isVideo = current.mode == CallMode.VIDEO,
                        isMuted = current.isMuted,
                        isIncomingRinging = current.isIncoming && current.status == CallStatus.RINGING,
                        statusLabel = if (current.isMuted) "Muted · Ongoing ${current.mode.raw} call" else "Ongoing ${current.mode.raw} call",
                        connectedWallClockMs = manager.connectedWallClockMs(),
                        cameraActive = current.mode == CallMode.VIDEO && current.isLocalVideoEnabled && !current.isCameraPausedInBackground
                    )
                } else {
                    stopForegroundAndSelf()
                }
                return START_NOT_STICKY
            }

            ACTION_END_CALL -> {
                manager.endActiveCall("ended")
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }

            ACTION_DECLINE_CALL -> {
                manager.declineIncomingCall()
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }

            ACTION_STOP_SERVICE -> {
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }

            else -> {
                val peerName = intent?.getStringExtra(EXTRA_PEER_NAME) ?: manager.uiState.value.peerName.ifBlank { "Member" }
                val isVideo = intent?.getBooleanExtra(EXTRA_IS_VIDEO, false) ?: (manager.uiState.value.mode == CallMode.VIDEO)
                val isMuted = intent?.getBooleanExtra(EXTRA_IS_MUTED, false) ?: manager.uiState.value.isMuted
                val isIncomingRinging = intent?.getBooleanExtra(EXTRA_IS_INCOMING_RINGING, false) ?: false
                val statusLabel = intent?.getStringExtra(EXTRA_STATUS_LABEL) ?: "Ongoing call"
                val connectedMsRaw = intent?.getLongExtra(EXTRA_CONNECTED_EPOCH_MS, -1L) ?: -1L
                val connectedMs = connectedMsRaw.takeIf { it > 0L }
                val cameraActive = intent?.getBooleanExtra(EXTRA_CAMERA_ACTIVE, false) ?: false

                promoteForeground(
                    peerName = peerName,
                    isVideo = isVideo,
                    isMuted = isMuted,
                    isIncomingRinging = isIncomingRinging,
                    statusLabel = statusLabel,
                    connectedWallClockMs = connectedMs,
                    cameraActive = cameraActive
                )
                return START_NOT_STICKY
            }
        }
    }

    private fun promoteForeground(
        peerName: String,
        isVideo: Boolean,
        isMuted: Boolean,
        isIncomingRinging: Boolean,
        statusLabel: String,
        connectedWallClockMs: Long?,
        cameraActive: Boolean
    ) {
        val notif = buildCallNotification(
            context = this,
            peerName = peerName,
            isVideo = isVideo,
            isMuted = isMuted,
            isIncomingRinging = isIncomingRinging,
            statusLabel = statusLabel,
            connectedWallClockMs = connectedWallClockMs
        )
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val hasCam = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        val serviceTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            var types = 0
            if (hasMic) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (cameraActive && hasCam) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            types
        } else {
            0
        }

        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notif, serviceTypes)
        } catch (se: SecurityException) {
            Log.e(TAG, "Missing permission for foreground service type=$serviceTypes: ${se.localizedMessage}")
            stopSelf()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to enter foreground: ${e.localizedMessage}")
        }
    }

    private fun stopForegroundAndSelf() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    override fun onDestroy() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.cancel(NOTIFICATION_ID) }
        super.onDestroy()
    }
}
