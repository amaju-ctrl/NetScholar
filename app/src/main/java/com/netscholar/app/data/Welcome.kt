package com.netscholar.app.data

import android.content.Context
import com.google.firebase.Timestamp
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import java.util.Date

class WelcomeMember(
    val uid: String, val name: String, val username: String, val photoUrl: String?,
    val institutionId: String, val institutionName: String
)

class WelcomePost(
    val id: String, val message: String, val bannerUrl: String?, val members: List<WelcomeMember>,
    val likeCount: Long, val commentCount: Long, val createdAtMs: Long
)

class WelcomeComment(val id: String, val authorId: String, val authorName: String, val authorUsername: String, val authorPhotoUrl: String?, val text: String)

class Announcement(
    val id: String, val type: String, val title: String, val body: String,
    val refId: String, val institutionIds: List<String>, val createdAtMs: Long
)

/**
 * Admin welcome posts for new members. ONE post holds everyone who joined since the last one.
 * The global feed shows all of them; an institution's feed shows only that institution's members.
 */
object WelcomeRepo {
    const val MIN_MEMBERS = 5
    const val MAX_MEMBERS = 200
    const val DEFAULT_MESSAGE =
        "🎉 Welcome to NetScholar!\n\nPlease give a warm welcome to our newest members. We are so glad you are here. Learn, share and grow together! 🌍📚"

    private fun meta() = Repo.db.collection("app_meta").document("welcome")
    private fun post(id: String) = Repo.db.collection("welcome_posts").document(id)

    suspend fun since(): Timestamp = meta().get().await().getTimestamp("lastWelcomeAt") ?: Timestamp(0, 0)

    /** Cheap count (one aggregation, not one read per person). */
    suspend fun countNew(since: Timestamp): Long =
        Repo.db.collection("public_profiles").whereGreaterThan("createdAt", since).count().get(AggregateSource.SERVER).await().count

    /** Oldest-first, so the next welcome post can continue from the newest person included. */
    suspend fun newMembers(since: Timestamp): List<Pair<WelcomeMember, Timestamp>> =
        Repo.db.collection("public_profiles").whereGreaterThan("createdAt", since).orderBy("createdAt").limit(MAX_MEMBERS.toLong())
            .get().await().documents.mapNotNull { d ->
                val at = d.getTimestamp("createdAt") ?: return@mapNotNull null
                WelcomeMember(
                    d.getString("userId") ?: d.id, d.getString("fullName").orEmpty(), d.getString("username").orEmpty(),
                    d.getString("photoUrl"), d.getString("institutionId").orEmpty(), d.getString("institutionName").orEmpty()
                ) to at
            }

    suspend fun publish(message: String, banner: Drive.Uploaded?, members: List<Pair<WelcomeMember, Timestamp>>): String {
        require(members.size >= MIN_MEMBERS) { "Wait for at least $MIN_MEMBERS new members." }
        val id = newSortableId()
        val now = FieldValue.serverTimestamp()
        val maps = members.map { (m, _) ->
            val mm = mutableMapOf<String, Any>(
                "uid" to m.uid, "name" to m.name, "username" to m.username,
                "institutionId" to m.institutionId, "institutionName" to m.institutionName
            )
            m.photoUrl?.let { mm["photoUrl"] = it }
            mm
        }
        val doc = mutableMapOf<String, Any>(
            "message" to message, "members" to maps, "memberCount" to members.size.toLong(),
            "likeCount" to 0L, "commentCount" to 0L, "createdAt" to now, "updatedAt" to now
        )
        banner?.let { doc["bannerDriveFileId"] = it.id; doc["bannerUrl"] = Drive.thumbnailUrl(it.id) }
        val note = mapOf(
            "type" to "welcome",
            "title" to "Welcome our new members!",
            "body" to message.lines().firstOrNull { it.isNotBlank() }.orEmpty().take(120),
            "refId" to id,
            "institutionIds" to members.map { it.first.institutionId }.distinct().take(200),
            "createdAt" to now,
            "deleteAt" to Timestamp(Date(System.currentTimeMillis() + 25L * 60 * 60 * 1000))
        )
        val batch = Repo.db.batch()
        batch.set(post(id), doc)
        batch.set(Repo.db.collection("announcements").document(newSortableId()), note)
        batch.set(meta(), mapOf("lastWelcomeAt" to members.last().second))
        batch.commit().await()
        return id
    }

    fun membersFor(p: WelcomePost, institutionId: String?): List<WelcomeMember> =
        if (institutionId == null) p.members else p.members.filter { it.institutionId == institutionId }

    /** Newest welcome post that has someone to show (for an institution: someone from that institution). Reads at most 3. */
    suspend fun latest(institutionId: String?): WelcomePost? {
        val docs = Repo.db.collection("welcome_posts").limit(3).get().await().documents
        return docs.map { it.toWelcome() }.firstOrNull { membersFor(it, institutionId).isNotEmpty() }
    }

    suspend fun myLike(postId: String, uid: String): Boolean = post(postId).collection("likes").document(uid).get().await().exists()

    suspend fun setLike(me: Profile, postId: String, like: Boolean): Long {
        val pRef = post(postId)
        val lRef = pRef.collection("likes").document(me.userId)
        return Repo.db.runTransaction { tx ->
            val p = tx.get(pRef)
            val l = tx.get(lRef)
            var c = p.getLong("likeCount") ?: 0L
            val now = FieldValue.serverTimestamp()
            if (like && !l.exists()) {
                tx.set(lRef, mapOf("userId" to me.userId, "createdAt" to now))
                c += 1
                tx.update(pRef, mapOf("likeCount" to c, "updatedAt" to now))
            } else if (!like && l.exists()) {
                tx.delete(lRef)
                c = (c - 1).coerceAtLeast(0)
                tx.update(pRef, mapOf("likeCount" to c, "updatedAt" to now))
            }
            c
        }.await()
    }

    suspend fun comments(postId: String, after: DocumentSnapshot?): Pair<List<WelcomeComment>, DocumentSnapshot?> {
        var q: Query = post(postId).collection("comments")
        if (after != null) q = q.startAfter(after)
        val docs = q.limit(20).get().await().documents
        return docs.map {
            WelcomeComment(
                it.id, it.getString("authorId").orEmpty(), it.getString("authorName").orEmpty(),
                it.getString("authorUsername").orEmpty(), it.getString("authorPhotoUrl"), it.getString("text").orEmpty()
            )
        } to docs.lastOrNull()
    }

    suspend fun addComment(me: Profile, postId: String, text: String): WelcomeComment {
        val id = newSortableId()
        val now = FieldValue.serverTimestamp()
        val doc = mutableMapOf<String, Any>(
            "authorId" to me.userId, "authorName" to me.fullName, "authorUsername" to me.username, "text" to text, "createdAt" to now
        )
        me.photoUrl?.let { doc["authorPhotoUrl"] = it }
        val batch = Repo.db.batch()
        batch.set(post(postId).collection("comments").document(id), doc)
        batch.update(post(postId), mapOf("commentCount" to FieldValue.increment(1), "updatedAt" to now))
        batch.commit().await()
        return WelcomeComment(id, me.userId, me.fullName, me.username, me.photoUrl, text)
    }

    suspend fun deleteComment(postId: String, c: WelcomeComment) {
        val batch = Repo.db.batch()
        batch.delete(post(postId).collection("comments").document(c.id))
        batch.update(post(postId), mapOf("commentCount" to FieldValue.increment(-1), "updatedAt" to FieldValue.serverTimestamp()))
        batch.commit().await()
    }

    suspend fun announcements(): List<Announcement> =
        Repo.db.collection("announcements").limit(10).get().await().documents.map {
            Announcement(
                it.id, it.getString("type").orEmpty(), it.getString("title").orEmpty(), it.getString("body").orEmpty(),
                it.getString("refId").orEmpty(),
                (it.get("institutionIds") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                it.getTimestamp("createdAt")?.toDate()?.time ?: 0L
            )
        }
}

private fun DocumentSnapshot.toWelcome() = WelcomePost(
    id = id,
    message = getString("message").orEmpty(),
    bannerUrl = getString("bannerUrl"),
    members = ((get("members") as? List<*>) ?: emptyList<Any>()).mapNotNull { m ->
        val x = m as? Map<*, *> ?: return@mapNotNull null
        WelcomeMember(
            x["uid"] as? String ?: "", x["name"] as? String ?: "", x["username"] as? String ?: "",
            x["photoUrl"] as? String, x["institutionId"] as? String ?: "", x["institutionName"] as? String ?: ""
        )
    },
    likeCount = getLong("likeCount") ?: 0L,
    commentCount = getLong("commentCount") ?: 0L,
    createdAtMs = getTimestamp("createdAt")?.toDate()?.time ?: 0L
)

/** What the user chose to be told about, and which notifications they have read. Stored on this phone only. */
object NotifPrefs {
    private const val FILE = "notif_prefs"
    private fun p(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun enabled(ctx: Context, type: String): Boolean = p(ctx).getBoolean("pref_$type", true)
    fun setEnabled(ctx: Context, type: String, v: Boolean) { p(ctx).edit().putBoolean("pref_$type", v).apply() }

    fun readIds(ctx: Context): Set<String> = p(ctx).getStringSet("read", emptySet()) ?: emptySet()
    fun saveRead(ctx: Context, ids: Set<String>) { p(ctx).edit().putStringSet("read", ids.toList().takeLast(300).toSet()).apply() }
}
