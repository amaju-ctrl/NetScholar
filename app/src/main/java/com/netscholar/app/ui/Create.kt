@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.Drive
import com.netscholar.app.data.ImageUtils
import com.netscholar.app.data.NewPost
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MIME_PDF = "application/pdf"
private const val MIME_DOC = "application/msword"
private const val MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

private enum class Kind(val label: String) { File("PDF / Word file"), Link("Link"), Question("Question") }

@Composable
fun CreateScreen(profile: Profile) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableIntStateOf(0) }
    var kind by remember { mutableStateOf(Kind.File) }
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var pickedName by remember { mutableStateOf("") }
    var pickedMime by remember { mutableStateOf("") }
    var pickedSize by remember { mutableStateOf(0L) }
    var imageUri by remember { mutableStateOf<Uri?>(null) }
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
    var addPoll by remember { mutableStateOf(false) }
    val pollOptions = remember { mutableStateListOf("", "", "", "") }
    var pollCorrect by remember { mutableIntStateOf(0) }
    var pollPoints by remember { mutableIntStateOf(1) }
    var pollExplanation by remember { mutableStateOf("") }
    var bg by remember { mutableIntStateOf(0) }
    var addCode by remember { mutableStateOf(false) }
    var codeLang by remember { mutableStateOf("Python") }
    var code by remember { mutableStateOf("") }

    fun reset() {
        step = 0; pickedUri = null; pickedName = ""; pickedMime = ""; pickedSize = 0L; imageUri = null
        url = ""; title = ""; course = ""; description = ""; error = null; status = null
        addPoll = false; pollOptions.clear(); pollOptions.addAll(listOf("", "", "", "")); pollCorrect = 0; pollPoints = 1; pollExplanation = ""
        bg = 0; addCode = false; code = ""
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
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
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) imageUri = uri }

    fun validate(s: Int): String? = when (s) {
        0 -> when {
            kind == Kind.File && pickedUri == null -> "Choose a PDF or Word file."
            kind == Kind.File && pickedMime !in listOf(MIME_PDF, MIME_DOC, MIME_DOCX) -> "Only PDF and Word files are supported."
            kind == Kind.File && pickedSize > Drive.MAX_BYTES -> "That file is larger than 15 MB."
            kind == Kind.Link && !Regex("^https?://\\S{4,}$").matches(url.trim()) -> "Enter a valid link starting with http:// or https://"
            kind == Kind.Link && url.trim().length > 2000 -> "That link is too long."
            else -> null
        }
        1 -> when {
            title.trim().length !in 3..160 -> if (kind == Kind.Question) "Write your question (3-160 characters)." else "Title must be 3-160 characters."
            course.trim().length !in 2..120 -> "Course name must be 2-120 characters."
            kind == Kind.Question && addPoll && pollOptions.count { it.isNotBlank() } < 2 -> "A poll needs at least 2 answer options."
            kind == Kind.Question && addPoll && pollOptions.getOrNull(pollCorrect)?.isBlank() != false -> "Tap the round button next to the correct option (it must not be empty)."
            kind == Kind.Question && addCode && code.isBlank() -> "Type your code, or untick Add a code snippet."
            else -> null
        }
        else -> null
    }

    val needsDrive = kind == Kind.File || imageUri != null

    suspend fun publish(token: String?) {
        var upFile: Drive.Uploaded? = null
        var upImage: Drive.Uploaded? = null
        try {
            if (kind == Kind.File) {
                status = "Uploading file to your Google Drive..."
                val bytes = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(pickedUri!!)!!.use { it.readBytes() } }
                upFile = Drive.upload(token!!, pickedName, pickedMime, bytes)
            }
            if (imageUri != null) {
                status = "Compressing image..."
                val bytes = withContext(Dispatchers.IO) { ImageUtils.compress(ctx, imageUri!!) }
                status = "Uploading image to your Google Drive..."
                upImage = Drive.upload(token!!, "netscholar_${System.currentTimeMillis()}.jpg", "image/jpeg", bytes)
            }
            val img = upImage
            val pollOpts = if (kind == Kind.Question && addPoll) pollOptions.map { it.trim() }.filter { it.isNotEmpty() } else null
            val pollIdx = pollOptions.take(pollCorrect).count { it.isNotBlank() }
            val newPost0 = when (kind) {
                Kind.File -> NewPost(
                    "MATERIAL", title.trim(), course.trim(), description.trim(), level, category,
                    fileFormat = if (pickedMime == MIME_PDF) "PDF" else "Word",
                    fileUrl = upFile!!.webViewLink, fileName = upFile.name, driveFileId = upFile.id,
                    webViewLink = upFile.webViewLink, webContentLink = upFile.webContentLink, mimeType = upFile.mimeType,
                    imageDriveFileId = img?.id, imageUrl = img?.let { Drive.thumbnailUrl(it.id) }, imageMimeType = img?.let { "image/jpeg" }
                )
                Kind.Link -> NewPost(
                    "MATERIAL", title.trim(), course.trim(), description.trim(), level, category, "Link", url.trim(),
                    imageDriveFileId = img?.id, imageUrl = img?.let { Drive.thumbnailUrl(it.id) }, imageMimeType = img?.let { "image/jpeg" }
                )
                Kind.Question -> NewPost(
                    "QUESTION", title.trim(), course.trim(), description.trim(), level, "Question", "Text", "",
                    pollOptions = pollOpts, pollCorrect = pollIdx, pollPoints = pollPoints, pollExplanation = pollExplanation.trim(),
                    imageDriveFileId = img?.id, imageUrl = img?.let { Drive.thumbnailUrl(it.id) }, imageMimeType = img?.let { "image/jpeg" }
                )
            }
            val withCode = kind == Kind.Question && addCode && code.isNotBlank()
            val newPost = newPost0.copy(bg = bg, code = if (withCode) code else null, codeLang = if (withCode) codeLang else null)
            status = "Publishing..."
            PostRepo.create(profile, newPost)
            success = "Posted! It is now in the Feed."
            reset()
        } catch (e: Exception) {
            // Never leave orphan files in the user's Drive if Firestore refused the post.
            if (token != null) {
                upFile?.let { runCatching { Drive.delete(token, it.id) } }
                upImage?.let { runCatching { Drive.delete(token, it.id) } }
            }
            error = Repo.friendly(e)
        }
        busy = false
        status = null
    }

    val requestDrive = rememberDriveAccess { token, err ->
        if (token != null) scope.launch { publish(token) } else { error = err; busy = false; status = null }
    }

    fun startSubmit() {
        val wait = PostRepo.COOLDOWN_MS - (System.currentTimeMillis() - PostRepo.lastPostAt)
        if (wait > 0) { error = "Please wait ${(wait / 1000) + 1} seconds before posting again."; return }
        busy = true; error = null; success = null
        if (needsDrive) { status = "Asking for Google Drive access..."; requestDrive() }
        else scope.launch { publish(null) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Create a post", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Step ${step + 1} of 3", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LinearProgressIndicator(progress = { (step + 1) / 3f }, modifier = Modifier.fillMaxWidth())

        success?.let { Text(it, color = MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.SemiBold) }

        when (step) {
            0 -> {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Kind.entries.forEach { k -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) }) }
                }
                when (kind) {
                    Kind.File -> {
                        Text("Your file is uploaded to YOUR OWN Google Drive. Classmates open it through a view-only link.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { filePicker.launch(arrayOf(MIME_PDF, MIME_DOC, MIME_DOCX)) }) { Text(if (pickedUri == null) "Choose file" else "Change file") }
                        if (pickedUri != null) Text("$pickedName  (${pickedSize / 1024} KB)", fontWeight = FontWeight.SemiBold)
                    }
                    Kind.Link -> OutlinedTextField(url, { url = it.take(2000) }, label = { Text("Link (https://...)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Kind.Question -> Text("Ask your classmates a question. You can attach a screenshot or diagram on the next step.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            1 -> {
                OutlinedTextField(
                    title, { title = it.take(160) },
                    label = { Text(if (kind == Kind.Question) "Your question" else "Title") },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(course, { course = it.take(120) }, label = { Text("Course name / code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    description, { description = it.take(2000) },
                    label = { Text(if (kind == Kind.Question) "More details (optional)" else "Description (optional)") },
                    minLines = 3, modifier = Modifier.fillMaxWidth()
                )
                Text("Photo (optional)", fontWeight = FontWeight.SemiBold)
                Text("Screenshots, diagrams or handwritten solutions. Saved in YOUR Google Drive.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { imagePicker.launch("image/*") }) { Text(if (imageUri == null) "Attach photo" else "Change photo") }
                    if (imageUri != null) OutlinedButton(onClick = { imageUri = null }) { Text("Remove") }
                }
                if (imageUri != null) Text("Photo attached", color = MaterialTheme.colorScheme.tertiary)
                Text("Background colour (optional)", fontWeight = FontWeight.SemiBold)
                PostBackgroundPicker(bg) { bg = it }
                if (kind == Kind.Question) {
                    CodeBuilder(addCode, { addCode = it }, codeLang, { codeLang = it }, code, { code = it })
                }
                if (kind == Kind.Question) {
                    PollBuilder(
                        addPoll, { addPoll = it }, pollOptions, pollCorrect, { pollCorrect = it },
                        pollPoints, { pollPoints = it }, pollExplanation, { pollExplanation = it }
                    )
                }
                Text("Level", fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PostRepo.POST_LEVELS.forEach { l -> FilterChip(selected = level == l, onClick = { level = l }, label = { Text(l) }) }
                }
                if (kind != Kind.Question) {
                    Text("Category", fontWeight = FontWeight.SemiBold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PostRepo.CATEGORIES.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }) }
                    }
                }
            }
            else -> {
                RoyalCard {
                    Text("Preview", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                    if (bg > 0) ColoredPanel(bg, title.trim(), description.trim().ifBlank { null })
                    else Text(title.trim(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(course.trim(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    val what = when (kind) { Kind.File -> pickedName; Kind.Link -> "Link"; Kind.Question -> "Question" }
                    Text("${if (kind == Kind.Question) "Question" else category} • ${if (level == "All") "All levels" else "Level $level"} • $what")
                    if (description.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text(description.trim()) }
                    if (imageUri != null) { Spacer(Modifier.height(6.dp)); Text("With a photo attached", color = MaterialTheme.colorScheme.tertiary) }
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
