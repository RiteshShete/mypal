package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import com.example.myapplication.ui.components.AltButton
import com.example.myapplication.ui.components.MoreButton
import com.example.myapplication.ui.components.tapRow
import com.example.myapplication.ui.components.Chevron
import com.example.myapplication.ui.components.OutlinedButton
import androidx.compose.material3.Icon
import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.size
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import com.example.myapplication.ai.suggestQuestions
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.InterviewNoteEntity
import com.example.myapplication.email.*
import com.example.myapplication.insights.dayName
import com.example.myapplication.profile.Prefs
import com.example.myapplication.todo.reminderAt
import com.example.myapplication.ui.components.SettingsDivider
import com.example.myapplication.ui.components.SettingsGroup
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Spacing
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SHOWN = 5
private val SECTIONS = listOf(MAIL_MEETING to "Meetings and appointments", MAIL_EVENT to "Events", MAIL_FOLLOW_UP to "Waiting for you", MAIL_BILL to "Bills",
    MAIL_SUBSCRIPTION to "Subscriptions", MAIL_TRAVEL to "Travel", MAIL_LEARNING to "Learning", MAIL_OTHER to "Other dates")

private fun mailDate(ms: Long) = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

private fun openLink(ctx: Context, url: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }

/** Opens the route in Maps, which shows how long it takes. The place leaves the app only on this tap. */
private fun openRoute(ctx: Context, place: String) = openLink(ctx, "https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(place))

/** Gmail has no dependable link to one message, so its subject goes on the clipboard, ready for Gmail's search. */
private fun findOriginal(ctx: Context, m: MailItem) {
    ctx.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("Email subject", m.subject))
    Toast.makeText(ctx, "Subject copied. Paste it into your mail app's search.", Toast.LENGTH_LONG).show()
    runCatching { ctx.startActivity(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_EMAIL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** Today's most pressing email. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MailCard(m: MailItem, count: Int, now: Long, onPlan: () -> Unit, onHandled: () -> Unit, onAll: () -> Unit) =
    TodayCard(mailAlertTitle(m), listOfNotNull(cleanSubject(m.subject).takeIf { m.kind == MAIL_JOB }, whenLine(m, now), "From your email: ${senderName(m.sender)}").joinToString("\n")) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Button(onClick = onPlan) { Text("Plan it") }
            OutlinedButton(onClick = onHandled) { Text("Mark handled") }
            MoreButton(if (count > 1) "All ($count)" else "All email", onClick = onAll)
        }
    }

private fun whenLine(m: MailItem, now: Long) = m.due?.let { dueLabel(m.draft(), now) + if (it.sure) "" else " (check this date)" }

/** What sync found, sorted. Jobs keep their whole history; the rest shows what is still open. Nothing is added elsewhere without a tap. */
@Composable
internal fun EmailInsights() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val dao = remember { AppDatabase.get(ctx).emails() }
    val items by remember { observeMail(ctx) }.collectAsState(emptyList())
    val now by rememberMinute()
    var editing by remember { mutableStateOf<OpenMail?>(null) }
    var planning by remember { mutableStateOf<OpenMail?>(null) }
    var moving by remember { mutableStateOf<OpenMail?>(null) }
    var preparing by remember { mutableStateOf<JobApplication?>(null) }
    val jobs = remember(items) { jobApplications(items) }
    val open = remember(items, now) { openMail(items, now) }
    if (jobs.isNotEmpty()) MailSection("Job applications", jobs) { j -> JobRow(j, now, open.firstOrNull { o -> j.steps.any { it.mail.id in o.ids } }, { planning = it }, { moving = it }, { preparing = j }) }
    val subs = remember(items) { subscriptions(items) }
    if (subs.isNotEmpty()) MailSection(monthlyTotal(subs)?.let { "Paying about $it a month" } ?: "What you pay for", subs) { s ->
        Text(s.name, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
        Text("${amountText(s.amount)} · last email ${mailDate(s.lastMail)}", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
    }
    SECTIONS.forEach { (kind, title) ->
        val rows = open.filter { it.item.kind == kind }
        if (rows.isNotEmpty()) MailSection(title, rows) { m ->
            MailText(m.item, now)
            MailActions(m, onPlan = { planning = m }, onMove = { moving = m }) {
                if (kind == MAIL_EVENT || kind == MAIL_LEARNING) AltButton(if (kind == MAIL_EVENT) "Add to Events" else "Save to Inbox", AppIcons.Add) {
                    scope.launch { Toast.makeText(ctx, if (!addMailToInbox(ctx, m.item)) "Could not add it" else if (kind == MAIL_EVENT) "Added to Events" else "Saved to your learning inbox", Toast.LENGTH_SHORT).show() }
                }
                else AltButton(if (m.item.due != null) "Set reminder" else "Add task", if (m.item.due != null) AppIcons.Notifications else AppIcons.AddTask) { editing = m }
            }
        }
    }
    if (jobs.isEmpty() && open.isEmpty()) Text("Nothing found yet. Tap Sync now to look for job updates, meetings, events, bills, subscriptions and travel.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
    editing?.let { m -> val d = remember(m) { m.item.draft() }; TaskEditorSheet(d, (reminderAt(d) ?: 0) > now, onSave = { scope.launch { dao.setHandled(m.ids) } }) { editing = null } }
    planning?.let { m -> PlanDialog(m, now) { planning = null } }
    preparing?.let { j -> PrepSheet(j, now) { preparing = null } }
    moving?.let { m ->
        AlertDialog(onDismissRequest = { moving = null }, title = { Text("Where does it belong?") }, confirmButton = {}, dismissButton = { TextButton(onClick = { moving = null }) { Text("Cancel") } },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("New mail like this from the same sender will follow.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
                    (listOf(MAIL_JOB to "Job applications") + SECTIONS).filter { it.first != m.item.kind }.forEach { (k, t) -> MoveRow(t) { moving = null; scope.launch { dao.setKind(m.ids, k) } } }
                    MoveRow("Nowhere: not useful") { moving = null; scope.launch { dao.setHandled(m.ids); dao.setKind(m.ids, MAIL_NONE) } }
                }
            })
    }
}

@Composable
private fun MoveRow(label: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tapRow("Move here", onClick), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary); Chevron() }

@Composable
private fun <T> MailSection(title: String, rows: List<T>, row: @Composable (T) -> Unit) {
    var all by rememberSaveable(title) { mutableStateOf(false) }
    Text("$title (${rows.size})", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
    SettingsGroup {
        (if (all) rows else rows.take(SHOWN)).forEachIndexed { i, r ->
            if (i > 0) SettingsDivider()
            Column(Modifier.fillMaxWidth().padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) { row(r) }
        }
        if (rows.size > SHOWN) TextButton(onClick = { all = !all }, Modifier.padding(horizontal = Spacing.sm)) { Text(if (all) "Show fewer" else "Show all ${rows.size}"); Icon(if (all) AppIcons.ExpandLess else AppIcons.ExpandMore, null) }
    }
}

@Composable
private fun MailText(m: MailItem, now: Long) {
    val small = MaterialTheme.typography.bodySmall; val grey = AppTheme.colors.textSecondary; val p = priorityOf(m, now)
    Text(m.subject, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
    Text(listOfNotNull(p.label, whenLine(m, now)).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = if (p == MailPriority.Urgent) AppTheme.colors.error else AppTheme.colors.textPrimary, fontWeight = FontWeight.Medium)
    m.due?.evidence?.let { Text("“$it”", style = small, color = grey) }
    listOfNotNull(m.amount?.toString(), m.place?.takeIf { it !in m.due?.evidence.orEmpty() }).forEach { Text(it, style = small, color = grey) }
    Text("From ${senderName(m.sender)}, ${mailDate(m.receivedAt)}", style = small, color = grey)
}

/** The likeliest action is tinted, its alternatives are outlined, and what is rarely needed is in the menu. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MailActions(m: OpenMail, onPlan: () -> Unit, onMove: () -> Unit, menu: MenuScope.() -> Unit = {}, extra: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val link = m.item.link
    Row(verticalAlignment = Alignment.Top) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            if (link != null) { ActionButton("Join call", AppIcons.Videocam) { openLink(ctx, link) }; AltButton("Plan it", AppIcons.CalendarMonth, onPlan) }
            else ActionButton("Plan it", AppIcons.CalendarMonth, onClick = onPlan)
            extra()
            m.item.place?.let { p -> AltButton("Directions", AppIcons.OpenInNew) { openRoute(ctx, p) } }
            AltButton("Mark handled", AppIcons.Check) { scope.launch { AppDatabase.get(ctx).emails().setHandled(m.ids) } }
        }
        RowMenu("More actions for ${cleanSubject(m.item.subject)}") {
            menu()
            item("Find in your mail app") { findOriginal(ctx, m.item) }
            item("Move to another section") { onMove() }
        }
    }
}

@Composable
private fun JobRow(j: JobApplication, now: Long, open: OpenMail?, onPlan: (OpenMail) -> Unit, onMove: (OpenMail) -> Unit, onPrepare: () -> Unit) {
    var all by rememberSaveable(j.company) { mutableStateOf(false) }
    val small = MaterialTheme.typography.bodySmall; val grey = AppTheme.colors.textSecondary
    Text(j.company, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
    Text(listOfNotNull(j.status.label, open?.item?.let { whenLine(it, now) }, j.silentDays(now)?.let { "no news for $it days" }).joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = AppTheme.colors.textPrimary, fontWeight = FontWeight.Medium)
    (if (all) j.steps else j.steps.take(1)).forEach { s -> Text("${mailDate(s.mail.receivedAt)} · ${s.status.label}: “${s.mail.subject}” from ${senderName(s.mail.sender)}", style = small, color = grey) }
    open?.item?.due?.evidence?.let { Text("“$it”", style = small, color = grey) }
    // an answered or old application can still get a follow-up
    val m = open ?: j.steps.first().mail.let { OpenMail(it, listOf(it.id)) }
    MailActions(m, onPlan = { onPlan(m) }, onMove = { onMove(m) }, menu = { if (j.steps.size > 1) item(if (all) "Hide history" else "Show history (${j.steps.size})") { all = !all } }) {
        if (j.status in PREPARE) AltButton("Prep notes", AppIcons.EditNote, onPrepare)
    }
}

private val PREPARE = setOf(JobStatus.Interview, JobStatus.Assessment, JobStatus.Shortlisted)

/** Everything the emails say about one interview, questions to practise, and the user's own notes, saved as they type. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PrepSheet(j: JobApplication, now: Long, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val dao = remember { AppDatabase.get(ctx).emails() }
    val key = j.company.lowercase(); val role = j.role
    var notes by rememberSaveable(key) { mutableStateOf<String?>(null) }
    var saved by remember(key) { mutableStateOf<String?>(null) }
    var thinking by remember { mutableStateOf(false) }
    LaunchedEffect(key) { val s = dao.note(key).orEmpty(); saved = s; if (notes == null) notes = s }
    suspend fun save() { val n = notes ?: return; if (saved != null && n != saved) { dao.saveNote(InterviewNoteEntity(key, n, System.currentTimeMillis())); saved = n } }
    LaunchedEffect(notes, saved == null) { delay(400); save() }
    fun close() { scope.launch { save(); onDismiss() } }
    val small = MaterialTheme.typography.bodySmall; val grey = AppTheme.colors.textSecondary; val body = MaterialTheme.typography.bodyMedium; val ink = AppTheme.colors.textPrimary
    // the interview itself: the next dated email, else the newest one that says where or how
    val meet = j.steps.map { it.mail }.let { l -> l.filter { (it.due?.at ?: 0) > now }.minByOrNull { it.due!!.at } ?: l.firstOrNull { it.link != null || it.place != null } }
    ModalBottomSheet(onDismissRequest = ::close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("Interview prep: ${j.company}", style = MaterialTheme.typography.titleLarge, color = ink)
            Text("Role: ${role ?: "not stated in the subjects"}", style = body, color = ink)
            Text("When: ${meet?.let { whenLine(it, now) } ?: "no date found yet"}", style = body, color = ink)
            meet?.place?.let { Text("Where: $it", style = body, color = ink) }
            if (meet?.link != null || meet?.place != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                meet.link?.let { url -> ActionButton("Join call", AppIcons.Videocam) { openLink(ctx, url) } }
                meet.place?.let { p -> AltButton("Directions", AppIcons.OpenInNew) { openRoute(ctx, p) } }
            }
            Text("Your emails with them", style = MaterialTheme.typography.titleMedium, color = ink)
            j.steps.forEach { s -> Text("${mailDate(s.mail.receivedAt)} · ${s.status.label}: “${s.mail.subject}”", style = small, color = grey) }
            Text("Questions to practise", style = MaterialTheme.typography.titleMedium, color = ink)
            prepQuestions(j.company, role).forEach { Text("• $it", style = body, color = ink) }
            if (role != null && SpikeModel.isReady(ctx)) ActionButton(if (thinking) "Thinking on your phone…" else "Add ideas for this role to my notes", AppIcons.AutoAwesome, enabled = !thinking && notes != null) {
                thinking = true
                scope.launch {
                    val more = withContext(Dispatchers.IO) { suggestQuestions(ctx, role) }; thinking = false
                    if (more == null) Toast.makeText(ctx, "Could not suggest any. Try again in a moment.", Toast.LENGTH_SHORT).show()
                    else notes = listOf(notes.orEmpty(), "Practice ideas from the AI model:\n$more").filter { it.isNotBlank() }.joinToString("\n\n")
                }
            }
            OutlinedTextField(notes.orEmpty(), { notes = it }, Modifier.fillMaxWidth(), enabled = notes != null, minLines = 5, label = { Text("My notes") },
                placeholder = { Text("What I know about ${j.company}, stories to tell, questions to ask") })
            Button(onClick = ::close, Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
}

private val TRAVEL_MINUTES = listOf(0, 15, 30, 45, 60, 90, 120)

/** Shows what would be added around an email. Only the ticked lines are saved, and they can be undone right after. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanDialog(m: OpenMail, now: Long, onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope(); val gate = rememberNotifGate()
    var travel by remember { mutableStateOf(Prefs.travelMin(ctx)) }
    val steps by produceState<List<PlanStep>?>(null, m, travel) { value = withContext(Dispatchers.IO) { planFor(ctx, m.item, now, travel) } }
    var off by remember(m) { mutableStateOf(emptySet<Int>()) }
    var added by remember(m) { mutableStateOf<List<PlanStep>?>(null) }
    var busy by remember(m) { mutableStateOf(false) }
    val plan = steps.orEmpty(); val chosen = plan.filterIndexed { i, _ -> i !in off }
    fun run(then: () -> Unit, work: suspend () -> Unit) { busy = true; scope.launch { withContext(Dispatchers.IO) { work() }; busy = false; then() } }
    AlertDialog(onDismissRequest = { if (!busy) onDismiss() }, title = { Text(if (added != null) "Added to your plan" else "Plan around this?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (m.item.due?.sure == false) Text("The date was read from the email. Check it first: “${m.item.due.evidence ?: m.item.subject}”", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.error)
                if (added == null && m.item.needsTravel) {
                    Text("How long to get to ${m.item.place}?", style = MaterialTheme.typography.bodyMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        TRAVEL_MINUTES.forEach { t -> FilterChip(travel == t, { travel = t; Prefs.setTravelMin(ctx, t) }, { Text(if (t == 0) "None" else "$t min") }) }
                    }
                    AltButton("Check the route in Maps", AppIcons.OpenInNew) { openRoute(ctx, m.item.place!!) }
                }
                (added ?: plan).forEachIndexed { i, s ->
                    Row(if (added == null) Modifier.fillMaxWidth().toggleable(i !in off, role = Role.Checkbox) { on -> off = if (on) off - i else off + i } else Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (added == null) Checkbox(i !in off, null, Modifier.padding(Spacing.sm))
                        Column {
                            Text(s.title, style = MaterialTheme.typography.bodyLarge)
                            Text(stepText(s, now), style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
                            s.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.error) }
                        }
                    }
                }
                if (steps != null && plan.isEmpty()) Text("No free time was found for this. Set a reminder instead.")
                if (added == null && chosen.any { it.remindAt != null }) NotifNotice(gate)
            }
        },
        confirmButton = {
            if (added != null) Button(enabled = !busy, onClick = onDismiss) { Text("Done") }
            else Button(enabled = !busy && chosen.isNotEmpty(), onClick = {
                if (chosen.any { it.remindAt != null }) gate.request()
                run({ added = chosen }) { if (!applyPlan(ctx, m.ids, chosen)) withContext(Dispatchers.Main) { Toast.makeText(ctx, "Some of it could not be added", Toast.LENGTH_LONG).show() } }
            }) { Text("Add ${chosen.size}") }
        },
        dismissButton = {
            added?.let { a -> TextButton(enabled = !busy, onClick = { run(onDismiss) { undoPlan(ctx, m.ids, a) } }) { Text("Undo") } } ?: TextButton(enabled = !busy, onClick = onDismiss) { Text("Cancel") }
        })
}

private fun stepText(s: PlanStep, now: Long): String = listOfNotNull(
    s.block?.let { "${dayName(it.date)}, ${timeLabel(it.startMin)} to ${timeLabel(it.endMin % (24 * 60))} in Your day" } ?: s.todo?.let { "Task, " + dueLabel(it, now) },
    s.remindAt?.let { "reminder " + whenText(it) }).joinToString(" · ")
