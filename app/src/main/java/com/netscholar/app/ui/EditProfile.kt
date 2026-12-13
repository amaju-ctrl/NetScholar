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
import com.netscholar.app.data.LEVELS
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.RolesRepo
import kotlinx.coroutines.launch

/** Students move up levels and sometimes change department or faculty, so these can be edited any time. */
@Composable
fun EditProfileScreen(profile: Profile, onSaved: (Profile) -> Unit) {
    val scope = rememberCoroutineScope()
    var fullName by remember { mutableStateOf(profile.fullName) }
    var faculty by remember { mutableStateOf(profile.faculty) }
    var department by remember { mutableStateOf(profile.department) }
    var level by remember { mutableStateOf(profile.level) }
    var year by remember { mutableStateOf(profile.yearOfAdmission) }
    var type by remember { mutableStateOf(profile.institutionType) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Edit profile", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Update your level, faculty or department whenever they change.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(fullName, { fullName = it.take(80) }, label = { Text("Full name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(faculty, { faculty = it.take(100) }, label = { Text("Faculty") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(department, { department = it.take(100) }, label = { Text("Department") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Level", fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LEVELS.forEach { l -> FilterChip(selected = level == l, onClick = { level = l }, label = { Text(l) }) }
        }
        OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Year of admission") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Type of institution", fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RolesRepo.INSTITUTION_TYPES.forEach { t -> FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) }) }
        }
        Text("Your institution (${profile.institutionName}) cannot be changed here. Contact the admin if you moved schools.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = !busy, modifier = Modifier.fillMaxWidth(),
            onClick = {
                val problem = when {
                    fullName.trim().length !in 2..80 -> "Enter your full name (2-80 characters)."
                    faculty.trim().length !in 2..100 -> "Enter your faculty."
                    department.trim().length !in 2..100 -> "Enter your department."
                    !Regex("^\\d{4}$").matches(year) -> "Enter the year of admission, e.g. 2022."
                    else -> null
                }
                if (problem != null) { error = problem; return@Button }
                error = null
                scope.launch {
                    busy = true
                    try { onSaved(Repo.updateProfile(profile, fullName.trim(), faculty.trim(), department.trim(), level, year, type)) }
                    catch (e: Exception) { error = Repo.friendly(e) }
                    busy = false
                }
            }
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text("Save changes")
        }
    }
}
