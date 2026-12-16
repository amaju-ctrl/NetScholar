package com.netscholar.app.data

import android.content.Context
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

/**
 * Deletes the person's account and the content they created. Files and photos that live in THEIR OWN Google Drive
 * are theirs: we delete the ones the app created for their posts when Drive access is available.
 */
object AccountRepo {
    private suspend fun deleteAll(q: Query, rounds: Int = 5) {
        repeat(rounds) {
            val docs = q.limit(200).get().await().documents
            if (docs.isEmpty()) return
            docs.forEach { it.reference.delete().await() }
            if (docs.size < 200) return
        }
    }

    suspend fun deleteEverything(ctx: Context, p: Profile, onStep: (String) -> Unit) {
        require(!Repo.isAdmin()) { "The admin account cannot be deleted here." }
        val db = Repo.db
        val uid = p.userId

        onStep("Removing your posts and files...")
        val token = runCatching { Drive.authorize(ctx) }.getOrNull()?.let { if (it.hasResolution()) null else it.accessToken }
        repeat(5) {
            val posts = PostRepo.myPosts(uid)
            if (posts.isEmpty()) return@repeat
            posts.forEach { runCatching { PostRepo.delete(it, token) } }
        }

        onStep("Removing your quizzes, groups and events...")
        deleteAll(db.collection("quizzes").whereEqualTo("creatorId", uid))
        deleteAll(db.collection("study_groups").whereEqualTo("creatorId", uid))
        deleteAll(db.collection("events").whereEqualTo("creatorId", uid))

        onStep("Removing your comments...")
        // needs the one-time collection-group index described in the README; skipped if it is not set up
        runCatching { deleteAll(db.collectionGroup("comments").whereEqualTo("authorId", uid), rounds = 3) }

        onStep("Removing your profile...")
        for (sub in listOf("saved_materials", "joined_groups", "following", "followers", "blocked", "stats")) {
            runCatching { deleteAll(db.collection("users").document(uid).collection(sub)) }
        }
        runCatching { db.collection("alumni_requests").document(uid).delete().await() }
        db.collection("public_profiles").document(uid).delete().await()
        db.collection("usernames").document(p.username).delete().await()
        db.collection("users").document(uid).delete().await()

        onStep("Closing your sign-in...")
        Repo.auth.currentUser?.delete()?.await()
    }
}
