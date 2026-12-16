package com.netscholar.app.data

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await

fun Profile.toPublic() = PublicProfile(
    userId, username, fullName, photoUrl, country, institutionName, institutionId, faculty, department,
    yearOfAdmission, level, studentVerified, contributorGranted, totalUploads, interests, followersCount, followingCount,
    ambassador, association, institutionType, courseRep, repDepartment, achievements
)

/** Follow graph, people search and interests. Every read is paginated or limited (quota-friendly). */
object People {
    const val PAGE = 20
    const val MAX_INTERESTS = 10

    class IdPage(val ids: List<String>, val cursor: DocumentSnapshot?, val end: Boolean)

    // The ids I follow are loaded once per session and kept in memory (no per-card reads).
    private var cacheUid: String? = null
    private var cache: MutableSet<String> = mutableSetOf()

    fun clearCache() { cacheUid = null; cache = mutableSetOf() }

    private val pub get() = Repo.db.collection("public_profiles")
    private fun userRef(uid: String) = Repo.db.collection("users").document(uid)

    suspend fun myFollowing(uid: String): Set<String> {
        if (cacheUid != uid) {
            cache = userRef(uid).collection("following").limit(500).get().await().documents.map { it.id }.toMutableSet()
            cacheUid = uid
        }
        return cache.toSet()
    }

    suspend fun profile(uid: String): PublicProfile? {
        val s = pub.document(uid).get().await()
        return if (s.exists()) s.toPublic() else null
    }

    /** Fetches profiles for a page of ids, 30 per query (Firestore "in" limit), keeping the original order. */
    suspend fun profiles(ids: List<String>): List<PublicProfile> {
        if (ids.isEmpty()) return emptyList()
        val found = ids.chunked(30).flatMap { chunk ->
            pub.whereIn(FieldPath.documentId(), chunk).get().await().documents.map { it.toPublic() }
        }
        val byId = found.associateBy { it.userId }
        return ids.mapNotNull { byId[it] }
    }

    /** Returns the NEW state (true = now following). One batch: 2 follow documents + 2 counters. */
    suspend fun toggleFollow(me: Profile, targetId: String, currentlyFollowing: Boolean): Boolean {
        require(targetId != me.userId) { "You cannot follow yourself." }
        val now = FieldValue.serverTimestamp()
        val myFollowingDoc = userRef(me.userId).collection("following").document(targetId)
        val theirFollowerDoc = userRef(targetId).collection("followers").document(me.userId)
        val batch = Repo.db.batch()
        if (!currentlyFollowing) {
            val link = mapOf("followerId" to me.userId, "targetId" to targetId, "createdAt" to now)
            batch.set(myFollowingDoc, link)
            batch.set(theirFollowerDoc, link)
            batch.update(pub.document(targetId), mapOf("followersCount" to FieldValue.increment(1), "updatedAt" to now))
            batch.update(pub.document(me.userId), mapOf("followingCount" to FieldValue.increment(1), "updatedAt" to now))
        } else {
            batch.delete(myFollowingDoc)
            batch.delete(theirFollowerDoc)
            batch.update(pub.document(targetId), mapOf("followersCount" to FieldValue.increment(-1), "updatedAt" to now))
            batch.update(pub.document(me.userId), mapOf("followingCount" to FieldValue.increment(-1), "updatedAt" to now))
        }
        batch.commit().await()
        if (cacheUid == me.userId) { if (currentlyFollowing) cache.remove(targetId) else cache.add(targetId) }
        return !currentlyFollowing
    }

    /** sub = "followers" or "following". */
    suspend fun idsOf(userId: String, sub: String, after: DocumentSnapshot?): IdPage {
        var q: Query = userRef(userId).collection(sub)
        if (after != null) q = q.startAfter(after)
        val docs = q.limit(PAGE.toLong()).get().await().documents
        return IdPage(docs.map { it.id }, docs.lastOrNull(), docs.size < PAGE)
    }

    // ---- search (single filter each, limit 20, triggered by a Search button) ----
    suspend fun searchInterest(tag: String): List<PublicProfile> =
        pub.whereArrayContains("interests", tag).limit(PAGE.toLong()).get().await().documents.map { it.toPublic() }

    suspend fun searchUsername(prefix: String): List<PublicProfile> =
        pub.orderBy("username").startAt(prefix).endAt(prefix + "\uf8ff").limit(PAGE.toLong()).get().await().documents.map { it.toPublic() }

    suspend fun byInstitution(institutionId: String): List<PublicProfile> =
        pub.whereEqualTo("institutionId", institutionId).limit(PAGE.toLong()).get().await().documents.map { it.toPublic() }

    suspend fun byCountry(country: String): List<PublicProfile> =
        pub.whereEqualTo("country", country).limit(PAGE.toLong()).get().await().documents.map { it.toPublic() }

    suspend fun saveInterests(uid: String, tags: List<String>) {
        require(tags.size <= MAX_INTERESTS) { "Choose at most $MAX_INTERESTS interests." }
        val upd = mapOf("interests" to tags, "updatedAt" to FieldValue.serverTimestamp())
        val batch = Repo.db.batch()
        batch.update(userRef(uid), upd)
        batch.update(pub.document(uid), upd)
        batch.commit().await()
    }
}

private fun DocumentSnapshot.toPublic() = PublicProfile(
    userId = getString("userId") ?: id,
    username = getString("username").orEmpty(),
    fullName = getString("fullName").orEmpty(),
    photoUrl = getString("photoUrl"),
    country = getString("country").orEmpty(),
    institutionName = getString("institutionName").orEmpty(),
    institutionId = getString("institutionId").orEmpty(),
    faculty = getString("faculty").orEmpty(),
    department = getString("department").orEmpty(),
    yearOfAdmission = getString("yearOfAdmission").orEmpty(),
    level = getString("level").orEmpty(),
    studentVerified = getBoolean("studentVerified") ?: false,
    contributorGranted = getBoolean("contributorGranted") ?: false,
    totalUploads = getLong("totalUploads") ?: 0L,
    interests = (get("interests") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
    followersCount = getLong("followersCount") ?: 0L,
    followingCount = getLong("followingCount") ?: 0L,
    ambassador = getBoolean("ambassador") ?: false,
    association = getString("association"),
    institutionType = getString("institutionType") ?: "University",
    courseRep = getString("courseRep"),
    repDepartment = getString("repDepartment"),
    achievements = (get("achievements") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
)
