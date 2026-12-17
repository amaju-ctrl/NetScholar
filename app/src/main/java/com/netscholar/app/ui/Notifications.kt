@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.LectureFollow
import com.netscholar.app.data.NotifPrefs
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.WelcomeRepo

class NotifItem(val id: String, val type: String, val title: String, val body: String, val atMs: Long)

/**
 * The notification bell. Items come from admin announcements (kept 24 hours) and, for the admin, a reminder when
 * enough new members are waiting for a welcome post. What you see follows your preferences, and read marks stay on your phone.
 */
class NotifState {
    var all by mutableStateOf<List<NotifItem>>(emptyList())
    var readIds by mutableStateOf<Set<String>>(emptySet())
    var prefsVersion by mutableIntStateOf(0)
    var loading by mutableStateOf(false)

    fun visible(ctx: Context): List<NotifItem> {
        prefsVersion // re-read when preferences change
        return all.filter { NotifPrefs.enabled(ctx, it.type) }
    }

    fun unread(ctx: Context): Int = visible(ctx).count { it.id !in readIds }

    suspend fun refresh(ctx: Context, me: Profile, isAdmin: Boolean) {
        loading = true
        readIds = NotifPrefs.readIds(ctx)
        val out = mutableListOf<NotifItem>()
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        try {
            WelcomeRepo.announcements().filter { it.createdAtMs >= cutoff }.forEach { a ->
                val mine = me.institutionId in a.institutionIds
                out += NotifItem(
                    a.id, if (a.type == "welcome") "welcome" else "announcement",
                    if (mine) "New members from your institution!" else a.title,
                    if (mine) "Say hello to the new students from ${me.institutionName}." else a.body,
                    a.createdAtMs
                )
            }
            runCatching { LectureFollow.detect(ctx) }
            LectureFollow.recent(ctx).forEach { c -> out += NotifItem(c.id, "class", "Class update", c.text, c.atMs) }
            if (isAdmin) {
                val n = WelcomeRepo.countNew(WelcomeRepo.since())
                if (n >= WelcomeRepo.MIN_MEMBERS) {
                    out += NotifItem("admin-new-$n", "admin", "$n new members are ready to welcome", "Open Admin Dashboard > Welcome to publish the welcome post.", System.currentTimeMillis())
                }
            }
        } catch (e: Exception) { /* keep what we have; the bell is optional */ }
        all = out.sortedByDescending { it.atMs }
        loading = false
    }

    fun toggleRead(ctx: Context, id: String) {
        readIds = if (id in readIds) readIds - id else readIds + id
        NotifPrefs.saveRead(ctx, readIds)
    }

    fun markAllRead(ctx: Context) {
        readIds = readIds + visible(ctx).map { it.id }
        NotifPrefs.saveRead(ctx, readIds)
    }
}

private fun ago(ms: Long): String {
    val m = (System.currentTimeMillis() - ms) / 60_000
    return when { m < 1 -> "just now"; m < 60 -> "${m}m ago"; else -> "${m / 60}h ago" }
}

@Composable
fun NotificationsScreen(state: NotifState, me: Profile, isAdmin: Boolean, onOpenFeed: () -> Unit, onOpenAdmin: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val items = state.visible(ctx)
    LaunchedEffect(Unit) { state.refresh(ctx, me, isAdmin) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Notifications", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("They disappear after 24 hours.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { state.markAllRead(ctx) }) { Text("Mark all read") }
            }
        }
        item {
            RoyalCard {
                Text("What do you want to hear about?", fontWeight = FontWeight.Bold)
                listOf("welcome" to "Welcome posts for new members", "announcement" to "Announcements from the admin", "class" to "Class and event updates").forEach { (key, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f))
                        var on by remember { mutableStateOf(NotifPrefs.enabled(ctx, key)) }
                        Switch(checked = on, onCheckedChange = { on = it; NotifPrefs.setEnabled(ctx, key, it); state.prefsVersion++ })
                    }
                }
            }
        }
        if (state.loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        if (!state.loading && items.isEmpty()) item { Text("You're all caught up.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(items, key = { it.id }) { n ->
            val unread = n.id !in state.readIds
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (unread) { Surface(shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(10.dp)) {}; Spacer(Modifier.size(8.dp)) }
                    Text(n.title, fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                    Text(ago(n.atMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(n.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { state.toggleRead(ctx, n.id) }) { Text(if (unread) "Mark as read" else "Mark as unread") }
                    if (n.type == "welcome") Button(onClick = { state.markAllRead(ctx); onOpenFeed() }) { Text("See it") }
                    if (n.type == "admin" && isAdmin) Button(onClick = onOpenAdmin) { Text("Open") }
                }
            }
        }
    }
}
