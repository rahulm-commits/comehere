package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PublicProfile
import com.example.model.ReactionRecord
import com.example.ui.components.KnectAvatar
import com.example.ui.components.KnectPhoto
import com.example.ui.theme.*

@Composable
fun ReactionsScreen(
    incoming: List<ReactionRecord>,
    sent: List<ReactionRecord>,
    allKnownProfiles: Map<String, PublicProfile>,
    onReveal: (String) -> Unit,
    onAccept: (ReactionRecord) -> Unit,
    onDismiss: (String) -> Unit,
    onOpenProfile: (PublicProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    var showIncoming by remember { mutableStateOf(true) }
    val activeList = if (showIncoming) incoming else sent

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(KnectBackground)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.reactions_title),
            style = MaterialTheme.typography.headlineSmall,
            color = KnectOnBackground
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KnectSurface)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(true to stringResource(R.string.reactions_incoming) + " (${incoming.size})", false to stringResource(R.string.reactions_sent) + " (${sent.size})")
                .forEach { (isIn, label) ->
                    val selected = showIncoming == isIn
                    Surface(
                        onClick = { showIncoming = isIn },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) KnectOnBackground else KnectSurface,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) KnectBackground else KnectOnSurfaceVariant,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
        }

        if (activeList.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = KnectSurface,
                    border = BorderStroke(1.dp, KnectOutlineSubtle),
                    modifier = Modifier.widthIn(max = 420.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Favorite, contentDescription = null, tint = KnectRose, modifier = Modifier.size(36.dp))
                        Text(
                            text = stringResource(R.string.reactions_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = KnectOnSurfaceVariant
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(activeList, key = { it.id }) { item ->
                    val otherUid = if (showIncoming) item.fromUid else item.toUid
                    val peer = allKnownProfiles[otherUid]
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = KnectSurface,
                        border = BorderStroke(
                            1.dp,
                            if (showIncoming && item.status == "pending") KnectViolet.copy(alpha = 0.4f) else KnectOutlineSubtle
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier.clickable {
                                        peer?.let(onOpenProfile)
                                    }
                                ) {
                                    KnectAvatar(
                                        photoUrl = if (showIncoming) item.fromPhoto.ifBlank { peer?.photoUrl ?: "" } else peer?.photoUrl ?: item.targetPhotoUrl,
                                        displayName = if (showIncoming) item.fromName else peer?.displayName ?: "Member",
                                        size = 48.dp
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (showIncoming) item.fromName else (peer?.displayName ?: "Member"),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = KnectOnBackground
                                    )
                                    val subtitle = buildString {
                                        if (item.emoji.isNotBlank()) append(item.emoji).append(" ")
                                        append(item.message.ifBlank { "Reacted to your photo" })
                                    }
                                    Text(
                                        text = if (showIncoming && !item.revealed && item.status == "pending") "Tap Reveal to view reaction" else subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = KnectOnSurfaceVariant
                                    )
                                }
                                if (item.targetPhotoUrl.isNotBlank()) {
                                    KnectPhoto(
                                        photoUrl = item.targetPhotoUrl,
                                        contentDescription = "Target photo",
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                    )
                                }
                            }

                            if (showIncoming) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!item.revealed && item.status == "pending") {
                                        Button(
                                            onClick = { onReveal(item.id) },
                                            shape = RoundedCornerShape(999.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("reveal_reaction_${item.id}")
                                        ) {
                                            Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Reveal")
                                        }
                                    } else {
                                        Button(
                                            onClick = { onAccept(item) },
                                            shape = RoundedCornerShape(999.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("accept_reaction_${item.id}")
                                        ) {
                                            Icon(Icons.Filled.ChatBubble, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (item.status == "accepted") "Open Chat" else "Reply & Chat")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { onDismiss(item.id) },
                                        shape = RoundedCornerShape(999.dp),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = KnectOnSurfaceVariant)
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = KnectSurfaceContainerHigh
                                ) {
                                    Text(
                                        text = "Status: ${item.status.replaceFirstChar { it.uppercase() }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (item.status == "accepted") KnectEmerald else KnectOnSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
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
