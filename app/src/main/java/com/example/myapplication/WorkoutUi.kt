package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.PickerButton
import com.example.myapplication.ui.components.MoreButton
import com.example.myapplication.ui.components.tapRow
import androidx.compose.foundation.horizontalScroll
import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.example.myapplication.ui.components.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.profile.Prefs
import com.example.myapplication.reminders.reconcileReminders
import com.example.myapplication.ui.components.SettingsDivider
import com.example.myapplication.ui.components.SettingsGroup
import com.example.myapplication.ui.components.SwitchRow
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Radius
import com.example.myapplication.ui.theme.Spacing
import com.example.myapplication.workout.PAUSE_AFTER_IGNORED
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_SKIPPED
import com.example.myapplication.workout.deleteSession
import com.example.myapplication.workout.ignoredReminderCount
import com.example.myapplication.workout.isoDow
import com.example.myapplication.workout.logQuick
import com.example.myapplication.workout.resumeWorkoutReminders
import com.example.myapplication.workout.saveSession
import com.example.myapplication.workout.setAllSlotTimes
import com.example.myapplication.workout.setSlot
import com.example.myapplication.workout.suggestedMinutes
import com.example.myapplication.workout.weekSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

internal val DAY_NAMES = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

internal fun timeLabel(minutes: Int): String =
    java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(GregorianCalendar().apply { set(11, minutes / 60); set(12, minutes % 60) }.time)

internal fun dateLabel(iso: String): String = runCatching {
    SimpleDateFormat("EEE d MMM yyyy", Locale.getDefault()).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)!!)
}.getOrDefault(iso)

private fun todayDow() = isoDow(GregorianCalendar())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(initialMinutes: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val state = rememberTimePickerState(initialMinutes / 60, initialMinutes % 60, android.text.format.DateFormat.is24HourFormat(ctx))
    androidx.compose.material3.AlertDialog(onDismissRequest = onDismiss, shape = Radius.xl, containerColor = AppTheme.colors.surface, text = { TimePicker(state) },
        confirmButton = { Button(onClick = { onPick(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

// ---------------------------------------------------------------- screen

/** Full-screen Workouts: reminders on/off, today, the weekly schedule, simple counts, and history. Opened from Today or Profile; Back returns there. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorkoutsScreen(openLog: String? = null, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val db = AppDatabase.get(ctx)
    val scope = rememberCoroutineScope()
    val gate = rememberNotifGate()
    val slots by db.workouts().observeSlots().collectAsState(initial = emptyList())
    val sessions by db.workouts().observeSessions().collectAsState(initial = emptyList())
    val reminders by db.reminders().observeAll().collectAsState(initial = emptyList())
    var on by remember { mutableStateOf(Prefs.workoutOn(ctx)) }
    var logging by remember { mutableStateOf<WorkoutSessionEntity?>(null) }
    var newLog by remember { mutableStateOf(false) }
    var timeFor by remember { mutableIntStateOf(0) } // day of week being retimed, 0 = none
    var ignored by remember { mutableIntStateOf(0) }
    var dismissedSuggestion by rememberSaveable { mutableIntStateOf(-1) }
    val now = System.currentTimeMillis(); val today = isoDay(now)
    BackHandler(onBack = onBack)
    LaunchedEffect(openLog) { if (openLog != null) logging = withContext(Dispatchers.IO) { db.workouts().session(openLog) } }
    LaunchedEffect(sessions.size, reminders.size, on) { ignored = withContext(Dispatchers.IO) { ignoredReminderCount(ctx) } }
    val suggestion = remember(sessions, slots) {
        suggestedMinutes(sessions.filter { it.status == STATUS_DONE && it.timeMinutes != null }.take(8).map { it.timeMinutes!! }, slots.map { it.minutes })
    }
    val week = remember(slots, sessions, today) { weekSummary(slots, sessions, now) }
    val todaySessions = sessions.filter { it.date == today }
    val todaySlot = slots.firstOrNull { it.dayOfWeek == todayDow() }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent), title = { Text("Workouts") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(AppIcons.ArrowBack, "Back") } })
    }, floatingActionButton = {
        ExtendedFloatingActionButton(onClick = { newLog = true }, icon = { Icon(AppIcons.Add, null) }, text = { Text("Log a workout") })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = Spacing.lg, top = Spacing.sm, end = Spacing.lg, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            item {
                SettingsGroup {
                    SwitchRow("Workout reminders", on, { v ->
                        on = v; Prefs.setWorkoutOn(ctx, v); if (v) gate.request()
                        scope.launch(Dispatchers.IO) { reconcileReminders(ctx) }
                    }, "A local notification on your scheduled days. At most one a day, no nagging.")
                }
                if (on) NotifNotice(gate)
            }
            if (on && ignored >= PAUSE_AFTER_IGNORED) item {
                InfoCard("Reminders are paused", "The last $ignored reminders got no response, so I stopped. Nothing is wrong. Resume if you still want them, or change your schedule below.") {
                    Button(onClick = { scope.launch(Dispatchers.IO) { resumeWorkoutReminders(ctx); ignored = ignoredReminderCount(ctx) } }) { Text("Resume reminders") }
                }
            }
            if (suggestion != null && suggestion != dismissedSuggestion) item {
                InfoCard("A time that fits you?", "The workouts you logged with a time were usually around ${timeLabel(suggestion)}. Want your reminders at that time? Nothing changes unless you say yes.") {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Button(onClick = { scope.launch(Dispatchers.IO) { setAllSlotTimes(ctx, suggestion) } }) { Text("Move reminders") }
                        TextButton(onClick = { dismissedSuggestion = suggestion }) { Text("Keep my times") }
                    }
                }
            }
            item { WeekCircles(remember(slots, sessions, today) { com.example.myapplication.workout.weekDays(slots, sessions, now) }, today) }
            item {
                Text("This week: ${week.done} done${if (week.partial > 0) " · ${week.partial} partly done" else ""} · ${week.skipped} skipped · ${week.scheduled} days scheduled. This only counts what you log; there are no targets.",
                    style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
            }
            item {
                InfoCard("Today", if (todaySlot != null) "Scheduled for ${timeLabel(todaySlot.minutes)}" else "Not a scheduled day") {
                    TodayWorkoutActions(todaySessions, today, onDetails = { newLog = true }, onEdit = { logging = it })
                }
            }
            item { Text("Schedule", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary) }
            item {
                SettingsGroup {
                    DAY_NAMES.forEachIndexed { i, name ->
                        val dow = i + 1; val slot = slots.firstOrNull { it.dayOfWeek == dow }
                        if (i > 0) SettingsDivider()
                        Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).padding(horizontal = Spacing.lg), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
                            if (slot != null) PickerButton(timeLabel(slot.minutes)) { timeFor = dow }
                            Switch(slot != null, { v -> scope.launch(Dispatchers.IO) { setSlot(ctx, dow, if (v) (slots.firstOrNull()?.minutes ?: 7 * 60) else null) } })
                        }
                    }
                }
            }
            item { Text("History", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary) }
            if (sessions.isEmpty()) item { Text("Nothing logged yet.", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.textSecondary) }
            items(sessions, key = { it.id }) { s -> SessionCard(s) { logging = s } }
        }
    }
    if (timeFor != 0) {
        val current = slots.firstOrNull { it.dayOfWeek == timeFor }?.minutes ?: 7 * 60
        TimeDialog(current, { m -> val d = timeFor; timeFor = 0; scope.launch(Dispatchers.IO) { setSlot(ctx, d, m) } }, { timeFor = 0 })
    }
    if (newLog) WorkoutLogSheet(null, today) { newLog = false }
    logging?.let { WorkoutLogSheet(it, it.date) { logging = null } }
}

@Composable
private fun InfoCard(title: String, text: String, actions: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = Radius.large, color = AppTheme.colors.surface, border = BorderStroke(1.dp, AppTheme.colors.border)) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
            Text(text, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
            actions()
        }
    }
}

/** Today's answer: Done / Skip with one tap, or what was already logged. Quick logs carry no time, so they never skew the suggested reminder time. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayWorkoutActions(todaySessions: List<WorkoutSessionEntity>, today: String, onDetails: () -> Unit, onEdit: (WorkoutSessionEntity) -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    if (todaySessions.isEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Button(onClick = { scope.launch(Dispatchers.IO) { logQuick(ctx, today, STATUS_DONE) } }) { Text("Done") }
        OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { logQuick(ctx, today, STATUS_SKIPPED) } }) { Text("Skip") }
        TextButton(onClick = onDetails) { Text("Add details…") }
    } else FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        val c = AppTheme.colors
        todaySessions.forEach { s ->
            if (s.status == STATUS_DONE) StateChip("Done" + (s.type?.let { " · $it" } ?: ""), AppIcons.CheckCircle, c.successTint.bg, c.successTint.fg)
            else if (s.status == com.example.myapplication.workout.STATUS_PARTIAL) StateChip("Partly done", AppIcons.CheckCircle, c.track, c.textSecondary)
            else StateChip("Skipped", AppIcons.Close, c.track, c.textSecondary)
            TextButton(onClick = { onEdit(s) }) { Text("Edit") }
        }
        TextButton(onClick = onDetails) { Text("Log another") }
    }
}

@Composable
private fun SessionCard(s: WorkoutSessionEntity, onClick: () -> Unit) {
    val c = AppTheme.colors
    val tint = if (s.status == STATUS_DONE) c.successTint else c.category(com.example.myapplication.ui.theme.Category.Messages)
    Surface(Modifier.fillMaxWidth().tapRow("Edit", onClick), shape = Radius.large, color = c.surface, border = BorderStroke(1.dp, c.border)) {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(dateLabel(s.date), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                Text(com.example.myapplication.workout.statusLabel(s.status), Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp).let { it }, style = MaterialTheme.typography.labelLarge, color = tint.fg)
            }
            val meta = listOfNotNull(s.type, s.durationMin?.let { "$it min" }, s.timeMinutes?.let { timeLabel(it) })
            if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            s.notes?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textPrimary) }
        }
    }
}

// ---------------------------------------------------------------- log sheet

/** Log (initial = null) or edit a session: date, done/skipped, optional type, minutes, time of day and notes. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorkoutLogSheet(initial: WorkoutSessionEntity?, defaultDate: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var date by remember { mutableStateOf(initial?.date ?: defaultDate) }
    var status by remember { mutableStateOf(initial?.status ?: STATUS_DONE) }
    var type by remember { mutableStateOf(initial?.type ?: "") }
    var minutes by remember { mutableStateOf(initial?.durationMin?.toString() ?: "") }
    var time by remember { mutableStateOf(initial?.timeMinutes) }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val yesterday = isoDay(now - 24L * 60 * 60 * 1000)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.lg).padding(bottom = Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text(if (initial == null) "Log a workout" else "Edit workout", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(status == STATUS_DONE, { status = STATUS_DONE }, { Text("Done") })
                FilterChip(status == com.example.myapplication.workout.STATUS_PARTIAL, { status = com.example.myapplication.workout.STATUS_PARTIAL }, { Text("Partly done") })
                FilterChip(status == STATUS_SKIPPED, { status = STATUS_SKIPPED }, { Text("Skipped") })
            }
            Text("Date: ${dateLabel(date)}", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(date == isoDay(now), { date = isoDay(now) }, { Text("Today") })
                FilterChip(date == yesterday, { date = yesterday }, { Text("Yesterday") })
                FilterChip(false, { pickDate = true }, { Text("Pick date") })
            }
            if (status != STATUS_SKIPPED) {
                OutlinedTextField(type, { type = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("What did you do? (optional)") })
                OutlinedTextField(minutes, { minutes = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Minutes (optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    FilterChip(time != null, { pickTime = true }, { Text(time?.let { "Around ${timeLabel(it)}" } ?: "Time of day (optional)") })
                    if (time != null) TextButton(onClick = { time = null }) { Text("Clear time") }
                }
                Text("If you add a time, I can learn when you usually work out. I only suggest; you decide.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
            }
            OutlinedTextField(notes, { notes = it.take(1000) }, Modifier.fillMaxWidth(), label = { Text("Notes (optional)") }, maxLines = 5)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                if (initial != null) TextButton(onClick = { scope.launch(Dispatchers.IO) { deleteSession(ctx, initial.id) }; onDismiss() },
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = AppTheme.colors.error)) { Text("Delete") }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(onClick = {
                    val done = status != STATUS_SKIPPED // a workout, whole or part
                    val s = WorkoutSessionEntity(initial?.id ?: UUID.randomUUID().toString(), date, status, type.trim().ifEmpty { null }.takeIf { done },
                        minutes.toIntOrNull()?.takeIf { it > 0 && done }, time.takeIf { done }, notes.trim().ifEmpty { null }, initial?.loggedAt ?: now)
                    scope.launch(Dispatchers.IO) { saveSession(ctx, s) }; onDismiss()
                }) { Text("Save") }
            }
        }
    }
    if (pickDate) {
        val st = rememberDatePickerState()
        DatePickerDialog(onDismissRequest = { pickDate = false }, confirmButton = {
            Button(onClick = { st.selectedDateMillis?.let { date = isoDay(it, TimeZone.getTimeZone("UTC")) }; pickDate = false }) { Text("OK") } // the picker returns UTC midnight of the chosen day
        }, dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } }) { DatePicker(st) }
    }
    if (pickTime) TimeDialog(time ?: 18 * 60, { time = it; pickTime = false }, { pickTime = false })
}

// ---------------------------------------------------------------- Today

/** Today's workout: scheduled time and a one-tap Done / Skip, or what was logged. Shown only on scheduled days or after logging. */
@Composable
internal fun TodayWorkoutBlock(slots: List<WorkoutSlotEntity>, sessions: List<WorkoutSessionEntity>, onOpen: () -> Unit) {
    val c = AppTheme.colors
    val today = isoDay(System.currentTimeMillis())
    val slot = slots.firstOrNull { it.dayOfWeek == todayDow() }
    var details by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<WorkoutSessionEntity?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Workout", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            MoreButton("Open", onClick = onOpen)
        }
        if (slot != null) Text("Scheduled for ${timeLabel(slot.minutes)}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        TodayWorkoutActions(sessions.filter { it.date == today }, today, onDetails = { details = true }, onEdit = { editing = it })
    }
    if (details) WorkoutLogSheet(null, today) { details = false }
    editing?.let { WorkoutLogSheet(it, it.date) { editing = null } }
}

/** The week as seven circles: filled with a tick = done, ringed tick = partly done, dash = skipped, ring = still planned, grey = rest day. Display only. */
@Composable
private fun WeekCircles(days: List<Pair<String, com.example.myapplication.workout.DayState>>, today: String) {
    val c = AppTheme.colors
    val fmt = java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault()); val iso = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    Row(Modifier.fillMaxWidth().clip(com.example.myapplication.ui.theme.Radius.large).background(c.surface).padding(horizontal = Spacing.sm, vertical = Spacing.md)) {
        days.forEach { (d, state) ->
            val name = runCatching { fmt.format(iso.parse(d)!!) }.getOrDefault("")
            val label = when (state) {
                com.example.myapplication.workout.DayState.Done -> "done"; com.example.myapplication.workout.DayState.Partial -> "partly done"; com.example.myapplication.workout.DayState.Skipped -> "skipped"
                com.example.myapplication.workout.DayState.Planned -> "planned"; com.example.myapplication.workout.DayState.NotLogged -> "not logged"
                com.example.myapplication.workout.DayState.Rest -> "rest day"
            }
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "$name, $label" + if (d == today) ", today" else "" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(name, style = MaterialTheme.typography.labelSmall, color = if (d == today) c.textPrimary else c.textSecondary, maxLines = 1)
                val ring = androidx.compose.foundation.shape.CircleShape
                Box(Modifier.size(34.dp).clip(ring).then(when (state) {
                    com.example.myapplication.workout.DayState.Done -> Modifier.background(c.streak.bg)
                    com.example.myapplication.workout.DayState.Partial -> Modifier.border(2.dp, c.streak.bg, ring)
                    com.example.myapplication.workout.DayState.Planned -> Modifier.border(2.dp, if (d == today) c.primary else c.border, ring)
                    com.example.myapplication.workout.DayState.NotLogged -> Modifier.border(1.dp, c.border, ring)
                    else -> Modifier.background(c.track)
                }), contentAlignment = Alignment.Center) {
                    when (state) {
                        com.example.myapplication.workout.DayState.Done -> Icon(AppIcons.Check, null, Modifier.size(18.dp), tint = c.streak.fg)
                        com.example.myapplication.workout.DayState.Partial -> Icon(AppIcons.Check, null, Modifier.size(18.dp), tint = c.textSecondary)
                        com.example.myapplication.workout.DayState.Skipped -> Text("–", color = c.textSecondary, style = MaterialTheme.typography.titleSmall)
                        else -> Text(d.takeLast(2).trimStart('0'), color = c.textTertiary, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
