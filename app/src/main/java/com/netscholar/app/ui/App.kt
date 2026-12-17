@file:OptIn(ExperimentalMaterial3Api::class)

package com.netscholar.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.netscholar.app.alarm.EventAlarms
import com.netscholar.app.data.Blocks
import com.netscholar.app.data.GeminiStore
import com.netscholar.app.data.Stats
import com.netscholar.app.data.People
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.clearGoogleCredentials
import com.netscholar.app.ui.theme.NetScholarTheme
import com.netscholar.app.ui.theme.ThemeMode
import com.netscholar.app.ui.theme.ThemePrefs
import kotlinx.coroutines.launch

sealed interface Phase {
    data object Loading : Phase
    data object SignedOut : Phase
    data object Onboarding : Phase
    data class Ready(val profile: Profile) : Phase
    data class Failed(val message: String) : Phase
}

enum class Dest(val title: String, val icon: ImageVector, val tab: Boolean) {
    Feed("Feed", Icons.Filled.Home, true),
    Discover("Discover", Icons.Filled.Search, true),
    Create("Create", Icons.Filled.Add, true),
    Quizzes("Quizzes & Groups", Icons.AutoMirrored.Filled.List, true),
    Profile("Profile", Icons.Filled.Person, true),
    Achievements("Achievements", Icons.Filled.Star, false),
    Blocked("Blocked people", Icons.Filled.Lock, false),
    Timetable("My Lectures Timetable", Icons.Filled.DateRange, false),
    Search("Search", Icons.Filled.Search, false),
    Learning("Google Learning Hub", Icons.Filled.DateRange, false),
    Assistant("AI Study Assistant", Icons.Filled.Face, false),
    Notifications("Notifications", Icons.Filled.Notifications, false),
    Events("Events", Icons.Filled.Notifications, false),
    Messages("Messages", Icons.AutoMirrored.Filled.Send, false),
    Alumni("Alumni Association", Icons.Filled.Face, false),
    Ambassador("Ambassador Desk", Icons.Filled.Check, false),
    EditProfile("Edit profile", Icons.Filled.Person, false),
    Saved("Saved", Icons.Filled.Star, false),
    Admin("Admin Dashboard", Icons.Filled.Check, false),
    Settings("Settings & Theme", Icons.Filled.Settings, false),
    Feedback("Feedback", Icons.Filled.Email, false),
    Privacy("Privacy Policy", Icons.Filled.Lock, false),
    Terms("Terms & Conditions", Icons.Filled.Info, false),
    About("About the Author", Icons.Filled.Info, false)
}

@Composable
fun NetScholarApp() {
    val ctx = LocalContext.current
    var themeMode by remember { mutableStateOf(ThemePrefs.get(ctx)) }
    NetScholarTheme(themeMode) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            UpdateGate { AppRoot(themeMode) { m -> ThemePrefs.set(ctx, m); themeMode = m } }
        }
    }
}

@Composable
private fun AppRoot(themeMode: ThemeMode, onTheme: (ThemeMode) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf<Phase>(Phase.Loading) }

    suspend fun resolve() {
        phase = Phase.Loading
        phase = try {
            val u = Repo.auth.currentUser
            if (u == null) {
                Phase.SignedOut
            } else {
                val p = Repo.loadProfile(u.uid)
                when {
                    p == null -> Phase.Onboarding
                    p.suspended -> Phase.Failed("Your account has been suspended. Contact the admin if you think this is a mistake.")
                    else -> Phase.Ready(runCatching { Repo.syncPhoto(p) }.getOrDefault(p))
                }
            }
        } catch (e: Exception) {
            Phase.Failed(Repo.friendly(e))
        }
    }

    fun signOut() {
        scope.launch {
            Repo.auth.signOut()
            People.clearCache()
            Blocks.clear()
            EventAlarms.cancelAll(ctx)
            GeminiStore.clearAll(ctx)
            clearGoogleCredentials(ctx)
            phase = Phase.SignedOut
        }
    }

    LaunchedEffect(Unit) { resolve() }

    when (val p = phase) {
        Phase.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                NetScholarLogo(88.dp)
                Spacer(Modifier.height(20.dp))
                CircularProgressIndicator()
            }
        }
        Phase.SignedOut -> SignInScreen(onSignedIn = { scope.launch { resolve() } })
        Phase.Onboarding -> {
            val user = Repo.auth.currentUser
            if (user == null) phase = Phase.SignedOut
            else OnboardingScreen(user, onDone = { phase = Phase.Ready(it) }, onSignOut = ::signOut)
        }
        is Phase.Failed -> Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(p.message, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { scope.launch { resolve() } }) { Text("Try again") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = ::signOut) { Text("Sign out") }
        }
        is Phase.Ready -> MainShell(p.profile, themeMode, onTheme, ::signOut)
    }
}

@Composable
private fun MainShell(initialProfile: Profile, themeMode: ThemeMode, onTheme: (ThemeMode) -> Unit, onSignOut: () -> Unit) {
    var profile by remember(initialProfile) { mutableStateOf(initialProfile) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var dest by rememberSaveable { mutableStateOf(Dest.Feed) }
    var global by rememberSaveable { mutableStateOf(false) }
    val isAdmin = Repo.isAdmin()
    val ctx = LocalContext.current
    val notif = remember { NotifState() }
    LaunchedEffect(profile.userId, isAdmin) { notif.refresh(ctx, profile, isAdmin) }
    LaunchedEffect(profile.userId) {
        runCatching { Blocks.load(profile.userId) }
        runCatching { Stats.checkIn(profile) }
    }
    val userStack = remember { mutableStateListOf<String>() }
    var dmTarget by remember { mutableStateOf<String?>(null) }
    fun openUser(id: String) { userStack.add(id) }

    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    BackHandler(enabled = !drawerState.isOpen && dest != Dest.Feed) { dest = Dest.Feed }
    BackHandler(enabled = !drawerState.isOpen && userStack.isNotEmpty()) { userStack.removeAt(userStack.lastIndex) }

    fun go(d: Dest) { userStack.clear(); dest = d; scope.launch { drawerState.close() } }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(profile.photoUrl, profile.fullName, 44.dp)
                        Spacer(Modifier.size(12.dp))
                        Column {
                            Text("NetScholar", style = MaterialTheme.typography.titleMedium)
                            Text("@${profile.username}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider()
                    if (isAdmin) {
                        NavigationDrawerItem(label = { Text(Dest.Admin.title) }, selected = dest == Dest.Admin, onClick = { go(Dest.Admin) }, icon = { Icon(Dest.Admin.icon, null) })
                    }
                    if (profile.ambassador) {
                        NavigationDrawerItem(label = { Text(Dest.Ambassador.title) }, selected = dest == Dest.Ambassador, onClick = { go(Dest.Ambassador) }, icon = { Icon(Dest.Ambassador.icon, null) })
                    }
                    NavigationDrawerItem(
                        label = { Text(if (global) "Viewing: Explore Global (tap for My Institution)" else "Viewing: My Institution (tap for Global)") },
                        selected = false,
                        onClick = { global = !global; scope.launch { drawerState.close() } },
                        icon = { Icon(Icons.Filled.Search, null) }
                    )
                    listOf(Dest.Timetable, Dest.Achievements, Dest.Blocked, Dest.Search, Dest.Learning, Dest.Assistant, Dest.Alumni, Dest.Events, Dest.Messages, Dest.Saved, Dest.Settings, Dest.Feedback, Dest.Privacy, Dest.Terms, Dest.About).forEach { d ->
                        NavigationDrawerItem(label = { Text(d.title) }, selected = dest == d, onClick = { go(d) }, icon = { Icon(d.icon, null) })
                    }
                    HorizontalDivider()
                    NavigationDrawerItem(
                        label = { Text("Sign out") }, selected = false,
                        onClick = { scope.launch { drawerState.close() }; onSignOut() },
                        icon = { Icon(Icons.AutoMirrored.Filled.ExitToApp, null) }
                    )
                }
            }
        }
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NetScholarLogo(30.dp)
                            Spacer(Modifier.size(10.dp))
                            Text(dest.title)
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) { Icon(Icons.Filled.Menu, "Menu") }
                    },
                    actions = {
                        IconButton(onClick = { userStack.clear(); dest = Dest.Search }) { Icon(Icons.Filled.Search, "Search") }
                        if (isAdmin) IconButton(onClick = { userStack.clear(); dest = Dest.Admin }) { Icon(Icons.Filled.Lock, "Admin dashboard") }
                        IconButton(onClick = { userStack.clear(); dest = Dest.Notifications }) {
                            val unread = notif.unread(ctx)
                            BadgedBox(badge = { if (unread > 0) Badge { Text("$unread") } }) { Icon(Icons.Filled.Notifications, "Notifications") }
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    Dest.entries.filter { it.tab }.forEach { d ->
                        NavigationBarItem(
                            selected = dest == d, onClick = { userStack.clear(); dest = d },
                            icon = { Icon(d.icon, d.title) },
                            label = { Text(if (d == Dest.Quizzes) "Quizzes" else d.title) }
                        )
                    }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                val viewing = userStack.lastOrNull()
                if (viewing != null) {
                    UserProfileScreen(profile, viewing, ::openUser) { id -> userStack.clear(); dmTarget = id; dest = Dest.Messages }
                } else when (dest) {
                    Dest.Feed -> FeedScreen(profile, global, isAdmin, ::openUser) { dest = Dest.Events }
                    Dest.Discover -> DiscoverScreen(profile, ::openUser)
                    Dest.Create -> CreateScreen(profile)
                    Dest.Quizzes -> QuizzesAndGroupsScreen(profile, isAdmin)
                    Dest.Profile -> MyProfileScreen(profile, ::openUser) { dest = Dest.EditProfile }
                    Dest.Notifications -> NotificationsScreen(notif, profile, isAdmin, onOpenFeed = { dest = Dest.Feed }, onOpenAdmin = { dest = Dest.Admin })
                    Dest.Achievements -> AchievementsScreen(profile)
                    Dest.Blocked -> BlockedScreen(profile)
                    Dest.Timetable -> TimetableScreen(profile, isAdmin)
                    Dest.Search -> SearchScreen(profile, isAdmin, ::openUser)
                    Dest.Alumni -> AlumniScreen(profile)
                    Dest.Ambassador -> if (profile.ambassador) AmbassadorDeskScreen(profile) else Text("Ambassadors only.", Modifier.padding(24.dp))
                    Dest.EditProfile -> EditProfileScreen(profile) { profile = it; dest = Dest.Profile }
                    Dest.Learning -> LearningHubScreen { dest = Dest.Assistant }
                    Dest.Assistant -> AssistantScreen()
                    Dest.Events -> EventsScreen(profile, isAdmin)
                    Dest.Messages -> MessagesScreen(profile, dmTarget) { dmTarget = null }
                    Dest.Saved -> SavedScreen(profile)
                    Dest.Admin -> if (isAdmin) AdminScreen() else Text("Admins only.", Modifier.padding(24.dp))
                    Dest.Settings -> SettingsScreen(profile, themeMode, onTheme, onSignOut)
                    Dest.Feedback -> FeedbackScreen(profile)
                    Dest.Privacy -> LegalScreen(PRIVACY_SECTIONS)
                    Dest.Terms -> LegalScreen(TERMS_SECTIONS)
                    Dest.About -> AboutScreen()
                }
            }
        }
    }
}
