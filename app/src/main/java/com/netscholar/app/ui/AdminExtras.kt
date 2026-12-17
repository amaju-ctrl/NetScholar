@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.netscholar.app.data.PublicProfile
import com.netscholar.app.data.ReportRepo
import com.netscholar.app.data.RepRepo
import com.netscholar.app.data.Repo
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Date

private suspend fun count(q: Query): Long = q.count().get(AggregateSource.SERVER).await().count

/** Totals at a glance. Each number is one cheap count query, and they only run when you press Refresh. */
@Composable
fun AdminOverview() {
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun load() {
        scope.launch {
            loading = true; error = null
            try {
                val db = Repo.db
                rows = listOf(
                    "Members" to count(db.collection("public_profiles")),
                    "Suspended members" to count(db.collection("public_profiles").whereEqualTo("suspended", true)),
                    "Ambassadors" to count(db.collection("public_profiles").whereEqualTo("ambassador", true)),
                    "Course reps" to count(db.collection("public_profiles").whereIn("courseRep", listOf("head", "assistant"))),
                    "Posts and questions" to count(db.collection("posts")),
                    "Study groups" to count(db.collection("study_groups")),
                    "Quizzes" to count(db.collection("quizzes")),
                    "Timetable entries" to count(db.collection("lectures")),
                    "Events" to count(db.collection("events")),
                    "Open reports" to count(db.collection("reports").whereEqualTo("status", "open")),
                    "Alumni requests waiting" to count(db.collection("alumni_requests").whereEqualTo("status", "pending"))
                )
            } catch (e: Exception) { error = Repo.friendly(e) }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Overview", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Counts come straight from the database.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(onClick = { load() }, enabled = !loading) { Text("Refresh") }
            }
        }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        if (loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        items(rows, key = { it.first }) { (label, n) ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f))
                    Text("$n", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Appoint or remove course reps: one head and one assistant per department. */
@Composable
fun AdminReps() {
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<PublicProfile?>(null) }
    var list by remember { mutableStateOf<List<PublicProfile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun reload() { scope.launch { try { list = RepRepo.reps() } catch (e: Exception) { message = Repo.friendly(e) }; loading = false } }
    LaunchedEffect(Unit) { reload() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Course reps", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Each department of an institution has one Course Rep (head) and one Assistant. Only they can add venues and lectures for their department. The person's department comes from their profile.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
                    try { found = ReportRepo.findUser(username); if (found == null) message = "No person with that username." }
                    catch (e: Exception) { message = Repo.friendly(e) }
                    busy = false
                }
            }) { Text("Look up") }
        }
        message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.tertiary) } }
        found?.let { p ->
            item {
                RoyalCard {
                    Text(p.fullName, fontWeight = FontWeight.Bold)
                    Text("@${p.username} • ${p.institutionName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Department: ${p.department.ifBlank { "(none)" }}", style = MaterialTheme.typography.bodySmall)
                    if (p.courseRep != null) Text("Current role: ${RepRepo.label(p.courseRep)}", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    fun act(done: String, block: suspend () -> Unit) {
                        scope.launch {
                            busy = true
                            try { block(); message = done; found = null; reload() } catch (e: Exception) { message = e.message ?: Repo.friendly(e) }
                            busy = false
                        }
                    }
                    if (p.courseRep == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = !busy, onClick = { act("@${p.username} is now the Course Rep for ${p.department}.") { RepRepo.appoint(p, "head") } }) { Text("Make Course Rep") }
                            OutlinedButton(enabled = !busy, onClick = { act("@${p.username} is now the Assistant Rep for ${p.department}.") { RepRepo.appoint(p, "assistant") } }) { Text("Make Assistant") }
                        }
                    } else {
                        Button(enabled = !busy, onClick = { act("Rep title removed from @${p.username}.") { RepRepo.remove(p) } }) { Text("Remove rep title") }
                    }
                }
            }
        }
        item { Text("Current reps", fontWeight = FontWeight.Bold) }
        if (loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        if (!loading && list.isEmpty()) item { Text("None yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.userId }) { p ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.photoUrl, p.fullName, 40.dp)
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${p.fullName} • ${RepRepo.label(p.courseRep)}", fontWeight = FontWeight.Bold)
                        Text("${p.repDepartment} • ${p.institutionName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Send a short notice to everyone's bell. It disappears after 24 hours. */
@Composable
fun AdminAnnounce() {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Announcement", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Shows in everyone's notification bell for 24 hours (people who switched announcements off will not see it).", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(title, { title = it.take(100) }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(body, { body = it.take(200) }, label = { Text("Message (200 characters)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
        info?.let { Text(it, color = MaterialTheme.colorScheme.tertiary) }
        Button(enabled = !busy && title.trim().length >= 3 && body.trim().isNotEmpty(), modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch {
                busy = true; info = null
                try {
                    Repo.db.collection("announcements").document(com.netscholar.app.data.newSortableId()).set(
                        mapOf(
                            "type" to "admin", "title" to title.trim(), "body" to body.trim(), "refId" to "",
                            "institutionIds" to emptyList<String>(), "createdAt" to FieldValue.serverTimestamp(),
                            "deleteAt" to Timestamp(Date(System.currentTimeMillis() + 25L * 60 * 60 * 1000))
                        )
                    ).await()
                    title = ""; body = ""; info = "Sent."
                } catch (e: Exception) { info = Repo.friendly(e) }
                busy = false
            }
        }) { Text("Send to everyone") }
    }
}

/** What users wrote in Feedback (latest 20). */
@Composable
fun AdminFeedback() {
    val scope = rememberCoroutineScope()
    class Item(val id: String, val category: String, val subject: String, val message: String, val userId: String)
    val items = remember { mutableStateListOf<Item>() }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        try {
            val docs = Repo.db.collection("feedback").orderBy("createdAt", Query.Direction.DESCENDING).limit(20).get().await().documents
            items.addAll(docs.map { Item(it.id, it.getString("category").orEmpty(), it.getString("subject").orEmpty(), it.getString("message").orEmpty(), it.getString("userId").orEmpty()) })
        } catch (e: Exception) { error = Repo.friendly(e) }
        loading = false
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("User feedback", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        if (loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        if (!loading && items.isEmpty()) item { Text("No feedback yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(items, key = { it.id }) { f ->
            RoyalCard {
                Pill(f.category, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.height(4.dp))
                Text(f.subject, fontWeight = FontWeight.Bold)
                Text(f.message)
                TextButton(onClick = {
                    scope.launch {
                        try { Repo.db.collection("feedback").document(f.id).delete().await(); items.remove(f) } catch (e: Exception) { error = Repo.friendly(e) }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
