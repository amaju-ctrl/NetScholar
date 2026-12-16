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
            "postType" to n.postType,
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
            "ratingSum" to 0L,
            "ratingCount" to 0L,
            "averageRating" to 0.0,
            "commentCount" to 0L,
            "createdAt" to now,
            "updatedAt" to now
        )
        if (n.fileUrl.isNotBlank()) doc["fileUrl"] = n.fileUrl
        n.imageDriveFileId?.let { doc["imageDriveFileId"] = it }
        n.imageUrl?.let { doc["imageUrl"] = it }
        n.imageMimeType?.let { doc["imageMimeType"] = it }
        n.fileName?.let { doc["fileName"] = it.take(200) }
        n.driveFileId?.let { doc["driveFileId"] = it }
        n.webViewLink?.let { doc["webViewLink"] = it }
        n.webContentLink?.let { doc["webContentLink"] = it }
        n.mimeType?.let { doc["mimeType"] = it }
        p.photoUrl?.let { doc["authorPhotoUrl"] = it }
        doc["searchTokens"] = SearchTokens.forIndex(p.institutionId, n.title, n.courseName, n.description, n.category, p.department, p.faculty)
        doc["department"] = p.department
        doc["faculty"] = p.faculty
        if (n.bg in 1..10) doc["bg"] = n.bg.toLong()
        if (!n.code.isNullOrBlank() && n.codeLang != null) { doc["code"] = n.code.take(4000); doc["codeLang"] = n.codeLang }
        n.pollOptions?.let { doc["poll"] = mapOf("options" to it, "points" to n.pollPoints.toLong()) }

        val counter = mapOf("totalUploads" to FieldValue.increment(1), "updatedAt" to now)
        val batch = Repo.db.batch()
        batch.set(Repo.db.collection("posts").document(id), doc)
        if (n.pollOptions != null) {
            // The correct answer lives in a SEPARATE document that only the author (and people who already answered) can read.
            val key = mutableMapOf<String, Any>("correctIndex" to n.pollCorrect.toLong())
            if (n.pollExplanation.isNotBlank()) key["explanation"] = n.pollExplanation.take(500)
            batch.set(Repo.db.collection("posts").document(id).collection("keys").document("answer"), key)
        }
        batch.update(Repo.db.collection("users").document(p.userId), counter)
        batch.update(Repo.db.collection("public_profiles").document(p.userId), counter)
        batch.commit().await()
        Stats.bump(p.userId, "posts")
        lastPostAt = System.currentTimeMillis()
        return id
    }

    suspend fun delete(post: Post, driveToken: String?) {
        Repo.db.collection("posts").document(post.id).delete().await()
        if (driveToken != null) {
            post.driveFileId?.let { runCatching { Drive.delete(driveToken, it) } }
            post.imageDriveFileId?.let { runCatching { Drive.delete(driveToken, it) } }
        }
    }

    // ---- ratings: posts/{postId}/ratings/{uid}; post counters change in the SAME transaction ----
    suspend fun myRating(uid: String, postId: String): Int? =
        Repo.db.collection("posts").document(postId).collection("ratings").document(uid).get().await()
            .getLong("stars")?.toInt()

    suspend fun rate(me: Profile, post: Post, stars: Int): Post {
        require(stars in 1..5) { "Pick 1 to 5 stars." }
        require(post.authorId != me.userId) { "You cannot rate your own post." }
        val postRef = Repo.db.collection("posts").document(post.id)
        val rRef = postRef.collection("ratings").document(me.userId)
        val result = Repo.db.runTransaction { tx ->
            val p = tx.get(postRef)
            val r = tx.get(rRef)
            var sum = p.getLong("ratingSum") ?: 0L
            var count = p.getLong("ratingCount") ?: 0L
            val now = FieldValue.serverTimestamp()
            if (r.exists()) {
                sum = sum - (r.getLong("stars") ?: 0L) + stars
                tx.update(rRef, mapOf("stars" to stars.toLong(), "updatedAt" to now))
            } else {
                sum += stars
                count += 1
                tx.set(rRef, mapOf("postId" to post.id, "userId" to me.userId, "stars" to stars.toLong(), "createdAt" to now, "updatedAt" to now))
            }
            val avg = sum.toDouble() / count
            tx.update(postRef, mapOf("ratingSum" to sum, "ratingCount" to count, "averageRating" to avg, "updatedAt" to now))
            count to avg
        }.await()
        Stats.bump(me.userId, "ratings")
        return post.copy(ratingCount = result.first, averageRating = result.second)
    }

    suspend fun myPosts(uid: String): List<Post> =
        Repo.db.collection("posts").whereEqualTo("authorId", uid).limit(200).get().await().documents.map { it.toPost() }

    /** Authors can fix their own text, level, category and colour. Search words are rebuilt to match. */
    suspend fun update(p: Post, title: String, course: String, description: String, level: String, category: String, bg: Int): Post {
        val isMaterial = p.postType == "MATERIAL"
        val cat = if (isMaterial) category else p.category
        val upd = mutableMapOf<String, Any>(
            "title" to title, "courseName" to course, "description" to description, "level" to level,
            "searchTokens" to SearchTokens.forIndex(p.institutionId, title, course, description, cat, p.department, p.faculty),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        if (isMaterial) upd["category"] = category
        upd["bg"] = if (bg in 1..10) bg.toLong() else FieldValue.delete()
        Repo.db.collection("posts").document(p.id).update(upd).await()
        return p.copy(title = title, courseName = course, description = description, level = level, category = cat, bg = bg)
    }

    /** One word looked up with array-contains; the screen checks the other words. institutionId limits it to one school. */
    suspend fun search(word: String, institutionId: String?): List<Post> {
        val token = if (institutionId != null) "$institutionId|$word" else word
        return Repo.db.collection("posts").whereArrayContains("searchTokens", token).limit(50).get().await().documents.map { it.toPost() }
    }

    suspend fun setLocked(postId: String, locked: Boolean) {
        Repo.db.collection("posts").document(postId).update(mapOf("locked" to locked, "updatedAt" to FieldValue.serverTimestamp())).await()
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
    postType = getString("postType") ?: "MATERIAL",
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
    imageDriveFileId = getString("imageDriveFileId"),
    imageUrl = getString("imageUrl"),
    pollOptions = ((get("poll") as? Map<*, *>)?.get("options") as? List<*>)?.filterIsInstance<String>(),
    pollPoints = (((get("poll") as? Map<*, *>)?.get("points")) as? Long)?.toInt() ?: 1,
    bg = (getLong("bg") ?: 0L).toInt(),
    code = getString("code"),
    codeLang = getString("codeLang"),
    department = getString("department").orEmpty(),
    faculty = getString("faculty").orEmpty(),
    locked = getBoolean("locked") ?: false,
    ratingCount = getLong("ratingCount") ?: 0L,
    averageRating = getDouble("averageRating") ?: 0.0,
    commentCount = getLong("commentCount") ?: 0L,
    createdAt = getTimestamp("createdAt")
)
