package com.netscholar.app.data

import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await

data class Report(
    val id: String,
    val targetType: String, // post, comment, quiz, group_message
    val targetId: String,
    val targetPath: String,
    val ownerId: String,
    val preview: String,
    val reason: String,
    val reporterId: String,
    val reporterUsername: String,
    val createdAtMs: Long
)

/** Reports from users, and the admin tools that act on them. Only the admin can read or change reports. */
object ReportRepo {
    val REASONS = listOf("Spam", "Inappropriate Content", "Wrong/Harmful Info", "Harassment", "Plagiarism")

    private fun id(reporterId: String, targetId: String) = "${reporterId}_$targetId"

    suspend fun alreadyReported(me: String, targetId: String): Boolean =
        Repo.db.collection("reports").document(id(me, targetId)).get().await().exists()

    suspend fun report(me: Profile, type: String, targetId: String, path: String, ownerId: String, preview: String, reason: String) {
        val doc = mapOf(
            "targetType" to type,
            "targetId" to targetId,
            "targetPath" to path,
            "targetOwnerId" to ownerId,
            "targetPreview" to preview.take(120),
            "reason" to reason,
            "reporterId" to me.userId,
            "reporterUsername" to me.username,
            "institutionId" to me.institutionId,
            "status" to "open",
            "createdAt" to FieldValue.serverTimestamp()
        )
        Repo.db.collection("reports").document(id(me.userId, targetId)).set(doc).await()
    }

    // ---------------- admin ----------------

    /** Open reports, newest first, max 20 at a time. */
    suspend fun open(): List<Report> =
        Repo.db.collection("reports").whereEqualTo("status", "open").limit(20).get().await().documents.map {
            Report(
                id = it.id,
                targetType = it.getString("targetType").orEmpty(),
                targetId = it.getString("targetId").orEmpty(),
                targetPath = it.getString("targetPath").orEmpty(),
                ownerId = it.getString("targetOwnerId").orEmpty(),
                preview = it.getString("targetPreview").orEmpty(),
                reason = it.getString("reason").orEmpty(),
                reporterId = it.getString("reporterId").orEmpty(),
                reporterUsername = it.getString("reporterUsername").orEmpty(),
                createdAtMs = it.getTimestamp("createdAt")?.toDate()?.time ?: 0L
            )
        }.sortedByDescending { it.createdAtMs }

    private val ID = "[A-Za-z0-9_\\-]+"

    /** Only paths of the exact expected shape can be deleted, whatever a report says. */
    private fun safePath(r: Report): Boolean = when (r.targetType) {
        "post" -> Regex("^posts/$ID$").matches(r.targetPath)
        "quiz" -> Regex("^quizzes/$ID$").matches(r.targetPath)
        "comment" -> Regex("^posts/$ID/comments/$ID$").matches(r.targetPath)
        "group_message" -> Regex("^study_groups/$ID/messages/$ID$").matches(r.targetPath)
        "dm_message" -> Regex("^dms/$ID/dm_messages/$ID$").matches(r.targetPath)
        else -> false
    } && r.targetPath.endsWith("/" + r.targetId)

    private suspend fun deleteTarget(r: Report) {
        if (r.targetType == "dm_message") return // private chats cannot be read or deleted by the admin; the action is recorded only
        require(safePath(r)) { "This report has an unexpected target and was not deleted. Dismiss it." }
        if (r.targetType == "comment") {
            val postId = r.targetPath.split("/")[1]
            val batch = Repo.db.batch()
            batch.delete(Repo.db.document(r.targetPath))
            batch.update(
                Repo.db.collection("posts").document(postId),
                mapOf("commentCount" to FieldValue.increment(-1), "updatedAt" to FieldValue.serverTimestamp())
            )
            try { batch.commit().await() } catch (e: Exception) { Repo.db.document(r.targetPath).delete().await() }
        } else {
            Repo.db.document(r.targetPath).delete().await()
        }
    }

    private suspend fun finish(r: Report, status: String, action: String) {
        Repo.db.collection("reports").document(r.id).update(
            mapOf("status" to status, "resolvedAt" to FieldValue.serverTimestamp(), "action" to action)
        ).await()
    }

    suspend fun deleteAndResolve(r: Report) { deleteTarget(r); finish(r, "resolved", "deleted") }

    suspend fun deleteAndSuspend(r: Report) {
        deleteTarget(r)
        if (r.ownerId.isNotBlank()) setSuspended(r.ownerId, true)
        finish(r, "resolved", "deleted_and_suspended")
    }

    suspend fun dismiss(r: Report) { finish(r, "dismissed", "dismissed") }

    /** A suspended user cannot post, comment, message, vote or join anything (the rules check this on every write). */
    suspend fun setSuspended(userId: String, suspended: Boolean) {
        val upd = mapOf("suspended" to suspended, "updatedAt" to FieldValue.serverTimestamp())
        val batch = Repo.db.batch()
        batch.update(Repo.db.collection("users").document(userId), upd)
        batch.update(Repo.db.collection("public_profiles").document(userId), upd)
        batch.commit().await()
    }

    /** username -> (userId, profile) through the usernames registry. */
    suspend fun findUser(username: String): PublicProfile? {
        val key = username.trim().lowercase().removePrefix("@")
        val reg = Repo.db.collection("usernames").document(key).get().await()
        if (!reg.exists()) return null
        val uid = reg.getString("userId") ?: return null
        return People.profile(uid)
    }

    suspend fun isSuspended(userId: String): Boolean =
        Repo.db.collection("public_profiles").document(userId).get().await().getBoolean("suspended") ?: false
}
