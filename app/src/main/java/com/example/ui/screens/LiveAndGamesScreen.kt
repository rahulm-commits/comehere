package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.*
import com.example.ui.components.KnectAvatar
import com.example.ui.theme.*

@Composable
fun LiveAndGamesScreen(
    liveRooms: List<LiveRoomLocal>,
    carromProfile: CarromProfileDoc?,
    carromVault: CarromVaultDoc?,
    onCreateLiveRoom: (title: String, mode: String, isPrivate: Boolean) -> Unit,
    onLaunchCarromBoard: () -> Unit,
    onOpenCarromHub: () -> Unit,
    onLaunchPlatoGame: (PlatoGameType) -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedCategory by remember { mutableStateOf("All") }
    var goLiveOpen by remember { mutableStateOf(false) }
    var activeRoom by remember { mutableStateOf<LiveRoomLocal?>(null) }

    val filteredGames = remember(selectedCategory) {
        if (selectedCategory == "All") PlatoGameType.entries
        else PlatoGameType.entries.filter { it.category == selectedCategory }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(KnectBackground)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header + Go Live CTA
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.live_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = KnectOnBackground
                )
                Button(
                    onClick = { goLiveOpen = true },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KnectRose),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("go_live_button")
                ) {
                    Icon(Icons.Filled.Sensors, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.live_go_live))
                }
            }
        }

        // Featured Carrom Arena Banner
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = KnectSurface,
                border = BorderStroke(1.dp, KnectGold.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    KnectGoldContainer.copy(alpha = 0.65f),
                                    KnectVioletContainer.copy(alpha = 0.55f)
                                )
                            )
                        )
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "CARROM ARENA PRO",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = KnectGold
                            )
                            Text(
                                text = stringResource(R.string.live_carrom_cta),
                                style = MaterialTheme.typography.headlineSmall,
                                color = KnectOnBackground
                            )
                            Text(
                                text = "ELO ${carromProfile?.elo ?: 1000} · Lv.${carromProfile?.level ?: 1} · ${carromVault?.virtualCoins ?: 250} Carrom Coins",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = KnectOnSurfaceVariant
                            )
                        }
                        Icon(Icons.Filled.Stars, contentDescription = null, tint = KnectGold, modifier = Modifier.size(36.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onLaunchCarromBoard,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = KnectGold, contentColor = KnectBackground),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("play_carrom_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Play Match", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onOpenCarromHub,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, KnectGold.copy(alpha = 0.5f)),
                            modifier = Modifier.heightIn(min = 48.dp).testTag("carrom_hub_button")
                        ) {
                            Text("Shop & Ranks", color = KnectGold)
                        }
                    }
                }
            }
        }

        // Live Rooms Feed
        item {
            Text(
                text = stringResource(R.string.live_rooms_title),
                style = MaterialTheme.typography.titleLarge,
                color = KnectOnBackground
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(liveRooms, key = { it.id }) { room ->
                    Surface(
                        onClick = { activeRoom = room },
                        shape = RoundedCornerShape(22.dp),
                        color = KnectSurface,
                        border = BorderStroke(1.dp, KnectOutlineSubtle),
                        modifier = Modifier.width(230.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = KnectRoseContainer
                                ) {
                                    Text(
                                        text = room.mode.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = KnectRose,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = "${room.participantCount} live",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KnectEmeraldBright
                                )
                            }
                            Text(
                                text = room.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = KnectOnBackground,
                                maxLines = 2
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                KnectAvatar(room.hostPhoto, room.hostName, size = 28.dp, isOnline = true)
                                Text(room.hostName, style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        // Plato Party Games Arcade
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.live_arcade_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = KnectOnBackground
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("All", "Board", "Card", "Strategy", "Party")) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }
        }

        items(filteredGames.chunked(2)) { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { game ->
                    Surface(
                        onClick = {
                            if (game == PlatoGameType.CARROMS) onLaunchCarromBoard()
                            else onLaunchPlatoGame(game)
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = KnectSurface,
                        border = BorderStroke(1.dp, KnectOutlineSubtle),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("game_card_${game.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = KnectVioletContainer
                                ) {
                                    Text(
                                        text = game.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = KnectVioletBright,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = game.category,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KnectMuted
                                )
                            }
                            Text(
                                text = game.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = KnectOnBackground
                            )
                            Text(
                                text = game.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = KnectOnSurfaceVariant,
                                maxLines = 2
                            )
                            Text(
                                text = "Play vs Bot · ${game.playersLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = KnectEmerald
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    if (goLiveOpen) {
        var title by remember { mutableStateOf("") }
        var mode by remember { mutableStateOf("audio") }
        var isPrivate by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { goLiveOpen = false },
            containerColor = KnectSurface,
            title = { Text("Start a Live Room", color = KnectOnBackground) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it.take(60) },
                        label = { Text("Room title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("audio" to "Audio", "video" to "Video", "screen" to "Screen").forEach { (id, lbl) ->
                            FilterChip(selected = mode == id, onClick = { mode = id }, label = { Text(lbl) })
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Friends-only room", color = KnectOnBackground)
                        Switch(checked = isPrivate, onCheckedChange = { isPrivate = it })
                    }
                    Text(
                        text = "Note: Live stage runs locally; multi-device WebRTC streaming requires connecting the WebSocket signaling server.",
                        style = MaterialTheme.typography.bodySmall,
                        color = KnectOnSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateLiveRoom(title, mode, isPrivate)
                        goLiveOpen = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = KnectRose)
                ) { Text("Go Live") }
            },
            dismissButton = {
                TextButton(onClick = { goLiveOpen = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    activeRoom?.let { room ->
        AlertDialog(
            onDismissRequest = { activeRoom = null },
            containerColor = KnectSurface,
            title = { Text(room.title, color = KnectOnBackground) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KnectAvatar(room.hostPhoto, room.hostName, size = 44.dp, isOnline = true)
                        Column {
                            Text("Hosted by ${room.hostName}", style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
                            Text("${room.mode.uppercase()} Stage · ${room.participantCount} participants", style = MaterialTheme.typography.bodySmall, color = KnectEmerald)
                        }
                    }
                    Text(
                        "Cross-device live media requires the optional Node WebSocket/WebRTC server. Meanwhile you can launch any Plato game directly from the Arcade below!",
                        style = MaterialTheme.typography.bodySmall,
                        color = KnectOnSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { activeRoom = null }, colors = ButtonDefaults.buttonColors(containerColor = KnectViolet)) {
                    Text("Leave Stage")
                }
            }
        )
    }
}
