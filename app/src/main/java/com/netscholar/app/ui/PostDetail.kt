@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.google.firebase.firestore.DocumentSnapshot
import com.netscholar.app.data.Blocks
import com.netscholar.app.data.Comment
import com.netscholar.app.data.CommentRepo
import com.netscholar.app.data.Drive
import com.netscholar.app.data.ImageUtils
import com.netscholar.app.data.Post
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Five stars; tap to rate when [onPick] is given. Gold when value reaches that star. */
@Composable
fun StarRow(value: Double, size: Dp = 20.dp, onPick: ((Int) -> Unit)? = null) {
    Row {
        (1..5).forEach { i ->
            val base = Modifier.size(size)
            Icon(
                Icons.Filled.Star,
                contentDescription = "$i stars",
                tint = if (value >= i - 0.5) Palette.Gold else MaterialTheme.colorScheme.outline,
                modifier = if (onPick != null) base.clickable { onPick(i) } else base
            )
        }
    }
}

/** Image from the poster's Drive. Shows a friendly note if the file was removed. Tap to zoom. */
@Composable
fun PostImage(url: String, onClick: () -> Unit) {
    var failed by remember(url) { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 260.dp)
            .clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (failed) {
            Text("Image unavailable (the owner may have removed it)", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            AsyncImage(
                model = url, contentDescription = "Attached image", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp), onError = { failed = true }
            )
        }
    }
}

@Composable
fun ZoomImageDialog(url: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = if (scale > 1f) offset + pan else Offset.Zero
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = url, contentDescription = "Full image", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().transformable(state).graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                }
            )
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                Text("Close", color = Color.White)
            }
        }
    }
}

@Composable
fun PostDetailScreen(
    me: Profile,
    post: Post,
    isAdmin: Boolean,
    onPostChanged: (Post) -> Unit,
    onOpenUser: (String) -> Unit
) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    var current by remember(post.id) { mutableStateOf(post) }
    var myRating by remember(post.id) { mutableStateOf<Int?>(null) }
    var rateBusy by remember(post.id) { mutableStateOf(false) }
    val comments = remember(post.id) { mutableStateListOf<Comment>() }
    var cursor by remember(post.id) { mutableStateOf<DocumentSnapshot?>(null) }
    var end by remember(post.id) { mutableStateOf(false) }
    var loading by remember(post.id) { mutableStateOf(false) }
    var error by remember(post.id) { mutableStateOf<String?>(null) }
    var zoom by remember { mutableStateOf<String?>(null) }
    var reportPost by remember(post.id) { mutableStateOf(false) }
    var editing by remember(post.id) { mutableStateOf(false) }
    var reportComment by remember(post.id) { mutableStateOf<Comment?>(null) }

    var text by remember(post.id) { mutableStateOf("") }
    var imageUri by remember(post.id) { mutableStateOf<Uri?>(null) }
    var sending by remember(post.id) { mutableStateOf(false) }
    var status by remember(post.id) { mutableStateOf<String?>(null) }

    val isAuthor = current.authorId == me.userId

    fun loadComments(reset: Boolean) {
        if (loading) return
        scope.launch {
            loading = true
            try {
                val page = CommentRepo.fetch(post.id, if (reset) null else cursor)
                if (reset) comments.clear()
                comments.addAll(page.comments.filter { !Blocks.has(it.authorId) })
                cursor = page.cursor ?: cursor
                end = page.end
            } catch (e: Exception) { error = Repo.friendly(e) }
            loading = false
        }
    }

    LaunchedEffect(post.id) {
        if (!isAuthor) myRating = runCatching { PostRepo.myRating(me.userId, post.id) }.getOrNull()
        loadComments(true)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) imageUri = u }

    suspend fun doSend(token: String?) {
        var uploaded: Drive.Uploaded? = null
        try {
            if (imageUri != null && token != null) {
                status = "Compressing image..."
                val bytes = withContext(Dispatchers.IO) { ImageUtils.compress(ctx, imageUri!!) }
                status = "Uploading to your Google Drive..."
                uploaded = Drive.upload(token, "netscholar_${System.currentTimeMillis()}.jpg", "image/jpeg", bytes)
            }
            status = "Posting..."
            val c = CommentRepo.add(me, post.id, text.trim(), uploaded)
            comments.add(0, c)
            current = current.copy(commentCount = current.commentCount + 1)
            onPostChanged(current)
            text = ""; imageUri = null
        } catch (e: Exception) {
            if (uploaded != null && token != null) runCatching { Drive.delete(token, uploaded.id) }
            error = Repo.friendly(e)
        }
        sending = false
        status = null
    }

    val requestDrive = rememberDriveAccess { token, err ->
        if (token != null) scope.launch { doSend(token) } else { error = err; sending = false; status = null }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                RoyalCard {
                    if (current.bg > 0) ColoredPanel(current.bg, current.title, current.description.takeIf { it.isNotBlank() })
                    else Text(current.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(current.courseName, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(if (current.postType == "QUESTION") "Question" else current.category, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                        Pill(if (current.level == "All") "All levels" else "Level ${current.level}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (current.description.isNotBlank() && current.bg == 0) { Spacer(Modifier.height(8.dp)); Text(current.description) }
                    current.imageUrl?.let { u -> Spacer(Modifier.height(8.dp)); PostImage(u) { zoom = u } }
                    current.code?.let { c -> Spacer(Modifier.height(8.dp)); CodeBlock(c, current.codeLang ?: "Other") }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.clickable { onOpenUser(current.authorId) }, verticalAlignment = Alignment.CenterVertically) {
                        Avatar(current.authorPhotoUrl, current.authorName, 28.dp)
                        Spacer(Modifier.size(8.dp))
                        Text("@${current.authorUsername}", color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold)
                    }
                    FileAccessSection(me, current, isAuthor) { np -> current = np; onPostChanged(np) }
                    if (!isAuthor) TextButton(onClick = { reportPost = true }) { Text("Report this post") }
                    if (isAuthor) TextButton(onClick = { editing = true }) { Text("Edit post") }
                }
            }
            if (current.pollOptions != null) item { PollSection(me, current, isAuthor) }
            item {
                RoyalCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StarRow(current.averageRating)
                        Spacer(Modifier.size(8.dp))
                        Text(
                            if (current.ratingCount == 0L) "No ratings yet" else "${"%.1f".format(current.averageRating)} (${current.ratingCount})",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!isAuthor) {
                        Spacer(Modifier.height(8.dp))
                        Text(if (myRating == null) "Rate this post" else "Your rating (tap to change)", fontWeight = FontWeight.SemiBold)
                        StarRow(
                            value = (myRating ?: 0).toDouble(), size = 32.dp,
                            onPick = { stars ->
                                if (!rateBusy) scope.launch {
                                    rateBusy = true; error = null
                                    try {
                                        val np = PostRepo.rate(me, current, stars)
                                        current = np; myRating = stars; onPostChanged(np)
                                    } catch (e: Exception) { error = Repo.friendly(e) }
                                    rateBusy = false
                                }
                            }
                        )
                    } else {
                        Text("You can't rate your own post.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
            item { Text("Comments (${current.commentCount})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            if (!loading && comments.isEmpty()) item { Text("No comments yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(comments, key = { it.id }) { c ->
                RoyalCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clickable { onOpenUser(c.authorId) }, verticalAlignment = Alignment.CenterVertically) {
                            Avatar(c.authorPhotoUrl, c.authorName, 28.dp)
                            Spacer(Modifier.size(8.dp))
                            Text("@${c.authorUsername}", color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold)
                            if (c.authorVerified) { Spacer(Modifier.size(6.dp)); VerifiedBadge(16.dp) }
                        }
                        if (c.authorId != me.userId) TextButton(onClick = { reportComment = c }) { Text("Report") }
                        if (c.authorId == me.userId || isAdmin) {
                            TextButton(onClick = {
                                scope.launch {
                                    try {
                                        var token: String? = null
                                        if (c.imageDriveFileId != null && c.authorId == me.userId) {
                                            val a = runCatching { Drive.authorize(ctx) }.getOrNull()
                                            token = if (a != null && !a.hasResolution()) a.accessToken else null
                                        }
                                        CommentRepo.delete(post.id, c, token)
                                        comments.remove(c)
                                        current = current.copy(commentCount = (current.commentCount - 1).coerceAtLeast(0))
                                        onPostChanged(current)
                                    } catch (e: Exception) { error = Repo.friendly(e) }
                                }
                            }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(c.text)
                    c.imageUrl?.let { u -> Spacer(Modifier.height(8.dp)); PostImage(u) { zoom = u } }
                }
            }
            item {
                if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                else if (!end && comments.isNotEmpty()) OutlinedButton(onClick = { loadComments(false) }, modifier = Modifier.fillMaxWidth()) { Text("Load more comments") }
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (imageUri != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Photo attached", color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.weight(1f))
                    TextButton(onClick = { imageUri = null }, enabled = !sending) { Text("Remove") }
                }
            }
            status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    text, { text = it.take(1000) }, placeholder = { Text("Write a comment") },
                    modifier = Modifier.weight(1f), maxLines = 4
                )
                TextButton(onClick = { picker.launch("image/*") }, enabled = !sending) { Text("Photo") }
                Button(
                    enabled = !sending && text.trim().isNotEmpty(),
                    onClick = {
                        sending = true; error = null
                        if (imageUri != null) { status = "Asking for Google Drive access..."; requestDrive() }
                        else scope.launch { doSend(null) }
                    }
                ) { Text("Send") }
            }
        }
    }

    zoom?.let { ZoomImageDialog(it) { zoom = null } }
    if (editing) EditPostDialog(current, onDismiss = { editing = false }) { np -> current = np; onPostChanged(np); editing = false }
    if (reportPost) {
        ReportDialog(
            me = me, type = "post", targetId = current.id, path = "posts/${current.id}", ownerId = current.authorId, preview = current.title,
            onDismiss = { reportPost = false }, onResult = { error = it; reportPost = false }
        )
    }
    reportComment?.let { c ->
        ReportDialog(
            me = me, type = "comment", targetId = c.id, path = "posts/${post.id}/comments/${c.id}", ownerId = c.authorId, preview = c.text,
            onDismiss = { reportComment = null }, onResult = { error = it; reportComment = null }
        )
    }
}
