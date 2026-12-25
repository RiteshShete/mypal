package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.AltButton
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.foundation.horizontalScroll
import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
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
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.events.EventEdit
import com.example.myapplication.events.EventStatus
import com.example.myapplication.events.Focus
import com.example.myapplication.events.applyEventEdit
import com.example.myapplication.events.dismissEvent
import com.example.myapplication.events.eventStage
import com.example.myapplication.events.eventStatus
import com.example.myapplication.events.focusOf
import com.example.myapplication.events.groupEvents
import com.example.myapplication.events.isActionable
import com.example.myapplication.events.isSaved
import com.example.myapplication.events.isoDay
import com.example.myapplication.events.kindLabel
import com.example.myapplication.events.saveEventEdit
import com.example.myapplication.events.setEventType
import com.example.myapplication.events.setIntent
import com.example.myapplication.events.speakersText
import com.example.myapplication.events.toggleFocus
import com.example.myapplication.ui.components.eventKindIcon
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Every event you have shared or saved, grouped as Saved, Upcoming and Past. Tapping one opens its page here; Back returns to where you came from. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventsScreen(onBack: () -> Unit, startId: String? = null) {
    val ctx = LocalContext.current
    val db = AppDatabase.get(ctx)
    val items by db.resources().observeInbox().collectAsState(initial = emptyList())
    val events by db.events().observeAll().collectAsState(initial = emptyList())
    var openId by rememberSaveable { mutableStateOf(startId) }
    val now = System.currentTimeMillis()
    val rows = remember(items, events) { val by = events.associateBy { it.resourceId }; items.mapNotNull { r -> by[r.id]?.let { r to it } } }
    val groups = remember(rows, now / 60_000) { groupEvents(rows, now) }
    val open = rows.firstOrNull { it.first.id == openId }
    // an event opened straight from Today goes back to Today, not to this list
    fun closePage() { if (startId != null) onBack() else openId = null }
    BackHandler { if (open != null) closePage() else onBack() }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            title = { Text(if (open != null) "Event" else "Events") },
            navigationIcon = { IconButton(onClick = { if (open != null) closePage() else onBack() }) { Icon(AppIcons.ArrowBack, "Back") } })
    }) { pad ->
        if (open != null) EventPage(open.first, open.second, now, Modifier.padding(pad), onClosed = { closePage() })
        else LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = Spacing.lg, top = Spacing.sm, end = Spacing.lg, bottom = Spacing.xxl),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            if (rows.isEmpty()) item { Text("No events yet. Share an event announcement from WhatsApp, LinkedIn or a browser and it will show up here.", color = AppTheme.colors.textSecondary) }
            fun section(title: String, list: List<Pair<ResourceEntity, EventEntity>>, hint: String? = null) {
                if (list.isEmpty()) return
                item { Column { Text("$title (${list.size})", style = MaterialTheme.typography.titleMedium, color = AppTheme.colors.textPrimary)
                    hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary) } } }
                items(list, key = { it.first.id }) { (r, e) -> EventCard(r, e, now, null, eventStage(e, false)) { openId = r.id } }
            }
            section("Saved", groups.saved, "Events you saved, are interested in, or registered for.")
            section("Upcoming", groups.upcoming)
            section("Past or cancelled", groups.past)
        }
    }
}

/** One event: status, Save, Today / this-week pins, details, reminders, reflection, and manual corrections. Nothing here registers you for anything. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventPage(r: ResourceEntity, e: EventEntity, now: Long, modifier: Modifier, onClosed: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    fun io(b: suspend () -> Unit) = scope.launch(Dispatchers.IO) { b() }
    val c = AppTheme.colors
    val status = eventStatus(e, now); val today = isoDay(now); val focus = focusOf(e, today)
    var editing by remember { mutableStateOf(false) }
    Column(modifier.verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            StatusChip(status)
            StateChip(kindLabel(e.kind), eventKindIcon(e.kind), c.category(com.example.myapplication.ui.theme.Category.Events).bg, c.category(com.example.myapplication.ui.theme.Category.Events).fg)
        }
        Text(eventTitle(r, e), style = MaterialTheme.typography.headlineSmall,
            color = if (status == EventStatus.Cancelled) c.textSecondary else c.textPrimary,
            textDecoration = if (status == EventStatus.Cancelled) TextDecoration.LineThrough else null)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            when (e.attendance) {
                null, "not_attending", "saved" -> (e.attendance == "saved").let { saved ->
                    FilterChip(saved, { io { setIntent(ctx, e, if (saved) null else "saved") } }, { Text(if (saved) "Saved" else "Save") }, leadingIcon = { Icon(if (saved) AppIcons.Bookmark else AppIcons.BookmarkBorder, null, Modifier.size(18.dp)) })
                }
                else -> StateChip(eventStage(e, false).label, AppIcons.HowToReg, c.successTint.bg, c.successTint.fg) // a status, not a button: interested / registered / attended are set below
            }
            if (isActionable(status)) {
                FilterChip(focus == Focus.Today, { io { toggleFocus(ctx, e, Focus.Today) } }, { Text(if (e.focusDay == today) "On Today" else "Add to Today") })
                FilterChip(e.focusWeek == com.example.myapplication.events.weekStartIso(today), { io { toggleFocus(ctx, e, Focus.Week) } },
                    { Text(if (e.focusWeek == com.example.myapplication.events.weekStartIso(today)) "On this week" else "Add to this week") })
            }
        }
        if (status == EventStatus.DeadlineApproaching && e.registrationDeadline != null) {
            val days = com.example.myapplication.events.daysBetween(today, e.registrationDeadline) ?: 0
            Text(if (days <= 0L) "Registration closes today" else "Registration closes in $days day" + (if (days == 1L) "" else "s"),
                Modifier.fillMaxWidth().clip(com.example.myapplication.ui.theme.Radius.medium).background(c.warningTint.bg).padding(horizontal = Spacing.lg, vertical = Spacing.md),
                color = c.warningTint.fg, style = MaterialTheme.typography.titleSmall)
        }
        if (!isActionable(status)) Text("This event is over, cancelled or closed for registration, so it isn't offered on Today.", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
        EventDetail(e, now, showStatus = false) { io { dismissEvent(ctx, r) }; onClosed() }
        EventReminders(r, e, now)
        EventReflectionBlock(r, e, now)
        AltButton("Edit details", AppIcons.Edit) { editing = true }
        EventTypePicker(e.kind) { k -> io { setEventType(ctx, r, k) } }
    }
    if (editing) EventEditSheet(e) { editing = false }
}

/** Fill in or correct what the announcement left out. Only what you type is stored; an empty field stays "not stated". */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EventEditSheet(e: EventEntity, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(e.name ?: "") }; var organiser by remember { mutableStateOf(e.organiser ?: "") }
    var speakers by remember { mutableStateOf(speakersText(e)) }; var venue by remember { mutableStateOf(e.venue ?: "") }
    var city by remember { mutableStateOf(e.city ?: "") }; var format by remember { mutableStateOf(e.format) }
    var url by remember { mutableStateOf(e.registrationUrl ?: "") }; var deadline by remember { mutableStateOf(e.registrationDeadline ?: "") }
    var price by remember { mutableStateOf(e.ticketPrice ?: "") }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.lg).padding(bottom = Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("Edit details", style = MaterialTheme.typography.titleLarge)
            Text("Only what you type is saved. Leave a field empty if it isn't stated; nothing is guessed. Change the date and time with “Edit date & time” in the reminders section.",
                style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
            @Composable fun field(label: String, v: String, key: String? = null, set: (String) -> Unit, lines: Int = 1) =
                OutlinedTextField(v, set, Modifier.fillMaxWidth(), label = { Text(label) }, isError = key != null && key in errors, minLines = lines, maxLines = if (lines > 1) 4 else 2,
                    supportingText = key?.let { k -> errors[k]?.let { { Text(it) } } })
            field("Event name", name, set = { name = it }); field("Organiser", organiser, set = { organiser = it })
            field("Speakers (separate with commas)", speakers, set = { speakers = it }, lines = 2)
            field("Venue", venue, set = { venue = it }); field("City", city, set = { city = it })
            Text("Format", style = MaterialTheme.typography.labelLarge)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                listOf(null to "Not stated", "online" to "Online", "offline" to "In person", "hybrid" to "Hybrid").forEach { (k, l) -> FilterChip(format == k, { format = k }, { Text(l) }) }
            }
            field("Registration link", url, "url", { url = it }); field("Registration deadline (YYYY-MM-DD)", deadline, "deadline", { deadline = it }); field("Price", price, set = { price = it })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Button(onClick = {
                    val res = applyEventEdit(e, EventEdit(name, organiser, speakers, venue, city, format, url, deadline, price))
                    errors = res.errors
                    res.event?.let { moved -> scope.launch(Dispatchers.IO) { saveEventEdit(ctx, moved) }; onDismiss() }
                }) { Text("Save") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    }
}
