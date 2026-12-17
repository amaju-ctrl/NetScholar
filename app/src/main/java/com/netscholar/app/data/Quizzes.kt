package com.netscholar.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

data class QuizQuestion(val text: String, val options: List<String>)

data class Quiz(
    val id: String,
    val title: String,
    val course: String,
    val scope: String, // institution or global
    val institutionId: String,
    val creatorId: String,
    val creatorName: String,
    val creatorUsername: String,
    val creatorPhotoUrl: String?,
    val questions: List<QuizQuestion>,
    val timeLimitSec: Int,
    val bannerUrl: String? = null,
    val bannerDriveFileId: String? = null
)

class QuizDraftData(val text: String, val options: List<String>, val correct: Int, val explanation: String)
class QuizKey(val answers: List<Int>, val explanations: List<String>)
class QuizAttempt(
    val userId: String, val username: String, val fullName: String, val photoUrl: String?,
    val answers: List<Int>, val durationSec: Int, val createdAtMs: Long
)

/**
 * Peer quizzes. Questions are public, but the ANSWERS sit in a separate key document that only the creator
 * (and people who have already taken the quiz) can read. Scores are computed on the phone from the stored answers,
 * so nobody can post a fake score.
 */
object QuizRepo {
    const val PAGE = 20
    const val MAX_QUESTIONS = 20

    class Page(val quizzes: List<Quiz>, val cursor: DocumentSnapshot?, val end: Boolean)

    private fun ref(id: String) = Repo.db.collection("quizzes").document(id)

    /** globalOnly -> every global quiz; otherwise quizzes made at my institution. Newest first (sortable ids). */
    suspend fun fetch(institutionId: String, globalOnly: Boolean, after: DocumentSnapshot?): Page {
        var q: Query = Repo.db.collection("quizzes")
        q = if (globalOnly) q.whereEqualTo("scope", "global") else q.whereEqualTo("institutionId", institutionId)
        if (after != null) q = q.startAfter(after)
        val docs = q.limit(PAGE.toLong()).get().await().documents
        return Page(docs.map { it.toQuiz() }, docs.lastOrNull(), docs.size < PAGE)
    }

    suspend fun create(
        me: Profile, title: String, course: String, scope: String, timeLimitSec: Int,
        drafts: List<QuizDraftData>, banner: Drive.Uploaded? = null
    ): String {
        val id = newSortableId()
        val now = FieldValue.serverTimestamp()
        val doc = mutableMapOf<String, Any>(
            "title" to title,
            "course" to course,
            "scope" to scope,
            "institutionId" to me.institutionId,
            "creatorId" to me.userId,
            "creatorName" to me.fullName,
            "creatorUsername" to me.username,
            "questionCount" to drafts.size.toLong(),
            "questions" to drafts.map { mapOf("text" to it.text, "options" to it.options) },
            "timeLimitSec" to timeLimitSec.toLong(),
            "createdAt" to now,
            "updatedAt" to now
        )
        me.photoUrl?.let { doc["creatorPhotoUrl"] = it }
        banner?.let {
            doc["bannerDriveFileId"] = it.id
            doc["bannerUrl"] = Drive.thumbnailUrl(it.id)
            doc["bannerMimeType"] = "image/jpeg"
        }
        val key = mutableMapOf<String, Any>("answers" to drafts.map { it.correct.toLong() })
        if (drafts.any { it.explanation.isNotBlank() }) key["explanations"] = drafts.map { it.explanation.take(300) }
        val batch = Repo.db.batch()
        batch.set(ref(id), doc)
        batch.set(ref(id).collection("keys").document("main"), key)
        batch.commit().await()
        return id
    }

    suspend fun delete(quiz: Quiz, driveToken: String?) {
        ref(quiz.id).delete().await()
        if (driveToken != null && quiz.bannerDriveFileId != null) runCatching { Drive.delete(driveToken, quiz.bannerDriveFileId) }
    }

    suspend fun myAttempt(uid: String, quizId: String): QuizAttempt? {
        val s = ref(quizId).collection("attempts").document(uid).get().await()
        return if (s.exists()) s.toAttempt() else null
    }

    suspend fun submit(me: Profile, quiz: Quiz, answers: List<Int>, durationSec: Int) {
        val doc = mutableMapOf<String, Any>(
            "quizId" to quiz.id,
            "userId" to me.userId,
            "username" to me.username,
            "fullName" to me.fullName,
            "answers" to answers.map { it.toLong() },
            "durationSec" to durationSec.toLong(),
            "createdAt" to FieldValue.serverTimestamp()
        )
        me.photoUrl?.let { doc["photoUrl"] = it }
        ref(quiz.id).collection("attempts").document(me.userId).set(doc).await()
        Stats.bump(me.userId, "quizzes")
    }

    suspend fun key(quizId: String): QuizKey? {
        val s = ref(quizId).collection("keys").document("main").get().await()
        if (!s.exists()) return null
        val answers = (s.get("answers") as? List<*>)?.mapNotNull { (it as? Long)?.toInt() } ?: emptyList()
        val expl = (s.get("explanations") as? List<*>)?.map { it as? String ?: "" } ?: emptyList()
        return QuizKey(answers, expl)
    }

    /** First 50 attempts, on demand. Ranked on the phone: score, then time taken, then who finished first. */
    suspend fun attempts(quizId: String): List<QuizAttempt> =
        ref(quizId).collection("attempts").limit(50).get().await().documents.map { it.toAttempt() }

    fun score(answers: List<Int>, key: QuizKey): Int =
        answers.indices.count { it < key.answers.size && answers[it] == key.answers[it] }
}

private fun DocumentSnapshot.toAttempt() = QuizAttempt(
    userId = getString("userId") ?: id,
    username = getString("username").orEmpty(),
    fullName = getString("fullName").orEmpty(),
    photoUrl = getString("photoUrl"),
    answers = (get("answers") as? List<*>)?.mapNotNull { (it as? Long)?.toInt() } ?: emptyList(),
    durationSec = (getLong("durationSec") ?: 0L).toInt(),
    createdAtMs = getTimestamp("createdAt")?.toDate()?.time ?: 0L
)

private fun DocumentSnapshot.toQuiz() = Quiz(
    id = id,
    title = getString("title").orEmpty(),
    course = getString("course").orEmpty(),
    scope = getString("scope") ?: "institution",
    institutionId = getString("institutionId").orEmpty(),
    creatorId = getString("creatorId").orEmpty(),
    creatorName = getString("creatorName").orEmpty(),
    creatorUsername = getString("creatorUsername").orEmpty(),
    creatorPhotoUrl = getString("creatorPhotoUrl"),
    questions = ((get("questions") as? List<*>) ?: emptyList<Any>()).mapNotNull { q ->
        val m = q as? Map<*, *> ?: return@mapNotNull null
        QuizQuestion(m["text"] as? String ?: "", (m["options"] as? List<*>)?.filterIsInstance<String>() ?: emptyList())
    },
    timeLimitSec = (getLong("timeLimitSec") ?: 0L).toInt(),
    bannerUrl = getString("bannerUrl"),
    bannerDriveFileId = getString("bannerDriveFileId")
)
