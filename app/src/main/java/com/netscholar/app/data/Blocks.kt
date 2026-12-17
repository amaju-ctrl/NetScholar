package com.netscholar.app.data

import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await

/**
 * Blocked people. Their posts, comments and messages are hidden from you, and they cannot start or continue a private chat
 * with you (the database refuses it). The list is loaded once per session.
 */
object Blocks {
    @Volatile private var ids: Set<String> = emptySet()
    @Volatile private var loadedFor: String? = null

    fun has(uid: String) = uid in ids
    fun all(): Set<String> = ids
    fun clear() { ids = emptySet(); loadedFor = null }

    private fun col(uid: String) = Repo.db.collection("users").document(uid).collection("blocked")

    suspend fun load(uid: String) {
        if (loadedFor == uid) return
        ids = col(uid).limit(300).get().await().documents.map { it.id }.toSet()
        loadedFor = uid
    }

    suspend fun block(me: Profile, target: PublicProfile) {
        col(me.userId).document(target.userId).set(
            mapOf("userId" to target.userId, "username" to target.username, "fullName" to target.fullName, "createdAt" to FieldValue.serverTimestamp())
        ).await()
        ids = ids + target.userId
    }

    suspend fun unblock(me: Profile, targetId: String) {
        col(me.userId).document(targetId).delete().await()
        ids = ids - targetId
    }

    class Entry(val userId: String, val username: String, val fullName: String)

    suspend fun list(uid: String): List<Entry> =
        col(uid).limit(300).get().await().documents.map { Entry(it.id, it.getString("username").orEmpty(), it.getString("fullName").orEmpty()) }
}
