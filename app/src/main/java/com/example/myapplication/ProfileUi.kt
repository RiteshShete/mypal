package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import com.example.myapplication.ui.components.PickerButton
import androidx.compose.foundation.horizontalScroll
import com.example.myapplication.ui.theme.AppIcons
import android.content.Intent
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.myapplication.profile.Prefs
import com.example.myapplication.mood.SLOTS
import com.example.myapplication.reminders.Quiet
import com.example.myapplication.ui.components.RadioRow
import com.example.myapplication.ui.components.SettingsDivider
import com.example.myapplication.ui.components.SettingsGroup
import com.example.myapplication.ui.components.SettingsRow
import com.example.myapplication.ui.components.SwitchRow
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Spacing
import com.example.myapplication.ui.theme.ThemeMode

private val SECTIONS = linkedMapOf("profile" to "Profile", "interests" to "Interests", "learning" to "Learning preferences", "appearance" to "Appearance",
    "notifications" to "Notifications", "diagnostics" to "Notification centre", "workout" to "Workout reminders", "gmail" to "Gmail", "app" to "App settings")

/** Profile and settings: a list of sections, each a sub-screen. Opened from the avatar in the top bar; Back goes sub-screen, then app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileHost(mode: ThemeMode, onMode: (ThemeMode) -> Unit, startAt: String? = null, onBack: () -> Unit, onOpenReminders: () -> Unit, onOpenWorkouts: () -> Unit, onOpenMood: () -> Unit) {
    var section by rememberSaveable { mutableStateOf(startAt) }
    val up = { if (section == "diagnostics") section = "notifications" else if (section != null) section = null else onBack() }
    BackHandler(onBack = up)
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            title = { Text(section?.let { SECTIONS[it] } ?: "Profile and settings") },
            navigationIcon = { IconButton(onClick = up) { Icon(AppIcons.ArrowBack, "Back") } })
    }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (section) {
                null -> ProfileHome { section = it }
                "interests" -> ProfileScreen()
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                    when (section) {
                        "profile" -> ProfileDetails()
                        "learning" -> LearningPrefs()
                        "appearance" -> AppearancePrefs(mode, onMode)
                        "notifications" -> NotificationPrefs(onOpenReminders, onOpenMood) { section = "diagnostics" }
                        "diagnostics" -> ReminderDiagnostics()
                        "workout" -> WorkoutPrefs(onOpenWorkouts)
                        "gmail" -> GmailSettings()
                        "app" -> AppSettings()
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileHome(open: (String) -> Unit) {
    val ctx = LocalContext.current
    val c = AppTheme.colors
    val name = Prefs.name(ctx); val goal = Prefs.goal(ctx)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(c.primaryTint.bg), contentAlignment = Alignment.Center) {
                if (name.isNotBlank()) Text(name.trim().first().uppercase(), style = MaterialTheme.typography.headlineSmall, color = c.primaryTint.fg)
                else Icon(AppIcons.Person, null, Modifier.size(28.dp), tint = c.primaryTint.fg)
            }
            Column(Modifier.weight(1f)) {
                Text(name.ifBlank { "Your profile" }, style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
                Text(goal.ifBlank { "Add your name and what you are working towards" }, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
        SettingsGroup {
            SettingsRow(AppIcons.Person, "Profile", "Name, goal and home city") { open("profile") }; SettingsDivider()
            SettingsRow(AppIcons.Tune, "Interests", "Topics you follow, pin or mute") { open("interests") }; SettingsDivider()
            SettingsRow(AppIcons.School, "Learning preferences", "How much Today suggests") { open("learning") }
        }
        SettingsGroup {
            SettingsRow(AppIcons.Brightness6, "Appearance", "System, light or dark") { open("appearance") }; SettingsDivider()
            SettingsRow(AppIcons.Notifications, "Notifications", "Reminders, check-ins and quiet hours") { open("notifications") }; SettingsDivider()
            SettingsRow(AppIcons.FitnessCenter, "Workout reminders", "On or off, and your schedule") { open("workout") }; SettingsDivider()
            SettingsRow(AppIcons.Mail, "Gmail", "Job updates, events and bills from your inbox") { open("gmail") }; SettingsDivider()
            SettingsRow(AppIcons.Settings, "App settings", "Model, developer tools, about") { open("app") }
        }
    }
}

@Composable
private fun ProfileDetails() {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(Prefs.name(ctx)) }
    var goal by remember { mutableStateOf(Prefs.goal(ctx)) }
    var city by remember { mutableStateOf(com.example.myapplication.events.homeCity(ctx) ?: "") }
    OutlinedTextField(name, { name = it; Prefs.setName(ctx, it) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Your name") })
    OutlinedTextField(goal, { goal = it; Prefs.setGoal(ctx, it) }, Modifier.fillMaxWidth(), label = { Text("What are you working towards? (optional)") }, maxLines = 3)
    OutlinedTextField(city, { city = it; com.example.myapplication.events.setHomeCity(ctx, it) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("My city (optional)") },
        supportingText = { Text("Used only to rank events: online events always count, in-person events in other cities rank lower.") })
    Text("Everything here stays on this phone.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningPrefs() {
    val ctx = LocalContext.current
    var n by remember { mutableIntStateOf(Prefs.pickLimit(ctx)) }
    Text("Suggestions on Today", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        (1..5).forEach { k -> FilterChip(n == k, { n = k; Prefs.setPickLimit(ctx, k) }, { Text("$k") }) }
    }
    Text("Today shows at most $n picks from what you have saved, so the list stays doable. Topics you follow are managed under Interests.",
        style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
}

@Composable
private fun AppearancePrefs(mode: ThemeMode, onMode: (ThemeMode) -> Unit) {
    SettingsGroup {
        RadioRow("Match system", mode == ThemeMode.System, { onMode(ThemeMode.System) }, "Follows your phone's light or dark setting"); SettingsDivider()
        RadioRow("Light", mode == ThemeMode.Light, { onMode(ThemeMode.Light) }); SettingsDivider()
        RadioRow("Dark", mode == ThemeMode.Dark, { onMode(ThemeMode.Dark) })
    }
    Text("Your choice is remembered when the app restarts.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
}

@Composable
private fun NotificationPrefs(onOpenReminders: () -> Unit, onOpenMood: () -> Unit, onOpenCheck: () -> Unit) {
    val ctx = LocalContext.current
    val gate = rememberNotifGate()
    var events by remember { mutableStateOf(Prefs.channelOn(ctx, "events")) }
    var learning by remember { mutableStateOf(Prefs.channelOn(ctx, "learning")) }
    var tasks by remember { mutableStateOf(Prefs.channelOn(ctx, "tasks")) }
    var email by remember { mutableStateOf(Prefs.channelOn(ctx, "gmail")) }
    var workouts by remember { mutableStateOf(Prefs.workoutOn(ctx)) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun replan() { scope.launch(kotlinx.coroutines.Dispatchers.IO) { com.example.myapplication.reminders.reconcileReminders(ctx) } }
    SettingsGroup {
        SettingsRow(AppIcons.Notifications, "Notification centre", "What's coming, what was delivered, and what could block it", onOpenCheck); SettingsDivider()
        SettingsRow(AppIcons.Schedule, "Edit reminders", "Change the time of a reminder or delete it", onOpenReminders)
    }
    if (!gate.allowed) SettingsGroup {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("Notifications are off for this app", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
            Text("Reminders are still saved, but nothing can be shown until you allow notifications.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Button(onClick = { gate.request() }) { Text("Allow") }
                TextButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }) { Text("System settings") }
            }
        }
    }
    SettingsGroup {
        SwitchRow("Event reminders", events, { events = it; Prefs.setChannelOn(ctx, "events", it) }, "Before events and registration deadlines"); SettingsDivider()
        SwitchRow("Learning reminders", learning, { learning = it; Prefs.setChannelOn(ctx, "learning", it) }, "Saved items, learning tasks and follow-ups"); SettingsDivider()
        SwitchRow("Task reminders", tasks, { tasks = it; Prefs.setChannelOn(ctx, "tasks", it) }, "To-dos that are due"); SettingsDivider()
        SwitchRow("Email alerts", email, { email = it; Prefs.setChannelOn(ctx, "gmail", it) }, "Interviews, offers and deadlines from your Gmail"); SettingsDivider()
        SwitchRow("Workout reminders", workouts, { workouts = it; Prefs.setWorkoutOn(ctx, it); replan() }, "On your scheduled days")
    }
    Text("A reminder that comes due while its switch is off is skipped, not delayed.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
    CheckInAndQuietPrefs(gate, ::replan, onOpenMood)
    DeliveryPrefs(::replan)
}

/** How many, how long a snooze lasts, what the lock screen shows, and which kinds pop up. */
@Composable
private fun DeliveryPrefs(replan: () -> Unit) {
    val ctx = LocalContext.current
    val levels = listOf(com.example.myapplication.reminders.LEVEL_ALL, com.example.myapplication.reminders.LEVEL_FEWER, com.example.myapplication.reminders.LEVEL_ESSENTIAL)
    var level by remember { mutableStateOf(Prefs.level(ctx)) }
    var summaryAt by remember { mutableIntStateOf(Prefs.summaryMinutes(ctx)) }
    var snooze by remember { mutableIntStateOf(Prefs.snoozeMinutes(ctx)) }
    var lock by remember { mutableStateOf(Prefs.lockDetails(ctx)) }
    var picking by remember { mutableStateOf(false) }
    Text("How often", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
    SettingsGroup {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            com.example.myapplication.ui.components.SegmentedTabs(listOf("All", "Balanced", "Essential"), levels.indexOf(level).coerceAtLeast(0), { i -> level = levels[i]; Prefs.setLevel(ctx, level); replan() })
            Text(when (level) {
                com.example.myapplication.reminders.LEVEL_FEWER -> "Learning reminders and follow-ups come together in one notification a day. Everything else as usual."
                com.example.myapplication.reminders.LEVEL_ESSENTIAL -> "Only timed tasks, events, workouts and check-ins. Learning reminders, follow-ups and tasks without a time are left out."
                else -> "Every reminder at its own time."
            }, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
        }
        if (level == com.example.myapplication.reminders.LEVEL_FEWER) TimeRow("Daily summary at", summaryAt) { picking = true }
        SettingsDivider()
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text("Snooze for", style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                listOf(10, 15, 30, 60, 120, 180).forEach { m -> FilterChip(snooze == m, { snooze = m; Prefs.setSnoozeMinutes(ctx, m) }, { Text(com.example.myapplication.reminders.snoozeText(m)) }) }
            }
        }
        SettingsDivider()
        SwitchRow("Details on the lock screen", lock, { lock = it; Prefs.setLockDetails(ctx, it) },
            if (lock) "Titles and buttons show while the phone is locked" else "A locked phone shows only “myPal · Task reminder”")
    }
    if (android.os.Build.VERSION.SDK_INT >= 26) PopUpPrefs()
    if (picking) TimeDialog(summaryAt, { m -> picking = false; summaryAt = m; Prefs.setSummaryMinutes(ctx, m); replan() }, { picking = false })
}

/** Android lets only the user decide whether a kind pops up, so this shows each kind's setting and opens it. */
@androidx.annotation.RequiresApi(26)
@Composable
private fun PopUpPrefs() {
    val ctx = LocalContext.current
    val kinds = listOf("Tasks" to com.example.myapplication.reminders.KIND_TODO, "Events" to com.example.myapplication.reminders.KIND_EVENT_START, "Workouts" to com.example.myapplication.reminders.KIND_WORKOUT, "Learning" to com.example.myapplication.reminders.KIND_LEARNING, "Check-ins" to com.example.myapplication.reminders.KIND_CHECKIN)
    val importance = onResumeValue {
        com.example.myapplication.reminders.ensureChannels(ctx)
        val nm = ctx.getSystemService(android.app.NotificationManager::class.java)
        kinds.map { (_, k) -> nm.getNotificationChannel(com.example.myapplication.reminders.channelId(k))?.importance ?: 0 }
    }
    Text("Pop up on screen", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
    SettingsGroup {
        kinds.forEachIndexed { i, (name, kind) ->
            if (i > 0) SettingsDivider()
            SettingsRow(AppIcons.Notifications, name, when (importance[i]) {
                android.app.NotificationManager.IMPORTANCE_HIGH, android.app.NotificationManager.IMPORTANCE_MAX -> "Pops up and makes a sound"
                android.app.NotificationManager.IMPORTANCE_DEFAULT -> "Makes a sound, no pop-up"
                android.app.NotificationManager.IMPORTANCE_NONE -> "Blocked"
                else -> "Silent"
            }) {
                ctx.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    .putExtra(Settings.EXTRA_CHANNEL_ID, com.example.myapplication.reminders.channelId(kind)))
            }
        }
    }
    Text("Tap one to change it in the phone's settings: Android lets only you choose what pops up. During quiet hours nothing makes a sound.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
}

@Composable
private fun TimeRow(label: String, minutes: Int, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.textSecondary)
    PickerButton(timeLabel(minutes), onClick)
}

/** Check-in times and quiet hours are edited together because a check-in may not sit inside quiet hours. A clashing change is refused with the reason. */
@Composable
private fun CheckInAndQuietPrefs(gate: NotifGate, replan: () -> Unit, onOpenMood: () -> Unit) {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) } // Prefs are not observable: bump to re-read
    var picking by remember { mutableStateOf<String?>(null) } // a slot, "start" or "end"
    var paused by remember { mutableStateOf(emptySet<String>()) }
    androidx.compose.runtime.LaunchedEffect(version) {
        paused = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SLOTS.filter { com.example.myapplication.mood.checkInPaused(ctx, it) }.toSet() }
    }
    fun changed() { version++; replan() }
    fun say(text: String) = android.widget.Toast.makeText(ctx, text, android.widget.Toast.LENGTH_LONG).show()
    fun clash(q: Quiet?, slot: String, minutes: Int): Boolean = (q?.covers(minutes) == true).also { if (it) say("Your $slot check-in at ${timeLabel(minutes)} would be inside quiet hours") }
    fun quietClash(q: Quiet) = SLOTS.any { Prefs.checkInOn(ctx, it) && clash(q, it, Prefs.checkInMinutes(ctx, it)) }
    val quiet = remember(version) { Prefs.quietHours(ctx) }
    val quietOn = remember(version) { Prefs.quietOn(ctx) }
    val cardOn = remember(version) { Prefs.checkInCard(ctx) }

    Text("Check-ins", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
    SettingsGroup {
        SLOTS.forEach { slot ->
            val on = remember(version) { Prefs.checkInOn(ctx, slot) }
            val minutes = remember(version) { Prefs.checkInMinutes(ctx, slot) }
            SwitchRow(if (slot == "morning") "Morning reminder" else "Evening reminder", on, { v ->
                if (!v || !clash(Prefs.quiet(ctx), slot, minutes)) { Prefs.setCheckInOn(ctx, slot, v); if (v) gate.request(); changed() }
            }, if (slot == "morning") "Mood and energy" else "Mood, energy and a look back on the day")
            TimeRow("Around", minutes) { picking = slot }
            if (on && slot in paused) Row(Modifier.padding(horizontal = Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                Text("Paused: the last few got no response.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
                ActionButton("Resume") { Prefs.setCheckInOn(ctx, slot, true); changed() }
            }
            SettingsDivider()
        }
        SwitchRow("Show on Today", cardOn, { Prefs.setCheckInCard(ctx, it); version++ }, "Check in whenever you like, with or without reminders"); SettingsDivider()
        SettingsRow(AppIcons.Schedule, "Mood history", "See, edit or delete your check-ins", onOpenMood)
    }
    Text("Quiet hours", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
    SettingsGroup {
        SwitchRow("Quiet hours", quietOn, { v -> if (!v || !quietClash(quiet)) { Prefs.setQuietOn(ctx, v); changed() } }, "Task and learning reminders wait until they end. Events and workouts come on time, without sound.")
        if (quietOn) { TimeRow("From", quiet.start) { picking = "start" }; TimeRow("Until", quiet.end) { picking = "end" } }
    }
    picking?.let { what ->
        val current = when (what) { "start" -> quiet.start; "end" -> quiet.end; else -> Prefs.checkInMinutes(ctx, what) }
        TimeDialog(current, { m ->
            picking = null
            if (what in SLOTS) { if (!clash(Prefs.quiet(ctx), what, m)) { Prefs.setCheckInMinutes(ctx, what, m); changed() } }
            else {
                val q = if (what == "start") quiet.copy(start = m) else quiet.copy(end = m)
                if (q.start == q.end) say("Start and end can't be the same") else if (!quietClash(q)) { Prefs.setQuietHours(ctx, q); changed() }
            }
        }, { picking = null })
    }
}

@Composable
private fun WorkoutPrefs(onOpenWorkouts: () -> Unit) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(Prefs.workoutOn(ctx)) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    SettingsGroup {
        SwitchRow("Workout reminders", on, { on = it; Prefs.setWorkoutOn(ctx, it); scope.launch(kotlinx.coroutines.Dispatchers.IO) { com.example.myapplication.reminders.reconcileReminders(ctx) } }, "A local notification on your scheduled days")
        SettingsDivider()
        SettingsRow(AppIcons.FitnessCenter, "Schedule, log and history", "Choose your days and times, and record sessions", onOpenWorkouts)
    }
    Text("You choose the routine. Reminders only ever follow the days and times you set.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
}

@Composable
private fun AppSettings() {
    val ctx = LocalContext.current
    var dev by remember { mutableStateOf(Prefs.devTools(ctx)) }
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?" }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var ready by remember { mutableStateOf(SpikeModel.isReady(ctx)) }
    var importing by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true; problem = null
        scope.launch {
            problem = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { SpikeModel.import(ctx, uri) }
            ready = SpikeModel.isReady(ctx); importing = false
        }
    }
    SettingsGroup {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("On-device AI model", style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
            Text(when { importing -> "Importing and checking the file. This takes a minute."; ready -> "Ready. Summaries and chat run on this phone."
                else -> "Not installed. Saved items are kept but not summarised until it is." },
                style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
            problem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            if (!ready) {
                Text("Download ${SpikeModel.NAME} (584 MB) from Hugging Face (free account, accept the Gemma licence), then import it here.",
                    style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    TextButton(onClick = {
                        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(SpikeModel.PAGE))) }
                    }) { Text("Get the model") }
                    TextButton(enabled = !importing, onClick = { pick.launch(arrayOf("*/*")) }) { Text("Import model file") }
                }
            }
        }
        SettingsDivider()
        SwitchRow("Developer tools", dev, { dev = it; Prefs.setDevTools(ctx, it) }, "Model benchmark")
    }
    if (dev) SettingsGroup { SpikeScreen() }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Icon(AppIcons.Info, null, Modifier.size(18.dp), tint = AppTheme.colors.textTertiary)
        Text("Version $version", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
    }
}

/** Top-bar entry point to Profile. */
@Composable
fun ProfileButton(onClick: () -> Unit) = IconButton(onClick = onClick) {
    // the first letter of your name in a tinted circle; the plain icon until a name is set
    val initial = Prefs.name(LocalContext.current).trim().firstOrNull()?.uppercaseChar()
    if (initial == null) Icon(AppIcons.AccountCircle, "Profile and settings", Modifier.size(28.dp))
    else {
        val t = com.example.myapplication.ui.theme.AppTheme.colors.primaryTint
        Box(Modifier.size(34.dp).clip(CircleShape).background(t.bg).semantics { contentDescription = "Profile and settings" }, contentAlignment = Alignment.Center) {
            Text(initial.toString(), color = t.fg, style = MaterialTheme.typography.titleMedium)
        }
    }
}
