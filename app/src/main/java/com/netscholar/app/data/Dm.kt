package com.netscholar.app.data

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.Date

/** One private chat between two people. The ids are sorted, so there is exactly one chat per pair. */
data class Dm(
    val id: String,
    val userA: String,
    val userB: String,
    val aName: String,
    val aUsername: String,
    val aPhoto: String?,
    val bName: String,
    val bUsername: String,
    val bPhoto: String?,
    val sessionId: String,
    val expiresAt: Timestamp,
    val extended: Boolean,
    val lastReadAMs: Long,
    val lastReadBMs: Long,
    val lastText: String,
    val lastAtMs: Long
) {
    fun otherId(me: String) = if (me == userA) userB else userA
    fun otherName(me: String) = if (me == userA) bName else aName
    fun otherUsername(me: String) = if (me == userA) bUsername else aUsername
    fun otherPhoto(me: String) = if (me == userA) bPhoto else aPhoto
    fun myLastReadMs(me: String) = if (me == userA) lastReadAMs else lastReadBMs
    fun otherLastReadMs(me: String) = if (me == userA) lastReadBMs else lastReadAMs
    val expiresAtMs: Long get() = expiresAt.toDate().time
}

data class DmMessage(
    val id: String,
    val senderId: String,
    val type: String, // text, image, file, voice
    val text: String,
    val imageUrl: String?,
    val fileUrl: String?,
    val fileName: String?,
    val audioUrl: String?,
    val audioDriveFileId: String?,
    val audioDurationSec: Int,
    val createdAtMs: Long? // null while the message is still being sent
)

/**
 * Direct messages. A chat lasts 24 hours and can be extended ONCE by 24 hours (48 hours total).
 * After that it is expired; opening the person again starts a fresh chat (new session).
 * Files and photos stay in the SENDER'S OWN Google Drive; only links are stored here.
 */
object DmRepo {
    const val DAY_MS = 24L * 60 * 60 * 1000
    const val MESSAGES = 50

    fun chatId(a: String, b: String) = listOf(a, b).sorted().joinToString("_")

    private fun ref(id: String) = Repo.db.collection("dms").document(id)

    /** My chats that have not expired, newest activity first. One query, max 30. */
    suspend fun myChats(uid: String): List<Dm> {
        val now = System.currentTimeMillis()
        return Repo.db.collection("dms").whereArrayContains("participants", uid).limit(30).get().await()
            .documents.map { it.toDm() }
            .filter { it.expiresAtMs > now }
            .sortedByDescending { it.lastAtMs }
    }

    /** Opens the chat with [other]: creates it, restarts it if it expired, or returns the live one. */
    suspend fun openWith(me: Profile, other: PublicProfile): Dm {
        require(other.userId != me.userId) { "You cannot message yourself." }
        val id = chatId(me.userId, other.userId)
        val snap = ref(id).get().await()
        if (snap.exists()) {
            val dm = snap.toDm()
            return if (dm.expiresAtMs <= System.currentTimeMillis()) restart(me, dm) else dm
        }

        val meIsA = me.userId < other.userId
        val aId = if (meIsA) me.userId else other.userId
        val bId = if (meIsA) other.userId else me.userId
        val aName = if (meIsA) me.fullName else other.fullName
        val aUser = if (meIsA) me.username else other.username
        val aPhoto = if (meIsA) me.photoUrl else other.photoUrl
        val bName = if (meIsA) other.fullName else me.fullName
        val bUser = if (meIsA) other.username else me.username
        val bPhoto = if (meIsA) other.photoUrl else me.photoUrl

        val now = System.currentTimeMillis()
        val doc = mutableMapOf<String, Any>(
            "participants" to listOf(aId, bId),
            "userA" to aId,
            "userB" to bId,
            "userAName" to aName,
            "userAUsername" to aUser,
            "userBName" to bName,
            "userBUsername" to bUser,
            "sessionId" to now.toString(),
            "startedAt" to FieldValue.serverTimestamp(),
            "expiresAt" to Timestamp(Date(now + DAY_MS)),
            "extended" to false,
            "lastReadA" to (if (meIsA) FieldValue.serverTimestamp() else Timestamp(0, 0)),
            "lastReadB" to (if (meIsA) Timestamp(0, 0) else FieldValue.serverTimestamp()),
            "lastText" to "",
            "lastAt" to FieldValue.serverTimestamp(),
            "deleteAt" to Timestamp(Date(now + 2 * DAY_MS))
        )
        aPhoto?.let { doc["userAPhotoUrl"] = it }
        bPhoto?.let { doc["userBPhotoUrl"] = it }
        ref(id).set(doc).await()
        return ref(id).get().await().toDm()
    }

    /** After expiry: a brand-new 24 hour session in the same chat. Old messages are no longer shown. */
    suspend fun restart(me: Profile, dm: Dm): Dm {
        val now = System.currentTimeMillis()
        val mineIsA = me.userId == dm.userA
        ref(dm.id).update(
            mapOf(
                "sessionId" to now.toString(),
                "startedAt" to FieldValue.serverTimestamp(),
                "expiresAt" to Timestamp(Date(now + DAY_MS)),
                "extended" to false,
                "lastReadA" to (if (mineIsA) FieldValue.serverTimestamp() else Timestamp(0, 0)),
                "lastReadB" to (if (mineIsA) Timestamp(0, 0) else FieldValue.serverTimestamp()),
                "lastText" to "",
                "lastAt" to FieldValue.serverTimestamp(),
                "deleteAt" to Timestamp(Date(now + 2 * DAY_MS))
            )
        ).await()
        return ref(dm.id).get().await().toDm()
    }

    /** One extension only: +24 hours, so a chat lives 48 hours at most. */
    suspend fun extend(dm: Dm) {
        val e = dm.expiresAt
        ref(dm.id).update(
            mapOf(
                "extended" to true,
                "expiresAt" to Timestamp(e.seconds + 86_400, e.nanoseconds),
                "deleteAt" to Timestamp(e.seconds + 2 * 86_400, e.nanoseconds)
            )
        ).await()
    }

    /** Read receipt: one small write when new messages from the other person are on screen. */
    suspend fun markRead(me: Profile, dm: Dm) {
        ref(dm.id).update(if (me.userId == dm.userA) "lastReadA" else "lastReadB", FieldValue.serverTimestamp()).await()
    }

    fun observeChat(id: String): Flow<Dm?> = callbackFlow {
        val reg = ref(id).addSnapshotListener { snap, err ->
            if (err != null) close(err)
            else if (snap != null) trySend(if (snap.exists()) snap.toDm() else null)
        }
        awaitClose { reg.remove() }
    }

    /** Only the current session, newest first (sortable ids), last 50. */
    fun observeMessages(chatId: String, sessionId: String): Flow<List<DmMessage>> = callbackFlow {
        val reg = ref(chatId).collection("dm_messages").whereEqualTo("sessionId", sessionId).limit(MESSAGES.toLong())
            .addSnapshotListener { snap, err ->
                if (err != null) close(err)
                else if (snap != null) trySend(snap.documents.map { it.toMessage() })
            }
        awaitClose { reg.remove() }
    }

    private suspend fun sendDoc(me: Profile, dm: Dm, type: String, text: String, preview: String, extra: Map<String, Any>) {
        val now = FieldValue.serverTimestamp()
        val doc = mutableMapOf<String, Any>(
            "senderId" to me.userId,
            "sessionId" to dm.sessionId,
            "type" to type,
            "text" to text,
            "createdAt" to now,
            "deleteAt" to Timestamp(Date(System.currentTimeMillis() + 50L * 60 * 60 * 1000))
        )
        doc.putAll(extra)
        val batch = Repo.db.batch()
        batch.set(ref(dm.id).collection("dm_messages").document(newSortableId()), doc)
        batch.update(ref(dm.id), mapOf("lastText" to preview.take(100), "lastAt" to now))
        batch.commit().await()
    }

    suspend fun sendText(me: Profile, dm: Dm, text: String) =
        sendDoc(me, dm, "text", text, text, emptyMap())

    suspend fun sendImage(me: Profile, dm: Dm, image: Drive.Uploaded) =
        sendDoc(
            me, dm, "image", "Photo", "Photo",
            mapOf("imageDriveFileId" to image.id, "imageUrl" to Drive.thumbnailUrl(image.id))
        )

    suspend fun sendFile(me: Profile, dm: Dm, file: Drive.Uploaded, name: String, mime: String) =
        sendDoc(
            me, dm, "file", "File", "File: $name",
            mapOf(
                "driveFileId" to file.id, "fileUrl" to file.webViewLink,
                "fileName" to name.take(200), "fileMimeType" to mime.take(100)
            )
        )

    suspend fun sendVoice(me: Profile, dm: Dm, audio: Drive.Uploaded, durationSec: Int) =
        sendDoc(
            me, dm, "voice", "Voice note", "Voice note",
            mapOf(
                "audioDriveFileId" to audio.id, "audioUrl" to Drive.audioUrl(audio.id),
                "audioMimeType" to audio.mimeType, "audioDurationSec" to durationSec.toLong()
            )
        )
}

private fun ms(s: DocumentSnapshot, field: String): Long =
    s.getTimestamp(field, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L

private fun DocumentSnapshot.toDm() = Dm(
    id = id,
    userA = getString("userA").orEmpty(),
    userB = getString("userB").orEmpty(),
    aName = getString("userAName").orEmpty(),
    aUsername = getString("userAUsername").orEmpty(),
    aPhoto = getString("userAPhotoUrl"),
    bName = getString("userBName").orEmpty(),
    bUsername = getString("userBUsername").orEmpty(),
    bPhoto = getString("userBPhotoUrl"),
    sessionId = getString("sessionId").orEmpty(),
    expiresAt = getTimestamp("expiresAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: Timestamp(0, 0),
    extended = getBoolean("extended") ?: false,
    lastReadAMs = ms(this, "lastReadA"),
    lastReadBMs = ms(this, "lastReadB"),
    lastText = getString("lastText").orEmpty(),
    lastAtMs = ms(this, "lastAt")
)

private fun DocumentSnapshot.toMessage() = DmMessage(
    id = id,
    senderId = getString("senderId").orEmpty(),
    type = getString("type") ?: "text",
    text = getString("text").orEmpty(),
    imageUrl = getString("imageUrl"),
    fileUrl = getString("fileUrl"),
    fileName = getString("fileName"),
    audioUrl = getString("audioUrl"),
    audioDriveFileId = getString("audioDriveFileId"),
    audioDurationSec = (getLong("audioDurationSec") ?: 0L).toInt(),
    createdAtMs = getTimestamp("createdAt")?.toDate()?.time
)
