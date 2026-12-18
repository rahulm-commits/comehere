package com.example.data

import com.example.model.*
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class ModerationRepository(
    private val db: FirebaseFirestore
) {
    suspend fun checkIsAdmin(user: FirebaseUser?): Boolean {
        if (user == null || !user.isEmailVerified) return false
        if (AuthRepository.isBootstrapAdminEmail(user.email)) return true
        return runCatching {
            db.collection("admins").document(user.uid).get().await().exists()
        }.getOrDefault(false)
    }

    fun observeBanStatus(uid: String): Flow<ModerationBanDoc?> = callbackFlow {
        val reg = db.collection("moderationBans").document(uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    close(err)
                    return@addSnapshotListener
                }
                val doc = snap?.toModerationBanDoc()
                trySend(if (doc?.status == "banned") doc else null)
            }
        awaitClose { reg.remove() }
    }

    suspend fun submitModerationReport(
        reporterUid: String,
        targetUid: String,
        category: String,
        contextId: String,
        contextSummary: String,
        reason: String
    ): Result<Unit> {
        val cleanReason = reason.trim().take(300)
        if (cleanReason.length < 2) {
            return Result.failure(IllegalArgumentException("Please provide a short reason"))
        }
        val safeTarget = if (targetUid.isNotBlank() && targetUid != reporterUid) {
            targetUid.take(128)
        } else {
            "reported_content"
        }
        return try {
            db.collection("moderationReports").add(
                mapOf(
                    "reporterUid" to reporterUid,
                    "targetUid" to safeTarget,
                    "category" to category,
                    "contextId" to contextId.take(260),
                    "contextSummary" to contextSummary.take(300),
                    "reason" to cleanReason,
                    "status" to "open",
                    "reviewedByUid" to "",
                    "resolutionNote" to "",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ---- Admin Operations ----

    suspend fun fetchAdminReports(): Pair<List<ModerationReportDoc>, List<CarromReportItem>> {
        val mod = runCatching {
            db.collection("moderationReports")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(60).get().await()
                .documents.mapNotNull { it.toModerationReportDoc() }
        }.getOrDefault(emptyList())

        val carrom = runCatching {
            db.collection("carromReports")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(40).get().await()
                .documents.mapNotNull { it.toCarromReportItem() }
        }.getOrDefault(emptyList())
        return mod to carrom
    }

    suspend fun fetchAllProfiles(): List<PublicProfile> = runCatching {
        db.collection("publicProfiles").limit(120).get().await()
            .documents.mapNotNull { it.toPublicProfile() }
    }.getOrDefault(emptyList())

    suspend fun fetchBans(): List<ModerationBanDoc> = runCatching {
        db.collection("moderationBans").limit(80).get().await()
            .documents.mapNotNull { it.toModerationBanDoc() }
    }.getOrDefault(emptyList())

    suspend fun fetchAdmins(): List<AdminRoleDoc> = runCatching {
        db.collection("admins").limit(40).get().await()
            .documents.mapNotNull { it.toAdminRoleDoc() }
    }.getOrDefault(emptyList())

    suspend fun fetchAuditLogs(): List<ModerationLogDoc> = runCatching {
        db.collection("moderationLogs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(60).get().await()
            .documents.mapNotNull { it.toModerationLogDoc() }
    }.getOrDefault(emptyList())

    suspend fun updateReportStatus(
        reportId: String,
        status: String,
        adminUid: String,
        adminEmail: String,
        resolutionNote: String
    ): Result<Unit> {
        return try {
            db.collection("moderationReports").document(reportId).update(
                mapOf(
                    "status" to status,
                    "reviewedByUid" to adminUid,
                    "resolutionNote" to resolutionNote.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendLog(adminUid, adminEmail, "report_$status", "report", reportId, resolutionNote)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun setUserBan(
        targetUid: String,
        displayName: String,
        ban: Boolean,
        reason: String,
        adminUid: String,
        adminEmail: String
    ): Result<Unit> {
        return try {
            val cleanName = displayName.trim().ifBlank { "Member" }.take(60)
            val cleanReason = reason.trim().ifBlank { "Moderation action" }.take(300)
            val cleanEmail = adminEmail.trim().ifBlank { "admin@knect.app" }.take(254)
            val ref = db.collection("moderationBans").document(targetUid)
            val existing = ref.get().await()
            val status = if (ban) "banned" else "active"
            if (!existing.exists()) {
                ref.set(
                    mapOf(
                        "uid" to targetUid,
                        "displayName" to cleanName,
                        "reason" to cleanReason,
                        "status" to status,
                        "bannedByUid" to adminUid,
                        "bannedByEmail" to cleanEmail,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "status" to status,
                        "reason" to cleanReason,
                        "bannedByUid" to adminUid,
                        "bannedByEmail" to cleanEmail,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            appendLog(adminUid, cleanEmail, if (ban) "ban_user" else "unban_user", "user", targetUid, cleanReason)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun grantAdminRole(
        targetUid: String,
        email: String,
        displayName: String,
        grantedByUid: String,
        adminEmail: String
    ): Result<Unit> {
        return try {
            db.collection("admins").document(targetUid).set(
                mapOf(
                    "uid" to targetUid.trim(),
                    "email" to email.trim().take(254),
                    "displayName" to displayName.trim().ifBlank { "Moderator" }.take(60),
                    "grantedByUid" to grantedByUid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            appendLog(grantedByUid, adminEmail, "grant_admin", "admin", targetUid, "Granted moderator role")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun revokeAdminRole(targetUid: String, adminUid: String, adminEmail: String): Result<Unit> {
        return try {
            db.collection("admins").document(targetUid).delete().await()
            appendLog(adminUid, adminEmail, "revoke_admin", "admin", targetUid, "Revoked moderator role")
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun appendLog(
        adminUid: String,
        adminEmail: String,
        action: String,
        targetType: String,
        targetId: String,
        details: String
    ) {
        runCatching {
            db.collection("moderationLogs").add(
                mapOf(
                    "adminUid" to adminUid,
                    "adminEmail" to adminEmail.ifBlank { "admin@knect.app" }.take(254),
                    "action" to action.take(64),
                    "targetType" to targetType,
                    "targetId" to targetId.take(260),
                    "details" to details.ifBlank { action }.take(400),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }
}

fun DocumentSnapshot.toModerationBanDoc(): ModerationBanDoc? {
    if (!exists()) return null
    return ModerationBanDoc(
        uid = getString("uid") ?: id,
        displayName = getString("displayName") ?: "Member",
        reason = getString("reason") ?: "",
        status = getString("status") ?: "active",
        bannedByUid = getString("bannedByUid") ?: "",
        bannedByEmail = getString("bannedByEmail") ?: "",
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt")
    )
}

fun DocumentSnapshot.toModerationReportDoc(): ModerationReportDoc? {
    if (!exists()) return null
    return ModerationReportDoc(
        id = id,
        reporterUid = getString("reporterUid") ?: "",
        targetUid = getString("targetUid") ?: "",
        category = getString("category") ?: "profile",
        contextId = getString("contextId") ?: "",
        contextSummary = getString("contextSummary") ?: "",
        reason = getString("reason") ?: "",
        status = getString("status") ?: "open",
        reviewedByUid = getString("reviewedByUid") ?: "",
        resolutionNote = getString("resolutionNote") ?: "",
        createdAt = getTimestamp("createdAt"),
        updatedAt = getTimestamp("updatedAt")
    )
}

fun DocumentSnapshot.toAdminRoleDoc(): AdminRoleDoc? {
    if (!exists()) return null
    return AdminRoleDoc(
        uid = getString("uid") ?: id,
        email = getString("email") ?: "",
        displayName = getString("displayName") ?: "Moderator",
        grantedByUid = getString("grantedByUid") ?: "",
        createdAt = getTimestamp("createdAt")
    )
}

fun DocumentSnapshot.toModerationLogDoc(): ModerationLogDoc? {
    if (!exists()) return null
    return ModerationLogDoc(
        id = id,
        adminUid = getString("adminUid") ?: "",
        adminEmail = getString("adminEmail") ?: "",
        action = getString("action") ?: "",
        targetType = getString("targetType") ?: "report",
        targetId = getString("targetId") ?: "",
        details = getString("details") ?: "",
        createdAt = getTimestamp("createdAt")
    )
}

fun DocumentSnapshot.toCarromReportItem(): CarromReportItem? {
    if (!exists()) return null
    return CarromReportItem(
        id = id,
        reporterUid = getString("reporterUid") ?: "",
        targetUid = getString("targetUid") ?: "",
        matchId = getString("matchId") ?: "",
        reason = getString("reason") ?: "",
        createdAt = getTimestamp("createdAt")
    )
}
