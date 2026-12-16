package com.netscholar.app.data

import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await

class AccessRequest(val userId: String, val username: String, val fullName: String, val email: String, val status: String)

/**
 * Locked materials. A locked file is closed on the OWNER'S Google Drive (the public link is switched off).
 * Others can ask for access; when the owner approves, that person's Google account is added to the file in Drive.
 */
object AccessRepo {
    private fun col(postId: String) = Repo.db.collection("posts").document(postId).collection("access_requests")

    suspend fun myStatus(postId: String, uid: String): String? {
        val s = col(postId).document(uid).get().await()
        return if (s.exists()) s.getString("status") else null
    }

    suspend fun request(me: Profile, postId: String, email: String) {
        val doc = mapOf(
            "userId" to me.userId,
            "username" to me.username,
            "fullName" to me.fullName,
            "email" to email.take(120),
            "status" to "pending",
            "createdAt" to FieldValue.serverTimestamp()
        )
        col(postId).document(me.userId).set(doc).await()
    }

    suspend fun cancel(postId: String, uid: String) { col(postId).document(uid).delete().await() }

    suspend fun pending(postId: String): List<AccessRequest> =
        col(postId).whereEqualTo("status", "pending").limit(30).get().await().documents.map {
            AccessRequest(
                it.getString("userId") ?: it.id, it.getString("username").orEmpty(), it.getString("fullName").orEmpty(),
                it.getString("email").orEmpty(), it.getString("status").orEmpty()
            )
        }

    suspend fun decide(postId: String, r: AccessRequest, approve: Boolean) {
        col(postId).document(r.userId).update(
            mapOf("status" to (if (approve) "approved" else "rejected"), "decidedAt" to FieldValue.serverTimestamp())
        ).await()
    }
}
