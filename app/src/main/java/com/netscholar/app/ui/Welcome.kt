@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.netscholar.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.netscholar.app.data.Drive
import com.netscholar.app.data.ImageUtils
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.WelcomeComment
import com.netscholar.app.data.WelcomeMember
import com.netscholar.app.data.WelcomePost
import com.netscholar.app.data.WelcomeRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The latest welcome post at the top of the Feed. In an institution's feed it shows only that institution's new members. */
@Composable
fun WelcomeCard(profile: Profile, global: Boolean, onOpen: (WelcomePost) -> Unit) {
    var post by remember(global) { mutableStateOf<WelcomePost?>(null) }
    val inst = if (global) null else profile.institutionId
    LaunchedEffect(global) { post = runCatching { WelcomeRepo.latest(inst) }.getOrNull() }
    val p = post ?: return
    val members = WelcomeRepo.membersFor(p, inst)
    RoyalCard {
        QuizHeader("Welcome!", "${members.size} new member${if (members.size == 1) "" else "s"}", p.bannerUrl, 130.dp)
        Spacer(Modifier.height(8.dp))
        Text(p.message, maxLines = 4)
        Spacer(Modifier.height(8.dp))
        MemberFlow(members.take(12))
        if (members.size > 12) Text("+ ${members.size - 12} more", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Button(onClick = { onOpen(p) }) { Text("Say welcome  (${p.likeCount} likes • ${p.commentCount} comments)") }
    }
}

@Composable
private fun MemberFlow(members: List<WelcomeMember>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        members.forEach { m ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
                Avatar(m.photoUrl, m.name, 44.dp)
                Text(m.name.substringBefore(' '), style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
fun WelcomeDetail(me: Profile, post: WelcomePost, institutionId: String?, isAdmin: Boolean) {
    val scope = rememberCoroutineScope()
    val members = remember(post.id, institutionId) { WelcomeRepo.membersFor(post, institutionId) }
    var likes by remember(post.id) { mutableLongStateOf(post.likeCount) }
    var liked by remember(post.id) { mutableStateOf(false) }
    var commentCount by remember(post.id) { mutableLongStateOf(post.commentCount) }
    val comments = remember(post.id) { mutableStateListOf<WelcomeComment>() }
    var cursor by remember(post.id) { mutableStateOf<DocumentSnapshot?>(null) }
    var end by remember(post.id) { mutableStateOf(false) }
    var text by remember(post.id) { mutableStateOf("") }
    var busy by remember(post.id) { mutableStateOf(false) }
    var error by remember(post.id) { mutableStateOf<String?>(null) }

    fun load(reset: Boolean) {
        scope.launch {
            try {
                val (list, last) = WelcomeRepo.comments(post.id, if (reset) null else cursor)
                if (reset) comments.clear()
                comments.addAll(list); cursor = last ?: cursor; end = list.size < 20
            } catch (e: Exception) { error = Repo.friendly(e) }
        }
    }
    LaunchedEffect(post.id) {
        liked = runCatching { WelcomeRepo.myLike(post.id, me.userId) }.getOrDefault(false)
        load(true)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            RoyalCard {
                QuizHeader("Welcome!", "${members.size} new member${if (members.size == 1) "" else "s"}", post.bannerUrl, 150.dp)
                Spacer(Modifier.height(8.dp))
                Text(post.message)
                Spacer(Modifier.height(8.dp))
                MemberFlow(members)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (liked) OutlinedButton(enabled = !busy, onClick = {
                        scope.launch { busy = true; try { likes = WelcomeRepo.setLike(me, post.id, false); liked = false } catch (e: Exception) { error = Repo.friendly(e) }; busy = false }
                    }) { Text("Liked ✓ $likes") }
                    else Button(enabled = !busy, onClick = {
                        scope.launch { busy = true; try { likes = WelcomeRepo.setLike(me, post.id, true); liked = true } catch (e: Exception) { error = Repo.friendly(e) }; busy = false }
                    }) { Text("Like  $likes") }
                    Text("$commentCount comments", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(text, { text = it.take(500) }, placeholder = { Text("Write a welcome message") }, modifier = Modifier.weight(1f), maxLines = 3)
                Spacer(Modifier.size(8.dp))
                Button(enabled = !busy && text.trim().isNotEmpty(), onClick = {
                    scope.launch {
                        busy = true; error = null
                        try { comments.add(0, WelcomeRepo.addComment(me, post.id, text.trim())); commentCount += 1; text = "" }
                        catch (e: Exception) { error = Repo.friendly(e) }
                        busy = false
                    }
                }) { Text("Send") }
            }
        }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        items(comments, key = { it.id }) { c ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.authorPhotoUrl, c.authorName, 28.dp)
                    Spacer(Modifier.size(8.dp))
                    Text("@${c.authorUsername}", color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (c.authorId == me.userId || isAdmin) TextButton(onClick = {
                        scope.launch {
                            try { WelcomeRepo.deleteComment(post.id, c); comments.remove(c); commentCount = (commentCount - 1).coerceAtLeast(0) }
                            catch (e: Exception) { error = Repo.friendly(e) }
                        }
                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
                Text(c.text)
            }
        }
        item { if (!end && comments.isNotEmpty()) OutlinedButton(onClick = { load(false) }, modifier = Modifier.fillMaxWidth()) { Text("Load more") } }
    }
}

/** Admin tab: when 5 or more new members are waiting, write the post and add a banner; the members fill in by themselves. */
@Composable
fun AdminWelcome() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var since by remember { mutableStateOf<Timestamp?>(null) }
    var count by remember { mutableLongStateOf(0L) }
    var members by remember { mutableStateOf<List<Pair<WelcomeMember, Timestamp>>>(emptyList()) }
    var message by remember { mutableStateOf(WelcomeRepo.DEFAULT_MESSAGE) }
    var banner by remember { mutableStateOf<Uri?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) banner = u }

    fun reload() {
        scope.launch {
            loading = true
            try {
                val s = WelcomeRepo.since(); since = s
                count = WelcomeRepo.countNew(s)
                members = if (count >= WelcomeRepo.MIN_MEMBERS) WelcomeRepo.newMembers(s) else emptyList()
            } catch (e: Exception) { info = Repo.friendly(e) }
            loading = false
        }
    }
    LaunchedEffect(Unit) { reload() }

    suspend fun doPublish(token: String?) {
        var up: Drive.Uploaded? = null
        try {
            val picked = banner
            if (picked != null && token != null) {
                val bytes = withContext(Dispatchers.IO) { ImageUtils.compress(ctx, picked) }
                up = Drive.upload(token, "netscholar_welcome_${System.currentTimeMillis()}.jpg", "image/jpeg", bytes)
            }
            WelcomeRepo.publish(message.trim(), up, members)
            info = "Published! It now shows on the global feed and on each institution's feed."
            banner = null; message = WelcomeRepo.DEFAULT_MESSAGE
            reload()
        } catch (e: Exception) {
            val u = up
            if (u != null && token != null) runCatching { Drive.delete(token, u.id) }
            info = Repo.friendly(e)
        }
        busy = false
    }
    val drive = rememberDriveAccess { token, err -> if (token != null) scope.launch { doPublish(token) } else { info = err; busy = false } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Welcome new members", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "One post welcomes everyone who joined since the last one. The global feed shows all of them; each institution's feed shows only its own members.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        item {
            RoyalCard {
                Text("$count new member${if (count == 1L) "" else "s"} waiting", fontWeight = FontWeight.Bold)
                Text(
                    if (count >= WelcomeRepo.MIN_MEMBERS) "Ready. Up to ${WelcomeRepo.MAX_MEMBERS} are included in one post."
                    else "Waiting for at least ${WelcomeRepo.MIN_MEMBERS}. You will see a notice in the bell when it is ready.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = { reload() }, enabled = !loading) { Text("Refresh") }
            }
        }
        if (members.size >= WelcomeRepo.MIN_MEMBERS) {
            item {
                OutlinedTextField(message, { message = it.take(1000) }, label = { Text("Welcome message") }, minLines = 4, modifier = Modifier.fillMaxWidth())
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { picker.launch("image/*") }) { Text(if (banner == null) "Add banner photo" else "Change banner") }
                    if (banner != null) TextButton(onClick = { banner = null }) { Text("Remove") }
                }
                Text("The banner is saved in YOUR Google Drive.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item { Text("Preview: ${members.size} members will be added automatically", fontWeight = FontWeight.SemiBold) }
            item { MemberFlow(members.take(24).map { it.first }) }
            item {
                Button(enabled = !busy && message.trim().length >= 3, modifier = Modifier.fillMaxWidth(), onClick = {
                    busy = true; info = null
                    if (banner != null) drive() else scope.launch { doPublish(null) }
                }) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("Publish welcome post")
                }
            }
        }
        info?.let { i -> item { Text(i, color = MaterialTheme.colorScheme.tertiary, textAlign = TextAlign.Start) } }
    }
}
