@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.netscholar.app.data.GroupRepo
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.StudyGroup
import kotlinx.coroutines.launch

/** For the group admin: see everyone in the group, remove someone, or hand the group over to another member. */
@Composable
fun MembersPanel(group: StudyGroup, me: Profile, onChanged: () -> Unit, onHandedOver: () -> Unit) {
    val scope = rememberCoroutineScope()
    var members by remember { mutableStateOf<List<GroupRepo.Member>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var confirmHand by remember { mutableStateOf<GroupRepo.Member?>(null) }

    LaunchedEffect(group.id) { try { members = GroupRepo.members(group.id) } catch (e: Exception) { error = Repo.friendly(e); members = emptyList() } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Members (${members?.size ?: "..."})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        if (members == null) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        items(members.orEmpty(), key = { it.userId }) { m ->
            RoyalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(m.fullName + if (m.userId == group.creatorId) "  (admin)" else "", fontWeight = FontWeight.Bold)
                        Text("@${m.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (m.userId != me.userId) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = busyId != m.userId, onClick = {
                            scope.launch {
                                busyId = m.userId
                                try { GroupRepo.removeMember(group.id, m.userId); members = members?.filter { it.userId != m.userId }; onChanged() }
                                catch (e: Exception) { error = Repo.friendly(e) }
                                busyId = null
                            }
                        }) { Text("Remove") }
                        TextButton(enabled = busyId != m.userId, onClick = { confirmHand = m }) { Text("Make admin") }
                    }
                }
            }
        }
    }

    confirmHand?.let { m ->
        AlertDialog(
            onDismissRequest = { confirmHand = null },
            title = { Text("Hand over this group?") },
            text = { Text("@${m.username} becomes the group admin and you become a normal member.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmHand = null
                    scope.launch { try { GroupRepo.handOver(group.id, m); onHandedOver() } catch (e: Exception) { error = Repo.friendly(e) } }
                }) { Text("Hand over") }
            },
            dismissButton = { TextButton(onClick = { confirmHand = null }) { Text("Cancel") } }
        )
    }
}
