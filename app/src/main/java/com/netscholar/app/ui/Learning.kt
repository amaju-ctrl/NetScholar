@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.netscholar.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.netscholar.app.config.LearningLinks
import com.netscholar.app.data.Gemini
import com.netscholar.app.data.GeminiStore
import com.netscholar.app.data.Repo
import kotlinx.coroutines.launch

/** Shortcuts to Google learning tools. They open in the user's own Google account, so nothing here costs the app owner. */
@Composable
fun LearningHubScreen(onOpenAssistant: () -> Unit) {
    val uri = LocalUriHandler.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Google Learning Hub", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Open Google's study tools with your own Google account.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            RoyalCard {
                Text("AI Study Assistant", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Ask Gemini questions inside NetScholar, in simple English or another language. It uses your own free Gemini key.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onOpenAssistant) { Text("Open assistant") }
            }
        }
        items(LearningLinks.ALL, key = { it.title }) { l ->
            RoyalCard {
                Text(l.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(l.description, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { runCatching { uri.openUri(l.url) } }) { Text("Open ${l.title}") }
            }
        }
        item {
            RoyalCard {
                Text("Tip: study a classmate's PDF with NotebookLM", fontWeight = FontWeight.Bold)
                Text(
                    "Open the material from the Feed, copy its Google Drive link, then add it as a source in NotebookLM to get a summary, quiz questions or an audio overview.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun AssistantScreen() {
    val ctx = LocalContext.current
    var hasKey by remember { mutableStateOf(GeminiStore.hasKey(ctx)) }
    if (!hasKey) AssistantSetup(onSaved = { hasKey = true })
    else AssistantChat(onRemoveKey = { GeminiStore.removeKey(ctx); hasKey = false })
}

@Composable
private fun AssistantSetup(onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf("") }
    var adult by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("AI Study Assistant", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "This optional helper uses YOUR own free Gemini key from Google AI Studio. Your questions count against your free limit, not NetScholar's.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        RoyalCard {
            Text("Set up in 1 minute", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("1. Tap the button and sign in with Google.")
            Text("2. Create a key and copy it.")
            Text("3. Come back here and paste it below.")
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { runCatching { uri.openUri(LearningLinks.GEMINI_KEY_PAGE) } }) { Text("Get my free Gemini key") }
        }
        OutlinedTextField(
            key, { key = it.trim().take(200) }, label = { Text("Paste your Gemini key") },
            singleLine = true, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = adult, onCheckedChange = { adult = it })
            Text("I am 18 years old or older")
        }
        Text(
            "Google's rules say Gemini is for adults (18+). On the free quota, Google may use your questions to improve its products, and people may review them. Never share personal information. Your key stays encrypted on this phone only and is erased when you sign out.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = !busy, modifier = Modifier.fillMaxWidth(),
            onClick = {
                when {
                    key.length < 20 -> { error = "Paste the full key from Google AI Studio."; return@Button }
                    !adult -> { error = "You must be 18 or older to use the assistant."; return@Button }
                }
                error = null
                scope.launch {
                    busy = true
                    try {
                        val models = Gemini.candidates(key) // also proves the key works
                        GeminiStore.saveKey(ctx, key)
                        GeminiStore.setModel(ctx, models.firstOrNull())
                        onSaved()
                    } catch (e: Gemini.GeminiException) { error = e.message }
                    catch (e: Exception) { error = Repo.friendly(e) }
                    busy = false
                }
            }
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text("Save key and start")
        }
    }
}

private val LANGUAGES = listOf("Simple English", "Hausa", "Yoruba", "Igbo", "Nigerian Pidgin", "French")

@Composable
private fun AssistantChat(onRemoveKey: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val turns = remember { mutableStateListOf<Gemini.Turn>() }
    var language by remember { mutableStateOf(GeminiStore.language(ctx)) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun system(): String =
        "You are NetScholar's study assistant for university students. Explain clearly and briefly, using short sentences and common words. " +
            "Reply in ${if (language == "Simple English") "simple English" else language}. " +
            "For homework questions, guide the student step by step instead of only giving the final answer. " +
            "Never ask for personal information."

    fun ask() {
        val key = GeminiStore.getKey(ctx)
        if (key == null) { error = "Your key is missing. Remove it and add it again."; return }
        error = null
        scope.launch {
            busy = true
            try {
                val reply = Gemini.chat(key, GeminiStore.model(ctx), system(), turns.takeLast(12))
                GeminiStore.setModel(ctx, reply.model)
                turns.add(Gemini.Turn(false, reply.text))
            } catch (e: Gemini.GeminiException) { error = e.message }
            catch (e: Exception) { error = Repo.friendly(e) }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("AI Study Assistant", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { turns.clear(); error = null }) { Text("Clear") }
                TextButton(onClick = onRemoveKey) { Text("Remove key") }
            }
            Text("Answer in:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LANGUAGES.forEach { l ->
                    FilterChip(selected = language == l, onClick = { language = l; GeminiStore.setLanguage(ctx, l) }, label = { Text(l) })
                }
            }
            Text(
                "Uses your own Gemini key. AI can make mistakes, so check important answers.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // newest first; reverseLayout puts the newest at the bottom
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), reverseLayout = true,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (busy) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.size(8.dp)); Text("Thinking...") } }
            error?.let { e ->
                item {
                    Column {
                        Text(e, color = MaterialTheme.colorScheme.error)
                        if (turns.isNotEmpty() && turns.last().fromUser) TextButton(enabled = !busy, onClick = { ask() }) { Text("Try again") }
                    }
                }
            }
            items(turns.reversed()) { t ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (t.fromUser) Arrangement.End else Arrangement.Start) {
                    Column(
                        Modifier.background(
                            if (t.fromUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(14.dp)
                        ).padding(horizontal = 12.dp, vertical = 8.dp)
                    ) { Text(t.text) }
                }
            }
            if (turns.isEmpty() && !busy) item { Text("Ask anything about your courses. Try: \"Explain photosynthesis simply\".", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it.take(2000) }, placeholder = { Text("Ask a question") }, modifier = Modifier.weight(1f), maxLines = 4)
            Spacer(Modifier.size(8.dp))
            Button(
                enabled = !busy && input.trim().isNotEmpty(),
                onClick = {
                    val q = input.trim()
                    turns.add(Gemini.Turn(true, q)); input = ""
                    ask()
                }
            ) { Text("Send") }
        }
    }
}
