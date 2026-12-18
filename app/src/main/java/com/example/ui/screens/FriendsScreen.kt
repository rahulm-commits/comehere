package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.FriendshipRecord
import com.example.model.PublicProfile
import com.example.ui.components.KnectAvatar
import com.example.ui.theme.*

@Composable
fun FriendsScreen(
    pendingRequests: List<Pair<FriendshipRecord, PublicProfile>>,
    friends: List<Pair<FriendshipRecord, PublicProfile>>,
    onRespondRequest: (FriendshipRecord, Boolean) -> Unit,
    onMessageFriend: (PublicProfile) -> Unit,
    onCallFriend: (PublicProfile, String) -> Unit,
    onViewProfile: (PublicProfile) -> Unit,
    onRemoveFriend: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(KnectBackground)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.friends_title),
                style = MaterialTheme.typography.headlineSmall,
                color = KnectOnBackground
            )
        }

        if (pendingRequests.isNotEmpty()) {
            item {
                Text(
                    text = "${stringResource(R.string.friends_requests)} (${pendingRequests.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = KnectGold
                )
            }
            items(pendingRequests, key = { it.first.id }) { (fr, peer) ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = KnectSurface,
                    border = BorderStroke(1.dp, KnectGold.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(modifier = Modifier.clickable { onViewProfile(peer) }) {
                            KnectAvatar(peer.photoUrl, peer.displayName, size = 48.dp)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(peer.displayName, style = MaterialTheme.typography.titleMedium, color = KnectOnBackground)
                            Text("@${peer.username}", style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                        }
                        Button(
                            onClick = { onRespondRequest(fr, true) },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("accept_friend_${peer.uid}")
                        ) {
                            Text("Accept")
                        }
                        IconButton(onClick = { onRespondRequest(fr, false) }) {
                            Icon(Icons.Filled.Close, contentDescription = "Decline", tint = KnectRose)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "${stringResource(R.string.friends_list)} (${friends.size})",
                style = MaterialTheme.typography.labelLarge,
                color = KnectOnSurfaceVariant
            )
        }

        if (friends.isEmpty()) {
            item {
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
                        Icon(Icons.Filled.Group, contentDescription = null, tint = KnectVioletBright, modifier = Modifier.size(36.dp))
                        Text(
                            text = stringResource(R.string.friends_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = KnectOnSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(friends, key = { it.first.id }) { (fr, peer) ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = KnectSurface,
                    border = BorderStroke(1.dp, KnectOutlineSubtle),
                    modifier = Modifier.clickable { onViewProfile(peer) }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        KnectAvatar(peer.photoUrl, peer.displayName, size = 48.dp, isBoosted = peer.isBoosted)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(peer.displayName, style = MaterialTheme.typography.titleMedium, color = KnectOnBackground)
                            Text(
                                text = "@${peer.username}" + if (peer.location.isNotBlank()) " · ${peer.location}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = KnectOnSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onMessageFriend(peer) }) {
                            Icon(Icons.Filled.ChatBubble, contentDescription = "Message", tint = KnectVioletBright)
                        }
                        IconButton(onClick = { onCallFriend(peer, "video") }) {
                            Icon(Icons.Filled.Videocam, contentDescription = "Video call", tint = KnectEmerald)
                        }
                        IconButton(onClick = { onRemoveFriend(fr.id) }) {
                            Icon(Icons.Filled.PersonRemove, contentDescription = "Remove friend", tint = KnectMuted)
                        }
                    }
                }
            }
        }
    }
}
