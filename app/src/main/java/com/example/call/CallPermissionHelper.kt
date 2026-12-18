package com.example.call

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.example.R
import com.example.model.PublicProfile
import com.example.ui.theme.*

data class PendingCallRequest(
    val peer: PublicProfile? = null, // null when answering an incoming call or upgrading video
    val mode: CallMode,
    val isAnsweringIncoming: Boolean = false,
    val isUpgradingVideo: Boolean = false
)

data class CallPermissionUiModel(
    val request: PendingCallRequest,
    val missingRequired: List<String>,
    val missingOptionalNotifications: Boolean,
    val isPermanentlyDenied: Boolean,
    val canFallbackAudioOnly: Boolean
)

object CallPermissionHelper {
    private const val PREFS_NAME = "knect_call_permissions"

    fun hasMicPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun hasCameraPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun hasNotificationPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    fun markPermissionsAsked(context: Context, permissions: List<String>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().apply {
            permissions.forEach { putBoolean("asked_$it", true) }
        }.apply()
    }

    fun wasAskedBefore(context: Context, permission: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean("asked_$permission", false)
    }

    fun isPermissionPermanentlyDenied(context: Context, permission: String): Boolean {
        if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
            return false
        }
        val activity = context.findActivity() ?: return false
        return wasAskedBefore(context, permission) &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
    }

    fun inspectForCall(context: Context, request: PendingCallRequest): CallPermissionUiModel? {
        val missingRequired = mutableListOf<String>()
        if (!hasMicPermission(context)) {
            missingRequired.add(Manifest.permission.RECORD_AUDIO)
        }
        if (request.mode == CallMode.VIDEO && !hasCameraPermission(context)) {
            missingRequired.add(Manifest.permission.CAMERA)
        }
        val missingNotif = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasNotificationPermission(context)

        if (missingRequired.isEmpty() && !missingNotif) {
            return null
        }

        // If user already permanently denied notifications but has mic/camera, don't block the call endlessly.
        if (missingRequired.isEmpty() && missingNotif && isPermissionPermanentlyDenied(context, Manifest.permission.POST_NOTIFICATIONS)) {
            return null
        }

        val anyPermDenied = missingRequired.any { isPermissionPermanentlyDenied(context, it) } ||
            (missingRequired.isEmpty() && missingNotif && isPermissionPermanentlyDenied(context, Manifest.permission.POST_NOTIFICATIONS))

        val canFallbackAudio = request.mode == CallMode.VIDEO && hasMicPermission(context) &&
            !hasCameraPermission(context)

        return CallPermissionUiModel(
            request = request,
            missingRequired = missingRequired,
            missingOptionalNotifications = missingNotif,
            isPermanentlyDenied = anyPermDenied,
            canFallbackAudioOnly = canFallbackAudio
        )
    }

    fun permissionsToRequest(model: CallPermissionUiModel): Array<String> {
        val list = model.missingRequired.toMutableList()
        if (model.missingOptionalNotifications && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list.distinct().toTypedArray()
    }

    fun openAppSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}

@Composable
fun CallPermissionRationaleDialog(
    model: CallPermissionUiModel,
    onRequestPermissions: () -> Unit,
    onOpenSettings: () -> Unit,
    onContinueAudioOnly: () -> Unit,
    onDismiss: () -> Unit
) {
    val needsMic = Manifest.permission.RECORD_AUDIO in model.missingRequired
    val needsCam = Manifest.permission.CAMERA in model.missingRequired
    val needsNotif = model.missingOptionalNotifications

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = KnectSurface,
        titleContentColor = KnectOnBackground,
        textContentColor = KnectOnSurfaceVariant,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Filled.Call, contentDescription = null, tint = KnectVioletBright)
                Text(stringResource(R.string.call_perm_title), style = MaterialTheme.typography.titleLarge)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (model.isPermanentlyDenied) {
                        "Some permissions were turned off in Android settings. Open Settings → Permissions and enable them so your call stays active when minimized or locked."
                    } else {
                        "To keep calls reliable in the background and show live notification controls, Knect needs:"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = KnectOnSurfaceVariant
                )

                if (needsMic) {
                    PermissionExplainRow(
                        icon = Icons.Filled.Mic,
                        title = "Microphone",
                        body = "Transmits your voice and keeps the Android call service active when minimized."
                    )
                }
                if (needsCam) {
                    PermissionExplainRow(
                        icon = Icons.Filled.Videocam,
                        title = "Camera",
                        body = "Streams live video during calls and Picture-in-Picture (pauses safely when backgrounded)."
                    )
                }
                if (needsNotif) {
                    PermissionExplainRow(
                        icon = Icons.Filled.Notifications,
                        title = "Notifications",
                        body = "Shows ongoing call duration, Mute, End Call, and Return to Call when you switch apps."
                    )
                }
            }
        },
        confirmButton = {
            if (model.isPermanentlyDenied) {
                Button(
                    onClick = onOpenSettings,
                    colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("call_perm_settings_button")
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.call_perm_open_settings))
                }
            } else {
                Button(
                    onClick = onRequestPermissions,
                    colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("call_perm_grant_button")
                ) {
                    Text("Allow & Continue")
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (model.canFallbackAudioOnly) {
                    TextButton(
                        onClick = onContinueAudioOnly,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("call_perm_audio_only_button")
                    ) {
                        Text(stringResource(R.string.call_perm_continue_audio), color = KnectEmerald)
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("call_perm_cancel_button")
                ) {
                    Text(stringResource(R.string.action_cancel), color = KnectOnSurfaceVariant)
                }
            }
        }
    )
}

@Composable
private fun PermissionExplainRow(
    icon: ImageVector,
    title: String,
    body: String
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = KnectSurfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon, contentDescription = null, tint = KnectVioletBright, modifier = Modifier.size(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
                Text(body, style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
            }
        }
    }
}
