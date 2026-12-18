package com.example.ui.modals

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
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
import com.example.R
import com.example.model.*
import com.example.ui.components.KnectAvatar
import com.example.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun AdminConsoleDialog(
    myUid: String,
    loadDashboard: suspend () -> Triple<
        Pair<List<ModerationReportDoc>, List<CarromReportItem>>,
        List<PublicProfile>,
        Triple<List<ModerationBanDoc>, List<AdminRoleDoc>, List<ModerationLogDoc>>
    >,
    onResolveReport: (reportId: String, status: String, note: String) -> Unit,
    onToggleBan: (targetUid: String, displayName: String, ban: Boolean, reason: String) -> Unit,
    onGrantModerator: (targetUid: String, email: String, name: String) -> Unit,
    onClose: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0 Reports, 1 Users, 2 Admins, 3 Logs
    var loading by remember { mutableStateOf(true) }
    var reports by remember { mutableStateOf<List<ModerationReportDoc>>(emptyList()) }
    var carromReports by remember { mutableStateOf<List<CarromReportItem>>(emptyList()) }
    var profiles by remember { mutableStateOf<List<PublicProfile>>(emptyList()) }
    var bans by remember { mutableStateOf<List<ModerationBanDoc>>(emptyList()) }
    var admins by remember { mutableStateOf<List<AdminRoleDoc>>(emptyList()) }
    var logs by remember { mutableStateOf<List<ModerationLogDoc>>(emptyList()) }
    var noteDraft by remember { mutableStateOf("") }
    var banReason by remember { mutableStateOf("Community guideline violation") }

    val scope = rememberCoroutineScope()

    fun refresh() {
        scope.launch {
            loading = true
            val (repPair, profList, metaTriple) = loadDashboard()
            reports = repPair.first
            carromReports = repPair.second
            profiles = profList
            bans = metaTriple.first
            admins = metaTriple.second
            logs = metaTriple.third
            loading = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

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
                    .widthIn(max = 640.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = KnectRose)
                        Text(stringResource(R.string.admin_console_title), style = MaterialTheme.typography.titleLarge, color = KnectOnBackground)
                    }
                    Row {
                        IconButton(onClick = { refresh() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Refresh", tint = KnectOnBackground)
                        }
                        IconButton(onClick = onClose, modifier = Modifier.testTag("admin_close_button")) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close), tint = KnectOnBackground)
                        }
                    }
                }

                TabRow(selectedTabIndex = tab, containerColor = KnectSurface) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Reports (${reports.count { it.status == "open" }})") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Users (${profiles.size})") })
                    Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Admins") })
                    Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Logs") })
                }

                if (loading) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = KnectViolet)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (tab) {
                            0 -> {
                                item {
                                    OutlinedTextField(
                                        value = noteDraft,
                                        onValueChange = { noteDraft = it.take(180) },
                                        label = { Text("Resolution note (applied to report actions)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (reports.isEmpty() && carromReports.isEmpty()) {
                                    item { Text("No moderation reports found.", color = KnectOnSurfaceVariant) }
                                }
                                items(reports, key = { it.id }) { rep ->
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = KnectSurface,
                                        border = BorderStroke(1.dp, if (rep.status == "open") KnectRose.copy(alpha = 0.45f) else KnectOutlineSubtle)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("${rep.category.uppercase()} · Target ${rep.targetUid.take(10)}", style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
                                                Text(rep.status.uppercase(), style = MaterialTheme.typography.labelSmall, color = if (rep.status == "open") KnectRose else KnectEmerald)
                                            }
                                            Text("Reason: ${rep.reason}", style = MaterialTheme.typography.bodySmall, color = KnectOnBackground)
                                            if (rep.contextSummary.isNotBlank()) {
                                                Text("Context: ${rep.contextSummary}", style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                                            }
                                            if (rep.status == "open") {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = {
                                                            onResolveReport(rep.id, "resolved", noteDraft.ifBlank { "Reviewed by admin" })
                                                            refresh()
                                                        },
                                                        shape = RoundedCornerShape(999.dp),
                                                        colors = ButtonDefaults.buttonColors(containerColor = KnectEmerald, contentColor = KnectBackground),
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    ) { Text("Resolve", fontWeight = FontWeight.Bold) }
                                                    OutlinedButton(
                                                        onClick = {
                                                            onResolveReport(rep.id, "dismissed", noteDraft.ifBlank { "Dismissed" })
                                                            refresh()
                                                        },
                                                        shape = RoundedCornerShape(999.dp),
                                                        modifier = Modifier.heightIn(min = 48.dp)
                                                    ) { Text("Dismiss", color = KnectOnSurfaceVariant) }
                                                }
                                            }
                                        }
                                    }
                                }
                                items(carromReports, key = { it.id }) { cr ->
                                    Surface(shape = RoundedCornerShape(16.dp), color = KnectSurface) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                            Text("CARROM REPORT · Match ${cr.matchId}", style = MaterialTheme.typography.labelMedium, color = KnectGold)
                                            Text(cr.reason, style = MaterialTheme.typography.bodySmall, color = KnectOnBackground)
                                        }
                                    }
                                }
                            }

                            1 -> {
                                item {
                                    OutlinedTextField(
                                        value = banReason,
                                        onValueChange = { banReason = it.take(180) },
                                        label = { Text("Ban reason") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                items(profiles, key = { it.uid }) { user ->
                                    val isBanned = bans.any { it.uid == user.uid && it.status == "banned" }
                                    Surface(
                                        shape = RoundedCornerShape(18.dp),
                                        color = KnectSurface,
                                        border = BorderStroke(1.dp, if (isBanned) KnectRose.copy(alpha = 0.5f) else KnectOutlineSubtle)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            KnectAvatar(user.photoUrl, user.displayName, size = 42.dp)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(user.displayName, style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
                                                Text("@${user.username} · ${if (isBanned) "BANNED" else "Active"}", style = MaterialTheme.typography.bodySmall, color = if (isBanned) KnectRose else KnectOnSurfaceVariant)
                                            }
                                            if (user.uid != myUid) {
                                                Button(
                                                    onClick = {
                                                        onToggleBan(user.uid, user.displayName, !isBanned, banReason)
                                                        refresh()
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = if (isBanned) KnectEmerald else KnectRose
                                                    ),
                                                    modifier = Modifier.heightIn(min = 48.dp)
                                                ) { Text(if (isBanned) "Unban" else "Ban") }
                                            }
                                        }
                                    }
                                }
                            }

                            2 -> {
                                items(admins, key = { it.uid }) { adm ->
                                    Surface(shape = RoundedCornerShape(16.dp), color = KnectSurface) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                            Text(adm.displayName, style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
                                            Text(adm.email.ifBlank { adm.uid }, style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                                        }
                                    }
                                }
                                item {
                                    Text("Grant Moderator Access", style = MaterialTheme.typography.titleSmall, color = KnectGold)
                                }
                                items(profiles.filter { p -> admins.none { it.uid == p.uid } && p.uid != myUid }, key = { "mod_${it.uid}" }) { user ->
                                    Surface(shape = RoundedCornerShape(16.dp), color = KnectSurface) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("${user.displayName} (@${user.username})", color = KnectOnBackground)
                                            OutlinedButton(
                                                onClick = {
                                                    onGrantModerator(user.uid, "", user.displayName)
                                                    refresh()
                                                },
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) { Text("Make Mod") }
                                        }
                                    }
                                }
                            }

                            else -> {
                                items(logs, key = { it.id }) { log ->
                                    Surface(shape = RoundedCornerShape(14.dp), color = KnectSurface) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                            Text("${log.action.uppercase()} · ${log.targetType}:${log.targetId.take(12)}", style = MaterialTheme.typography.labelMedium, color = KnectVioletBright)
                                            Text("${log.adminEmail}: ${log.details}", style = MaterialTheme.typography.bodySmall, color = KnectOnBackground)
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
