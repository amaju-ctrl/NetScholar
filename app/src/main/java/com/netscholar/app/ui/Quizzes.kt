@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.DocumentSnapshot
import com.netscholar.app.data.Drive
import com.netscholar.app.data.ImageUtils
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Quiz
import com.netscholar.app.data.QuizAttempt
import com.netscholar.app.data.QuizDraftData
import com.netscholar.app.data.QuizKey
import com.netscholar.app.data.QuizRepo
import com.netscholar.app.data.Repo
import com.netscholar.app.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

private val RIGHT = Color(0xFF2E9E5B)
private val WRONG = Color(0xFFD64545)

/** The "Quizzes & Groups" tab: switch between study groups and peer quizzes. */
@Composable
fun QuizzesAndGroupsScreen(profile: Profile, isAdmin: Boolean) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Study groups") })
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Quizzes") })
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (tab == 0) GroupsScreen(profile, isAdmin) else QuizzesScreen(profile, isAdmin)
        }
    }
}

@Composable
fun QuizzesScreen(me: Profile, isAdmin: Boolean) {
    var open by remember { mutableStateOf<Quiz?>(null) }
    var creating by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    BackHandler(enabled = open != null || creating) { open = null; creating = false }
    val q = open
    when {
        q != null -> QuizPlayScreen(me, q, isAdmin, onDeleted = { open = null; refresh++ })
        creating -> CreateQuizScreen(me, onDone = { creating = false; refresh++ })
        else -> QuizList(me, refresh, onOpen = { open = it }, onCreate = { creating = true })
    }
}

@Composable
private fun QuizList(me: Profile, refresh: Int, onOpen: (Quiz) -> Unit, onCreate: () -> Unit) {
    val scope = rememberCoroutineScope()
    val quizzes = remember { mutableStateListOf<Quiz>() }
    var global by remember { mutableStateOf(false) }
    var cursor by remember { mutableStateOf<DocumentSnapshot?>(null) }
    var end by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun load(reset: Boolean) {
        if (loading && !reset) return
        scope.launch {
            loading = true
            try {
                val page = QuizRepo.fetch(me.institutionId, global, if (reset) null else cursor)
                if (reset) quizzes.clear()
                quizzes.addAll(page.quizzes)
                cursor = page.cursor ?: cursor
                end = page.end
                error = null
            } catch (e: Exception) { error = Repo.friendly(e) }
            loading = false
        }
    }
    LaunchedEffect(refresh, global) { load(true) }

    PullToRefreshBox(isRefreshing = loading, onRefresh = { load(true) }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Quizzes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Set a quiz for your colleagues, or join one.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Button(onClick = onCreate) { Text("Set a quiz") }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !global, onClick = { global = false }, label = { Text("My institution") })
                    FilterChip(selected = global, onClick = { global = true }, label = { Text("Global quizzes") })
                }
            }
            error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
            if (!loading && quizzes.isEmpty() && error == null) item { Text("No quizzes yet. Be the first to set one!", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(quizzes, key = { it.id }) { q ->
                RoyalCard {
                    QuizHeader(q.title, q.course, q.bannerUrl, 120.dp)
                    Spacer(Modifier.height(6.dp))
                    Pill(if (q.scope == "global") "Global" else "Institution", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${q.questions.size} questions • ${if (q.timeLimitSec == 0) "no time limit" else "${q.timeLimitSec / 60} min"} • by @${q.creatorUsername}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { onOpen(q) }) { Text("Join quiz") }
                }
            }
            item { if (!end && quizzes.isNotEmpty()) OutlinedButton(onClick = { load(false) }, modifier = Modifier.fillMaxWidth()) { Text("Load more") } }
        }
    }
}

private class QDraft {
    var text by mutableStateOf("")
    val options = mutableStateListOf("", "", "", "")
    var correct by mutableIntStateOf(0)
    var explanation by mutableStateOf("")
}

@Composable
private fun CreateQuizScreen(me: Profile, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var course by remember { mutableStateOf("") }
    var global by remember { mutableStateOf(false) }
    var minutes by remember { mutableIntStateOf(0) }
    val drafts = remember { mutableStateListOf(QDraft()) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    var bannerUri by remember { mutableStateOf<Uri?>(null) }
    var pending by remember { mutableStateOf<List<QuizDraftData>?>(null) }
    val bannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) bannerUri = u }

    suspend fun doCreate(token: String?) {
        val data = pending ?: run { busy = false; return }
        var up: Drive.Uploaded? = null
        try {
            val picked = bannerUri
            if (picked != null && token != null) {
                val bytes = withContext(Dispatchers.IO) { ImageUtils.compress(ctx, picked) }
                up = Drive.upload(token, "netscholar_quiz_${System.currentTimeMillis()}.jpg", "image/jpeg", bytes)
            }
            QuizRepo.create(me, title.trim(), course.trim(), if (global) "global" else "institution", minutes * 60, data, up)
            onDone()
        } catch (e: Exception) {
            val u = up
            if (u != null && token != null) runCatching { Drive.delete(token, u.id) }
            error = Repo.friendly(e)
        }
        busy = false
    }
    val requestDrive = rememberDriveAccess { token, err ->
        if (token != null) scope.launch { doCreate(token) } else { error = err; busy = false }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Set a quiz", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedTextField(title, { title = it.take(120) }, label = { Text("Quiz title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(course, { course = it.take(120) }, label = { Text("Course / subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Banner picture (optional)", fontWeight = FontWeight.SemiBold)
        Text("Makes your quiz look great. It is saved in YOUR Google Drive.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { bannerPicker.launch("image/*") }) { Text(if (bannerUri == null) "Choose banner" else "Change banner") }
            if (bannerUri != null) TextButton(onClick = { bannerUri = null }) { Text("Remove") }
        }
        if (bannerUri != null) Text("Banner attached", color = MaterialTheme.colorScheme.tertiary)
        Text("Who can see it?", fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !global, onClick = { global = false }, label = { Text("My institution") })
            FilterChip(selected = global, onClick = { global = true }, label = { Text("Everyone (global)") })
        }
        Text("Time limit", fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "None", 5 to "5 min", 10 to "10 min", 20 to "20 min", 30 to "30 min", 60 to "60 min").forEach { (m, label) ->
                FilterChip(selected = minutes == m, onClick = { minutes = m }, label = { Text(label) })
            }
        }

        drafts.forEachIndexed { qi, d ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Question ${qi + 1}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (drafts.size > 1) TextButton(onClick = { drafts.removeAt(qi) }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                }
                OutlinedTextField(d.text, { d.text = it.take(300) }, label = { Text("Question") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Text("Tap the round button next to the correct answer. Leave unused options empty.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                d.options.forEachIndexed { oi, o ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = d.correct == oi, onClick = { d.correct = oi })
                        OutlinedTextField(o, { d.options[oi] = it.take(120) }, label = { Text("Option ${'A' + oi}") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                OutlinedTextField(d.explanation, { d.explanation = it.take(300) }, label = { Text("Explanation (optional)") }, modifier = Modifier.fillMaxWidth())
            }
        }
        if (drafts.size < QuizRepo.MAX_QUESTIONS) OutlinedButton(onClick = { drafts.add(QDraft()) }) { Text("Add a question (${drafts.size}/${QuizRepo.MAX_QUESTIONS})") }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = !busy, modifier = Modifier.fillMaxWidth(),
            onClick = {
                var problem: String? = when {
                    title.trim().length !in 3..120 -> "Title must be 3-120 characters."
                    course.trim().length !in 2..120 -> "Course must be 2-120 characters."
                    else -> null
                }
                val data = mutableListOf<QuizDraftData>()
                if (problem == null) {
                    drafts.forEachIndexed { i, d ->
                        val opts = d.options.map { it.trim() }.filter { it.isNotEmpty() }
                        val correctText = d.options.getOrNull(d.correct)?.trim().orEmpty()
                        when {
                            problem != null -> {}
                            d.text.trim().length !in 3..300 -> problem = "Question ${i + 1}: write the question (3-300 characters)."
                            opts.size < 2 -> problem = "Question ${i + 1}: add at least 2 options."
                            correctText.isEmpty() -> problem = "Question ${i + 1}: mark a filled option as correct."
                            else -> data += QuizDraftData(d.text.trim(), opts, d.options.take(d.correct).count { it.isNotBlank() }, d.explanation.trim())
                        }
                    }
                }
                if (problem != null) { error = problem; return@Button }
                error = null
                busy = true
                pending = data
                if (bannerUri != null) requestDrive() else scope.launch { doCreate(null) }
            }
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text("Publish quiz")
        }
    }
}

private fun mmss(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

@Composable
private fun QuizPlayScreen(me: Profile, quiz: Quiz, isAdmin: Boolean, onDeleted: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var reportOpen by remember { mutableStateOf(false) }
    var stage by remember(quiz.id) { mutableStateOf("loading") } // loading, intro, running, result
    var attempt by remember(quiz.id) { mutableStateOf<QuizAttempt?>(null) }
    var key by remember(quiz.id) { mutableStateOf<QuizKey?>(null) }
    val answers = remember(quiz.id) { mutableStateListOf<Int>().apply { repeat(quiz.questions.size) { add(-1) } } }
    var index by remember(quiz.id) { mutableIntStateOf(0) }
    var startedAt by remember(quiz.id) { mutableLongStateOf(0L) }
    var remaining by remember(quiz.id) { mutableIntStateOf(quiz.timeLimitSec) }
    var busy by remember(quiz.id) { mutableStateOf(false) }
    var error by remember(quiz.id) { mutableStateOf<String?>(null) }
    var board by remember(quiz.id) { mutableStateOf<List<Triple<QuizAttempt, Int, Int>>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val isCreator = quiz.creatorId == me.userId

    LaunchedEffect(quiz.id) {
        try {
            attempt = if (isCreator) null else QuizRepo.myAttempt(me.userId, quiz.id)
            if (attempt != null || isCreator) { key = QuizRepo.key(quiz.id); stage = "result" } else stage = "intro"
        } catch (e: Exception) { error = Repo.friendly(e); stage = "intro" }
    }

    fun submit() {
        if (busy || stage != "running") return
        scope.launch {
            busy = true; error = null
            try {
                val took = ((System.currentTimeMillis() - startedAt) / 1000).toInt().coerceIn(0, 7200)
                QuizRepo.submit(me, quiz, answers.toList(), took)
                attempt = QuizRepo.myAttempt(me.userId, quiz.id)
                key = QuizRepo.key(quiz.id)
                stage = "result"
            } catch (e: Exception) { error = Repo.friendly(e) }
            busy = false
        }
    }

    LaunchedEffect(stage) {
        if (stage == "running" && quiz.timeLimitSec > 0) {
            while (stage == "running" && remaining > 0) {
                delay(1000)
                remaining = (quiz.timeLimitSec - ((System.currentTimeMillis() - startedAt) / 1000).toInt()).coerceAtLeast(0)
            }
            if (stage == "running" && remaining <= 0) submit()
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        QuizHeader(quiz.title, quiz.course, quiz.bannerUrl, 150.dp)
        Text("by @${quiz.creatorUsername}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        when (stage) {
            "loading" -> CircularProgressIndicator()
            "intro" -> {
                RoyalCard {
                    Text("${quiz.questions.size} questions", fontWeight = FontWeight.Bold)
                    Text(if (quiz.timeLimitSec == 0) "No time limit." else "Time limit: ${quiz.timeLimitSec / 60} minutes. It submits itself when time is up.")
                    Text("You can take this quiz only once.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(modifier = Modifier.fillMaxWidth(), onClick = { startedAt = System.currentTimeMillis(); remaining = quiz.timeLimitSec; index = 0; stage = "running" }) { Text("Start quiz") }
            }
            "running" -> {
                val q = quiz.questions[index]
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Question ${index + 1} of ${quiz.questions.size}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    if (quiz.timeLimitSec > 0) Text(mmss(remaining), color = if (remaining < 30) WRONG else MaterialTheme.colorScheme.tertiary, fontWeight = FontWeight.Bold)
                }
                RoyalCard {
                    Text(q.text, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    q.options.forEachIndexed { i, o ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = answers[index] == i, onClick = { answers[index] = i })
                            Text("${'A' + i}. $o")
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (index > 0) OutlinedButton(onClick = { index -= 1 }, modifier = Modifier.weight(1f)) { Text("Back") }
                    if (index < quiz.questions.size - 1) Button(onClick = { index += 1 }, modifier = Modifier.weight(1f)) { Text("Next") }
                    else Button(enabled = !busy, onClick = { submit() }, modifier = Modifier.weight(1f)) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("Submit")
                    }
                }
                Text("Unanswered: ${answers.count { it == -1 }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            else -> {
                val k = key
                val a = attempt
                if (isCreator) {
                    RoyalCard { Text("You set this quiz. You can see the answers and the leaderboard.", fontWeight = FontWeight.SemiBold) }
                } else if (a != null && k != null) {
                    val score = QuizRepo.score(a.answers, k)
                    RoyalCard {
                        Text("Your score: $score / ${quiz.questions.size}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (score * 2 >= quiz.questions.size) RIGHT else WRONG)
                        Text("Time taken: ${mmss(a.durationSec)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (k != null) {
                    quiz.questions.forEachIndexed { qi, q ->
                        val mine = if (a != null && qi < a.answers.size) a.answers[qi] else -1
                        val right = k.answers.getOrNull(qi) ?: -1
                        RoyalCard {
                            Text("${qi + 1}. ${q.text}", fontWeight = FontWeight.Bold)
                            q.options.forEachIndexed { oi, o ->
                                Text(
                                    "${'A' + oi}. $o" + if (oi == mine && oi != right) "   (your answer)" else "",
                                    color = when { oi == right -> RIGHT; oi == mine -> WRONG; else -> MaterialTheme.colorScheme.onSurface },
                                    fontWeight = if (oi == right || oi == mine) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                            val ex = k.explanations.getOrNull(qi).orEmpty()
                            if (ex.isNotBlank()) Text(ex, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    val b = board
                    if (b == null) {
                        OutlinedButton(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    board = QuizRepo.attempts(quiz.id)
                                        .map { Triple(it, QuizRepo.score(it.answers, k), it.durationSec) }
                                        .sortedWith(compareByDescending<Triple<QuizAttempt, Int, Int>> { it.second }.thenBy { it.third }.thenBy { it.first.createdAtMs })
                                        .take(10)
                                } catch (e: Exception) { error = Repo.friendly(e) }
                                busy = false
                            }
                        }) { Text("Show leaderboard") }
                    } else {
                        RoyalCard {
                            Text("Leaderboard (top 10 of the first 50 players)", fontWeight = FontWeight.Bold)
                            if (b.isEmpty()) Text("No players yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            b.forEachIndexed { i, (att, sc, secs) ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                                    Pill("#${i + 1}", Palette.Gold, Palette.Navy)
                                    Spacer(Modifier.size(8.dp))
                                    Avatar(att.photoUrl, att.fullName, 28.dp)
                                    Spacer(Modifier.size(8.dp))
                                    Text("@${att.username}", modifier = Modifier.weight(1f))
                                    Text("$sc/${quiz.questions.size} • ${mmss(secs)}", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (isCreator || isAdmin) TextButton(onClick = { confirmDelete = true }) { Text("Delete quiz", color = MaterialTheme.colorScheme.error) }
        if (!isCreator) TextButton(onClick = { reportOpen = true }) { Text("Report this quiz") }
        if (reportOpen) {
            ReportDialog(
                me = me, type = "quiz", targetId = quiz.id, path = "quizzes/${quiz.id}", ownerId = quiz.creatorId, preview = quiz.title,
                onDismiss = { reportOpen = false }, onResult = { error = it; reportOpen = false }
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this quiz?") },
            text = { Text("It will disappear for everyone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch {
                        try {
                            var token: String? = null
                            if (quiz.bannerDriveFileId != null && isCreator) {
                                val a = runCatching { Drive.authorize(ctx) }.getOrNull()
                                token = if (a != null && !a.hasResolution()) a.accessToken else null
                            }
                            QuizRepo.delete(quiz, token)
                            onDeleted()
                        } catch (e: Exception) { error = Repo.friendly(e) }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}
