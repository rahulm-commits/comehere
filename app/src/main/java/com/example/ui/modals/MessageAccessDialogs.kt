package com.example.ui.modals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.*
import com.example.ui.components.KnectAvatar
import com.example.ui.components.KnectPhoto
import com.example.ui.theme.*
import kotlinx.coroutines.flow.Flow

@Composable
fun MessageAccessDialog(
    myUid: String,
    grantsReceived: List<MessageAccessGrantRecord>,
    grantsSent: List<MessageAccessGrantRecord>,
    allKnownProfiles: Map<String, PublicProfile>,
    onGrantAccess: (viewerUid: String) -> Unit,
    onDeclineAccess: (viewerUid: String) -> Unit,
    onRevokeAccess: (ownerUid: String, viewerUid: String, currentStatus: String) -> Unit,
    onRequestAccess: (ownerUid: String, note: String) -> Unit,
    onOpenReadOnlyChats: (PublicProfile) -> Unit,
    onClose: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0 Shared, 1 Manage, 2 Ask Access
    var noteDraft by remember { mutableStateOf("") }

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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.chat_access_title), style = MaterialTheme.typography.headlineSmall, color = KnectOnBackground)
                        Text(stringResource(R.string.chat_access_subtitle), style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                    }
                    IconButton(onClick = onClose, modifier = Modifier.testTag("access_close_button")) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = KnectOnBackground)
                    }
                }

                TabRow(selectedTabIndex = tab, containerColor = KnectSurface) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Shared (${grantsSent.count { it.status == "granted" }})") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Manage (${grantsReceived.count { it.status == "pending" || it.status == "granted" }})") })
                    Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Ask Access") })
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (tab) {
                        0 -> {
                            val active = grantsSent.filter { it.status == "granted" }
                            if (active.isEmpty()) {
                                item {
                                    Text(
                                        "No shared inboxes yet. Request access from someone in the Ask Access tab.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = KnectOnSurfaceVariant
                                    )
                                }
                            } else {
                                items(active, key = { it.id }) { g ->
                                    val owner = allKnownProfiles[g.ownerUid] ?: PublicProfile(uid = g.ownerUid, displayName = "Member", photoUrl = "res://portrait_1")
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = KnectSurface,
                                        border = BorderStroke(1.dp, KnectEmerald.copy(alpha = 0.35f))
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            KnectAvatar(owner.photoUrl, owner.displayName, size = 44.dp)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(owner.displayName, style = MaterialTheme.typography.titleMedium, color = KnectOnBackground)
                                                Text("Read-only access active", style = MaterialTheme.typography.bodySmall, color = KnectEmerald)
                                            }
                                            Button(
                                                onClick = { onClose(); onOpenReadOnlyChats(owner) },
                                                shape = RoundedCornerShape(999.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) { Text("View") }
                                        }
                                    }
                                }
                            }
                        }

                        1 -> {
                            if (grantsReceived.isEmpty()) {
                                item {
                                    Text("No incoming access requests.", style = MaterialTheme.typography.bodyMedium, color = KnectOnSurfaceVariant)
                                }
                            } else {
                                items(grantsReceived, key = { it.id }) { g ->
                                    val viewer = allKnownProfiles[g.viewerUid] ?: PublicProfile(uid = g.viewerUid, displayName = "Member", photoUrl = "res://portrait_2")
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = KnectSurface,
                                        border = BorderStroke(1.dp, KnectOutlineSubtle)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                KnectAvatar(viewer.photoUrl, viewer.displayName, size = 42.dp)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(viewer.displayName, style = MaterialTheme.typography.titleMedium, color = KnectOnBackground)
                                                    Text("Status: ${g.status}", style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                                                }
                                            }
                                            if (g.note.isNotBlank()) {
                                                Text("\"${g.note}\"", style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (g.status == "pending") {
                                                    Button(
                                                        onClick = { onGrantAccess(g.viewerUid) },
                                                        shape = RoundedCornerShape(999.dp),
                                                        colors = ButtonDefaults.buttonColors(containerColor = KnectEmerald, contentColor = KnectBackground),
                                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                                    ) { Text("Grant", fontWeight = FontWeight.Bold) }
                                                    OutlinedButton(
                                                        onClick = { onDeclineAccess(g.viewerUid) },
                                                        shape = RoundedCornerShape(999.dp),
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    ) { Text("Decline", color = KnectRose) }
                                                } else if (g.status == "granted") {
                                                    OutlinedButton(
                                                        onClick = { onRevokeAccess(myUid, g.viewerUid, g.status) },
                                                        shape = RoundedCornerShape(999.dp),
                                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                                    ) { Text("Revoke Access", color = KnectRose) }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            item {
                                OutlinedTextField(
                                    value = noteDraft,
                                    onValueChange = { noteDraft = it.take(180) },
                                    label = { Text("Optional request note") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            val livePeers = allKnownProfiles.values.filter { it.uid != myUid && !it.isStarter }
                            items(livePeers, key = { it.uid }) { peer ->
                                val existing = grantsSent.firstOrNull { it.ownerUid == peer.uid }
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = KnectSurface,
                                    border = BorderStroke(1.dp, KnectOutlineSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        KnectAvatar(peer.photoUrl, peer.displayName, size = 42.dp)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(peer.displayName, style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
                                            Text("@${peer.username}", style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                                        }
                                        val isGranted = existing?.status == "granted"
                                        val isPending = existing?.status == "pending"
                                        Button(
                                            onClick = {
                                                if (isGranted) {
                                                    onClose(); onOpenReadOnlyChats(peer)
                                                } else if (!isPending) {
                                                    onRequestAccess(peer.uid, noteDraft)
                                                }
                                            },
                                            enabled = !isPending,
                                            shape = RoundedCornerShape(999.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isGranted) KnectEmerald else KnectViolet
                                            ),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                when {
                                                    isGranted -> "Open"
                                                    isPending -> "Pending"
                                                    else -> "Ask"
                                                }
                                            )
                                        }
                                    }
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
fun ReadOnlyMessagesDialog(
    owner: PublicProfile,
    allKnownProfiles: Map<String, PublicProfile>,
    conversationsFlow: Flow<List<ConversationRecord>>,
    messagesFlowProvider: (String) -> Flow<List<MessageRecord>>,
    onClose: () -> Unit
) {
    val conversations by conversationsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var selectedConvo by remember(owner.uid) { mutableStateOf<ConversationRecord?>(null) }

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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (selectedConvo != null) {
                            IconButton(onClick = { selectedConvo = null }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = KnectOnBackground)
                            }
                        }
                        Column {
                            Text("${owner.displayName}'s Inbox", style = MaterialTheme.typography.titleLarge, color = KnectOnBackground)
                            Surface(shape = RoundedCornerShape(999.dp), color = KnectEmeraldContainer) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Filled.Lock, contentDescription = null, tint = KnectEmerald, modifier = Modifier.size(12.dp))
                                    Text(stringResource(R.string.chat_readonly_badge), style = MaterialTheme.typography.labelSmall, color = KnectEmerald)
                                }
                            }
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = KnectOnBackground)
                    }
                }

                val convo = selectedConvo
                if (convo == null) {
                    if (conversations.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text("No conversations in this shared inbox.", color = KnectOnSurfaceVariant)
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(conversations, key = { it.id }) { c ->
                                val otherUid = c.participants.firstOrNull { it != owner.uid } ?: ""
                                val other = allKnownProfiles[otherUid] ?: PublicProfile(uid = otherUid, displayName = "Member", photoUrl = "res://portrait_1")
                                Surface(
                                    onClick = { selectedConvo = c },
                                    shape = RoundedCornerShape(16.dp),
                                    color = KnectSurface,
                                    border = BorderStroke(1.dp, KnectOutlineSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        KnectAvatar(other.photoUrl, other.displayName, size = 44.dp)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(other.displayName, style = MaterialTheme.typography.titleMedium, color = KnectOnBackground)
                                            Text(c.lastMessage, style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant, maxLines = 1)
                                        }
                                        Icon(Icons.Filled.Visibility, contentDescription = null, tint = KnectMuted)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val msgs by remember(convo.id) { messagesFlowProvider(convo.id) }
                        .collectAsStateWithLifecycle(initialValue = emptyList())
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(msgs, key = { it.id }) { msg ->
                            val fromOwner = msg.senderId == owner.uid
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = if (fromOwner) Alignment.End else Alignment.Start
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (fromOwner) KnectVioletContainer else KnectSurfaceContainerHigh,
                                    modifier = Modifier.widthIn(max = 280.dp)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        if (msg.mediaUrl.isNotBlank()) {
                                            KnectPhoto(msg.mediaUrl, "Photo", Modifier.fillMaxWidth().heightIn(max = 180.dp))
                                        }
                                        if (msg.text.isNotBlank()) {
                                            Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = KnectOnBackground)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = KnectSurfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = KnectMuted, modifier = Modifier.size(16.dp))
                        Text(stringResource(R.string.chat_readonly_footer), style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                    }
                }
            }
        }
    }
}
