@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.netscholar.app.config.AuthorConfig
import com.netscholar.app.data.Draft
import com.netscholar.app.data.LEVELS
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.requestGoogleIdToken
import com.netscholar.app.ui.theme.Palette
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
fun SignInScreen(onSignedIn: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Palette.Navy, Palette.Indigo)))
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        NetScholarLogo(120.dp)
        Spacer(Modifier.height(24.dp))
        Text("NetScholar", style = MaterialTheme.typography.headlineLarge, color = Color.White, fontWeight = FontWeight.Bold)
        Text("Meet • Connect • Excel", color = Palette.Gold, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Shaping the World's Next Biggest Edu Platform",
            color = Color.White.copy(alpha = 0.75f),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(40.dp))
        Button(
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        val token = requestGoogleIdToken(ctx)
                        Repo.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                        onSignedIn()
                    } catch (e: GetCredentialCancellationException) {
                        error = "Sign-in was cancelled."
                    } catch (e: Exception) {
                        error = Repo.friendly(e)
                    }
                    busy = false
                }
            },
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = Palette.Gold, contentColor = Palette.Navy),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Palette.Navy)
            else Text("Continue with Google", fontWeight = FontWeight.Bold)
        }
        error?.let {
            Spacer(Modifier.height(16.dp))
            Text(it, color = Color(0xFFFFB4AB), textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun OnboardingScreen(user: FirebaseUser, onDone: (Profile) -> Unit, onSignOut: () -> Unit) {
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var fullName by rememberSaveable { mutableStateOf(user.displayName.orEmpty()) }
    var username by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable { mutableStateOf("") }
    var institution by rememberSaveable { mutableStateOf("") }
    var institutionType by rememberSaveable { mutableStateOf("University") }
    var faculty by rememberSaveable { mutableStateOf("") }
    var department by rememberSaveable { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf("100") }
    var year by rememberSaveable { mutableStateOf("") }
    var accepted by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun validate(s: Int): String? = when (s) {
        0 -> when {
            fullName.trim().length !in 2..80 -> "Enter your full name (2-80 characters)."
            !Regex("^[a-z0-9_.]{3,30}$").matches(username) -> "Username must be 3-30 characters: lowercase letters, numbers, _ or ."
            else -> null
        }
        1 -> when {
            country.trim().length !in 2..60 -> "Enter your country."
            institution.trim().length !in 2..120 -> "Enter your institution."
            faculty.trim().length !in 2..100 -> "Enter your faculty."
            department.trim().length !in 2..100 -> "Enter your department."
            else -> null
        }
        else -> when {
            !Regex("^\\d{4}$").matches(year.trim()) -> "Enter your year of admission, e.g. 2022."
            !accepted -> "Please accept the Terms & Privacy Policy to continue."
            else -> null
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            NetScholarLogo(44.dp)
            Spacer(Modifier.size(12.dp))
            Column {
                Text("Set up your profile", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Step ${step + 1} of 3", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(progress = { (step + 1) / 3f }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))

        when (step) {
            0 -> {
                OutlinedTextField(
                    fullName, { fullName = it.take(80) }, label = { Text("Full name") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    username,
                    { v -> username = v.lowercase().filter { it in 'a'..'z' || it in '0'..'9' || it == '_' || it == '.' }.take(30) },
                    label = { Text("Unique username") },
                    supportingText = { Text("Lowercase letters, numbers, _ and . only") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
            1 -> {
                TextButton(onClick = {
                    country = AuthorConfig.TSUJ_COUNTRY
                    institution = AuthorConfig.TSUJ_NAME
                }) { Text("Use ${AuthorConfig.TSUJ_NAME}") }
                OutlinedTextField(country, { country = it.take(60) }, label = { Text("Country") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(institution, { institution = it.take(120) }, label = { Text("Institution (any school worldwide)") }, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                Text("Type of institution", fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.netscholar.app.data.RolesRepo.INSTITUTION_TYPES.forEach { t -> FilterChip(selected = institutionType == t, onClick = { institutionType = t }, label = { Text(t) }) }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(faculty, { faculty = it.take(100) }, label = { Text("Faculty") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(department, { department = it.take(100) }, label = { Text("Department") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            else -> {
                Text("Level", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LEVELS.forEach { l -> FilterChip(selected = level == l, onClick = { level = l }, label = { Text(l) }) }
                }
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Year of admission") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = accepted, onCheckedChange = { accepted = it })
                    Text("I accept the Terms & Conditions and Privacy Policy")
                }
            }
        }

        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(24.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) {
                OutlinedButton(onClick = { error = null; step -= 1 }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Back") }
            }
            Button(
                enabled = !busy,
                modifier = Modifier.weight(1f),
                onClick = {
                    val problem = validate(step)
                    if (problem != null) { error = problem; return@Button }
                    error = null
                    scope.launch {
                        busy = true
                        try {
                            if (step == 0) {
                                if (Repo.usernameTaken(username)) error = "That username is taken. Try another."
                                else step = 1
                            } else if (step == 1) {
                                step = 2
                            } else {
                                val draft = Draft(
                                    fullName.trim(), username, country.trim(), institution.trim(),
                                    faculty.trim(), department.trim(), level, year.trim(), institutionType
                                )
                                onDone(Repo.createProfile(user, draft))
                            }
                        } catch (e: Exception) {
                            error = Repo.friendly(e)
                        }
                        busy = false
                    }
                }
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text(if (step == 2) "Submit" else "Next")
            }
        }
        TextButton(onClick = onSignOut, enabled = !busy) { Text("Use a different account") }
    }
}
