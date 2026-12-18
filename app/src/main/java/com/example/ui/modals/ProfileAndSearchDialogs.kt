package com.example.ui.modals

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.model.MessageAccessGrantRecord
import com.example.model.PublicProfile
import com.example.model.StarterCatalog
import com.example.ui.components.KnectAvatar
import com.example.ui.components.KnectPhoto
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun ProfileEditDialog(
    profile: PublicProfile?,
    email: String,
    isSaving: Boolean,
    onCompressPhoto: suspend (Uri) -> Result<String>,
    onSave: (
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
    ) -> Unit,
    onSignOut: () -> Unit,
    onClose: () -> Unit
) {
    var displayName by remember(profile) { mutableStateOf(profile?.displayName ?: "") }
    var username by remember(profile) { mutableStateOf(profile?.username ?: "") }
    var ageText by remember(profile) { mutableStateOf((profile?.age ?: 21).toString()) }
    var location by remember(profile) { mutableStateOf(profile?.location ?: "") }
    var bio by remember(profile) { mutableStateOf(profile?.bio ?: "") }
    var socialPlatform by remember(profile) { mutableStateOf(profile?.socialPlatform ?: "none") }
    var socialHandle by remember(profile) { mutableStateOf(profile?.socialHandle ?: "") }
    var selectedPhoto by remember(profile) {
        mutableStateOf(profile?.photoUrl?.ifBlank { "res://portrait_1" } ?: "res://portrait_1")
    }
    var interests by remember(profile) { mutableStateOf(profile?.interests ?: emptyList()) }
    var isDiscoverable by remember(profile) { mutableStateOf(profile?.isDiscoverable ?: true) }
    var photoBusy by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                photoBusy = true
                onCompressPhoto(uri).onSuccess { selectedPhoto = it }
                photoBusy = false
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            color = KnectBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Your Profile", style = MaterialTheme.typography.headlineSmall, color = KnectOnBackground)
                        Text(email, style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                    }
                    IconButton(onClick = onClose, modifier = Modifier.testTag("profile_close_button")) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = KnectOnBackground)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        KnectPhoto(
                            photoUrl = selectedPhoto,
                            contentDescription = "Profile photo",
                            fallbackInitial = displayName,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(20.dp))
                        )
                        Button(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !photoBusy,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (photoBusy) "Compressing..." else "Change Photo")
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(StarterCatalog.STARTER_PORTRAIT_KEYS) { key ->
                            val active = selectedPhoto == key
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(
                                        if (active) 2.dp else 1.dp,
                                        if (active) KnectVioletBright else KnectOutlineSubtle,
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable { selectedPhoto = key }
                            ) {
                                KnectPhoto(key, "Avatar option", Modifier.fillMaxSize())
                            }
                        }
                    }

                    OutlinedTextField(
                        value = displayName,
                        onValueChange = { displayName = it.take(60) },
                        label = { Text(stringResource(R.string.field_display_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it.take(32) },
                            label = { Text(stringResource(R.string.field_username)) },
                            prefix = { Text("@") },
                            singleLine = true,
                            modifier = Modifier.weight(1.4f)
                        )
                        OutlinedTextField(
                            value = ageText,
                            onValueChange = { ageText = it.filter { ch -> ch.isDigit() }.take(2) },
                            label = { Text(stringResource(R.string.field_age)) },
                            singleLine = true,
                            modifier = Modifier.weight(0.7f)
                        )
                    }
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it.take(80) },
                        label = { Text(stringResource(R.string.field_location)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = bio,
                        onValueChange = { bio = it.take(300) },
                        label = { Text(stringResource(R.string.field_bio)) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(stringResource(R.string.field_interests), style = MaterialTheme.typography.labelLarge, color = KnectOnBackground)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(StarterCatalog.INTEREST_SUGGESTIONS) { tag ->
                            val picked = tag in interests
                            FilterChip(
                                selected = picked,
                                onClick = {
                                    interests = if (picked) interests - tag else if (interests.size < 8) interests + tag else interests
                                },
                                label = { Text(tag) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("instagram" to "Instagram", "snapchat" to "Snapchat", "none" to "Hidden").forEach { (id, lbl) ->
                            FilterChip(
                                selected = socialPlatform == id,
                                onClick = { socialPlatform = id },
                                label = { Text(lbl) }
                            )
                        }
                    }
                    if (socialPlatform != "none") {
                        OutlinedTextField(
                            value = socialHandle,
                            onValueChange = { socialHandle = it.take(50) },
                            label = { Text(stringResource(R.string.field_social_handle)) },
                            prefix = { Text("@") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.field_discoverable), color = KnectOnBackground)
                        Switch(checked = isDiscoverable, onCheckedChange = { isDiscoverable = it })
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onSignOut,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(1.dp, KnectRose.copy(alpha = 0.45f)),
                        modifier = Modifier.heightIn(min = 50.dp).testTag("profile_sign_out_button")
                    ) {
                        Text(stringResource(R.string.action_sign_out), color = KnectRose)
                    }
                    Button(
                        onClick = {
                            val age = (ageText.toIntOrNull() ?: 21).coerceIn(18, 99)
                            onSave(
                                displayName, username, age, location, bio,
                                socialHandle, socialPlatform, selectedPhoto, listOf(selectedPhoto),
                                interests, isDiscoverable
                            )
                            onClose()
                        },
                        enabled = !isSaving && displayName.isNotBlank(),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                        modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("profile_save_button")
                    ) {
                        Text(if (isSaving) "Saving..." else stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun FullProfileDialog(
    profile: PublicProfile,
    myUid: String,
    grantSent: MessageAccessGrantRecord?,
    onMessage: (PublicProfile) -> Unit,
    onCall: (PublicProfile, String) -> Unit,
    onAddFriend: (PublicProfile) -> Unit,
    onRequestAccess: (String) -> Unit,
    onOpenReadOnlyChats: (PublicProfile) -> Unit,
    onReport: (targetUid: String, reason: String) -> Unit,
    onClose: () -> Unit
) {
    val photos = remember(profile) {
        (profile.photos + profile.photoUrl).filter { it.isNotBlank() }.distinct().ifEmpty { listOf("res://portrait_1") }
    }
    var photoIdx by remember(profile.uid) { mutableIntStateOf(0) }
    var reportOpen by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            color = KnectBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${profile.displayName}, ${profile.age}", style = MaterialTheme.typography.headlineSmall, color = KnectOnBackground)
                    Row {
                        if (profile.uid != myUid) {
                            IconButton(onClick = { reportOpen = true }) {
                                Icon(Icons.Filled.Flag, contentDescription = "Report profile", tint = KnectRose)
                            }
                        }
                        IconButton(onClick = onClose, modifier = Modifier.testTag("full_profile_close_button")) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = KnectOnBackground)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.9f)
                        .clip(RoundedCornerShape(24.dp))
                ) {
                    KnectPhoto(
                        photoUrl = photos[photoIdx.coerceIn(0, photos.lastIndex)],
                        contentDescription = profile.displayName,
                        fallbackInitial = profile.displayName,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (photos.size > 1) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            photos.forEachIndexed { idx, _ ->
                                Surface(
                                    onClick = { photoIdx = idx },
                                    shape = CircleShape,
                                    color = if (idx == photoIdx) KnectViolet else KnectSurface.copy(alpha = 0.7f),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(28.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("${idx + 1}", style = MaterialTheme.typography.labelSmall, color = KnectOnBackground)
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "@${profile.username}" + if (profile.location.isNotBlank()) " · ${profile.location}" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = KnectOnSurfaceVariant
                )

                if (profile.bio.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(18.dp), color = KnectSurface, modifier = Modifier.fillMaxWidth()) {
                        Text(profile.bio, style = MaterialTheme.typography.bodyLarge, color = KnectOnBackground, modifier = Modifier.padding(14.dp))
                    }
                }

                if (profile.interests.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(profile.interests) { tag ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = KnectSurfaceContainerHigh,
                                border = BorderStroke(1.dp, KnectOutlineSubtle)
                            ) {
                                Text(tag, style = MaterialTheme.typography.labelMedium, color = KnectOnBackground, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
                            }
                        }
                    }
                }

                if (profile.socialPlatform != "none" && profile.socialHandle.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = KnectVioletContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.AlternateEmail, contentDescription = null, tint = KnectVioletBright, modifier = Modifier.size(18.dp))
                            Text("${profile.socialPlatform.replaceFirstChar { it.uppercase() }}: @${profile.socialHandle}", color = KnectOnBackground)
                        }
                    }
                }

                if (profile.uid != myUid) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onClose(); onMessage(profile) },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.ChatBubble, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Message")
                        }
                        OutlinedButton(
                            onClick = { onAddFriend(profile) },
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Friend")
                        }
                        IconButton(onClick = { onClose(); onCall(profile, "video") }) {
                            Icon(Icons.Filled.Videocam, contentDescription = "Video call", tint = KnectEmerald)
                        }
                    }

                    if (!profile.isStarter) {
                        when (grantSent?.status) {
                            "granted" -> Button(
                                onClick = { onClose(); onOpenReadOnlyChats(profile) },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = KnectEmeraldContainer, contentColor = KnectEmerald),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Visibility, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Open Read-Only Messages")
                            }
                            "pending" -> OutlinedButton(
                                onClick = {},
                                enabled = false,
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Text("Message Access Request Pending")
                            }
                            else -> OutlinedButton(
                                onClick = { onRequestAccess(profile.uid) },
                                shape = RoundedCornerShape(999.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Request Read-Only Message Access")
                            }
                        }
                    }
                }
            }
        }
    }

    if (reportOpen) {
        AlertDialog(
            onDismissRequest = { reportOpen = false },
            containerColor = KnectSurface,
            title = { Text("Report ${profile.displayName}", color = KnectOnBackground) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Fake or impersonated profile", "Inappropriate photos or bio", "Harassment or spam").forEach { reason ->
                        OutlinedButton(
                            onClick = {
                                onReport(profile.uid, reason)
                                reportOpen = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(reason, color = KnectOnBackground) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { reportOpen = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}

@Composable
fun SearchUsersDialog(
    allProfiles: List<PublicProfile>,
    myUid: String,
    onSelectProfile: (PublicProfile) -> Unit,
    onMessage: (PublicProfile) -> Unit,
    onClose: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query, allProfiles, myUid) {
        val q = query.trim().lowercase()
        val combined = (allProfiles + StarterCatalog.STARTER_PROFILES).distinctBy { it.uid }.filter { it.uid != myUid }
        if (q.isEmpty()) combined.take(25)
        else combined.filter {
            it.displayName.lowercase().contains(q) ||
                it.username.lowercase().contains(q) ||
                it.interests.any { t -> t.lowercase().contains(q) }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().safeDrawingPadding(),
            color = KnectBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.search_title), style = MaterialTheme.typography.headlineSmall, color = KnectOnBackground)
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = KnectOnBackground)
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it.take(60) },
                    placeholder = { Text(stringResource(R.string.search_placeholder)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("search_users_input")
                )
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filtered, key = { it.uid }) { user ->
                        Surface(
                            onClick = { onClose(); onSelectProfile(user) },
                            shape = RoundedCornerShape(18.dp),
                            color = KnectSurface,
                            border = BorderStroke(1.dp, KnectOutlineSubtle)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                KnectAvatar(user.photoUrl, user.displayName, size = 46.dp, isBoosted = user.isBoosted)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(user.displayName, style = MaterialTheme.typography.titleMedium, color = KnectOnBackground)
                                    Text("@${user.username}", style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { onClose(); onMessage(user) }) {
                                    Icon(Icons.Filled.ChatBubble, contentDescription = "Message", tint = KnectVioletBright)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CoinsAndBoostDialog(
    coins: Int,
    isBoosted: Boolean,
    onClaimDaily: () -> Unit,
    onBoostProfile: () -> Unit,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = KnectSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Bolt, contentDescription = null, tint = KnectGold)
                Text(stringResource(R.string.coins_title), color = KnectOnBackground)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = KnectGoldContainer,
                    border = BorderStroke(1.dp, KnectGold.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "$coins",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.displaySmall,
                            color = KnectGold,
                            fontWeight = FontWeight.Bold
                        )
                        Text("Available Knect Coins", style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                    }
                }
                Button(
                    onClick = onClaimDaily,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KnectGold, contentColor = KnectBackground),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text("Claim +100 Bonus Coins", fontWeight = FontWeight.Bold)
                }
                Button(
                    onClick = onBoostProfile,
                    enabled = !isBoosted && coins >= 50,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text(if (isBoosted) "Profile Already Boosted" else "Boost Profile (50 Coins)")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) }
        }
    )
}
