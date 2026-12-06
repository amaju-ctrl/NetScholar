package com.netscholar.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

object PostRepo {
    const val PAGE = 15
    const val COOLDOWN_MS = 30_000L
    val CATEGORIES = listOf("Handout", "Assignment", "Exam", "CBT", "Practical")
    val POST_LEVELS = LEVELS + "All"

    @Volatile var lastPostAt: Long = 0L

    class Page(val posts: List<Post>, val cursor: DocumentSnapshot?, val end: Boolean)

    /** institutionId == null -> Explore Global. Default document-id order = newest first (see newSortableId). */
    suspend fun fetch(institutionId: String?, after: DocumentSnapshot?): Page {
        var q: Query = Repo.db.collection("posts")
        if (institutionId != null) q = q.whereEqualTo("institutionId", institutionId)
        if (after != null) q = q.startAfter(after)
        val docs = q.limit(PAGE.toLong()).get().await().documents
        return Page(docs.map { it.toPost() }, docs.lastOrNull(), docs.size < PAGE)
    }

    suspend fun create(p: Profile, n: NewPost): String {
        val id = newSortableId()
        val now = FieldValue.serverTimestamp()
        val doc = mutableMapOf<String, Any>(
            "postType" to "MATERIAL",
            "authorId" to p.userId,
            "authorName" to p.fullName,
            "authorUsername" to p.username,
            "authorVerified" to p.studentVerified,
            "authorContributor" to (p.contributorGranted || p.totalUploads >= 5),
            "institutionId" to p.institutionId,
            "title" to n.title,
            "courseName" to n.courseName,
            "description" to n.description,
            "level" to n.level,
            "category" to n.category,
            "fileFormat" to n.fileFormat,
            "fileUrl" to n.fileUrl,
            "ratingSum" to 0L,
            "ratingCount" to 0L,
            "averageRating" to 0.0,
            "commentCount" to 0L,
            "createdAt" to now,
            "updatedAt" to now
        )
        n.fileName?.let { doc["fileName"] = it.take(200) }
        n.driveFileId?.let { doc["driveFileId"] = it }
        n.webViewLink?.let { doc["webViewLink"] = it }
        n.webContentLink?.let { doc["webContentLink"] = it }
        n.mimeType?.let { doc["mimeType"] = it }
        p.photoUrl?.let { doc["authorPhotoUrl"] = it }

        val counter = mapOf("totalUploads" to FieldValue.increment(1), "updatedAt" to now)
        val batch = Repo.db.batch()
        batch.set(Repo.db.collection("posts").document(id), doc)
        batch.update(Repo.db.collection("users").document(p.userId), counter)
        batch.update(Repo.db.collection("public_profiles").document(p.userId), counter)
        batch.commit().await()
        lastPostAt = System.currentTimeMillis()
        return id
    }

    suspend fun delete(post: Post, driveToken: String?) {
        Repo.db.collection("posts").document(post.id).delete().await()
        if (driveToken != null && post.driveFileId != null) {
            runCatching { Drive.delete(driveToken, post.driveFileId) }
        }
    }

    // ---- saved bookmarks: users/{uid}/saved_materials/{postId} ----
    suspend fun save(uid: String, post: Post) {
        val doc = mapOf(
            "userId" to uid,
            "materialId" to post.id,
            "title" to post.title,
            "courseName" to post.courseName,
            "fileFormat" to post.fileFormat,
            "fileUrl" to post.fileUrl,
            "createdAt" to FieldValue.serverTimestamp()
        )
        Repo.db.collection("users").document(uid).collection("saved_materials").document(post.id).set(doc).await()
    }

    suspend fun unsave(uid: String, postId: String) {
        Repo.db.collection("users").document(uid).collection("saved_materials").document(postId).delete().await()
    }

    suspend fun saved(uid: String): List<SavedItem> =
        Repo.db.collection("users").document(uid).collection("saved_materials").limit(50).get().await().documents.map {
            SavedItem(
                id = it.id,
                title = it.getString("title").orEmpty(),
                courseName = it.getString("courseName").orEmpty(),
                fileFormat = it.getString("fileFormat").orEmpty(),
                fileUrl = it.getString("fileUrl").orEmpty()
            )
        }
}

private fun DocumentSnapshot.toPost() = Post(
    id = id,
    authorId = getString("authorId").orEmpty(),
    authorName = getString("authorName").orEmpty(),
    authorUsername = getString("authorUsername").orEmpty(),
    authorPhotoUrl = getString("authorPhotoUrl"),
    authorVerified = getBoolean("authorVerified") ?: false,
    authorContributor = getBoolean("authorContributor") ?: false,
    institutionId = getString("institutionId").orEmpty(),
    title = getString("title").orEmpty(),
    courseName = getString("courseName").orEmpty(),
    description = getString("description").orEmpty(),
    level = getString("level").orEmpty(),
    category = getString("category").orEmpty(),
    fileFormat = getString("fileFormat").orEmpty(),
    fileUrl = getString("fileUrl").orEmpty(),
    fileName = getString("fileName"),
    driveFileId = getString("driveFileId"),
    ratingCount = getLong("ratingCount") ?: 0L,
    averageRating = getDouble("averageRating") ?: 0.0,
    commentCount = getLong("commentCount") ?: 0L,
    createdAt = getTimestamp("createdAt")
)
