package com.example.data

import com.example.model.CarromCoin
import com.example.model.CarromRuleset
import com.example.model.CoinKind
import kotlin.math.*

/**
 * Normalized [0f..1f] Carrom board 2D physics engine for Android Compose Canvas.
 */
object CarromPhysics {
    const val POCKET_OFFSET = 0.088f
    const val POCKET_RADIUS = 0.044f
    const val COIN_RADIUS = 0.0255f
    const val STRIKER_RADIUS = 0.033f
    const val RAIL_INSET = 0.064f

    val POCKETS = listOf(
        POCKET_OFFSET to POCKET_OFFSET,
        (1f - POCKET_OFFSET) to POCKET_OFFSET,
        POCKET_OFFSET to (1f - POCKET_OFFSET),
        (1f - POCKET_OFFSET) to (1f - POCKET_OFFSET)
    )

    fun createInitialRack(): List<CarromCoin> {
        val list = mutableListOf<CarromCoin>()
        val cx = 0.5f
        val cy = 0.5f
        list.add(CarromCoin("queen", CoinKind.QUEEN, cx, cy, radius = COIN_RADIUS))

        val r1 = COIN_RADIUS * 2.08f
        for (i in 0 until 6) {
            val angle = Math.toRadians((i * 60.0) - 90.0).toFloat()
            val kind = if (i % 2 == 0) CoinKind.WHITE else CoinKind.BLACK
            list.add(
                CarromCoin(
                    id = "c1_$i",
                    kind = kind,
                    x = cx + cos(angle) * r1,
                    y = cy + sin(angle) * r1,
                    radius = COIN_RADIUS
                )
            )
        }

        val r2 = COIN_RADIUS * 4.15f
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30.0) - 90.0).toFloat()
            val kind = when {
                i % 2 == 0 -> CoinKind.WHITE
                else -> CoinKind.BLACK
            }
            list.add(
                CarromCoin(
                    id = "c2_$i",
                    kind = kind,
                    x = cx + cos(angle) * r2,
                    y = cy + sin(angle) * r2,
                    radius = COIN_RADIUS
                )
            )
        }
        return list
    }

    fun stepPhysics(
        coins: List<CarromCoin>,
        dt: Float = 1f / 60f
    ): Pair<List<CarromCoin>, List<CarromCoin>> {
        val mutable = coins.map { it.copy() }.toMutableList()
        val newlyPocketed = mutableListOf<CarromCoin>()
        val subSteps = 3
        val subDt = dt / subSteps

        repeat(subSteps) {
            for (i in mutable.indices) {
                val c = mutable[i]
                if (c.pocketed) continue
                var nx = c.x + c.vx * subDt
                var ny = c.y + c.vy * subDt
                var nvx = c.vx * 0.986f
                var nvy = c.vy * 0.986f

                val minB = RAIL_INSET + c.radius
                val maxB = 1f - RAIL_INSET - c.radius
                if (nx < minB) {
                    nx = minB
                    nvx = abs(nvx) * 0.82f
                } else if (nx > maxB) {
                    nx = maxB
                    nvx = -abs(nvx) * 0.82f
                }
                if (ny < minB) {
                    ny = minB
                    nvy = abs(nvy) * 0.82f
                } else if (ny > maxB) {
                    ny = maxB
                    nvy = -abs(nvy) * 0.82f
                }

                // Pocket check
                var pocketedNow = false
                for ((px, py) in POCKETS) {
                    val dx = nx - px
                    val dy = ny - py
                    if (hypot(dx, dy) < POCKET_RADIUS + c.radius * 0.25f) {
                        pocketedNow = true
                        break
                    }
                }

                if (pocketedNow) {
                    val pocketed = c.copy(x = nx, y = ny, vx = 0f, vy = 0f, pocketed = true)
                    mutable[i] = pocketed
                    newlyPocketed.add(pocketed)
                } else {
                    if (hypot(nvx, nvy) < 0.008f) {
                        nvx = 0f
                        nvy = 0f
                    }
                    mutable[i] = c.copy(x = nx, y = ny, vx = nvx, vy = nvy)
                }
            }

            // Circle-circle elastic collisions
            for (i in mutable.indices) {
                val a = mutable[i]
                if (a.pocketed) continue
                for (j in i + 1 until mutable.size) {
                    val b = mutable[j]
                    if (b.pocketed) continue
                    val dx = b.x - a.x
                    val dy = b.y - a.y
                    val dist = hypot(dx, dy)
                    val minDist = a.radius + b.radius
                    if (dist > 0.00001f && dist < minDist) {
                        val nx = dx / dist
                        val ny = dy / dist
                        val overlap = (minDist - dist) * 0.5f

                        val massA = if (a.kind == CoinKind.STRIKER) 2.2f else 1f
                        val massB = if (b.kind == CoinKind.STRIKER) 2.2f else 1f

                        val ax = a.x - nx * overlap
                        val ay = a.y - ny * overlap
                        val bx = b.x + nx * overlap
                        val by = b.y + ny * overlap

                        val rvx = b.vx - a.vx
                        val rvy = b.vy - a.vy
                        val velAlongNormal = rvx * nx + rvy * ny
                        if (velAlongNormal < 0f) {
                            val e = 0.88f
                            val jImpulse = -(1f + e) * velAlongNormal / (1f / massA + 1f / massB)
                            val ix = jImpulse * nx
                            val iy = jImpulse * ny
                            mutable[i] = a.copy(
                                x = ax, y = ay,
                                vx = a.vx - ix / massA,
                                vy = a.vy - iy / massA
                            )
                            mutable[j] = b.copy(
                                x = bx, y = by,
                                vx = b.vx + ix / massB,
                                vy = b.vy + iy / massB
                            )
                        } else {
                            mutable[i] = a.copy(x = ax, y = ay)
                            mutable[j] = b.copy(x = bx, y = by)
                        }
                    }
                }
            }
        }
        return mutable to newlyPocketed
    }

    fun isMoving(coins: List<CarromCoin>): Boolean =
        coins.any { !it.pocketed && (abs(it.vx) > 0.001f || abs(it.vy) > 0.001f) }

    fun computeAiShotVelocity(
        coins: List<CarromCoin>,
        strikerX: Float,
        strikerY: Float,
        aiKind: CoinKind
    ): Pair<Float, Float> {
        val target = coins.firstOrNull { !it.pocketed && it.kind == aiKind }
            ?: coins.firstOrNull { !it.pocketed && it.kind == CoinKind.QUEEN }
            ?: coins.firstOrNull { !it.pocketed && it.kind != CoinKind.STRIKER }

        if (target == null) return 0f to -1.1f
        val dx = target.x - strikerX
        val dy = target.y - strikerY
        val dist = hypot(dx, dy).coerceAtLeast(0.05f)
        val speed = 1.45f
        return (dx / dist) * speed to (dy / dist) * speed
    }
}

data class CarromMatchUiState(
    val matchId: String = "match_${System.currentTimeMillis()}",
    val ruleset: CarromRuleset = CarromRuleset.OFFICIAL,
    val mode: String = "practice",
    val coins: List<CarromCoin> = emptyList(),
    val strikerX: Float = 0.5f,
    val currentTurnIsPlayer1: Boolean = true,
    val player1Kind: CoinKind? = null,
    val player2Kind: CoinKind? = null,
    val queenOwnerTeam: Int? = null, // null = on board or pending cover; 1 = P1, 2 = P2
    val queenPendingCoverBy: Int? = null,
    val shotsCount: Int = 0,
    val statusBanner: String = "Slide striker & drag back to shoot!",
    val winnerTeam: Int? = null, // 1 = Player 1, 2 = Player 2 / AI
    val startedAtMs: Long = System.currentTimeMillis(),
    val isMoving: Boolean = false
)
