package com.netscholar.app.data

import android.content.Context
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class Venue(val id: String, val name: String)

class Lecture(
    val id: String, val institutionId: String, val venueId: String, val venueName: String,
    val department: String, val faculty: String, val level: String,
    val courseCode: String, val courseTitle: String, val kind: String,
    val dateKey: String, val startMin: Int, val startAtMs: Long, val status: String, val note: String,
    val bg: Int, val bannerUrl: String?, val bannerDriveFileId: String?,
    val creatorId: String, val creatorUsername: String, val interestedCount: Long,
    val slotId: String, val updatedAtMs: Long
)

class LectureInput(
    val courseCode: String, val courseTitle: String, val kind: String, val level: String,
    val venue: Venue, val startMin: Int, val note: String, val bg: Int
)

class ClashException(val clashes: List<String>) : Exception(
    "That venue and time is already taken: " + clashes.joinToString("; ") + ". Pick another time or venue."
)

/**
 * Lecture timetable. A "slot" document (venue + date + start time) can only be created once, so two departments can never
 * book the same venue at the same time: the second one is refused, and the app says who has it.
 */
object Timetable {
    private val KEY = SimpleDateFormat("yyyyMMdd", Locale.US)
    const val DAY_MS = 24L * 60 * 60 * 1000

    fun dateKey(ms: Long): String = synchronized(KEY) { KEY.format(Date(ms)) }

    fun startOfDay(ms: Long): Long {
        val c = Calendar.getInstance().apply { timeInMillis = ms; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        return c.timeInMillis
    }

    fun slotId(venueId: String, dateKey: String, startMin: Int): String =
        "${venueId}_${dateKey}_${"%02d%02d".format(startMin / 60, startMin % 60)}"

    fun timeText(startMin: Int): String {
        val h = startMin / 60; val m = startMin % 60
        return "%d:%02d %s".format(if (h % 12 == 0) 12 else h % 12, m, if (h < 12) "AM" else "PM")
    }

    /** Upcoming, Ongoing (from the start time until the rep ends it, or until 11:59pm), Ended, Cancelled or Adjourned. */
    fun statusLabel(l: Lecture, now: Long): String = when (l.status) {
        "cancelled" -> "Cancelled"
        "adjourned" -> "Adjourned"
        "ended" -> "Ended"
        else -> if (now >= l.startAtMs) "Ongoing" else "Upcoming"
    }

    private fun lectures() = Repo.db.collection("lectures")
    private fun slots() = Repo.db.collection("slots")

    // ------------------------------- venues -------------------------------
    suspend fun venues(institutionId: String): List<Venue> =
        Repo.db.collection("venues").whereEqualTo("institutionId", institutionId).limit(100).get().await()
            .documents.map { Venue(it.id, it.getString("name").orEmpty()) }.sortedBy { it.name.lowercase() }

    suspend fun addVenue(me: Profile, name: String): Venue {
        val clean = name.trim()
        require(clean.length in 2..60) { "Venue name must be 2-60 characters." }
        if (venues(me.institutionId).any { it.name.equals(clean, ignoreCase = true) }) error("That venue already exists.")
        val id = newSortableId()
        Repo.db.collection("venues").document(id).set(
            mapOf("institutionId" to me.institutionId, "name" to clean, "createdBy" to me.userId, "createdAt" to FieldValue.serverTimestamp())
        ).await()
        return Venue(id, clean)
    }

    // ------------------------------- lectures -------------------------------
    /** Everything in one institution on one day. Other filters are applied on the phone, so changing them costs no reads. */
    suspend fun day(institutionId: String, dateKey: String): List<Lecture> =
        lectures().whereEqualTo("institutionId", institutionId).whereEqualTo("dateKey", dateKey).limit(100).get().await()
            .documents.map { it.toLecture() }

    private suspend fun clashAt(slot: String): String? {
        val s = slots().document(slot).get().await()
        return if (s.exists()) "${s.getString("department") ?: "another department"} (${s.getString("courseCode") ?: "a class"})" else null
    }

    /** Creates the lecture on each date (weekly repeats). If ANY date clashes, nothing is created. */
    suspend fun create(me: Profile, input: LectureInput, dayStarts: List<Long>, banner: Drive.Uploaded?): Int {
        val dept = me.repDepartment ?: error("Only course reps can add lectures.")
        val plan = dayStarts.map { day -> Triple(day, dateKey(day), slotId(input.venue.id, dateKey(day), input.startMin)) }
        val clashes = mutableListOf<String>()
        for ((_, key, sid) in plan) clashAt(sid)?.let { clashes += "$key by $it" }
        if (clashes.isNotEmpty()) throw ClashException(clashes)

        val now = FieldValue.serverTimestamp()
        val batch = Repo.db.batch()
        plan.forEach { (day, key, sid) ->
            val id = newSortableId()
            val startMs = day + input.startMin * 60_000L
            val doc = mutableMapOf<String, Any>(
                "institutionId" to me.institutionId, "venueId" to input.venue.id, "venueName" to input.venue.name,
                "department" to dept, "faculty" to me.faculty, "level" to input.level,
                "courseCode" to input.courseCode, "courseTitle" to input.courseTitle, "kind" to input.kind,
                "dateKey" to key, "startMin" to input.startMin.toLong(), "startAt" to Timestamp(Date(startMs)),
                "status" to "scheduled", "note" to input.note,
                "createdBy" to me.userId, "creatorName" to me.fullName, "creatorUsername" to me.username,
                "interestedCount" to 0L, "slotId" to sid,
                "createdAt" to now, "updatedAt" to now, "deleteAt" to Timestamp(Date(startMs + 2 * DAY_MS))
            )
            if (input.bg in 1..10) doc["bg"] = input.bg.toLong()
            banner?.let { doc["bannerDriveFileId"] = it.id; doc["bannerUrl"] = Drive.thumbnailUrl(it.id) }
            batch.set(lectures().document(id), doc)
            batch.set(
                slots().document(sid),
                mapOf(
                    "lectureId" to id, "institutionId" to me.institutionId, "venueId" to input.venue.id, "dateKey" to key,
                    "startMin" to input.startMin.toLong(), "department" to dept, "courseCode" to input.courseCode,
                    "createdBy" to me.userId, "createdAt" to now
                )
            )
        }
        batch.commit().await()
        return plan.size
    }

    /** Cancel, adjourn, end or re-open. Interested people see the change in their bell. */
    suspend fun setStatus(l: Lecture, status: String, note: String) {
        lectures().document(l.id).update(mapOf("status" to status, "note" to note.take(200), "updatedAt" to FieldValue.serverTimestamp())).await()
    }

    suspend fun reschedule(l: Lecture, venue: Venue, dayStart: Long, startMin: Int, note: String) {
        val key = dateKey(dayStart)
        val newSlot = slotId(venue.id, key, startMin)
        if (newSlot != l.slotId) clashAt(newSlot)?.let { throw ClashException(listOf("$key by $it")) }
        val startMs = dayStart + startMin * 60_000L
        val now = FieldValue.serverTimestamp()
        val batch = Repo.db.batch()
        if (newSlot != l.slotId) {
            batch.delete(slots().document(l.slotId))
            batch.set(
                slots().document(newSlot),
                mapOf(
                    "lectureId" to l.id, "institutionId" to l.institutionId, "venueId" to venue.id, "dateKey" to key,
                    "startMin" to startMin.toLong(), "department" to l.department, "courseCode" to l.courseCode,
                    "createdBy" to l.creatorId, "createdAt" to now
                )
            )
        }
        batch.update(
            lectures().document(l.id),
            mapOf(
                "venueId" to venue.id, "venueName" to venue.name, "dateKey" to key, "startMin" to startMin.toLong(),
                "startAt" to Timestamp(Date(startMs)), "slotId" to newSlot, "status" to "scheduled", "note" to note.take(200),
                "deleteAt" to Timestamp(Date(startMs + 2 * DAY_MS)), "updatedAt" to now
            )
        )
        batch.commit().await()
    }

    suspend fun delete(l: Lecture) {
        val batch = Repo.db.batch()
        batch.delete(lectures().document(l.id))
        batch.delete(slots().document(l.slotId))
        batch.commit().await()
    }

    /** Same pattern as events: one participant document and a counter that moves by exactly 1. */
    suspend fun setInterested(me: Profile, l: Lecture, on: Boolean): Long {
        val lRef = lectures().document(l.id)
        val pRef = lRef.collection("participants").document(me.userId)
        return Repo.db.runTransaction { tx ->
            val d = tx.get(lRef)
            val p = tx.get(pRef)
            var c = d.getLong("interestedCount") ?: 0L
            val now = FieldValue.serverTimestamp()
            if (on && !p.exists()) {
                tx.set(pRef, mapOf("userId" to me.userId, "username" to me.username, "createdAt" to now))
                c += 1
                tx.update(lRef, mapOf("interestedCount" to c, "updatedAt" to now))
            } else if (!on && p.exists()) {
                tx.delete(pRef)
                c = (c - 1).coerceAtLeast(0)
                tx.update(lRef, mapOf("interestedCount" to c, "updatedAt" to now))
            }
            c
        }.await()
    }

    // ------------------------------- venue desk (reps' room, one per venue per day) -------------------------------
    class DeskMessage(val id: String, val senderId: String, val senderUsername: String, val text: String)

    private fun desk(vdId: String) = Repo.db.collection("venue_days").document(vdId)

    suspend fun joinDesk(me: Profile, venue: Venue, key: String, dayStart: Long) {
        val id = "${venue.id}_$key"
        val ref = desk(id)
        val now = FieldValue.serverTimestamp()
        if (!ref.get().await().exists()) {
            ref.set(
                mapOf(
                    "institutionId" to me.institutionId, "venueId" to venue.id, "venueName" to venue.name, "dateKey" to key,
                    "createdAt" to now, "deleteAt" to Timestamp(Date(dayStart + 2 * DAY_MS))
                )
            ).await()
        }
        val mRef = ref.collection("members").document(me.userId)
        if (!mRef.get().await().exists()) {
            mRef.set(mapOf("userId" to me.userId, "username" to me.username, "fullName" to me.fullName, "joinedAt" to now)).await()
        }
    }

    fun observeDesk(vdId: String): Flow<List<DeskMessage>> = callbackFlow {
        val reg = desk(vdId).collection("messages").limit(50).addSnapshotListener { snap, err ->
            if (err != null) close(err)
            else if (snap != null) trySend(snap.documents.map {
                DeskMessage(it.id, it.getString("senderId").orEmpty(), it.getString("senderUsername").orEmpty(), it.getString("text").orEmpty())
            })
        }
        awaitClose { reg.remove() }
    }

    suspend fun sendDesk(me: Profile, vdId: String, dayStart: Long, text: String) {
        desk(vdId).collection("messages").document(newSortableId()).set(
            mapOf(
                "senderId" to me.userId, "senderUsername" to me.username, "text" to text.take(500),
                "createdAt" to FieldValue.serverTimestamp(), "deleteAt" to Timestamp(Date(dayStart + 2 * DAY_MS))
            )
        ).await()
    }
}

private fun DocumentSnapshot.toLecture() = Lecture(
    id = id,
    institutionId = getString("institutionId").orEmpty(),
    venueId = getString("venueId").orEmpty(),
    venueName = getString("venueName").orEmpty(),
    department = getString("department").orEmpty(),
    faculty = getString("faculty").orEmpty(),
    level = getString("level").orEmpty(),
    courseCode = getString("courseCode").orEmpty(),
    courseTitle = getString("courseTitle").orEmpty(),
    kind = getString("kind") ?: "Lecture",
    dateKey = getString("dateKey").orEmpty(),
    startMin = (getLong("startMin") ?: 0L).toInt(),
    startAtMs = getTimestamp("startAt")?.toDate()?.time ?: 0L,
    status = getString("status") ?: "scheduled",
    note = getString("note").orEmpty(),
    bg = (getLong("bg") ?: 0L).toInt(),
    bannerUrl = getString("bannerUrl"),
    bannerDriveFileId = getString("bannerDriveFileId"),
    creatorId = getString("createdBy").orEmpty(),
    creatorUsername = getString("creatorUsername").orEmpty(),
    interestedCount = getLong("interestedCount") ?: 0L,
    slotId = getString("slotId").orEmpty(),
    updatedAtMs = getTimestamp("updatedAt")?.toDate()?.time ?: 0L
)

/**
 * The lectures this phone follows ("Interested"). Reminders ring even offline. When the app opens it checks those
 * lectures; if one was cancelled, adjourned, moved or deleted it creates a notification (kept 24 hours) and fixes the alarms.
 */
object LectureFollow {
    private const val PREFS = "lecture_follow"
    class Followed(val id: String, val title: String, val venue: String, val startMs: Long, val status: String)
    class Change(val id: String, val text: String, val atMs: Long)

    private fun p(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun followed(ctx: Context): Map<String, Followed> {
        val j = runCatching { JSONObject(p(ctx).getString("f", "{}") ?: "{}") }.getOrNull() ?: return emptyMap()
        val out = mutableMapOf<String, Followed>()
        j.keys().forEach { id -> j.optJSONObject(id)?.let { o -> out[id] = Followed(id, o.optString("t"), o.optString("v"), o.optLong("s"), o.optString("st")) } }
        return out
    }

    private fun save(ctx: Context, m: Map<String, Followed>) {
        val j = JSONObject()
        m.forEach { (id, f) -> j.put(id, JSONObject().put("t", f.title).put("v", f.venue).put("s", f.startMs).put("st", f.status)) }
        p(ctx).edit().putString("f", j.toString()).apply()
    }

    private fun alarmId(id: String) = "lec_$id"

    private fun arm(ctx: Context, id: String, title: String, venue: String, startMs: Long) {
        com.netscholar.app.alarm.EventAlarms.schedule(ctx, com.netscholar.app.alarm.EventAlarms.Entry(alarmId(id), title, venue, startMs))
    }

    fun add(ctx: Context, l: Lecture) {
        val title = "${l.courseCode} ${l.kind}"
        save(ctx, followed(ctx) + (l.id to Followed(l.id, title, l.venueName, l.startAtMs, l.status)))
        arm(ctx, l.id, title, l.venueName, l.startAtMs)
    }

    fun remove(ctx: Context, id: String) {
        com.netscholar.app.alarm.EventAlarms.cancel(ctx, alarmId(id))
        save(ctx, followed(ctx) - id)
    }

    fun recent(ctx: Context): List<Change> {
        val arr = runCatching { JSONArray(p(ctx).getString("c", "[]") ?: "[]") }.getOrNull() ?: return emptyList()
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .map { Change(it.optString("id"), it.optString("x"), it.optLong("a")) }.filter { it.atMs >= cutoff }
    }

    private fun addChange(ctx: Context, c: Change) {
        val list = recent(ctx) + c
        val arr = JSONArray()
        list.takeLast(30).forEach { arr.put(JSONObject().put("id", it.id).put("x", it.text).put("a", it.atMs)) }
        p(ctx).edit().putString("c", arr.toString()).apply()
    }

    suspend fun detect(ctx: Context) {
        val map = followed(ctx)
        if (map.isEmpty()) return
        val docs = map.keys.toList().chunked(30).flatMap { chunk ->
            Repo.db.collection("lectures").whereIn(FieldPath.documentId(), chunk).get().await().documents
        }.associateBy { it.id }
        val now = System.currentTimeMillis()
        var current = map
        val fmt = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
        for ((id, f) in map) {
            val d = docs[id]
            if (d == null) {
                addChange(ctx, Change("lec-$id-gone", "${f.title} was removed from the timetable.", now))
                com.netscholar.app.alarm.EventAlarms.cancel(ctx, alarmId(id))
                current = current - id
                continue
            }
            val l = d.toLecture()
            val texts = mutableListOf<String>()
            if (l.status != f.status && l.status in listOf("cancelled", "adjourned", "ended")) texts += "${f.title} was ${l.status}."
            if (l.startAtMs != f.startMs) texts += "${f.title} moved to ${fmt.format(Date(l.startAtMs))} at ${l.venueName}."
            else if (l.venueName != f.venue) texts += "${f.title} moved to ${l.venueName}."
            if (l.status == "scheduled" && f.status != "scheduled" && texts.isEmpty()) texts += "${f.title} is back on."
            if (texts.isNotEmpty()) {
                texts.forEach { addChange(ctx, Change("lec-$id-${l.updatedAtMs}-${texts.indexOf(it)}", it, now)) }
                com.netscholar.app.alarm.EventAlarms.cancel(ctx, alarmId(id))
                if (l.status == "scheduled" && l.startAtMs > now) arm(ctx, id, f.title, l.venueName, l.startAtMs)
                current = current + (id to Followed(id, f.title, l.venueName, l.startAtMs, l.status))
            }
        }
        save(ctx, current)
    }
}

/** Course reps: one head and one assistant per department, appointed ONLY by the admin. */
object RepRepo {
    fun deptSlug(d: String) = d.lowercase().filter { it.isLetterOrDigit() }.take(60)
    private fun slotKey(inst: String, dept: String, role: String) = "${inst}__${deptSlug(dept)}__$role"
    fun label(role: String?) = when (role) { "head" -> "Course Rep"; "assistant" -> "Assistant Course Rep"; else -> "" }

    suspend fun holder(inst: String, dept: String, role: String): String? {
        val s = Repo.db.collection("rep_slots").document(slotKey(inst, dept, role)).get().await()
        return if (s.exists()) (s.getString("username") ?: "someone") else null
    }

    suspend fun appoint(p: PublicProfile, role: String) {
        require(role == "head" || role == "assistant") { "Choose head or assistant." }
        require(p.department.isNotBlank()) { "This person has no department on their profile." }
        if (p.courseRep != null) error("@${p.username} is already a ${label(p.courseRep)}. Remove that first.")
        holder(p.institutionId, p.department, role)?.let { error("${p.department} already has a ${label(role)}: @$it. Remove them first.") }
        val now = FieldValue.serverTimestamp()
        val batch = Repo.db.batch()
        batch.set(
            Repo.db.collection("rep_slots").document(slotKey(p.institutionId, p.department, role)),
            mapOf("institutionId" to p.institutionId, "department" to p.department, "role" to role, "userId" to p.userId, "username" to p.username, "createdAt" to now)
        )
        val upd = mapOf("courseRep" to role, "repDepartment" to p.department, "updatedAt" to now)
        batch.update(Repo.db.collection("users").document(p.userId), upd)
        batch.update(Repo.db.collection("public_profiles").document(p.userId), upd)
        batch.commit().await()
    }

    suspend fun remove(p: PublicProfile) {
        val role = p.courseRep ?: return
        val dept = p.repDepartment ?: return
        val now = FieldValue.serverTimestamp()
        val batch = Repo.db.batch()
        batch.delete(Repo.db.collection("rep_slots").document(slotKey(p.institutionId, dept, role)))
        val upd = mapOf("courseRep" to FieldValue.delete(), "repDepartment" to FieldValue.delete(), "updatedAt" to now)
        batch.update(Repo.db.collection("users").document(p.userId), upd)
        batch.update(Repo.db.collection("public_profiles").document(p.userId), upd)
        batch.commit().await()
    }

    suspend fun reps(): List<PublicProfile> =
        Repo.db.collection("public_profiles").whereIn("courseRep", listOf("head", "assistant")).limit(50).get().await()
            .documents.mapNotNull { People.profile(it.id) }
}
