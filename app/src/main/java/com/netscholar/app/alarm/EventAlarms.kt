package com.netscholar.app.alarm

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import org.json.JSONObject

/**
 * Event reminders live ON THE PHONE (AlarmManager), so they ring even with no internet.
 * Each reminder carries the event title and place inside it. Two alarms per event: 30 minutes before, and at the start.
 */
object EventAlarms {
    const val CHANNEL_ID = "event_alarms_v1"
    private const val PREFS = "event_alarms"
    private const val KEY = "all"
    private const val SOON_MS = 30L * 60 * 1000
    private const val KEEP_MS = 3L * 60 * 60 * 1000

    data class Entry(val eventId: String, val title: String, val location: String, val startMs: Long)

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, "Event reminders", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Rings before events you are interested in"
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 500, 300, 500, 300, 800)
        }
        nm.createNotificationChannel(channel)
    }

    fun canExact(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun entries(ctx: Context): Map<String, Entry> {
        val out = mutableMapOf<String, Entry>()
        val json = runCatching { JSONObject(prefs(ctx).getString(KEY, "{}") ?: "{}") }.getOrNull() ?: return out
        json.keys().forEach { id ->
            val o = json.optJSONObject(id) ?: return@forEach
            out[id] = Entry(id, o.optString("title"), o.optString("location"), o.optLong("startMs"))
        }
        return out
    }

    fun isSet(ctx: Context, eventId: String) = entries(ctx).containsKey(eventId)

    private fun save(ctx: Context, map: Map<String, Entry>) {
        val json = JSONObject()
        map.forEach { (id, e) ->
            json.put(id, JSONObject().put("title", e.title).put("location", e.location).put("startMs", e.startMs))
        }
        prefs(ctx).edit().putString(KEY, json.toString()).apply()
    }

    private fun pending(ctx: Context, e: Entry, kind: String): PendingIntent {
        val intent = Intent(ctx, EventAlarmReceiver::class.java)
            .putExtra("eventId", e.eventId)
            .putExtra("title", e.title)
            .putExtra("location", e.location)
            .putExtra("startMs", e.startMs)
            .putExtra("kind", kind)
        return PendingIntent.getBroadcast(
            ctx, (e.eventId + kind).hashCode(), intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun arm(ctx: Context, e: Entry, kind: String, at: Long) {
        if (at <= System.currentTimeMillis() + 5_000) return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pending(ctx, e, kind)
        try {
            if (canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } catch (se: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun schedule(ctx: Context, e: Entry) {
        save(ctx, entries(ctx) + (e.eventId to e))
        arm(ctx, e, "soon", e.startMs - SOON_MS)
        arm(ctx, e, "start", e.startMs)
    }

    fun cancel(ctx: Context, eventId: String) {
        val all = entries(ctx)
        val e = all[eventId] ?: return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(ctx, e, "soon"))
        am.cancel(pending(ctx, e, "start"))
        save(ctx, all - eventId)
    }

    /** Signing out: this phone should stop ringing for that account. */
    fun cancelAll(ctx: Context) {
        entries(ctx).keys.toList().forEach { cancel(ctx, it) }
    }

    /** After a phone restart or app start: re-arm everything that is still in the future. */
    fun rescheduleAll(ctx: Context) {
        val now = System.currentTimeMillis()
        val all = entries(ctx)
        val alive = all.filterValues { it.startMs + KEEP_MS > now }
        if (alive.size != all.size) save(ctx, alive)
        alive.values.forEach {
            arm(ctx, it, "soon", it.startMs - SOON_MS)
            arm(ctx, it, "start", it.startMs)
        }
    }
}
