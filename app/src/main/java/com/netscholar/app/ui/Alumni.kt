@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.AlumniRequest
import com.netscholar.app.data.Profile
import com.netscholar.app.data.PublicProfile
import com.netscholar.app.data.ReportRepo
import com.netscholar.app.data.Repo
import com.netscholar.app.data.RolesRepo
import kotlinx.coroutines.launch

/** Alumni Association: alumni, lecturers and professors join by request. Students can ask in their final stage. */
@Composable
fun AlumniScreen(profile: Profile) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var request by remember { mutableStateOf<AlumniRequest?>(null) }
    var category by remember { mutableStateOf("alumni") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val (eligible, rule) = RolesRepo.eligibility(profile)

    LaunchedEffect(profile.userId) {
        try { request = RolesRepo.myRequest(profile.userId) } catch (e: Exception) { error = Repo.friendly(e) }
        loading = false
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Alumni Association", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "A place for graduates, lecturers and professors of ${profile.institutionName}. Members get a badge on their profile.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (loading) CircularProgressIndicator()

        if (profile.association != null) {
            RoyalCard {
                BadgePill(RolesRepo.label(profile.association), profile.association)
                Spacer(Modifier.height(6.dp))
                Text("You are a member of the Alumni Association.", fontWeight = FontWeight.SemiBold)
            }
        } else if (!loading) {
            val r = request
            when (r?.status) {
                "pending" -> RoyalCard {
                    Text("Request sent as ${RolesRepo.label(r.category)}", fontWeight = FontWeight.Bold)
                    Text("Waiting for your institution's ambassador or the admin to review it.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true
                            try { RolesRepo.cancel(profile.userId); request = null } catch (e: Exception) { error = Repo.friendly(e) }
                            busy = false
                        }
                    }) { Text("Cancel request") }
                }
                "rejected" -> RoyalCard { Text("Your request was not approved. You can contact the admin if you think this is a mistake.", color = MaterialTheme.colorScheme.error) }
                "approved" -> RoyalCard { Text("Approved! Your badge appears the next time your profile refreshes.", fontWeight = FontWeight.SemiBold) }
                else -> {
                    RoyalCard {
                        Text("Join as", fontWeight = FontWeight.Bold)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RolesRepo.CATEGORIES.forEach { (k, label) -> FilterChip(selected = category == k, onClick = { category = k }, label = { Text(label) }) }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (category == "alumni") {
                            Text(
                                if (eligible) "You are eligible to apply." else "Not yet eligible. Students can apply in their final stage.",
                                color = if (eligible) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold
                            )
                            Text(rule, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Your profile says: ${profile.institutionType}, level ${profile.level}, admitted ${profile.yearOfAdmission}. Edit your profile if that is out of date.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Text("Lecturers and professors can apply at any time.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(note, { note = it.take(200) }, label = { Text("Short note (optional)") }, modifier = Modifier.fillMaxWidth())
                    }
                    Button(
                        enabled = !busy && (category != "alumni" || eligible), modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            scope.launch {
                                busy = true; error = null
                                try { RolesRepo.request(profile, category, note.trim()); request = RolesRepo.myRequest(profile.userId) }
                                catch (e: Exception) { error = Repo.friendly(e) }
                                busy = false
                            }
                        }
                    ) { Text("Send request") }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}


/** Pending alumni requests. institutionId == null shows every institution (super admin). */
@Composable
fun AlumniRequestsPanel(institutionId: String?, deciderId: String) {
    val scope = rememberCoroutineScope()
    val items = remember { mutableStateListOf<AlumniRequest>() }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(institutionId) {
        try { items.clear(); items.addAll(RolesRepo.pending(institutionId)) } catch (e: Exception) { message = Repo.friendly(e) }
        loading = false
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Alumni association requests", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.tertiary) } }
        if (loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        if (!loading && items.isEmpty()) item { Text("No pending requests.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(items, key = { it.userId }) { r ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(r.photoUrl, r.fullName, 44.dp)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.fullName, fontWeight = FontWeight.Bold)
                        Text("@${r.username} • ${r.institutionName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Pill(RolesRepo.label(r.category), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.height(6.dp))
                Text("${r.institutionType} • level ${r.level} • admitted ${r.yearOfAdmission}", style = MaterialTheme.typography.bodySmall)
                if (r.note.isNotBlank()) Text("\"${r.note}\"", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = busyId != r.userId, onClick = {
                        scope.launch {
                            busyId = r.userId
                            try { RolesRepo.decide(r, true, deciderId); items.remove(r); message = "Approved. The badge was given." }
                            catch (e: Exception) { message = Repo.friendly(e) }
                            busyId = null
                        }
                    }) { Text("Approve") }
                    OutlinedButton(enabled = busyId != r.userId, onClick = {
                        scope.launch {
                            busyId = r.userId
                            try { RolesRepo.decide(r, false, deciderId); items.remove(r); message = "Request rejected." }
                            catch (e: Exception) { message = Repo.friendly(e) }
                            busyId = null
                        }
                    }) { Text("Reject") }
                }
            }
        }
    }
}

/** What an institution ambassador can do: suspend or unsuspend members of THEIR institution, and approve alumni requests. */
@Composable
fun AmbassadorDeskScreen(profile: Profile) {
    var tab by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Members") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Alumni requests") })
        }
        if (tab == 0) AmbassadorMembers(profile) else AlumniRequestsPanel(profile.institutionId, profile.userId)
    }
}

@Composable
private fun AmbassadorMembers(profile: Profile) {
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<PublicProfile?>(null) }
    var suspended by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row { Pill("Ambassador", androidx.compose.ui.graphics.Color(0xFF2563EB), androidx.compose.ui.graphics.Color.White) }
        Text("Ambassador desk for ${profile.institutionName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("You can suspend or unsuspend members of your own institution. You cannot suspend the admin or other ambassadors.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            username, { username = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' || c == '@' }.take(31) },
            label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )
        Button(enabled = !busy && username.length >= 3, modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch {
                busy = true; message = null; found = null
                try {
                    val p = ReportRepo.findUser(username)
                    when {
                        p == null -> message = "No person with that username."
                        p.institutionId != profile.institutionId -> message = "That person is not at your institution."
                        else -> { found = p; suspended = ReportRepo.isSuspended(p.userId) }
                    }
                } catch (e: Exception) { message = Repo.friendly(e) }
                busy = false
            }
        }) { Text("Look up") }
        message?.let { Text(it, color = MaterialTheme.colorScheme.tertiary) }
        found?.let { p ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.photoUrl, p.fullName, 48.dp)
                    Spacer(Modifier.size(12.dp))
                    Column {
                        Text(p.fullName, fontWeight = FontWeight.Bold)
                        Text("@${p.username} • ${p.department}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(if (suspended) "Currently SUSPENDED" else "Active", fontWeight = FontWeight.SemiBold, color = if (suspended) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.height(8.dp))
                if (p.ambassador) Text("Ambassadors can only be managed by the admin.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Button(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        try {
                            ReportRepo.setSuspended(p.userId, !suspended)
                            suspended = !suspended
                            message = if (suspended) "@${p.username} is now suspended." else "@${p.username} is active again."
                        } catch (e: Exception) {
                            message = if (e.message.orEmpty().contains("PERMISSION_DENIED", true)) "Not allowed. You cannot suspend the admin or another ambassador." else Repo.friendly(e)
                        }
                        busy = false
                    }
                }) { Text(if (suspended) "Unsuspend" else "Suspend") }
            }
        }
    }
}

/** Admin tab: crown or remove institution ambassadors. */
@Composable
fun AdminAmbassadors() {
    val scope = rememberCoroutineScope()
    var username by remember { mutableStateOf("") }
    var found by remember { mutableStateOf<PublicProfile?>(null) }
    var list by remember { mutableStateOf<List<PublicProfile>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun reload() { scope.launch { try { list = RolesRepo.ambassadors() } catch (e: Exception) { message = Repo.friendly(e) }; loading = false } }
    LaunchedEffect(Unit) { reload() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Institution ambassadors", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("An ambassador can suspend members of their own institution and approve alumni requests. You stay the super admin and can remove the title any time.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            OutlinedTextField(
                username, { username = it.lowercase().filter { c -> c in 'a'..'z' || c in '0'..'9' || c == '_' || c == '.' || c == '@' }.take(31) },
                label = { Text("Username to crown") }, singleLine = true, modifier = Modifier.fillMaxWidth()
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.photoUrl, p.fullName, 48.dp)
                        Spacer(Modifier.size(12.dp))
                        Column {
                            Text(p.fullName, fontWeight = FontWeight.Bold)
                            Text("@${p.username} • ${p.institutionName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true
                            try {
                                RolesRepo.setAmbassador(p.userId, !p.ambassador)
                                message = if (!p.ambassador) "@${p.username} is now an Ambassador of ${p.institutionName}." else "Ambassador title removed from @${p.username}."
                                found = null
                                reload()
                            } catch (e: Exception) { message = Repo.friendly(e) }
                            busy = false
                        }
                    }) { Text(if (p.ambassador) "Remove ambassador title" else "Crown as Ambassador") }
                }
            }
        }
        item { Text("Current ambassadors", fontWeight = FontWeight.Bold) }
        if (loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        if (!loading && list.isEmpty()) item { Text("None yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.userId }) { p ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.photoUrl, p.fullName, 40.dp)
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.fullName, fontWeight = FontWeight.Bold)
                        Text("@${p.username} • ${p.institutionName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    AmbassadorBadge(22.dp)
                }
            }
        }
    }
}
