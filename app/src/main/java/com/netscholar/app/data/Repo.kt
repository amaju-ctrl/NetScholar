package com.netscholar.app.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.netscholar.app.config.AuthorConfig
import kotlinx.coroutines.tasks.await

val LEVELS = listOf("100", "200", "300", "400", "500", "PG", "Alumni")
val FEEDBACK_CATEGORIES = listOf("Bug Report", "Feature Request", "Content Issue", "General")

data class Profile(
    val userId: String,
    val username: String,
    val fullName: String,
    val email: String,
    val country: String,
    val institutionName: String,
    val institutionId: String,
    val faculty: String,
    val department: String,
    val yearOfAdmission: String,
    val level: String,
    val studentVerified: Boolean,
    val contributorGranted: Boolean,
    val suspended: Boolean,
    val totalUploads: Long,
    val interests: List<String>,
    val followersCount: Long,
    val followingCount: Long,
    val photoUrl: String? = null,
    val institutionType: String = "University",
    val ambassador: Boolean = false,
    val association: String? = null,
    val courseRep: String? = null,
    val repDepartment: String? = null,
    val achievements: List<String> = emptyList()
)

data class Draft(
    val fullName: String,
    val username: String,
    val country: String,
    val institution: String,
    val faculty: String,
    val department: String,
    val level: String,
    val year: String,
    val institutionType: String = "University"
)

object Repo {
    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    fun isAdmin(): Boolean {
        val u = auth.currentUser ?: return false
        return u.email.equals(AuthorConfig.ADMIN_EMAIL, ignoreCase = true) && u.isEmailVerified
    }

    /** "Nigeria" + "Taraba State University" -> "nigeria-taraba-state-university" (matches the rules' slug pattern). */
    fun institutionId(country: String, institution: String): String {
        val raw = "$country $institution".lowercase()
        val slug = raw.map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }
            .joinToString("")
            .replace(Regex("-+"), "-")
            .trim('-')
        return slug.take(110).trim('-')
    }

    suspend fun usernameTaken(username: String): Boolean =
        db.collection("usernames").document(username).get().await().exists()

    suspend fun loadProfile(uid: String): Profile? {
        val snap = db.collection("users").document(uid).get().await()
        if (!snap.exists()) return null
        val pub = db.collection("public_profiles").document(uid).get().await()
        return snap.toProfile(pub.getLong("followersCount") ?: 0L, pub.getLong("followingCount") ?: 0L)
    }

    /** One batch: users + public_profiles + usernames. Keys must match firestore.rules exactly. */
    suspend fun createProfile(user: FirebaseUser, d: Draft): Profile {
        val uid = user.uid
        val inst = institutionId(d.country, d.institution)
        val now = FieldValue.serverTimestamp()
        val photo = user.photoUrl?.toString()?.take(500)
        val photoExtra: Map<String, Any> = if (photo != null) mapOf("photoUrl" to photo) else emptyMap()

        val userDoc = mapOf(
            "userId" to uid,
            "username" to d.username,
            "fullName" to d.fullName,
            "email" to (user.email ?: ""),
            "country" to d.country,
            "institutionName" to d.institution,
            "institutionId" to inst,
            "faculty" to d.faculty,
            "department" to d.department,
            "yearOfAdmission" to d.year,
            "level" to d.level,
            "institutionType" to d.institutionType,
            "studentVerified" to true,
            "contributorGranted" to false,
            "suspended" to false,
            "role" to "student",
            "adminAccount" to false,
            "acceptedTerms" to true,
            "totalUploads" to 0L,
            "interests" to emptyList<String>(),
            "createdAt" to now,
            "updatedAt" to now
        )
        val publicDoc = mapOf(
            "userId" to uid,
            "username" to d.username,
            "fullName" to d.fullName,
            "country" to d.country,
            "institutionName" to d.institution,
            "institutionId" to inst,
            "faculty" to d.faculty,
            "department" to d.department,
            "yearOfAdmission" to d.year,
            "level" to d.level,
            "institutionType" to d.institutionType,
            "studentVerified" to true,
            "contributorGranted" to false,
            "suspended" to false,
            "totalUploads" to 0L,
            "interests" to emptyList<String>(),
            "followersCount" to 0L,
            "followingCount" to 0L,
            "createdAt" to now,
            "updatedAt" to now
        )
        val nameDoc = mapOf(
            "userId" to uid,
            "username" to d.username,
            "institutionId" to inst,
            "createdAt" to now
        )

        val batch = db.batch()
        batch.set(db.collection("users").document(uid), userDoc + photoExtra)
        batch.set(db.collection("public_profiles").document(uid), publicDoc + photoExtra)
        batch.set(db.collection("usernames").document(d.username), nameDoc)
        batch.commit().await()

        return Profile(
            userId = uid, username = d.username, fullName = d.fullName, email = user.email ?: "",
            country = d.country, institutionName = d.institution, institutionId = inst,
            faculty = d.faculty, department = d.department, yearOfAdmission = d.year, level = d.level,
            studentVerified = true, contributorGranted = false, suspended = false, totalUploads = 0L,
            interests = emptyList(), followersCount = 0L, followingCount = 0L,
            photoUrl = photo, institutionType = d.institutionType
        )
    }

    /** Keeps the stored photo link in step with the user's Google account photo (1 small write, only when it changed). */
    suspend fun syncPhoto(p: Profile): Profile {
        val photo = auth.currentUser?.photoUrl?.toString()?.take(500) ?: return p
        if (photo == p.photoUrl) return p
        val upd = mapOf("photoUrl" to photo, "updatedAt" to FieldValue.serverTimestamp())
        val batch = db.batch()
        batch.update(db.collection("users").document(p.userId), upd)
        batch.update(db.collection("public_profiles").document(p.userId), upd)
        batch.commit().await()
        return p.copy(photoUrl = photo)
    }

    /** Level, faculty, department and so on can change over time. Written to both profile documents in one batch. */
    suspend fun updateProfile(
        p: Profile, fullName: String, faculty: String, department: String, level: String, year: String, institutionType: String
    ): Profile {
        val upd = mapOf(
            "fullName" to fullName, "faculty" to faculty, "department" to department, "level" to level,
            "yearOfAdmission" to year, "institutionType" to institutionType, "updatedAt" to FieldValue.serverTimestamp()
        )
        val batch = db.batch()
        batch.update(db.collection("users").document(p.userId), upd)
        batch.update(db.collection("public_profiles").document(p.userId), upd)
        batch.commit().await()
        return p.copy(fullName = fullName, faculty = faculty, department = department, level = level, yearOfAdmission = year, institutionType = institutionType)
    }

    suspend fun submitFeedback(p: Profile, category: String, subject: String, message: String) {
        val doc = mapOf(
            "userId" to p.userId,
            "institutionId" to p.institutionId,
            "category" to category,
            "subject" to subject,
            "message" to message,
            "createdAt" to FieldValue.serverTimestamp()
        )
        db.collection("feedback").add(doc).await()
    }

    fun friendly(e: Throwable): String {
        val m = e.message.orEmpty()
        return when {
            m.contains("FirebaseApp", true) || m.contains("not initialized", true) ->
                "Firebase is not configured in this build. Add app/google-services.json and rebuild."
            m.contains("PERMISSION_DENIED", true) ->
                "Permission denied by Firestore rules. Make sure firestore.rules is published, then try again."
            m.contains("UNAVAILABLE", true) || m.contains("network", true) || m.contains("offline", true) ->
                "No internet connection. Please check your network and try again."
            m.isBlank() -> "Something went wrong. Please try again."
            else -> m
        }
    }
}

private fun DocumentSnapshot.toProfile(followers: Long, following: Long) = Profile(
    userId = getString("userId") ?: id,
    username = getString("username").orEmpty(),
    fullName = getString("fullName").orEmpty(),
    email = getString("email").orEmpty(),
    country = getString("country").orEmpty(),
    institutionName = getString("institutionName").orEmpty(),
    institutionId = getString("institutionId").orEmpty(),
    faculty = getString("faculty").orEmpty(),
    department = getString("department").orEmpty(),
    yearOfAdmission = getString("yearOfAdmission").orEmpty(),
    level = getString("level").orEmpty(),
    studentVerified = getBoolean("studentVerified") ?: false,
    contributorGranted = getBoolean("contributorGranted") ?: false,
    suspended = getBoolean("suspended") ?: false,
    totalUploads = getLong("totalUploads") ?: 0L,
    interests = (get("interests") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
    followersCount = followers,
    followingCount = following,
    photoUrl = getString("photoUrl"),
    institutionType = getString("institutionType") ?: "University",
    ambassador = getBoolean("ambassador") ?: false,
    association = getString("association"),
    courseRep = getString("courseRep"),
    repDepartment = getString("repDepartment"),
    achievements = (get("achievements") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
)
