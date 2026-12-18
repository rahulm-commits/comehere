package com.example.data

import kotlin.math.abs
import kotlin.random.Random

// 1. FOUR IN A ROW (7 cols x 6 rows)
data class Connect4State(
    val board: List<Int> = List(42) { 0 }, // 0 empty, 1 P1, 2 Bot
    val isP1Turn: Boolean = true,
    val winner: Int = 0, // 0 none, 1 P1, 2 Bot, 3 draw
    val status: String = "Tap any column to drop your disc"
) {
    fun drop(col: Int): Connect4State {
        if (winner != 0 || col !in 0..6) return this
        var targetRow = -1
        for (r in 5 downTo 0) {
            if (board[r * 7 + col] == 0) {
                targetRow = r
                break
            }
        }
        if (targetRow == -1) return this
        val next = board.toMutableList()
        val player = if (isP1Turn) 1 else 2
        next[targetRow * 7 + col] = player
        val w = checkWin(next)
        return copy(
            board = next,
            isP1Turn = if (w == 0) !isP1Turn else isP1Turn,
            winner = w,
            status = when (w) {
                1 -> "You connected 4! Victory!"
                2 -> "Bot connected 4!"
                3 -> "Draw game!"
                else -> if (!isP1Turn) "Your turn" else "Bot thinking..."
            }
        )
    }

    fun botMove(): Connect4State {
        if (winner != 0 || isP1Turn) return this
        val validCols = (0..6).filter { board[it] == 0 }
        if (validCols.isEmpty()) return this
        // Check winning move for bot, then block P1, else center preference
        for (col in validCols) {
            val test = drop(col)
            if (test.winner == 2) return test
        }
        for (col in validCols) {
            val sim = copy(isP1Turn = true).drop(col)
            if (sim.winner == 1) return drop(col)
        }
        val preferred = listOf(3, 2, 4, 1, 5, 0, 6).firstOrNull { it in validCols } ?: validCols.random()
        return drop(preferred)
    }

    private fun checkWin(b: List<Int>): Int {
        for (r in 0..5) {
            for (c in 0..6) {
                val p = b[r * 7 + c]
                if (p == 0) continue
                val dirs = listOf(0 to 1, 1 to 0, 1 to 1, 1 to -1)
                for ((dr, dc) in dirs) {
                    var ok = true
                    for (k in 1..3) {
                        val nr = r + dr * k
                        val nc = c + dc * k
                        if (nr !in 0..5 || nc !in 0..6 || b[nr * 7 + nc] != p) {
                            ok = false
                            break
                        }
                    }
                    if (ok) return p
                }
            }
        }
        return if (b.none { it == 0 }) 3 else 0
    }
}

// 2. REVERSI (Othello 8x8)
data class ReversiState(
    val board: List<Int> = initialBoard(),
    val isP1Turn: Boolean = true,
    val winner: Int = 0,
    val status: String = "Your turn (Violet)"
) {
    companion object {
        fun initialBoard(): List<Int> {
            val b = MutableList(64) { 0 }
            b[3 * 8 + 3] = 2
            b[3 * 8 + 4] = 1
            b[4 * 8 + 3] = 1
            b[4 * 8 + 4] = 2
            return b
        }
    }

    fun validMoves(player: Int): List<Int> =
        (0 until 64).filter { flipsFor(it, player).isNotEmpty() }

    private fun flipsFor(pos: Int, player: Int): List<Int> {
        if (board[pos] != 0) return emptyList()
        val r = pos / 8
        val c = pos % 8
        val opp = if (player == 1) 2 else 1
        val allFlips = mutableListOf<Int>()
        for (dr in -1..1) {
            for (dc in -1..1) {
                if (dr == 0 && dc == 0) continue
                val line = mutableListOf<Int>()
                var nr = r + dr
                var nc = c + dc
                while (nr in 0..7 && nc in 0..7 && board[nr * 8 + nc] == opp) {
                    line.add(nr * 8 + nc)
                    nr += dr
                    nc += dc
                }
                if (line.isNotEmpty() && nr in 0..7 && nc in 0..7 && board[nr * 8 + nc] == player) {
                    allFlips.addAll(line)
                }
            }
        }
        return allFlips
    }

    fun play(pos: Int): ReversiState {
        if (winner != 0) return this
        val player = if (isP1Turn) 1 else 2
        val flips = flipsFor(pos, player)
        if (flips.isEmpty()) return this
        val next = board.toMutableList()
        next[pos] = player
        flips.forEach { next[it] = player }

        val nextPlayer = if (player == 1) 2 else 1
        val nextTemp = copy(board = next, isP1Turn = nextPlayer == 1)
        val hasNext = nextTemp.validMoves(nextPlayer).isNotEmpty()
        val hasCur = nextTemp.validMoves(player).isNotEmpty()

        if (!hasNext && !hasCur) {
            val p1 = next.count { it == 1 }
            val p2 = next.count { it == 2 }
            val w = when {
                p1 > p2 -> 1
                p2 > p1 -> 2
                else -> 3
            }
            return nextTemp.copy(
                winner = w,
                status = "Final $p1 - $p2 · " + if (w == 1) "You win!" else if (w == 2) "Bot wins!" else "Draw!"
            )
        }

        return if (hasNext) {
            nextTemp.copy(status = if (nextPlayer == 1) "Your turn (Violet)" else "Bot thinking...")
        } else {
            copy(
                board = next,
                isP1Turn = isP1Turn,
                status = "${if (nextPlayer == 1) "You" else "Bot"} had no moves — play again!"
            )
        }
    }

    fun botMove(): ReversiState {
        if (winner != 0 || isP1Turn) return this
        val moves = validMoves(2)
        if (moves.isEmpty()) return this
        val corners = setOf(0, 7, 56, 63)
        val pick = moves.firstOrNull { it in corners } ?: moves.maxBy { flipsFor(it, 2).size }
        return play(pick)
    }
}

// 3. CHECKERS (8x8)
data class CheckersState(
    val board: List<Int> = initialBoard(), // 0 empty, 1 P1, 2 P1 King, -1 Bot, -2 Bot King
    val selected: Int? = null,
    val isP1Turn: Boolean = true,
    val winner: Int = 0,
    val status: String = "Select one of your violet pieces"
) {
    companion object {
        fun initialBoard(): List<Int> {
            val b = MutableList(64) { 0 }
            for (r in 0..2) for (c in 0..7) if ((r + c) % 2 == 1) b[r * 8 + c] = -1
            for (r in 5..7) for (c in 0..7) if ((r + c) % 2 == 1) b[r * 8 + c] = 1
            return b
        }
    }

    private fun isOwned(piece: Int, isP1: Boolean) = if (isP1) piece > 0 else piece < 0

    fun validMovesFor(pos: Int, isP1: Boolean): List<Pair<Int, Int?>> {
        val piece = board[pos]
        if (!isOwned(piece, isP1)) return emptyList()
        val r = pos / 8
        val c = pos % 8
        val dirs = when (abs(piece)) {
            2 -> listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
            else -> if (isP1) listOf(-1 to -1, -1 to 1) else listOf(1 to -1, 1 to 1)
        }
        val moves = mutableListOf<Pair<Int, Int?>>()
        for ((dr, dc) in dirs) {
            val nr = r + dr
            val nc = c + dc
            if (nr in 0..7 && nc in 0..7) {
                val np = nr * 8 + nc
                if (board[np] == 0) {
                    moves.add(np to null)
                } else if (!isOwned(board[np], isP1)) {
                    val jr = nr + dr
                    val jc = nc + dc
                    if (jr in 0..7 && jc in 0..7 && board[jr * 8 + jc] == 0) {
                        moves.add((jr * 8 + jc) to np)
                    }
                }
            }
        }
        return moves
    }

    fun tapCell(pos: Int): CheckersState {
        if (winner != 0 || !isP1Turn) return this
        if (isOwned(board[pos], true)) {
            return copy(selected = pos, status = "Tap a highlighted square to move")
        }
        val sel = selected ?: return this
        val move = validMovesFor(sel, true).firstOrNull { it.first == pos } ?: return this
        return applyMove(sel, move.first, move.second)
    }

    private fun applyMove(from: Int, to: Int, capture: Int?): CheckersState {
        val next = board.toMutableList()
        var piece = next[from]
        next[from] = 0
        if (capture != null) next[capture] = 0
        val toRow = to / 8
        if (piece == 1 && toRow == 0) piece = 2
        if (piece == -1 && toRow == 7) piece = -2
        next[to] = piece

        val p1Left = next.count { it > 0 }
        val p2Left = next.count { it < 0 }
        val w = when {
            p2Left == 0 -> 1
            p1Left == 0 -> 2
            else -> 0
        }
        return copy(
            board = next,
            selected = null,
            isP1Turn = if (w == 0) !isP1Turn else isP1Turn,
            winner = w,
            status = when (w) {
                1 -> "You cleared all opponent pieces!"
                2 -> "Bot won the checkers match!"
                else -> if (!isP1Turn) "Your turn" else "Bot thinking..."
            }
        )
    }

    fun botMove(): CheckersState {
        if (winner != 0 || isP1Turn) return this
        val allMoves = mutableListOf<Triple<Int, Int, Int?>>()
        for (i in 0 until 64) {
            if (isOwned(board[i], false)) {
                validMovesFor(i, false).forEach { (to, cap) ->
                    allMoves.add(Triple(i, to, cap))
                }
            }
        }
        if (allMoves.isEmpty()) {
            return copy(winner = 1, status = "Bot has no moves — You win!")
        }
        val capture = allMoves.filter { it.third != null }
        val chosen = if (capture.isNotEmpty()) capture.random() else allMoves.random()
        return applyMove(chosen.first, chosen.second, chosen.third)
    }
}

// 4. CHESS (8x8 playable tactical board with standard piece moves + capture + king capture win)
data class ChessState(
    val board: List<String> = initialBoard(), // Uppercase = White(P1), Lowercase = Black(Bot), "" empty
    val selected: Int? = null,
    val isWhiteTurn: Boolean = true,
    val winner: Int = 0, // 1 White, 2 Black
    val status: String = "White to move · Tap a piece"
) {
    companion object {
        fun initialBoard(): List<String> = listOf(
            "r","n","b","q","k","b","n","r",
            "p","p","p","p","p","p","p","p",
            "","","","","","","","",
            "","","","","","","","",
            "","","","","","","","",
            "","","","","","","","",
            "P","P","P","P","P","P","P","P",
            "R","N","B","Q","K","B","N","R"
        )

        fun symbolFor(code: String): String = when (code) {
            "K" -> "♔"
            "Q" -> "♕"
            "R" -> "♖"
            "B" -> "♗"
            "N" -> "♘"
            "P" -> "♙"
            "k" -> "♚"
            "q" -> "♛"
            "r" -> "♜"
            "b" -> "♝"
            "n" -> "♞"
            "p" -> "♟"
            else -> ""
        }
    }

    private fun isWhite(p: String) = p.isNotEmpty() && p[0].isUpperCase()
    private fun isMine(p: String, white: Boolean) = p.isNotEmpty() && isWhite(p) == white

    fun legalTargets(pos: Int, white: Boolean): List<Int> {
        val piece = board[pos]
        if (!isMine(piece, white)) return emptyList()
        val r = pos / 8
        val c = pos % 8
        val targets = mutableListOf<Int>()

        fun slide(dirs: List<Pair<Int, Int>>, maxSteps: Int = 7) {
            for ((dr, dc) in dirs) {
                for (step in 1..maxSteps) {
                    val nr = r + dr * step
                    val nc = c + dc * step
                    if (nr !in 0..7 || nc !in 0..7) break
                    val idx = nr * 8 + nc
                    val occ = board[idx]
                    if (occ.isEmpty()) {
                        targets.add(idx)
                    } else {
                        if (!isMine(occ, white)) targets.add(idx)
                        break
                    }
                }
            }
        }

        when (piece.lowercase()) {
            "p" -> {
                val dir = if (white) -1 else 1
                val startRow = if (white) 6 else 1
                val one = (r + dir) * 8 + c
                if (r + dir in 0..7 && board[one].isEmpty()) {
                    targets.add(one)
                    val two = (r + dir * 2) * 8 + c
                    if (r == startRow && board[two].isEmpty()) targets.add(two)
                }
                for (dc in listOf(-1, 1)) {
                    val nr = r + dir
                    val nc = c + dc
                    if (nr in 0..7 && nc in 0..7) {
                        val idx = nr * 8 + nc
                        if (board[idx].isNotEmpty() && !isMine(board[idx], white)) targets.add(idx)
                    }
                }
            }
            "n" -> {
                val jumps = listOf(-2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1)
                for ((dr, dc) in jumps) {
                    val nr = r + dr
                    val nc = c + dc
                    if (nr in 0..7 && nc in 0..7) {
                        val idx = nr * 8 + nc
                        if (!isMine(board[idx], white)) targets.add(idx)
                    }
                }
            }
            "b" -> slide(listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1))
            "r" -> slide(listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1))
            "q" -> slide(listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1))
            "k" -> slide(listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1, -1 to 0, 1 to 0, 0 to -1, 0 to 1), 1)
        }
        return targets
    }

    fun tapCell(pos: Int): ChessState {
        if (winner != 0 || !isWhiteTurn) return this
        if (isMine(board[pos], true)) {
            return copy(selected = pos, status = "Tap a highlighted destination square")
        }
        val sel = selected ?: return this
        if (pos !in legalTargets(sel, true)) return this
        return applyMove(sel, pos)
    }

    private fun applyMove(from: Int, to: Int): ChessState {
        val next = board.toMutableList()
        val captured = next[to]
        var moving = next[from]
        if (moving == "P" && to / 8 == 0) moving = "Q"
        if (moving == "p" && to / 8 == 7) moving = "q"
        next[from] = ""
        next[to] = moving

        val w = when (captured) {
            "k" -> 1
            "K" -> 2
            else -> 0
        }
        return copy(
            board = next,
            selected = null,
            isWhiteTurn = if (w == 0) !isWhiteTurn else isWhiteTurn,
            winner = w,
            status = when (w) {
                1 -> "Checkmate! White wins!"
                2 -> "Bot captured your King!"
                else -> if (!isWhiteTurn) "White to move" else "Bot thinking..."
            }
        )
    }

    fun botMove(): ChessState {
        if (winner != 0 || isWhiteTurn) return this
        val candidates = mutableListOf<Triple<Int, Int, Int>>() // from, to, score
        for (i in 0 until 64) {
            if (isMine(board[i], false)) {
                for (t in legalTargets(i, false)) {
                    val value = when (board[t].lowercase()) {
                        "k" -> 100
                        "q" -> 9
                        "r" -> 5
                        "b", "n" -> 3
                        "p" -> 1
                        else -> 0
                    }
                    candidates.add(Triple(i, t, value))
                }
            }
        }
        if (candidates.isEmpty()) return copy(winner = 1, status = "Stalemate/Resign — You win!")
        val bestScore = candidates.maxOf { it.third }
        val chosen = candidates.filter { it.third == bestScore }.random()
        return applyMove(chosen.first, chosen.second)
    }
}

// 5. DOTS & BOXES (4x4 dots => 3x3 boxes)
data class DotsBoxesState(
    val hLines: List<Boolean> = List(12) { false }, // 4 rows x 3 cols
    val vLines: List<Boolean> = List(12) { false }, // 3 rows x 4 cols
    val boxes: List<Int> = List(9) { 0 }, // 3x3: 0 empty, 1 P1, 2 Bot
    val isP1Turn: Boolean = true,
    val winner: Int = 0,
    val status: String = "Tap any dotted edge to draw a line"
) {
    fun drawHorizontal(idx: Int): DotsBoxesState = draw(true, idx)
    fun drawVertical(idx: Int): DotsBoxesState = draw(false, idx)

    private fun draw(isHorizontal: Boolean, idx: Int): DotsBoxesState {
        if (winner != 0) return this
        if (isHorizontal && hLines[idx]) return this
        if (!isHorizontal && vLines[idx]) return this

        val nextH = hLines.toMutableList()
        val nextV = vLines.toMutableList()
        if (isHorizontal) nextH[idx] = true else nextV[idx] = true

        val nextBoxes = boxes.toMutableList()
        val player = if (isP1Turn) 1 else 2
        var claimed = 0
        for (r in 0..2) {
            for (c in 0..2) {
                val bIdx = r * 3 + c
                if (nextBoxes[bIdx] == 0 &&
                    nextH[r * 3 + c] && nextH[(r + 1) * 3 + c] &&
                    nextV[r * 4 + c] && nextV[r * 4 + c + 1]
                ) {
                    nextBoxes[bIdx] = player
                    claimed++
                }
            }
        }

        val done = nextBoxes.none { it == 0 }
        val p1 = nextBoxes.count { it == 1 }
        val p2 = nextBoxes.count { it == 2 }
        val w = if (done) (if (p1 > p2) 1 else if (p2 > p1) 2 else 3) else 0
        val nextTurnP1 = if (claimed > 0) isP1Turn else !isP1Turn
        return copy(
            hLines = nextH,
            vLines = nextV,
            boxes = nextBoxes,
            isP1Turn = if (w == 0) nextTurnP1 else isP1Turn,
            winner = w,
            status = when (w) {
                1 -> "You won $p1 - $p2!"
                2 -> "Bot won $p2 - $p1!"
                3 -> "Tie $p1 - $p2!"
                else -> if (nextTurnP1) "Your turn" else "Bot thinking..."
            }
        )
    }

    fun botMove(): DotsBoxesState {
        if (winner != 0 || isP1Turn) return this
        val availH = hLines.indices.filter { !hLines[it] }
        val availV = vLines.indices.filter { !vLines[it] }
        if (availH.isEmpty() && availV.isEmpty()) return this
        // Try to complete a box first
        for (i in availH) {
            val sim = drawHorizontal(i)
            if (sim.boxes.count { it == 2 } > boxes.count { it == 2 }) return sim
        }
        for (i in availV) {
            val sim = drawVertical(i)
            if (sim.boxes.count { it == 2 } > boxes.count { it == 2 }) return sim
        }
        return if (availH.isNotEmpty() && (availV.isEmpty() || Random.nextBoolean())) {
            drawHorizontal(availH.random())
        } else {
            drawVertical(availV.random())
        }
    }
}

// 6. SEA BATTLE (5x5 Naval Radar Duel)
data class SeaBattleState(
    val playerFleet: Set<Int> = randomFleet(),
    val botFleet: Set<Int> = randomFleet(),
    val playerShots: Set<Int> = emptySet(),
    val botShots: Set<Int> = emptySet(),
    val winner: Int = 0,
    val status: String = "Tap enemy radar cells to fire!"
) {
    companion object {
        fun randomFleet(): Set<Int> = (0 until 25).shuffled().take(5).toSet()
    }

    fun fireAt(cell: Int): SeaBattleState {
        if (winner != 0 || cell in playerShots) return this
        val nextPShots = playerShots + cell
        val pHits = nextPShots.count { it in botFleet }
        if (pHits == botFleet.size) {
            return copy(playerShots = nextPShots, winner = 1, status = "All enemy ships sunk! Victory!")
        }
        val botTarget = (0 until 25).filter { it !in botShots }.randomOrNull()
        val nextBShots = if (botTarget != null) botShots + botTarget else botShots
        val bHits = nextBShots.count { it in playerFleet }
        val hitMsg = if (cell in botFleet) "Direct HIT!" else "Splash miss."
        return if (bHits == playerFleet.size) {
            copy(playerShots = nextPShots, botShots = nextBShots, winner = 2, status = "Bot sunk your fleet!")
        } else {
            copy(
                playerShots = nextPShots,
                botShots = nextBShots,
                status = "$hitMsg (Hits: $pHits/5 · Bot: $bHits/5)"
            )
        }
    }
}

// 7. LUDO (1D fast race track 0..24 with safe home + capture + roll 6 bonus)
data class LudoState(
    val p1Pos: List<Int> = listOf(0, 0), // 0 = base, 1..24 = track, 25 = home
    val botPos: List<Int> = listOf(0, 0),
    val dice: Int? = null,
    val isP1Turn: Boolean = true,
    val awaitMove: Boolean = false,
    val winner: Int = 0,
    val status: String = "Roll the die to move a token"
) {
    fun roll(): LudoState {
        if (winner != 0 || awaitMove) return this
        val rollVal = Random.nextInt(1, 7)
        val tokens = if (isP1Turn) p1Pos else botPos
        val canMove = tokens.any { pos ->
            (pos == 0 && rollVal == 6) || (pos in 1..24 && pos + rollVal <= 25)
        }
        if (!canMove) {
            return copy(
                dice = rollVal,
                isP1Turn = !isP1Turn,
                awaitMove = false,
                status = "${if (isP1Turn) "You" else "Bot"} rolled $rollVal — no valid moves."
            )
        }
        return copy(
            dice = rollVal,
            awaitMove = true,
            status = "${if (isP1Turn) "You" else "Bot"} rolled $rollVal! Pick a token."
        )
    }

    fun moveToken(index: Int): LudoState {
        val d = dice ?: return this
        if (!awaitMove || winner != 0) return this
        val mine = (if (isP1Turn) p1Pos else botPos).toMutableList()
        val cur = mine[index]
        val next = when {
            cur == 0 && d == 6 -> 1
            cur in 1..24 && cur + d <= 25 -> cur + d
            else -> return this
        }
        mine[index] = next
        val newP1 = if (isP1Turn) mine else p1Pos
        val newBot = if (isP1Turn) botPos else mine
        val p1Win = newP1.all { it == 25 }
        val botWin = newBot.all { it == 25 }
        val w = if (p1Win) 1 else if (botWin) 2 else 0
        val bonus = d == 6 && w == 0
        val nextTurn = if (bonus) isP1Turn else !isP1Turn
        return copy(
            p1Pos = newP1,
            botPos = newBot,
            awaitMove = false,
            isP1Turn = if (w == 0) nextTurn else isP1Turn,
            winner = w,
            status = when (w) {
                1 -> "Both tokens home! You win Ludo!"
                2 -> "Bot reached home first!"
                else -> if (bonus) "Rolled 6 — bonus turn!" else if (nextTurn) "Your turn — roll!" else "Bot rolling..."
            }
        )
    }

    fun botStep(): LudoState {
        if (winner != 0 || isP1Turn) return this
        val rolled = roll()
        if (!rolled.awaitMove) return rolled
        val d = rolled.dice ?: return rolled
        val validIdx = rolled.botPos.indices.firstOrNull { idx ->
            val p = rolled.botPos[idx]
            (p == 0 && d == 6) || (p in 1..24 && p + d <= 25)
        } ?: return rolled
        return rolled.moveToken(validIdx)
    }
}

// 8. OCHO (Uno-style Card Game)
data class OchoCard(val color: String, val value: String) // R, B, G, Y and 1..9 / +2

data class OchoState(
    val hand: List<OchoCard> = initialHand(5),
    val botCount: Int = 5,
    val topCard: OchoCard = OchoCard("R", "5"),
    val isP1Turn: Boolean = true,
    val winner: Int = 0,
    val status: String = "Match color (${"R"}) or value (${"5"})"
) {
    companion object {
        private val COLORS = listOf("R", "B", "G", "Y")
        private val VALS = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "+2")
        fun randomCard() = OchoCard(COLORS.random(), VALS.random())
        fun initialHand(n: Int) = List(n) { randomCard() }
    }

    fun canPlay(card: OchoCard): Boolean =
        card.color == topCard.color || card.value == topCard.value

    fun playCard(idx: Int): OchoState {
        if (winner != 0 || !isP1Turn || idx !in hand.indices) return this
        val card = hand[idx]
        if (!canPlay(card)) return this
        val nextHand = hand.toMutableList().apply { removeAt(idx) }
        val botPenalty = if (card.value == "+2") 2 else 0
        val nextBotCount = botCount + botPenalty
        if (nextHand.isEmpty()) {
            return copy(hand = nextHand, topCard = card, winner = 1, status = "OCHO! You emptied your hand!")
        }
        return copy(
            hand = nextHand,
            botCount = nextBotCount,
            topCard = card,
            isP1Turn = false,
            status = "You played ${card.color} ${card.value} — Bot's turn"
        )
    }

    fun drawCard(): OchoState {
        if (winner != 0 || !isP1Turn) return this
        return copy(
            hand = hand + randomCard(),
            isP1Turn = false,
            status = "You drew a card — Bot's turn"
        )
    }

    fun botStep(): OchoState {
        if (winner != 0 || isP1Turn) return this
        val botCards = List(botCount) { randomCard() }
        val playable = botCards.firstOrNull { canPlay(it) }
        return if (playable != null) {
            val nextBot = botCount - 1
            if (nextBot <= 0) {
                copy(botCount = 0, topCard = playable, winner = 2, status = "Bot emptied its hand!")
            } else if (playable.value == "+2") {
                copy(
                    botCount = nextBot,
                    hand = hand + randomCard() + randomCard(),
                    topCard = playable,
                    isP1Turn = true,
                    status = "Bot played +2! You drew 2 cards."
                )
            } else {
                copy(
                    botCount = nextBot,
                    topCard = playable,
                    isP1Turn = true,
                    status = "Bot played ${playable.color} ${playable.value}. Your turn!"
                )
            }
        } else {
            copy(
                botCount = botCount + 1,
                isP1Turn = true,
                status = "Bot drew a card. Your turn!"
            )
        }
    }
}

// 9. BANKROLL (Mini Monopoly 12-tile loop)
data class BankrollTile(val name: String, val price: Int, val owner: Int = 0)

data class BankrollState(
    val tiles: List<BankrollTile> = defaultTiles(),
    val p1Pos: Int = 0,
    val botPos: Int = 0,
    val p1Cash: Int = 500,
    val botCash: Int = 500,
    val isP1Turn: Boolean = true,
    val winner: Int = 0,
    val status: String = "Roll to advance & buy properties!"
) {
    companion object {
        fun defaultTiles() = listOf(
            BankrollTile("GO (+100)", 0),
            BankrollTile("Espresso Bar", 80),
            BankrollTile("Rooftop Cinema", 110),
            BankrollTile("Lo-Fi Studio", 130),
            BankrollTile("Tax (-60)", 0),
            BankrollTile("Skyline Loft", 160),
            BankrollTile("Arcade Club", 120),
            BankrollTile("Harbor Pier", 140),
            BankrollTile("Bonus (+80)", 0),
            BankrollTile("Vinyl Lounge", 150),
            BankrollTile("Neon Plaza", 180),
            BankrollTile("Penthouse", 220)
        )
    }

    fun rollAndAdvance(): BankrollState {
        if (winner != 0 || !isP1Turn) return this
        return advance(player = 1)
    }

    fun buyCurrentTile(): BankrollState {
        if (winner != 0) return this
        val tile = tiles[p1Pos]
        if (tile.price == 0 || tile.owner != 0 || p1Cash < tile.price) return this
        val nextTiles = tiles.toMutableList()
        nextTiles[p1Pos] = tile.copy(owner = 1)
        return copy(
            tiles = nextTiles,
            p1Cash = p1Cash - tile.price,
            isP1Turn = false,
            status = "Bought ${tile.name} for $${tile.price}! Bot's turn."
        )
    }

    fun endTurn(): BankrollState =
        if (winner != 0) this else copy(isP1Turn = false, status = "Bot rolling...")

    fun botStep(): BankrollState {
        if (winner != 0 || isP1Turn) return this
        val afterMove = advance(player = 2)
        if (afterMove.winner != 0) return afterMove
        val tile = afterMove.tiles[afterMove.botPos]
        return if (tile.price > 0 && tile.owner == 0 && afterMove.botCash >= tile.price) {
            val nt = afterMove.tiles.toMutableList()
            nt[afterMove.botPos] = tile.copy(owner = 2)
            afterMove.copy(
                tiles = nt,
                botCash = afterMove.botCash - tile.price,
                isP1Turn = true,
                status = "Bot bought ${tile.name}! Your turn."
            )
        } else {
            afterMove.copy(isP1Turn = true, status = "${afterMove.status} · Your turn!")
        }
    }

    private fun advance(player: Int): BankrollState {
        val roll = Random.nextInt(1, 7)
        val oldPos = if (player == 1) p1Pos else botPos
        val rawNext = oldPos + roll
        val passedGo = rawNext >= tiles.size
        val nextPos = rawNext % tiles.size
        var cashMine = (if (player == 1) p1Cash else botCash) + if (passedGo) 100 else 0
        var cashOpp = if (player == 1) botCash else p1Cash
        val tile = tiles[nextPos]
        var msg = "${if (player == 1) "You" else "Bot"} rolled $roll → ${tile.name}"

        if (tile.name.startsWith("Tax")) cashMine -= 60
        if (tile.name.startsWith("Bonus")) cashMine += 80
        if (tile.owner != 0 && tile.owner != player) {
            val rent = tile.price / 2
            cashMine -= rent
            cashOpp += rent
            msg += " (Paid $$rent rent)"
        }

        val nextP1Cash = if (player == 1) cashMine else cashOpp
        val nextBotCash = if (player == 1) cashOpp else cashMine
        val w = when {
            nextP1Cash <= 0 -> 2
            nextBotCash <= 0 -> 1
            else -> 0
        }
        return copy(
            p1Pos = if (player == 1) nextPos else p1Pos,
            botPos = if (player == 2) nextPos else botPos,
            p1Cash = nextP1Cash,
            botCash = nextBotCash,
            winner = w,
            status = when (w) {
                1 -> "Bot went bankrupt! You win!"
                2 -> "Out of cash! Bot wins!"
                else -> msg
            }
        )
    }
}

// 10. WORD GUESS (5-letter Wordle)
data class WordGuessState(
    val target: String = WORDS.random(),
    val guesses: List<String> = emptyList(),
    val current: String = "",
    val winner: Int = 0, // 1 solved, 2 out of tries
    val status: String = "Guess the 5-letter word in 6 tries"
) {
    companion object {
        val WORDS = listOf(
            "SPARK", "VIBEZ", "MUSIC", "SMILE", "FLAME", "BEACH", "GHOST", "CROWN",
            "CHILL", "STONE", "LIGHT", "DREAM", "STAGE", "VOICE", "HEART", "PARTY"
        )
    }

    fun typeChar(ch: Char): WordGuessState {
        if (winner != 0 || current.length >= 5) return this
        return copy(current = current + ch.uppercaseChar())
    }

    fun backspace(): WordGuessState {
        if (winner != 0 || current.isEmpty()) return this
        return copy(current = current.dropLast(1))
    }

    fun submit(): WordGuessState {
        if (winner != 0 || current.length != 5) return this
        val nextGuesses = guesses + current
        val solved = current == target
        val lost = !solved && nextGuesses.size >= 6
        return copy(
            guesses = nextGuesses,
            current = "",
            winner = when {
                solved -> 1
                lost -> 2
                else -> 0
            },
            status = when {
                solved -> "Solved '$target' in ${nextGuesses.size}/6!"
                lost -> "Out of guesses — word was $target"
                else -> "Guess ${nextGuesses.size + 1} of 6"
            }
        )
    }
}
