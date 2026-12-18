package com.example.ui.games

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.*
import com.example.model.PlatoGameType
import com.example.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun PlatoGameDialog(
    game: PlatoGameType,
    onClose: () -> Unit
) {
    var resetCounter by remember(game) { mutableIntStateOf(0) }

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
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(game.title, style = MaterialTheme.typography.headlineSmall, color = KnectOnBackground)
                        Text(game.subtitle, style = MaterialTheme.typography.bodySmall, color = KnectOnSurfaceVariant)
                    }
                    Row {
                        IconButton(onClick = { resetCounter++ }) {
                            Icon(Icons.Filled.Refresh, contentDescription = "Reset game", tint = KnectOnBackground)
                        }
                        IconButton(onClick = onClose, modifier = Modifier.testTag("plato_close_button")) {
                            Icon(Icons.Filled.Close, contentDescription = "Close game", tint = KnectOnBackground)
                        }
                    }
                }

                key(game, resetCounter) {
                    when (game) {
                        PlatoGameType.FOUR_IN_A_ROW -> Connect4Board()
                        PlatoGameType.REVERSI -> ReversiBoard()
                        PlatoGameType.CHECKERS -> CheckersBoard()
                        PlatoGameType.CHESS -> ChessBoard()
                        PlatoGameType.DOTS_AND_BOXES -> DotsBoxesBoard()
                        PlatoGameType.SEA_BATTLE -> SeaBattleBoard()
                        PlatoGameType.LUDO -> LudoBoard()
                        PlatoGameType.OCHO -> OchoBoard()
                        PlatoGameType.BANKROLL -> BankrollBoard()
                        PlatoGameType.WORD_GUESS -> WordGuessBoard()
                        PlatoGameType.CARROMS -> Text("Opening Carrom Arena...")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusBanner(text: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = KnectSurface,
        border = BorderStroke(1.dp, KnectOutlineSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = KnectGold,
            modifier = Modifier.padding(12.dp)
        )
    }
}

@Composable
private fun Connect4Board() {
    var state by remember { mutableStateOf(Connect4State()) }
    LaunchedEffect(state.isP1Turn, state.winner) {
        if (!state.isP1Turn && state.winner == 0) {
            delay(450L)
            state = state.botMove()
        }
    }
    StatusBanner(state.status)
    Surface(shape = RoundedCornerShape(20.dp), color = KnectSurfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (r in 0..5) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (c in 0..6) {
                        val v = state.board[r * 7 + c]
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(CircleShape)
                                .background(
                                    when (v) {
                                        1 -> KnectGold
                                        2 -> KnectRose
                                        else -> KnectBackground
                                    }
                                )
                                .clickable { if (state.isP1Turn) state = state.drop(c) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReversiBoard() {
    var state by remember { mutableStateOf(ReversiState()) }
    val valid = remember(state) { if (state.isP1Turn) state.validMoves(1).toSet() else emptySet() }
    LaunchedEffect(state.isP1Turn, state.winner) {
        if (!state.isP1Turn && state.winner == 0) {
            delay(450L)
            state = state.botMove()
        }
    }
    StatusBanner("${state.status} · You ${state.board.count { it == 1 }} : Bot ${state.board.count { it == 2 }}")
    Surface(shape = RoundedCornerShape(16.dp), color = KnectEmeraldContainer) {
        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            for (r in 0..7) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    for (c in 0..7) {
                        val idx = r * 8 + c
                        val v = state.board[idx]
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (idx in valid) KnectEmerald.copy(alpha = 0.35f) else KnectSurface)
                                .clickable { if (state.isP1Turn) state = state.play(idx) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (v != 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize(0.74f)
                                        .clip(CircleShape)
                                        .background(if (v == 1) KnectVioletBright else KnectOnBackground)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckersBoard() {
    var state by remember { mutableStateOf(CheckersState()) }
    val highlights = remember(state.selected, state.board) {
        state.selected?.let { state.validMovesFor(it, true).map { m -> m.first }.toSet() } ?: emptySet()
    }
    LaunchedEffect(state.isP1Turn, state.winner) {
        if (!state.isP1Turn && state.winner == 0) {
            delay(500L)
            state = state.botMove()
        }
    }
    StatusBanner(state.status)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (r in 0..7) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (c in 0..7) {
                    val idx = r * 8 + c
                    val dark = (r + c) % 2 == 1
                    val piece = state.board[idx]
                    val bg = when {
                        state.selected == idx -> KnectVioletContainer
                        idx in highlights -> KnectEmeraldContainer
                        dark -> KnectSurfaceContainerHigh
                        else -> KnectSurface
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .background(bg)
                            .clickable { state = state.tapCell(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (piece != 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize(0.72f)
                                    .clip(CircleShape)
                                    .background(if (piece > 0) KnectVioletBright else KnectRose),
                                contentAlignment = Alignment.Center
                            ) {
                                if (kotlin.math.abs(piece) == 2) {
                                    Text("K", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = KnectGold)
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
private fun ChessBoard() {
    var state by remember { mutableStateOf(ChessState()) }
    val targets = remember(state.selected, state.board) {
        state.selected?.let { state.legalTargets(it, true).toSet() } ?: emptySet()
    }
    LaunchedEffect(state.isWhiteTurn, state.winner) {
        if (!state.isWhiteTurn && state.winner == 0) {
            delay(500L)
            state = state.botMove()
        }
    }
    StatusBanner(state.status)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (r in 0..7) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (c in 0..7) {
                    val idx = r * 8 + c
                    val dark = (r + c) % 2 == 1
                    val code = state.board[idx]
                    val bg = when {
                        state.selected == idx -> KnectVioletContainer
                        idx in targets -> KnectEmeraldContainer
                        dark -> KnectSurfaceContainerHigh
                        else -> KnectSurface
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .background(bg)
                            .clickable { state = state.tapCell(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (code.isNotEmpty()) {
                            Text(
                                text = ChessState.symbolFor(code),
                                fontSize = 22.sp,
                                color = if (code[0].isUpperCase()) KnectGold else KnectOnBackground
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DotsBoxesBoard() {
    var state by remember { mutableStateOf(DotsBoxesState()) }
    LaunchedEffect(state.isP1Turn, state.winner) {
        if (!state.isP1Turn && state.winner == 0) {
            delay(450L)
            state = state.botMove()
        }
    }
    StatusBanner("${state.status} · You ${state.boxes.count { it == 1 }} : Bot ${state.boxes.count { it == 2 }}")
    Column(
        modifier = Modifier.fillMaxWidth().padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (r in 0..3) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in 0..2) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(KnectOnBackground))
                    val hIdx = r * 3 + c
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (state.hLines[hIdx]) KnectVioletBright else KnectSurfaceContainerHigh)
                            .clickable { if (state.isP1Turn) state = state.drawHorizontal(hIdx) }
                    )
                }
                Box(Modifier.size(14.dp).clip(CircleShape).background(KnectOnBackground))
            }
            if (r < 3) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (c in 0..3) {
                        val vIdx = r * 4 + c
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(64.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (state.vLines[vIdx]) KnectVioletBright else KnectSurfaceContainerHigh)
                                .clickable { if (state.isP1Turn) state = state.drawVertical(vIdx) }
                        )
                        if (c < 3) {
                            val bOwner = state.boxes[r * 3 + c]
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when (bOwner) {
                                            1 -> KnectGold.copy(alpha = 0.4f)
                                            2 -> KnectRose.copy(alpha = 0.4f)
                                            else -> KnectSurface
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (bOwner != 0) Text(if (bOwner == 1) "YOU" else "BOT", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeaBattleBoard() {
    var state by remember { mutableStateOf(SeaBattleState()) }
    StatusBanner(state.status)
    Text("Enemy Waters (Tap to fire)", style = MaterialTheme.typography.titleSmall, color = KnectOnBackground)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in 0..4) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (c in 0..4) {
                    val idx = r * 5 + c
                    val shot = idx in state.playerShots
                    val hit = shot && idx in state.botFleet
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    hit -> KnectRose
                                    shot -> KnectSurfaceContainerHighest
                                    else -> KnectVioletContainer
                                }
                            )
                            .clickable { state = state.fireAt(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (hit) "💥" else if (shot) "•" else "~", color = KnectOnBackground)
                    }
                }
            }
        }
    }
}

@Composable
private fun LudoBoard() {
    var state by remember { mutableStateOf(LudoState()) }
    LaunchedEffect(state.isP1Turn, state.winner) {
        if (!state.isP1Turn && state.winner == 0) {
            delay(500L)
            state = state.botStep()
        }
    }
    StatusBanner(state.status)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = { if (state.isP1Turn) state = state.roll() },
            enabled = state.isP1Turn && !state.awaitMove && state.winner == 0,
            colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text("Roll Die" + (state.dice?.let { " ($it)" } ?: ""))
        }
        state.p1Pos.forEachIndexed { idx, pos ->
            OutlinedButton(
                onClick = { state = state.moveToken(idx) },
                enabled = state.isP1Turn && state.awaitMove,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Token ${idx + 1}: ${pos}/25")
            }
        }
    }
    Text("Bot Tokens: ${state.botPos[0]}/25 · ${state.botPos[1]}/25", color = KnectOnSurfaceVariant)
}

@Composable
private fun OchoBoard() {
    var state by remember { mutableStateOf(OchoState()) }
    LaunchedEffect(state.isP1Turn, state.winner) {
        if (!state.isP1Turn && state.winner == 0) {
            delay(550L)
            state = state.botStep()
        }
    }
    fun colorFor(c: String): Color = when (c) {
        "R" -> KnectRose
        "B" -> KnectSky
        "G" -> KnectEmerald
        else -> KnectGold
    }
    StatusBanner("${state.status} · Bot cards: ${state.botCount}")
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colorFor(state.topCard.color),
            modifier = Modifier.size(width = 84.dp, height = 116.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("${state.topCard.color} ${state.topCard.value}", style = MaterialTheme.typography.headlineSmall, color = KnectBackground, fontWeight = FontWeight.ExtraBold)
            }
        }
        Button(
            onClick = { state = state.drawCard() },
            enabled = state.isP1Turn && state.winner == 0,
            modifier = Modifier.heightIn(min = 48.dp)
        ) { Text("Draw Card") }
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.hand.indices.toList()) { idx ->
            val card = state.hand[idx]
            val playable = state.isP1Turn && state.canPlay(card)
            Surface(
                onClick = { state = state.playCard(idx) },
                enabled = playable,
                shape = RoundedCornerShape(14.dp),
                color = colorFor(card.color).copy(alpha = if (playable) 1f else 0.35f),
                modifier = Modifier.size(width = 68.dp, height = 94.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("${card.color}\n${card.value}", color = KnectBackground, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun BankrollBoard() {
    var state by remember { mutableStateOf(BankrollState()) }
    LaunchedEffect(state.isP1Turn, state.winner) {
        if (!state.isP1Turn && state.winner == 0) {
            delay(550L)
            state = state.botStep()
        }
    }
    StatusBanner("${state.status}\nYou: $${state.p1Cash} · Bot: $${state.botCash}")
    val tile = state.tiles[state.p1Pos]
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { state = state.rollAndAdvance() },
            enabled = state.isP1Turn && state.winner == 0,
            colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
            modifier = Modifier.heightIn(min = 48.dp)
        ) { Text("Roll Dice") }
        if (tile.price > 0 && tile.owner == 0 && state.p1Cash >= tile.price && state.isP1Turn) {
            Button(
                onClick = { state = state.buyCurrentTile() },
                colors = ButtonDefaults.buttonColors(containerColor = KnectGold, contentColor = KnectBackground),
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Buy ${tile.name} ($${tile.price})") }
        } else if (state.isP1Turn) {
            OutlinedButton(onClick = { state = state.endTurn() }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("End Turn")
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        state.tiles.chunked(3).forEachIndexed { r, row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEachIndexed { c, t ->
                    val idx = r * 3 + c
                    val here = buildString {
                        if (state.p1Pos == idx) append("🟣 ")
                        if (state.botPos == idx) append("🔴 ")
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = when (t.owner) {
                            1 -> KnectVioletContainer
                            2 -> KnectRoseContainer
                            else -> KnectSurface
                        },
                        border = BorderStroke(1.dp, KnectOutlineSubtle),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("$here${t.name}", style = MaterialTheme.typography.labelSmall, color = KnectOnBackground, maxLines = 1)
                            if (t.price > 0) Text("$${t.price}", style = MaterialTheme.typography.labelSmall, color = KnectGold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WordGuessBoard() {
    var state by remember { mutableStateOf(WordGuessState()) }
    StatusBanner(state.status)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        for (row in 0 until 6) {
            val word = when {
                row < state.guesses.size -> state.guesses[row]
                row == state.guesses.size -> state.current.padEnd(5, ' ')
                else -> "     "
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until 5) {
                    val ch = word[i]
                    val bg = if (row < state.guesses.size) {
                        when {
                            state.target[i] == ch -> KnectEmerald
                            ch in state.target -> KnectGold
                            else -> KnectSurfaceContainerHighest
                        }
                    } else KnectSurface
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(bg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (ch == ' ') "" else ch.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (bg == KnectGold || bg == KnectEmerald) KnectBackground else KnectOnBackground
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    val rows = listOf("QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                line.forEach { ch ->
                    Surface(
                        onClick = { state = state.typeChar(ch) },
                        shape = RoundedCornerShape(8.dp),
                        color = KnectSurfaceContainerHigh,
                        modifier = Modifier.size(width = 32.dp, height = 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(ch.toString(), style = MaterialTheme.typography.labelMedium, color = KnectOnBackground)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { state = state.backspace() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("⌫ Back") }
            Button(
                onClick = { state = state.submit() },
                enabled = state.current.length == 5 && state.winner == 0,
                colors = ButtonDefaults.buttonColors(containerColor = KnectViolet),
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Submit") }
        }
    }
}
