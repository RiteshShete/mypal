package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.theme.AppIcons
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.example.myapplication.ui.components.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.todo.PRIORITY_HIGH
import com.example.myapplication.todo.PRIORITY_LOW
import com.example.myapplication.todo.PRIORITY_MEDIUM
import com.example.myapplication.todo.newTodo
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Radius
import com.example.myapplication.ui.theme.Spacing
import com.example.myapplication.voice.Command
import com.example.myapplication.voice.Due
import com.example.myapplication.voice.Outcome
import com.example.myapplication.voice.Plan
import com.example.myapplication.voice.Speech
import com.example.myapplication.voice.SpeechFailure
import com.example.myapplication.voice.SpeechSession
import com.example.myapplication.voice.buildPlan
import com.example.myapplication.voice.parseCommand
import com.example.myapplication.voice.runAddTask
import com.example.myapplication.voice.runComplete
import com.example.myapplication.voice.runReschedule
import com.example.myapplication.voice.runWorkout
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.isoDow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.GregorianCalendar

/** Round microphone button for Today and Tasks. */
@Composable
fun MicFab(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = AppTheme.colors
    FloatingActionButton(onClick = onClick, modifier = modifier, containerColor = c.ink, contentColor = c.onInk, shape = androidx.compose.foundation.shape.CircleShape) { Icon(AppIcons.Mic, "Talk to the assistant") }
}

private fun dueText(d: Due, now: Long) = dueLabel(TodoEntity("", "", null, d.at, d.hasTime, 0, null, false, 0, 0), now) ?: ""
private fun priorityText(p: Int) = when (p) { PRIORITY_HIGH -> "High"; PRIORITY_MEDIUM -> "Medium"; PRIORITY_LOW -> "Low"; else -> "None" }

/**
 * Speak or type, review, confirm. Speech only turns sound into editable text; a rule-based parser reads it; nothing changes until Confirm.
 * Everything runs on the phone: the recognizer is Android's on-device one, and there is no online or model fallback.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VoiceSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var hearing by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<SpeechFailure?>(null) }
    var plan by remember { mutableStateOf<Plan?>(null) }
    var picked by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<Outcome?>(null) }
    var undone by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var editDraft by remember { mutableStateOf<TodoEntity?>(null) }
    var draftRemind by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }

    val session = remember {
        SpeechSession(ctx,
            onListening = { hearing = true; failure = null },
            onPartial = { text = it },
            onFinal = { text = it; hearing = false },
            onFail = { hearing = false; failure = it })
    }
    DisposableEffect(Unit) { onDispose { session.destroy() } }

    fun listen() { text = ""; failure = null; permissionDenied = false; session.start() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) listen() else permissionDenied = true }
    fun tapMic() { if (hearing) { session.stop(); hearing = false } else if (Speech.micGranted(ctx)) listen() else permission.launch(Manifest.permission.RECORD_AUDIO) }
    LaunchedEffect(Unit) { if (Speech.micGranted(ctx)) listen() else permission.launch(Manifest.permission.RECORD_AUDIO) }

    fun understand(raw: String) {
        busy = true
        scope.launch {
            val now = System.currentTimeMillis()
            plan = withContext(Dispatchers.IO) {
                val db = AppDatabase.get(ctx)
                val todos = db.todos().observeAll().first(); val sessions = db.workouts().observeSessions().first(); val slots = db.workouts().observeSlots().first()
                val slot = slots.firstOrNull { it.dayOfWeek == isoDow(GregorianCalendar()) }
                val line = slot?.takeIf { sessions.none { it.date == isoDay(now) } }?.let { "Workout scheduled for ${timeLabel(it.minutes)}" }
                val cmd = parseCommand(raw, now)
                buildPlan(cmd, todos, sessions, now, line, if (cmd == com.example.myapplication.voice.Command.Upcoming) com.example.myapplication.voice.upcomingSummary(ctx, now) else null)
            }
            picked = null; busy = false
        }
    }
    fun run(block: suspend () -> Outcome) { busy = true; scope.launch { outcome = withContext(Dispatchers.IO) { block() }; busy = false } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.lg).padding(bottom = Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text("Talk to your assistant", style = MaterialTheme.typography.titleLarge)
            val o = outcome; val p = plan
            when {
                o != null -> {
                    Text(if (undone) "Undone." else o.message, style = MaterialTheme.typography.bodyLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        if (o.undo != null && !undone) OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { o.undo.invoke(); undone = true } }) { Text("Undo") }
                        Button(onClick = onDismiss) { Text("Close") }
                    }
                }
                p != null -> Review(p, picked, { picked = it }, onBack = { plan = null }, onClose = onDismiss, busy = busy,
                    onAddAsTask = { title -> plan = buildPlan(Command.AddTask(title, null, 0, false), emptyList(), emptyList(), System.currentTimeMillis()) },
                    onEditDraft = { draft, remind -> editDraft = draft; draftRemind = remind },
                    onConfirm = { chosen ->
                        when (p) {
                            is Plan.AddTask -> run { runAddTask(ctx, p) }
                            is Plan.Complete -> run { runComplete(ctx, chosen!!) }
                            is Plan.Reschedule -> run { runReschedule(ctx, chosen!!, p.due) }
                            is Plan.Workout -> run { runWorkout(ctx, p) }
                            is Plan.Setting -> run { com.example.myapplication.voice.runSetting(ctx, p.cmd) }
                            else -> onDismiss()
                        }
                    })
                else -> {
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("What you said (edit if it's wrong)") }, minLines = 2, maxLines = 5)
                    if (hearing) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text("Listening…", style = MaterialTheme.typography.bodyMedium)
                    }
                    failure?.let { f -> Text(f.message, style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.error)
                        if (f.packMissing) OutlinedButton(onClick = { session.downloadPack(); failure = SpeechFailure("Downloading… the phone shows its own progress. Tap the mic again when it's done.") }) { Text("Download offline speech") } }
                    if (permissionDenied) {
                        Text("Microphone permission is off, so you can type instead, or allow it in settings.", style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.error)
                        TextButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }) { Text("Open app settings") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        OutlinedButton(onClick = ::tapMic) { Icon(if (hearing) AppIcons.Stop else AppIcons.Mic, null, Modifier.size(18.dp)); Text(if (hearing) " Stop" else " Speak") }
                        Button(enabled = text.isNotBlank() && !busy, onClick = { session.stop(); hearing = false; understand(text) }) { Text("Continue") }
                    }
                    Text("Try: “Add a task to finish my design review by Friday”, “Remind me to work out tomorrow morning”, “I completed my workout today”, “Move the pending task to tomorrow”, “Turn off learning reminders”, “Quiet hours 10pm to 7am”, “What reminders do I have?”, “What should I focus on today?”",
                        style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
                    Text("Speech is recognised on this phone only. Nothing is saved or changed until you confirm.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
                }
            }
        }
    }
    editDraft?.let { d -> TaskEditorSheet(d, draftRemind, onDismiss = { editDraft = null; onDismiss() }) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Review(
    p: Plan, picked: String?, onPick: (String) -> Unit, onBack: () -> Unit, onClose: () -> Unit, busy: Boolean,
    onAddAsTask: (String) -> Unit, onEditDraft: (TodoEntity, Boolean) -> Unit, onConfirm: (TodoEntity?) -> Unit,
) {
    val now = System.currentTimeMillis()
    val c = AppTheme.colors
    @Composable fun Line(label: String, value: String) = Text("$label: $value", style = MaterialTheme.typography.bodyLarge, color = c.textPrimary)
    @Composable fun Actions(confirmLabel: String, enabled: Boolean = true, onConfirm: () -> Unit) = Column {
        Row(Modifier.fillMaxWidth().padding(top = Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Button(enabled = enabled && !busy, onClick = onConfirm, modifier = Modifier.weight(1f)) { Text(confirmLabel) }
            OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text("Cancel") }
        }
        TextButton(onClick = onBack) { Text("Edit what I said") }
    }
    @Composable fun Choice(list: List<TodoEntity>) = Column {
        list.forEach { t ->
            Row(Modifier.fillMaxWidth().selectable(picked == t.id, role = Role.RadioButton, onClick = { onPick(t.id) }).padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(picked == t.id, null); Text(t.title + (dueLabel(t, now)?.let { "  ·  $it" } ?: ""), Modifier.padding(start = Spacing.sm), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    when (p) {
        is Plan.AddTask -> {
            Text("Add this task?", style = MaterialTheme.typography.titleMedium)
            Line("Task", p.title); Line("Due", p.due?.let { dueText(it, now) } ?: "No date"); Line("Priority", priorityText(p.priority)); Line("Reminder", if (p.remind) "Yes" else "No")
            p.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
            Row(Modifier.fillMaxWidth().padding(top = Spacing.sm), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Button(enabled = !busy, onClick = { onConfirm(null) }, modifier = Modifier.weight(1f)) { Text("Add task") }
                OutlinedButton(onClick = onClose, modifier = Modifier.weight(1f)) { Text("Cancel") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextButton(onClick = { onEditDraft(newTodo(p.title, now).copy(dueAt = p.due?.at, dueHasTime = p.due?.hasTime ?: false, priority = p.priority), p.remind) }) { Text("Edit details…") }
                TextButton(onClick = onBack) { Text("Edit what I said") }
            }
        }
        is Plan.Complete -> {
            Text(if (p.candidates.size == 1) "Mark this task as done?" else "Which task did you finish?", style = MaterialTheme.typography.titleMedium)
            if (p.candidates.size == 1) Text(p.candidates[0].title, style = MaterialTheme.typography.bodyLarge) else Choice(p.candidates)
            Actions("Mark done", enabled = p.candidates.size == 1 || picked != null) { onConfirm(p.candidates.firstOrNull { it.id == picked } ?: p.candidates.singleOrNull()) }
        }
        is Plan.Reschedule -> {
            Text(if (p.candidates.size == 1) "Move this task?" else "Which task should I move?", style = MaterialTheme.typography.titleMedium)
            if (p.candidates.size == 1) Text(p.candidates[0].title, style = MaterialTheme.typography.bodyLarge) else Choice(p.candidates)
            Line("New date", dueText(p.due, now))
            Actions("Move it", enabled = p.candidates.size == 1 || picked != null) { onConfirm(p.candidates.firstOrNull { it.id == picked } ?: p.candidates.singleOrNull()) }
        }
        is Plan.Workout -> {
            Text("Log this workout?", style = MaterialTheme.typography.titleMedium)
            Line("Status", if (p.status == STATUS_DONE) "Done" else "Skipped"); Line("Date", p.date)
            if (p.existing.isNotEmpty()) Text("You already logged ${p.existing.size} for that day. This adds another.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Actions("Log it") { onConfirm(null) }
        }
        is Plan.Setting -> {
            Text(p.question, style = MaterialTheme.typography.titleMedium)
            Text(p.detail, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
            Actions("Change it") { onConfirm(null) }
        }
        is Plan.Info -> { Text(p.title, style = MaterialTheme.typography.titleMedium); Text(p.text, style = MaterialTheme.typography.bodyLarge); Button(onClick = onClose) { Text("Close") } }
        is Plan.Focus -> { Text("Today", style = MaterialTheme.typography.titleMedium); Text(p.summary, style = MaterialTheme.typography.bodyLarge); Button(onClick = onClose) { Text("Close") } }
        is Plan.Message -> {
            Text(p.text, style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                p.addAsTask?.let { Button(onClick = { onAddAsTask(it) }) { Text("Add as a task") } }
                OutlinedButton(onClick = onBack) { Text("Edit what I said") }
                TextButton(onClick = onClose) { Text("Cancel") }
            }
        }
    }
}
