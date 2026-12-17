@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.AccessRepo
import com.netscholar.app.data.AccessRequest
import com.netscholar.app.data.Drive
import com.netscholar.app.data.Post
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import kotlinx.coroutines.launch

/**
 * Open / locked files. The owner can lock an uploaded file (its public Drive link is switched off) and open it again
 * any time. Everyone else sees a lock and can request access; the owner approves and Drive adds that person.
 */
@Composable
fun FileAccessSection(me: Profile, post: Post, isAuthor: Boolean, onPostChanged: (Post) -> Unit) {
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val isDriveFile = post.driveFileId != null
    var myStatus by remember(post.id, post.locked) { mutableStateOf<String?>(null) }
    var pending by remember(post.id, post.locked) { mutableStateOf<List<AccessRequest>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var driveAction by remember { mutableStateOf<(suspend (String) -> Unit)?>(null) }

    LaunchedEffect(post.id, post.locked) {
        try {
            if (post.locked && !isAuthor) myStatus = AccessRepo.myStatus(post.id, me.userId)
            if (post.locked && isAuthor) pending = AccessRepo.pending(post.id)
        } catch (e: Exception) { message = Repo.friendly(e) }
    }

    val drive = rememberDriveAccess { token, err ->
        if (token != null) scope.launch {
            try { driveAction?.invoke(token) } catch (e: Exception) { message = Repo.friendly(e) }
            busy = false
        } else { message = err; busy = false }
    }

    val canOpen = post.fileUrl.isNotBlank() && (!post.locked || isAuthor || myStatus == "approved")
    if (canOpen) {
        Spacer(Modifier.height(8.dp))
        Button(onClick = { runCatching { uri.openUri(post.fileUrl) } }) { Text(if (post.fileFormat == "Link") "Open link" else "Open file") }
    }

    if (post.locked && !canOpen) {
        Spacer(Modifier.height(8.dp))
        Text("🔒 This file is locked by its owner.", fontWeight = FontWeight.SemiBold)
        when (myStatus) {
            "pending" -> Text("Request sent. Open this post again later to see if the owner approved.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            "rejected" -> Text("The owner did not approve your request.", color = MaterialTheme.colorScheme.error)
            else -> OutlinedButton(enabled = !busy, onClick = {
                val email = Repo.auth.currentUser?.email.orEmpty()
                if (email.isBlank()) { message = "Your Google account has no email, so access cannot be granted."; return@OutlinedButton }
                scope.launch {
                    busy = true
                    try { AccessRepo.request(me, post.id, email); myStatus = "pending"; message = "Request sent to the owner." }
                    catch (e: Exception) { message = Repo.friendly(e) }
                    busy = false
                }
            }) { Text("Request access") }
        }
    }

    if (isAuthor && isDriveFile) {
        Spacer(Modifier.height(8.dp))
        OutlinedButton(enabled = !busy, onClick = {
            busy = true; message = null
            val lockNow = !post.locked
            driveAction = { token ->
                Drive.setAnyoneAccess(token, post.driveFileId!!, open = !lockNow)
                PostRepo.setLocked(post.id, lockNow)
                onPostChanged(post.copy(locked = lockNow))
                message = if (lockNow) "Locked. Only people you approve can open it." else "Open again. Anyone with the post can open it."
            }
            drive()
        }) { Text(if (post.locked) "Open this file to everyone" else "Lock this file") }
    }

    if (isAuthor && post.locked && pending.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text("Access requests", fontWeight = FontWeight.Bold)
        pending.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.fullName, fontWeight = FontWeight.SemiBold)
                    Text("@${r.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(enabled = !busy, onClick = {
                    busy = true; message = null
                    driveAction = { token ->
                        Drive.grantUser(token, post.driveFileId!!, r.email)
                        AccessRepo.decide(post.id, r, true)
                        pending = pending.filter { it.userId != r.userId }
                        message = "@${r.username} can now open the file."
                    }
                    drive()
                }) { Text("Approve") }
                TextButton(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        try { AccessRepo.decide(post.id, r, false); pending = pending.filter { it.userId != r.userId } }
                        catch (e: Exception) { message = Repo.friendly(e) }
                        busy = false
                    }
                }) { Text("Reject") }
            }
        }
    }
    message?.let { Text(it, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall) }
}
