@file:OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.netscholar.app.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.Blocks
import com.netscholar.app.data.Dm
import com.netscholar.app.data.DmMessage
import com.netscholar.app.data.DmRepo
import com.netscholar.app.data.Drive
import com.netscholar.app.data.ImageUtils
import com.netscholar.app.data.People
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SEEN_BLUE = Color(0xFF3B9BFF)
private val FILE_TYPES = arrayOf(
    "application/pdf", "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.ms-powerpoint",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.ms-excel",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "text/plain"
)

private fun leftText(expiresAtMs: Long, now: Long): String {
    val mins = (expiresAtMs - now) / 60_000
    return when {
        mins <= 0 -> "Expired"
        mins < 60 -> "Expires in ${mins}m"
        else -> "Expires in ${mins / 60}h ${mins % 60}m"
    }
}

@Composable
fun MessagesScreen(me: Profile, openUserId: String?, onConsumed: () -> Unit) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<Dm?>(null) }
    val chats = remember { mutableStateListOf<Dm>() }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    fun loadChats() {
        if (loading) return
        scope.launch {
            loading = true
            try {
                val list = DmRepo.myChats(me.userId).filter { !Blocks.has(it.otherId(me.userId)) }
                chats.clear(); chats.addAll(list)
                now = System.currentTimeMillis()
                error = null
            } catch (e: Exception) { error = Repo.friendly(e) }
            loading = false
        }
    }

    LaunchedEffect(Unit) { loadChats() }

    // Coming from someone's profile: open (or create) the chat with them.
    LaunchedEffect(openUserId) {
        if (openUserId != null) {
            try {
                val other = People.profile(openUserId) ?: throw IllegalStateException("That person's profile is no longer available.")
                open = DmRepo.openWith(me, other)
            } catch (e: Exception) { error = Repo.friendly(e) }
            onConsumed()
        }
    }

    BackHandler(enabled = open != null) { open = null; loadChats() }

    val current = open
    if (current != null) {
        DmChatScreen(me, current)
        return
    }

    PullToRefreshBox(isRefreshing = loading, onRefresh = { loadChats() }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                RoyalCard {
                    Text("Private messages", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Chats disappear after 24 hours. You can extend a chat once, by 1 more day. Start a chat from anyone's profile with the Message button.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
            if (!loading && chats.isEmpty() && error == null) {
                item { Text("No active chats. Open a profile and tap Message.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(chats, key = { it.id }) { c ->
                RoyalCard(Modifier.clickable { open = c }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(c.otherPhoto(me.userId), c.otherName(me.userId), 48.dp)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.otherName(me.userId), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (c.lastText.isBlank()) "No messages yet" else c.lastText,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.size(8.dp))
                        Text(leftText(c.expiresAtMs, now), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                }
            }
        }
    }
}

private class Pending(val kind: String, val uri: Uri, val name: String, val mime: String)

@Composable
private fun DmChatScreen(me: Profile, seed: Dm) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var live by remember(seed.id) { mutableStateOf(seed) }
    var messages by remember(seed.id) { mutableStateOf<List<DmMessage>>(emptyList()) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var input by remember(seed.id) { mutableStateOf("") }
    var error by remember(seed.id) { mutableStateOf<String?>(null) }
    var busy by remember(seed.id) { mutableStateOf(false) }
    var status by remember(seed.id) { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var voiceOpen by remember { mutableStateOf(false) }
    var pending by remember(seed.id) { mutableStateOf<Pending?>(null) }
    var zoom by remember { mutableStateOf<String?>(null) }
    var reportMsg by remember { mutableStateOf<DmMessage?>(null) }
    var blockedNow by remember(seed.id) { mutableStateOf(Blocks.has(seed.otherId(me.userId))) }
    var lastMarked by remember(seed.id) { mutableLongStateOf(0L) }

    val expired = live.expiresAtMs <= now

    LaunchedEffect(seed.id) {
        DmRepo.observeChat(seed.id).catch { error = Repo.friendly(it) }.collect { if (it != null) live = it }
    }
    LaunchedEffect(live.sessionId) {
        messages = emptyList()
        DmRepo.observeMessages(live.id, live.sessionId).catch { error = Repo.friendly(it) }.collect { messages = it }
    }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }

    // Blue ticks: tell the other person we have seen their newest message (one small write).
    LaunchedEffect(messages, live.sessionId) {
        val newest = messages.firstOrNull { it.senderId != me.userId }?.createdAtMs
        if (newest != null && !expired && newest > live.myLastReadMs(me.userId) && newest > lastMarked) {
            lastMarked = newest
            runCatching { DmRepo.markRead(me, live) }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) pending = Pending("image", uri, "Photo", "image/jpeg")
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val mime = ctx.contentResolver.getType(uri).orEmpty()
            var name = "file"
            var size = 0L
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0) name = c.getString(n).orEmpty().ifBlank { "file" }
                    if (s >= 0) size = c.getLong(s)
                }
            }
            if (size > Drive.MAX_BYTES) error = "That file is larger than 15 MB."
            else pending = Pending("file", uri, name, mime.ifBlank { "application/octet-stream" })
        }
    }

    suspend fun sendPending(token: String) {
        val p = pending ?: return
        var uploaded: Drive.Uploaded? = null
        try {
            if (p.kind == "image") {
                status = "Compressing photo..."
                val bytes = withContext(Dispatchers.IO) { ImageUtils.compress(ctx, p.uri) }
                status = "Uploading to your Google Drive..."
                uploaded = Drive.upload(token, "netscholar_${System.currentTimeMillis()}.jpg", "image/jpeg", bytes)
                DmRepo.sendImage(me, live, uploaded)
            } else {
                status = "Uploading to your Google Drive..."
                val bytes = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(p.uri)!!.use { it.readBytes() } }
                uploaded = Drive.upload(token, p.name, p.mime, bytes)
                DmRepo.sendFile(me, live, uploaded, p.name, p.mime)
            }
            pending = null
        } catch (e: Exception) {
            uploaded?.let { runCatching { Drive.delete(token, it.id) } }
            error = Repo.friendly(e)
        }
        busy = false
        status = null
    }

    val requestDrive = rememberDriveAccess { token, err ->
        if (token != null) scope.launch { sendPending(token) } else { error = err; busy = false; status = null }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(live.otherPhoto(me.userId), live.otherName(me.userId), 44.dp)
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(live.otherName(me.userId), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("@${live.otherUsername(me.userId)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!blockedNow) TextButton(onClick = {
                    scope.launch {
                        try {
                            val t = com.netscholar.app.data.People.profile(live.otherId(me.userId))
                            if (t != null) { Blocks.block(me, t); blockedNow = true; error = "Blocked. You will not see their messages." }
                        } catch (e: Exception) { error = Repo.friendly(e) }
                    }
                }) { Text("Block", color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    leftText(live.expiresAtMs, now),
                    color = if (expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
                )
                if (!expired) {
                    if (!live.extended) {
                        OutlinedButton(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true; error = null
                                try { DmRepo.extend(live) } catch (e: Exception) { error = Repo.friendly(e) }
                                busy = false
                            }
                        }) { Text("Extend 1 day") }
                    } else {
                        Text("Final day (extended)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        // newest first; reverseLayout puts the newest at the bottom
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (messages.isEmpty()) item { Text("No messages yet. Say hello!", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(messages.filter { !Blocks.has(it.senderId) }, key = { it.id }) { m ->
                val mine = m.senderId == me.userId
                val seen = mine && m.createdAtMs != null && m.createdAtMs <= live.otherLastReadMs(me.userId)
                DmBubble(m, mine, seen, onZoom = { zoom = it }, onReport = { if (!mine) reportMsg = m })
            }
        }

        if (expired) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This chat has expired and its messages are gone. You can start a new one.")
                Button(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true; error = null
                        try { live = DmRepo.restart(me, live); now = System.currentTimeMillis() }
                        catch (e: Exception) { error = Repo.friendly(e) }
                        busy = false
                    }
                }) { Text("Start a new chat") }
            }
        } else {
            pending?.let { p ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${if (p.kind == "image") "Photo" else "File"} ready: ${p.name}",
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    TextButton(enabled = !busy, onClick = { pending = null }) { Text("Cancel") }
                    Button(enabled = !busy, onClick = {
                        busy = true; error = null; status = "Asking for Google Drive access..."; requestDrive()
                    }) { Text("Send") }
                }
            }
            status?.let { Text(it, Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            if (voiceOpen) {
                VoiceComposer(
                    onPublish = { audio, secs -> DmRepo.sendVoice(me, live, audio, secs) },
                    onClose = { voiceOpen = false }
                )
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton(onClick = { menuOpen = true }) { Text("Attach") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Photo") }, onClick = { menuOpen = false; photoPicker.launch("image/*") })
                        DropdownMenuItem(text = { Text("File (PDF, Word, ...)") }, onClick = { menuOpen = false; filePicker.launch(FILE_TYPES) })
                        DropdownMenuItem(text = { Text("Voice note") }, onClick = { menuOpen = false; voiceOpen = true })
                    }
                }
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
                            try { DmRepo.sendText(me, live, text); input = "" }
                            catch (e: Exception) { error = Repo.friendly(e) }
                            busy = false
                        }
                    }
                ) { Text("Send") }
            }
        }
    }

    zoom?.let { ZoomImageDialog(it) { zoom = null } }
    reportMsg?.let { m ->
        ReportDialog(
            me = me, type = "dm_message", targetId = m.id, path = "dms/${live.id}/dm_messages/${m.id}", ownerId = m.senderId,
            preview = if (m.type == "text") m.text else "(${m.type})",
            onDismiss = { reportMsg = null }, onResult = { error = it; reportMsg = null }
        )
    }
}

@Composable
private fun DmBubble(m: DmMessage, mine: Boolean, seen: Boolean, onZoom: (String) -> Unit, onReport: () -> Unit) {
    val uri = LocalUriHandler.current
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = {}, onLongClick = onReport), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Column(
            Modifier
                .widthIn(max = 300.dp)
                .background(
                    if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            when (m.type) {
                "image" -> if (m.imageUrl != null) PostImage(m.imageUrl) { onZoom(m.imageUrl) } else Text("Photo")
                "file" -> {
                    Text(m.fileName ?: "File", fontWeight = FontWeight.SemiBold)
                    if (m.fileUrl != null) TextButton(onClick = { runCatching { uri.openUri(m.fileUrl) } }) { Text("Open file") }
                }
                "voice" -> if (m.audioUrl != null) VoicePlayer(m.audioUrl, m.audioDriveFileId?.let { Drive.viewUrl(it) }, m.audioDurationSec) else Text("Voice note")
                else -> {
                    Text(m.text)
                    val link = Regex("https?://\\S+").find(m.text)?.value
                    if (link != null) TextButton(onClick = { runCatching { uri.openUri(link) } }) { Text("Open link") }
                }
            }
            if (mine) {
                Text(
                    when {
                        m.createdAtMs == null -> "sending..."
                        seen -> "✓✓ Seen"
                        else -> "✓ Sent"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (seen) SEEN_BLUE else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (seen) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}
