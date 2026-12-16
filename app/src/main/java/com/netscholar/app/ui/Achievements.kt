@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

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
import com.netscholar.app.data.Achievements
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Stats
import com.netscholar.app.data.UserStats

/** Small badges earned by being active: posting, quizzes, comments and keeping a daily streak. */
@Composable
fun AchievementsScreen(me: Profile) {
    var stats by remember { mutableStateOf<UserStats?>(null) }
    LaunchedEffect(Unit) { stats = runCatching { Stats.load(me.userId) }.getOrNull() ?: UserStats() }
    val s = stats
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Achievements", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Be active to unlock badges. They show on your profile.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (s == null) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        if (s != null) {
            item {
                RoyalCard {
                    Text("🔥 ${s.streak}-day streak", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Best: ${s.bestStreak} days • Active on ${s.activeDays} days", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(Achievements.ALL, key = { it.id }) { a ->
                val v = a.value(s)
                val done = v >= a.target
                RoyalCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (done) a.emoji else "🔒", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.size(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.title, fontWeight = FontWeight.Bold)
                            Text(a.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("${minOf(v, a.target)}/${a.target}", style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { (v.toFloat() / a.target).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Unlocked badges as chips (used on profiles). */
@Composable
fun AchievementChips(ids: List<String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ids.take(12).forEach { Pill("${Achievements.emoji(it)} ${Achievements.title(it)}", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer) }
    }
}
