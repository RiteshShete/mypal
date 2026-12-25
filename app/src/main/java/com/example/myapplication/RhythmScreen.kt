package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import com.example.myapplication.ui.components.AltButton
import com.example.myapplication.ui.components.PickerButton
import com.example.myapplication.ui.components.DeleteButton
import com.example.myapplication.ui.components.tapRow
import androidx.compose.foundation.layout.size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.example.myapplication.ui.components.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.myapplication.rhythm.Advice
import com.example.myapplication.rhythm.ADVICE_REJECTED
import com.example.myapplication.rhythm.ADVICE_ACCEPTED
import com.example.myapplication.rhythm.answerAdvice
import com.example.myapplication.rhythm.currentAdvice
import com.example.myapplication.rhythm.applyChange
import com.example.myapplication.rhythm.changeText
import android.widget.Toast
import com.example.myapplication.dashboard.plusDays
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.RoutineEntity
import com.example.myapplication.data.RoutineExperimentEntity
import com.example.myapplication.data.WeeklyInsightEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.rhythm.CATEGORIES
import com.example.myapplication.rhythm.CAT_FOCUS
import com.example.myapplication.rhythm.X_DROPPED
import com.example.myapplication.rhythm.X_KEPT
import com.example.myapplication.rhythm.X_RUNNING
import com.example.myapplication.rhythm.categoryLabel
import com.example.myapplication.rhythm.dayBounds
import com.example.myapplication.rhythm.deleteRoutine
import com.example.myapplication.rhythm.endAfter
import com.example.myapplication.rhythm.experimentResult
import com.example.myapplication.rhythm.saveRoutine
import com.example.myapplication.rhythm.RC_ADD
import com.example.myapplication.rhythm.RC_DELETE
import com.example.myapplication.rhythm.RC_PAUSE
import com.example.myapplication.rhythm.RC_RESUME
import com.example.myapplication.rhythm.routineChangeKind
import com.example.myapplication.rhythm.routineChangeText
import com.example.myapplication.rhythm.routineProblem
import com.example.myapplication.rhythm.CAT_LEARNING
import com.example.myapplication.rhythm.CAT_PERSONAL
import com.example.myapplication.rhythm.CAT_REST
import com.example.myapplication.rhythm.CAT_WORKOUT
import com.example.myapplication.rhythm.MIN_EACH
import com.example.myapplication.rhythm.Pattern
import com.example.myapplication.rhythm.SUGGEST_FROM
import com.example.myapplication.rhythm.learnedPatterns
import com.example.myapplication.profile.Prefs
import com.example.myapplication.rhythm.storePastWeeks
import com.example.myapplication.rhythm.weekStartOf
import com.example.myapplication.rhythm.weekSummary
import com.example.myapplication.ui.components.SettingsGroup
import com.example.myapplication.ui.theme.AppIcons
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

// Life Rhythm beyond one day: routines (blocks that repeat), experiments with them, and each week in plain words.

private val ROUTINE_DAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private fun daysText(mask: Int) = when (mask and 0x7f) {
    0x7f -> "Every day"; 0x1f -> "Weekdays"; 0x60 -> "Weekends"
    else -> ROUTINE_DAYS.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString(" ")
}
private fun span(start: Int, end: Int) = "${timeLabel(start)}–${timeLabel(end % (24 * 60))}" + if (end > 24 * 60) " +1" else ""
/** Starting points for a new routine; every field can still be changed before saving. Day bits: Mon = 1 … Sun = 64. */
private class RoutineTemplate(val label: String, val title: String, val category: String, val start: Int, val end: Int, val days: Int)
private val ROUTINE_TEMPLATES = listOf(
    RoutineTemplate("Workout", "Workout", CAT_WORKOUT, 7 * 60, 7 * 60 + 45, 0x15),
    RoutineTemplate("Learning", "Learning", CAT_LEARNING, 20 * 60, 20 * 60 + 30, 0x1f),
    RoutineTemplate("Habit", "Read", CAT_PERSONAL, 21 * 60 + 30, 22 * 60, 0x7f),
    RoutineTemplate("Rest", "Wind down", CAT_REST, 22 * 60, 22 * 60 + 30, 0x7f),
)

/** A routine change waiting for the user's yes. [upcoming]: planned days it would redo or remove. */
private class RoutineChange(val kind: String, val r: RoutineEntity, val upcoming: Int)

private fun weekLabel(monday: String) = "Week of " + runCatching {
    java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(monday)!!)
}.getOrDefault(monday)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RhythmScreen(onBack: () -> Unit) {
    var reviewing by rememberSaveable { mutableStateOf(false) }
    if (reviewing) { WeeklyReviewScreen { reviewing = false }; return }
    val ctx = LocalContext.current; val c = AppTheme.colors
    val dao = AppDatabase.get(ctx).rhythm()
    BackHandler(onBack = onBack)
    val routines by remember { dao.observeRoutines() }.collectAsState(initial = emptyList())
    val experiments by remember { dao.observeExperiments() }.collectAsState(initial = emptyList())
    val insights by remember { dao.observeInsights() }.collectAsState(initial = emptyList())
    val now = remember { System.currentTimeMillis() }; val today = isoDay(now)
    var thisWeek by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var editing by remember { mutableStateOf<RoutineEntity?>(null) }
    var trying by remember { mutableStateOf<RoutineExperimentEntity?>(null) }
    var noting by remember { mutableStateOf<WeeklyInsightEntity?>(null) }
    var learned by remember { mutableStateOf<List<Pattern>?>(null) }
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf<RoutineChange?>(null) }
    fun ask(kind: String, r: RoutineEntity) { scope.launch { asking = RoutineChange(kind, r, withContext(Dispatchers.IO) { dao.countRoutineBlocks(r.id, today) }) } }
    var marks by remember { mutableStateOf(0) } // Prefs aren't observable: bumped after "Not true" and friends
    LaunchedEffect(Unit) { learned = withContext(Dispatchers.IO) { learnedPatterns(ctx) } }
    var advice by remember { mutableStateOf<List<Advice>?>(null) }
    var accepting by remember { mutableStateOf<Advice?>(null) }
    LaunchedEffect(marks) { advice = withContext(Dispatchers.IO) { currentAdvice(ctx) } }
    LaunchedEffect(Unit) {
        thisWeek = withContext(Dispatchers.IO) {
            storePastWeeks(ctx)
            val start = weekStartOf(today); val end = plusDays(start, 7); val from = dayBounds(start).first; val to = dayBounds(end).first
            weekSummary(dao.blocksBetween(start, end), dao.sessionsBetween(from, to), from, to, dao.reflectionCount(start, end), today, System.currentTimeMillis())
        }
    }
    LaunchedEffect(experiments, routines) {
        results = withContext(Dispatchers.IO) {
            experiments.associate { x -> x.id to experimentResult(x, routines.firstOrNull { it.id == x.routineId }, x.routineId?.let { dao.sessionsOfRoutine(it) }.orEmpty(), today) }
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent), title = { Text("Insights, routines and your week") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(AppIcons.ArrowBack, "Back") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = Spacing.lg, top = Spacing.sm, end = Spacing.lg, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            item { Heading("Suggestions") }
            item {
                SettingsGroup {
                    Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        val list = advice
                        if (list != null && list.isEmpty()) Text("Nothing to suggest right now. Suggestions come from your own records, and only when the numbers clearly show something.",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        list.orEmpty().forEach { a ->
                            Column {
                                Text(a.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                                Text("Why: ${a.why}", style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                                Text("Based on ${a.basis.removePrefix("From ").replaceFirstChar { it.lowercase() }}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                                Row {
                                    ActionButton("Accept", AppIcons.Check) { accepting = a }
                                    TextButton(onClick = { answerAdvice(ctx, a, ADVICE_REJECTED); marks++ }) { Text("Not for me") }
                                    TextButton(onClick = { answerAdvice(ctx, a, "later:$today"); marks++ }) { Text("Not now") }
                                }
                            }
                        }
                        if (list != null && Prefs.restAsked(ctx) != today)
                            AltButton("I need more rest") { Prefs.setRestAsked(ctx, today); marks++ }
                    }
                }
            }
            item { Heading("What myPal has learned") }
            item {
                val all = learned
                val shown = remember(all, marks) { all.orEmpty().filter { !Prefs.patternHidden(ctx, it.key) } }
                SettingsGroup {
                    Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        if (all != null && shown.isEmpty()) Text("Nothing certain yet. Rate your activities and do the evening check-in: a finding shows here once there are " +
                            "at least $MIN_EACH entries on each side. It's worked out on your phone and never leaves it.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                        shown.forEach { p ->
                            val off = remember(p.key, marks) { Prefs.patternWeight(ctx, p.key) < SUGGEST_FROM }
                            Column {
                                Text(p.text, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                                Text(p.basis + if (off) " You said its suggestions aren't for you." else "", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                                Row {
                                    TextButton(onClick = { Prefs.setPatternHidden(ctx, p.key, true); marks++ }) { Text("Not true") }
                                    if (off) TextButton(onClick = { Prefs.resetPatternWeight(ctx, p.key); marks++ }) { Text("Suggest again") }
                                }
                            }
                        }
                        val hidden = all.orEmpty().size - shown.size
                        if (hidden > 0) TextButton(onClick = { all.orEmpty().forEach { Prefs.setPatternHidden(ctx, it.key, false) }; marks++ }) { Text("Show $hidden marked not true") }
                    }
                }
            }
            item { Heading("This week so far") }
            item { SettingsGroup { Text(thisWeek ?: "…", Modifier.padding(Spacing.lg), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) } }
            item { AltButton("Open the weekly review", AppIcons.CalendarMonth) { reviewing = true } }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Heading("Routines", Modifier.weight(1f))
                    ActionButton("Add routine", AppIcons.Add) { editing = RoutineEntity(UUID.randomUUID().toString(), "", CAT_FOCUS, 9 * 60, 10 * 60, 0x1f, active = true, createdAt = 0, updatedAt = 0) }
                }
            }
            if (routines.isEmpty()) item { Note("A routine is a block that repeats, like reading at 9 PM on weekdays. It appears on those days by itself, and you can still move or skip a day there.") }
            items(routines, key = { it.id }) { r ->
                Row(Modifier.fillMaxWidth().tapRow("Edit") { editing = r }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.bodyLarge, color = if (r.active) c.textPrimary else c.textTertiary)
                        Text("${daysText(r.daysMask)} · ${span(r.startMin, r.endMin)} · ${categoryLabel(r.category)}" + if (r.active) "" else " · paused",
                            style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    Switch(r.active, { on -> ask(if (on) RC_RESUME else RC_PAUSE, r.copy(active = on)) },
                        Modifier.semantics { contentDescription = if (r.active) "Pause ${r.title}" else "Turn ${r.title} back on" })
                }
            }

            item { Heading("Experiments") }
            if (experiments.isEmpty()) item { Note("Try a change to a routine for a week or two, then see how often you did it and how it felt, against before. Start one from a routine.") }
            items(experiments, key = { it.id }) { x ->
                Column(Modifier.fillMaxWidth().tapRow("Open") { trying = x }.padding(vertical = 8.dp)) {
                    Text(x.change, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
                    Text("${x.routineTitle} · " + when (x.status) { X_KEPT -> "kept"; X_DROPPED -> "dropped"; else -> "until ${x.endDate ?: "you stop it"}" },
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    results[x.id]?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
                }
            }

            if (insights.isNotEmpty()) item { Heading("Earlier weeks") }
            items(insights, key = { it.weekStart }) { w ->
                Column(Modifier.fillMaxWidth().tapRow("Edit note") { noting = w }.padding(vertical = 8.dp)) {
                    Text(weekLabel(w.weekStart), style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                    Text(w.summary, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    Text(w.userNote?.let { "Your note: $it" } ?: "Add a note", style = MaterialTheme.typography.bodySmall, color = if (w.userNote == null) c.primaryTint.fg else c.textPrimary)
                }
            }
        }
    }

    editing?.let { r ->
        val isNew = routines.none { it.id == r.id }
        RoutineSheet(r, isNew, onTry = { editing = null; trying = it }, onSave = { ask(routineChangeKind(if (isNew) null else r, it), it) },
            onDelete = { ask(RC_DELETE, r) }, onDismiss = { editing = null })
    }
    accepting?.let { a ->
        AlertDialog(onDismissRequest = { accepting = null }, title = { Text(a.title) },
            text = { Text(changeText(a.change) + " Nothing else changes.") },
            confirmButton = {
                Button(onClick = {
                    accepting = null
                    scope.launch {
                        val problem = withContext(Dispatchers.IO) { applyChange(ctx, a.change) }
                        if (problem == null) answerAdvice(ctx, a, ADVICE_ACCEPTED)
                        else Toast.makeText(ctx, problem, Toast.LENGTH_LONG).show()
                        marks++
                    }
                }) { Text("Make this change") }
            },
            dismissButton = { TextButton(onClick = { accepting = null }) { Text("Cancel") } })
    }
    asking?.let { a ->
        val t = a.r.title.trim()
        AlertDialog(onDismissRequest = { asking = null },
            title = { Text(when (a.kind) { RC_ADD -> "Add “$t”?"; RC_PAUSE -> "Pause “$t”?"; RC_RESUME -> "Turn “$t” back on?"; RC_DELETE -> "Delete “$t”?"; else -> "Apply changes to “$t”?" }) },
            text = { Text(routineChangeText(a.kind, t, a.upcoming)) },
            confirmButton = {
                val label = when (a.kind) { RC_ADD -> "Add"; RC_PAUSE -> "Pause"; RC_RESUME -> "Turn on"; RC_DELETE -> "Delete"; else -> "Apply" }
                val go = {
                    asking = null
                    scope.launch { withContext(Dispatchers.IO) { if (a.kind == RC_DELETE) deleteRoutine(ctx, a.r.id) else saveRoutine(ctx, a.r) }; editing = null }
                    Unit
                }
                if (a.kind == RC_DELETE) DeleteButton(label, go) else Button(onClick = go) { Text(label) }
            },
            dismissButton = { TextButton(onClick = { asking = null }) { Text("Cancel") } })
    }
    trying?.let { x -> ExperimentSheet(x, isNew = experiments.none { it.id == x.id }, result = results[x.id], today = today, onDismiss = { trying = null }) }
    noting?.let { w -> WeekNoteDialog(w) { noting = null } }
}

@Composable private fun Heading(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = Spacing.sm), style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
@Composable private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RoutineSheet(r0: RoutineEntity, isNew: Boolean, onTry: (RoutineExperimentEntity) -> Unit, onSave: (RoutineEntity) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val c = AppTheme.colors
    var r by remember { mutableStateOf(r0) }
    var picking by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (isNew) "New routine" else "Routine", style = MaterialTheme.typography.titleLarge)
            if (isNew) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ROUTINE_TEMPLATES.forEach { t ->
                    FilterChip(r.title == t.title && r.category == t.category, {
                        r = r.copy(title = t.title, category = t.category, startMin = t.start, endMin = t.end, daysMask = t.days)
                    }, { Text(t.label) })
                }
            }
            OutlinedTextField(r.title, { r = r.copy(title = it) }, Modifier.fillMaxWidth(), label = { Text("What") }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CATEGORIES.forEach { cat -> FilterChip(r.category == cat, { r = r.copy(category = cat) }, { Text(categoryLabel(cat)) }) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Time", Modifier.weight(1f), color = c.textSecondary)
                PickerButton(timeLabel(r.startMin)) { picking = "start" }
                Text("–")
                PickerButton(timeLabel(r.endMin % (24 * 60)) + if (r.endMin > 24 * 60) " +1" else "") { picking = "end" }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ROUTINE_DAYS.forEachIndexed { i, d -> val bit = 1 shl i; FilterChip(r.daysMask and bit != 0, { r = r.copy(daysMask = r.daysMask xor bit) }, { Text(d) }) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("On", Modifier.weight(1f)); Switch(r.active, { r = r.copy(active = it) })
            }
            Text("Nothing changes until you confirm. Changes apply from today, to days you haven't edited by hand. Past days keep what was planned.",
                style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            problem?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    problem = routineProblem(r)
                    if (problem == null) onSave(r.copy(createdAt = if (isNew) System.currentTimeMillis() else r.createdAt))
                }) { Text("Save") }
                if (!isNew) OutlinedButton(onClick = {
                    val today = isoDay(System.currentTimeMillis())
                    onTry(RoutineExperimentEntity(UUID.randomUUID().toString(), r0.id, r0.title, "", today, plusDays(today, 13), X_RUNNING, null, 0, 0))
                }) { Text("Try a change") }
                if (!isNew) TextButton(onClick = onDelete) { Text("Delete", color = c.error) }
            }
        }
    }
    when (picking) {
        "start" -> TimeDialog(r.startMin, { m -> r = r.copy(startMin = m, endMin = m + (r.endMin - r.startMin)); picking = null }, { picking = null })
        "end" -> TimeDialog(r.endMin % (24 * 60), { m -> r = r.copy(endMin = endAfter(r.startMin, m)); picking = null }, { picking = null })
    }
}

/** An experiment: a change tried for a set time. Ending it is the user's call: keep it or drop it, with an optional note. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ExperimentSheet(x0: RoutineExperimentEntity, isNew: Boolean, result: String?, today: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val c = AppTheme.colors; val scope = rememberCoroutineScope()
    var x by remember { mutableStateOf(x0) }
    var problem by remember { mutableStateOf<String?>(null) }
    fun save(edited: RoutineExperimentEntity) {
        if (edited.change.isBlank()) { problem = "Say what you'll change"; return }
        val now = System.currentTimeMillis()
        scope.launch(Dispatchers.IO) {
            AppDatabase.get(ctx).rhythm().upsertExperiment(edited.copy(change = edited.change.trim().take(300), resultNote = edited.resultNote?.trim()?.ifBlank { null },
                createdAt = if (isNew) now else edited.createdAt, updatedAt = now))
        }
        onDismiss()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (isNew) "Try a change to “${x.routineTitle}”" else x.routineTitle, style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(x.change, { x = x.copy(change = it) }, Modifier.fillMaxWidth(), label = { Text("What will you change?") },
                placeholder = { Text("Read before bed instead of after lunch") })
            if (x.status == X_RUNNING) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 4).forEach { w -> val end = plusDays(x.startDate, 7 * w - 1); FilterChip(x.endDate == end, { x = x.copy(endDate = end) }, { Text(if (w == 1) "1 week" else "$w weeks") }) }
            }
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
            if (!isNew) OutlinedTextField(x.resultNote ?: "", { x = x.copy(resultNote = it) }, Modifier.fillMaxWidth(), label = { Text("How did it feel? (optional)") })
            problem?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { save(x) }) { Text(if (isNew) "Start" else "Save") }
                if (!isNew && x.status == X_RUNNING) {
                    OutlinedButton(onClick = { save(x.copy(status = X_KEPT, endDate = minOf(x.endDate ?: today, today))) }) { Text("Keep the change") }
                    OutlinedButton(onClick = { save(x.copy(status = X_DROPPED, endDate = minOf(x.endDate ?: today, today))) }) { Text("Drop it") }
                }
                if (!isNew) TextButton(onClick = { scope.launch(Dispatchers.IO) { AppDatabase.get(ctx).rhythm().deleteExperiment(x.id) }; onDismiss() }) { Text("Delete", color = c.error) }
            }
            if (x.status == X_RUNNING) Text("Nothing changes by itself: edit the routine if the change needs a new time or days.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
    }
}

@Composable
private fun WeekNoteDialog(w: WeeklyInsightEntity, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf(w.userNote ?: "") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(weekLabel(w.weekStart)) }, text = {
        OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Your note on this week") })
    }, confirmButton = {
        Button(onClick = {
            scope.launch(Dispatchers.IO) { AppDatabase.get(ctx).rhythm().upsertInsight(w.copy(userNote = note.trim().take(1000).ifBlank { null })) }; onDismiss()
        }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
