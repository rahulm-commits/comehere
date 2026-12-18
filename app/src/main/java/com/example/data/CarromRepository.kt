package com.example.data

import com.example.model.*
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CarromRepository(
    private val db: FirebaseFirestore
) {
    private fun todayDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun sanitizeId(raw: String, fallback: String = "unknown"): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        return cleaned.ifEmpty { fallback }
    }

    suspend fun ensureCarromAccount(user: PublicProfile): Result<Pair<CarromProfileDoc, CarromVaultDoc>> {
        return try {
            val profRef = db.collection("carromProfiles").document(user.uid)
            val profSnap = profRef.get().await()
            val profile = if (profSnap.exists()) {
                profSnap.toCarromProfileDoc() ?: CarromProfileDoc(uid = user.uid)
            } else {
                val created = CarromProfileDoc(
                    uid = user.uid,
                    displayName = user.displayName.ifBlank { "Player" }.take(60),
                    username = user.username.ifBlank { "player" }.take(32),
                    photoUrl = user.photoUrl.take(350000)
                )
                profRef.set(
                    mapOf(
                        "uid" to created.uid,
                        "displayName" to created.displayName,
                        "username" to created.username,
                        "photoUrl" to created.photoUrl,
                        "xp" to 0L,
                        "level" to 1L,
                        "elo" to 1000L,
                        "wins" to 0L,
                        "losses" to 0L,
                        "matchesPlayed" to 0L,
                        "coinsPocketed" to 0L,
                        "queensCovered" to 0L,
                        "winStreak" to 0L,
                        "bestStreak" to 0L,
                        "equippedStriker" to "ivory_star",
                        "equippedBoard" to "classic_birch",
                        "badges" to emptyList<String>(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                created
            }

            val vaultRef = db.collection("carromVault").document(user.uid)
            val vaultSnap = vaultRef.get().await()
            val vault = if (vaultSnap.exists()) {
                vaultSnap.toCarromVaultDoc() ?: CarromVaultDoc(uid = user.uid)
            } else {
                val created = CarromVaultDoc(uid = user.uid)
                vaultRef.set(
                    mapOf(
                        "uid" to created.uid,
                        "virtualCoins" to 250L,
                        "unlockedStrikers" to listOf("ivory_star"),
                        "unlockedBoards" to listOf("classic_birch"),
                        "lastDailyClaimDate" to "",
                        "dailyStreak" to 0L,
                        "blockedUids" to emptyList<String>(),
                        "soundEnabled" to true,
                        "vibrationEnabled" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                created
            }
            Result.success(profile to vault)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun claimDailyReward(uid: String, vault: CarromVaultDoc): Result<Pair<CarromVaultDoc, Int>> {
        val today = todayDateKey()
        if (vault.lastDailyClaimDate == today) {
            return Result.failure(IllegalStateException("Daily reward already claimed today"))
        }
        return try {
            val nextStreak = (vault.dailyStreak + 1).coerceAtMost(3650)
            val reward = CarromCatalog.DAILY_REWARD_AMOUNTS[(nextStreak - 1) % CarromCatalog.DAILY_REWARD_AMOUNTS.size]
            val nextCoins = (vault.virtualCoins + reward).coerceAtMost(5_000_000)
            db.collection("carromVault").document(uid).update(
                mapOf(
                    "virtualCoins" to nextCoins.toLong(),
                    "lastDailyClaimDate" to today,
                    "dailyStreak" to nextStreak.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val updated = vault.copy(
                virtualCoins = nextCoins,
                lastDailyClaimDate = today,
                dailyStreak = nextStreak
            )
            Result.success(updated to reward)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun buyOrEquipCosmetic(
        uid: String,
        isStriker: Boolean,
        itemId: String,
        price: Int,
        vault: CarromVaultDoc,
        profile: CarromProfileDoc
    ): Result<Pair<CarromProfileDoc, CarromVaultDoc>> {
        val owned = if (isStriker) itemId in vault.unlockedStrikers else itemId in vault.unlockedBoards
        return try {
            if (!owned) {
                if (vault.virtualCoins < price) {
                    return Result.failure(IllegalStateException("Need $price Carrom Coins"))
                }
                val nextCoins = vault.virtualCoins - price
                val nextStrikers = if (isStriker) (vault.unlockedStrikers + itemId).distinct().take(20) else vault.unlockedStrikers
                val nextBoards = if (!isStriker) (vault.unlockedBoards + itemId).distinct().take(20) else vault.unlockedBoards
                val nextBadges = (profile.badges + "fashionista").distinct().take(16)
                val nextStriker = if (isStriker) itemId else profile.equippedStriker
                val nextBoard = if (!isStriker) itemId else profile.equippedBoard

                val batch = db.batch()
                batch.update(
                    db.collection("carromVault").document(uid),
                    mapOf(
                        "virtualCoins" to nextCoins.toLong(),
                        "unlockedStrikers" to nextStrikers,
                        "unlockedBoards" to nextBoards,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.update(
                    db.collection("carromProfiles").document(uid),
                    mapOf(
                        "equippedStriker" to nextStriker,
                        "equippedBoard" to nextBoard,
                        "badges" to nextBadges,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                batch.commit().await()
                Result.success(
                    profile.copy(equippedStriker = nextStriker, equippedBoard = nextBoard, badges = nextBadges) to
                        vault.copy(virtualCoins = nextCoins, unlockedStrikers = nextStrikers, unlockedBoards = nextBoards)
                )
            } else {
                val nextStriker = if (isStriker) itemId else profile.equippedStriker
                val nextBoard = if (!isStriker) itemId else profile.equippedBoard
                db.collection("carromProfiles").document(uid).update(
                    mapOf(
                        "equippedStriker" to nextStriker,
                        "equippedBoard" to nextBoard,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(profile.copy(equippedStriker = nextStriker, equippedBoard = nextBoard) to vault)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun recordMatchOutcome(
        uid: String,
        matchId: String,
        mode: String,
        ruleset: String,
        didWin: Boolean,
        myPocketed: Int,
        coveredQueen: Boolean,
        shotsCount: Int,
        durationSec: Int,
        winnerName: String,
        summary: String,
        profile: CarromProfileDoc,
        vault: CarromVaultDoc
    ): Result<Pair<CarromProfileDoc, CarromVaultDoc>> {
        return try {
            val isPractice = mode == "practice"
            val xpEarned = if (didWin) (if (isPractice) 45 else 95) else (if (isPractice) 18 else 35)
            val coinsEarned = if (didWin) (if (isPractice) 40 else 100) else (if (isPractice) 15 else 25)
            val eloDelta = if (isPractice) 0 else if (didWin) 24 else -14

            val nextXp = (profile.xp + xpEarned).coerceAtMost(10_000_000)
            val (nextLevel, _) = CarromCatalog.levelFromXp(nextXp)
            val nextElo = (profile.elo + eloDelta).coerceIn(100, 5000)
            val nextWins = profile.wins + if (didWin) 1 else 0
            val nextLosses = profile.losses + if (didWin) 0 else 1
            val nextMatches = profile.matchesPlayed + 1
            val nextPocketed = profile.coinsPocketed + myPocketed
            val nextQueens = profile.queensCovered + if (coveredQueen) 1 else 0
            val nextStreak = if (didWin) profile.winStreak + 1 else 0
            val nextBest = maxOf(profile.bestStreak, nextStreak)

            val badges = profile.badges.toMutableSet()
            if (nextWins >= 1) badges.add("first_win")
            if (nextQueens >= 3) badges.add("queen_slayer")
            if (nextBest >= 3) badges.add("streak_3")
            if (nextPocketed >= 50) badges.add("collector_50")
            if (nextMatches >= 10) badges.add("veteran_10")
            val nextBadges = badges.toList().take(16)
            val nextCoins = (vault.virtualCoins + coinsEarned).coerceAtMost(5_000_000)

            val safeDocId = sanitizeId("${matchId}_$uid")
            val batch = db.batch()
            batch.update(
                db.collection("carromProfiles").document(uid),
                mapOf(
                    "xp" to nextXp.toLong(),
                    "level" to nextLevel.toLong(),
                    "elo" to nextElo.toLong(),
                    "wins" to nextWins.toLong(),
                    "losses" to nextLosses.toLong(),
                    "matchesPlayed" to nextMatches.toLong(),
                    "coinsPocketed" to nextPocketed.toLong(),
                    "queensCovered" to nextQueens.toLong(),
                    "winStreak" to nextStreak.toLong(),
                    "bestStreak" to nextBest.toLong(),
                    "badges" to nextBadges,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.update(
                db.collection("carromVault").document(uid),
                mapOf(
                    "virtualCoins" to nextCoins.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.set(
                db.collection("carromMatches").document(safeDocId),
                mapOf(
                    "matchId" to safeDocId,
                    "mode" to mode,
                    "ruleset" to ruleset,
                    "participantUids" to listOf(uid),
                    "winnerUid" to if (didWin) uid else "ai_bot",
                    "winnerName" to winnerName.ifBlank { "Winner" }.take(120),
                    "shotsCount" to shotsCount.coerceIn(0, 1000).toLong(),
                    "durationSec" to durationSec.coerceIn(0, 86400).toLong(),
                    "summary" to summary.take(240),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()

            val updatedProfile = profile.copy(
                xp = nextXp, level = nextLevel, elo = nextElo, wins = nextWins,
                losses = nextLosses, matchesPlayed = nextMatches, coinsPocketed = nextPocketed,
                queensCovered = nextQueens, winStreak = nextStreak, bestStreak = nextBest,
                badges = nextBadges
            )
            val updatedVault = vault.copy(virtualCoins = nextCoins)
            Result.success(updatedProfile to updatedVault)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchLeaderboard(): List<CarromProfileDoc> = runCatching {
        db.collection("carromProfiles")
            .orderBy("elo", Query.Direction.DESCENDING)
            .limit(25)
            .get().await()
            .documents.mapNotNull { it.toCarromProfileDoc() }
    }.getOrDefault(emptyList())

    suspend fun fetchMatchHistory(uid: String): List<CarromMatchHistoryDoc> = runCatching {
        db.collection("carromMatches")
            .whereArrayContains("participantUids", uid)
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(20)
            .get().await()
            .documents.mapNotNull { it.toCarromMatchHistoryDoc() }
    }.getOrDefault(emptyList())
}

fun DocumentSnapshot.toCarromProfileDoc(): CarromProfileDoc? {
    if (!exists()) return null
    return CarromProfileDoc(
        uid = getString("uid") ?: id,
        displayName = getString("displayName") ?: "Player",
        username = getString("username") ?: "player",
        photoUrl = getString("photoUrl") ?: "",
        xp = (getLong("xp") ?: 0L).toInt(),
        level = (getLong("level") ?: 1L).toInt(),
        elo = (getLong("elo") ?: 1000L).toInt(),
        wins = (getLong("wins") ?: 0L).toInt(),
        losses = (getLong("losses") ?: 0L).toInt(),
        matchesPlayed = (getLong("matchesPlayed") ?: 0L).toInt(),
        coinsPocketed = (getLong("coinsPocketed") ?: 0L).toInt(),
        queensCovered = (getLong("queensCovered") ?: 0L).toInt(),
        winStreak = (getLong("winStreak") ?: 0L).toInt(),
        bestStreak = (getLong("bestStreak") ?: 0L).toInt(),
        equippedStriker = getString("equippedStriker") ?: "ivory_star",
        equippedBoard = getString("equippedBoard") ?: "classic_birch",
        badges = (get("badges") as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt")
    )
}

fun DocumentSnapshot.toCarromVaultDoc(): CarromVaultDoc? {
    if (!exists()) return null
    return CarromVaultDoc(
        uid = getString("uid") ?: id,
        virtualCoins = (getLong("virtualCoins") ?: 250L).toInt(),
        unlockedStrikers = (get("unlockedStrikers") as? List<*>)?.mapNotNull { it as? String }.orEmpty().ifEmpty { listOf("ivory_star") },
        unlockedBoards = (get("unlockedBoards") as? List<*>)?.mapNotNull { it as? String }.orEmpty().ifEmpty { listOf("classic_birch") },
        lastDailyClaimDate = getString("lastDailyClaimDate") ?: "",
        dailyStreak = (getLong("dailyStreak") ?: 0L).toInt(),
        blockedUids = (get("blockedUids") as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
        soundEnabled = getBoolean("soundEnabled") ?: true,
        vibrationEnabled = getBoolean("vibrationEnabled") ?: true,
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt")
    )
}

fun DocumentSnapshot.toCarromMatchHistoryDoc(): CarromMatchHistoryDoc? {
    if (!exists()) return null
    return CarromMatchHistoryDoc(
        id = id,
        matchId = getString("matchId") ?: id,
        mode = getString("mode") ?: "practice",
        ruleset = getString("ruleset") ?: "official",
        participantUids = (get("participantUids") as? List<*>)?.mapNotNull { it as? String }.orEmpty(),
        winnerUid = getString("winnerUid") ?: "",
        winnerName = getString("winnerName") ?: "",
        shotsCount = (getLong("shotsCount") ?: 0L).toInt(),
        durationSec = (getLong("durationSec") ?: 0L).toInt(),
        summary = getString("summary") ?: "",
        createdAt = getTimestamp("createdAt")
    )
}
