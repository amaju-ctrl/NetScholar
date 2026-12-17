@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.netscholar.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import com.netscholar.app.data.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.DocumentSnapshot
import com.netscholar.app.data.Blocks
import com.netscholar.app.data.Drive
import com.netscholar.app.data.GroupMessage
import com.netscholar.app.data.GroupRepo
import com.netscholar.app.data.JoinRequest
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.StudyGroup
import com.netscholar.app.ui.theme.Palette
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
fun GroupsScreen(profile: Profile, isAdmin: Boolean) {
    var open by remember { mutableStateOf<StudyGroup?>(null) }
    var creating by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    BackHandler(enabled = open != null || creating) { open = null; creating = false }

    val g = open
    when {
        g != null -> GroupDetail(profile, g, isAdmin, onChanged = { refreshKey++ }, onDeleted = { open = null; refreshKey++ })
        creating -> CreateGroupScreen(profile, onCreated = { creating = false; refreshKey++ })
        else -> GroupList(profile, refreshKey, onOpen = { open = it }, onCreate = { creating = true })
    }
}

@Composable
private fun VisibilityPill(visibility: String) {
    if (visibility == "private") Pill("Private", Palette.Navy, Palette.Gold)
    else Pill("Public", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
}

@Composable
private fun GroupList(profile: Profile, refreshKey: Int, onOpen: (StudyGroup) -> Unit, onCreate: () -> Unit) {
    val scope = rememberCoroutineScope()
    val groups = remember { mutableStateListOf<StudyGroup>() }
    var everywhere by remember { mutableStateOf(false) }
    var joined by remember { mutableStateOf<Set<String>>(emptySet()) }
    var cursor by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var end by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun load(reset: Boolean) {
        if (loading && !reset) return
        scope.launch {
            loading = true
            try {
                if (reset) joined = GroupRepo.joinedIds(profile.userId)
                val page = GroupRepo.fetch(if (everywhere) null else profile.institutionId, if (reset) null else cursor)
                if (reset) groups.clear()
                groups.addAll(page.groups)
                cursor = page.cursor ?: cursor
                end = page.end
                error = null
            } catch (e: Exception) {
                error = Repo.friendly(e)
            }
            loading = false
        }
    }

    LaunchedEffect(refreshKey, everywhere) { load(true) }

    PullToRefreshBox(isRefreshing = loading, onRefresh = { load(true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Study Groups", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(if (everywhere) "Groups from everywhere" else profile.institutionName, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
            if (!loading && groups.isEmpty() && error == null) {
                item { Text("No study groups here yet. Create the first one!", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(groups, key = { it.id }) { gr ->
                RoyalCard {
                    gr.photoUrl?.let { QuizHeader(gr.name, gr.department, it, 100.dp); Spacer(Modifier.height(6.dp)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(gr.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        VisibilityPill(gr.visibility)
                    }
                    Text(gr.description, maxLines = 3, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(gr.department, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        Pill(if (gr.level == "All") "All levels" else "Level ${gr.level}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                        Pill("${gr.memberCount} members", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { onOpen(gr) }) {
                        Text(
                            when {
                                gr.id in joined -> "Open chat"
                                gr.visibility == "private" -> "View & request to join"
                                else -> "View & join"
                            }
                        )
                    }
                }
            }
            item {
                if (!end && groups.isNotEmpty()) OutlinedButton(onClick = { load(false) }, modifier = Modifier.fillMaxWidth()) { Text("Load more") }
            }
        }
    }
}

@Composable
private fun CreateGroupScreen(profile: Profile, onCreated: () -> Unit) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var faculty by remember { mutableStateOf(profile.faculty) }
    var department by remember { mutableStateOf(profile.department) }
    var level by remember { mutableStateOf(if (profile.level in PostRepo.POST_LEVELS) profile.level else "All") }
    var visibility by remember { mutableStateOf("public") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) photoUri = u }

    suspend fun doCreate(token: String?) {
        var up: Drive.Uploaded? = null
        try {
            val picked = photoUri
            if (picked != null && token != null) {
                val bytes = withContext(Dispatchers.IO) { ImageUtils.compress(ctx, picked) }
                up = Drive.upload(token, "netscholar_group_${System.currentTimeMillis()}.jpg", "image/jpeg", bytes)
            }
            GroupRepo.create(profile, name.trim(), description.trim(), faculty.trim(), department.trim(), level, visibility, up)
            onCreated()
        } catch (e: Exception) {
            val u = up
            if (u != null && token != null) runCatching { Drive.delete(token, u.id) }
            error = Repo.friendly(e)
        }
        busy = false
    }
    val requestDrive = rememberDriveAccess { token, err ->
        if (token != null) scope.launch { doCreate(token) } else { error = err; busy = false }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Create a study group", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedTextField(name, { name = it.take(80) }, label = { Text("Group name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(description, { description = it.take(500) }, label = { Text("What is this group about?") }, minLines = 3, modifier = Modifier.fillMaxWidth())

        Text("Group photo (optional)", fontWeight = FontWeight.SemiBold)
        Text("Shown as the group's banner. Saved in YOUR Google Drive.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { photoPicker.launch("image/*") }) { Text(if (photoUri == null) "Choose photo" else "Change photo") }
            if (photoUri != null) TextButton(onClick = { photoUri = null }) { Text("Remove") }
        }
        Text("Who can join?", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = visibility == "public", onClick = { visibility = "public" }, label = { Text("Public") })
            FilterChip(selected = visibility == "private", onClick = { visibility = "private" }, label = { Text("Private") })
        }
        Text(
            if (visibility == "public") "Anyone can join instantly. No request needed."
            else "People must send a request. You are the group admin and approve or reject each one. Only members can read the chat.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(faculty, { faculty = it.take(100) }, label = { Text("Faculty") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(department, { department = it.take(100) }, label = { Text("Department") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Level", fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PostRepo.POST_LEVELS.forEach { l -> FilterChip(selected = level == l, onClick = { level = l }, label = { Text(l) }) }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val problem = when {
                    name.trim().length !in 3..80 -> "Group name must be 3-80 characters."
                    description.trim().length !in 3..500 -> "Description must be 3-500 characters."
                    faculty.trim().length !in 2..100 -> "Faculty must be 2-100 characters."
                    department.trim().length !in 2..100 -> "Department must be 2-100 characters."
                    else -> null
                }
                if (problem != null) { error = problem; return@Button }
                error = null
                busy = true
                if (photoUri != null) requestDrive() else scope.launch { doCreate(null) }
            }
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text("Create group")
        }
    }
}

@Composable
internal fun GroupDetail(profile: Profile, group: StudyGroup, isAdmin: Boolean, onChanged: () -> Unit, onDeleted: () -> Unit) {
    val scope = rememberCoroutineScope()
    var member by remember { mutableStateOf<Boolean?>(null) }
    var reqState by remember { mutableStateOf<String?>(null) }
    var count by remember { mutableStateOf(group.memberCount) }
    var messages by remember { mutableStateOf<List<GroupMessage>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showRequests by remember { mutableStateOf(false) }
    var showMembers by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var voiceOpen by remember { mutableStateOf(false) }
    var reportMsg by remember { mutableStateOf<GroupMessage?>(null) }
    val ctx = LocalContext.current
    var photoUrl by remember(group.id) { mutableStateOf(group.photoUrl) }
    var photoBusy by remember { mutableStateOf(false) }
    var pickedPhoto by remember { mutableStateOf<Uri?>(null) }

    suspend fun changePhoto(token: String) {
        val picked = pickedPhoto ?: run { photoBusy = false; return }
        var up: Drive.Uploaded? = null
        try {
            val bytes = withContext(Dispatchers.IO) { ImageUtils.compress(ctx, picked) }
            up = Drive.upload(token, "netscholar_group_${System.currentTimeMillis()}.jpg", "image/jpeg", bytes)
            GroupRepo.setPhoto(group.id, up)
            group.photoDriveFileId?.let { old -> runCatching { Drive.delete(token, old) } }
            photoUrl = Drive.thumbnailUrl(up.id)
            onChanged()
        } catch (e: Exception) {
            val u = up
            if (u != null) runCatching { Drive.delete(token, u.id) }
            error = Repo.friendly(e)
        }
        photoBusy = false
    }
    val photoDrive = rememberDriveAccess { token, err ->
        if (token != null) scope.launch { changePhoto(token) } else { error = err; photoBusy = false }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u ->
        if (u != null) { pickedPhoto = u; photoBusy = true; photoDrive() }
    }

    val isPrivate = group.visibility == "private"
    val isGroupAdmin = group.creatorId == profile.userId   // the creator is the group's admin

    BackHandler(enabled = showRequests) { showRequests = false }

    LaunchedEffect(group.id) {
        try {
            member = GroupRepo.isMember(profile.userId, group.id)
            if (member == false && isPrivate) {
                reqState = GroupRepo.requestState(profile.userId, group.id)
                if (reqState == "approved") {
                    // The admin accepted: join automatically.
                    GroupRepo.join(profile, group.id)
                    member = true; count += 1; reqState = null; onChanged()
                }
            }
        } catch (e: Exception) {
            error = Repo.friendly(e); if (member == null) member = false
        }
    }

    // Realtime only for this open chat (last 50 messages). Super admin can also read groups they are not in.
    LaunchedEffect(member, isAdmin) {
        if (member == true || (member == false && isAdmin)) {
            GroupRepo.observeMessages(group.id)
                .catch { error = Repo.friendly(it) }
                .collect { messages = it }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(16.dp)) {
            photoUrl?.let { QuizHeader(group.name, group.department, it, 140.dp); Spacer(Modifier.height(8.dp)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(group.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                VisibilityPill(group.visibility)
            }
            Text(group.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$count members • admin @${group.creatorUsername}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f)
                )
                if (member == true && !isGroupAdmin) {
                    TextButton(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true
                            try {
                                GroupRepo.leave(profile.userId, group.id)
                                member = false; count = (count - 1).coerceAtLeast(0); messages = emptyList(); reqState = null; onChanged()
                            } catch (e: Exception) { error = Repo.friendly(e) }
                            busy = false
                        }
                    }) { Text("Leave") }
                }
            }
            if (isGroupAdmin || isAdmin) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isGroupAdmin && isPrivate) {
                        OutlinedButton(onClick = { showRequests = !showRequests }) { Text(if (showRequests) "Back to chat" else "Join requests") }
                    }
                    if (isGroupAdmin) OutlinedButton(onClick = { showMembers = !showMembers; showRequests = false }) { Text(if (showMembers) "Back to chat" else "Members") }
                    if (isGroupAdmin) OutlinedButton(enabled = !photoBusy, onClick = { photoPicker.launch("image/*") }) { Text(if (photoBusy) "Uploading..." else "Change group photo") }
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete group", color = MaterialTheme.colorScheme.error) }
                }
            }
            if (member == true) Text("Messages disappear after 24 hours.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (member == true) Text("Tip: hold someone else's message to report it.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        if (showRequests && isGroupAdmin) {
            RequestsPanel(group.id) { _ -> }
        } else if (showMembers && isGroupAdmin) {
            MembersPanel(group, profile, onChanged = { count = (count - 1).coerceAtLeast(0); onChanged() }, onHandedOver = { onDeleted() })
        } else when (member) {
            null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            false -> {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isPrivate) {
                        Text("Join this group to read and send messages.")
                        Button(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true; error = null
                                try { GroupRepo.join(profile, group.id); member = true; count += 1; onChanged() }
                                catch (e: Exception) { error = Repo.friendly(e) }
                                busy = false
                            }
                        }) { Text("Join group") }
                    } else when (reqState) {
                        null -> {
                            Text("This is a private group. Send a request and the group admin will accept or reject it.")
                            Button(enabled = !busy, onClick = {
                                scope.launch {
                                    busy = true; error = null
                                    try { GroupRepo.requestToJoin(profile, group.id); reqState = "pending" }
                                    catch (e: Exception) { error = Repo.friendly(e) }
                                    busy = false
                                }
                            }) { Text("Send join request") }
                        }
                        "pending" -> {
                            Text("Request sent. Waiting for the group admin. Open this group again later: if you are accepted, you join automatically.")
                            OutlinedButton(enabled = !busy, onClick = {
                                scope.launch {
                                    busy = true; error = null
                                    try { GroupRepo.cancelRequest(profile.userId, group.id); reqState = null }
                                    catch (e: Exception) { error = Repo.friendly(e) }
                                    busy = false
                                }
                            }) { Text("Cancel request") }
                        }
                        "rejected" -> Text("The group admin declined your request.", color = MaterialTheme.colorScheme.error)
                        else -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    if (isAdmin) Text("Admin view: you can read this group without joining.", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelMedium)
                }
                if (isAdmin) ChatMessages(messages, profile.userId, Modifier.weight(1f)) { }
            }
            true -> {
                ChatMessages(messages, profile.userId, Modifier.weight(1f)) { reportMsg = it }
                if (voiceOpen) {
                    VoiceComposer(
                        onPublish = { audio, secs -> GroupRepo.sendVoice(profile, group.id, audio, secs) },
                        onClose = { voiceOpen = false }
                    )
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        input, { input = it.take(1000) },
                        placeholder = { Text("Message") },
                        modifier = Modifier.weight(1f), maxLines = 4
                    )
                    TextButton(onClick = { voiceOpen = !voiceOpen }) { Text("Voice") }
                    Button(
                        enabled = !busy && input.trim().isNotEmpty(),
                        onClick = {
                            val text = input.trim()
                            scope.launch {
                                busy = true; error = null
                                try { GroupRepo.send(profile, group.id, text); input = "" }
                                catch (e: Exception) { error = Repo.friendly(e) }
                                busy = false
                            }
                        }
                    ) { Text("Send") }
                }
            }
        }
    }

    reportMsg?.let { m ->
        ReportDialog(
            me = profile, type = "group_message", targetId = m.id, path = "study_groups/${group.id}/messages/${m.id}",
            ownerId = m.senderId, preview = if (m.audioUrl != null) "Voice note" else m.text,
            onDismiss = { reportMsg = null }, onResult = { error = it; reportMsg = null }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this group?") },
            text = { Text("\"${group.name}\" will disappear for everyone. This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try { GroupRepo.deleteGroup(group.id); onDeleted() }
                        catch (e: Exception) { error = Repo.friendly(e) }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ChatMessages(messages: List<GroupMessage>, myId: String, modifier: Modifier, onReport: (GroupMessage) -> Unit) {
    // Chat messages live 24 hours; older ones are hidden here and cleaned up by the database.
    val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
    val visible = messages.filter { (it.createdAtMs == null || it.createdAtMs >= cutoff) && !Blocks.has(it.senderId) }
    // messages are newest-first; reverseLayout puts the newest at the bottom
    LazyColumn(
        modifier.fillMaxWidth(),
        reverseLayout = true,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (visible.isEmpty()) item { Text("No messages in the last 24 hours.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(visible, key = { it.id }) { m ->
            MessageBubble(m, mine = m.senderId == myId, onReport = { if (m.senderId != myId) onReport(m) })
        }
    }
}

@Composable
private fun RequestsPanel(groupId: String, onDecided: (Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    val requests = remember { mutableStateListOf<JoinRequest>() }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(groupId) {
        try { requests.addAll(GroupRepo.pendingRequests(groupId)) } catch (e: Exception) { error = Repo.friendly(e) }
        loading = false
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Join requests", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        if (loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        if (!loading && requests.isEmpty() && error == null) item { Text("No pending requests.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(requests, key = { it.userId }) { r ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(r.photoUrl, r.fullName, 44.dp)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.fullName, fontWeight = FontWeight.Bold)
                        Text("@${r.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = busyId != r.userId, onClick = {
                        scope.launch {
                            busyId = r.userId
                            try { GroupRepo.decide(groupId, r.userId, true); requests.remove(r); onDecided(true) }
                            catch (e: Exception) { error = Repo.friendly(e) }
                            busyId = null
                        }
                    }) { Text("Accept") }
                    OutlinedButton(enabled = busyId != r.userId, onClick = {
                        scope.launch {
                            busyId = r.userId
                            try { GroupRepo.decide(groupId, r.userId, false); requests.remove(r); onDecided(false) }
                            catch (e: Exception) { error = Repo.friendly(e) }
                            busyId = null
                        }
                    }) { Text("Reject") }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(m: GroupMessage, mine: Boolean, onReport: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = onReport),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!mine) {
            Avatar(m.senderPhotoUrl, m.senderName, 28.dp)
            Spacer(Modifier.size(6.dp))
        }
        Column(
            Modifier
                .background(
                    if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            if (!mine) Text("@${m.senderUsername}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
            if (m.audioUrl != null) {
                VoicePlayer(m.audioUrl, m.audioDriveFileId?.let { Drive.viewUrl(it) }, m.audioDurationSec)
            } else {
                Text(m.text)
            }
        }
    }
}
