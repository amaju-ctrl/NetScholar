package com.netscholar.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

object GroupRepo {
    const val PAGE = 20
    const val MESSAGES = 50

    class Page(val groups: List<StudyGroup>, val cursor: DocumentSnapshot?, val end: Boolean)

    private fun groupRef(id: String) = Repo.db.collection("study_groups").document(id)

    suspend fun fetch(institutionId: String, after: DocumentSnapshot?): Page {
        var q: Query = Repo.db.collection("study_groups").whereEqualTo("institutionId", institutionId)
        if (after != null) q = q.startAfter(after)
        val docs = q.limit(PAGE.toLong()).get().await().documents
        return Page(docs.map { it.toGroup() }, docs.lastOrNull(), docs.size < PAGE)
    }

    suspend fun joinedIds(uid: String): Set<String> =
        Repo.db.collection("users").document(uid).collection("joined_groups").limit(200).get().await()
            .documents.map { it.id }.toSet()

    suspend fun isMember(uid: String, groupId: String): Boolean =
        groupRef(groupId).collection("members").document(uid).get().await().exists()

    /** One batch: group + creator as first member + joined index. Rules use existsAfter() for this. */
    suspend fun create(p: Profile, name: String, description: String, faculty: String, department: String, level: String): String {
        val id = newSortableId()
        val now = FieldValue.serverTimestamp()
        val gRef = groupRef(id)
        val batch = Repo.db.batch()
        batch.set(
            gRef,
            mapOf(
                "name" to name,
                "description" to description,
                "faculty" to faculty,
                "department" to department,
                "level" to level,
                "creatorId" to p.userId,
                "creatorName" to p.fullName,
                "creatorUsername" to p.username,
                "memberCount" to 1L,
                "institutionId" to p.institutionId,
                "createdAt" to now,
                "updatedAt" to now
            )
        )
        batch.set(
            gRef.collection("members").document(p.userId),
            mapOf(
                "groupId" to id,
                "userId" to p.userId,
                "username" to p.username,
                "fullName" to p.fullName,
                "institutionId" to p.institutionId,
                "joinedAt" to now
            )
        )
        batch.set(
            Repo.db.collection("users").document(p.userId).collection("joined_groups").document(id),
            mapOf("groupId" to id, "userId" to p.userId, "joinedAt" to now)
        )
        batch.commit().await()
        return id
    }

    suspend fun join(p: Profile, groupId: String) {
        val gRef = groupRef(groupId)
        val mRef = gRef.collection("members").document(p.userId)
        val jRef = Repo.db.collection("users").document(p.userId).collection("joined_groups").document(groupId)
        Repo.db.runTransaction { tx ->
            val g = tx.get(gRef)
            val m = tx.get(mRef)
            if (!m.exists()) {
                val count = g.getLong("memberCount") ?: 0L
                val now = FieldValue.serverTimestamp()
                tx.set(
                    mRef,
                    mapOf(
                        "groupId" to groupId,
                        "userId" to p.userId,
                        "username" to p.username,
                        "fullName" to p.fullName,
                        "institutionId" to p.institutionId,
                        "joinedAt" to now
                    )
                )
                tx.set(jRef, mapOf("groupId" to groupId, "userId" to p.userId, "joinedAt" to now))
                tx.update(gRef, mapOf("memberCount" to count + 1L, "updatedAt" to now))
            }
        }.await()
    }

    suspend fun leave(uid: String, groupId: String) {
        val gRef = groupRef(groupId)
        val mRef = gRef.collection("members").document(uid)
        val jRef = Repo.db.collection("users").document(uid).collection("joined_groups").document(groupId)
        Repo.db.runTransaction { tx ->
            val g = tx.get(gRef)
            val m = tx.get(mRef)
            if (m.exists()) {
                val count = (g.getLong("memberCount") ?: 1L).coerceAtLeast(1L)
                tx.delete(mRef)
                tx.delete(jRef)
                tx.update(gRef, mapOf("memberCount" to count - 1L, "updatedAt" to FieldValue.serverTimestamp()))
            }
        }.await()
    }

    /** The only realtime listener in the app: the open chat, last 50 messages. Newest first (sortable ids). */
    fun observeMessages(groupId: String): Flow<List<GroupMessage>> = callbackFlow {
        val reg = groupRef(groupId).collection("messages").limit(MESSAGES.toLong())
            .addSnapshotListener { snap, err ->
                if (err != null) close(err)
                else if (snap != null) trySend(snap.documents.map { it.toMessage() })
            }
        awaitClose { reg.remove() }
    }

    suspend fun send(p: Profile, groupId: String, text: String) {
        val doc = mutableMapOf<String, Any>(
            "groupId" to groupId,
            "senderId" to p.userId,
            "senderName" to p.fullName,
            "senderUsername" to p.username,
            "senderVerified" to p.studentVerified,
            "senderContributor" to (p.contributorGranted || p.totalUploads >= 5),
            "institutionId" to p.institutionId,
            "text" to text,
            "createdAt" to FieldValue.serverTimestamp()
        )
        p.photoUrl?.let { doc["senderPhotoUrl"] = it }
        groupRef(groupId).collection("messages").document(newSortableId()).set(doc).await()
    }
}

private fun DocumentSnapshot.toGroup() = StudyGroup(
    id = id,
    name = getString("name").orEmpty(),
    description = getString("description").orEmpty(),
    faculty = getString("faculty").orEmpty(),
    department = getString("department").orEmpty(),
    level = getString("level").orEmpty(),
    creatorId = getString("creatorId").orEmpty(),
    creatorUsername = getString("creatorUsername").orEmpty(),
    memberCount = getLong("memberCount") ?: 0L,
    institutionId = getString("institutionId").orEmpty()
)

private fun DocumentSnapshot.toMessage() = GroupMessage(
    id = id,
    senderId = getString("senderId").orEmpty(),
    senderName = getString("senderName").orEmpty(),
    senderUsername = getString("senderUsername").orEmpty(),
    senderPhotoUrl = getString("senderPhotoUrl"),
    text = getString("text").orEmpty()
)
