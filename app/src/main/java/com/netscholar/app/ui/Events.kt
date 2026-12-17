@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.DocumentSnapshot
import com.netscholar.app.alarm.EventAlarms
import com.netscholar.app.data.Event
import com.netscholar.app.data.EventRepo
import com.netscholar.app.data.GroupRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.StudyGroup
import com.netscholar.app.ui.theme.Palette
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Date

private fun whenText(ctx: Context, ms: Long): String =
    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(Date(ms))

private fun pickDateTime(ctx: Context, onPicked: (Long) -> Unit) {
    val now = Calendar.getInstance()
    DatePickerDialog(ctx, { _, y, m, d ->
        TimePickerDialog(ctx, { _, h, min ->
            val c = Calendar.getInstance().apply { set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0) }
            onPicked(c.timeInMillis)
        }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), DateFormat.is24HourFormat(ctx)).show()
    }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH))
        .apply { datePicker.minDate = System.currentTimeMillis() - 1000 }
        .show()
}

/** Top 3 upcoming events (ranked by interest) shown at the top of the Feed. One small query per Feed load. */
@Composable
fun EventsStrip(profile: Profile, global: Boolean, onOpenEvents: () -> Unit) {
    var top by remember(global) { mutableStateOf<List<Event>>(emptyList()) }
    val ctx = LocalContext.current
    LaunchedEffect(global) {
        top = runCatching {
            EventRepo.rank(EventRepo.fetch(if (global) null else profile.institutionId, null, 15).events, System.currentTimeMillis()).take(3)
        }.getOrDefault(emptyList())
    }
    if (top.isNotEmpty()) {
        RoyalCard {
            Text("Upcoming events", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            top.forEachIndexed { i, e ->
                Text("#${i + 1}  ${e.title}", fontWeight = FontWeight.SemiBold)
                Text("${whenText(ctx, e.startAtMs)} • ${e.interestedCount} interested", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
            }
            OutlinedButton(onClick = onOpenEvents) { Text("See all events") }
        }
    }
}

@Composable
fun EventsScreen(me: Profile, isAdmin: Boolean) {
    var creating by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableStateOf(0) }
    BackHandler(enabled = creating) { creating = false }
    if (creating) CreateEventScreen(me, onDone = { creating = false; refreshKey++ })
    else EventList(me, isAdmin, refreshKey, onCreate = { creating = true })
}

@Composable
private fun EventList(me: Profile, isAdmin: Boolean, refreshKey: Int, onCreate: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val events = remember { mutableStateListOf<Event>() }
    var everywhere by remember { mutableStateOf(false) }
    var cursor by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var end by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var interested by remember { mutableStateOf(EventAlarms.entries(ctx).keys) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var toDelete by remember { mutableStateOf<Event?>(null) }
    var exactOk by remember { mutableStateOf(EventAlarms.canExact(ctx)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    fun load(reset: Boolean) {
        if (loading && !reset) return
        scope.launch {
            loading = true
            try {
                val page = EventRepo.fetch(if (everywhere) null else me.institutionId, if (reset) null else cursor)
                if (reset) events.clear()
                events.addAll(page.events)
                cursor = page.cursor ?: cursor
                end = page.end
                now = System.currentTimeMillis()
                interested = EventAlarms.entries(ctx).keys
                message = null
            } catch (e: Exception) { message = Repo.friendly(e) }
            loading = false
        }
    }
    LaunchedEffect(refreshKey, everywhere) { load(true) }

    val ranked = EventRepo.rank(events.toList(), now)

    PullToRefreshBox(isRefreshing = loading, onRefresh = { load(true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Events", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Ranked by how many people are interested", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(onClick = onCreate) { Text("Create") }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !everywhere, onClick = { everywhere = false }, label = { Text("My institution") })
                    FilterChip(selected = everywhere, onClick = { everywhere = true }, label = { Text("Everywhere") })
                }
            }
            if (!exactOk) {
                item {
                    RoyalCard {
                        Text("Turn on exact reminders", fontWeight = FontWeight.Bold)
                        Text(
                            "Allow \"Alarms & reminders\" for NetScholar so event reminders ring right on time. Without it, they may be a few minutes late.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                runCatching {
                                    if (Build.VERSION.SDK_INT >= 31) {
                                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
                                    }
                                }
                            }) { Text("Open settings") }
                            OutlinedButton(onClick = { exactOk = EventAlarms.canExact(ctx) }) { Text("I allowed it") }
                        }
                    }
                }
            }
            message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.tertiary) } }
            if (!loading && ranked.isEmpty()) {
                item { Text("No upcoming events yet. Create one in a public study group you belong to.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(ranked.withIndex().toList(), key = { it.value.id }) { (index, ev) ->
                val isIn = ev.id in interested
                RoyalCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill("#${index + 1}", Palette.Gold, Palette.Navy)
                        Spacer(Modifier.size(8.dp))
                        Text(ev.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(whenText(ctx, ev.startAtMs), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.tertiary)
                    if (ev.location.isNotBlank()) Text(ev.location, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (ev.description.isNotBlank()) { Spacer(Modifier.height(4.dp)); Text(ev.description, maxLines = 4) }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Pill("${ev.interestedCount} interested", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.size(8.dp))
                        Text("Group: ${ev.groupName}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("by @${ev.creatorUsername}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val toggle: () -> Unit = {
                            scope.launch {
                                busyId = ev.id
                                try {
                                    askNotifications()
                                    val want = !isIn
                                    val res = EventRepo.setInterested(me, ev, want)
                                    val i = events.indexOfFirst { it.id == ev.id }
                                    if (i >= 0) events[i] = events[i].copy(interestedCount = res.count)
                                    if (want) {
                                        EventAlarms.schedule(ctx, EventAlarms.Entry(ev.id, ev.title, ev.location, ev.startAtMs))
                                        message = if (res.joinedGroup) "You're in! A reminder is set, and you were added to \"${ev.groupName}\"." else "You're in! A reminder is set."
                                    } else {
                                        EventAlarms.cancel(ctx, ev.id)
                                        message = "Removed. Your reminder was cancelled."
                                    }
                                    interested = EventAlarms.entries(ctx).keys
                                    exactOk = EventAlarms.canExact(ctx)
                                } catch (e: Exception) { message = Repo.friendly(e) }
                                busyId = null
                            }
                        }
                        if (isIn) OutlinedButton(onClick = toggle, enabled = busyId != ev.id) { Text("Interested ✓ (tap to cancel)") }
                        else Button(onClick = toggle, enabled = busyId != ev.id) { Text("I'm interested") }
                        if (ev.creatorId == me.userId || isAdmin) {
                            TextButton(onClick = { toDelete = ev }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            item {
                if (loading && events.isNotEmpty()) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else if (!end && events.isNotEmpty()) OutlinedButton(onClick = { load(false) }, modifier = Modifier.fillMaxWidth()) { Text("Load more") }
            }
        }
    }

    toDelete?.let { ev ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this event?") },
            text = { Text("\"${ev.title}\" will be removed for everyone. People who already set a reminder on their phone may still get it.") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch {
                        try {
                            EventRepo.delete(ev.id)
                            EventAlarms.cancel(ctx, ev.id)
                            events.remove(ev)
                            interested = EventAlarms.entries(ctx).keys
                        } catch (e: Exception) { message = Repo.friendly(e) }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CreateEventScreen(me: Profile, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var groups by remember { mutableStateOf<List<StudyGroup>?>(null) }
    var group by remember { mutableStateOf<StudyGroup?>(null) }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var startMs by remember { mutableLongStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LaunchedEffect(Unit) {
        try { groups = GroupRepo.myPublicGroups(me.userId) } catch (e: Exception) { error = Repo.friendly(e); groups = emptyList() }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Create an event", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Events belong to a public study group you are in. Anyone who taps Interested joins that group.", color = MaterialTheme.colorScheme.onSurfaceVariant)

        val list = groups
        when {
            list == null -> CircularProgressIndicator()
            list.isEmpty() -> Text(
                "You are not in any public study group yet. Join or create a public group first (Quizzes & Groups tab), then come back.",
                color = MaterialTheme.colorScheme.error
            )
            else -> {
                Text("Group", fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().then(Modifier), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        list.forEach { g -> FilterChip(selected = group?.id == g.id, onClick = { group = g }, label = { Text(g.name) }) }
                    }
                }
                OutlinedTextField(title, { title = it.take(120) }, label = { Text("Event title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it.take(1000) }, label = { Text("Details (optional)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(location, { location = it.take(120) }, label = { Text("Place or link (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = { pickDateTime(ctx) { startMs = it } }) {
                    Text(if (startMs == 0L) "Pick date and time" else "Starts: ${whenText(ctx, startMs)} (tap to change)")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val g = group
                        val problem = when {
                            g == null -> "Choose the group for this event."
                            title.trim().length !in 3..120 -> "Title must be 3-120 characters."
                            startMs == 0L -> "Pick the date and time."
                            startMs < System.currentTimeMillis() + 5 * 60 * 1000 -> "The event must start at least 5 minutes from now."
                            else -> null
                        }
                        if (problem != null) { error = problem; return@Button }
                        error = null
                        scope.launch {
                            busy = true
                            try {
                                if (Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                val ev = EventRepo.create(me, g!!, title.trim(), description.trim(), location.trim(), startMs)
                                EventAlarms.schedule(ctx, EventAlarms.Entry(ev.id, ev.title, ev.location, ev.startAtMs))
                                onDone()
                            } catch (e: Exception) { error = Repo.friendly(e) }
                            busy = false
                        }
                    }
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Text("Create event")
                }
            }
        }
        if (list != null && list.isEmpty()) error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
