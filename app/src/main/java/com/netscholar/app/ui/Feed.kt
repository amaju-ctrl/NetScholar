@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import com.netscholar.app.data.Drive
import com.netscholar.app.data.Post
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.SavedItem
import com.netscholar.app.ui.theme.Palette
import kotlinx.coroutines.launch

@Composable
fun FeedScreen(profile: Profile, global: Boolean, isAdmin: Boolean) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val posts = remember { mutableStateListOf<Post>() }
    var cursor by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var end by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var toDelete by remember { mutableStateOf<Post?>(null) }

    fun load(reset: Boolean) {
        if (loading && !reset) return
        scope.launch {
            loading = true
            try {
                val page = PostRepo.fetch(if (global) null else profile.institutionId, if (reset) null else cursor)
                if (reset) posts.clear()
                posts.addAll(page.posts)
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

    PullToRefreshBox(isRefreshing = loading, onRefresh = { load(true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                RoyalCard {
                    Text(if (global) "Explore Global" else "My Institution", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (global) "Newest materials from students worldwide. Pull down to refresh." else profile.institutionName,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.tertiary) } }
            if (!loading && posts.isEmpty()) {
                item {
                    Text(
                        "No materials yet. Be the first: tap Create and share a PDF, Word file or link.",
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
                    onDelete = { toDelete = post }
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

    toDelete?.let { post ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this post?") },
            text = { Text("\"${post.title}\" will be removed for everyone. If it is your Drive file, we also try to delete it from your Drive.") },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch {
                        try {
                            var token: String? = null
                            var note = ""
                            if (post.driveFileId != null && post.authorId == profile.userId) {
                                val auth = runCatching { Drive.authorize(ctx) }.getOrNull()
                                token = if (auth != null && !auth.hasResolution()) auth.accessToken else null
                                if (token == null) note = " (the Drive file was not removed)"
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
private fun PostCard(post: Post, canDelete: Boolean, onOpen: () -> Unit, onSave: () -> Unit, onDelete: () -> Unit) {
    RoyalCard {
        Text(post.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(post.courseName, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(post.category, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            Pill(if (post.level == "All") "All levels" else "Level ${post.level}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
            Pill(post.fileFormat, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (post.description.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(post.description, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(post.authorPhotoUrl, post.authorName, 28.dp)
            Spacer(Modifier.size(8.dp))
            Text("@${post.authorUsername}", color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold)
            if (post.authorVerified) { Spacer(Modifier.size(6.dp)); Pill("Verified", Palette.Gold, Palette.Navy) }
            if (post.authorContributor) { Spacer(Modifier.size(6.dp)); Pill("Contributor", Palette.Amber, Palette.Navy) }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onOpen) { Text(if (post.fileFormat == "Link") "Open link" else "Open file") }
            OutlinedButton(onClick = onSave) { Text("Save") }
            if (canDelete) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
