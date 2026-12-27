package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import com.example.myapplication.ui.components.AltButton
import com.example.myapplication.ui.components.PickerButton
import com.example.myapplication.ui.components.MoreButton
import com.example.myapplication.ui.components.tapRow
import com.example.myapplication.ui.components.Chevron
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.defaultMinSize
import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.foundation.layout.size
import com.example.myapplication.ui.theme.Spacing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.example.myapplication.ui.components.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.ActivitySessionEntity
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.ExperienceRating
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.mood.minuteOfDay
import com.example.myapplication.reminders.combineLocal
import com.example.myapplication.rhythm.CATEGORIES
import com.example.myapplication.rhythm.CAT_EVENT
import com.example.myapplication.rhythm.CAT_FOCUS
import com.example.myapplication.rhythm.CAT_LEARNING
import com.example.myapplication.rhythm.CAT_OTHER
import com.example.myapplication.rhythm.CAT_PERSONAL
import com.example.myapplication.rhythm.CAT_REST
import com.example.myapplication.rhythm.CAT_TASK
import com.example.myapplication.rhythm.CAT_UNSTRUCTURED
import com.example.myapplication.rhythm.CAT_WORKOUT
import com.example.myapplication.rhythm.LINK_EVENT
import com.example.myapplication.rhythm.LINK_LEARNING
import com.example.myapplication.rhythm.LINK_TODO
import com.example.myapplication.rhythm.LINK_WORKOUT
import com.example.myapplication.rhythm.OUTCOME_DONE
import com.example.myapplication.rhythm.OUTCOME_PARTIAL
import com.example.myapplication.rhythm.OUTCOME_STOPPED
import com.example.myapplication.rhythm.SessionState
import com.example.myapplication.rhythm.SourceItem
import com.example.myapplication.rhythm.activeMs
import com.example.myapplication.rhythm.activeMsWithin
import com.example.myapplication.rhythm.actualMs
import com.example.myapplication.rhythm.categoryLabel
import com.example.myapplication.rhythm.completeActivity
import com.example.myapplication.rhythm.rateActivity
import com.example.myapplication.profile.Prefs
import com.example.myapplication.rhythm.PART_START
import com.example.myapplication.rhythm.Pattern
import com.example.myapplication.rhythm.learnedPatterns
import com.example.myapplication.rhythm.suggestable
import com.example.myapplication.rhythm.timeHint
import com.example.myapplication.rhythm.dayBounds
import com.example.myapplication.rhythm.deleteActivity
import com.example.myapplication.rhythm.deleteBlock
import com.example.myapplication.rhythm.durationText
import com.example.myapplication.rhythm.endAfter
import com.example.myapplication.rhythm.ensureRoutineBlocks
import com.example.myapplication.rhythm.editActivityTimes
import com.example.myapplication.rhythm.newSession
import com.example.myapplication.rhythm.pauseActivity
import com.example.myapplication.rhythm.plannedMs
import com.example.myapplication.rhythm.recordActivity
import com.example.myapplication.rhythm.resumeActivity
import com.example.myapplication.rhythm.saveBlock
import com.example.myapplication.rhythm.sourceItems
import com.example.myapplication.rhythm.startActivity
import com.example.myapplication.rhythm.stateOf
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Radius
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.UUID

// Life Rhythm on Today: the plan for a day (blocks), what actually happened (sessions), and what the day already holds elsewhere.

private fun clock(ms: Long) = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ms))
private fun dayAndClock(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
private fun outcomeText(s: ActivitySessionEntity) = when (s.outcome) { OUTCOME_DONE -> " · done"; OUTCOME_PARTIAL -> " · partly done"; OUTCOME_STOPPED -> " · stopped"; else -> "" }
private fun dayLabel(iso: String) = runCatching {
    java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault()).format(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(iso)!!)
}.getOrDefault(iso)

@Composable
private fun categoryColor(c: String): Color = when (c) {
    CAT_WORKOUT -> AppTheme.colors.success
    CAT_EVENT -> AppTheme.colors.error
    CAT_REST, CAT_PERSONAL, CAT_UNSTRUCTURED -> AppTheme.colors.textTertiary
    else -> AppTheme.colors.primary
}

/** One line of the timeline, ordered by [startMin]. */
private sealed class Line(val startMin: Int) {
    /** [carried]: yesterday's block that runs past midnight, shown at the top of this day. */
    class Block(val b: TimeBlockEntity, val sessions: List<ActivitySessionEntity>, val carried: Boolean) : Line(if (carried) 0 else b.startMin)
    class Source(val s: SourceItem) : Line(s.startMin)
    class Actual(val s: ActivitySessionEntity, m: Int) : Line(m)
    class Now(m: Int) : Line(m)
}

/** The selected day's timeline. Blocks and sessions come from Room; tasks, events and workouts from the caller's existing lists. */
@Composable
fun DayTimeline(date: String, todayIso: String, now: Long, todos: List<TodoEntity>, events: List<EventEntity>, slots: List<WorkoutSlotEntity>,
                workouts: List<WorkoutSessionEntity>, workoutOn: Boolean, card: Color, onOpenRhythm: () -> Unit) {
    val ctx = LocalContext.current; val c = AppTheme.colors; val scope = rememberCoroutineScope()
    val dao = AppDatabase.get(ctx).rhythm()
    val bounds = remember(date, now / 3_600_000) { dayBounds(date) } // re-read hourly: a zone change moves the day's edges
    val from = bounds.first; val to = bounds.second
    val blocks by remember(date) { dao.observeBlocks(date, com.example.myapplication.dashboard.plusDays(date, -1)) }.collectAsState(initial = emptyList())
    val reflection by remember(date) { dao.observeReflection(date) }.collectAsState(initial = null)
    LaunchedEffect(date) { withContext(Dispatchers.IO) { ensureRoutineBlocks(ctx, date) } }
    var reflecting by remember { mutableStateOf(false) }
    val sessions by remember(from, to) { dao.observeSessions(from, to) }.collectAsState(initial = emptyList())
    val open by remember { dao.observeOpen() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<TimeBlockEntity?>(null) }
    var session by remember { mutableStateOf<ActivitySessionEntity?>(null) }
    var newRecord by remember { mutableStateOf(false) }
    var completing by remember { mutableStateOf<ActivitySessionEntity?>(null) }
    var rateNext by remember { mutableStateOf<String?>(null) } // just finished: offered once inline, never a dialog
    var rating by remember { mutableStateOf<ActivitySessionEntity?>(null) }
    val learned by androidx.compose.runtime.produceState(emptyList<Pattern>(), sessions) { value = withContext(Dispatchers.IO) { learnedPatterns(ctx) } }
    fun io(block: suspend () -> Unit) { scope.launch(Dispatchers.IO) { block() } }
    val nowMin = minuteOfDay(now)
    fun newBlock(start: Int, title: String = "", category: String = CAT_FOCUS, link: SourceItem? = null): TimeBlockEntity {
        val s = start.coerceIn(0, 24 * 60 - 1); val real = link?.takeIf { it.linkType != CAT_WORKOUT } // a planned workout slot is not a record to link
        return TimeBlockEntity(UUID.randomUUID().toString(), date, s, s + 60, title, category, real?.linkType, real?.linkId, real?.title, null, null, now, now)
    }

    val lines = remember(blocks, sessions, todos, events, slots, workouts, now / 60_000, date) {
        val byBlock = sessions.groupBy { it.blockId }
        val blockIds = blocks.map { it.id }.toSet()
        buildList<Line> {
            blocks.forEach { add(Line.Block(it, byBlock[it.id].orEmpty(), carried = it.date != date)) }
            val recorded = sessions.mapNotNull { it.linkId }.toSet() // a workout logged from a session is already shown as that session
            sourceItems(date, blocks, todos, events, slots, workouts.filter { it.id !in recorded }, workoutOn).forEach { add(Line.Source(it)) }
            sessions.filter { it.blockId == null || it.blockId !in blockIds }.forEach { add(Line.Actual(it, if (it.startAt < from) 0 else minuteOfDay(it.startAt))) }
            if (date == todayIso) add(Line.Now(nowMin))
        }.sortedBy { it.startMin }
    }

    Column(Modifier.fillMaxWidth().clip(Radius.xl).background(card).padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (date == todayIso) "Your day" else "Plan for ${dayLabel(date)}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
            TextButton(onClick = { newRecord = true; session = newSession("", CAT_FOCUS, now, start = now - 30 * 60_000L, end = now) }) { Text("Record") }
            ActionButton("Add block", AppIcons.Add) { editing = newBlock(if (date == todayIso) (nowMin + 14) / 15 * 15 else 9 * 60) }
        }
        open.forEach { s ->
            OpenSessionRow(s, now, onPause = { io { pauseActivity(ctx, s.id) } }, onResume = { io { resumeActivity(ctx, s.id) } },
                onDone = { completing = s }, onOpen = { newRecord = false; session = s })
        }
        rateNext?.let { id -> sessions.find { it.id == id && it.endAt != null && it.rating == null } }?.let { s ->
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("How did “${s.title.ifBlank { categoryLabel(s.category) }}” feel?", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                ActionButton("Rate") { rating = s; rateNext = null }
                TextButton(onClick = { rateNext = null }) { Text("Later") }
            }
        }
        if (lines.none { it !is Line.Now }) Text("Nothing planned. Add a block for focus, rest or anything else, or record something you did.",
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        lines.forEach { l ->
            when (l) {
                is Line.Now -> Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Now", Modifier.width(64.dp), style = MaterialTheme.typography.labelSmall, color = c.error)
                    HorizontalDivider(Modifier.weight(1f), color = c.error)
                }
                is Line.Block -> {
                    val sub = (if (l.carried) "From yesterday · " else if (l.b.endMin > 24 * 60) "Until tomorrow · " else "") + categoryLabel(l.b.category) + (l.b.linkTitle?.let { " · $it" } ?: "")
                    val measure = "Planned ${durationText(plannedMs(l.b))}" + if (l.sessions.isNotEmpty()) " · actual ${durationText(actualMs(l.sessions, now))}" else ""
                    TimelineRow((if (l.carried) "…" else timeLabel(l.b.startMin)) + "\n" + timeLabel(l.b.endMin % (24 * 60)), l.b.title, sub, measure, categoryColor(l.b.category), solid = true,
                        onClick = { editing = l.b }) {
                        if (l.sessions.none { it.endAt == null }) ActionButton("Start") {
                            io { startActivity(ctx, newSession(l.b.title, l.b.category, System.currentTimeMillis(), l.b.id, l.b.linkType, l.b.linkId, l.b.linkTitle)) }
                        }
                    }
                }
                is Line.Source -> {
                    val where = when (l.s.category) { CAT_TASK -> "Tasks"; CAT_EVENT -> "Events"; else -> "Workouts" }
                    TimelineRow(timeLabel(l.s.startMin) + (l.s.endMin?.let { "\n" + timeLabel(it % (24 * 60)) } ?: ""), l.s.title, "From $where · not planned yet",
                        null, categoryColor(l.s.category), solid = false, onClick = { editing = newBlock(l.s.startMin, l.s.title, l.s.category, l.s) }) {}
                }
                is Line.Actual -> TimelineRow(clock(l.s.startAt) + "\n" + (l.s.endAt?.let { clock(it) } ?: "…"), l.s.title.ifBlank { categoryLabel(l.s.category) },
                    "Without a plan" + (l.s.linkTitle?.let { " · $it" } ?: ""), "Actual ${durationText(activeMsWithin(l.s, from, to, now))}" + outcomeText(l.s),
                    categoryColor(l.s.category), solid = false, onClick = { newRecord = false; session = l.s }) {
                    if (l.s.endAt != null && l.s.rating == null) ActionButton("Rate") { rating = l.s }
                }
            }
        }
        if (date <= todayIso) Column(Modifier.fillMaxWidth().tapRow { reflecting = true }.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.Center) {
            val r = reflection
            Text(if (r == null) "Reflect on the day" else "Your reflection", style = MaterialTheme.typography.labelLarge, color = c.primaryTint.fg)
            r?.let { listOfNotNull(it.wentWell?.let { w -> "Went well: $w" }, it.drained?.let { d -> "Drained you: $d" }, it.tomorrow?.let { t -> "Next: $t" }) }
                ?.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 2) }
        }
        MoreButton("Insights, routines and your week", Modifier.padding(start = 8.dp), onOpenRhythm)
    }
    if (reflecting) {
        val (done, open) = remember(blocks, sessions, todos, date, now / 60_000) {
            val p = com.example.myapplication.mood.dayProgress(todos, date, todayIso)
            com.example.myapplication.rhythm.dayInReview(date, blocks, sessions, p.done, p.open, now)
        }
        ReflectionSheet(date, reflection, done, open, onDismiss = { reflecting = false })
    }

    editing?.let { b ->
        BlockSheet(b, isNew = blocks.none { it.id == b.id }, sessions = sessions.filter { it.blockId == b.id }, now = now, todos = todos, events = events, learned = learned,
            onRecord = { newRecord = true; session = it }, onOpenSession = { newRecord = false; session = it }, onDismiss = { editing = null })
    }
    session?.let { s -> SessionSheet(s, isNew = newRecord, now = now, onFinish = { completing = s; session = null }, onDismiss = { session = null }) }
    completing?.let { s -> CompleteDialog(s, now, onDone = { rateNext = s.id }, onDismiss = { completing = null }) }
    rating?.let { s -> RatingSheet(s, onDismiss = { rating = null }) }
}

@Composable
private fun TimelineRow(time: String, title: String, sub: String, measure: String?, color: Color, solid: Boolean, onClick: () -> Unit, action: @Composable () -> Unit) {
    val c = AppTheme.colors
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).tapRow(onClick = onClick).padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(time, Modifier.width(64.dp), style = MaterialTheme.typography.labelSmall, color = c.textSecondary)
        // a wide bar is your plan; a thin one is something that lives in Tasks, Events or Workouts, or something you did without a plan
        Box(Modifier.width(if (solid) 4.dp else 2.dp).fillMaxHeight().clip(Radius.xl).background(color))
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 2)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1)
            measure?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
        }
        action()
        Chevron()
    }
}

/** A running or paused activity, from any day. It lives in the database, so it is still here after the app was closed. */
@Composable
private fun OpenSessionRow(s: ActivitySessionEntity, now: Long, onPause: () -> Unit, onResume: () -> Unit, onDone: () -> Unit, onOpen: () -> Unit) {
    val c = AppTheme.colors; val paused = stateOf(s) == SessionState.Paused
    Row(Modifier.fillMaxWidth().tapRow(onClick = onOpen).background(c.primaryTint.bg).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.title.ifBlank { categoryLabel(s.category) }, style = MaterialTheme.typography.bodyLarge, color = c.textPrimary, maxLines = 1)
            Text((if (paused) "Paused · " else "Running · ") + durationText(activeMs(s, now)) + " since " + clock(s.startAt), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
        if (paused) TextButton(onClick = onResume) { Text("Resume") } else TextButton(onClick = onPause) { Text("Pause") }
        Button(onClick = onDone) { Text("Finish") }
    }
}

// ---------------------------------------------------------------- block editor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun BlockSheet(b0: TimeBlockEntity, isNew: Boolean, sessions: List<ActivitySessionEntity>, now: Long, todos: List<TodoEntity>, events: List<EventEntity>, learned: List<Pattern>,
                       onRecord: (ActivitySessionEntity) -> Unit, onOpenSession: (ActivitySessionEntity) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val c = AppTheme.colors; val scope = rememberCoroutineScope()
    var b by remember { mutableStateOf(b0) }
    var picking by remember { mutableStateOf<String?>(null) } // start, end, day, link
    var problem by remember { mutableStateOf<String?>(null) }
    val hints = remember(learned) { suggestable(ctx, learned) }
    var hintOff by remember { mutableStateOf(false) }
    /** Saves, then runs [then] on success; a problem is shown instead. */
    fun save(edited: TimeBlockEntity = b, then: () -> Unit = onDismiss) {
        scope.launch { val p = withContext(Dispatchers.IO) { saveBlock(ctx, edited) }; problem = p; if (p == null) then() }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (isNew) "Plan a block" else "Block", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(b.title, { b = b.copy(title = it) }, Modifier.fillMaxWidth(), label = { Text("What") }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CATEGORIES.forEach { cat -> FilterChip(b.category == cat, { b = b.copy(category = cat) }, { Text(categoryLabel(cat)) }) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), itemVerticalAlignment = Alignment.CenterVertically) {
                Text("When", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                PickerButton(dayLabel(b.date)) { picking = "day" }
                PickerButton(timeLabel(b.startMin)) { picking = "start" }
                Text("–")
                PickerButton(timeLabel(b.endMin % (24 * 60)) + if (b.endMin > 24 * 60) " +1" else "") { picking = "end" }
            }
            if (!hintOff) timeHint(hints, b.category, b.startMin)?.let { p ->
                val to = p.bestMin ?: PART_START[p.best!!]
                Column {
                    Text(p.text, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    Row {
                        ActionButton("Move to ${timeLabel(to)}") { Prefs.nudgePattern(ctx, p.key, true); b = b.copy(startMin = to, endMin = to + (b.endMin - b.startMin)) }
                        TextButton(onClick = { Prefs.nudgePattern(ctx, p.key, false); hintOff = true }) { Text("Not for me") }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(b.linkTitle?.let { "Attached: $it" } ?: "Not attached to anything", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                if (b.linkId != null) TextButton(onClick = { b = b.copy(linkType = null, linkId = null, linkTitle = null) }) { Text("Remove") }
                AltButton("Attach", AppIcons.Link) { picking = "link" }
            }
            problem?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
            if (!isNew) {
                Text("Planned ${durationText(plannedMs(b0))}" + if (sessions.isNotEmpty()) " · actual ${durationText(actualMs(sessions, now))} in ${sessions.size} session${if (sessions.size > 1) "s" else ""}" else " · nothing recorded yet",
                    style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
                sessions.forEach { s ->
                    Text("${clock(s.startAt)}–${s.endAt?.let { clock(it) } ?: if (s.pausedAt != null) "paused" else "now"} · ${durationText(activeMs(s, now))}${outcomeText(s)}${if (s.endAt != null && s.rating == null) " · not rated" else ""}",
                        Modifier.fillMaxWidth().tapRow("Open") { onDismiss(); onOpenSession(s) }.padding(vertical = 14.dp), style = MaterialTheme.typography.bodyMedium, color = c.primaryTint.fg)
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { save() }) { Text("Save") }
                if (!isNew && sessions.none { it.endAt == null }) OutlinedButton(onClick = {
                    save { scope.launch(Dispatchers.IO) { startActivity(ctx, newSession(b.title, b.category, System.currentTimeMillis(), b.id, b.linkType, b.linkId, b.linkTitle)) }; onDismiss() }
                }) { Text("Start now") }
                if (!isNew) OutlinedButton(onClick = {
                    save { onDismiss(); onRecord(newSession(b.title, b.category, now, b.id, b.linkType, b.linkId, b.linkTitle, start = now - plannedMs(b), end = now)) }
                }) { Text("Record") }
                if (!isNew) TextButton(onClick = { save(b.copy(date = com.example.myapplication.dashboard.plusDays(b.date, 1))) }) { Text("Move to next day") }
                if (!isNew) TextButton(onClick = { scope.launch(Dispatchers.IO) { deleteBlock(ctx, b.id) }; onDismiss() }) { Text("Delete", color = c.error) }
            }
            if (!isNew && sessions.isNotEmpty()) Text("Moving or deleting the plan never changes what you recorded.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        }
    }
    when (picking) {
        "start" -> TimeDialog(b.startMin, { m -> b = b.copy(startMin = m, endMin = m + (b.endMin - b.startMin)); picking = null }, { picking = null })
        "end" -> TimeDialog(b.endMin % (24 * 60), { m -> b = b.copy(endMin = endAfter(b.startMin, m)); picking = null }, { picking = null })
        "day" -> DayDialog(b.date, { d -> b = b.copy(date = d); picking = null }, { picking = null })
        "link" -> LinkDialog(todos, events, b.date, onPick = { type, id, title, cat ->
            b = b.copy(linkType = type, linkId = id, linkTitle = title, title = b.title.ifBlank { title },
                category = if (b.category == CAT_FOCUS || b.category == CAT_OTHER) cat else b.category)
            picking = null
        }, onDismiss = { picking = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayDialog(iso: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val utc = TimeZone.getTimeZone("UTC")
    val st = rememberDatePickerState(initialSelectedDateMillis = dayBounds(iso, utc).first)
    DatePickerDialog(onDismissRequest = onDismiss, confirmButton = { Button(onClick = { st.selectedDateMillis?.let { onPick(com.example.myapplication.events.isoDay(it, utc)) } }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }) { DatePicker(st) }
}

/** Open tasks, upcoming events and learning tasks to attach. A workout block needs no link: logging it in Workouts makes one. */
@Composable
private fun LinkDialog(todos: List<TodoEntity>, events: List<EventEntity>, date: String, onPick: (String, String, String, String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val learning by remember { AppDatabase.get(ctx).learning().observeAll() }.collectAsState(initial = emptyList())
    val options = todos.filter { it.completedAt == null }.map { listOf(LINK_TODO, it.id, it.title, CAT_TASK) } +
        events.filter { (it.startDate ?: "") >= date && it.statusFlag != "cancelled" }.sortedBy { it.startDate }.take(10).map { listOf(LINK_EVENT, it.resourceId, it.name ?: "Event", CAT_EVENT) } +
        learning.filter { it.status != "completed" }.map { listOf(LINK_LEARNING, it.id, it.title, CAT_LEARNING) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Attach") }, confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (options.isEmpty()) Text("No open tasks, upcoming events or learning tasks.")
            options.forEach { (type, id, title, cat) ->
                Text("${categoryLabel(cat)} · $title", Modifier.fillMaxWidth().tapRow("Attach") { onPick(type, id, title, cat) }.padding(vertical = 14.dp), maxLines = 2)
            }
        }
    })
}

// ---------------------------------------------------------------- sessions

/** Edit what actually happened, or record something new ([isNew]). Times are instants, so they stay right whatever the clock or zone does. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SessionSheet(s0: ActivitySessionEntity, isNew: Boolean, now: Long, onFinish: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val c = AppTheme.colors; val scope = rememberCoroutineScope()
    var s by remember { mutableStateOf(s0) }
    var picking by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val open = s0.endAt == null && !isNew
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (isNew) "Record an activity" else "Activity", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(s.title, { s = s.copy(title = it) }, Modifier.fillMaxWidth(), label = { Text("What") }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { CATEGORIES.forEach { cat -> FilterChip(s.category == cat, { s = s.copy(category = cat) }, { Text(categoryLabel(cat)) }) } }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Started", Modifier.weight(1f), color = c.textSecondary)
                PickerButton(dayAndClock(s.startAt)) { picking = "start" }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ended", Modifier.weight(1f), color = c.textSecondary)
                PickerButton(s.endAt?.let { dayAndClock(it) } ?: "Still going") { picking = "end" }
            }
            Text("Active ${durationText(activeMs(s, now))}" + (if (s.pausedMs > 0) " · paused ${durationText(s.pausedMs)}" else "") + (s.linkTitle?.let { " · $it" } ?: ""),
                style = MaterialTheme.typography.bodyMedium, color = c.textPrimary)
            if (s.endAt != null && !isNew) RatingRows(s.rating ?: ExperienceRating()) { s = s.copy(rating = it) }
            problem?.let { Text(it, color = c.error, style = MaterialTheme.typography.bodySmall) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    scope.launch {
                        val p = withContext(Dispatchers.IO) {
                            if (isNew) recordActivity(ctx, s.copy(title = s.title.ifBlank { categoryLabel(s.category) }, outcome = s.outcome ?: OUTCOME_DONE))
                            else editActivityTimes(ctx, s.id, s.startAt, s.endAt) ?: run {
                                val dao = AppDatabase.get(ctx).rhythm()
                                dao.session(s.id)?.let { cur -> dao.upsertSession(cur.copy(title = s.title.ifBlank { cur.title }, category = s.category, updatedAt = System.currentTimeMillis())) }
                                if (s.rating != s0.rating) rateActivity(ctx, s.id, s.rating)
                                null
                            }
                        }
                        problem = p; if (p == null) onDismiss()
                    }
                }) { Text("Save") }
                if (open) OutlinedButton(onClick = onFinish) { Text("Finish…") }
                if (!isNew) TextButton(onClick = { scope.launch(Dispatchers.IO) { deleteActivity(ctx, s.id) }; onDismiss() }) { Text("Delete", color = c.error) }
            }
        }
    }
    when (picking) {
        "start" -> InstantDialog(s.startAt, { t -> s = s.copy(startAt = t); picking = null }, { picking = null })
        "end" -> InstantDialog(s.endAt ?: now, { t -> s = s.copy(endAt = t); picking = null }, { picking = null })
    }
}

/** Date, then time, both starting from [initial]. The shared picker always starts at 9:00, which is wrong for correcting a time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InstantDialog(initial: Long, onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var day by remember { mutableStateOf<Long?>(null) }
    val d = day
    if (d == null) {
        val utc = TimeZone.getTimeZone("UTC")
        val st = rememberDatePickerState(initialSelectedDateMillis = dayBounds(com.example.myapplication.events.isoDay(initial), utc).first)
        DatePickerDialog(onDismissRequest = onDismiss, confirmButton = { Button(onClick = { st.selectedDateMillis?.let { day = it } }) { Text("Next") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }) { DatePicker(st) }
    } else {
        val cal = GregorianCalendar().apply { timeInMillis = initial }
        val ts = rememberTimePickerState(cal.get(11), cal.get(12), android.text.format.DateFormat.is24HourFormat(ctx))
        AlertDialog(onDismissRequest = onDismiss, text = { TimePicker(ts) },
            confirmButton = { Button(onClick = { onPick(combineLocal(d, ts.hour, ts.minute)) }) { Text("Set") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RatingRows(r: ExperienceRating, onChange: (ExperienceRating) -> Unit) {
    val c = AppTheme.colors
    @Composable fun Scale(name: String, question: String, value: Int?, set: (Int?) -> Unit) = Column {
        Text("$name · $question", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { n -> FilterChip(value == n, { set(if (value == n) null else n) }, { Text("$n") }, Modifier.semantics { contentDescription = "$name $n of 5" }) }
        }
    }
    Text("How did it feel? Optional, 1 = low, 5 = high", style = MaterialTheme.typography.titleSmall)
    Scale("Presence", "how focused and present you were", r.presence) { onChange(r.copy(presence = it)) }
    Scale("Clarity", "how clear-minded you felt", r.clarity) { onChange(r.copy(clarity = it)) }
    Scale("Fulfilment", "how worthwhile it felt", r.fulfilment) { onChange(r.copy(fulfilment = it)) }
    OutlinedTextField(r.ratingNote ?: "", { onChange(r.copy(ratingNote = it)) }, Modifier.fillMaxWidth(), label = { Text("Note (optional)") })
    listOfNotNull(r.enjoyment?.let { "enjoyment $it" }, r.energyAfter?.let { "energy afterwards $it" }).takeIf { it.isNotEmpty() }
        ?.let { Text("Rated earlier: ${it.joinToString(" · ")}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
}

/** Rating on its own, opened by the user from the timeline: now, later, or again to change it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RatingSheet(s: ActivitySessionEntity, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var r by remember { mutableStateOf(s.rating ?: ExperienceRating()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(s.title.ifBlank { categoryLabel(s.category) }, style = MaterialTheme.typography.titleLarge)
            RatingRows(r) { r = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { scope.launch(Dispatchers.IO) { rateActivity(ctx, s.id, r) }; onDismiss() }) { Text("Save") }
                TextButton(onClick = onDismiss) { Text("Later") }
            }
        }
    }
}

/** Finishing is always the user's call: how it went, and whether the linked task or workout changes too (only if ticked). */
@Composable
private fun CompleteDialog(s: ActivitySessionEntity, now: Long, onDone: () -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var outcome by remember { mutableStateOf(OUTCOME_DONE) }
    var mark by remember { mutableStateOf(false) }
    val linkLabel = when {
        s.linkType == LINK_TODO -> "Also mark “${s.linkTitle}” as done".takeIf { outcome == OUTCOME_DONE }
        s.category == CAT_WORKOUT && s.linkType != LINK_WORKOUT -> "Also log it in Workouts (${durationText(activeMs(s, now))})".takeIf { outcome != OUTCOME_STOPPED }
        else -> null
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Finish “${s.title.ifBlank { categoryLabel(s.category) }}”") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Active ${durationText(activeMs(s, now))}", style = MaterialTheme.typography.bodyMedium)
            listOf(OUTCOME_DONE to "Done", OUTCOME_PARTIAL to "Partly done", OUTCOME_STOPPED to "Stopped, not done").forEach { (k, label) ->
                Row(Modifier.fillMaxWidth().selectable(outcome == k, role = Role.RadioButton) { outcome = k }.defaultMinSize(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) { RadioButton(outcome == k, null, Modifier.padding(end = Spacing.md)); Text(label) }
            }
            linkLabel?.let { Row(Modifier.fillMaxWidth().toggleable(mark, role = Role.Checkbox) { mark = it }.defaultMinSize(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(mark, null, Modifier.padding(end = Spacing.md)); Text(it) } }
        }
    }, confirmButton = {
        Button(onClick = {
            scope.launch(Dispatchers.IO) { completeActivity(ctx, s.id, outcome, null, mark && linkLabel != null) }; onDone(); onDismiss()
        }) { Text("Finish") }
    }, dismissButton = { TextButton(onClick = onDismiss) { Text("Not yet") } })
}

/**
 * The day in one place, all optional: mood, energy and notes (stored as that day's evening check-in, so they are never kept twice),
 * what got done and what is still open (read-only), then three short questions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReflectionSheet(date: String, r: com.example.myapplication.data.DailyReflectionEntity?, done: List<String>, open: List<String>, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val c = AppTheme.colors
    var well by remember { mutableStateOf(r?.wentWell ?: "") }
    var drained by remember { mutableStateOf(r?.drained ?: "") }
    var next by remember { mutableStateOf(r?.tomorrow ?: "") }
    var evening by remember { mutableStateOf<com.example.myapplication.data.MoodEntryEntity?>(null) }
    var mood by remember { mutableStateOf(0) }; var energy by remember { mutableStateOf(0) }; var note by remember { mutableStateOf("") }
    LaunchedEffect(date) {
        withContext(Dispatchers.IO) { AppDatabase.get(ctx).moods().get(date, com.example.myapplication.mood.EVENING) }
            ?.let { evening = it; mood = it.mood; energy = it.energy; note = it.note ?: "" }
    }
    @Composable fun List(title: String, lines: List<String>, empty: String) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        if (lines.isEmpty()) Text(empty, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        lines.take(8).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, color = c.textPrimary) }
        if (lines.size > 8) Text("and ${lines.size - 8} more", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Reflect on ${dayLabel(date)}", style = MaterialTheme.typography.titleLarge)
            Text("Answer any, or none.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Text("Overall mood", style = MaterialTheme.typography.titleSmall)
            MoodRow(mood) { mood = it }
            Text("Energy", style = MaterialTheme.typography.titleSmall)
            EnergyRow(energy) { energy = it }
            if ((mood == 0) != (energy == 0) || (mood == 0 && note.isNotBlank())) Text("Pick both mood and energy to keep them and your notes.", style = MaterialTheme.typography.bodySmall, color = c.error)
            else Text("Saved as your evening check-in for this day.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            List("Done", done, "Nothing recorded or ticked off yet.")
            List("Still open", open, "Nothing left open.")
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Notes (optional)") })
            OutlinedTextField(well, { well = it }, Modifier.fillMaxWidth(), label = { Text("What went well?") })
            OutlinedTextField(drained, { drained = it }, Modifier.fillMaxWidth(), label = { Text("What drained you?") })
            OutlinedTextField(next, { next = it }, Modifier.fillMaxWidth(), label = { Text("What would you change next time?") })
            Button(onClick = {
                val now = System.currentTimeMillis()
                fun t(v: String) = v.trim().take(1000).ifBlank { null }
                val e = evening
                scope.launch(Dispatchers.IO) {
                    AppDatabase.get(ctx).rhythm().upsertReflection(com.example.myapplication.data.DailyReflectionEntity(date, t(well), t(drained), t(next), r?.createdAt ?: now, now))
                    if (mood > 0 && energy > 0 && (e == null || e.mood != mood || e.energy != energy || (e.note ?: "") != note.trim()))
                        com.example.myapplication.mood.saveMood(ctx, com.example.myapplication.data.MoodEntryEntity(date, com.example.myapplication.mood.EVENING, mood, energy, t(note), e?.createdAt ?: now, now))
                }
                onDismiss()
            }) { Text("Save") }
        }
    }
}
