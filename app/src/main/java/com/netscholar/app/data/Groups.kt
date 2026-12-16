package com.netscholar.app.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

object GroupRepo {
    const val PAGE = 20
    const val MESSAGES = 50

    class Page(val groups: List<StudyGroup>, val cursor: DocumentSnapshot?, val end: Boolean)

    private fun groupRef(id: String) = Repo.db.collection("study_groups").document(id)

    /** institutionId == null -> every group everywhere. Newest first (sortable ids). */
    suspend fun fetch(institutionId: String?, after: DocumentSnapshot?): Page {
        var q: Query = Repo.db.collection("study_groups")
        if (institutionId != null) q = q.whereEqualTo("institutionId", institutionId)
        if (after != null) q = q.startAfter(after)
        val docs = q.limit(PAGE.toLong()).get().await().documents
        return Page(docs.map { it.toGroup() }, docs.lastOrNull(), docs.size < PAGE)
    }

    suspend fun search(word: String, institutionId: String?): List<StudyGroup> {
        val token = if (institutionId != null) "$institutionId|$word" else word
        return Repo.db.collection("study_groups").whereArrayContains("searchTokens", token).limit(50).get().await().documents.map { it.toGroup() }
    }

    /** Only the creator may change the group photo (the rules enforce it). */
    suspend fun setPhoto(groupId: String, photo: Drive.Uploaded) {
        groupRef(groupId).update(
            mapOf("photoDriveFileId" to photo.id, "photoUrl" to Drive.thumbnailUrl(photo.id), "updatedAt" to FieldValue.serverTimestamp())
        ).await()
    }

    suspend fun joinedIds(uid: String): Set<String> =
        Repo.db.collection("users").document(uid).collection("joined_groups").limit(200).get().await()
            .documents.map { it.id }.toSet()

    /** Public groups I belong to (max 200 joined ids, fetched 30 per query). Events can only be made in these. */
    suspend fun myPublicGroups(uid: String): List<StudyGroup> {
        val ids = joinedIds(uid).toList()
        if (ids.isEmpty()) return emptyList()
        return ids.chunked(30).flatMap { chunk ->
            Repo.db.collection("study_groups").whereIn(FieldPath.documentId(), chunk).get().await().documents.map { it.toGroup() }
        }.filter { it.visibility == "public" }
    }

    suspend fun isMember(uid: String, groupId: String): Boolean =
        groupRef(groupId).collection("members").document(uid).get().await().exists()

    /** One batch: group + creator as first member (and group admin) + joined index. */
    suspend fun create(
        p: Profile, name: String, description: String, faculty: String, department: String,
        level: String, visibility: String, photo: Drive.Uploaded? = null
    ): String {
        require(visibility == "public" || visibility == "private") { "Choose public or private." }
        val id = newSortableId()
        val now = FieldValue.serverTimestamp()
        val gRef = groupRef(id)
        val photoMap: Map<String, Any> =
            if (photo != null) mapOf("photoDriveFileId" to photo.id, "photoUrl" to Drive.thumbnailUrl(photo.id)) else emptyMap()
        val batch = Repo.db.batch()
        batch.set(
            gRef,
            mapOf(
                "name" to name,
                "description" to description,
                "faculty" to faculty,
                "department" to department,
                "level" to level,
                "visibility" to visibility,
                "searchTokens" to SearchTokens.forIndex(p.institutionId, name, description, department, faculty),
                "creatorId" to p.userId,
                "creatorName" to p.fullName,
                "creatorUsername" to p.username,
                "memberCount" to 1L,
                "institutionId" to p.institutionId,
                "createdAt" to now,
                "updatedAt" to now
            ) + photoMap
        )
        batch.set(
            gRef.collection("members").document(p.userId),
            mapOf(
                "groupId" to id, "userId" to p.userId, "username" to p.username,
                "fullName" to p.fullName, "institutionId" to p.institutionId, "joinedAt" to now
            )
        )
        batch.set(
            Repo.db.collection("users").document(p.userId).collection("joined_groups").document(id),
            mapOf("groupId" to id, "userId" to p.userId, "joinedAt" to now)
        )
        batch.commit().await()
        return id
    }

    /**
     * Joins a public group, or finishes joining a private group whose request was approved
     * (the approved request is removed in the same transaction).
     */
    suspend fun join(p: Profile, groupId: String) {
        val gRef = groupRef(groupId)
        val mRef = gRef.collection("members").document(p.userId)
        val rRef = gRef.collection("requests").document(p.userId)
        val jRef = Repo.db.collection("users").document(p.userId).collection("joined_groups").document(groupId)
        Repo.db.runTransaction { tx ->
            val g = tx.get(gRef)
            val m = tx.get(mRef)
            val r = tx.get(rRef)
            if (!m.exists()) {
                val count = g.getLong("memberCount") ?: 0L
                val now = FieldValue.serverTimestamp()
                tx.set(
                    mRef,
                    mapOf(
                        "groupId" to groupId, "userId" to p.userId, "username" to p.username,
                        "fullName" to p.fullName, "institutionId" to p.institutionId, "joinedAt" to now
                    )
                )
                tx.set(jRef, mapOf("groupId" to groupId, "userId" to p.userId, "joinedAt" to now))
                tx.update(gRef, mapOf("memberCount" to count + 1L, "updatedAt" to now))
                if (r.exists()) tx.delete(rRef)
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

    // ---------- private groups: join requests ----------

    /** "pending", "approved", "rejected" or null when no request exists. */
    suspend fun requestState(uid: String, groupId: String): String? {
        val s = groupRef(groupId).collection("requests").document(uid).get().await()
        return if (s.exists()) s.getString("status") else null
    }

    suspend fun requestToJoin(p: Profile, groupId: String) {
        val doc = mutableMapOf<String, Any>(
            "groupId" to groupId,
            "userId" to p.userId,
            "username" to p.username,
            "fullName" to p.fullName,
            "institutionId" to p.institutionId,
            "status" to "pending",
            "createdAt" to FieldValue.serverTimestamp()
        )
        p.photoUrl?.let { doc["photoUrl"] = it }
        groupRef(groupId).collection("requests").document(p.userId).set(doc).await()
    }

    suspend fun cancelRequest(uid: String, groupId: String) {
        groupRef(groupId).collection("requests").document(uid).delete().await()
    }

    /** Group admin only: pending requests, max 20 at a time. */
    suspend fun pendingRequests(groupId: String): List<JoinRequest> =
        groupRef(groupId).collection("requests").whereEqualTo("status", "pending").limit(PAGE.toLong())
            .get().await().documents.map {
                JoinRequest(
                    userId = it.getString("userId") ?: it.id,
                    username = it.getString("username").orEmpty(),
                    fullName = it.getString("fullName").orEmpty(),
                    photoUrl = it.getString("photoUrl"),
                    status = it.getString("status").orEmpty()
                )
            }

    /** Group admin approves or rejects. An approved person joins automatically the next time they open the group. */
    suspend fun decide(groupId: String, requesterId: String, approve: Boolean) {
        groupRef(groupId).collection("requests").document(requesterId).update(
            mapOf("status" to (if (approve) "approved" else "rejected"), "decidedAt" to FieldValue.serverTimestamp())
        ).await()
    }

    class Member(val userId: String, val username: String, val fullName: String)

    suspend fun members(groupId: String): List<Member> =
        groupRef(groupId).collection("members").limit(100).get().await().documents.map {
            Member(it.id, it.getString("username").orEmpty(), it.getString("fullName").orEmpty())
        }

    /** Group admin removes someone: member document, their joined index and the member count, in one transaction. */
    suspend fun removeMember(groupId: String, uid: String) {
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

    /** Gives the group to another member (they become the group admin). */
    suspend fun handOver(groupId: String, to: Member) {
        groupRef(groupId).update(
            mapOf("creatorId" to to.userId, "creatorName" to to.fullName, "creatorUsername" to to.username, "updatedAt" to FieldValue.serverTimestamp())
        ).await()
    }

    suspend fun deleteGroup(groupId: String) {
        groupRef(groupId).delete().await()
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

    /** Voice note: the audio file already sits in the sender's own Drive; only the link and length are stored. */
    suspend fun sendVoice(p: Profile, groupId: String, audio: Drive.Uploaded, durationSec: Int) {
        val doc = mutableMapOf<String, Any>(
            "groupId" to groupId,
            "senderId" to p.userId,
            "senderName" to p.fullName,
            "senderUsername" to p.username,
            "senderVerified" to p.studentVerified,
            "senderContributor" to (p.contributorGranted || p.totalUploads >= 5),
            "institutionId" to p.institutionId,
            "text" to "Voice note",
            "audioDriveFileId" to audio.id,
            "audioUrl" to Drive.audioUrl(audio.id),
            "audioMimeType" to audio.mimeType,
            "audioDurationSec" to durationSec.toLong(),
            "createdAt" to FieldValue.serverTimestamp(),
            "deleteAt" to Timestamp(Date(System.currentTimeMillis() + 25L * 60 * 60 * 1000))
        )
        p.photoUrl?.let { doc["senderPhotoUrl"] = it }
        groupRef(groupId).collection("messages").document(newSortableId()).set(doc).await()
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
            "createdAt" to FieldValue.serverTimestamp(),
            "deleteAt" to Timestamp(Date(System.currentTimeMillis() + 25L * 60 * 60 * 1000))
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
    institutionId = getString("institutionId").orEmpty(),
    visibility = getString("visibility") ?: "public",
    photoUrl = getString("photoUrl"),
    photoDriveFileId = getString("photoDriveFileId")
)

private fun DocumentSnapshot.toMessage() = GroupMessage(
    id = id,
    senderId = getString("senderId").orEmpty(),
    senderName = getString("senderName").orEmpty(),
    senderUsername = getString("senderUsername").orEmpty(),
    senderPhotoUrl = getString("senderPhotoUrl"),
    text = getString("text").orEmpty(),
    audioUrl = getString("audioUrl"),
    audioDriveFileId = getString("audioDriveFileId"),
    audioDurationSec = (getLong("audioDurationSec") ?: 0L).toInt(),
    createdAtMs = getTimestamp("createdAt")?.toDate()?.time
)
