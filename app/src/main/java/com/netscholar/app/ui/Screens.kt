@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netscholar.app.config.AuthorConfig
import com.netscholar.app.data.FEEDBACK_CATEGORIES
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.ui.theme.Palette
import com.netscholar.app.ui.theme.ThemeMode
import kotlinx.coroutines.launch

@Composable
private fun RoyalCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        elevation = CardDefaults.cardElevation(2.dp)
    ) { Column(Modifier.padding(16.dp)) { content() } }
}

@Composable
private fun Pill(text: String, container: Color, content: Color) {
    Surface(shape = RoundedCornerShape(50), color = container) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 5.dp), color = content, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ComingSoon(title: String, phase: String, lines: List<String>) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        NetScholarLogo(72.dp)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Pill("Coming in $phase", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        Spacer(Modifier.height(16.dp))
        lines.forEach { Text(it, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun FeedScreen(profile: Profile, global: Boolean) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RoyalCard {
            Text(if (global) "Explore Global" else "My Institution", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(
                if (global) "Posts from students worldwide will appear here (loaded only when you open it, to save quota)."
                else profile.institutionName,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        RoyalCard {
            Text("Welcome, ${profile.fullName.substringBefore(' ')}!", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text("Your NetScholar account is ready. Posts, questions, ratings, polls and quizzes arrive in the next phases.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ProfileScreen(p: Profile) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RoyalCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) { Text(p.fullName.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineSmall) }
                Spacer(Modifier.size(16.dp))
                Column {
                    Text(p.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("@${p.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.studentVerified) Pill("Verified Student", Palette.Gold, Palette.Navy)
                if (p.contributorGranted || p.totalUploads >= 5) Pill("Consistent Contributor", Palette.Amber, Palette.Navy)
                Pill("Level ${p.level}", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Stat("Followers", p.followersCount)
                Stat("Following", p.followingCount)
                Stat("Uploads", p.totalUploads)
            }
        }
        RoyalCard {
            Text("Academic details", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            InfoRow("Institution", p.institutionName)
            InfoRow("Country", p.country)
            InfoRow("Faculty", p.faculty)
            InfoRow("Department", p.department)
            InfoRow("Admitted", p.yearOfAdmission)
        }
        RoyalCard {
            Text("Interests", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (p.interests.isEmpty()) "Add interests in Phase 1 to find students who share them." else p.interests.joinToString(", "),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Stat(label: String, value: Long) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(0.4f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(0.6f))
    }
}

@Composable
fun SettingsScreen(profile: Profile, mode: ThemeMode, onTheme: (ThemeMode) -> Unit, onSignOut: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RoyalCard {
            Text("Theme", fontWeight = FontWeight.Bold)
            ThemeMode.entries.forEach { m ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = mode == m, onClick = { onTheme(m) })
                    Text(m.name)
                }
            }
        }
        RoyalCard {
            Text("Account", fontWeight = FontWeight.Bold)
            Text(profile.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onSignOut) { Text("Sign out") }
        }
    }
}

@Composable
fun FeedbackScreen(profile: Profile) {
    val scope = rememberCoroutineScope()
    var category by remember { mutableStateOf(FEEDBACK_CATEGORIES.first()) }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Tell us what to improve", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FEEDBACK_CATEGORIES.forEach { c -> FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) }) }
        }
        OutlinedTextField(subject, { subject = it.take(120) }, label = { Text("Subject") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(message, { message = it.take(2000) }, label = { Text("Message") }, minLines = 4, modifier = Modifier.fillMaxWidth())
        status?.let { Text(it, color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary) }
        Button(
            enabled = !busy,
            onClick = {
                when {
                    subject.trim().length !in 3..120 -> { status = "Subject must be 3-120 characters."; isError = true }
                    message.trim().length !in 5..2000 -> { status = "Message must be 5-2000 characters."; isError = true }
                    else -> scope.launch {
                        busy = true
                        try {
                            Repo.submitFeedback(profile, category, subject.trim(), message.trim())
                            subject = ""; message = ""
                            status = "Thank you! Your feedback was sent."; isError = false
                        } catch (e: Exception) {
                            status = Repo.friendly(e); isError = true
                        }
                        busy = false
                    }
                }
            }
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("Submit")
        }
    }
}

val PRIVACY_SECTIONS = listOf(
    "Sign-in" to "NetScholar uses Google Sign-In through Firebase Authentication. We receive your name, email address and profile identifier from Google to create your account.",
    "What we store" to "Your profile (name, username, country, institution, faculty, department, level, year of admission) is stored in Cloud Firestore. A public version without your email is visible to other signed-in students so they can find and follow you.",
    "Your files stay in your Drive" to "Documents and images you post are uploaded to YOUR OWN Google Drive using the limited drive.file permission. NetScholar can only access files it created for you. We do not keep a central copy of your files.",
    "Your choices" to "You can delete your posts and account data at any time from the app or by contacting the developer. Deleting a post also removes its file from your Drive.",
    "Contact" to "Questions about privacy: ${AuthorConfig.AUTHOR_EMAIL}"
)

val TERMS_SECTIONS = listOf(
    "Community rules" to "Be respectful. No spam, harassment, hate, plagiarism, or harmful or false academic information. Posts, comments, quizzes and messages can be reported and reviewed by the admin.",
    "Your content" to "You own what you post and you confirm you have the right to share it. By posting you allow other students to view it. Do not upload copyrighted material you do not have permission to share.",
    "Accounts" to "Use your real name and accurate academic details. The admin may suspend accounts that break these rules.",
    "Storage" to "Files are stored in your own Google Drive. If you delete or revoke access to a file, it will stop loading for other users.",
    "Changes" to "These terms may be updated as NetScholar grows. Continued use means you accept the updated terms."
)

@Composable
fun LegalScreen(sections: List<Pair<String, String>>) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        sections.forEach { (h, body) ->
            RoyalCard {
                Text(h, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun AboutScreen() {
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NetScholarLogo(96.dp)
        Text("NetScholar", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("Meet • Connect • Excel", color = Palette.Gold, fontWeight = FontWeight.SemiBold)
        RoyalCard {
            Text("Developer", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            Text(AuthorConfig.AUTHOR_NAME, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(AuthorConfig.AUTHOR_ROLE)
            Spacer(Modifier.height(8.dp))
            Text(AuthorConfig.AUTHOR_EMAIL, color = MaterialTheme.colorScheme.tertiary)
        }
        Button(onClick = { uri.openUri(AuthorConfig.PORTFOLIO_URL) }, modifier = Modifier.fillMaxWidth()) { Text("Portfolio Website") }
        OutlinedButton(onClick = { uri.openUri(AuthorConfig.LINKEDIN_URL) }, modifier = Modifier.fillMaxWidth()) { Text("LinkedIn") }
        OutlinedButton(onClick = { uri.openUri(AuthorConfig.FACEBOOK_URL) }, modifier = Modifier.fillMaxWidth()) { Text("Facebook") }
        TextButton(onClick = { uri.openUri("mailto:${AuthorConfig.AUTHOR_EMAIL}") }) { Text("Email the developer") }
    }
}
