@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import android.app.Activity
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.Identity
import com.netscholar.app.data.Drive
import com.netscholar.app.data.NewPost
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val MIME_PDF = "application/pdf"
private val MIME_DOC = "application/msword"
private val MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

@Composable
fun CreateScreen(profile: Profile) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(0) }
    var isFile by remember { mutableStateOf(true) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedName by remember { mutableStateOf("") }
    var pickedMime by remember { mutableStateOf("") }
    var pickedSize by remember { mutableStateOf(0L) }
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var course by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var level by remember { mutableStateOf(if (profile.level in PostRepo.POST_LEVELS) profile.level else "All") }
    var category by remember { mutableStateOf(PostRepo.CATEGORIES.first()) }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var success by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun reset() {
        step = 0; pickedUri = null; pickedName = ""; pickedMime = ""; pickedSize = 0L
        url = ""; title = ""; course = ""; description = ""; error = null; status = null
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            pickedUri = uri
            pickedMime = ctx.contentResolver.getType(uri).orEmpty()
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0) pickedName = c.getString(n).orEmpty()
                    if (s >= 0) pickedSize = c.getLong(s)
                }
            }
            if (pickedName.isBlank()) pickedName = "document"
        }
    }

    fun validate(s: Int): String? = when (s) {
        0 -> when {
            isFile && pickedUri == null -> "Choose a PDF or Word file."
            isFile && pickedMime !in listOf(MIME_PDF, MIME_DOC, MIME_DOCX) -> "Only PDF and Word files are supported."
            isFile && pickedSize > Drive.MAX_BYTES -> "That file is larger than 15 MB."
            !isFile && !Regex("^https?://\\S{4,}$").matches(url.trim()) -> "Enter a valid link starting with http:// or https://"
            !isFile && url.trim().length > 2000 -> "That link is too long."
            else -> null
        }
        1 -> when {
            title.trim().length !in 3..160 -> "Title must be 3-160 characters."
            course.trim().length !in 2..120 -> "Course name must be 2-120 characters."
            else -> null
        }
        else -> null
    }

    suspend fun publish(token: String?) {
        var uploaded: Drive.Uploaded? = null
        try {
            val newPost: NewPost
            if (isFile) {
                status = "Uploading to your Google Drive..."
                val bytes = withContext(Dispatchers.IO) {
                    ctx.contentResolver.openInputStream(pickedUri!!)!!.use { it.readBytes() }
                }
                uploaded = Drive.upload(token!!, pickedName, pickedMime, bytes)
                newPost = NewPost(
                    title.trim(), course.trim(), description.trim(), level, category,
                    fileFormat = if (pickedMime == MIME_PDF) "PDF" else "Word",
                    fileUrl = uploaded.webViewLink,
                    fileName = uploaded.name,
                    driveFileId = uploaded.id,
                    webViewLink = uploaded.webViewLink,
                    webContentLink = uploaded.webContentLink,
                    mimeType = uploaded.mimeType
                )
            } else {
                newPost = NewPost(title.trim(), course.trim(), description.trim(), level, category, "Link", url.trim())
            }
            status = "Publishing..."
            PostRepo.create(profile, newPost)
            success = "Posted! It is now in the Feed."
            reset()
        } catch (e: Exception) {
            // Do not leave an orphan file in the user's Drive if Firestore refused the post.
            if (uploaded != null && token != null) runCatching { Drive.delete(token, uploaded.id) }
            error = Repo.friendly(e)
        }
        busy = false
        status = null
    }

    val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        scope.launch {
            try {
                if (res.resultCode != Activity.RESULT_OK) throw IllegalStateException("Google Drive access was not granted.")
                val r = Identity.getAuthorizationClient(ctx).getAuthorizationResultFromIntent(res.data)
                publish(r.accessToken ?: throw IllegalStateException("No Drive access token received."))
            } catch (e: Exception) {
                error = Repo.friendly(e)
                busy = false
                status = null
            }
        }
    }

    fun startSubmit() {
        val wait = PostRepo.COOLDOWN_MS - (System.currentTimeMillis() - PostRepo.lastPostAt)
        if (wait > 0) { error = "Please wait ${(wait / 1000) + 1} seconds before posting again."; return }
        scope.launch {
            busy = true; error = null; success = null
            try {
                if (isFile) {
                    status = "Asking for Google Drive access..."
                    val auth = Drive.authorize(ctx)
                    if (auth.hasResolution()) {
                        authLauncher.launch(IntentSenderRequest.Builder(auth.pendingIntent!!.intentSender).build())
                    } else {
                        publish(auth.accessToken ?: throw IllegalStateException("No Drive access token received."))
                    }
                } else {
                    publish(null)
                }
            } catch (e: Exception) {
                error = Repo.friendly(e); busy = false; status = null
            }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Share a material", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Step ${step + 1} of 3", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(progress = { (step + 1) / 3f }, modifier = Modifier.fillMaxWidth())

        success?.let { Text(it, color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold) }

        when (step) {
            0 -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = isFile, onClick = { isFile = true }, label = { Text("PDF / Word file") })
                    FilterChip(selected = !isFile, onClick = { isFile = false }, label = { Text("Link") })
                }
                if (isFile) {
                    Text("Your file is uploaded to YOUR OWN Google Drive. Classmates open it through a view-only link.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { picker.launch(arrayOf(MIME_PDF, MIME_DOC, MIME_DOCX)) }) { Text(if (pickedUri == null) "Choose file" else "Change file") }
                    if (pickedUri != null) Text("$pickedName  (${pickedSize / 1024} KB)", fontWeight = FontWeight.SemiBold)
                } else {
                    OutlinedTextField(url, { url = it.take(2000) }, label = { Text("Link (https://...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
            1 -> {
                OutlinedTextField(title, { title = it.take(160) }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(course, { course = it.take(120) }, label = { Text("Course name / code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it.take(2000) }, label = { Text("Description (optional)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Text("Level", fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PostRepo.POST_LEVELS.forEach { l -> FilterChip(selected = level == l, onClick = { level = l }, label = { Text(l) }) }
                }
                Text("Category", fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PostRepo.CATEGORIES.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }) }
                }
            }
            else -> {
                RoyalCard {
                    Text("Preview", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    Text(title.trim(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(course.trim(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text("$category • ${if (level == "All") "All levels" else "Level $level"} • ${if (isFile) pickedName else "Link"}")
                    if (description.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(description.trim()) }
                    Spacer(Modifier.height(6.dp))
                    Text("Posting as @${profile.username} to ${profile.institutionName}", color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        status?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) OutlinedButton(onClick = { error = null; step -= 1 }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Back") }
            Button(
                enabled = !busy,
                modifier = Modifier.weight(1f),
                onClick = {
                    success = null
                    val problem = validate(step)
                    if (problem != null) { error = problem; return@Button }
                    error = null
                    if (step < 2) step += 1 else startSubmit()
                }
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text(if (step == 2) "Submit" else "Next")
            }
        }
    }
}
