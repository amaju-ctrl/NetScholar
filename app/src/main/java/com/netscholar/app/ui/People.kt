@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.netscholar.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.DocumentSnapshot
import com.netscholar.app.data.Blocks
import com.netscholar.app.data.People
import com.netscholar.app.data.Profile
import com.netscholar.app.data.PublicProfile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.toPublic
import com.netscholar.app.ui.theme.Palette
import kotlinx.coroutines.launch

val COMMON_INTERESTS = listOf(
    "coding", "graphics design", "cybersecurity", "artificial intelligence", "data science",
    "ui/ux", "mathematics", "medicine", "law", "entrepreneurship"
)

/** Tags are stored lowercase so searches match: "Graphics Design " -> "graphics design". */
fun normalizeTag(raw: String): String =
    raw.lowercase().filter { it.isLetterOrDigit() || it == ' ' || it in "+#/.-" }
        .trim().replace(Regex("\\s+"), " ").take(30)

fun prettyTag(t: String): String = when (t) {
    "ui/ux" -> "UI/UX"
    else -> t.split(" ").joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
}

@Composable
internal fun InterestChips(tags: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tags.forEach { Pill(prettyTag(it), MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer) }
    }
}

@Composable
internal fun PersonCard(p: PublicProfile, isMe: Boolean, following: Boolean, busy: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    RoyalCard(Modifier.clickable(onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.photoUrl, p.fullName, 48.dp)
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.fullName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${p.username} • ${p.institutionName}", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                if (p.interests.isNotEmpty()) {
                    Text(p.interests.take(3).joinToString(", ") { prettyTag(it) }, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                }
            }
            if (!isMe) {
                Spacer(Modifier.size(8.dp))
                if (following) OutlinedButton(onClick = onToggle, enabled = !busy) { Text("Following") }
                else Button(onClick = onToggle, enabled = !busy) { Text("Follow") }
            }
        }
    }
}

@Composable
private fun PStat(label: String, value: Long, onClick: (() -> Unit)?) {
    Column(
        Modifier.clickable(enabled = onClick != null) { onClick?.invoke() }.padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ProfileBody(
    p: PublicProfile, isMe: Boolean, following: Boolean, busy: Boolean, error: String?,
    onToggle: () -> Unit, onMessage: () -> Unit, onEditInterests: () -> Unit, onFollowers: () -> Unit, onFollowing: () -> Unit,
    onEditProfile: (() -> Unit)? = null,
    onBlock: (() -> Unit)? = null, blocked: Boolean = false
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        RoyalCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(p.photoUrl, p.fullName, 64.dp)
                Spacer(Modifier.size(16.dp))
                Column {
                    Text(p.fullName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("@${p.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.ambassador) BadgePill("Ambassador", "ambassador")
                if (p.courseRep != null) BadgePill(com.netscholar.app.data.RepRepo.label(p.courseRep) + " • " + p.repDepartment.orEmpty(), "rep_" + p.courseRep)
                if (p.association != null) BadgePill(com.netscholar.app.data.RolesRepo.label(p.association) + " (Alumni Association)", p.association)
                if (p.studentVerified) BadgePill("Verified Student", "verified")
                if (p.contributorGranted || p.totalUploads >= 5) BadgePill("Consistent Contributor", "contributor")
                Pill("Level ${p.level}", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                PStat("Followers", p.followersCount, onFollowers)
                PStat("Following", p.followingCount, onFollowing)
                PStat("Uploads", p.totalUploads, null)
            }
            if (!isMe) {
                Spacer(Modifier.height(8.dp))
                if (following) OutlinedButton(onClick = onToggle, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Following (tap to unfollow)") }
                else Button(onClick = onToggle, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Follow") }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onMessage, modifier = Modifier.fillMaxWidth()) { Text("Message") }
                if (onBlock != null) TextButton(onClick = onBlock) { Text(if (blocked) "Unblock" else "Block", color = MaterialTheme.colorScheme.error) }
            }
            if (isMe && onEditProfile != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onEditProfile, modifier = Modifier.fillMaxWidth()) { Text("Edit profile") }
            }
            error?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.error) }
        }
        RoyalCard {
            Text("Academic details", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            InfoRow("Institution", p.institutionName)
            InfoRow("Country", p.country)
            InfoRow("Faculty", p.faculty)
            InfoRow("Department", p.department)
            InfoRow("Admitted", p.yearOfAdmission)
            InfoRow("Institution type", p.institutionType)
        }
        if (p.achievements.isNotEmpty()) {
            RoyalCard {
                Text("Achievements", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                AchievementChips(p.achievements)
            }
        }
        RoyalCard {
            Text("Interests", fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (p.interests.isEmpty()) {
                Text(if (isMe) "Add interests so students with the same passions can find and follow you." else "No interests added yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                InterestChips(p.interests)
            }
            if (isMe) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onEditInterests) { Text(if (p.interests.isEmpty()) "Add interests" else "Edit interests") }
            }
        }
    }
}

@Composable
private fun InterestEditor(initial: List<String>, error: String?, busy: Boolean, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val selected = remember { mutableStateListOf<String>().apply { addAll(initial) } }
    var custom by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your interests") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${selected.size}/${People.MAX_INTERESTS} selected", color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (COMMON_INTERESTS + selected.filter { it !in COMMON_INTERESTS }).forEach { t ->
                        FilterChip(
                            selected = t in selected,
                            onClick = { if (t in selected) selected.remove(t) else if (selected.size < People.MAX_INTERESTS) selected.add(t) },
                            label = { Text(prettyTag(t)) }
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(custom, { custom = it.take(30) }, label = { Text("Add your own") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        val t = normalizeTag(custom)
                        if (t.length >= 2 && t !in selected && selected.size < People.MAX_INTERESTS) { selected.add(t); custom = "" }
                    }) { Text("Add") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = { onSave(selected.toList()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun MyProfileScreen(profile: Profile, onOpenUser: (String) -> Unit, onEditProfile: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var pub by remember { mutableStateOf(profile.toPublic()) }
    var list by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // One read on open to show fresh follower counts and interests.
    LaunchedEffect(profile.userId) { runCatching { People.profile(profile.userId) }.getOrNull()?.let { pub = it } }
    BackHandler(enabled = list != null) { list = null }

    val kind = list
    if (kind != null) {
        PeopleListScreen(profile, profile.userId, kind, onOpenUser)
    } else {
        ProfileBody(
            p = pub, isMe = true, following = false, busy = false, error = null,
            onToggle = {}, onMessage = {}, onEditInterests = { error = null; editing = true },
            onFollowers = { list = "followers" }, onFollowing = { list = "following" },
            onEditProfile = onEditProfile
        )
    }
    if (editing) {
        InterestEditor(pub.interests, error, busy, onDismiss = { editing = false }) { tags ->
            scope.launch {
                busy = true; error = null
                try { People.saveInterests(profile.userId, tags); pub = pub.copy(interests = tags); editing = false }
                catch (e: Exception) { error = Repo.friendly(e) }
                busy = false
            }
        }
    }
}

@Composable
fun UserProfileScreen(me: Profile, userId: String, onOpenUser: (String) -> Unit, onMessage: (String) -> Unit) {
    if (userId == me.userId) { MyProfileScreen(me, onOpenUser); return }

    val scope = rememberCoroutineScope()
    var pub by remember(userId) { mutableStateOf<PublicProfile?>(null) }
    var following by remember(userId) { mutableStateOf(false) }
    var loading by remember(userId) { mutableStateOf(true) }
    var busy by remember(userId) { mutableStateOf(false) }
    var error by remember(userId) { mutableStateOf<String?>(null) }
    var list by remember(userId) { mutableStateOf<String?>(null) }
    var blocked by remember(userId) { mutableStateOf(Blocks.has(userId)) }

    LaunchedEffect(userId) {
        loading = true
        try {
            pub = People.profile(userId)
            following = userId in People.myFollowing(me.userId)
            if (pub == null) error = "This profile is no longer available."
        } catch (e: Exception) { error = Repo.friendly(e) }
        loading = false
    }
    BackHandler(enabled = list != null) { list = null }

    val p = pub
    val kind = list
    when {
        loading -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator() }
        p == null -> Text(error ?: "Profile not found.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
        kind != null -> PeopleListScreen(me, userId, kind, onOpenUser)
        else -> ProfileBody(
            p = p, isMe = false, following = following, busy = busy, error = error,
            onToggle = {
                scope.launch {
                    busy = true; error = null
                    try {
                        val now = People.toggleFollow(me, userId, following)
                        following = now
                        pub = p.copy(followersCount = (p.followersCount + if (now) 1 else -1).coerceAtLeast(0))
                    } catch (e: Exception) { error = Repo.friendly(e) }
                    busy = false
                }
            },
            onMessage = { onMessage(userId) },
            onBlock = {
                scope.launch {
                    try { if (blocked) Blocks.unblock(me, userId) else Blocks.block(me, p); blocked = !blocked }
                    catch (e: Exception) { error = Repo.friendly(e) }
                }
            },
            blocked = blocked,
            onEditInterests = {},
            onFollowers = { list = "followers" },
            onFollowing = { list = "following" }
        )
    }
}

@Composable
private fun PeopleListScreen(me: Profile, userId: String, kind: String, onOpenUser: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val people = remember(userId, kind) { mutableStateListOf<PublicProfile>() }
    var cursor by remember(userId, kind) { mutableStateOf<DocumentSnapshot?>(null) }
    var end by remember(userId, kind) { mutableStateOf(false) }
    var loading by remember(userId, kind) { mutableStateOf(false) }
    var error by remember(userId, kind) { mutableStateOf<String?>(null) }
    var following by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busyId by remember { mutableStateOf<String?>(null) }

    fun load(reset: Boolean) {
        if (loading) return
        scope.launch {
            loading = true
            try {
                following = People.myFollowing(me.userId)
                val page = People.idsOf(userId, kind, if (reset) null else cursor)
                if (reset) people.clear()
                people.addAll(People.profiles(page.ids))
                cursor = page.cursor ?: cursor
                end = page.end
                error = null
            } catch (e: Exception) { error = Repo.friendly(e) }
            loading = false
        }
    }
    LaunchedEffect(userId, kind) { load(true) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(if (kind == "followers") "Followers" else "Following", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        if (!loading && people.isEmpty() && error == null) item { Text("Nobody here yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(people, key = { it.userId }) { p ->
            PersonCard(
                p = p, isMe = p.userId == me.userId, following = p.userId in following, busy = busyId == p.userId,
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
        item {
            if (loading) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            else if (!end && people.isNotEmpty()) OutlinedButton(onClick = { load(false) }, modifier = Modifier.fillMaxWidth()) { Text("Load more") }
        }
    }
}
