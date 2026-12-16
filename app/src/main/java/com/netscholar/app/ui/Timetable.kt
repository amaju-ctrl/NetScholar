@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.netscholar.app.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.netscholar.app.data.ClashException
import com.netscholar.app.data.Drive
import com.netscholar.app.data.ImageUtils
import com.netscholar.app.data.LEVELS
import com.netscholar.app.data.Lecture
import com.netscholar.app.data.LectureFollow
import com.netscholar.app.data.LectureInput
import com.netscholar.app.data.Profile
import com.netscholar.app.data.Repo
import com.netscholar.app.data.Timetable
import com.netscholar.app.data.Venue
import com.netscholar.app.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun startOfToday() = Timetable.startOfDay(System.currentTimeMillis())

private fun plusDays(day: Long, n: Int): Long =
    Calendar.getInstance().apply { timeInMillis = day; add(Calendar.DAY_OF_YEAR, n) }.timeInMillis

private fun isSunday(day: Long) = Calendar.getInstance().apply { timeInMillis = day }.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY

private fun dayLabel(day: Long, pattern: String = "EEE d MMM") = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(day))

private fun pickDay(ctx: Context, onPicked: (Long) -> Unit) {
    val c = Calendar.getInstance()
    DatePickerDialog(ctx, { _, y, m, d ->
        onPicked(Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis)
    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply { datePicker.minDate = startOfToday() }.show()
}

private fun pickClock(ctx: Context, onPicked: (Int) -> Unit) {
    TimePickerDialog(ctx, { _, h, m -> onPicked(h * 60 + m) }, 8, 0, DateFormat.is24HourFormat(ctx)).show()
}

private val STATUS_COLORS = mapOf(
    "Ongoing" to androidx.compose.ui.graphics.Color(0xFF2E9E5B), "Upcoming" to androidx.compose.ui.graphics.Color(0xFF2563EB),
    "Ended" to androidx.compose.ui.graphics.Color(0xFF6B7280), "Cancelled" to androidx.compose.ui.graphics.Color(0xFFD64545),
    "Adjourned" to androidx.compose.ui.graphics.Color(0xFFD97706)
)

/** My Lectures Timetable: one place per institution for lectures, tests, exams and events, with no venue clashes. */
@Composable
fun TimetableScreen(me: Profile, isAdmin: Boolean) {
    var mode by remember { mutableStateOf("list") } // list, create, desk
    var deskFor by remember { mutableStateOf<Lecture?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    BackHandler(enabled = mode != "list") { mode = "list" }
    when (mode) {
        "create" -> CreateLectureScreen(me, onDone = { mode = "list"; refresh++ })
        "desk" -> deskFor?.let { VenueDeskScreen(me, it) }
        else -> TimetableList(me, isAdmin, refresh, onCreate = { mode = "create" }, onDesk = { deskFor = it; mode = "desk" })
    }
}

@Composable
private fun TimetableList(me: Profile, isAdmin: Boolean, refresh: Int, onCreate: () -> Unit, onDesk: (Lecture) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val days = remember {
        val out = mutableListOf<Long>(); var d = startOfToday()
        while (out.size < 7) { if (!isSunday(d)) out += d; d = plusDays(d, 1) }
        out
    }
    var selected by remember { mutableStateOf<Long?>(days.first()) } // null = the whole week
    var all by remember { mutableStateOf<List<Lecture>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    var level by remember { mutableStateOf("All") }
    var dept by remember { mutableStateOf("") }
    var following by remember { mutableStateOf(LectureFollow.followed(ctx).keys) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var noteFor by remember { mutableStateOf<Pair<Lecture, String>?>(null) }
    var noteText by remember { mutableStateOf("") }
    var moveFor by remember { mutableStateOf<Lecture?>(null) }
    var venues by remember { mutableStateOf<List<Venue>>(emptyList()) }
    var delFor by remember { mutableStateOf<Lecture?>(null) }
    val isRep = me.courseRep != null
    val now = System.currentTimeMillis()

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun load() {
        scope.launch {
            loading = true; error = null
            try {
                val keys = (selected?.let { listOf(it) } ?: days).map { Timetable.dateKey(it) }
                all = keys.flatMap { Timetable.day(me.institutionId, it) }
                following = LectureFollow.followed(ctx).keys
            } catch (e: Exception) { error = Repo.friendly(e) }
            loading = false
        }
    }
    LaunchedEffect(selected, refresh) { load() }
    LaunchedEffect(Unit) { if (isRep) venues = runCatching { Timetable.venues(me.institutionId) }.getOrDefault(emptyList()) }

    val words = text.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
    val visible = all.filter { l ->
        val hay = "${l.venueName} ${l.courseCode} ${l.courseTitle} ${l.department} ${l.kind}".lowercase().replace(Regex("\\s+"), "")
        words.all { it in hay } &&
            (level == "All" || l.level == level || l.level == "All") &&
            (dept.isBlank() || l.department.contains(dept.trim(), true))
    }.sortedWith(compareBy({ it.dateKey }, { it.startMin }))

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("My Lectures Timetable", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(me.institutionName, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (isRep) Button(onClick = onCreate) { Text("Add") }
            }
            if (isRep) Text("You are the ${RepLabel(me.courseRep)} for ${me.repDepartment}. Only course reps can add or change lectures.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = selected == null, onClick = { selected = null }, label = { Text("This week") })
                days.forEach { d -> FilterChip(selected = selected == d, onClick = { selected = d }, label = { Text(dayLabel(d, "EEE d")) }) }
            }
        }
        item {
            OutlinedTextField(
                text, { text = it.take(60) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text("Search venue, course code or title (e.g. LT1 E, COM 203)") }
            )
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("All") + LEVELS).forEach { l -> FilterChip(selected = level == l, onClick = { level = l }, label = { Text(if (l == "All") "Any level" else l) }) }
            }
        }
        item { OutlinedTextField(dept, { dept = it.take(60) }, singleLine = true, label = { Text("Department (e.g. Computer Science)") }, modifier = Modifier.fillMaxWidth()) }
        error?.let { e -> item { Text(e, color = MaterialTheme.colorScheme.error) } }
        message?.let { m -> item { Text(m, color = MaterialTheme.colorScheme.tertiary) } }
        if (loading) item { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) }
        if (!loading && visible.isEmpty()) item { Text("Nothing scheduled for this selection.", color = MaterialTheme.colorScheme.onSurfaceVariant) }

        items(visible, key = { it.id }) { l ->
            val label = Timetable.statusLabel(l, now)
            val mine = isRep && me.repDepartment == l.department
            val isIn = l.id in following
            RoyalCard {
                when {
                    l.bannerUrl != null -> QuizHeader("${l.courseCode} • ${l.kind}", l.courseTitle, l.bannerUrl, 110.dp)
                    l.bg > 0 -> ColoredPanel(l.bg, "${l.courseCode} • ${l.kind}", l.courseTitle)
                    else -> { Text("${l.courseCode} • ${l.kind}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); Text(l.courseTitle) }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${dayLabel(l.startAtMs)} • ${Timetable.timeText(l.startMin)}", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Pill(label, STATUS_COLORS[label] ?: Palette.Indigo, androidx.compose.ui.graphics.Color.White)
                }
                Text("📍 ${l.venueName}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${l.department} • ${if (l.level == "All") "All levels" else "Level ${l.level}"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (l.note.isNotBlank()) Text("Note: ${l.note}", color = MaterialTheme.colorScheme.tertiary)
                Text("${l.interestedCount} interested", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val canJoin = label == "Upcoming" || label == "Ongoing"
                    if (canJoin || isIn) {
                        val toggle: () -> Unit = {
                            scope.launch {
                                busyId = l.id; message = null
                                try {
                                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    val want = !isIn
                                    val c = Timetable.setInterested(me, l, want)
                                    all = all.map { if (it.id == l.id) Lecture(it.id, it.institutionId, it.venueId, it.venueName, it.department, it.faculty, it.level, it.courseCode, it.courseTitle, it.kind, it.dateKey, it.startMin, it.startAtMs, it.status, it.note, it.bg, it.bannerUrl, it.bannerDriveFileId, it.creatorId, it.creatorUsername, c, it.slotId, it.updatedAtMs) else it }
                                    if (want) { LectureFollow.add(ctx, l); message = "You'll be reminded 30 minutes before, even offline, and told if it changes." }
                                    else { LectureFollow.remove(ctx, l.id); message = "Reminder removed." }
                                    following = LectureFollow.followed(ctx).keys
                                } catch (e: Exception) { error = Repo.friendly(e) }
                                busyId = null
                            }
                        }
                        if (isIn) OutlinedButton(onClick = toggle, enabled = busyId != l.id) { Text("Interested ✓") }
                        else Button(onClick = toggle, enabled = busyId != l.id) { Text("I'm interested") }
                    }
                    if (isRep) OutlinedButton(onClick = { onDesk(l) }) { Text("Reps' room") }
                }
                if (mine) {
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { moveFor = l }) { Text("Reschedule") }
                        if (label == "Ongoing") TextButton(onClick = { noteText = ""; noteFor = l to "ended" }) { Text("End class") }
                        if (label == "Upcoming") TextButton(onClick = { noteText = ""; noteFor = l to "cancelled" }) { Text("Cancel") }
                        if (label == "Upcoming") TextButton(onClick = { noteText = ""; noteFor = l to "adjourned" }) { Text("Adjourn") }
                        TextButton(onClick = { delFor = l }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }

    noteFor?.let { (l, st) ->
        AlertDialog(
            onDismissRequest = { noteFor = null },
            title = { Text(when (st) { "cancelled" -> "Cancel this class?"; "adjourned" -> "Adjourn this class?"; else -> "End this class?" }) },
            text = {
                Column {
                    Text("Interested students will be told.")
                    OutlinedTextField(noteText, { noteText = it.take(200) }, label = { Text(if (st == "adjourned") "Note (e.g. till further notice)" else "Note (optional)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    noteFor = null
                    scope.launch { try { Timetable.setStatus(l, st, noteText.trim()); load() } catch (e: Exception) { error = Repo.friendly(e) } }
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { noteFor = null }) { Text("Back") } }
        )
    }
    delFor?.let { l ->
        AlertDialog(
            onDismissRequest = { delFor = null },
            title = { Text("Delete ${l.courseCode}?") },
            text = { Text("It will be removed and the venue and time become free again.") },
            confirmButton = { TextButton(onClick = { delFor = null; scope.launch { try { Timetable.delete(l); load() } catch (e: Exception) { error = Repo.friendly(e) } } }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { delFor = null }) { Text("Cancel") } }
        )
    }
    moveFor?.let { l ->
        var venue by remember(l.id) { mutableStateOf(venues.firstOrNull { it.id == l.venueId } ?: Venue(l.venueId, l.venueName)) }
        var day by remember(l.id) { mutableStateOf(Timetable.startOfDay(l.startAtMs)) }
        var min by remember(l.id) { mutableIntStateOf(l.startMin) }
        var note by remember(l.id) { mutableStateOf("") }
        var err by remember(l.id) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { moveFor = null },
            title = { Text("Reschedule ${l.courseCode}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Venue", fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (venues.ifEmpty { listOf(venue) }).forEach { v -> FilterChip(selected = venue.id == v.id, onClick = { venue = v }, label = { Text(v.name) }) }
                    }
                    OutlinedButton(onClick = { pickDay(ctx) { day = it } }) { Text("Date: ${dayLabel(day)}") }
                    OutlinedButton(onClick = { pickClock(ctx) { min = it } }) { Text("Time: ${Timetable.timeText(min)}") }
                    OutlinedTextField(note, { note = it.take(200) }, label = { Text("Reason (optional)") }, modifier = Modifier.fillMaxWidth())
                    err?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (isSunday(day)) { err = "Lectures are Monday to Saturday."; return@TextButton }
                    if (day + min * 60_000L < System.currentTimeMillis()) { err = "That time has already passed."; return@TextButton }
                    scope.launch {
                        try { Timetable.reschedule(l, venue, day, min, note.trim()); moveFor = null; load() }
                        catch (e: ClashException) { err = e.message }
                        catch (e: Exception) { err = Repo.friendly(e) }
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { moveFor = null }) { Text("Cancel") } }
        )
    }
}

private fun RepLabel(role: String?) = if (role == "head") "Course Rep" else "Assistant Course Rep"

@Composable
private fun CreateLectureScreen(me: Profile, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var venues by remember { mutableStateOf<List<Venue>>(emptyList()) }
    var venue by remember { mutableStateOf<Venue?>(null) }
    var newVenue by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("Lecture") }
    var level by remember { mutableStateOf("100") }
    var day by remember { mutableStateOf<Long?>(null) }
    var minute by remember { mutableStateOf<Int?>(null) }
    var weeks by remember { mutableIntStateOf(1) }
    var note by remember { mutableStateOf("") }
    var bg by remember { mutableIntStateOf(0) }
    var banner by remember { mutableStateOf<Uri?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) banner = u }

    LaunchedEffect(Unit) { venues = runCatching { Timetable.venues(me.institutionId) }.getOrDefault(emptyList()) }

    suspend fun doCreate(token: String?) {
        var up: Drive.Uploaded? = null
        try {
            val picked = banner
            if (picked != null && token != null) {
                val bytes = withContext(Dispatchers.IO) { ImageUtils.compress(ctx, picked) }
                up = Drive.upload(token, "netscholar_class_${System.currentTimeMillis()}.jpg", "image/jpeg", bytes)
            }
            val dates = (0 until weeks).map { plusDays(day!!, it * 7) }
            val input = LectureInput(code.trim().uppercase(), title.trim(), kind, level, venue!!, minute!!, note.trim(), bg)
            Timetable.create(me, input, dates, up)
            dates.forEach { d -> runCatching { Timetable.joinDesk(me, venue!!, Timetable.dateKey(d), d) } }
            onDone()
        } catch (e: ClashException) {
            up?.let { if (token != null) runCatching { Drive.delete(token, it.id) } }
            error = e.message
        } catch (e: Exception) {
            up?.let { if (token != null) runCatching { Drive.delete(token, it.id) } }
            error = Repo.friendly(e)
        }
        busy = false
    }
    val drive = rememberDriveAccess { token, err -> if (token != null) scope.launch { doCreate(token) } else { error = err; busy = false } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Add to the timetable", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("For ${me.repDepartment}. A venue can only host one class at a time.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(code, { code = it.take(12) }, label = { Text("Course code (e.g. COM 203)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(title, { title = it.take(100) }, label = { Text("Course title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Lecture", "Test", "Exam", "Event").forEach { k -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k) }) }
        }
        Text("Level", fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (LEVELS + "All").forEach { l -> FilterChip(selected = level == l, onClick = { level = l }, label = { Text(l) }) }
        }
        Text("Venue", fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            venues.forEach { v -> FilterChip(selected = venue?.id == v.id, onClick = { venue = v }, label = { Text(v.name) }) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(newVenue, { newVenue = it.take(60) }, label = { Text("New venue (e.g. Lecture Theater 1)") }, singleLine = true, modifier = Modifier.weight(1f))
            TextButton(enabled = newVenue.trim().length >= 2, onClick = {
                scope.launch {
                    try { val v = Timetable.addVenue(me, newVenue); venues = venues + v; venue = v; newVenue = "" }
                    catch (e: Exception) { error = e.message ?: Repo.friendly(e) }
                }
            }) { Text("Add") }
        }
        OutlinedButton(onClick = { pickDay(ctx) { day = it } }) { Text(day?.let { "Date: ${dayLabel(it)}" } ?: "Pick the date") }
        OutlinedButton(onClick = { pickClock(ctx) { minute = it } }) { Text(minute?.let { "Time: ${Timetable.timeText(it)}" } ?: "Pick the start time") }
        Text("Repeat every week for", fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 3, 4, 6, 8).forEach { w -> FilterChip(selected = weeks == w, onClick = { weeks = w }, label = { Text(if (w == 1) "Once" else "$w weeks") }) }
        }
        OutlinedTextField(note, { note = it.take(200) }, label = { Text("Note (optional)") }, modifier = Modifier.fillMaxWidth())
        Text("Colour (optional)", fontWeight = FontWeight.SemiBold)
        PostBackgroundPicker(bg) { bg = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch("image/*") }) { Text(if (banner == null) "Add banner (optional)" else "Change banner") }
            if (banner != null) TextButton(onClick = { banner = null }) { Text("Remove") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = !busy, modifier = Modifier.fillMaxWidth(),
            onClick = {
                val d = day; val m = minute
                val problem = when {
                    code.trim().length !in 2..12 -> "Enter the course code."
                    title.trim().length !in 3..100 -> "Enter the course title."
                    venue == null -> "Choose or add a venue."
                    d == null -> "Pick the date."
                    m == null -> "Pick the start time."
                    isSunday(d) -> "Lectures are Monday to Saturday."
                    d + m * 60_000L <= System.currentTimeMillis() -> "That time has already passed. Pick a later time."
                    me.repDepartment == null -> "Only course reps can add lectures."
                    else -> null
                }
                if (problem != null) { error = problem; return@Button }
                error = null; busy = true
                if (banner != null) drive() else scope.launch { doCreate(null) }
            }
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("Publish")
        }
    }
}

/** Reps' room for one venue on one day. It joins you automatically and disappears after that day. */
@Composable
private fun VenueDeskScreen(me: Profile, l: Lecture) {
    val scope = rememberCoroutineScope()
    val dayStart = remember(l.id) { Timetable.startOfDay(l.startAtMs) }
    val vdId = "${l.venueId}_${l.dateKey}"
    var ready by remember { mutableStateOf(false) }
    var messages by remember { mutableStateOf<List<Timetable.DeskMessage>>(emptyList()) }
    var today by remember { mutableStateOf<List<Lecture>>(emptyList()) }
    var input by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(vdId) {
        try {
            Timetable.joinDesk(me, Venue(l.venueId, l.venueName), l.dateKey, dayStart)
            ready = true
            today = Timetable.day(me.institutionId, l.dateKey).filter { it.venueId == l.venueId }.sortedBy { it.startMin }
        } catch (e: Exception) { error = Repo.friendly(e) }
    }
    LaunchedEffect(ready) {
        if (ready) Timetable.observeDesk(vdId).collect { messages = it }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(16.dp)) {
            Text("${l.venueName} • ${dayLabel(dayStart)} Reps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Only course reps are here. This room closes at the end of the day.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(6.dp))
            Text("Booked today at this venue:", fontWeight = FontWeight.SemiBold)
            if (today.isEmpty()) Text("Nothing else yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            today.forEach { Text("${Timetable.timeText(it.startMin)} • ${it.courseCode} (${it.department}, ${it.level})") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true, contentPadding = PaddingValues(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(messages, key = { it.id }) { m ->
                Text(if (m.senderId == me.userId) "You: ${m.text}" else "@${m.senderUsername}: ${m.text}")
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it.take(500) }, placeholder = { Text("Message the other reps") }, modifier = Modifier.weight(1f), maxLines = 3)
            Spacer(Modifier.size(8.dp))
            Button(enabled = ready && input.trim().isNotEmpty(), onClick = {
                val t = input.trim()
                scope.launch { try { Timetable.sendDesk(me, vdId, dayStart, t); input = "" } catch (e: Exception) { error = Repo.friendly(e) } }
            }) { Text("Send") }
        }
    }
}
