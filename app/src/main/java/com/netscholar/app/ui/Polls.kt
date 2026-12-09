@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.netscholar.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.Post
import com.netscholar.app.data.PollKey
import com.netscholar.app.data.PollRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.Winner
import kotlinx.coroutines.launch

private val RIGHT_GREEN = Color(0xFF2E9E5B)
private val WRONG_RED = Color(0xFFD64545)

/** Poll creator shown while writing a Question. The author marks the correct option. */
@Composable
fun PollBuilder(
    enabled: Boolean, onEnabled: (Boolean) -> Unit,
    options: SnapshotStateList<String>, correct: Int, onCorrect: (Int) -> Unit,
    points: Int, onPoints: (Int) -> Unit,
    explanation: String, onExplanation: (String) -> Unit
) {
    RoyalCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = enabled, onCheckedChange = onEnabled)
            Text("Add a CBT poll (others pick an answer and get marked)", Modifier.weight(1f))
        }
        if (enabled) {
            Text("Tap the round button next to the CORRECT answer.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            options.forEachIndexed { i, text ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = correct == i, onClick = { onCorrect(i) })
                    OutlinedTextField(
                        text, { options[i] = it.take(120) }, label = { Text("Option ${'A' + i}") },
                        singleLine = true, modifier = Modifier.weight(1f)
                    )
                }
            }
            if (options.size < 5) TextButton(onClick = { options.add("") }) { Text("Add another option") }
            Text("Points for a correct answer", fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 3, 5, 10).forEach { p -> FilterChip(selected = points == p, onClick = { onPoints(p) }, label = { Text("$p") }) }
            }
            OutlinedTextField(explanation, { onExplanation(it.take(500)) }, label = { Text("Explanation (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** Answer a poll CBT-style: pick, submit once, see right or wrong, then the winners (earliest correct answers). */
@Composable
fun PollSection(me: Profile, post: Post, isAuthor: Boolean) {
    val options = post.pollOptions ?: return
    val scope = rememberCoroutineScope()
    var loading by remember(post.id) { mutableStateOf(true) }
    var myChoice by remember(post.id) { mutableStateOf<Int?>(null) }
    var picked by remember(post.id) { mutableStateOf<Int?>(null) }
    var key by remember(post.id) { mutableStateOf<PollKey?>(null) }
    var winners by remember(post.id) { mutableStateOf<List<Winner>?>(null) }
    var busy by remember(post.id) { mutableStateOf(false) }
    var error by remember(post.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(post.id) {
        try {
            myChoice = if (isAuthor) null else PollRepo.myAttempt(me.userId, post.id)
            if (isAuthor || myChoice != null) key = PollRepo.key(post.id)
        } catch (e: Exception) { error = Repo.friendly(e) }
        loading = false
    }

    val answered = myChoice != null || isAuthor
    RoyalCard {
        Text("CBT poll • ${post.pollPoints} point${if (post.pollPoints == 1) "" else "s"}", fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)

        options.forEachIndexed { i, text ->
            val k = key
            val isRight = k != null && k.correctIndex == i
            val isMineWrong = k != null && myChoice == i && !isRight
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(
                    selected = if (answered) (myChoice == i) else picked == i,
                    onClick = { if (!answered && !busy) picked = i },
                    enabled = !answered
                )
                Text(
                    "${'A' + i}. $text",
                    color = when {
                        isRight -> RIGHT_GREEN
                        isMineWrong -> WRONG_RED
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    fontWeight = if (isRight || isMineWrong) FontWeight.Bold else FontWeight.Normal
                )
            }
        }

        if (!answered && !loading) {
            Spacer(Modifier.height(6.dp))
            Button(enabled = picked != null && !busy, onClick = {
                val choice = picked ?: return@Button
                scope.launch {
                    busy = true; error = null
                    try {
                        PollRepo.attempt(me, post.id, choice)
                        myChoice = choice
                        key = PollRepo.key(post.id)
                    } catch (e: Exception) { error = Repo.friendly(e) }
                    busy = false
                }
            }) { Text("Submit answer") }
            Text("You can answer only once.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        val k = key
        if (answered && k != null) {
            Spacer(Modifier.height(6.dp))
            if (isAuthor) {
                Text("You wrote this poll. Correct answer: ${'A' + k.correctIndex}.", fontWeight = FontWeight.SemiBold)
            } else if (myChoice == k.correctIndex) {
                Text("Correct! +${post.pollPoints} point${if (post.pollPoints == 1) "" else "s"}", color = RIGHT_GREEN, fontWeight = FontWeight.Bold)
            } else {
                Text("Not correct. The right answer is ${'A' + k.correctIndex}.", color = WRONG_RED, fontWeight = FontWeight.Bold)
            }
            if (k.explanation.isNotBlank()) { Spacer(Modifier.height(4.dp)); Text(k.explanation, color = MaterialTheme.colorScheme.onSurfaceVariant) }

            Spacer(Modifier.height(8.dp))
            val w = winners
            if (w == null) {
                OutlinedButton(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        try { winners = PollRepo.winners(post.id, k.correctIndex) } catch (e: Exception) { error = Repo.friendly(e) }
                        busy = false
                    }
                }) { Text("Show winners") }
            } else {
                Text("Winners (first correct answers)", fontWeight = FontWeight.Bold)
                if (w.isEmpty()) Text("No correct answers yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                w.forEachIndexed { i, x ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Pill("#${i + 1}", com.netscholar.app.ui.theme.Palette.Gold, com.netscholar.app.ui.theme.Palette.Navy)
                        Spacer(Modifier.size(8.dp))
                        Avatar(x.photoUrl, x.fullName, 28.dp)
                        Spacer(Modifier.size(8.dp))
                        Text("@${x.username}")
                    }
                }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
