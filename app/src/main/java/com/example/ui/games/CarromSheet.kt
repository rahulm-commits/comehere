package com.example.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.CarromMatchUiState
import com.example.data.CarromPhysics
import com.example.model.*
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import kotlin.math.hypot

@Composable
fun CarromBoardDialog(
    profile: CarromProfileDoc?,
    onRecordOutcome: (
        matchId: String,
        mode: String,
        ruleset: String,
        didWin: Boolean,
        myPocketed: Int,
        coveredQueen: Boolean,
        shotsCount: Int,
        durationSec: Int,
        winnerName: String,
        summary: String
    ) -> Unit,
    onClose: () -> Unit
) {
    val boardTheme = CarromCatalog.getBoardTheme(profile?.equippedBoard)
    val strikerSkin = CarromCatalog.getStrikerSkin(profile?.equippedStriker)

    var ruleset by remember { mutableStateOf(CarromRuleset.OFFICIAL) }
    var vsBot by remember { mutableStateOf(true) }
    var match by remember {
        mutableStateOf(
            CarromMatchUiState(
                coins = CarromPhysics.createInitialRack(),
                ruleset = ruleset,
                mode = "practice"
            )
        )
    }
    var outcomeSaved by remember(match.matchId) { mutableStateOf(false) }
    var dragOrigin by remember { mutableStateOf<Offset?>(null) }
    var dragCurrent by remember { mutableStateOf<Offset?>(null) }

    // Turn tracking inside a shot
    var shotPocketed by remember { mutableStateOf<List<CoinKind>>(emptyList()) }

    fun resetMatch(newRuleset: CarromRuleset = ruleset, bot: Boolean = vsBot) {
        ruleset = newRuleset
        vsBot = bot
        shotPocketed = emptyList()
        dragOrigin = null
        dragCurrent = null
        match = CarromMatchUiState(
            matchId = "match_${System.currentTimeMillis()}",
            coins = CarromPhysics.createInitialRack(),
            ruleset = newRuleset,
            mode = if (bot) "practice" else "friends"
        )
    }

    fun launchStriker(vx: Float, vy: Float) {
        if (match.isMoving || match.winnerTeam != null) return
        val yBaseline = if (match.currentTurnIsPlayer1) 0.80f else 0.20f
        val striker = CarromCoin(
            id = "striker",
            kind = CoinKind.STRIKER,
            x = match.strikerX,
            y = yBaseline,
            vx = vx,
            vy = vy,
            radius = CarromPhysics.STRIKER_RADIUS
        )
        shotPocketed = emptyList()
        match = match.copy(
            coins = match.coins.filter { it.kind != CoinKind.STRIKER } + striker,
            shotsCount = match.shotsCount + 1,
            isMoving = true
        )
    }

    // 60fps physics loop while coins are moving
    LaunchedEffect(match.isMoving) {
        if (!match.isMoving) return@LaunchedEffect
        val pocketedThisShot = mutableListOf<CoinKind>()
        var currentCoins = match.coins

        while (CarromPhysics.isMoving(currentCoins)) {
            val (nextCoins, newlyPocketed) = CarromPhysics.stepPhysics(currentCoins)
            currentCoins = nextCoins
            newlyPocketed.forEach { pocketedThisShot.add(it.kind) }
            match = match.copy(coins = currentCoins)
            delay(16L)
        }

        // Shot settled -> apply turn & scoring rules
        val shooterTeam = if (match.currentTurnIsPlayer1) 1 else 2
        val oppTeam = if (shooterTeam == 1) 2 else 1
        var p1Kind = match.player1Kind
        var p2Kind = match.player2Kind

        if (p1Kind == null) {
            val firstColor = pocketedThisShot.firstOrNull { it == CoinKind.WHITE || it == CoinKind.BLACK }
            if (firstColor != null) {
                if (shooterTeam == 1) {
                    p1Kind = firstColor
                    p2Kind = if (firstColor == CoinKind.WHITE) CoinKind.BLACK else CoinKind.WHITE
                } else {
                    p2Kind = firstColor
                    p1Kind = if (firstColor == CoinKind.WHITE) CoinKind.BLACK else CoinKind.WHITE
                }
            }
        }

        val myKind = if (shooterTeam == 1) p1Kind else p2Kind
        val strikerFoul = CoinKind.STRIKER in pocketedThisShot
        val pocketedMyCoin = myKind != null && pocketedThisShot.any { it == myKind }
        val pocketedQueen = CoinKind.QUEEN in pocketedThisShot

        var nextCoins = currentCoins.filter { it.kind != CoinKind.STRIKER }
        var queenOwner = match.queenOwnerTeam
        var queenPending = match.queenPendingCoverBy

        if (pocketedQueen && !strikerFoul) {
            if (pocketedMyCoin) {
                queenOwner = shooterTeam
                queenPending = null
            } else {
                queenPending = shooterTeam
            }
        } else if (queenPending == shooterTeam) {
            if (pocketedMyCoin && !strikerFoul) {
                queenOwner = shooterTeam
                queenPending = null
            } else {
                // Return queen to center
                nextCoins = nextCoins.map {
                    if (it.kind == CoinKind.QUEEN) it.copy(x = 0.5f, y = 0.5f, vx = 0f, vy = 0f, pocketed = false)
                    else it
                }
                queenPending = null
            }
        }

        if (strikerFoul) {
            val returnCandidate = myKind?.let { mk -> nextCoins.firstOrNull { it.pocketed && it.kind == mk } }
            if (returnCandidate != null) {
                nextCoins = nextCoins.map {
                    if (it.id == returnCandidate.id) it.copy(x = 0.5f, y = 0.5f, vx = 0f, vy = 0f, pocketed = false)
                    else it
                }
            }
        }

        val whiteLeft = nextCoins.count { !it.pocketed && it.kind == CoinKind.WHITE }
        val blackLeft = nextCoins.count { !it.pocketed && it.kind == CoinKind.BLACK }
        val winner: Int? = when {
            p1Kind == CoinKind.WHITE && whiteLeft == 0 -> 1
            p1Kind == CoinKind.BLACK && blackLeft == 0 -> 1
            p2Kind == CoinKind.WHITE && whiteLeft == 0 -> 2
            p2Kind == CoinKind.BLACK && blackLeft == 0 -> 2
            else -> null
        }

        val keepTurn = winner == null && !strikerFoul && (pocketedMyCoin || pocketedQueen)
        val nextP1Turn = if (winner != null) match.currentTurnIsPlayer1 else if (keepTurn) match.currentTurnIsPlayer1 else !match.currentTurnIsPlayer1

        val banner = when {
            winner == 1 -> "Victory! You cleared your rack!"
            winner == 2 -> "${if (vsBot) "AI Opponent" else "Player 2"} cleared the rack!"
            strikerFoul -> "Striker foul! Turn passes."
            pocketedQueen && queenOwner == shooterTeam -> "Red Queen covered!"
            pocketedQueen -> "Queen pocketed — sink your coin next shot to cover!"
            keepTurn -> "Nice shot! Bonus turn."
            else -> if (nextP1Turn) "Your turn" else if (vsBot) "AI aiming..." else "Player 2's turn"
        }

        match = match.copy(
            coins = nextCoins,
            player1Kind = p1Kind,
            player2Kind = p2Kind,
            queenOwnerTeam = queenOwner,
            queenPendingCoverBy = queenPending,
            currentTurnIsPlayer1 = nextP1Turn,
            isMoving = false,
            winnerTeam = winner,
            statusBanner = banner
        )

        if (winner != null && !outcomeSaved) {
            outcomeSaved = true
            val p1SinkCount = 9 - if (p1Kind == CoinKind.BLACK) blackLeft else whiteLeft
            val duration = ((System.currentTimeMillis() - match.startedAtMs) / 1000L).toInt().coerceAtLeast(1)
            onRecordOutcome(
                match.matchId,
                match.mode,
                ruleset.raw,
                winner == 1,
                p1SinkCount.coerceAtLeast(0),
                queenOwner == 1,
                match.shotsCount,
                duration,
                if (winner == 1) (profile?.displayName ?: "You") else if (vsBot) "Carrom Bot" else "Player 2",
                banner
            )
        }
    }

    // Bot turn trigger
    LaunchedEffect(match.currentTurnIsPlayer1, match.isMoving, match.winnerTeam, vsBot) {
        if (vsBot && !match.currentTurnIsPlayer1 && !match.isMoving && match.winnerTeam == null) {
            delay(850L)
            val aiKind = match.player2Kind ?: CoinKind.BLACK
            val (vx, vy) = CarromPhysics.computeAiShotVelocity(match.coins, match.strikerX, 0.20f, aiKind)
            launchStriker(vx, vy)
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().background(KnectBackground).safeDrawingPadding(),
            color = KnectBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 560.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Carrom Arena", style = MaterialTheme.typography.titleLarge, color = KnectOnBackground)
                        Text(
                            "${ruleset.label} · ${if (vsBot) "Practice vs AI" else "Pass & Play"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = KnectGold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = { resetMatch(ruleset, !vsBot) }) {
                            Icon(Icons.Filled.SwapHoriz, contentDescription = "Toggle AI/Local", tint = KnectOnBackground)
                        }
                        IconButton(onClick = { resetMatch() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Restart rack", tint = KnectOnBackground)
                        }
                        IconButton(onClick = onClose, modifier = Modifier.testTag("carrom_close_button")) {
                            Icon(Icons.Filled.Close, contentDescription = "Close Carrom", tint = KnectOnBackground)
                        }
                    }
                }

                // Score & Status Banner
                val whitePocketed = 9 - match.coins.count { !it.pocketed && it.kind == CoinKind.WHITE }
                val blackPocketed = 9 - match.coins.count { !it.pocketed && it.kind == CoinKind.BLACK }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = KnectSurface,
                    border = BorderStroke(1.dp, KnectOutlineSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("White: $whitePocketed/9", style = MaterialTheme.typography.labelLarge, color = KnectOnBackground)
                            Text(
                                text = when (match.queenOwnerTeam) {
                                    1 -> "Queen: P1"
                                    2 -> "Queen: P2"
                                    else -> "Queen: Active"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = KnectRose
                            )
                            Text("Black: $blackPocketed/9", style = MaterialTheme.typography.labelLarge, color = KnectOnSurfaceVariant)
                        }
                        Text(match.statusBanner, style = MaterialTheme.typography.bodySmall, color = KnectGold)
                    }
                }

                // Interactive Carrom Board Canvas
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .pointerInput(match.isMoving, match.winnerTeam, match.currentTurnIsPlayer1, vsBot) {
                                val canControl = !match.isMoving && match.winnerTeam == null && (match.currentTurnIsPlayer1 || !vsBot)
                                if (!canControl) return@pointerInput
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        dragOrigin = offset
                                        dragCurrent = offset
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        dragCurrent = change.position
                                    },
                                    onDragEnd = {
                                        val start = dragOrigin
                                        val end = dragCurrent
                                        dragOrigin = null
                                        dragCurrent = null
                                        if (start != null && end != null) {
                                            val dx = start.x - end.x
                                            val dy = start.y - end.y
                                            val len = hypot(dx, dy)
                                            if (len > 14f) {
                                                val norm = (len / (size.width * 0.28f)).coerceIn(0.25f, 1.9f)
                                                val scale = norm / len
                                                launchStriker(dx * scale * 1.9f, dy * scale * 1.9f)
                                            }
                                        }
                                    },
                                    onDragCancel = {
                                        dragOrigin = null
                                        dragCurrent = null
                                    }
                                )
                            }
                    ) {
                        val w = size.width
                        val rail = w * CarromPhysics.RAIL_INSET
                        // Frame
                        drawRoundRect(
                            color = boardTheme.frameDark,
                            size = Size(w, w),
                            cornerRadius = CornerRadius(w * 0.06f)
                        )
                        drawRoundRect(
                            color = boardTheme.frameMid,
                            topLeft = Offset(w * 0.02f, w * 0.02f),
                            size = Size(w * 0.96f, w * 0.96f),
                            cornerRadius = CornerRadius(w * 0.05f)
                        )
                        // Wooden Bed
                        drawRoundRect(
                            color = boardTheme.bedCenter,
                            topLeft = Offset(rail, rail),
                            size = Size(w - rail * 2, w - rail * 2),
                            cornerRadius = CornerRadius(w * 0.03f)
                        )
                        // Center Compass Circle
                        drawCircle(
                            color = boardTheme.compassPrimary.copy(alpha = 0.25f),
                            radius = w * 0.125f,
                            center = Offset(w * 0.5f, w * 0.5f)
                        )
                        drawCircle(
                            color = boardTheme.lineStroke,
                            radius = w * 0.125f,
                            center = Offset(w * 0.5f, w * 0.5f),
                            style = Stroke(width = 3f)
                        )
                        // Baselines
                        listOf(0.20f, 0.80f).forEach { by ->
                            drawLine(
                                color = boardTheme.lineStroke,
                                start = Offset(w * 0.22f, w * by),
                                end = Offset(w * 0.78f, w * by),
                                strokeWidth = 3f
                            )
                            drawCircle(color = boardTheme.accentFill, radius = w * 0.018f, center = Offset(w * 0.22f, w * by))
                            drawCircle(color = boardTheme.accentFill, radius = w * 0.018f, center = Offset(w * 0.78f, w * by))
                        }

                        // Corner Pockets
                        for ((px, py) in CarromPhysics.POCKETS) {
                            drawCircle(
                                color = Color(0xFF0A0B0E),
                                radius = w * CarromPhysics.POCKET_RADIUS,
                                center = Offset(w * px, w * py)
                            )
                        }

                        // Coins
                        for (c in match.coins) {
                            if (c.pocketed) continue
                            val center = Offset(c.x * w, c.y * w)
                            val rad = c.radius * w
                            when (c.kind) {
                                CoinKind.WHITE -> {
                                    drawCircle(Color(0xFFFDF8EC), rad, center)
                                    drawCircle(Color(0xFFBBA882), rad, center, style = Stroke(2.5f))
                                }
                                CoinKind.BLACK -> {
                                    drawCircle(Color(0xFF1F232B), rad, center)
                                    drawCircle(Color(0xFF4B5563), rad * 0.65f, center, style = Stroke(2f))
                                }
                                CoinKind.QUEEN -> {
                                    drawCircle(Color(0xFFE11D48), rad, center)
                                    drawCircle(Color(0xFFFDE047), rad * 0.5f, center, style = Stroke(2.5f))
                                }
                                CoinKind.STRIKER -> {
                                    drawCircle(strikerSkin.fillLight, rad, center)
                                    drawCircle(strikerSkin.rimStroke, rad, center, style = Stroke(4f))
                                    drawCircle(strikerSkin.emblemFill, rad * 0.36f, center)
                                }
                            }
                        }

                        // Preview striker before shot
                        if (!match.isMoving && match.winnerTeam == null) {
                            val sy = if (match.currentTurnIsPlayer1) 0.80f else 0.20f
                            val sc = Offset(match.strikerX * w, sy * w)
                            val sRad = CarromPhysics.STRIKER_RADIUS * w
                            drawCircle(strikerSkin.fillLight, sRad, sc)
                            drawCircle(strikerSkin.rimStroke, sRad, sc, style = Stroke(4f))
                            drawCircle(strikerSkin.emblemFill, sRad * 0.36f, sc)

                            val o = dragOrigin
                            val d = dragCurrent
                            if (o != null && d != null) {
                                val aimEnd = Offset(sc.x + (o.x - d.x) * 1.4f, sc.y + (o.y - d.y) * 1.4f)
                                drawLine(
                                    color = KnectGold,
                                    start = sc,
                                    end = aimEnd,
                                    strokeWidth = 5f,
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
                                )
                            }
                        }
                    }
                }

                // Striker Rail Slider
                Column {
                    Text(
                        text = "Position Striker · Drag back on board to aim & flick",
                        style = MaterialTheme.typography.labelSmall,
                        color = KnectOnSurfaceVariant
                    )
                    Slider(
                        value = match.strikerX,
                        onValueChange = { match = match.copy(strikerX = it) },
                        valueRange = 0.22f..0.78f,
                        enabled = !match.isMoving && match.winnerTeam == null
                    )
                }
            }
        }
    }
}

@Composable
fun CarromHubDialog(
    profile: CarromProfileDoc?,
    vault: CarromVaultDoc?,
    leaderboard: List<CarromProfileDoc>,
    history: List<CarromMatchHistoryDoc>,
    onClaimDaily: () -> Unit,
    onBuyOrEquip: (isStriker: Boolean, id: String, price: Int) -> Unit,
    onPlayNow: () -> Unit,
    onClose: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0 Shop, 1 Ranks, 2 History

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
                    Column {
                        Text("Carrom Hub", style = MaterialTheme.typography.headlineSmall, color = KnectOnBackground)
                        Text(
                            "${vault?.virtualCoins ?: 250} Carrom Coins · Streak ${vault?.dailyStreak ?: 0}d",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = KnectGold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = onClaimDaily,
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = KnectGold, contentColor = KnectBackground),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Daily Gift", fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = onClose) {
                            Icon(Icons.Filled.Close, contentDescription = "Close Hub", tint = KnectOnBackground)
                        }
                    }
                }

                TabRow(selectedTabIndex = tab, containerColor = KnectSurface) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Cosmetics") })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Leaderboard") })
                    Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("History") })
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (tab) {
                        0 -> {
                            item { Text("Board Themes", style = MaterialTheme.typography.titleMedium, color = KnectOnBackground) }
                            items(CarromCatalog.BOARD_THEMES) { board ->
                                val owned = board.id in (vault?.unlockedBoards ?: listOf("classic_birch"))
                                val equipped = profile?.equippedBoard == board.id
                                CosmeticRow(
                                    name = board.name,
                                    subtitle = board.subtitle,
                                    price = board.price,
                                    owned = owned,
                                    equipped = equipped,
                                    accent = board.frameMid,
                                    onAction = { onBuyOrEquip(false, board.id, board.price) }
                                )
                            }
                            item { Text("Striker Skins", style = MaterialTheme.typography.titleMedium, color = KnectOnBackground) }
                            items(CarromCatalog.STRIKER_SKINS) { skin ->
                                val owned = skin.id in (vault?.unlockedStrikers ?: listOf("ivory_star"))
                                val equipped = profile?.equippedStriker == skin.id
                                CosmeticRow(
                                    name = skin.name,
                                    subtitle = skin.subtitle,
                                    price = skin.price,
                                    owned = owned,
                                    equipped = equipped,
                                    accent = skin.emblemFill,
                                    onAction = { onBuyOrEquip(true, skin.id, skin.price) }
                                )
                            }
                        }
                        1 -> {
                            items(leaderboard) { row ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = KnectSurface,
                                    border = BorderStroke(1.dp, KnectOutlineSubtle)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(row.displayName, style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
                                            Text("${row.wins}W · ${row.losses}L · Lv.${row.level}", style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                                        }
                                        Text(
                                            text = "${row.elo} ELO",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = KnectGold
                                        )
                                    }
                                }
                            }
                        }
                        else -> {
                            if (history.isEmpty()) {
                                item {
                                    Text("Play a Carrom match to record your match log!", color = KnectOnSurfaceVariant)
                                }
                            } else {
                                items(history, key = { it.id }) { h ->
                                    Surface(shape = RoundedCornerShape(16.dp), color = KnectSurface) {
                                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                            Text("${h.winnerName} won (${h.ruleset})", style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
                                            Text(h.summary, style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = { onClose(); onPlayNow() },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
                ) {
                    Text("Launch Carrom Match", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun CosmeticRow(
    name: String,
    subtitle: String,
    price: Int,
    owned: Boolean,
    equipped: Boolean,
    accent: Color,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = KnectSurface,
        border = BorderStroke(1.dp, if (equipped) KnectGold else KnectOutlineSubtle)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(accent, RoundedCornerShape(12.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
            }
            Button(
                onClick = onAction,
                enabled = !equipped,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (equipped) KnectSurfaceContainerHigh else KnectViolet
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    when {
                        equipped -> "Equipped"
                        owned -> "Equip"
                        else -> "$price 🪙"
                    }
                )
            }
        }
    }
}
