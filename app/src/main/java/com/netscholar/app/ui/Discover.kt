@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.netscholar.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.People
import com.netscholar.app.data.Profile
import com.netscholar.app.data.PublicProfile
import com.netscholar.app.data.Repo
import kotlinx.coroutines.launch

private enum class Mode(val label: String) {
    Interest("Interests"), Username("Username"), Institution("My institution"), Country("Country")
}

@Composable
fun DiscoverScreen(me: Profile, onOpenUser: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(Mode.Interest) }
    var text by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PublicProfile>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var following by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busyId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(me.userId) { following = runCatching { People.myFollowing(me.userId) }.getOrDefault(emptySet()) }

    fun runSearch(query: String) {
        if (loading) return
        scope.launch {
            loading = true; error = null
            try {
                val found = when (mode) {
                    Mode.Interest -> {
                        val tag = normalizeTag(query)
                        require(tag.length >= 2) { "Type an interest, for example: coding" }
                        People.searchInterest(tag)
                    }
                    Mode.Username -> {
                        val q = query.trim().lowercase()
                        require(q.length >= 2) { "Type at least 2 letters of a username." }
                        People.searchUsername(q)
                    }
                    Mode.Institution -> People.byInstitution(me.institutionId)
                    Mode.Country -> {
                        val c = query.trim()
                        require(c.length >= 2) { "Enter a country name, for example: Nigeria" }
                        People.byCountry(c)
                    }
                }
                results = found.filter { it.userId != me.userId }
                searched = true
            } catch (e: IllegalArgumentException) {
                error = e.message
            } catch (e: Exception) {
                error = Repo.friendly(e)
            }
            loading = false
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Find people", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Network with students who share your interests.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Mode.entries.forEach { m ->
                    FilterChip(selected = mode == m, onClick = {
                        mode = m; results = emptyList(); searched = false; error = null
                        text = if (m == Mode.Country) me.country else ""
                    }, label = { Text(m.label) })
                }
            }
        }
        if (mode != Mode.Institution) {
            item {
                OutlinedTextField(
                    text, { text = it.take(60) },
                    label = {
                        Text(when (mode) {
                            Mode.Interest -> "Interest (e.g. coding)"
                            Mode.Username -> "Username starts with..."
                            else -> "Country"
                        })
                    },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (mode == Mode.Interest) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    COMMON_INTERESTS.forEach { t ->
                        FilterChip(selected = normalizeTag(text) == t, onClick = { text = t; runSearch(t) }, label = { Text(prettyTag(t)) })
                    }
                }
            }
        }
        item {
            Button(onClick = { runSearch(text) }, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text(if (mode == Mode.Institution) "Show students at ${me.institutionName.take(30)}" else "Search")
            }
        }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        if (searched && results.isEmpty() && error == null) {
            item { Text("No students found. Try another search. (Showing up to 20 results.)", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(results, key = { it.userId }) { p ->
            PersonCard(
                p = p, isMe = false, following = p.userId in following, busy = busyId == p.userId,
                onToggle = {
                    scope.launch {
                        busyId = p.userId
                        try {
                            val now = People.toggleFollow(me, p.userId, p.userId in following)
                            following = if (now) following + p.userId else following - p.userId
                        } catch (e: Exception) { error = Repo.friendly(e) }
                        busyId = null
                    }
                },
                onOpen = { onOpenUser(p.userId) }
            )
        }
    }
}
