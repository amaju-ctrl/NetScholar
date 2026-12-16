package com.netscholar.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

object CommentRepo {
    const val PAGE = 20

    class Page(val comments: List<Comment>, val cursor: DocumentSnapshot?, val end: Boolean)

    private fun col(postId: String) = Repo.db.collection("posts").document(postId).collection("comments")

    /** Newest first (sortable ids), 20 per page, fetched on demand (no live listener). */
    suspend fun fetch(postId: String, after: DocumentSnapshot?): Page {
        var q: Query = col(postId)
        if (after != null) q = q.startAfter(after)
        val docs = q.limit(PAGE.toLong()).get().await().documents
        return Page(docs.map { it.toComment() }, docs.lastOrNull(), docs.size < PAGE)
    }

    suspend fun add(me: Profile, postId: String, text: String, image: Drive.Uploaded?): Comment {
        val id = newSortableId()
        val now = FieldValue.serverTimestamp()
        val doc = mutableMapOf<String, Any>(
            "postId" to postId,
            "authorId" to me.userId,
            "authorName" to me.fullName,
            "authorUsername" to me.username,
            "authorVerified" to me.studentVerified,
            "authorContributor" to (me.contributorGranted || me.totalUploads >= 5),
            "institutionId" to me.institutionId,
            "text" to text,
            "createdAt" to now,
            "updatedAt" to now
        )
        me.photoUrl?.let { doc["authorPhotoUrl"] = it }
        val imageUrl = image?.let { Drive.thumbnailUrl(it.id) }
        if (image != null) {
            doc["imageDriveFileId"] = image.id
            doc["imageUrl"] = imageUrl!!
            doc["imageMimeType"] = "image/jpeg"
        }
        val batch = Repo.db.batch()
        batch.set(col(postId).document(id), doc)
        batch.update(
            Repo.db.collection("posts").document(postId),
            mapOf("commentCount" to FieldValue.increment(1), "updatedAt" to now)
        )
        batch.commit().await()
        Stats.bump(me.userId, "comments")
        return Comment(id, me.userId, me.fullName, me.username, me.photoUrl, me.studentVerified, text, imageUrl, image?.id)
    }

    suspend fun delete(postId: String, c: Comment, driveToken: String?) {
        val batch = Repo.db.batch()
        batch.delete(col(postId).document(c.id))
        batch.update(
            Repo.db.collection("posts").document(postId),
            mapOf("commentCount" to FieldValue.increment(-1), "updatedAt" to FieldValue.serverTimestamp())
        )
        batch.commit().await()
        if (driveToken != null && c.imageDriveFileId != null) {
            runCatching { Drive.delete(driveToken, c.imageDriveFileId) }
        }
    }
}

private fun DocumentSnapshot.toComment() = Comment(
    id = id,
    authorId = getString("authorId").orEmpty(),
    authorName = getString("authorName").orEmpty(),
    authorUsername = getString("authorUsername").orEmpty(),
    authorPhotoUrl = getString("authorPhotoUrl"),
    authorVerified = getBoolean("authorVerified") ?: false,
    text = getString("text").orEmpty(),
    imageUrl = getString("imageUrl"),
    imageDriveFileId = getString("imageDriveFileId")
)
