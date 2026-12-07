@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.activity.compose.BackHandler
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
import com.netscholar.app.data.GroupMessage
import com.netscholar.app.data.GroupRepo
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.StudyGroup
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

@Composable
fun GroupsScreen(profile: Profile) {
    var open by remember { mutableStateOf<StudyGroup?>(null) }
    var creating by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    BackHandler(enabled = open != null || creating) { open = null; creating = false }

    val g = open
    when {
        g != null -> GroupDetail(profile, g, onChanged = { refreshKey++ })
        creating -> CreateGroupScreen(profile, onCreated = { creating = false; refreshKey++ })
        else -> GroupList(profile, refreshKey, onOpen = { open = it }, onCreate = { creating = true })
    }
}

@Composable
private fun GroupList(profile: Profile, refreshKey: Int, onOpen: (StudyGroup) -> Unit, onCreate: () -> Unit) {
    val scope = rememberCoroutineScope()
    val groups = remember { mutableStateListOf<StudyGroup>() }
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
                val page = GroupRepo.fetch(profile.institutionId, if (reset) null else cursor)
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

    LaunchedEffect(refreshKey) { load(true) }

    PullToRefreshBox(isRefreshing = loading, onRefresh = { load(true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Study Groups", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(profile.institutionName, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(onClick = onCreate) { Text("Create") }
                }
            }
            error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
            if (!loading && groups.isEmpty() && error == null) {
                item { Text("No study groups yet at your institution. Create the first one!", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(groups, key = { it.id }) { gr ->
                RoyalCard {
                    Text(gr.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(gr.description, maxLines = 3, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(gr.department, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        Pill(if (gr.level == "All") "All levels" else "Level ${gr.level}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                        Pill("${gr.memberCount} members", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { onOpen(gr) }) { Text(if (gr.id in joined) "Open chat" else "View & join") }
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
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Create a study group", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedTextField(name, { name = it.take(80) }, label = { Text("Group name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(description, { description = it.take(500) }, label = { Text("What is this group about?") }, minLines = 3, modifier = Modifier.fillMaxWidth())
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
                scope.launch {
                    busy = true
                    try {
                        GroupRepo.create(profile, name.trim(), description.trim(), faculty.trim(), department.trim(), level)
                        onCreated()
                    } catch (e: Exception) {
                        error = Repo.friendly(e)
                    }
                    busy = false
                }
            }
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text("Create group")
        }
    }
}

@Composable
private fun GroupDetail(profile: Profile, group: StudyGroup, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var member by remember { mutableStateOf<Boolean?>(null) }
    var count by remember { mutableStateOf(group.memberCount) }
    var messages by remember { mutableStateOf<List<GroupMessage>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(group.id) {
        try { member = GroupRepo.isMember(profile.userId, group.id) }
        catch (e: Exception) { error = Repo.friendly(e); member = false }
    }

    // Realtime only for this open chat (last 50 messages); the listener is removed when the screen closes.
    LaunchedEffect(member) {
        if (member == true) {
            GroupRepo.observeMessages(group.id)
                .catch { error = Repo.friendly(it) }
                .collect { messages = it }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(16.dp)) {
            Text(group.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(group.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$count members • by @${group.creatorUsername}", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (member == true) {
                    TextButton(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true
                            try {
                                GroupRepo.leave(profile.userId, group.id)
                                member = false; count = (count - 1).coerceAtLeast(0); messages = emptyList(); onChanged()
                            } catch (e: Exception) { error = Repo.friendly(e) }
                            busy = false
                        }
                    }) { Text("Leave") }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        when (member) {
            null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            false -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Join this group to read and send messages.")
                Button(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true; error = null
                        try {
                            GroupRepo.join(profile, group.id)
                            member = true; count += 1; onChanged()
                        } catch (e: Exception) { error = Repo.friendly(e) }
                        busy = false
                    }
                }) { Text("Join group") }
            }
            true -> {
                // messages are newest-first; reverseLayout puts the newest at the bottom
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    reverseLayout = true,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (messages.isEmpty()) item { Text("No messages yet. Say hello!", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(messages, key = { it.id }) { m -> MessageBubble(m, mine = m.senderId == profile.userId) }
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        input, { input = it.take(1000) },
                        placeholder = { Text("Message") },
                        modifier = Modifier.weight(1f), maxLines = 4
                    )
                    Spacer(Modifier.size(8.dp))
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
}

@Composable
private fun MessageBubble(m: GroupMessage, mine: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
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
            Text(m.text)
        }
    }
}
