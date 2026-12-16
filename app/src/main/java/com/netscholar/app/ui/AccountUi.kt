@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.GoogleAuthProvider
import com.netscholar.app.data.AccountRepo
import com.netscholar.app.data.Blocks
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.requestGoogleIdToken
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/** Settings card: permanently delete the account and the content you created. */
@Composable
fun DeleteAccountCard(profile: Profile, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    RoyalCard {
        Text("Delete my account", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
        Text(
            "Removes your profile, username, posts, groups, quizzes and events from NetScholar. Files in your own Google Drive stay yours. This cannot be undone.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { error = null; typed = ""; open = true }) { Text("Delete my account", color = MaterialTheme.colorScheme.error) }
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { if (!busy) open = false },
            title = { Text("Delete your account?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Type DELETE to confirm.")
                    OutlinedTextField(typed, { typed = it.take(10) }, singleLine = true, enabled = !busy)
                    if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(step, style = MaterialTheme.typography.bodySmall) }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy && typed == "DELETE", onClick = {
                    scope.launch {
                        busy = true; error = null
                        try {
                            try {
                                AccountRepo.deleteEverything(ctx, profile) { step = it }
                            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                                step = "Please confirm it is you..."
                                val token = requestGoogleIdToken(ctx)
                                Repo.auth.currentUser?.reauthenticate(GoogleAuthProvider.getCredential(token, null))?.await()
                                Repo.auth.currentUser?.delete()?.await()
                            }
                            open = false
                            onDone()
                        } catch (e: Exception) { error = Repo.friendly(e) }
                        busy = false
                    }
                }) { Text("Delete forever", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { open = false }) { Text("Cancel") } }
        )
    }
}

/** People you blocked. Unblock them any time. */
@Composable
fun BlockedScreen(me: Profile) {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Blocks.Entry>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { try { list = Blocks.list(me.userId) } catch (e: Exception) { error = Repo.friendly(e); list = emptyList() } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Blocked people", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("You do not see their posts, comments or messages, and they cannot start a private chat with you.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        if (list == null) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        if (list?.isEmpty() == true) item { Text("You have not blocked anyone.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list.orEmpty(), key = { it.userId }) { b ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(b.fullName, fontWeight = FontWeight.Bold)
                        Text("@${b.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = {
                        scope.launch {
                            try { Blocks.unblock(me, b.userId); list = list?.filter { it.userId != b.userId } } catch (e: Exception) { error = Repo.friendly(e) }
                        }
                    }) { Text("Unblock") }
                }
            }
        }
    }
}
