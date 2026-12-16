@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.Profile
import com.netscholar.app.data.PublicProfile
import com.netscholar.app.data.Report
import com.netscholar.app.data.ReportRepo
import com.netscholar.app.data.Repo
import kotlinx.coroutines.launch

/** "Report" pop-up used on posts, comments, quizzes and study-group messages. One report per person per item. */
@Composable
fun ReportDialog(
    me: Profile, type: String, targetId: String, path: String, ownerId: String, preview: String,
    onDismiss: () -> Unit, onResult: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var reason by remember { mutableStateOf(ReportRepo.REASONS.first()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Report this") },
        text = {
            Column {
                Text("Why are you reporting it?", color = MaterialTheme.colorScheme.onSurfaceVariant)
                ReportRepo.REASONS.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = reason == r, onClick = { reason = r })
                        Text(r)
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                scope.launch {
                    busy = true; error = null
                    try {
                        if (ReportRepo.alreadyReported(me.userId, targetId)) onResult("You already reported this. The admin will review it.")
                        else {
                            ReportRepo.report(me, type, targetId, path, ownerId, preview, reason)
                            onResult("Thank you. The admin will review your report.")
                        }
                    } catch (e: Exception) { error = Repo.friendly(e) }
                    busy = false
                }
            }) { Text("Send report") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } }
    )
}

/** Admin dashboard: review reports, delete content, suspend or unsuspend people. Only the admin account sees this. */
@Composable
fun AdminScreen() {
    var tab by remember { mutableStateOf(0) }
    val me = Repo.auth.currentUser?.uid.orEmpty()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("Overview", "Reports", "People", "Ambassadors", "Alumni", "Welcome", "Reps", "Announce", "Feedback").forEachIndexed { i, t ->
                FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(t) })
            }
        }
        when (tab) {
            0 -> AdminOverview()
            1 -> AdminReports()
            2 -> AdminPeople()
            3 -> AdminAmbassadors()
            4 -> AlumniRequestsPanel(null, me)
            5 -> AdminWelcome()
            6 -> AdminReps()
            7 -> AdminAnnounce()
            else -> AdminFeedback()
        }
    }
}

private fun typeLabel(t: String) = when (t) {
    "post" -> "Post"; "comment" -> "Comment"; "quiz" -> "Quiz"; "group_message" -> "Group message"; "dm_message" -> "Private message"; else -> t
}

@Composable
private fun AdminReports() {
    val scope = rememberCoroutineScope()
    val reports = remember { mutableStateListOf<Report>() }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }

    fun load() {
        if (loading) return
        scope.launch {
            loading = true
            try { val l = ReportRepo.open(); reports.clear(); reports.addAll(l); message = null }
            catch (e: Exception) { message = Repo.friendly(e) }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    fun act(r: Report, done: String, block: suspend () -> Unit) {
        scope.launch {
            busyId = r.id
            try { block(); reports.remove(r); message = done } catch (e: Exception) { message = Repo.friendly(e) }
            busyId = null
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Open reports", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Newest first, 20 at a time", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { load() }, enabled = !loading) { Text("Refresh") }
            }
        }
        message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.tertiary) } }
        if (loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        if (!loading && reports.isEmpty()) item { Text("No open reports. 🎉", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(reports, key = { it.id }) { r ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(typeLabel(r.targetType), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.size(8.dp))
                    Pill(r.reason, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                Text(if (r.preview.isBlank()) "(no preview)" else "\"${r.preview}\"", fontWeight = FontWeight.SemiBold)
                Text("Reported by @${r.reporterUsername}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = busyId != r.id, onClick = { act(r, "Content deleted and report resolved.") { ReportRepo.deleteAndResolve(r) } }) { Text(if (r.targetType == "dm_message") "Mark resolved" else "Delete content") }
                    OutlinedButton(enabled = busyId != r.id, onClick = { act(r, "Report dismissed.") { ReportRepo.dismiss(r) } }) { Text("Dismiss") }
                }
                TextButton(enabled = busyId != r.id, onClick = { act(r, "Content deleted and the author suspended.") { ReportRepo.deleteAndSuspend(r) } }) {
                    Text("Delete content and suspend author", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun AdminPeople() {
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<PublicProfile?>(null) }
    var suspended by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Suspend or unsuspend a person", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("A suspended person cannot post, comment, message, vote or join anything.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            OutlinedTextField(
                username, { username = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' || c == '@' }.take(31) },
                label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
        }
        item {
            Button(enabled = !busy && username.length >= 3, modifier = Modifier.fillMaxWidth(), onClick = {
                scope.launch {
                    busy = true; message = null; found = null
                    try {
                        val p = ReportRepo.findUser(username)
                        if (p == null) message = "No person with that username."
                        else { found = p; suspended = ReportRepo.isSuspended(p.userId) }
                    } catch (e: Exception) { message = Repo.friendly(e) }
                    busy = false
                }
            }) { Text("Look up") }
        }
        message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.tertiary) } }
        found?.let { p ->
            item {
                RoyalCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.photoUrl, p.fullName, 48.dp)
                        Spacer(Modifier.size(12.dp))
                        Column {
                            Text(p.fullName, fontWeight = FontWeight.Bold)
                            Text("@${p.username} • ${p.institutionName}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(if (suspended) "Currently SUSPENDED" else "Active", fontWeight = FontWeight.SemiBold, color = if (suspended) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                    Spacer(Modifier.height(8.dp))
                    Button(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true
                            try {
                                ReportRepo.setSuspended(p.userId, !suspended)
                                suspended = !suspended
                                message = if (suspended) "@${p.username} is now suspended." else "@${p.username} is active again."
                            } catch (e: Exception) { message = Repo.friendly(e) }
                            busy = false
                        }
                    }) { Text(if (suspended) "Unsuspend" else "Suspend") }
                }
            }
        }
    }
}
