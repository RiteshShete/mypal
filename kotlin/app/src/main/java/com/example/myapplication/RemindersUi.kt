package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.example.myapplication.ui.theme.AppIcons
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.example.myapplication.ui.components.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.reminders.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------- permission

class NotifGate(val allowed: Boolean, val request: () -> Unit)

/** Android 13+ needs a runtime grant. Denial is never an error: reminders are still saved and the notice explains how to enable them. */
@Composable
fun rememberNotifGate(): NotifGate {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(notificationsAllowed(ctx)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = notificationsAllowed(ctx) }
    val owner = ctx as? LifecycleOwner
    DisposableEffect(owner) { // coming back from system settings re-checks
        val o = LifecycleEventObserver { _, ev -> if (ev == Lifecycle.Event.ON_RESUME) allowed = notificationsAllowed(ctx) }
        owner?.lifecycle?.addObserver(o); onDispose { owner?.lifecycle?.removeObserver(o) }
    }
    return NotifGate(allowed) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
fun NotifNotice(gate: NotifGate) {
    if (gate.allowed) return
    val ctx = LocalContext.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Notifications are off, so reminders will be saved but nothing will show.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Build.VERSION.SDK_INT >= 33) ActionButton("Allow", onClick = gate.request)
                TextButton(onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) } }) { Text("Open settings") }
            }
        }
    }
}

/** Shown where an exact time matters. Saying no is fine: reminders then come around the time instead. */
@Composable
fun ExactNotice() {
    val ctx = LocalContext.current
    if (Build.VERSION.SDK_INT < 31 || onResumeValue { exactAlarmsAllowed(ctx) }) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("May come late while the phone lies idle. Allow alarms to get it on the minute.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        ActionButton("Allow") { openExactSettings(ctx) }
    }
}

internal fun openExactSettings(ctx: android.content.Context) {
    if (Build.VERSION.SDK_INT >= 31) runCatching { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) }
}

/** [read] again each time the user comes back, for example from system settings. */
@Composable
internal fun <T> onResumeValue(read: () -> T): T {
    var value by remember { mutableStateOf(read()) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, ev -> if (ev == Lifecycle.Event.ON_RESUME) value = read() }
        owner.lifecycle.addObserver(o); onDispose { owner.lifecycle.removeObserver(o) }
    }
    return value
}

// ---------------------------------------------------------------- pickers

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateTimePicker(onPicked: (Long) -> Unit, onDismiss: () -> Unit) {
    var dayMs by remember { mutableStateOf<Long?>(null) }
    val day = dayMs
    if (day == null) {
        val st = rememberDatePickerState()
        DatePickerDialog(onDismissRequest = onDismiss, confirmButton = { Button(onClick = { st.selectedDateMillis?.let { dayMs = it } }) { Text("Next") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }) { DatePicker(st) }
    } else {
        val ts = rememberTimePickerState(9, 0, false)
        AlertDialog(onDismissRequest = onDismiss, text = { TimePicker(ts) },
            confirmButton = { Button(onClick = { onPicked(combineLocal(day, ts.hour, ts.minute)) }) { Text("Set") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
    }
}

/** Shortcuts for learning reminders; delivery is "around" the chosen time, not exact. */
@Composable
fun ReminderQuickDialog(onPick: (Long) -> Unit, onDismiss: () -> Unit) {
    var custom by remember { mutableStateOf(false) }
    if (custom) { DateTimePicker(onPick, onDismiss); return }
    val now = System.currentTimeMillis()
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Remind me") }, confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = {
            Column {
                TextButton(onClick = { onPick(nineAmIn(1, now)) }) { Text("Tomorrow, around 9 AM") }
                TextButton(onClick = { onPick(nineAmIn(3, now)) }) { Text("In 3 days, around 9 AM") }
                TextButton(onClick = { custom = true }) { Text("Pick date and time…") }
            }
        })
}

internal fun whenText(ms: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(ms))
private fun kindLabel(k: String) = when (k) { KIND_EVENT_START -> "Event"; KIND_EVENT_REG -> "Registration deadline"; KIND_FOLLOW_UP -> "Follow-up"; KIND_TODO -> "To-do"; KIND_WORKOUT -> "Workout"; KIND_CHECKIN -> "Check-in"; com.example.myapplication.reminders.KIND_EMAIL -> "Email"; else -> "Learning" }

private fun stateText(rem: ReminderEntity, e: EventEntity?, now: Long, quiet: Quiet?): String = when {
    rem.firedAt != null -> if (rem.enabled) "Delivered " + whenText(rem.firedAt) else "Not shown: missed, blocked or no longer needed"
    !rem.enabled -> "Off"
    verdict(rem, e, true, now) == Verdict.PAUSED -> "Paused: event cancelled, attended, undated or no longer an event"
    else -> "Around " + whenText(deliverAt(rem.kind, rem.fireAt, now, quiet)) + if (deliverAt(rem.kind, rem.fireAt, now, quiet) != rem.fireAt) ", when quiet hours end" else ""
}

@Composable
private fun toastOnFail(): (String) -> Unit { val ctx = LocalContext.current; return { m -> Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show() } }

/** Compact list of one item's reminders with delete. */
@Composable
private fun ReminderLines(rows: List<ReminderEntity>, e: EventEntity?, now: Long) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    rows.filter { it.firedAt == null }.forEach { rem ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(kindLabel(rem.kind), style = MaterialTheme.typography.labelLarge)
                Text(stateText(rem, e, now, com.example.myapplication.profile.Prefs.quiet(ctx)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { scope.launch(Dispatchers.IO) { deleteReminder(ctx, rem.id) } }) { Icon(AppIcons.Delete, "Delete reminder") }
        }
    }
}

// ---------------------------------------------------------------- per-item blocks

/** Reminders for a saved item that is not an event: saved for later, a task to do, anything worth coming back to. */
@Composable
fun LearningReminderBlock(r: ResourceEntity) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val gate = rememberNotifGate(); val say = toastOnFail()
    val all by AppDatabase.get(ctx).reminders().observeAll().collectAsState(initial = emptyList())
    var picking by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        NotifNotice(gate)
        ReminderLines(all.filter { it.resourceId == r.id }, null, System.currentTimeMillis())
        OutlinedButton(onClick = { picking = true }) { Text("Remind me") }
    }
    if (picking) ReminderQuickDialog({ ms ->
        picking = false; gate.request()
        scope.launch(Dispatchers.IO) { if (!addFixedReminder(ctx, KIND_LEARNING, r.title ?: r.canonicalUrl ?: r.originalShareText.take(60), r.id, null, ms)) withContext(Dispatchers.Main) { say("That time has already passed") } }
    }, { picking = false })
}

/** Reminder, attendance and date controls for an event. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventReminders(r: ResourceEntity, e: EventEntity, now: Long) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val gate = rememberNotifGate(); val say = toastOnFail()
    val all by AppDatabase.get(ctx).reminders().observeAll().collectAsState(initial = emptyList())
    val mine = all.filter { it.resourceId == r.id }
    var picker by remember { mutableStateOf<String?>(null) }
    val title = e.name ?: r.title ?: r.originalShareText.take(60)
    fun io(b: suspend () -> Unit) = scope.launch(Dispatchers.IO) { b() }
    fun tooLate() = scope.launch(Dispatchers.Main) { say("That time has already passed") }

    @Composable fun offsetChip(label: String, kind: String, offset: Int) {
        val id = "${r.id}:$kind:$offset"; val on = mine.any { it.id == id && it.firedAt == null }
        FilterChip(on, { if (on) io { deleteReminder(ctx, id) } else { gate.request(); io { if (!addEventReminder(ctx, r, e, kind, offset)) tooLate() } } }, { Text(label) })
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NotifNotice(gate)
            Text("Where you are with this event (only you can set this)", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("saved" to "Saved", "interested" to "Interested", "registered" to "Registered", "attended" to "Attended", "not_attending" to "Not attending").forEach { (k, label) ->
                    FilterChip(e.attendance == k, { io { com.example.myapplication.events.setIntent(ctx, e, if (e.attendance == k) null else k) } }, { Text(label) })
                }
            }
            if (e.startDate == null) Text("Add a date to set reminders.", style = MaterialTheme.typography.bodySmall)
            else {
                Text("Remind me before the event", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    offsetChip("1 day before", KIND_EVENT_START, DAY_MIN)
                    if (e.startTime != null) { offsetChip("3 hours before", KIND_EVENT_START, THREE_HOURS_MIN); offsetChip("30 min before", KIND_EVENT_START, THIRTY_MIN) }
                    FilterChip(false, { picker = "custom" }, { Text("Custom…") })
                }
                if (e.startTime == null) Text("No start time is known, so only day-based reminders (at about 9 AM) are offered.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (e.registrationDeadline != null) {
                Text("Registration deadline: ${e.registrationDeadline}", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    offsetChip("1 day before", KIND_EVENT_REG, DAY_MIN); offsetChip("On the day", KIND_EVENT_REG, 0)
                }
            }
            if (e.attendance == "attended") {
                Text("Follow up on what you learned", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(false, { gate.request(); io { addFixedReminder(ctx, KIND_FOLLOW_UP, "Follow up: $title", r.id, null, nineAmIn(1, now)) } }, { Text("Tomorrow") })
                    FilterChip(false, { gate.request(); io { addFixedReminder(ctx, KIND_FOLLOW_UP, "Follow up: $title", r.id, null, nineAmIn(3, now)) } }, { Text("In 3 days") })
                    FilterChip(false, { picker = "followup" }, { Text("Custom…") })
                }
            }
            ReminderLines(mine, e, now)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "schedule" }) { Text("Edit date & time") }
                OutlinedButton(onClick = { io { setCancelled(ctx, e, e.statusFlag != "cancelled") } }) { Text(if (e.statusFlag == "cancelled") "Undo cancelled" else "Mark cancelled") }
            }
        }
    }
    picker?.let { which ->
        DateTimePicker({ ms ->
            picker = null; gate.request()
            io {
                when (which) {
                    "schedule" -> updateEventSchedule(ctx, e, ms)
                    "followup" -> if (!addFixedReminder(ctx, KIND_FOLLOW_UP, "Follow up: $title", r.id, null, ms)) tooLate()
                    else -> if (!addFixedReminder(ctx, KIND_EVENT_START, title, r.id, null, ms)) tooLate()
                }
            }
        }, { picker = null })
    }
}

// ---------------------------------------------------------------- all reminders

/** Every reminder in one place: toggle, retime, delete. */
@Composable
fun RemindersSheet() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val gate = rememberNotifGate(); val say = toastOnFail()
    val db = AppDatabase.get(ctx)
    val rows by db.reminders().observeAll().collectAsState(initial = emptyList())
    val all = rows.filter { it.kind != KIND_CHECKIN && it.kind != KIND_TEST } // planned by the app; their settings are in Notifications
    val events by db.events().observeAll().collectAsState(initial = emptyList())
    val byId = remember(events) { events.associateBy { it.resourceId } }
    var editing by remember { mutableStateOf<ReminderEntity?>(null) }
    val now = System.currentTimeMillis()
    LazyColumn(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Reminders", style = MaterialTheme.typography.titleLarge); Text("Timed tasks and events come at their time if alarms are allowed; everything else comes around it.", style = MaterialTheme.typography.bodySmall); ExactNotice() }
        item { NotifNotice(gate) }
        if (all.isEmpty()) item { Text("No reminders yet. Open an event or a saved item to add one.", style = MaterialTheme.typography.bodyMedium) }
        items(all, key = { it.id }) { rem ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(rem.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                        Text(kindLabel(rem.kind) + " · " + stateText(rem, rem.resourceId?.let { byId[it] }, now, com.example.myapplication.profile.Prefs.quiet(ctx)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (rem.firedAt == null) Switch(rem.enabled, { on -> scope.launch(Dispatchers.IO) { setReminderEnabled(ctx, rem, on) } })
                    IconButton(onClick = { editing = rem }) { Icon(AppIcons.Edit, "Change time") }
                    IconButton(onClick = { scope.launch(Dispatchers.IO) { deleteReminder(ctx, rem.id) } }) { Icon(AppIcons.Delete, "Delete reminder") }
                }
            }
        }
    }
    editing?.let { rem -> DateTimePicker({ ms -> editing = null; gate.request(); scope.launch(Dispatchers.IO) { if (!retimeReminder(ctx, rem, ms)) withContext(Dispatchers.Main) { say("That time has already passed") } } }, { editing = null }) }
}
