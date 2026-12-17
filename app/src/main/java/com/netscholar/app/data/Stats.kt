package com.netscholar.app.data

import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small activity counters on the user's own account. They only unlock fun badges, so they are not used for anything serious. */
data class UserStats(
    val posts: Long = 0, val comments: Long = 0, val quizzes: Long = 0, val ratings: Long = 0, val polls: Long = 0,
    val streak: Long = 0, val bestStreak: Long = 0, val activeDays: Long = 0, val lastDay: String = ""
)

class Achievement(val id: String, val emoji: String, val title: String, val hint: String, val target: Long, val value: (UserStats) -> Long)

object Achievements {
    val ALL = listOf(
        Achievement("first_post", "🌱", "First Post", "Share your first material or question", 1) { it.posts },
        Achievement("contributor", "⭐", "Contributor", "Share 5 posts", 5) { it.posts },
        Achievement("top_contributor", "🏆", "Top Contributor", "Share 25 posts", 25) { it.posts },
        Achievement("helpful", "💬", "Helpful Voice", "Write 10 comments", 10) { it.comments },
        Achievement("quiz_taker", "🧠", "Quiz Taker", "Finish 3 quizzes", 3) { it.quizzes },
        Achievement("quiz_master", "🎓", "Quiz Master", "Finish 15 quizzes", 15) { it.quizzes },
        Achievement("critic", "👍", "Fair Critic", "Rate 10 posts", 10) { it.ratings },
        Achievement("poll_pro", "✅", "Poll Pro", "Answer 10 CBT polls", 10) { it.polls },
        Achievement("streak3", "🔥", "On Fire", "Open the app 3 days in a row", 3) { it.bestStreak },
        Achievement("streak7", "⚡", "Week Warrior", "Open the app 7 days in a row", 7) { it.bestStreak },
        Achievement("streak30", "🚀", "Unstoppable", "Open the app 30 days in a row", 30) { it.bestStreak },
        Achievement("regular", "📅", "Regular", "Be active on 14 different days", 14) { it.activeDays }
    )

    fun unlocked(s: UserStats): List<String> = ALL.filter { it.value(s) >= it.target }.map { it.id }
    fun emoji(id: String): String = ALL.firstOrNull { it.id == id }?.emoji ?: "🏅"
    fun title(id: String): String = ALL.firstOrNull { it.id == id }?.title ?: id
}

object Stats {
    private val DAY = SimpleDateFormat("yyyyMMdd", Locale.US)
    private fun key(ms: Long): String = synchronized(DAY) { DAY.format(Date(ms)) }
    private fun ref(uid: String) = Repo.db.collection("users").document(uid).collection("stats").document("main")

    private fun parse(d: com.google.firebase.firestore.DocumentSnapshot) = UserStats(
        d.getLong("posts") ?: 0, d.getLong("comments") ?: 0, d.getLong("quizzes") ?: 0, d.getLong("ratings") ?: 0, d.getLong("polls") ?: 0,
        d.getLong("streak") ?: 0, d.getLong("bestStreak") ?: 0, d.getLong("activeDays") ?: 0, d.getString("lastDay").orEmpty()
    )

    private fun blank(): MutableMap<String, Any> = mutableMapOf(
        "posts" to 0L, "comments" to 0L, "quizzes" to 0L, "ratings" to 0L, "polls" to 0L,
        "streak" to 0L, "bestStreak" to 0L, "activeDays" to 0L, "lastDay" to "", "updatedAt" to FieldValue.serverTimestamp()
    )

    suspend fun load(uid: String): UserStats {
        val d = ref(uid).get().await()
        return if (d.exists()) parse(d) else UserStats()
    }

    /** +1 on one counter. Failures are ignored: a missed badge point must never break posting. */
    suspend fun bump(uid: String, field: String) {
        runCatching {
            val r = ref(uid)
            Repo.db.runTransaction { tx ->
                val d = tx.get(r)
                if (!d.exists()) { val m = blank(); m[field] = 1L; tx.set(r, m) }
                else tx.update(r, mapOf(field to FieldValue.increment(1), "updatedAt" to FieldValue.serverTimestamp()))
            }.await()
        }
    }

    /** Called when the app opens: counts one active day and keeps the streak. At most one write per day. */
    suspend fun checkIn(me: Profile): UserStats {
        val r = ref(me.userId)
        val today = key(System.currentTimeMillis())
        val yesterday = key(System.currentTimeMillis() - 24L * 60 * 60 * 1000)
        val stats = Repo.db.runTransaction { tx ->
            val d = tx.get(r)
            if (!d.exists()) {
                val m = blank(); m["streak"] = 1L; m["bestStreak"] = 1L; m["activeDays"] = 1L; m["lastDay"] = today
                tx.set(r, m)
                UserStats(streak = 1, bestStreak = 1, activeDays = 1, lastDay = today)
            } else {
                val s = parse(d)
                if (s.lastDay == today) s
                else {
                    val streak = if (s.lastDay == yesterday) s.streak + 1 else 1L
                    val best = maxOf(s.bestStreak, streak)
                    tx.update(r, mapOf("streak" to streak, "bestStreak" to best, "activeDays" to s.activeDays + 1, "lastDay" to today, "updatedAt" to FieldValue.serverTimestamp()))
                    s.copy(streak = streak, bestStreak = best, activeDays = s.activeDays + 1, lastDay = today)
                }
            }
        }.await()
        // show the unlocked badges on the public profile when they changed
        val ids = Achievements.unlocked(stats)
        if (ids.sorted() != me.achievements.sorted()) {
            runCatching {
                val upd = mapOf("achievements" to ids, "updatedAt" to FieldValue.serverTimestamp())
                val batch = Repo.db.batch()
                batch.update(Repo.db.collection("users").document(me.userId), upd)
                batch.update(Repo.db.collection("public_profiles").document(me.userId), upd)
                batch.commit().await()
            }
        }
        return stats
    }
}
