package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import com.example.myapplication.ui.components.tapRow
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.mood.ENERGY_LABELS
import com.example.myapplication.mood.EVENING
import com.example.myapplication.mood.MOOD_LABELS
import com.example.myapplication.mood.MORNING
import com.example.myapplication.mood.SLOTS
import com.example.myapplication.mood.Suggestion
import com.example.myapplication.mood.dayProgress
import com.example.myapplication.mood.deleteMood
import com.example.myapplication.mood.laterCheckIn
import com.example.myapplication.mood.lighterDay
import com.example.myapplication.mood.liftSuggestion
import com.example.myapplication.mood.minuteOfDay
import com.example.myapplication.rhythm.Pattern
import com.example.myapplication.rhythm.categoryLabel
import com.example.myapplication.rhythm.learnedPatterns
import com.example.myapplication.rhythm.lifters
import com.example.myapplication.rhythm.saveBlock
import com.example.myapplication.rhythm.suggestable
import com.example.myapplication.mood.missedWorkoutDay
import com.example.myapplication.mood.saveMood
import com.example.myapplication.mood.slotNow
import com.example.myapplication.profile.Prefs
import com.example.myapplication.reminders.KIND_TODO
import com.example.myapplication.reminders.KIND_WORKOUT
import com.example.myapplication.reminders.anchorMillis
import com.example.myapplication.reminders.reconcileReminders
import com.example.myapplication.reminders.retimeReminder
import com.example.myapplication.todo.dayStart
import com.example.myapplication.todo.rescheduleTodo
import com.example.myapplication.todo.setTodoDone
import com.example.myapplication.ui.components.LevelRing
import com.example.myapplication.ui.components.LevelRow
import com.example.myapplication.ui.components.MoodFace
import com.example.myapplication.ui.theme.AppIcons
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Radius
import com.example.myapplication.ui.theme.Spacing
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_SKIPPED
import com.example.myapplication.workout.dateOfReminder
import com.example.myapplication.workout.logQuick
import com.example.myapplication.workout.setAllSlotTimes
import com.example.myapplication.workout.suggestedMinutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.GregorianCalendar

private const val DAY_MS = 24L * 60 * 60 * 1000

private fun slotLabel(slot: String) = if (slot == MORNING) "Morning" else "Evening"
private fun moodText(e: MoodEntryEntity) = "Mood: ${MOOD_LABELS[e.mood - 1].lowercase()} · Energy: ${ENERGY_LABELS[e.energy - 1].lowercase()}"

// ---------------------------------------------------------------- check-in sheet

@Composable
internal fun MoodRow(value: Int, onPick: (Int) -> Unit) = LevelRow(MOOD_LABELS, value, onPick) { level, on -> MoodFace(level, size = 48.dp, selected = on) }

@Composable
internal fun EnergyRow(value: Int, onPick: (Int) -> Unit) = LevelRow(ENERGY_LABELS, value, onPick) { level, on ->
    LevelRing(level / 5f) { if (on) Icon(AppIcons.Check, null, Modifier.size(18.dp), tint = AppTheme.colors.textPrimary) }
}

/** Add or edit one check-in. The evening one also looks back on the day: tasks and workout. Closing it without saving is always fine. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckInSheet(slot: String, date: String, startMood: Int = 0, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(false) }
    var existing by remember { mutableStateOf<MoodEntryEntity?>(null) }
    var mood by remember { mutableIntStateOf(startMood) }
    var energy by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    LaunchedEffect(slot, date) {
        existing = withContext(Dispatchers.IO) { AppDatabase.get(ctx).moods().get(date, slot) }
        existing?.let { mood = it.mood; energy = it.energy; note = it.note ?: "" }
        loaded = true
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        if (loaded) Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.lg).padding(bottom = Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Column {
                Text("${slotLabel(slot)} check-in", style = MaterialTheme.typography.titleLarge)
                Text(dateLabel(date), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
            }
            if (slot == EVENING) DayReview(date)
            Text("How are you feeling?", style = MaterialTheme.typography.titleMedium)
            MoodRow(mood) { mood = it }
            Text("How is your energy?", style = MaterialTheme.typography.titleMedium)
            EnergyRow(energy) { energy = it }
            TextField(note, { note = it.take(1000) }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 5, shape = Radius.large,
                label = { Text(if (slot == EVENING) "Write a summary of your day" else "Add a note") },
                colors = AppTheme.colors.background.let { TextFieldDefaults.colors(focusedContainerColor = it, unfocusedContainerColor = it, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent) })
            Text("Optional, and kept on this phone.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
            Button(enabled = mood > 0 && energy > 0, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), onClick = {
                val now = System.currentTimeMillis()
                val e = MoodEntryEntity(date, slot, mood, energy, note.trim().ifEmpty { null }, existing?.createdAt ?: now, now)
                scope.launch(Dispatchers.IO) { saveMood(ctx, e) }; onDismiss()
            }) { Text("Save") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                existing?.let { e -> TextButton(onClick = { scope.launch(Dispatchers.IO) { deleteMood(ctx, e) }; onDismiss() }, colors = ButtonDefaults.textButtonColors(contentColor = AppTheme.colors.error)) { Text("Delete") } }
                TextButton(onClick = onDismiss) { Text("Not now") }
            }
        }
    }
}

@Composable
private fun DayReview(date: String) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val db = AppDatabase.get(ctx); val c = AppTheme.colors
    val todos by db.todos().observeAll().collectAsState(initial = emptyList())
    val slots by db.workouts().observeSlots().collectAsState(initial = emptyList())
    val sessions by db.workouts().observeSessions().collectAsState(initial = emptyList())
    val now = System.currentTimeMillis()
    val p = dayProgress(todos, date, isoDay(now))
    val tasks = p.done + p.open
    Text("Your day", style = MaterialTheme.typography.titleSmall)
    Text(if (tasks.isEmpty()) "No tasks for this day." else "${p.done.size} done · ${p.open.size} still open", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
    tasks.take(8).forEach { t ->
        val toggle = { on: Boolean -> scope.launch(Dispatchers.IO) { setTodoDone(ctx, t.id, on) }; Unit }
        TodoRow(t, now, false, toggle, { toggle(t.completedAt == null) })
    }
    if (tasks.size > 8) Text("${tasks.size - 8} more in Tasks", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    val day = sessions.filter { it.date == date }
    val scheduled = Prefs.workoutOn(ctx) && slots.any { it.dayOfWeek == com.example.myapplication.dashboard.isoDowOf(date) }
    if (day.isNotEmpty()) Text("Workout " + com.example.myapplication.workout.statusLabel((day.firstOrNull { it.status == STATUS_DONE } ?: day.firstOrNull { it.status == com.example.myapplication.workout.STATUS_PARTIAL } ?: day.first()).status).lowercase(), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
    else if (scheduled) Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Workout", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
        ActionButton("Done", AppIcons.Check) { scope.launch(Dispatchers.IO) { logQuick(ctx, date, STATUS_DONE) } }
        TextButton(onClick = { scope.launch(Dispatchers.IO) { logQuick(ctx, date, STATUS_SKIPPED) } }) { Text("Skipped") }
    }
}

// ---------------------------------------------------------------- Today

@Composable
internal fun TodayCard(title: String, text: String, picture: (@Composable () -> Unit)? = null, actions: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = Radius.xl, color = AppTheme.colors.surface) {
        Column(Modifier.padding(start = Spacing.lg, top = Spacing.lg, end = Spacing.lg, bottom = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                picture?.invoke()
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = AppTheme.colors.textPrimary)
                    Text(text, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.textSecondary)
                }
            }
            actions()
        }
    }
}

/** This half of the day's check-in: a prompt, or what was noted. Can be hidden in Notifications settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayCheckInBlock(entries: List<MoodEntryEntity>, onHistory: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val gate = rememberNotifGate()
    val now = System.currentTimeMillis(); val today = isoDay(now); val slot = slotNow(now)
    val entry = entries.firstOrNull { it.date == today && it.slot == slot }
    var open by remember { mutableStateOf<String?>(null) } // the slot being edited, fixed when opened so it cannot switch at 15:00
    var remindersOn by remember { mutableStateOf(SLOTS.any { Prefs.checkInOn(ctx, it) }) }
    var picked by remember { mutableIntStateOf(0) } // the face tapped on the card, already chosen when the sheet opens
    TodayCard(if (entry != null) "${slotLabel(slot)} check-in" else if (slot == MORNING) "How are you feeling today?" else "How was your day?", entry?.let(::moodText) ?: "Tap a face to check in, if you like.",
        picture = entry?.let { { MoodFace(it.mood, size = 52.dp) } }) {
        if (entry == null) MoodRow(0) { picked = it; open = slot }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (entry != null) TextButton(onClick = { open = slot }) { Text("Edit") }
            TextButton(onClick = onHistory) { Text("History") }
            // Only offered when both default times are outside quiet hours; otherwise Settings explains the clash.
            if (!remindersOn && SLOTS.none { Prefs.quiet(ctx)?.covers(Prefs.checkInMinutes(ctx, it)) == true }) TextButton(onClick = {
                remindersOn = true; gate.request()
                SLOTS.forEach { Prefs.setCheckInOn(ctx, it, true) }
                scope.launch(Dispatchers.IO) { reconcileReminders(ctx) }
                Toast.makeText(ctx, "Reminders on, around ${timeLabel(Prefs.checkInMinutes(ctx, MORNING))} and ${timeLabel(Prefs.checkInMinutes(ctx, EVENING))}. Change them in Profile, Notifications.", Toast.LENGTH_LONG).show()
            }) { Text("Remind me daily") }
        }
    }
    open?.let { CheckInSheet(it, today, picked) { open = null } }
}

/** The one suggestion worth showing now, or null. */
private fun pickSuggestion(ctx: android.content.Context, entries: List<MoodEntryEntity>, todos: List<TodoEntity>, slots: List<WorkoutSlotEntity>, sessions: List<WorkoutSessionEntity>, reminders: List<ReminderEntity>, learned: List<Pattern>, now: Long): Suggestion? {
    val workout = Prefs.workoutOn(ctx)
    return (listOfNotNull(
        lighterDay(entries, todos, now),
        liftSuggestion(entries, lifters(suggestable(ctx, learned)), now),
        if (workout) missedWorkoutDay(reminders.filter { it.kind == KIND_WORKOUT }, sessions, slots, isoDay(now)) else null,
        if (workout) suggestedMinutes(sessions.filter { it.status == STATUS_DONE && it.timeMinutes != null }.take(8).map { it.timeMinutes!! }, slots.map { it.minutes })?.let { Suggestion.WorkoutTime(it) } else null,
    ) + SLOTS.filter { Prefs.checkInOn(ctx, it) }.mapNotNull { laterCheckIn(entries, it, Prefs.checkInMinutes(ctx, it), Prefs.quiet(ctx)) })
        .firstOrNull { !Prefs.suggestionHidden(ctx, it.key, now) }
}

/** At most one suggestion, with its reason. Nothing changes until the user taps the action. */
@Composable
fun TodaySuggestion(entries: List<MoodEntryEntity>, todos: List<TodoEntity>, slots: List<WorkoutSlotEntity>, sessions: List<WorkoutSessionEntity>, reminders: List<ReminderEntity>, onOpenWorkouts: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val now = System.currentTimeMillis()
    var changes by remember { mutableIntStateOf(0) } // Prefs are not observable: bumped so the next suggestion can show
    var picking by remember { mutableStateOf<Suggestion.LighterDay?>(null) }
    val learned by androidx.compose.runtime.produceState(emptyList<Pattern>(), entries, sessions) { value = withContext(Dispatchers.IO) { learnedPatterns(ctx) } }
    val s = remember(entries, todos, slots, sessions, reminders, learned, changes, now / 60_000) { pickSuggestion(ctx, entries, todos, slots, sessions, reminders, learned, now) }
    val liftAt = (minuteOfDay(now) + 29) / 15 * 15 // the next quarter hour at least 15 minutes away
    if (s != null) {
        val (title, text, action) = when (s) {
            is Suggestion.LighterDay -> Triple("A lighter day?", "Your energy is low today. On days like this you usually finish about ${s.usual}. You could move something to tomorrow.", "Choose tasks")
            is Suggestion.MissedWorkoutDay -> DAY_NAMES[s.dayOfWeek - 1].let { Triple("Is $it a good day?", "${s.missed} of your last ${s.of} $it workouts weren't marked done. Another day may suit you better.", "Review schedule") }
            is Suggestion.WorkoutTime -> Triple("A better workout time?", "You usually work out around ${timeLabel(s.minutes)}. Want your reminders then?", "Move reminders")
            is Suggestion.CheckInTime -> Triple("A better check-in time?", "You usually do your ${s.slot} check-in around ${timeLabel(s.minutes)}. Want the reminder then?", "Move reminder")
            is Suggestion.Lift -> Triple("Something that may lift today?", "Your check-in says today is heavy going. ${s.p.text} Plan “${s.p.example ?: categoryLabel(s.p.category)}” at ${timeLabel(liftAt)}?", "Plan it")
        }
        TodayCard(title, text) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Button(onClick = {
                    when (s) {
                        is Suggestion.LighterDay -> picking = s
                        is Suggestion.MissedWorkoutDay -> onOpenWorkouts()
                        is Suggestion.WorkoutTime -> scope.launch(Dispatchers.IO) { setAllSlotTimes(ctx, s.minutes) }
                        is Suggestion.CheckInTime -> { Prefs.setCheckInMinutes(ctx, s.slot, s.minutes); changes++; scope.launch(Dispatchers.IO) { reconcileReminders(ctx) } }
                        is Suggestion.Lift -> {
                            val b = com.example.myapplication.data.TimeBlockEntity(java.util.UUID.randomUUID().toString(), isoDay(now), liftAt, liftAt + 60,
                                s.p.example ?: categoryLabel(s.p.category), s.p.category, null, null, null, null, null, now, now)
                            Prefs.nudgePattern(ctx, s.p.key, true); Prefs.hideSuggestion(ctx, s.key, dayStart(now) + DAY_MS); changes++
                            scope.launch(Dispatchers.IO) { saveBlock(ctx, b) }
                        }
                    }
                }) { Text(action) }
                if (s is Suggestion.Lift) TextButton(onClick = { Prefs.nudgePattern(ctx, s.p.key, false); changes++ }) { Text("Not for me") }
                // a heavy day is a daily thing: "Not now" for a lift means today only
                TextButton(onClick = { Prefs.hideSuggestion(ctx, s.key, if (s is Suggestion.Lift) dayStart(now) + DAY_MS else now + 14 * DAY_MS); changes++ }) { Text("Not now") }
            }
        }
    }
    picking?.let { p ->
        var chosen by remember { mutableStateOf(emptySet<String>()) } // nothing preselected: the user decides
        AlertDialog(onDismissRequest = { picking = null }, title = { Text("Move to tomorrow") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    p.tasks.forEach { t ->
                        FilterChip(t.id in chosen, { chosen = if (t.id in chosen) chosen - t.id else chosen + t.id }, { Text(t.title, maxLines = 2) },
                            leadingIcon = if (t.id in chosen) ({ Icon(AppIcons.Check, null) }) else null)
                    }
                }
            },
            confirmButton = {
                Button(enabled = chosen.isNotEmpty(), onClick = {
                    val move = p.tasks.filter { it.id in chosen }
                    picking = null; Prefs.hideSuggestion(ctx, p.key, dayStart(now) + DAY_MS); changes++
                    scope.launch(Dispatchers.IO) { move.forEach { rescheduleTodo(ctx, it, tomorrowAt(it), it.dueHasTime) } }
                }) { Text(if (chosen.isEmpty()) "Move" else "Move ${chosen.size}") }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text("Cancel") } })
    }
}

// ---------------------------------------------------------------- history

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoodHistoryScreen(onBack: () -> Unit) {
    val entries by AppDatabase.get(LocalContext.current).moods().observeAll().collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<MoodEntryEntity?>(null) }
    val c = AppTheme.colors
    BackHandler(onBack = onBack)
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent), title = { Text("Mood history") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(AppIcons.ArrowBack, "Back") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            item { Text(if (entries.isEmpty()) "No check-ins yet." else "Tap an entry to edit or delete it.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
            items(entries, key = { it.date + it.slot }) { e ->
                Surface(Modifier.fillMaxWidth().tapRow("Edit") { editing = e }, shape = Radius.large, color = c.surface, border = BorderStroke(1.dp, c.border)) {
                    Row(Modifier.padding(Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        MoodFace(e.mood)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Text("${dateLabel(e.date)} · ${slotLabel(e.slot)}", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text(moodText(e), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                            e.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
                        }
                    }
                }
            }
        }
    }
    editing?.let { CheckInSheet(it.slot, it.date) { editing = null } }
}

// ---------------------------------------------------------------- reschedule, from a notification

/** A task gets a new due date, a workout moves to later the same day, anything else gets a new reminder time. Cancelling changes nothing. */
@Composable
fun RescheduleDialog(reminderId: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var rem by remember { mutableStateOf<ReminderEntity?>(null) }
    LaunchedEffect(reminderId) { rem = withContext(Dispatchers.IO) { AppDatabase.get(ctx).reminders().get(reminderId) }; if (rem == null) onDismiss() } // deleted meanwhile
    val r = rem ?: return
    fun say(text: String) = Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
    fun apply(change: suspend () -> Unit) { scope.launch { withContext(Dispatchers.IO) { change() }; onDismiss() } } // closes only after the change is saved
    if (r.kind != KIND_WORKOUT) {
        DateTimePicker({ ms ->
            if (ms <= System.currentTimeMillis()) say("That time has already passed")
            else apply { if (r.kind == KIND_TODO) r.taskId?.let { AppDatabase.get(ctx).todos().get(it) }?.let { rescheduleTodo(ctx, it, ms, true) } else retimeReminder(ctx, r, ms) }
        }, onDismiss)
        return
    }
    val date = dateOfReminder(r.id)
    val isToday = date == isoDay(System.currentTimeMillis())
    var picking by remember { mutableStateOf(false) }
    if (picking) TimeDialog((GregorianCalendar().get(11) + 1).coerceAtMost(23) * 60, { m ->
        val at = anchorMillis(date, "${m / 60}:${m % 60}")
        if (at == null || at <= System.currentTimeMillis()) say("Pick a time later today") else apply { retimeReminder(ctx, r, at) }
    }, { picking = false })
    else AlertDialog(onDismissRequest = onDismiss, title = { Text("Workout") },
        text = { Text(if (isToday) "Move today's reminder to later today, or skip it. Your weekly schedule stays the same." else "This was for ${dateLabel(date)}, so it can only be skipped.") },
        confirmButton = { if (isToday) Button(onClick = { picking = true }) { Text("Pick a time") } },
        dismissButton = {
            Row {
                TextButton(onClick = { apply { logQuick(ctx, date, STATUS_SKIPPED) } }) { Text("Skip workout") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        })
}
