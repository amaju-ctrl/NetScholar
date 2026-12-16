@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.Post
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Repo
import kotlinx.coroutines.launch

/** Authors can fix their own post: text, level, category (materials) and colour. */
@Composable
fun EditPostDialog(post: Post, onDismiss: () -> Unit, onSaved: (Post) -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(post.title) }
    var course by remember { mutableStateOf(post.courseName) }
    var description by remember { mutableStateOf(post.description) }
    var level by remember { mutableStateOf(post.level) }
    var category by remember { mutableStateOf(post.category) }
    var bg by remember { mutableIntStateOf(post.bg) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Edit post") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(160) }, label = { Text(if (post.postType == "QUESTION") "Question" else "Title") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(course, { course = it.take(120) }, label = { Text("Course") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it.take(2000) }, label = { Text("Details") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                Text("Level", fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PostRepo.POST_LEVELS.forEach { l -> FilterChip(selected = level == l, onClick = { level = l }, label = { Text(l) }) }
                }
                if (post.postType == "MATERIAL") {
                    Text("Category", fontWeight = FontWeight.SemiBold)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PostRepo.CATEGORIES.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }) }
                    }
                }
                Text("Background colour", fontWeight = FontWeight.SemiBold)
                PostBackgroundPicker(bg) { bg = it }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                when {
                    title.trim().length !in 3..160 -> { error = "Title must be 3-160 characters."; return@TextButton }
                    course.trim().length !in 2..120 -> { error = "Course must be 2-120 characters."; return@TextButton }
                }
                scope.launch {
                    busy = true; error = null
                    try { onSaved(PostRepo.update(post, title.trim(), course.trim(), description.trim(), level, category, bg)) }
                    catch (e: Exception) { error = Repo.friendly(e) }
                    busy = false
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") } }
    )
}
