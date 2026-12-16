package com.netscholar.app.data

import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await
import java.util.Calendar

data class AlumniRequest(
    val userId: String,
    val username: String,
    val fullName: String,
    val photoUrl: String?,
    val institutionId: String,
    val institutionName: String,
    val category: String, // alumni, lecturer, professor
    val level: String,
    val yearOfAdmission: String,
    val institutionType: String,
    val note: String,
    val status: String
)

/** Alumni association requests, ambassadors and the powers that come with them. */
object RolesRepo {
    val INSTITUTION_TYPES = listOf("University", "Polytechnic", "College", "Other")
    val CATEGORIES = listOf("alumni" to "Alumni", "lecturer" to "Lecturer", "professor" to "Professor")

    fun label(category: String?): String = CATEGORIES.firstOrNull { it.first == category }?.second ?: ""

    /**
     * Students can ask to join the alumni association in their final stage:
     * university 400 level or higher (or PG), polytechnic after 2 years, college after 3 years.
     */
    fun eligibility(p: Profile): Pair<Boolean, String> {
        val need = when (p.institutionType) { "Polytechnic" -> 2; "College" -> 3; else -> 4 }
        val years = p.yearOfAdmission.toIntOrNull()?.let { Calendar.getInstance().get(Calendar.YEAR) - it }
        val finalLevel = p.level in setOf("400", "500", "PG", "Alumni")
        val ok = finalLevel || (years != null && years >= need)
        val rule = when (p.institutionType) {
            "Polytechnic" -> "Polytechnic: after 2 years of study."
            "College" -> "College: after 3 years of study."
            else -> "University: 400 level, 500 level or PG."
        }
        return ok to rule
    }

    private fun reqRef(uid: String) = Repo.db.collection("alumni_requests").document(uid)

    suspend fun myRequest(uid: String): AlumniRequest? {
        val s = reqRef(uid).get().await()
        return if (s.exists()) s.toRequest() else null
    }

    suspend fun request(p: Profile, category: String, note: String) {
        val doc = mutableMapOf<String, Any>(
            "userId" to p.userId,
            "username" to p.username,
            "fullName" to p.fullName,
            "institutionId" to p.institutionId,
            "institutionName" to p.institutionName,
            "category" to category,
            "level" to p.level,
            "yearOfAdmission" to p.yearOfAdmission,
            "institutionType" to p.institutionType,
            "note" to note.take(200),
            "status" to "pending",
            "createdAt" to FieldValue.serverTimestamp()
        )
        p.photoUrl?.let { doc["photoUrl"] = it }
        reqRef(p.userId).set(doc).await()
    }

    suspend fun cancel(uid: String) { reqRef(uid).delete().await() }

    /** Pending requests, max 20. institutionId == null means every institution (super admin only). */
    suspend fun pending(institutionId: String?): List<AlumniRequest> {
        var q = Repo.db.collection("alumni_requests").whereEqualTo("status", "pending")
        if (institutionId != null) q = q.whereEqualTo("institutionId", institutionId)
        return q.limit(20).get().await().documents.map { it.toRequest() }
    }

    /** Approving also gives the person their association badge, in the same batch. */
    suspend fun decide(r: AlumniRequest, approve: Boolean, deciderId: String) {
        val now = FieldValue.serverTimestamp()
        val batch = Repo.db.batch()
        batch.update(
            reqRef(r.userId),
            mapOf("status" to (if (approve) "approved" else "rejected"), "decidedAt" to now, "decidedBy" to deciderId)
        )
        if (approve) {
            val upd = mapOf("association" to r.category, "updatedAt" to now)
            batch.update(Repo.db.collection("users").document(r.userId), upd)
            batch.update(Repo.db.collection("public_profiles").document(r.userId), upd)
        }
        batch.commit().await()
    }

    // ---------------- ambassadors (super admin only) ----------------

    suspend fun setAmbassador(userId: String, value: Boolean) {
        val upd = mapOf("ambassador" to value, "updatedAt" to FieldValue.serverTimestamp())
        val batch = Repo.db.batch()
        batch.update(Repo.db.collection("users").document(userId), upd)
        batch.update(Repo.db.collection("public_profiles").document(userId), upd)
        batch.commit().await()
    }

    suspend fun ambassadors(): List<PublicProfile> =
        Repo.db.collection("public_profiles").whereEqualTo("ambassador", true).limit(50).get().await().documents.mapNotNull {
            People.profile(it.id)
        }
}

private fun com.google.firebase.firestore.DocumentSnapshot.toRequest() = AlumniRequest(
    userId = getString("userId") ?: id,
    username = getString("username").orEmpty(),
    fullName = getString("fullName").orEmpty(),
    photoUrl = getString("photoUrl"),
    institutionId = getString("institutionId").orEmpty(),
    institutionName = getString("institutionName").orEmpty(),
    category = getString("category").orEmpty(),
    level = getString("level").orEmpty(),
    yearOfAdmission = getString("yearOfAdmission").orEmpty(),
    institutionType = getString("institutionType") ?: "University",
    note = getString("note").orEmpty(),
    status = getString("status").orEmpty()
)
