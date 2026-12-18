package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import com.example.R
import com.example.model.PublicProfile
import com.example.ui.components.KnectPhoto
import com.example.ui.theme.*

@Composable
fun SwipeScreen(
    deck: List<PublicProfile>,
    onSwipe: (PublicProfile, Boolean) -> Unit,
    onSendReaction: (PublicProfile, String, String) -> Unit,
    onAddFriend: (PublicProfile) -> Unit,
    onOpenMessage: (PublicProfile) -> Unit,
    onViewFullProfile: (PublicProfile) -> Unit,
    onResetPasses: () -> Unit,
    modifier: Modifier = Modifier
) {
    val current = deck.firstOrNull()
    var photoIndex by remember(current?.uid) { mutableIntStateOf(0) }
    var reactionTarget by remember { mutableStateOf<PublicProfile?>(null) }
    var reactionEmoji by remember { mutableStateOf("🔥") }
    var reactionNote by remember { mutableStateOf("") }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(KnectBackground)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        if (current == null) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = KnectSurface,
                border = BorderStroke(1.dp, KnectOutlineSubtle),
                modifier = Modifier.widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(KnectVioletContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Explore,
                            contentDescription = null,
                            tint = KnectVioletBright,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.discover_empty_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = KnectOnBackground
                    )
                    Text(
                        text = stringResource(R.string.discover_empty_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = KnectOnSurfaceVariant
                    )
                    Button(
                        onClick = onResetPasses,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("discover_reset_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.discover_reset_passes))
                    }
                }
            }
        } else {
            val photos = remember(current) {
                (current.photos + current.photoUrl).filter { it.isNotBlank() }.distinct().ifEmpty { listOf("res://portrait_1") }
            }
            val safeIdx = photoIndex.coerceIn(0, photos.lastIndex)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Hero Discovery Card
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(KnectSurface)
                ) {
                    KnectPhoto(
                        photoUrl = photos[safeIdx],
                        contentDescription = "${current.displayName} photo",
                        fallbackInitial = current.displayName,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Left / Right tap zones for photos
                    Row(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { if (safeIdx > 0) photoIndex = safeIdx - 1 }
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable { if (safeIdx < photos.lastIndex) photoIndex = safeIdx + 1 }
                        )
                    }

                    // Photo Progress Pills
                    if (photos.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .align(Alignment.TopCenter),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            photos.forEachIndexed { idx, _ ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(
                                            if (idx == safeIdx) KnectOnBackground else KnectOnBackground.copy(alpha = 0.3f)
                                        )
                                )
                            }
                        }
                    }

                    // Bottom Gradient & Info
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        KnectBackground.copy(alpha = 0f),
                                        KnectBackground.copy(alpha = 0.72f),
                                        KnectBackground.copy(alpha = 0.95f)
                                    )
                                )
                            )
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (current.isBoosted) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = KnectVioletContainer,
                                            border = BorderStroke(1.dp, KnectViolet.copy(alpha = 0.6f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = KnectGold, modifier = Modifier.size(12.dp))
                                                Text(
                                                    stringResource(R.string.discover_boosted_badge),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = KnectGold
                                                )
                                            }
                                        }
                                    }
                                    if (current.isStarter) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = KnectSurfaceContainerHigh
                                        ) {
                                            Text(
                                                "Featured",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = KnectOnSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "${current.displayName}, ${current.age}",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = KnectOnBackground
                                )
                                Text(
                                    text = "@${current.username}" + if (current.location.isNotBlank()) " · ${current.location}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = KnectOnSurfaceVariant
                                )
                            }

                            IconButton(
                                onClick = { onViewFullProfile(current) },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(KnectSurfaceContainerHigh.copy(alpha = 0.85f))
                                    .testTag("discover_full_profile_button")
                            ) {
                                Icon(Icons.Filled.Info, contentDescription = "View full profile", tint = KnectOnBackground)
                            }
                        }

                        if (current.bio.isNotBlank()) {
                            Text(
                                text = current.bio,
                                style = MaterialTheme.typography.bodyMedium,
                                color = KnectOnBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (current.interests.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(current.interests) { tag ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = KnectSurfaceContainerHigh.copy(alpha = 0.85f),
                                        border = BorderStroke(1.dp, KnectOutlineSubtle)
                                    ) {
                                        Text(
                                            text = tag,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = KnectOnBackground,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Quick Photo Emoji Reaction Strip
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf("🔥", "😍", "✨", "👋", "😂", "🎵")) { emoji ->
                                Surface(
                                    onClick = {
                                        reactionEmoji = emoji
                                        reactionNote = ""
                                        reactionTarget = current
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = KnectSurfaceContainerHighest.copy(alpha = 0.9f),
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(text = emoji, style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Action Row (all >= 48.dp touch targets)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledIconButton(
                        onClick = { onSwipe(current, false) },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = KnectSurfaceContainerHigh,
                            contentColor = KnectRose
                        ),
                        modifier = Modifier.size(56.dp).testTag("swipe_pass_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.discover_pass), modifier = Modifier.size(26.dp))
                    }

                    FilledIconButton(
                        onClick = { onOpenMessage(current) },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = KnectSurfaceContainerHigh,
                            contentColor = KnectSky
                        ),
                        modifier = Modifier.size(50.dp).testTag("swipe_message_button")
                    ) {
                        Icon(Icons.Filled.ChatBubble, contentDescription = stringResource(R.string.discover_message))
                    }

                    FilledIconButton(
                        onClick = {
                            reactionEmoji = "🔥"
                            reactionNote = ""
                            reactionTarget = current
                        },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = KnectVioletContainer,
                            contentColor = KnectGold
                        ),
                        modifier = Modifier.size(52.dp).testTag("swipe_react_button")
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = stringResource(R.string.discover_super_react))
                    }

                    FilledIconButton(
                        onClick = { onAddFriend(current) },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = KnectSurfaceContainerHigh,
                            contentColor = KnectEmerald
                        ),
                        modifier = Modifier.size(50.dp).testTag("swipe_add_friend_button")
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = stringResource(R.string.discover_add_friend))
                    }

                    FilledIconButton(
                        onClick = { onSwipe(current, true) },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = KnectViolet,
                            contentColor = KnectOnViolet
                        ),
                        modifier = Modifier.size(56.dp).testTag("swipe_like_button")
                    ) {
                        Icon(Icons.Filled.Favorite, contentDescription = stringResource(R.string.discover_like), modifier = Modifier.size(26.dp))
                    }
                }
            }
        }
    }

    // Photo Reaction Compose Sheet
    reactionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { reactionTarget = null },
            containerColor = KnectSurface,
            title = {
                Text(
                    text = "React to ${target.displayName} $reactionEmoji",
                    color = KnectOnBackground
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("🔥", "😍", "✨", "👋", "😂", "❤️").forEach { emo ->
                            FilterChip(
                                selected = reactionEmoji == emo,
                                onClick = { reactionEmoji = emo },
                                label = { Text(emo) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = reactionNote,
                        onValueChange = { reactionNote = it.take(240) },
                        label = { Text("Icebreaker note (optional)") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSendReaction(target, reactionEmoji, reactionNote)
                        reactionTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KnectViolet)
                ) {
                    Text(stringResource(R.string.action_send))
                }
            },
            dismissButton = {
                TextButton(onClick = { reactionTarget = null }) {
                    Text(stringResource(R.string.action_cancel), color = KnectOnSurfaceVariant)
                }
            }
        )
    }
}
