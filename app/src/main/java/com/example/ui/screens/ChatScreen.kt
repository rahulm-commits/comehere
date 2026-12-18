package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.*
import com.example.ui.components.KnectAvatar
import com.example.ui.components.KnectPhoto
import com.example.ui.theme.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

private val QUICK_STICKERS = listOf(
    Triple("Hype!", "🔥", "res://portrait_1"),
    Triple("GG Party", "🥳", "res://portrait_2"),
    Triple("Muah!", "😘", "res://portrait_3"),
    Triple("100%", "💯", "res://portrait_4"),
    Triple("Chill", "😎", "res://portrait_5"),
    Triple("Peace", "✌️", "res://portrait_6")
)

@Composable
fun ChatScreen(
    myUid: String,
    conversations: List<ConversationRecord>,
    allKnownProfiles: Map<String, PublicProfile>,
    activeConversationId: String?,
    pendingAccessCount: Int,
    sharedAccessCount: Int,
    messagesFlowProvider: (String) -> Flow<List<MessageRecord>>,
    onSelectConversation: (String?) -> Unit,
    onMarkSeen: (ConversationRecord) -> Unit,
    onSendMessage: (otherUid: String, text: String, mediaUrl: String, replyPreview: String?) -> Unit,
    onSendSticker: (otherUid: String, name: String, imageUrl: String, audioUrl: String) -> Unit,
    onEditMessage: (conversationId: String, msgId: String, newText: String) -> Unit,
    onDeleteMessage: (conversationId: String, msg: MessageRecord) -> Unit,
    onToggleReaction: (conversationId: String, msg: MessageRecord, emoji: String) -> Unit,
    onClearChat: (ConversationRecord) -> Unit,
    onCompressPhoto: suspend (Uri) -> Result<String>,
    onCallPeer: (PublicProfile, String) -> Unit,
    onViewProfile: (PublicProfile) -> Unit,
    onOpenMessageAccess: () -> Unit,
    onReportChat: (peerUid: String, convoId: String, summary: String, reason: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val visibleConvos = remember(conversations, myUid) {
        conversations.filter { myUid !in it.hiddenForUids }
    }
    val selectedConvo = visibleConvos.firstOrNull { it.id == activeConversationId }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(KnectBackground)
    ) {
        val isWide = maxWidth >= 720.dp
        if (isWide) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .width(340.dp)
                        .fillMaxHeight()
                ) {
                    ConversationListPane(
                        myUid = myUid,
                        conversations = visibleConvos,
                        allKnownProfiles = allKnownProfiles,
                        selectedId = selectedConvo?.id,
                        pendingAccessCount = pendingAccessCount,
                        sharedAccessCount = sharedAccessCount,
                        onSelectConversation = onSelectConversation,
                        onOpenMessageAccess = onOpenMessageAccess
                    )
                }
                VerticalDivider(color = KnectOutlineSubtle, thickness = 1.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    if (selectedConvo == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Select a conversation to start chatting",
                                style = MaterialTheme.typography.bodyLarge,
                                color = KnectOnSurfaceVariant
                            )
                        }
                    } else {
                        ConversationThreadPane(
                            myUid = myUid,
                            conversation = selectedConvo,
                            peer = resolvePeer(myUid, selectedConvo, allKnownProfiles),
                            messagesFlow = messagesFlowProvider(selectedConvo.id),
                            isCompactBack = false,
                            onBack = { onSelectConversation(null) },
                            onMarkSeen = { onMarkSeen(selectedConvo) },
                            onSendMessage = onSendMessage,
                            onSendSticker = onSendSticker,
                            onEditMessage = onEditMessage,
                            onDeleteMessage = onDeleteMessage,
                            onToggleReaction = onToggleReaction,
                            onClearChat = { onClearChat(selectedConvo) },
                            onCompressPhoto = onCompressPhoto,
                            onCallPeer = onCallPeer,
                            onViewProfile = onViewProfile,
                            onReportChat = onReportChat
                        )
                    }
                }
            }
        } else {
            if (selectedConvo == null) {
                ConversationListPane(
                    myUid = myUid,
                    conversations = visibleConvos,
                    allKnownProfiles = allKnownProfiles,
                    selectedId = null,
                    pendingAccessCount = pendingAccessCount,
                    sharedAccessCount = sharedAccessCount,
                    onSelectConversation = onSelectConversation,
                    onOpenMessageAccess = onOpenMessageAccess
                )
            } else {
                BackHandler { onSelectConversation(null) }
                ConversationThreadPane(
                    myUid = myUid,
                    conversation = selectedConvo,
                    peer = resolvePeer(myUid, selectedConvo, allKnownProfiles),
                    messagesFlow = messagesFlowProvider(selectedConvo.id),
                    isCompactBack = true,
                    onBack = { onSelectConversation(null) },
                    onMarkSeen = { onMarkSeen(selectedConvo) },
                    onSendMessage = onSendMessage,
                    onSendSticker = onSendSticker,
                    onEditMessage = onEditMessage,
                    onDeleteMessage = onDeleteMessage,
                    onToggleReaction = onToggleReaction,
                    onClearChat = { onClearChat(selectedConvo) },
                    onCompressPhoto = onCompressPhoto,
                    onCallPeer = onCallPeer,
                    onViewProfile = onViewProfile,
                    onReportChat = onReportChat
                )
            }
        }
    }
}

private fun resolvePeer(
    myUid: String,
    convo: ConversationRecord,
    profiles: Map<String, PublicProfile>
): PublicProfile {
    val peerUid = convo.participants.firstOrNull { it != myUid } ?: ""
    return profiles[peerUid] ?: PublicProfile(
        uid = peerUid,
        displayName = "Member",
        username = peerUid.take(8),
        photoUrl = "res://portrait_1"
    )
}

@Composable
private fun ConversationListPane(
    myUid: String,
    conversations: List<ConversationRecord>,
    allKnownProfiles: Map<String, PublicProfile>,
    selectedId: String?,
    pendingAccessCount: Int,
    sharedAccessCount: Int,
    onSelectConversation: (String?) -> Unit,
    onOpenMessageAccess: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.chat_title),
                style = MaterialTheme.typography.headlineSmall,
                color = KnectOnBackground
            )

            Surface(
                onClick = onOpenMessageAccess,
                shape = RoundedCornerShape(999.dp),
                color = KnectSurfaceContainerHigh,
                border = BorderStroke(
                    1.dp,
                    if (pendingAccessCount > 0) KnectGold.copy(alpha = 0.6f) else KnectEmerald.copy(alpha = 0.35f)
                ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("open_message_access_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Key, contentDescription = null, tint = KnectVioletBright, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Access" + if (pendingAccessCount + sharedAccessCount > 0) " (${pendingAccessCount + sharedAccessCount})" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = KnectOnBackground
                    )
                }
            }
        }

        if (conversations.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = KnectSurface,
                    border = BorderStroke(1.dp, KnectOutlineSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Forum, contentDescription = null, tint = KnectVioletBright, modifier = Modifier.size(36.dp))
                        Text(stringResource(R.string.chat_empty_title), style = MaterialTheme.typography.titleMedium, color = KnectOnBackground)
                        Text(stringResource(R.string.chat_empty_subtitle), style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(conversations, key = { it.id }) { convo ->
                    val peer = resolvePeer(myUid, convo, allKnownProfiles)
                    val isUnread = convo.lastSenderId != myUid && convo.lastMessageSeenAt == null
                    val isSelected = convo.id == selectedId
                    Surface(
                        onClick = { onSelectConversation(convo.id) },
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSelected) KnectSurfaceContainerHighest else KnectSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isUnread) KnectViolet.copy(alpha = 0.5f) else KnectOutlineSubtle
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("convo_item_${convo.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            KnectAvatar(peer.photoUrl, peer.displayName, size = 48.dp, isBoosted = peer.isBoosted)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = peer.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = KnectOnBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isUnread) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(KnectVioletBright)
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (convo.lastSenderId == myUid) {
                                        Icon(
                                            imageVector = if (convo.lastMessageSeenAt != null) Icons.Filled.DoneAll else Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = if (convo.lastMessageSeenAt != null) KnectEmeraldBright else KnectMuted,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                    Text(
                                        text = convo.lastMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isUnread) KnectOnBackground else KnectOnSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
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

@Composable
private fun ConversationThreadPane(
    myUid: String,
    conversation: ConversationRecord,
    peer: PublicProfile,
    messagesFlow: Flow<List<MessageRecord>>,
    isCompactBack: Boolean,
    onBack: () -> Unit,
    onMarkSeen: () -> Unit,
    onSendMessage: (otherUid: String, text: String, mediaUrl: String, replyPreview: String?) -> Unit,
    onSendSticker: (otherUid: String, name: String, imageUrl: String, audioUrl: String) -> Unit,
    onEditMessage: (conversationId: String, msgId: String, newText: String) -> Unit,
    onDeleteMessage: (conversationId: String, msg: MessageRecord) -> Unit,
    onToggleReaction: (conversationId: String, msg: MessageRecord, emoji: String) -> Unit,
    onClearChat: () -> Unit,
    onCompressPhoto: suspend (Uri) -> Result<String>,
    onCallPeer: (PublicProfile, String) -> Unit,
    onViewProfile: (PublicProfile) -> Unit,
    onReportChat: (peerUid: String, convoId: String, summary: String, reason: String) -> Unit
) {
    val messages by messagesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var draft by remember(conversation.id) { mutableStateOf("") }
    var replyTarget by remember(conversation.id) { mutableStateOf<MessageRecord?>(null) }
    var actionMsg by remember { mutableStateOf<MessageRecord?>(null) }
    var editMsg by remember { mutableStateOf<MessageRecord?>(null) }
    var editDraft by remember { mutableStateOf("") }
    var showStickers by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var reportOpen by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                onCompressPhoto(uri).onSuccess { dataUrl ->
                    onSendMessage(peer.uid, "", dataUrl, replyTarget?.text?.take(80))
                    replyTarget = null
                }
            }
        }
    }

    LaunchedEffect(conversation.id, messages.size) {
        onMarkSeen()
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Surface(color = KnectSurface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isCompactBack) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = KnectOnBackground)
                    }
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onViewProfile(peer) }
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    KnectAvatar(peer.photoUrl, peer.displayName, size = 38.dp)
                    Column {
                        Text(peer.displayName, style = MaterialTheme.typography.titleMedium, color = KnectOnBackground, maxLines = 1)
                        Text("@${peer.username}", style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant, maxLines = 1)
                    }
                }
                IconButton(onClick = { onCallPeer(peer, "audio") }) {
                    Icon(Icons.Filled.Call, contentDescription = "Voice call", tint = KnectOnBackground)
                }
                IconButton(onClick = { onCallPeer(peer, "video") }) {
                    Icon(Icons.Filled.Videocam, contentDescription = "Video call", tint = KnectVioletBright)
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Chat options", tint = KnectOnBackground)
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("View Full Profile") },
                            onClick = { menuExpanded = false; onViewProfile(peer) }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear Chat") },
                            onClick = { menuExpanded = false; onClearChat() }
                        )
                        DropdownMenuItem(
                            text = { Text("Report Conversation", color = KnectRose) },
                            onClick = { menuExpanded = false; reportOpen = true }
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = KnectOutlineSubtle)

        // Messages
        val visibleMessages = remember(messages, myUid) {
            messages.filter { myUid !in it.hiddenForUids }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(visibleMessages, key = { it.id }) { msg ->
                val mine = msg.senderId == myUid
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = if (mine) Alignment.End else Alignment.Start
                ) {
                    if (msg.callEvent != null && !msg.deletedForEveryone) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = KnectSurfaceContainerHigh,
                            border = BorderStroke(1.dp, KnectEmerald.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = null, tint = KnectEmerald, modifier = Modifier.size(16.dp))
                                Text(msg.text.ifBlank { "Call logged" }, style = MaterialTheme.typography.bodySmall, color = KnectOnBackground)
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (mine) 18.dp else 4.dp,
                                bottomEnd = if (mine) 4.dp else 18.dp
                            ),
                            color = if (msg.deletedForEveryone) KnectSurface else if (mine) KnectViolet else KnectSurfaceContainerHigh,
                            modifier = Modifier
                                .widthIn(max = 290.dp)
                                .clickable { if (!msg.deletedForEveryone) actionMsg = msg }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!msg.deletedForEveryone && !msg.replyPreview.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = KnectBackground.copy(alpha = 0.35f)
                                    ) {
                                        Text(
                                            text = msg.replyPreview,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = KnectOnSurfaceVariant,
                                            maxLines = 2,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (msg.deletedForEveryone) {
                                    Text(
                                        text = "Message deleted",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = KnectMuted
                                    )
                                } else {
                                    if (msg.mediaUrl.isNotBlank()) {
                                        KnectPhoto(
                                            photoUrl = msg.mediaUrl,
                                            contentDescription = msg.stickerName ?: "Photo",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(max = 220.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                        )
                                    }
                                    if (msg.text.isNotBlank()) {
                                        Text(
                                            text = msg.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = KnectOnBackground
                                        )
                                    }
                                    if (msg.editedAt != null) {
                                        Text("Edited", style = MaterialTheme.typography.labelSmall, color = KnectOnSurfaceVariant)
                                    }
                                }
                            }
                        }

                        if (!msg.deletedForEveryone && msg.reactions.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = KnectSurfaceContainerHighest,
                                border = BorderStroke(1.dp, KnectOutlineSubtle),
                                modifier = Modifier.padding(top = 2.dp)
                            ) {
                                Text(
                                    text = msg.reactions.values.joinToString(" "),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Sticker Drawer
        if (showStickers) {
            Surface(color = KnectSurface) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(QUICK_STICKERS) { (label, emoji, img) ->
                        Surface(
                            onClick = {
                                onSendSticker(peer.uid, "$emoji $label", img, "")
                                showStickers = false
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = KnectSurfaceContainerHigh,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(emoji, style = MaterialTheme.typography.titleMedium)
                                Text(label, style = MaterialTheme.typography.labelMedium, color = KnectOnBackground)
                            }
                        }
                    }
                }
            }
        }

        // Reply Banner
        replyTarget?.let { rep ->
            Surface(color = KnectSurfaceContainerHigh) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Replying: ${rep.text.ifBlank { "Photo" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = KnectOnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { replyTarget = null }) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel reply", tint = KnectOnSurfaceVariant)
                    }
                }
            }
        }

        // Composer
        Surface(color = KnectSurface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Icon(Icons.Filled.Image, contentDescription = "Attach photo", tint = KnectOnSurfaceVariant)
                }
                IconButton(onClick = { showStickers = !showStickers }) {
                    Icon(
                        Icons.Filled.EmojiEmotions,
                        contentDescription = "Stickers",
                        tint = if (showStickers) KnectGold else KnectOnSurfaceVariant
                    )
                }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it.take(1000) },
                    placeholder = { Text(stringResource(R.string.chat_input_placeholder), maxLines = 1) },
                    maxLines = 4,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.weight(1f).testTag("chat_message_input")
                )
                FilledIconButton(
                    onClick = {
                        val txt = draft.trim()
                        if (txt.isNotEmpty()) {
                            onSendMessage(peer.uid, txt, "", replyTarget?.text?.take(120))
                            draft = ""
                            replyTarget = null
                        }
                    },
                    enabled = draft.isNotBlank(),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = KnectViolet),
                    modifier = Modifier.size(48.dp).testTag("chat_send_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                }
            }
        }
    }

    // Message Action Dialog (React / Reply / Edit / Delete)
    actionMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { actionMsg = null },
            containerColor = KnectSurface,
            title = { Text("Message Actions", color = KnectOnBackground) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        listOf("👍", "❤️", "😂", "🔥", "😮").forEach { emo ->
                            Surface(
                                onClick = {
                                    onToggleReaction(conversation.id, msg, emo)
                                    actionMsg = null
                                },
                                shape = CircleShape,
                                color = KnectSurfaceContainerHigh,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) { Text(emo, style = MaterialTheme.typography.titleMedium) }
                            }
                        }
                    }
                    TextButton(onClick = { replyTarget = msg; actionMsg = null }) {
                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Reply")
                    }
                    if (msg.senderId == myUid && msg.mediaUrl.isBlank()) {
                        TextButton(onClick = {
                            editMsg = msg
                            editDraft = msg.text
                            actionMsg = null
                        }) {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Edit Message")
                        }
                    }
                    if (msg.senderId == myUid) {
                        TextButton(onClick = {
                            onDeleteMessage(conversation.id, msg)
                            actionMsg = null
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = KnectRose)
                            Spacer(Modifier.width(8.dp))
                            Text("Delete for Everyone", color = KnectRose)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { actionMsg = null }) { Text(stringResource(R.string.action_close)) }
            }
        )
    }

    editMsg?.let { msg ->
        AlertDialog(
            onDismissRequest = { editMsg = null },
            containerColor = KnectSurface,
            title = { Text("Edit Message", color = KnectOnBackground) },
            text = {
                OutlinedTextField(
                    value = editDraft,
                    onValueChange = { editDraft = it.take(1000) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditMessage(conversation.id, msg.id, editDraft)
                        editMsg = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KnectViolet)
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { editMsg = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (reportOpen) {
        AlertDialog(
            onDismissRequest = { reportOpen = false },
            containerColor = KnectSurface,
            title = { Text("Report ${peer.displayName}", color = KnectOnBackground) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "Harassment or abusive messages",
                        "Spam or scam links",
                        "Inappropriate media shared"
                    ).forEach { reason ->
                        OutlinedButton(
                            onClick = {
                                onReportChat(peer.uid, conversation.id, conversation.lastMessage, reason)
                                reportOpen = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(reason, color = KnectOnBackground)
                        }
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
