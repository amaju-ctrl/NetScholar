@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.DocumentSnapshot
import com.netscholar.app.data.Blocks
import com.netscholar.app.data.Drive
import com.netscholar.app.data.Post
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.SavedItem
import com.netscholar.app.data.WelcomePost
import com.netscholar.app.ui.theme.Palette
import kotlinx.coroutines.launch

@Composable
fun FeedScreen(profile: Profile, global: Boolean, isAdmin: Boolean, onOpenUser: (String) -> Unit, onOpenEvents: () -> Unit) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val posts = remember { mutableStateListOf<Post>() }
    var cursor by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var end by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var toDelete by remember { mutableStateOf<Post?>(null) }
    var detail by remember { mutableStateOf<Post?>(null) }
    var zoom by remember { mutableStateOf<String?>(null) }
    var reportTarget by remember { mutableStateOf<Post?>(null) }
    var welcomeOpen by remember { mutableStateOf<WelcomePost?>(null) }

    fun load(reset: Boolean) {
        if (loading && !reset) return
        scope.launch {
            loading = true
            try {
                val page = PostRepo.fetch(if (global) null else profile.institutionId, if (reset) null else cursor)
                if (reset) posts.clear()
                posts.addAll(page.posts.filter { !Blocks.has(it.authorId) })
                cursor = page.cursor ?: cursor
                end = page.end
            } catch (e: Exception) {
                message = Repo.friendly(e)
            }
            loading = false
        }
    }

    // Loaded once per scope (My Institution / Global) and on pull-to-refresh. No live listeners, to save quota.
    LaunchedEffect(global) { load(true) }
    BackHandler(enabled = detail != null) { detail = null }
    BackHandler(enabled = welcomeOpen != null) { welcomeOpen = null }

    val open = detail
    if (open != null) {
        PostDetailScreen(
            me = profile, post = open, isAdmin = isAdmin, onOpenUser = onOpenUser,
            onPostChanged = { np ->
                val i = posts.indexOfFirst { it.id == np.id }
                if (i >= 0) posts[i] = np
            }
        )
        return
    }

    val wo = welcomeOpen
    if (wo != null) {
        WelcomeDetail(profile, wo, if (global) null else profile.institutionId, isAdmin)
        return
    }

    PullToRefreshBox(isRefreshing = loading, onRefresh = { load(true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                RoyalCard {
                    Text(if (global) "Explore Global" else "My Institution", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (global) "Newest posts from students worldwide. Pull down to refresh." else profile.institutionName,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item { WelcomeCard(profile, global) { welcomeOpen = it } }
            item { EventsStrip(profile, global, onOpenEvents) }
            message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.tertiary) } }
            if (!loading && posts.isEmpty()) {
                item {
                    Text(
                        "Nothing here yet. Tap Create to share a material or ask a question.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(posts, key = { it.id }) { post ->
                PostCard(
                    post = post,
                    canDelete = isAdmin || post.authorId == profile.userId,
                    onOpen = { runCatching { uri.openUri(post.fileUrl) } },
                    onSave = {
                        scope.launch {
                            message = try { PostRepo.save(profile.userId, post); "Saved to your bookmarks." }
                            catch (e: Exception) { Repo.friendly(e) }
                        }
                    },
                    onDelete = { toDelete = post },
                    onAuthor = { onOpenUser(post.authorId) },
                    onDetail = { detail = post },
                    onImage = { zoom = it },
                    onReport = if (post.authorId != profile.userId) { { reportTarget = post } } else null
                )
            }
            item {
                if (loading && posts.isNotEmpty()) {
                    CircularProgressIndicator(Modifier.padding(8.dp).size(24.dp), strokeWidth = 2.dp)
                } else if (!end && posts.isNotEmpty()) {
                    OutlinedButton(onClick = { load(false) }, modifier = Modifier.fillMaxWidth()) { Text("Load more") }
                }
            }
        }
    }

    zoom?.let { ZoomImageDialog(it) { zoom = null } }
    reportTarget?.let { p ->
        ReportDialog(
            me = profile, type = "post", targetId = p.id, path = "posts/${p.id}", ownerId = p.authorId, preview = p.title,
            onDismiss = { reportTarget = null }, onResult = { message = it; reportTarget = null }
        )
    }

    toDelete?.let { post ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this post?") },
            text = { Text("\"${post.title}\" will be removed for everyone. If the files are yours, we also try to delete them from your Drive.") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch {
                        try {
                            var token: String? = null
                            var note = ""
                            val hasDrive = post.driveFileId != null || post.imageDriveFileId != null
                            if (hasDrive && post.authorId == profile.userId) {
                                val auth = runCatching { Drive.authorize(ctx) }.getOrNull()
                                token = if (auth != null && !auth.hasResolution()) auth.accessToken else null
                                if (token == null) note = " (the Drive files were not removed)"
                            }
                            PostRepo.delete(post, token)
                            posts.remove(post)
                            message = "Post deleted$note."
                        } catch (e: Exception) {
                            message = Repo.friendly(e)
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PostCard(
    post: Post, canDelete: Boolean,
    onOpen: () -> Unit, onSave: () -> Unit, onDelete: () -> Unit,
    onAuthor: () -> Unit, onDetail: () -> Unit, onImage: (String) -> Unit, onReport: (() -> Unit)?
) {
    val isQuestion = post.postType == "QUESTION"
    RoyalCard {
        if (post.bg > 0) ColoredPanel(post.bg, post.title, post.description.takeIf { it.isNotBlank() }, Modifier.clickable(onClick = onDetail))
        else Text(post.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onDetail))
        Text(post.courseName, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (isQuestion) "Question" else post.category, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            Pill(if (post.level == "All") "All levels" else "Level ${post.level}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
            if (post.pollOptions != null) Pill("CBT poll", Palette.Gold, Palette.Navy)
            if (post.locked) Pill("🔒 Locked", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
            if (!isQuestion) Pill(post.fileFormat, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (post.description.isNotBlank() && post.bg == 0) {
            Spacer(Modifier.height(8.dp))
            Text(post.description, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        post.imageUrl?.let { u -> Spacer(Modifier.height(8.dp)); PostImage(u) { onImage(u) } }
        post.code?.let { c -> Spacer(Modifier.height(8.dp)); CodeBlock(c, post.codeLang ?: "Other", maxLines = 10, modifier = Modifier.clickable(onClick = onDetail)) }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.clickable(onClick = onAuthor), verticalAlignment = Alignment.CenterVertically) {
            Avatar(post.authorPhotoUrl, post.authorName, 28.dp)
            Spacer(Modifier.size(8.dp))
            Text("@${post.authorUsername}", color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold)
            if (post.authorVerified) { Spacer(Modifier.size(6.dp)); VerifiedBadge(16.dp) }
            if (post.authorContributor) { Spacer(Modifier.size(6.dp)); ContributorBadge(16.dp) }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StarRow(post.averageRating, size = 16.dp)
            Spacer(Modifier.size(6.dp))
            Text(
                if (post.ratingCount == 0L) "No ratings" else "${"%.1f".format(post.averageRating)} (${post.ratingCount})",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onDetail) { Text(if (isQuestion) "Answer / ${post.commentCount}" else "Rate & discuss (${post.commentCount})") }
            if (post.fileUrl.isNotBlank() && (!post.locked || canDelete)) {
                OutlinedButton(onClick = onOpen) { Text(if (post.fileFormat == "Link") "Open link" else "Open file") }
                OutlinedButton(onClick = onSave) { Text("Save") }
            }
            if (canDelete) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            if (onReport != null) TextButton(onClick = onReport) { Text("Report") }
        }
    }
}

@Composable
fun SavedScreen(profile: Profile) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<SavedItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        try { items = PostRepo.saved(profile.userId) } catch (e: Exception) { error = Repo.friendly(e) }
        loading = false
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (loading) item { CircularProgressIndicator() }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        if (!loading && items.isEmpty() && error == null) {
            item { Text("Nothing saved yet. Tap Save on a material in the Feed.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(items, key = { it.id }) { s ->
            RoyalCard {
                Text(s.title, fontWeight = FontWeight.Bold)
                Text("${s.courseName} • ${s.fileFormat}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { runCatching { uri.openUri(s.fileUrl) } }) { Text("Open") }
                    TextButton(onClick = {
                        scope.launch {
                            try { PostRepo.unsave(profile.userId, s.id); items = items.filter { it.id != s.id } }
                            catch (e: Exception) { error = Repo.friendly(e) }
                        }
                    }) { Text("Remove") }
                }
            }
        }
    }
}
