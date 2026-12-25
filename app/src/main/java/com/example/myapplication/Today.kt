package com.example.myapplication

import com.example.myapplication.ui.components.ActionButton
import com.example.myapplication.ui.components.MoreButton
import com.example.myapplication.ui.components.tapRow
import com.example.myapplication.ui.components.Chevron
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.defaultMinSize
import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import android.content.Intent
import androidx.lifecycle.repeatOnLifecycle
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.learning.planTask
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.components.kind
import com.example.myapplication.ui.components.icon
import com.example.myapplication.ui.components.ResourceCard
import androidx.compose.foundation.lazy.items
import com.example.myapplication.ui.components.icon
import com.example.myapplication.ui.components.label
import com.example.myapplication.ui.theme.Category
import com.example.myapplication.ui.theme.Radius
import com.example.myapplication.ui.theme.Tint
import com.example.myapplication.recommendations.Recommendation
import com.example.myapplication.recommendations.giveFeedback
import com.example.myapplication.recommendations.recommend
import com.example.myapplication.recommendations.undoFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Calm daily-view look. A thin view over the shared tokens (ui/theme/Tokens.kt) so existing call sites keep working. */
class TodayPalette(val bg: Color, val card: Color, val ink: Color, val muted: Color, val border: Color, val accent: Color,
                   val ring: Color, val track: Color, val tints: List<Tint>)

@Composable
fun todayPalette(): TodayPalette {
    val c = AppTheme.colors
    return TodayPalette(bg = c.background, card = c.surface, ink = c.textPrimary, muted = c.textSecondary, border = c.border, accent = c.primary,
        ring = c.success, track = c.track, tints = listOf(c.primaryTint, c.errorTint, c.successTint))
}

private val CardShape = Radius.xl
internal val ActionKinds: List<Triple<String, String, androidx.compose.ui.graphics.vector.ImageVector>> @Composable get() = listOf(
    Triple("more", "More like this", AppIcons.ThumbUp), Triple("less", "Less like this", AppIcons.ThumbDown),
    Triple("known", "Already know this", AppIcons.Check), Triple("later", "Save for later", AppIcons.Schedule),
    Triple("not_relevant", "Not relevant", AppIcons.Close))

private fun startOfToday(): Long = Calendar.getInstance().apply {
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

/** The phone's clock, re-read every minute and whenever the app comes back to the front. */
@Composable
internal fun rememberMinute(): androidx.compose.runtime.State<Long> {
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    return androidx.compose.runtime.produceState(System.currentTimeMillis(), owner) {
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { while (true) { value = System.currentTimeMillis(); kotlinx.coroutines.delay(60_000 - value % 60_000) } }
    }
}

/** The night belongs to the evening before it: morning starts at 5. */
internal fun greeting(now: Long) = when (com.example.myapplication.mood.minuteOfDay(now) / 60) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

@Composable
private fun feedbackLabel(k: String?) = ActionKinds.firstOrNull { it.first == k }?.second ?: "Done"

/** Home. At most 3 picks, each with a "why this" reason; handled items stay visible, struck through, and can be undone. */
@Composable
fun TodayScreen(onOpenRhythm: () -> Unit, onOpenProfile: () -> Unit, onOpenEmail: () -> Unit, onViewAll: () -> Unit, onViewEvents: () -> Unit, onOpenReminders: () -> Unit, onOpenTasks: () -> Unit, onOpenWorkouts: () -> Unit, onOpenMood: () -> Unit,
                onOpenResource: (String) -> Unit = {}, onOpenEvent: (String) -> Unit = {}) {
    val ctx = LocalContext.current
    val p = todayPalette()
    val db = AppDatabase.get(ctx)
    val allItems by db.resources().observeInbox().collectAsState(initial = emptyList())
    val interests by db.interests().observeAll().collectAsState(initial = emptyList())
    val events by db.events().observeAll().collectAsState(initial = emptyList())
    // Learning and events are separate: events never appear among learning picks, the checklist or the waiting count.
    val eventIds = remember(events) { events.map { it.resourceId }.toSet() }
    val items = remember(allItems, eventIds) { allItems.filter { it.id !in eventIds } }
    val now by rememberMinute()
    val tasks by db.learning().observeAll().collectAsState(initial = emptyList())
    val activeTasks = tasks.count { it.status != "completed" }
    val busy = activeTasks >= com.example.myapplication.events.BUSY_TASKS
    val rc = remember(allItems, events, tasks) { com.example.myapplication.events.recContext(allItems, events, activeTasks, com.example.myapplication.events.homeCity(ctx)) }
    val eventRecs = remember(allItems, events, interests, rc) {
        val byId = events.associateBy { it.resourceId }
        // fewer suggestions when the plate is full: a long learning queue is a reason to hold back, not to add more
        com.example.myapplication.events.recommendEvents(allItems.mapNotNull { r -> byId[r.id]?.let { r to it } }, interests, System.currentTimeMillis(), rc).take(if (busy) 1 else 2)
    }
    // events you pinned to Today or this week; the pin lapses by itself and over/cancelled/declined events are dropped
    val pinned = remember(allItems, events) { val byId = allItems.associateBy { it.id }; com.example.myapplication.events.focusedEvents(events.mapNotNull { e -> byId[e.resourceId]?.let { it to e } }, System.currentTimeMillis()).take(5) }
    val reflectDue = remember(allItems, events) { val byId = allItems.associateBy { it.id }; events.filter { it.attendance == "attended" && it.reflectedAt == null }.mapNotNull { e -> byId[e.resourceId]?.let { it to e } }.take(2) }
    val picks = remember(items, interests) { recommend(items, interests, System.currentTimeMillis(), com.example.myapplication.profile.Prefs.pickLimit(ctx)) }
    val dayStart = remember(com.example.myapplication.events.isoDay(now)) { startOfToday() }
    val snoozed = items.filter { it.feedback == "later" && (it.snoozedUntil ?: 0L) > now }
    val handled = items.filter { it.feedback != null && it.feedback != "later" && it.feedback != "planned" && it.updatedAt >= dayStart }.sortedByDescending { it.updatedAt }.take(6)
    val waiting = items.count { it.processingStatus == "pending" }
    val total = picks.size + handled.size
    val scope = rememberCoroutineScope()
    fun io(block: suspend () -> Unit) { scope.launch(Dispatchers.IO) { block() } }
    val todos by db.todos().observeAll().collectAsState(initial = emptyList())
    val taskReminders by db.reminders().observeAll().collectAsState(initial = emptyList())
    val remindIds = remember(taskReminders) { taskReminders.filter { it.kind == com.example.myapplication.reminders.KIND_TODO && it.enabled && it.firedAt == null }.mapNotNull { it.taskId }.toSet() }
    val todayTodos = remember(todos, now / 60_000) { com.example.myapplication.todo.forToday(todos, now) }
    val wSlots by db.workouts().observeSlots().collectAsState(initial = emptyList())
    val wSessions by db.workouts().observeSessions().collectAsState(initial = emptyList())
    val todayIso = com.example.myapplication.events.isoDay(now)
    val moods by db.moods().observeAll().collectAsState(initial = emptyList())
    val showWorkout = com.example.myapplication.profile.Prefs.workoutOn(ctx) &&
        (wSlots.any { it.dayOfWeek == com.example.myapplication.workout.isoDow(java.util.GregorianCalendar()) } || wSessions.any { it.date == todayIso })
    val mail by remember { com.example.myapplication.email.observeMail(ctx) }.collectAsState(initial = emptyList())
    val pressingMail = remember(mail, now / 60_000) { com.example.myapplication.email.pressing(mail, now) }
    var planning by remember { mutableStateOf<com.example.myapplication.email.OpenMail?>(null) }
    var addingTask by remember { mutableStateOf(false) }
    var draftTask by remember { mutableStateOf<com.example.myapplication.data.TodoEntity?>(null) }
    var weekOffset by rememberSaveable { mutableIntStateOf(0) }
    var selectedDay by rememberSaveable { mutableStateOf(todayIso) }
    var openTask by remember { mutableStateOf<com.example.myapplication.data.TodoEntity?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var chosen by remember(todayIso) { mutableStateOf(com.example.myapplication.profile.Prefs.priorities(ctx, todayIso)) }
    val (top3, suggested) = remember(chosen, todos, todayTodos) { com.example.myapplication.dashboard.todayPriorities(chosen, todos, todayTodos) }
    val topIds = top3.map { it.id }.toSet()
    val doneToday = remember(todos, todayIso) { com.example.myapplication.mood.dayProgress(todos, todayIso, todayIso).done.sortedByDescending { it.completedAt } }
    val rhythm = db.rhythm()
    val todayBlocks by remember(todayIso) { rhythm.observeBlocks(todayIso, com.example.myapplication.dashboard.plusDays(todayIso, -1)) }.collectAsState(initial = emptyList())
    val planned = remember(todayBlocks) { todayBlocks.filter { it.date == todayIso && it.linkType == com.example.myapplication.rhythm.LINK_TODO }.mapNotNull { b -> b.linkId?.let { it to b.startMin } }.toMap() }
    val upcoming = remember(taskReminders, allItems, events, now / 60_000) {
        val byId = allItems.filter { !it.isDismissed && it.deletedAt == null }.associateBy { it.id }
        com.example.myapplication.dashboard.upNext(taskReminders, events.mapNotNull { e -> byId[e.resourceId]?.let { eventTitle(it, e) to e } }, now)
    }
    // A new day began (or the clock or zone changed) while the app was in memory: if today was selected, it still is.
    var lastToday by rememberSaveable { mutableStateOf(todayIso) }
    androidx.compose.runtime.LaunchedEffect(todayIso) { if (lastToday != todayIso) { if (selectedDay == lastToday) { selectedDay = todayIso; weekOffset = 0 }; lastToday = todayIso } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // greeting, reminders and profile, then the week at a glance
        item {
            val hello = greeting(now)
            val name = com.example.myapplication.profile.Prefs.name(ctx).trim().substringBefore(' ')
            val goal = com.example.myapplication.profile.Prefs.goal(ctx).trim()
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (name.isEmpty()) "$hello!" else "$hello, $name", color = p.ink, style = MaterialTheme.typography.headlineMedium)
                    Text(java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(java.util.Date(now)) + " · Week ${com.example.myapplication.dashboard.isoWeekOf(todayIso)}",
                        color = p.muted, style = MaterialTheme.typography.bodyMedium)
                    if (goal.isNotEmpty()) Text(goal, color = p.muted, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onOpenReminders) { Icon(AppIcons.Notifications, "Reminders", tint = p.ink) }
                ProfileButton(onOpenProfile)
            }
        }
        // the week strip: swipe or use the arrows to change week, tap a day to see what it holds
        item {
            val live = allItems.filter { !it.isDismissed }.map { it.id }.toSet()
            val cells = com.example.myapplication.dashboard.weekCells(todayIso,
                todos.filter { it.completedAt == null && it.dueAt != null }.map { com.example.myapplication.events.isoDay(it.dueAt!!) }.toSet(),
                events.filter { it.resourceId in live && it.startDate != null && it.attendance != "not_attending" && it.statusFlag != "cancelled" }.map { it.startDate!! }.toSet(),
                if (com.example.myapplication.profile.Prefs.workoutOn(ctx)) wSlots.map { it.dayOfWeek }.toSet() else emptySet(), weekOffset)
            WeekStrip(cells, todayIso, selectedDay, onSelect = { selectedDay = it },
                onWeek = { d -> weekOffset += d; selectedDay = com.example.myapplication.dashboard.plusDays(selectedDay, 7 * d) })
        }
        if (selectedDay != todayIso) item {
            val byId = allItems.associateBy { it.id }
            val agenda = com.example.myapplication.dashboard.dayAgenda(selectedDay, todos, events.mapNotNull { e -> byId[e.resourceId]?.let { it to e } }, wSlots, wSessions,
                com.example.myapplication.profile.Prefs.workoutOn(ctx))
            DayAgendaCard(selectedDay, agenda, remindIds, now, onToggle = { t, on -> io { com.example.myapplication.todo.setTodoDone(ctx, t.id, on) } }, onOpenTask = { openTask = it },
                onAdd = { draftTask = com.example.myapplication.todo.newTodo("", now).copy(dueAt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(selectedDay)?.time) },
                onOpenEvents = onViewEvents, onOpenWorkouts = onOpenWorkouts)
        }
        if (selectedDay == todayIso) item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (com.example.myapplication.profile.Prefs.checkInCard(ctx)) TodayCheckInBlock(moods, onOpenMood)
                TodaySuggestion(moods, todos, wSlots, wSessions, taskReminders, onOpenWorkouts)
                pressingMail.firstOrNull()?.let { m -> MailCard(m.item, pressingMail.size, now, onPlan = { planning = m }, onHandled = { io { db.emails().setHandled(m.ids) } }, onAll = onOpenEmail) }
            }
        }
        // the three that matter, then what's coming: both only for today, and only when there is something to show
        if (selectedDay == todayIso && top3.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(p.card).padding(vertical = 8.dp)) {
                TodayPrioritiesBlock(top3, suggested, planned, remindIds, now, onChoose = { choosing = true },
                    onToggle = { t, on -> io { com.example.myapplication.todo.setTodoDone(ctx, t.id, on) } }, onOpen = { openTask = it },
                    onPlan = { t -> planTask(ctx, t, now, todayIso) })
            }
        }
        if (selectedDay == todayIso && upcoming.isNotEmpty()) item {
            UpNextBlock(upcoming, now, p, onOpen = { u ->
                when {
                    u.taskId != null -> todos.firstOrNull { it.id == u.taskId }?.let { openTask = it } ?: onOpenReminders()
                    u.resourceId != null && u.resourceId in eventIds -> onOpenEvent(u.resourceId)
                    u.resourceId != null -> onOpenResource(u.resourceId)
                    else -> onOpenReminders()
                }
            }, onAll = onOpenReminders)
        }
        // Life Rhythm: the plan for the selected day next to what actually happened, with what the day already holds
        item {
            val live = remember(allItems) { allItems.filter { !it.isDismissed && it.deletedAt == null }.map { it.id }.toSet() }
            DayTimeline(selectedDay, todayIso, now, todos, events.filter { it.resourceId in live }, wSlots, wSessions, com.example.myapplication.profile.Prefs.workoutOn(ctx), p.card, onOpenRhythm)
        }
        // tasks due today, overdue or pinned: completable in place
        item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(p.card).padding(vertical = 8.dp)) {
                // the top 3 are shown above, so they aren't listed twice; the ring still counts the whole day
                TodayTasksBlock(todayTodos.filter { it.id !in topIds }, doneToday.filter { it.id !in topIds }, doneToday.size to (doneToday.size + todayTodos.size), remindIds, now,
                    onAdd = { addingTask = true }, onOpenAll = onOpenTasks,
                    onToggle = { t, on -> io { com.example.myapplication.todo.setTodoDone(ctx, t.id, on) } }, onOpen = { openTask = it })
            }
        }
        if (showWorkout) item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(p.card)) { TodayWorkoutBlock(wSlots, wSessions, onOpenWorkouts) }
        }
        // picks: the same card as Inbox, on the page itself; tapping one opens its detail view, where Open, Plan and your verdict live
        item {
            Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Picks for you", Modifier.weight(1f), color = p.ink, style = MaterialTheme.typography.titleLarge)
                if (total > 0) Text("${handled.size} of $total done", color = p.muted, style = MaterialTheme.typography.bodyMedium)
                if (waiting > 0) Text(" · $waiting waiting", color = p.muted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (picks.isEmpty()) item {
            Text("Nothing to focus on right now. Analysed shares that fit your interests will appear here.", Modifier.padding(horizontal = 8.dp), color = p.muted, style = MaterialTheme.typography.bodyMedium)
        }
        items(picks, key = { "pick-" + it.resource.id }) { rec ->
            val r = rec.resource; val k = r.kind()
            ResourceCard(displayTitle(r), k.category, rec.topics.take(1), { onOpenResource(r.id) }, summary = r.aiSummary ?: r.description,
                icon = k.icon(), label = k.label, footer = resourceFooter(r)) { WhyLine(rec.reason) }
        }
        item { MoreButton("View all in Inbox", onClick = onViewAll) }
        if (pinned.isNotEmpty()) {
            item { Text("Your events", Modifier.padding(start = 8.dp, top = 8.dp), color = p.ink, style = MaterialTheme.typography.titleLarge) }
            items(pinned, key = { "pin-" + it.first.id }) { (r, e, f) ->
                ResourceCard(eventTitle(r, e), Category.Events, listOf(com.example.myapplication.events.eventWhen(e), f.label), { onOpenEvent(r.id) },
                    icon = com.example.myapplication.ui.components.eventKindIcon(e.kind), label = com.example.myapplication.events.kindLabel(e.kind))
            }
        }
        // events worth attending (actionable only, each with why) and reflections waiting to be written
        if (eventRecs.isNotEmpty() || reflectDue.isNotEmpty()) {
            item {
                Column(Modifier.padding(start = 8.dp, top = 8.dp)) {
                    Text("Events for you", color = p.ink, style = MaterialTheme.typography.titleLarge)
                    if (busy) Text("You have $activeTasks learning tasks open, so only the best match is shown.", color = p.muted, style = MaterialTheme.typography.bodySmall)
                }
            }
            items(reflectDue, key = { "refl-" + it.first.id }) { (r, e) ->
                ResourceCard(eventTitle(r, e), Category.Events, listOf("Reflect: what did you take away?"), { onOpenEvent(r.id) },
                    icon = com.example.myapplication.ui.components.eventKindIcon(e.kind), label = com.example.myapplication.events.kindLabel(e.kind))
            }
            items(eventRecs, key = { "rec-" + it.resource.id }) { rec ->
                ResourceCard(eventTitle(rec.resource, rec.event), Category.Events, listOf(com.example.myapplication.events.eventWhen(rec.event), rec.status.label), { onOpenEvent(rec.resource.id) },
                    icon = com.example.myapplication.ui.components.eventKindIcon(rec.event.kind), label = com.example.myapplication.events.kindLabel(rec.event.kind)) { WhyLine(rec.reason) }
            }
        }
        // checklist card: snoozed (unchecked) and handled today (checked, struck through)
        if (snoozed.isNotEmpty() || handled.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().clip(CardShape).background(p.card).padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                snoozed.forEach { r ->
                    CheckRow(r, p, checked = false, trailing = "back " + SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(r.snoozedUntil ?: 0L)), trailingIcon = AppIcons.Schedule) {
                        io { giveFeedback(ctx, r, "known") }
                    }
                }
                handled.forEach { r -> CheckRow(r, p, checked = true, trailing = feedbackLabel(r.feedback).lowercase(), trailingIcon = null) { io { undoFeedback(ctx, r) } } }
            }
        }
    }
    if (choosing) ChoosePrioritiesDialog(com.example.myapplication.todo.pendingSorted(todos, now).take(40), chosen,
        onSave = { ids -> com.example.myapplication.profile.Prefs.setPriorities(ctx, todayIso, ids); chosen = ids; choosing = false }, onDismiss = { choosing = false })
    if (addingTask) TaskEditorSheet(null, false) { addingTask = false }
    planning?.let { m -> PlanDialog(m, now) { planning = null } }
    draftTask?.let { d -> TaskEditorSheet(d, false) { draftTask = null } }
    openTask?.let { t -> TaskEditorSheet(t, t.id in remindIds, onDelete = { io { com.example.myapplication.todo.deleteTodo(ctx, t.id) } }, onDismiss = { openTask = null }) }
}

/**
 * Gives a task an hour in today's plan, linked to it, so starting and finishing it there can tick it off. It starts at the task's own
 * time if that is still ahead, otherwise at the next quarter hour; it can be moved in Your day like any block.
 */
private fun planTask(ctx: android.content.Context, t: com.example.myapplication.data.TodoEntity, now: Long, todayIso: String) {
    val nowMin = com.example.myapplication.mood.minuteOfDay(now)
    val own = t.dueAt?.takeIf { t.dueHasTime && it > now && com.example.myapplication.events.isoDay(it) == todayIso }?.let { com.example.myapplication.mood.minuteOfDay(it) }
    val start = (own ?: ((nowMin + 29) / 15 * 15)).coerceAtMost(23 * 60)
    val b = com.example.myapplication.data.TimeBlockEntity(java.util.UUID.randomUUID().toString(), todayIso, start, start + 60, t.title, com.example.myapplication.rhythm.CAT_TASK,
        com.example.myapplication.rhythm.LINK_TODO, t.id, t.title, null, null, now, now)
    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { com.example.myapplication.rhythm.saveBlock(ctx, b) }
    android.widget.Toast.makeText(ctx, "Planned for ${timeLabel(start)} in Your day. Tap it there to move it.", android.widget.Toast.LENGTH_SHORT).show()
}

/** Reminders about to fire and events today or tomorrow, at most three; hidden when there are none. */
@Composable
private fun UpNextBlock(items: List<com.example.myapplication.dashboard.UpNext>, now: Long, p: TodayPalette, onOpen: (com.example.myapplication.dashboard.UpNext) -> Unit, onAll: () -> Unit) {
    val today = com.example.myapplication.events.isoDay(now)
    Column(Modifier.fillMaxWidth().clip(CardShape).background(p.card).padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Up next", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = p.ink)
            MoreButton("All reminders", onClick = onAll)
        }
        items.forEach { u ->
            val sameDay = com.example.myapplication.events.isoDay(u.at) == today
            val time = if (u.allDay) (if (sameDay) "Today" else "Tomorrow") else (if (sameDay) "" else "Tomorrow\n") + timeLabel(com.example.myapplication.mood.minuteOfDay(u.at))
            Row(Modifier.fillMaxWidth().tapRow { onOpen(u) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(time, Modifier.requiredWidth(72.dp), style = MaterialTheme.typography.labelSmall, color = p.muted)
                Column(Modifier.weight(1f)) {
                    Text(u.title, style = MaterialTheme.typography.bodyLarge, color = p.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(u.what, style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
                Chevron()
            }
        }
    }
}

/** "Why this" under a suggestion: small, muted, at most two lines. */
@Composable
private fun WhyLine(reason: String) = Row(verticalAlignment = Alignment.Top) {
    Icon(AppIcons.Lightbulb, null, Modifier.padding(top = 2.dp).size(14.dp), tint = AppTheme.colors.textSecondary)
    Text("Why this: $reason", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun CheckRow(r: ResourceEntity, p: TodayPalette, checked: Boolean, trailing: String, trailingIcon: ImageVector?, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = androidx.compose.ui.semantics.Role.Checkbox) { onToggle() }.defaultMinSize(minHeight = 48.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).then(if (checked) Modifier.background(p.accent) else Modifier.border(1.5.dp, p.muted, RoundedCornerShape(7.dp))),
            contentAlignment = Alignment.Center) {
            if (checked) Icon(AppIcons.Check, null, Modifier.size(16.dp), tint = AppTheme.colors.onPrimary)
        }
        Text(displayTitle(r), Modifier.padding(start = 14.dp).weight(1f), color = if (checked) p.muted else p.ink, fontSize = 16.sp,
            textDecoration = if (checked) TextDecoration.LineThrough else null, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailingIcon?.let { Icon(it, null, Modifier.size(15.dp), tint = AppTheme.colors.error) }
        Text(" $trailing", color = if (trailingIcon != null) AppTheme.colors.error else p.muted, fontSize = 13.sp)
    }
}

/**
 * Mon-Sun, any week: swipe sideways to move a week, tap a day to select it. The selected day is an ink pill; today keeps an accent tint
 * whenever another day is selected, so tapping it is the way back. A dot means something is due that day.
 */
@Composable
private fun WeekStrip(cells: List<com.example.myapplication.dashboard.DayCell>, todayIso: String, selected: String,
                      onSelect: (String) -> Unit, onWeek: (Int) -> Unit) {
    val c = AppTheme.colors
    val dayFmt = java.text.SimpleDateFormat("EEE", java.util.Locale.getDefault())
    val monthFmt = java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault())
    val iso = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
    val week by androidx.compose.runtime.rememberUpdatedState(onWeek)
    Column(Modifier.fillMaxWidth().clip(CardShape).background(c.surface).padding(horizontal = 8.dp, vertical = 6.dp)
        .pointerInput(Unit) {
            var drag = 0f
            detectHorizontalDragGestures(onDragEnd = { if (drag < -120f) week(1) else if (drag > 120f) week(-1); drag = 0f }, onDragCancel = { drag = 0f }) { _, d -> drag += d }
        }.semantics { customActions = listOf(CustomAccessibilityAction("Next week") { week(1); true }, CustomAccessibilityAction("Previous week") { week(-1); true }) }) {
        Text(runCatching { monthFmt.format(iso.parse(cells[3].iso)!!) }.getOrDefault(""), Modifier.padding(start = 8.dp, top = 4.dp, bottom = 6.dp),
            style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            cells.forEach { d ->
                val name = runCatching { dayFmt.format(iso.parse(d.iso)!!) }.getOrDefault("")
                val on = d.iso == selected
                val past = d.iso < todayIso
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) c.ink else if (d.isToday) c.primaryTint.bg else Color.Transparent)
                    .selectable(on, role = androidx.compose.ui.semantics.Role.Tab, onClick = { onSelect(d.iso) }).padding(vertical = 8.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "$name ${d.dayOfMonth}" + (if (d.isToday) ", today" else "") + (if (d.busy) ", has plans" else "") },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val fg = when { on -> c.onInk; d.isToday -> c.primaryTint.fg; past -> c.textTertiary; else -> c.textSecondary }
                    Text(name, color = fg, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    Text("${d.dayOfMonth}", color = when { on -> c.onInk; d.isToday -> c.primaryTint.fg; past -> c.textTertiary; else -> c.textPrimary },
                        style = MaterialTheme.typography.titleMedium, fontWeight = if (d.isToday) FontWeight.Bold else null)
                    Box(Modifier.size(5.dp).clip(RoundedCornerShape(50)).background(if (!d.busy) Color.Transparent else if (on) c.onInk else c.primary))
                }
            }
        }
    }
}

/** What the selected (non-today) day holds: tasks completable in place, events and the workout open their screens. */
@Composable
private fun DayAgendaCard(dayIso: String, a: com.example.myapplication.dashboard.DayAgenda, remindIds: Set<String>, now: Long,
                          onToggle: (com.example.myapplication.data.TodoEntity, Boolean) -> Unit, onOpenTask: (com.example.myapplication.data.TodoEntity) -> Unit,
                          onAdd: () -> Unit, onOpenEvents: () -> Unit, onOpenWorkouts: () -> Unit) {
    val c = AppTheme.colors
    val label = runCatching { java.text.SimpleDateFormat("EEEE, d MMMM", java.util.Locale.getDefault()).format(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(dayIso)!!) }.getOrDefault(dayIso)
    if (a.isEmpty) { com.example.myapplication.ui.components.PromptCard("Nothing planned", "for $label.", action = "Add a task for this day", onAction = onAdd); return }
    Column(Modifier.fillMaxWidth().clip(CardShape).background(c.surface).padding(vertical = 8.dp)) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            ActionButton("Add", AppIcons.Add, onClick = onAdd)
        }
        a.tasks.forEach { t -> TodoRow(t, now, t.id in remindIds, { on -> onToggle(t, on) }, { onOpenTask(t) }) }
        a.events.forEach { (r, e) ->
            val tint = c.category(Category.Events)
            Row(Modifier.fillMaxWidth().tapRow(onClick = onOpenEvents).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(com.example.myapplication.ui.components.eventKindIcon(e.kind), null, Modifier.size(20.dp), tint = tint.fg)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(eventTitle(r, e), color = c.textPrimary, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(com.example.myapplication.events.eventWhen(e), color = c.textSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (a.workoutStatus != null || a.workoutMinutes != null) Row(Modifier.fillMaxWidth().tapRow(onClick = onOpenWorkouts).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.FitnessCenter, null, Modifier.size(20.dp), tint = c.textSecondary)
            Text(when (a.workoutStatus) { null -> "Workout planned at ${timeLabel(a.workoutMinutes!!)}"; else -> "Workout " + com.example.myapplication.workout.statusLabel(a.workoutStatus).lowercase() },
                Modifier.padding(start = 12.dp), color = c.textPrimary, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
