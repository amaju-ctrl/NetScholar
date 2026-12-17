@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.Blocks
import com.netscholar.app.data.GroupRepo
import com.netscholar.app.data.Institutions
import com.netscholar.app.data.LEVELS
import com.netscholar.app.data.People
import com.netscholar.app.data.Post
import com.netscholar.app.data.PostRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.PublicProfile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.SearchTokens
import com.netscholar.app.data.StudyGroup
import kotlinx.coroutines.launch

private val TABS = listOf("Materials", "People", "Groups", "Institutions")

/**
 * One search for everything: materials and questions (any department, level or institution), people, study groups
 * and institutions. Each search reads at most 50 items and only when the Search button is pressed.
 */
@Composable
fun SearchScreen(me: Profile, isAdmin: Boolean, onOpenUser: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var mine by remember { mutableStateOf(false) }
    var level by remember { mutableStateOf("All") }
    var dept by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("All") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var searched by remember { mutableStateOf(false) }
    var posts by remember { mutableStateOf<List<Post>>(emptyList()) }
    var people by remember { mutableStateOf<List<PublicProfile>>(emptyList()) }
    var groups by remember { mutableStateOf<List<StudyGroup>>(emptyList()) }
    var insts by remember { mutableStateOf<List<Institutions.Entry>>(emptyList()) }
    var pickedInst by remember { mutableStateOf<Institutions.Entry?>(null) }
    var instPeople by remember { mutableStateOf<List<PublicProfile>>(emptyList()) }
    var instGroups by remember { mutableStateOf<List<StudyGroup>>(emptyList()) }
    var detail by remember { mutableStateOf<Post?>(null) }
    var openGroup by remember { mutableStateOf<StudyGroup?>(null) }

    BackHandler(enabled = detail != null || openGroup != null) { detail = null; openGroup = null }
    detail?.let {
        PostDetailScreen(me, it, isAdmin, onPostChanged = { np -> detail = np }, onOpenUser = onOpenUser)
        return
    }
    openGroup?.let {
        GroupDetail(me, it, isAdmin, onChanged = {}, onDeleted = { openGroup = null })
        return
    }

    fun clearResults() { searched = false; posts = emptyList(); people = emptyList(); groups = emptyList(); insts = emptyList(); pickedInst = null; error = null }

    fun run() {
        val q = query.trim()
        if (loading) return
        if (tab != 3 && q.length < 2) { error = "Type at least 2 letters."; return }
        scope.launch {
            loading = true; error = null; pickedInst = null
            try {
                val words = q.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
                fun matches(text: String): Boolean {
                    val compact = text.lowercase().replace(Regex("\\s+"), "")
                    return words.all { it in compact }
                }
                when (tab) {
                    0 -> {
                        val word = SearchTokens.queryWord(q) ?: throw IllegalArgumentException("Try a longer word.")
                        var r = PostRepo.search(word, if (mine) me.institutionId else null)
                            .filter { matches("${it.title} ${it.courseName} ${it.description} ${it.category} ${it.department}") }
                        if (level != "All") r = r.filter { it.level == level || it.level == "All" }
                        if (dept.isNotBlank()) r = r.filter { it.department.contains(dept.trim(), true) }
                        if (kind == "Materials") r = r.filter { it.postType == "MATERIAL" }
                        if (kind == "Questions") r = r.filter { it.postType == "QUESTION" }
                        posts = r.filter { !Blocks.has(it.authorId) }
                    }
                    1 -> {
                        var r = People.searchUsername(q.lowercase().removePrefix("@")).filter { it.userId != me.userId }
                        if (mine) r = r.filter { it.institutionId == me.institutionId }
                        if (level != "All") r = r.filter { it.level == level }
                        if (dept.isNotBlank()) r = r.filter { it.department.contains(dept.trim(), true) }
                        people = r.filter { !Blocks.has(it.userId) }
                    }
                    2 -> {
                        val word = SearchTokens.queryWord(q) ?: throw IllegalArgumentException("Try a longer word.")
                        var r = GroupRepo.search(word, if (mine) me.institutionId else null)
                            .filter { matches("${it.name} ${it.description} ${it.department} ${it.faculty}") }
                        if (level != "All") r = r.filter { it.level == level || it.level == "All" }
                        if (dept.isNotBlank()) r = r.filter { it.department.contains(dept.trim(), true) }
                        groups = r
                    }
                    else -> {
                        val all = Institutions.load(ctx)
                        insts = all.filter { (q.isBlank() || it.name.contains(q, true)) && (dept.isBlank() || it.country.contains(dept.trim(), true)) }.take(40)
                    }
                }
                searched = true
            } catch (e: IllegalArgumentException) { error = e.message }
            catch (e: Exception) { error = Repo.friendly(e) }
            loading = false
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TABS.forEachIndexed { i, t -> FilterChip(selected = tab == i, onClick = { tab = i; clearResults() }, label = { Text(t) }) }
            }
        }
        item {
            OutlinedTextField(
                query, { query = it.take(60) },
                label = { Text(when (tab) { 0 -> "Search materials, handouts, questions, course codes"; 1 -> "Search people by username"; 2 -> "Search study groups"; else -> "Search institutions by name" }) },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
        }
        if (tab != 3) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = mine, onClick = { mine = true }, label = { Text("My institution") })
                    FilterChip(selected = !mine, onClick = { mine = false }, label = { Text("Everywhere") })
                }
            }
            if (tab == 0) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("All", "Materials", "Questions").forEach { k -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k) }) }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf("All") + LEVELS).forEach { l -> FilterChip(selected = level == l, onClick = { level = l }, label = { Text(if (l == "All") "Any level" else l) }) }
                }
            }
        }
        item {
            OutlinedTextField(
                dept, { dept = it.take(60) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(if (tab == 3) "Country (optional)" else "Department (optional)") }
            )
        }
        item {
            Button(enabled = !loading, modifier = Modifier.fillMaxWidth(), onClick = { run() }) {
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("Search")
            }
        }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        val empty = when (tab) { 0 -> posts.isEmpty(); 1 -> people.isEmpty(); 2 -> groups.isEmpty(); else -> insts.isEmpty() }
        if (searched && empty && error == null) {
            item { Text("Nothing found. Try one main word (for example the course code). Older posts made before search was added may not appear.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }

        if (tab == 0) items(posts, key = { it.id }) { p ->
            RoyalCard {
                Text(p.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(p.courseName, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(if (p.postType == "QUESTION") "Question" else p.category, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    Pill(if (p.level == "All") "All levels" else "Level ${p.level}", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.department.isNotBlank()) Pill(p.department, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    if (p.locked) Pill("🔒 Locked", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StarRow(p.averageRating, size = 14.dp)
                    Spacer(Modifier.size(6.dp))
                    Text("by @${p.authorUsername}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                Button(onClick = { detail = p }) { Text("Open post") }
            }
        }

        if (tab == 1) items(people, key = { it.userId }) { p ->
            PersonCard(p, isMe = true, following = false, busy = false, onToggle = {}, onOpen = { onOpenUser(p.userId) })
        }

        if (tab == 2) items(groups, key = { it.id }) { g -> GroupResultCard(g) { openGroup = g } }

        if (tab == 3) {
            items(insts, key = { it.country + it.name }) { e ->
                RoyalCard {
                    Text(e.name, fontWeight = FontWeight.Bold)
                    Text(e.country, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = {
                        scope.launch {
                            loading = true; error = null; pickedInst = e
                            try {
                                val id = Repo.institutionId(e.country, e.name)
                                instPeople = People.byInstitution(id)
                                instGroups = GroupRepo.fetch(id, null).groups
                            } catch (ex: Exception) { error = Repo.friendly(ex) }
                            loading = false
                        }
                    }) { Text("See students and groups here") }
                }
            }
            pickedInst?.let { pi ->
                item { Text("At ${pi.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
                if (instPeople.isEmpty() && instGroups.isEmpty()) item { Text("Nobody from this school has joined NetScholar yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(instPeople.filter { it.userId != me.userId }, key = { "p" + it.userId }) { p ->
                    PersonCard(p, isMe = true, following = false, busy = false, onToggle = {}, onOpen = { onOpenUser(p.userId) })
                }
                items(instGroups, key = { "g" + it.id }) { g -> GroupResultCard(g) { openGroup = g } }
            }
        }
    }
}

@Composable
private fun GroupResultCard(g: StudyGroup, onOpen: () -> Unit) {
    RoyalCard {
        g.photoUrl?.let { QuizHeader(g.name, g.department, it, 90.dp); Spacer(Modifier.height(6.dp)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(g.name, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Pill(if (g.visibility == "private") "Private" else "Public", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Text(g.description, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("${g.memberCount} members • ${g.department}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Button(onClick = onOpen) { Text("Open group") }
    }
}
