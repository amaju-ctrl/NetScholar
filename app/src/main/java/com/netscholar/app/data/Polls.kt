package com.netscholar.app.data

import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await

data class PollKey(val correctIndex: Int, val explanation: String)
data class Winner(val userId: String, val username: String, val fullName: String, val photoUrl: String?, val atMs: Long)

/** CBT polls on question posts. One attempt per person; the answer key unlocks only after you answer. */
object PollRepo {
    private fun post(id: String) = Repo.db.collection("posts").document(id)

    suspend fun myAttempt(uid: String, postId: String): Int? =
        post(postId).collection("poll_attempts").document(uid).get().await().getLong("selectedIndex")?.toInt()

    suspend fun attempt(me: Profile, postId: String, selected: Int) {
        val doc = mutableMapOf<String, Any>(
            "postId" to postId,
            "userId" to me.userId,
            "username" to me.username,
            "fullName" to me.fullName,
            "selectedIndex" to selected.toLong(),
            "createdAt" to FieldValue.serverTimestamp()
        )
        me.photoUrl?.let { doc["photoUrl"] = it }
        post(postId).collection("poll_attempts").document(me.userId).set(doc).await()
        Stats.bump(me.userId, "polls")
    }

    suspend fun key(postId: String): PollKey? {
        val s = post(postId).collection("keys").document("answer").get().await()
        return if (s.exists()) PollKey((s.getLong("correctIndex") ?: 0L).toInt(), s.getString("explanation").orEmpty()) else null
    }

    /** People who chose the correct option, earliest first. Reads at most 50 attempts, on demand only. */
    suspend fun winners(postId: String, correct: Int): List<Winner> =
        post(postId).collection("poll_attempts").whereEqualTo("selectedIndex", correct.toLong()).limit(50).get().await()
            .documents.map {
                Winner(
                    it.getString("userId") ?: it.id, it.getString("username").orEmpty(), it.getString("fullName").orEmpty(),
                    it.getString("photoUrl"), it.getTimestamp("createdAt")?.toDate()?.time ?: 0L
                )
            }.sortedBy { it.atMs }.take(10)
}
