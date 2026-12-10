package com.netscholar.app.alarm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.netscholar.app.MainActivity

/** Fires at reminder time with NO internet needed: everything it shows is inside the alarm itself. */
class EventAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getStringExtra("eventId") ?: return
        val title = intent.getStringExtra("title").orEmpty().ifBlank { "Event" }
        val location = intent.getStringExtra("location").orEmpty()
        val kind = intent.getStringExtra("kind") ?: "start"

        EventAlarms.ensureChannel(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return

        val line = (if (kind == "soon") "Starts in 30 minutes" else "Starting now") +
            (if (location.isNotBlank()) " • $location" else "")
        val open = PendingIntent.getActivity(
            ctx, id.hashCode(),
            Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(ctx, EventAlarms.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(line)
            .setStyle(NotificationCompat.BigTextStyle().bigText(line))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(longArrayOf(0, 500, 300, 500, 300, 800))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            nm.notify((id + kind).hashCode(), notification)
        } catch (e: SecurityException) {
            // notification permission was revoked
        }
    }
}
