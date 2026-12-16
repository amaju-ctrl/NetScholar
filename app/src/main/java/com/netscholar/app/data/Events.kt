package com.netscholar.app.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import java.util.Date

data class Event(
    val id: String,
    val groupId: String,
    val groupName: String,
    val institutionId: String,
    val creatorId: String,
    val creatorName: String,
    val creatorUsername: String,
    val creatorPhotoUrl: String?,
    val title: String,
    val description: String,
    val location: String,
    val startAtMs: Long,
    val interestedCount: Long
)

class InterestResult(val count: Long, val joinedGroup: Boolean)

/**
 * Events belong to a PUBLIC study group. Tapping "Interested" counts you, schedules a reminder on your phone,
 * and adds you to the group if you are not in it yet.
 */
object EventRepo {
    const val PAGE = 20
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val KEEP_MS = 3L * 60 * 60 * 1000

    class Page(val events: List<Event>, val cursor: DocumentSnapshot?, val end: Boolean)

    private fun ref(id: String) = Repo.db.collection("events").document(id)

    /** Newest created first (sortable ids). institutionId == null -> everywhere. */
    suspend fun fetch(institutionId: String?, after: DocumentSnapshot?, limit: Int = PAGE): Page {
        var q: Query = Repo.db.collection("events")
        if (institutionId != null) q = q.whereEqualTo("institutionId", institutionId)
        if (after != null) q = q.startAfter(after)
        val docs = q.limit(limit.toLong()).get().await().documents
        return Page(docs.map { it.toEvent() }, docs.lastOrNull(), docs.size < limit)
    }

    /** Upcoming (or just started) events, ranked by how many people are interested. */
    fun rank(events: List<Event>, now: Long): List<Event> =
        events.filter { it.startAtMs + KEEP_MS > now }
            .sortedWith(compareByDescending<Event> { it.interestedCount }.thenBy { it.startAtMs })

    /** One batch: the event (with the creator already counted as interested) + the creator's participant document. */
    suspend fun create(me: Profile, group: StudyGroup, title: String, description: String, location: String, startMs: Long): Event {
        val id = newSortableId()
        val now = FieldValue.serverTimestamp()
        val doc = mutableMapOf<String, Any>(
            "groupId" to group.id,
            "groupName" to group.name,
            "institutionId" to me.institutionId,
            "creatorId" to me.userId,
            "creatorName" to me.fullName,
            "creatorUsername" to me.username,
            "title" to title,
            "description" to description,
            "location" to location,
            "startAt" to Timestamp(Date(startMs)),
            "interestedCount" to 1L,
            "createdAt" to now,
            "updatedAt" to now,
            "deleteAt" to Timestamp(Date(startMs + 2 * DAY_MS))
        )
        me.photoUrl?.let { doc["creatorPhotoUrl"] = it }
        val batch = Repo.db.batch()
        batch.set(ref(id), doc)
        batch.set(ref(id).collection("participants").document(me.userId), participantDoc(me, id))
        batch.commit().await()
        return Event(id, group.id, group.name, me.institutionId, me.userId, me.fullName, me.username, me.photoUrl, title, description, location, startMs, 1L)
    }

    private fun participantDoc(me: Profile, eventId: String): Map<String, Any> {
        val doc = mutableMapOf<String, Any>(
            "eventId" to eventId,
            "userId" to me.userId,
            "username" to me.username,
            "fullName" to me.fullName,
            "joinedAt" to FieldValue.serverTimestamp()
        )
        me.photoUrl?.let { doc["photoUrl"] = it }
        return doc
    }

    /**
     * One transaction: add/remove me as a participant, move the counter by exactly 1, and (when becoming interested)
     * join the event's group if I am not a member yet.
     */
    suspend fun setInterested(me: Profile, ev: Event, interested: Boolean): InterestResult {
        val eRef = ref(ev.id)
        val pRef = eRef.collection("participants").document(me.userId)
        val gRef = Repo.db.collection("study_groups").document(ev.groupId)
        val mRef = gRef.collection("members").document(me.userId)
        val jRef = Repo.db.collection("users").document(me.userId).collection("joined_groups").document(ev.groupId)
        return Repo.db.runTransaction { tx ->
            val e = tx.get(eRef)
            val p = tx.get(pRef)
            val m = if (interested) tx.get(mRef) else null
            val g = if (interested) tx.get(gRef) else null
            var count = e.getLong("interestedCount") ?: 0L
            var joined = false
            val now = FieldValue.serverTimestamp()
            if (interested && !p.exists()) {
                tx.set(pRef, participantDoc(me, ev.id))
                count += 1
                tx.update(eRef, mapOf("interestedCount" to count, "updatedAt" to now))
            } else if (!interested && p.exists()) {
                tx.delete(pRef)
                count = (count - 1).coerceAtLeast(0)
                tx.update(eRef, mapOf("interestedCount" to count, "updatedAt" to now))
            }
            if (interested && m != null && g != null && !m.exists() && g.exists()) {
                tx.set(
                    mRef,
                    mapOf(
                        "groupId" to ev.groupId, "userId" to me.userId, "username" to me.username,
                        "fullName" to me.fullName, "institutionId" to me.institutionId, "joinedAt" to now
                    )
                )
                tx.set(jRef, mapOf("groupId" to ev.groupId, "userId" to me.userId, "joinedAt" to now))
                tx.update(gRef, mapOf("memberCount" to (g.getLong("memberCount") ?: 0L) + 1L, "updatedAt" to now))
                joined = true
            }
            InterestResult(count, joined)
        }.await()
    }

    suspend fun delete(id: String) {
        ref(id).delete().await()
    }
}

private fun DocumentSnapshot.toEvent() = Event(
    id = id,
    groupId = getString("groupId").orEmpty(),
    groupName = getString("groupName").orEmpty(),
    institutionId = getString("institutionId").orEmpty(),
    creatorId = getString("creatorId").orEmpty(),
    creatorName = getString("creatorName").orEmpty(),
    creatorUsername = getString("creatorUsername").orEmpty(),
    creatorPhotoUrl = getString("creatorPhotoUrl"),
    title = getString("title").orEmpty(),
    description = getString("description").orEmpty(),
    location = getString("location").orEmpty(),
    startAtMs = getTimestamp("startAt")?.toDate()?.time ?: 0L,
    interestedCount = getLong("interestedCount") ?: 0L
)
