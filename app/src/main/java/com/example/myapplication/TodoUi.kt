package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import com.example.myapplication.ui.components.MoreButton
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import com.example.myapplication.ui.theme.AppIcons
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import com.example.myapplication.ui.theme.Radius
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.todo.NOTES_MAX
import com.example.myapplication.todo.PRIORITY_HIGH
import com.example.myapplication.todo.PRIORITY_LOW
import com.example.myapplication.todo.PRIORITY_MEDIUM
import com.example.myapplication.todo.PRIORITY_NONE
import com.example.myapplication.todo.Section
import com.example.myapplication.todo.completedSorted
import com.example.myapplication.todo.dayStart
import com.example.myapplication.todo.deleteTodo
import com.example.myapplication.todo.isDueToday
import com.example.myapplication.todo.isOverdue
import com.example.myapplication.todo.newTodo
import com.example.myapplication.todo.pendingSorted
import com.example.myapplication.todo.rescheduleTodo
import com.example.myapplication.todo.saveTodo
import com.example.myapplication.todo.sectionOf
import com.example.myapplication.todo.setTodoDone
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Eyebrow
import com.example.myapplication.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** The Tasks tab: a To-do list and the existing learning tasks, switched with chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TasksScreen(startSegment: String = "todo") {
    var segment by rememberSaveable { mutableStateOf(startSegment) }
    Column(Modifier.fillMaxSize()) {
        com.example.myapplication.ui.components.SegmentedTabs(listOf("To-do", "Learning"), if (segment == "todo") 0 else 1, { segment = if (it == 0) "todo" else "learning" },
            Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm))
        Box(Modifier.weight(1f)) { if (segment == "todo") TodoScreen() else LearningScreen() }
    }
}

// ---------------------------------------------------------------- formatting

private fun tomorrowStart(now: Long): Long = Calendar.getInstance().apply { timeInMillis = dayStart(now); add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis

/** "Today", "Tomorrow" or a short date, plus the time when one was set. */
internal fun dueLabel(t: TodoEntity, now: Long): String? {
    val due = t.dueAt ?: return null
    val day = when (dayStart(due)) { dayStart(now) -> "Today"; tomorrowStart(now) -> "Tomorrow"; else -> java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault()).format(Date(due)) }
    return if (t.dueHasTime) day + " · " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(due)) else day
}

private fun priorityLabel(p: Int) = when (p) { PRIORITY_HIGH -> "High priority"; PRIORITY_MEDIUM -> "Medium priority"; PRIORITY_LOW -> "Low priority"; else -> null }

// ---------------------------------------------------------------- shared row

/** One task. The checkbox completes or undoes; the row opens the editor. Everything wraps, so large text never clips. */
@Composable
internal fun TodoRow(t: TodoEntity, now: Long, hasReminder: Boolean, onToggle: (Boolean) -> Unit, onClick: () -> Unit, menu: (@Composable () -> Unit)? = null) {
    val c = AppTheme.colors
    val done = t.completedAt != null
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).defaultMinSize(minHeight = 56.dp).padding(horizontal = Spacing.sm, vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(done, onToggle, colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = c.primary, checkmarkColor = c.onPrimary))
        Column(Modifier.weight(1f).padding(vertical = Spacing.xs), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t.title, style = MaterialTheme.typography.bodyLarge, color = if (done) c.textTertiary else c.textPrimary,
                textDecoration = if (done) TextDecoration.LineThrough else null, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(dueLabel(t, now), priorityLabel(t.priority).takeIf { !done })
            if (meta.isNotEmpty() || hasReminder) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                val overdue = !done && isOverdue(t, now)
                Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = if (overdue) c.error else if (t.priority == PRIORITY_HIGH && !done) c.warning else c.textSecondary)
                if (hasReminder && !done) Icon(AppIcons.Notifications, "Reminder set", Modifier.size(14.dp), tint = c.textTertiary)
            }
        }
        menu?.invoke()
    }
}

// ---------------------------------------------------------------- To-do list

@Composable
fun TodoScreen() {
    val ctx = LocalContext.current
    val db = AppDatabase.get(ctx)
    val scope = rememberCoroutineScope()
    val todos by db.todos().observeAll().collectAsState(initial = emptyList())
    val reminders by db.reminders().observeAll().collectAsState(initial = emptyList())
    val remindIds = remember(reminders) { reminders.filter { it.kind == com.example.myapplication.reminders.KIND_TODO && it.enabled && it.firedAt == null }.mapNotNull { it.taskId }.toSet() }
    val snackbar = remember { SnackbarHostState() }
    var showDone by rememberSaveable { mutableStateOf(false) }
    var collapsed by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })) { mutableStateOf(emptySet<String>()) }
    var editing by remember { mutableStateOf<TodoEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val pending = remember(todos, now / 60_000) { pendingSorted(todos, now) }
    val done = remember(todos) { completedSorted(todos) }

    fun toggle(t: TodoEntity, on: Boolean) = scope.launch {
        withContext(Dispatchers.IO) { setTodoDone(ctx, t.id, on) }
        if (on && snackbar.showSnackbar("Task completed", "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) withContext(Dispatchers.IO) { setTodoDone(ctx, t.id, false) }
    }
    fun delete(t: TodoEntity) = scope.launch {
        val had = t.id in remindIds
        withContext(Dispatchers.IO) { deleteTodo(ctx, t.id) }
        if (snackbar.showSnackbar("Task deleted", "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) withContext(Dispatchers.IO) { saveTodo(ctx, t, had) }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(horizontal = Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                FilterChip(!showDone, { showDone = false }, { Text("Pending (${pending.size})") })
                FilterChip(showDone, { showDone = true }, { Text("Completed (${done.size})") })
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = Spacing.sm, top = Spacing.sm, end = Spacing.sm, bottom = 96.dp)) {
                if (!showDone) {
                    if (pending.isEmpty()) item { com.example.myapplication.ui.components.PromptCard("No pending tasks", "Add one here, or tap the mic and say it.", Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.md)) }
                    Section.entries.forEach { sec ->
                        val rows = pending.filter { sectionOf(it, now) == sec }
                        if (rows.isNotEmpty()) {
                            val open = sec.name !in collapsed
                            item(key = "h-$sec") { SectionHeader("${sec.label} · ${rows.size}", open, if (sec == Section.Overdue) AppTheme.colors.error else AppTheme.colors.textPrimary) { collapsed = if (open) collapsed + sec.name else collapsed - sec.name } }
                            if (open) items(rows, key = { it.id }) { t -> PendingRow(t, now, t.id in remindIds, ::toggle, { editing = t }, { delete(t) }) }
                        }
                    }
                } else {
                    if (done.isEmpty()) item { EmptyText("Nothing completed yet.") }
                    items(done, key = { it.id }) { t ->
                        TodoRow(t, now, false, { on -> toggle(t, on) }, { editing = t }) { RowMenu { item("Delete") { delete(t) } } }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(onClick = { adding = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.lg), icon = { Icon(AppIcons.Add, null) }, text = { Text("New task") })
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    }
    if (adding) TaskEditorSheet(null, false) { adding = false }
    editing?.let { t -> TaskEditorSheet(t, t.id in remindIds, onDelete = { delete(t) }, onDismiss = { editing = null }) }
}

@Composable
private fun EmptyText(text: String) = Text(text, Modifier.padding(Spacing.lg), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.textSecondary)

@Composable
private fun PendingRow(t: TodoEntity, now: Long, hasReminder: Boolean, toggle: (TodoEntity, Boolean) -> Unit, open: () -> Unit, delete: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    TodoRow(t, now, hasReminder, { on -> toggle(t, on) }, open) {
        RowMenu {
            item("Tomorrow") { scope.launch(Dispatchers.IO) { rescheduleTodo(ctx, t, tomorrowAt(t), t.dueHasTime) } }
            item("Pick date and time…") { picking = true }
            if (t.dueAt != null) item("Remove due date") { scope.launch(Dispatchers.IO) { rescheduleTodo(ctx, t, null, false) } }
            item("Delete") { delete() }
        }
    }
    if (picking) DateTimePicker({ ms -> picking = false; scope.launch(Dispatchers.IO) { rescheduleTodo(ctx, t, ms, true) } }, { picking = false })
}

/** Tomorrow at the same time of day if the task has one, else tomorrow's date. */
internal fun tomorrowAt(t: TodoEntity): Long {
    val now = System.currentTimeMillis(); val tomorrow = tomorrowStart(now)
    if (!t.dueHasTime || t.dueAt == null) return tomorrow
    val cal = Calendar.getInstance().apply { timeInMillis = t.dueAt }
    return Calendar.getInstance().apply { timeInMillis = tomorrow; set(Calendar.HOUR_OF_DAY, cal.get(Calendar.HOUR_OF_DAY)); set(Calendar.MINUTE, cal.get(Calendar.MINUTE)) }.timeInMillis
}

internal class MenuScope { val entries = mutableListOf<Pair<String, () -> Unit>>(); fun item(label: String, onClick: () -> Unit) { entries += label to onClick } }

@Composable
internal fun RowMenu(label: String = "Task actions", build: MenuScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    val items = MenuScope().apply(build).entries
    Box {
        IconButton(onClick = { open = true }) { Icon(AppIcons.MoreVert, label) }
        DropdownMenu(open, { open = false }) { items.forEach { (label, act) -> DropdownMenuItem({ Text(label) }, { open = false; act() }) } }
    }
}

// ---------------------------------------------------------------- editor (also used by Today)

/** Create (initial = null) or edit a task. Saving never loses the task: a reminder that cannot be set only produces a notice. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskEditorSheet(initial: TodoEntity?, hadReminder: Boolean, onDelete: (() -> Unit)? = null, onSave: () -> Unit = {}, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val gate = rememberNotifGate()
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var priority by remember { mutableStateOf(initial?.priority ?: PRIORITY_NONE) }
    var dueAt by remember { mutableStateOf(initial?.dueAt) }
    var hasTime by remember { mutableStateOf(initial?.dueHasTime ?: false) }
    var remind by remember { mutableStateOf(hadReminder) }
    var onToday by remember { mutableStateOf(initial?.onToday ?: false) }
    var picking by remember { mutableStateOf(false) }
    val now = System.currentTimeMillis()
    val preview = TodoEntity("", "", null, dueAt, hasTime, 0, null, false, 0, 0)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.lg).padding(bottom = Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text(if (initial == null) "New task" else "Edit task", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Task") }, maxLines = 3)
            OutlinedTextField(notes, { notes = it }, Modifier.fillMaxWidth(), label = { Text("Notes (optional)") }, maxLines = 4)
            Text("Priority", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                listOf(PRIORITY_NONE to "None", PRIORITY_LOW to "Low", PRIORITY_MEDIUM to "Medium", PRIORITY_HIGH to "High").forEach { (p, label) ->
                    FilterChip(priority == p, { priority = p }, { Text(label) }, leadingIcon = if (p == PRIORITY_NONE) null else ({ Icon(AppIcons.Flag, null, Modifier.size(16.dp)) }))
                }
            }
            Text("Due" + (dueLabel(preview, now)?.let { ": $it" } ?: ""), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(false, { dueAt = dayStart(now); hasTime = false }, { Text("Today") })
                FilterChip(false, { dueAt = tomorrowStart(now); hasTime = false }, { Text("Tomorrow") })
                FilterChip(false, { picking = true }, { Text("Pick date and time") })
                if (dueAt != null) FilterChip(false, { dueAt = null; hasTime = false; remind = false }, { Text("No date") })
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Remind me when due", style = MaterialTheme.typography.bodyLarge)
                    Text(if (dueAt == null) "Set a due date first" else if (hasTime) (com.example.myapplication.profile.Prefs.quiet(ctx)?.endAfter(dueAt!!)?.let { "When quiet hours end, at " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)) } ?: "At the due time") else "At 9:00 on the due day", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
                }
                androidx.compose.material3.Switch(remind, { remind = it; if (it) gate.request() }, enabled = dueAt != null)
            }
            if (remind) NotifNotice(gate)
            if (remind && hasTime && gate.allowed) ExactNotice()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Show on Today", style = MaterialTheme.typography.bodyLarge)
                    Text("Tasks due today or overdue always show", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
                }
                androidx.compose.material3.Switch(onToday, { onToday = it })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) TextButton(onClick = { onDelete(); onDismiss() }, colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = AppTheme.colors.error)) { Text("Delete") }
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(enabled = title.isNotBlank(), onClick = {
                    val base = initial ?: newTodo(title, now)
                    val task = base.copy(title = title.trim().take(200), notes = notes.trim().ifEmpty { null }?.take(NOTES_MAX), priority = priority, dueAt = dueAt, dueHasTime = hasTime && dueAt != null, onToday = onToday)
                    val wantReminder = remind && dueAt != null
                    scope.launch(Dispatchers.IO) {
                        val ok = saveTodo(ctx, task, wantReminder)
                        if (!ok && wantReminder) withContext(Dispatchers.Main) { Toast.makeText(ctx, "Saved, but that reminder time has already passed", Toast.LENGTH_LONG).show() }
                    }
                    onSave(); onDismiss()
                }) { Text("Save") }
            }
        }
    }
    if (picking) DateTimePicker({ ms -> picking = false; dueAt = ms; hasTime = true }, { picking = false })
}

/** Today's task block: overdue, due today and pinned tasks, each completable in place. */
@Composable
internal fun TodayTasksBlock(todos: List<TodoEntity>, done: List<TodoEntity>, progress: Pair<Int, Int>, remindIds: Set<String>, now: Long, onAdd: () -> Unit, onOpenAll: () -> Unit, onToggle: (TodoEntity, Boolean) -> Unit, onOpen: (TodoEntity) -> Unit) {
    val c = AppTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Text("Tasks", Modifier.weight(1f).padding(start = Spacing.sm), style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            val (doneToday, total) = progress
            if (total > 0) com.example.myapplication.ui.components.LevelRing(doneToday / total.toFloat(), Modifier.clearAndSetSemantics { contentDescription = "$doneToday of $total done" }, size = 40.dp, stroke = 4.dp) {
                Text("$doneToday/$total", style = MaterialTheme.typography.bodySmall, color = c.textPrimary)
            }
            ActionButton("Add", AppIcons.Add, onClick = onAdd)
        }
        if (todos.isEmpty() && done.isEmpty()) Text("Nothing due today. Add a task, or tap the mic and say it.", Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm), style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
        todos.take(5).forEach { t -> TodoRow(t, now, t.id in remindIds, { on -> onToggle(t, on) }, { onOpen(t) }) }
        // finished today stay here, struck through, so a tick can be undone where it was made
        done.take(3).forEach { t -> TodoRow(t, now, false, { on -> onToggle(t, on) }, { onOpen(t) }) }
        MoreButton(if (todos.size > 5) "View all tasks (${todos.size - 5} more today)" else "View all tasks", Modifier.padding(horizontal = Spacing.sm), onOpenAll)
    }
}

/**
 * Today's three. Chosen ones stay after they're done (struck through, so a tick can be undone); [suggested] means nothing was chosen
 * and these are just the first open tasks. [planned]: task id to the start of its time block today.
 */
@Composable
internal fun TodayPrioritiesBlock(items: List<TodoEntity>, suggested: Boolean, planned: Map<String, Int>, remindIds: Set<String>, now: Long,
                                  onChoose: () -> Unit, onToggle: (TodoEntity, Boolean) -> Unit, onOpen: (TodoEntity) -> Unit, onPlan: (TodoEntity) -> Unit) {
    val c = AppTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            Text("Top 3 today", Modifier.weight(1f).padding(start = Spacing.sm), style = MaterialTheme.typography.titleLarge, color = c.textPrimary)
            TextButton(onClick = onChoose) { Text(if (suggested) "Choose" else "Change") }
        }
        if (suggested) Text("Suggested from your tasks. Choose the three that matter most.", Modifier.padding(horizontal = Spacing.lg), style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        items.forEach { t ->
            TodoRow(t, now, t.id in remindIds, { on -> onToggle(t, on) }, { onOpen(t) }) {
                if (t.completedAt == null) planned[t.id]?.let { Text("Planned ${timeLabel(it)}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
                    ?: IconButton(onClick = { onPlan(t) }) { Icon(AppIcons.Schedule, "Plan time for ${t.title}", tint = c.textSecondary) }
            }
        }
    }
}

/** Pick up to three open tasks; nothing is preselected unless already chosen. Clearing goes back to the suggestion. */
@Composable
internal fun ChoosePrioritiesDialog(open: List<TodoEntity>, chosen: List<String>, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    var picked by remember { mutableStateOf(chosen.filter { id -> open.any { it.id == id } }) }
    androidx.compose.material3.AlertDialog(onDismissRequest = onDismiss, title = { Text("Today's top 3") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (open.isEmpty()) Text("No open tasks yet. Add one first.")
            open.forEach { t ->
                val on = t.id in picked
                Row(Modifier.fillMaxWidth().toggleable(on, enabled = on || picked.size < 3, role = Role.Checkbox) { picked = if (on) picked - t.id else picked + t.id }.defaultMinSize(minHeight = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, null, enabled = on || picked.size < 3)
                    Text(t.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }, confirmButton = { Button(onClick = { onSave(picked) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { onSave(emptyList()) }) { Text("Clear") } })
}

/** Tappable group header with a chevron, like the Morning / Workload groups of a day planner. */
@Composable
private fun SectionHeader(text: String, open: Boolean, color: androidx.compose.ui.graphics.Color, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(Radius.medium).clickable(onClickLabel = if (open) "Collapse" else "Expand", role = Role.Button, onClick = onToggle).defaultMinSize(minHeight = 48.dp)
        .padding(start = Spacing.sm, top = Spacing.md, bottom = Spacing.xs, end = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (open) AppIcons.ExpandMore else AppIcons.ChevronRight, null, Modifier.size(20.dp), tint = color)
        Text(text, Modifier.padding(start = Spacing.xs), style = MaterialTheme.typography.titleSmall, color = color)
    }
}
