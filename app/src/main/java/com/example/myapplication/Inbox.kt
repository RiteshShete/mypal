package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import com.example.myapplication.ui.theme.AppIcons
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.myapplication.trash.TRASH_DAYS
import com.example.myapplication.trash.daysLeftInTrash
import com.example.myapplication.trash.deleteForever
import com.example.myapplication.trash.moveToTrash
import com.example.myapplication.trash.purgeExpiredTrash
import com.example.myapplication.trash.restoreFromTrash
import com.example.myapplication.ui.components.ConfirmDialog
import com.example.myapplication.ui.components.ResourceCard
import com.example.myapplication.ui.components.SelectionBar
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.IconSize
import com.example.myapplication.ui.theme.Category
import kotlinx.coroutines.withContext
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.HorizontalDivider
import com.example.myapplication.ui.components.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.FilterChip
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.example.myapplication.ui.theme.Spacing
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.myapplication.ai.analyseResource
import com.example.myapplication.ai.fromJsonArray
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.events.recommendEvents
import com.example.myapplication.search.searchResources
import com.example.myapplication.ui.components.CategoryChip
import com.example.myapplication.ui.components.kind
import com.example.myapplication.ui.components.icon
import com.example.myapplication.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// Four destinations, all filled 24dp icons with labels always shown. Profile and settings open from the avatar in the top bar, not from the bar.
private enum class Tab(val label: String) { Today("Today"), Inbox("Inbox"), Tasks("Tasks"), Ask("Ask") }

private val Tab.icon: ImageVector @Composable get() = when (this) { Tab.Today -> AppIcons.Today; Tab.Inbox -> AppIcons.Inbox; Tab.Tasks -> AppIcons.TaskAlt; Tab.Ask -> AppIcons.QuestionAnswer }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(mode: ThemeMode, onMode: (ThemeMode) -> Unit, open: OpenRequest? = null) {
    val startAt = remember { open?.target }
    var tab by remember { mutableStateOf(when (startAt) { "events" -> Tab.Inbox; "learning", "tasks" -> Tab.Tasks; "ask" -> Tab.Ask; else -> Tab.Today }) }
    var taskSegment by remember { mutableStateOf(if (startAt == "learning") "learning" else "todo") }
    var remindersOpen by remember { mutableStateOf(false) }
    var rhythmOpen by rememberSaveable { mutableStateOf(false) }
    var voiceOpen by rememberSaveable { mutableStateOf(startAt == "voice") }
    var addTaskOpen by rememberSaveable { mutableStateOf(startAt == "addtask") }
    var saveLinkOpen by rememberSaveable { mutableStateOf(startAt == "savelink") }
    var eventsOpen by rememberSaveable { mutableStateOf(startAt == "event") }
    var profileOpen by rememberSaveable { mutableStateOf(startAt == "diagnostics" || startAt == "gmail") }
    var profileSection by rememberSaveable { mutableStateOf(startAt?.takeIf { it == "diagnostics" || it == "gmail" }) }
    var workoutsOpen by rememberSaveable { mutableStateOf(startAt == "workouts" || startAt == "workoutlog") }
    var workoutLogId by rememberSaveable { mutableStateOf(open?.takeIf { it.target == "workoutlog" }?.id) }
    var workoutsFromProfile by rememberSaveable { mutableStateOf(false) }
    var inboxFilter by remember { mutableStateOf(if (startAt == "events") "events" else "learning") }
    var openResource by rememberSaveable { mutableStateOf<String?>(null) } // an item opened from Today, shown in Inbox's detail view
    var openEvent by rememberSaveable { mutableStateOf(open?.takeIf { it.target == "event" }?.item) } // an event opened from Today
    var moodOpen by rememberSaveable { mutableStateOf(startAt == "mood") }
    var checkInId by rememberSaveable { mutableStateOf(open?.takeIf { it.target == "checkin" }?.id) } // reminder ids, from a notification
    var rescheduleId by rememberSaveable { mutableStateOf(open?.takeIf { it.target == "reschedule" }?.id) }
    val first = remember { open }
    LaunchedEffect(open) {
        if (open == null || open === first) return@LaunchedEffect
        profileOpen = open.target == "diagnostics" || open.target == "gmail"; profileSection = open.target.takeIf { profileOpen }; eventsOpen = open.target == "event"; openEvent = open.item.takeIf { open.target == "event" }; remindersOpen = false; rhythmOpen = false; workoutsFromProfile = false
        workoutsOpen = open.target == "workouts" || open.target == "workoutlog"; workoutLogId = open.id.takeIf { open.target == "workoutlog" }
        moodOpen = open.target == "mood"; voiceOpen = open.target == "voice"; addTaskOpen = open.target == "addtask"; saveLinkOpen = open.target == "savelink"
        checkInId = open.id.takeIf { open.target == "checkin" }; rescheduleId = open.id.takeIf { open.target == "reschedule" }
        when (open.target) {
            "events" -> { inboxFilter = "events"; tab = Tab.Inbox }
            "learning" -> { taskSegment = "learning"; tab = Tab.Tasks }
            "tasks" -> { taskSegment = "todo"; tab = Tab.Tasks }
            "ask" -> tab = Tab.Ask
            else -> tab = Tab.Today
        }
    }
    val c = AppTheme.colors
    if (eventsOpen) androidx.compose.runtime.key(openEvent) { EventsScreen(onBack = { eventsOpen = false; openEvent = null }, startId = openEvent) }
    else if (rhythmOpen) RhythmScreen { rhythmOpen = false }
    else if (moodOpen) MoodHistoryScreen { moodOpen = false } // sits over Profile when opened from there
    else if (workoutsOpen) WorkoutsScreen(openLog = workoutLogId, onBack = { workoutLogId = null; workoutsOpen = false; if (workoutsFromProfile) profileOpen = true })
    else if (profileOpen) androidx.compose.runtime.key(profileSection) { ProfileHost(mode, onMode, startAt = profileSection, onBack = { profileOpen = false; profileSection = null }, onOpenReminders = { remindersOpen = true },
        onOpenWorkouts = { profileOpen = false; workoutsFromProfile = true; workoutsOpen = true }, onOpenMood = { moodOpen = true }) }
    else Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            // Today has no bar: its greeting row carries the profile button, so the screen starts with content
            if (tab != Tab.Today) TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { Text(when (tab) { Tab.Today -> ""; else -> tab.label }) },
                actions = { ProfileButton { profileOpen = true } })
        },
        bottomBar = {
            com.example.myapplication.ui.components.FloatingNavBar(Tab.entries.map { it.label }, Tab.entries.map { it.icon }, tab.ordinal, { openResource = null; tab = Tab.entries[it] },
                action = { MicFab { voiceOpen = true } })
        },
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                Tab.Today -> TodayScreen(onOpenRhythm = { rhythmOpen = true }, onOpenProfile = { profileOpen = true }, onOpenEmail = { profileSection = "gmail"; profileOpen = true }, onViewAll = { inboxFilter = "learning"; tab = Tab.Inbox }, onViewEvents = { eventsOpen = true }, onOpenReminders = { remindersOpen = true }, onOpenTasks = { taskSegment = "todo"; tab = Tab.Tasks },
                    onOpenWorkouts = { workoutsFromProfile = false; workoutsOpen = true }, onOpenMood = { moodOpen = true },
                    onOpenResource = { openResource = it; tab = Tab.Inbox }, onOpenEvent = { openEvent = it; eventsOpen = true })
                Tab.Inbox -> InboxScreen(inboxFilter, { inboxFilter = it }, onOpenEvents = { eventsOpen = true }, openFromToday = openResource, onCloseToToday = { openResource = null; tab = Tab.Today })
                Tab.Tasks -> TasksScreen(taskSegment)
                Tab.Ask -> AskScreen()
            }
        }
    }
    checkInId?.let { com.example.myapplication.mood.parseCheckInId(it) }?.let { (slot, date) -> CheckInSheet(slot, date) { checkInId = null } }
    rescheduleId?.let { RescheduleDialog(it) { rescheduleId = null } }
    if (voiceOpen) VoiceSheet { voiceOpen = false }
    if (addTaskOpen) TaskEditorSheet(null, false) { addTaskOpen = false }
    if (saveLinkOpen) SaveLinkSheet { saveLinkOpen = false }
    if (remindersOpen) ModalBottomSheet(onDismissRequest = { remindersOpen = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) { RemindersSheet() }
}

// ---- state chips: icon + colour tell the state at a glance ----

@Composable
internal fun StateChip(label: String, icon: ImageVector, container: Color, content: Color) = SuggestionChip(
    onClick = {}, label = { Text(label) },
    icon = { Icon(icon, null, Modifier.size(18.dp)) },
    colors = SuggestionChipDefaults.suggestionChipColors(containerColor = container, labelColor = content, iconContentColor = content),
    border = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chips(r: ResourceEntity, showCategory: Boolean = true) {
    val c = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showCategory) CategoryChip(r.kind())
        when (r.processingStatus) { // analysis state
            "complete" -> {}
            "skipped" -> StateChip("Not enough info", AppIcons.Info, c.surface, c.onSurfaceVariant)
            "failed" -> StateChip("Analysis failed", AppIcons.Error, c.errorContainer, c.onErrorContainer)
            else -> StateChip("Analysing", AppIcons.Schedule, c.tertiaryContainer, c.onTertiaryContainer)
        }
        when (r.enrichmentStatus) { // page-details state (links only)
            "done" -> {}
            "pending" -> StateChip("Fetching info", AppIcons.Schedule, c.tertiaryContainer, c.onTertiaryContainer)
            "failed" -> StateChip("Info failed", AppIcons.Error, c.errorContainer, c.onErrorContainer)
        }
    }
}

/** Source (site, link host or app it came from) and save date: the metadata line shared by every resource card. */
/** Card title: the page title, else the link without scheme, www or query, else the shared text. */
internal fun displayTitle(r: ResourceEntity): String = r.title?.let(::cleanTitle) ?: r.canonicalUrl?.let(::prettyUrl) ?: r.originalShareText.take(80)

internal fun eventTitle(r: ResourceEntity, e: com.example.myapplication.data.EventEntity): String = e.name?.let(::cleanTitle) ?: displayTitle(r)

private val TITLE_SUFFIX = Regex("""\s+[|·–—]\s+([^|·–—]{1,32})$""")

/** Drops a trailing " · Luma" / " | Site" / " – Author" tag. A plain hyphen is kept: it is too often part of the title. */
internal fun cleanTitle(title: String): String {
    var t = title.trim()
    repeat(2) {
        val m = TITLE_SUFFIX.find(t) ?: return t
        val rest = t.substring(0, m.range.first).trimEnd()
        if (rest.length < 12 || m.groupValues[1].trim().split(' ').size > 4) return t
        t = rest
    }
    return t
}

internal fun prettyUrl(url: String) = url.substringAfter("://").removePrefix("www.").substringBefore('?').substringBefore('#').trimEnd('/')

internal fun resourceMeta(r: ResourceEntity): List<String> = listOfNotNull(resourceSource(r), DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(r.createdAt)))

private fun resourceSource(r: ResourceEntity) =
    r.publisher ?: r.canonicalUrl?.let { u -> runCatching { android.net.Uri.parse(u).host }.getOrNull()?.removePrefix("www.") } ?: r.sourceApp?.let { "via $it" }

/** Card footer: where it came from, and when you saved it. */
internal fun resourceFooter(r: ResourceEntity) = (resourceSource(r) ?: "Shared text") to DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(r.createdAt))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InboxScreen(filter: String, onFilter: (String) -> Unit, onOpenEvents: () -> Unit = {}, openFromToday: String? = null, onCloseToToday: () -> Unit = {}) {
    val ctx = LocalContext.current
    val dao = AppDatabase.get(ctx).resources()
    val items by dao.observeInbox().collectAsState(initial = emptyList())
    val events by AppDatabase.get(ctx).events().observeAll().collectAsState(initial = emptyList())
    val interests by AppDatabase.get(ctx).interests().observeAll().collectAsState(initial = emptyList())
    val eventById = remember(events) { events.associateBy { it.resourceId } }
    val tasks by AppDatabase.get(ctx).learning().observeAll().collectAsState(initial = emptyList())
    val home = remember { com.example.myapplication.events.homeCity(ctx) }
    val rc = remember(items, events, tasks, home) { com.example.myapplication.events.recContext(items, events, tasks.count { it.status != "completed" }, home) }
    val eventRows = remember(items, eventById) { items.mapNotNull { r -> eventById[r.id]?.let { r to it } } }
    val now = System.currentTimeMillis()
    var openId by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val trash by dao.observeTrash().collectAsState(initial = emptyList())
    val snackbar = remember { SnackbarHostState() }
    var selected by rememberSaveable(stateSaver = listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() })) { mutableStateOf(emptySet<String>()) }
    var confirmForever by remember { mutableStateOf<List<String>?>(null) } // ids awaiting permanent deletion
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { purgeExpiredTrash(ctx) } }
    val matched = remember(items, query) { if (query.isBlank()) items else searchResources(items, query) }
    // Events view: actionable events ranked by relevance first, then past/cancelled/closed ones, newest date first.
    val recs = remember(matched, eventById, interests, rc) { recommendEvents(matched.mapNotNull { r -> eventById[r.id]?.let { r to it } }, interests, System.currentTimeMillis(), rc).associateBy { it.resource.id } }
    val shown = remember(matched, eventById, recs, filter, trash) {
        if (filter == "trash") trash else if (filter != "events") matched.filter { it.id !in eventById } else {
            val evs = matched.filter { it.id in eventById }
            evs.filter { it.id in recs }.sortedByDescending { recs[it.id]!!.score } + evs.filter { it.id !in recs }.sortedByDescending { eventById[it.id]?.startDate ?: "" }
        }
    }
    LaunchedEffect(openFromToday) { if (openFromToday != null) openId = openFromToday }
    val open = items.firstOrNull { it.id == openId }
    val scope = rememberCoroutineScope()
    // an item opened from Today goes back to Today when closed
    fun close() { openId = null; if (openFromToday != null) onCloseToToday() }
    BackHandler(enabled = open != null) { close() }
    val selecting = selected.isNotEmpty() && filter != "trash" && open == null
    BackHandler(enabled = selecting) { selected = emptySet() }
    fun trashWithUndo(ids: Set<String>) {
        scope.launch {
            withContext(Dispatchers.IO) { moveToTrash(ctx, ids) }; selected = emptySet()
            val r = snackbar.showSnackbar(if (ids.size == 1) "Moved to Trash" else "${ids.size} items moved to Trash", actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) withContext(Dispatchers.IO) { restoreFromTrash(ctx, ids) }
        }
    }

    Box(Modifier.fillMaxSize()) {
    if (open != null) {
        Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { close() }) { Icon(AppIcons.ArrowBack, "Back") }
                Text(displayTitle(open), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                IconButton(onClick = { trashWithUndo(setOf(open.id)); close() }) { Icon(AppIcons.Delete, "Move to Trash") }
            }
            Chips(open)
            if (open.id !in eventById) {
                // the main action first (ink), the secondary one outlined; your verdict below as labelled choices
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    open.canonicalUrl?.let { u -> Button(onClick = { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) } }) {
                        Icon(AppIcons.OpenInNew, null, Modifier.size(18.dp)); Text("  Open") } }
                    OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { com.example.myapplication.learning.planTask(ctx, open) }
                        Toast.makeText(ctx, "Added to your learning plan", Toast.LENGTH_SHORT).show() }) { Icon(AppIcons.AddTask, null, Modifier.size(18.dp)); Text("  Plan to learn") }
                }
                Text("Your take", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionKinds.forEach { (kind, label, icon) ->
                        FilterChip(open.feedback == kind, { scope.launch(Dispatchers.IO) {
                            if (open.feedback == kind) com.example.myapplication.recommendations.undoFeedback(ctx, open) else com.example.myapplication.recommendations.giveFeedback(ctx, open, kind) } },
                            { Text(label) }, leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) })
                    }
                }
            }
            eventById[open.id]?.let { ev -> EventDetail(ev, now) { scope.launch(Dispatchers.IO) { com.example.myapplication.events.dismissEvent(ctx, open) }; close() } }
            eventById[open.id]?.let { ev ->
                EventLinksBlock(open, ev, rc.library, eventRows, com.example.myapplication.events.eventStage(ev, open.id in recs), now) { openId = it }
                EventReflectionBlock(open, ev, now)
                EventReminders(open, ev, now)
            } ?: run { RelatedEventsBlock(open, eventRows, now) { openId = it }; LearningReminderBlock(open) }
            EventTypePicker(eventById[open.id]?.kind) { k -> scope.launch(Dispatchers.IO) { com.example.myapplication.events.setEventType(ctx, open, k) } }
            Text(
                listOfNotNull(open.publisher, open.sourceApp?.let { "via $it" }, DateFormat.getDateTimeInstance().format(Date(open.createdAt))).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            open.aiSummary?.let { sum ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(sum, style = MaterialTheme.typography.bodyLarge)
                        val topics = fromJsonArray(open.topicsJson)
                        if (topics.isNotEmpty()) Text("Topics: " + topics.joinToString(", "), style = MaterialTheme.typography.labelLarge)
                        fromJsonArray(open.keyPointsJson).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                        Text(basisNote(open), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (open.processingStatus == "pending" || open.processingStatus == "failed") {
                Button(onClick = { scope.launch(Dispatchers.IO) { dao.update(open.copy(processingStatus = "pending", analysisAttempts = 0)); analyseResource(ctx, open.id) } }) { Text("Analyse now") }
            }
            open.description?.let { Card(Modifier.fillMaxWidth()) { Text(it, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium) } }
            Text(open.originalShareText, style = MaterialTheme.typography.bodyMedium)
        }
    } else if (items.isEmpty() && trash.isEmpty()) {
        Text("Nothing saved yet. Share a link or message to this app from WhatsApp, Chrome or YouTube.",
            Modifier.padding(24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        Column(Modifier.fillMaxSize()) {
        if (selecting) SelectionBar(selected.size, onClose = { selected = emptySet() }) {
            IconButton(onClick = { selected = shown.map { it.id }.toSet() }) { Icon(AppIcons.SelectAll, "Select all") }
            IconButton(onClick = { trashWithUndo(selected) }) { Icon(AppIcons.Delete, "Move selected to Trash") }
        }
        LazyVerticalGrid(GridCells.Adaptive(340.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            item(span = { GridItemSpan(maxLineSpan) }) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (filter != "trash") OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(percent = 50),
                    leadingIcon = { Icon(AppIcons.Search, null) }, placeholder = { Text("Search your saved items") },
                    colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = AppTheme.colors.surface, focusedContainerColor = AppTheme.colors.surface, unfocusedBorderColor = AppTheme.colors.border))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(filter == "learning", { onFilter("learning") }, { Text("Learning") })
                    FilterChip(filter == "events", { onFilter("events") }, { Text("Events") })
                    FilterChip(filter == "trash", { onFilter("trash"); selected = emptySet() }, { Text(if (trash.isEmpty()) "Trash" else "Trash (${trash.size})") }, leadingIcon = { Icon(AppIcons.Delete, null, Modifier.size(18.dp)) })
                }
                if (filter == "trash") {
                    Text("Items stay here for $TRASH_DAYS days, then are deleted for good. Restore brings back the item and its reminders.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (trash.isNotEmpty()) OutlinedButton(onClick = { confirmForever = trash.map { it.id } }, Modifier.padding(top = 8.dp)) { Text("Empty Trash") }
                    else Text("Trash is empty.", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (filter == "events") Button(onClick = onOpenEvents) { Text("Open the Events screen") }
                if (filter == "events") Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { val n = com.example.myapplication.events.rescanEvents(ctx)
                    launch(Dispatchers.Main) { Toast.makeText(ctx, if (n == 0) "No new events found" else "Found $n event(s)", Toast.LENGTH_SHORT).show() } } }) { Text("Rescan for events") }
                OutlinedButton(onClick = { com.example.myapplication.background.WorkScheduler.enqueueEventDetails(ctx)
                    Toast.makeText(ctx, "Filling in organiser, venue and more in the background", Toast.LENGTH_SHORT).show() }) { Text("Fill missing details (AI)") } }
                if (filter == "events" && query.isBlank() && shown.isEmpty()) Text("No events yet. Share an event announcement from WhatsApp, LinkedIn or a browser.", Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (query.isNotBlank() && shown.isEmpty()) Text("No saved item matches that.", Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } }
            items(shown, key = { it.id }) { r ->
                val ev = eventById[r.id]
                val inTrash = filter == "trash"
                val isSel = r.id in selected
                val toggle = { selected = if (isSel) selected - r.id else selected + r.id }
                val onTap: () -> Unit = if (inTrash) ({}) else if (selecting) toggle else ({ openId = r.id })
                val onLong: (() -> Unit)? = if (inTrash) null else ({ selected = selected + r.id })
                if (ev != null && !inTrash) EventCard(r, ev, now, recs[r.id]?.reason, com.example.myapplication.events.eventStage(ev, r.id in recs), selecting, isSel, onLong, onTap)
                else ResourceCard(
                    displayTitle(r),
                    if (ev != null) Category.Events else r.kind().category,
                    if (inTrash) listOfNotNull(r.deletedAt?.let { "${daysLeftInTrash(it, now)} days left" }) + resourceMeta(r) else emptyList(),
                    onTap, summary = if (inTrash) null else (r.aiSummary ?: r.description), selectionMode = selecting, selected = isSel, onLongClick = onLong,
                    footer = if (inTrash) null else resourceFooter(r), icon = if (ev != null) null else r.kind().icon(), label = if (ev != null) null else r.kind().label,
                ) {
                    if (inTrash) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton("Restore") { scope.launch(Dispatchers.IO) { restoreFromTrash(ctx, listOf(r.id)) } }
                        TextButton(onClick = { confirmForever = listOf(r.id) }, colors = ButtonDefaults.textButtonColors(contentColor = AppTheme.colors.error)) { Text("Delete forever") }
                    } else Chips(r, showCategory = false)
                }
            }
        }
        }
    }
    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    }
    confirmForever?.let { ids ->
        ConfirmDialog(if (ids.size == 1) "Delete forever?" else "Delete ${ids.size} items forever?", "This cannot be undone. The item, its summary and its reminders will be removed.", "Delete forever",
            onConfirm = { confirmForever = null; scope.launch(Dispatchers.IO) { deleteForever(ctx, ids) } }, onDismiss = { confirmForever = null }, destructive = true)
    }
}

/** Labels what the summary rests on, so metadata-only analysis is never passed off as understanding the content. */
fun basisNote(r: ResourceEntity) =
    if (r.analysisBasis == "metadata_only") "Based on title and available metadata only." else "Based on the shared text."

/** A request to open a screen, e.g. from a tapped notification. A new instance each time, so the same target twice still navigates. */
class OpenRequest(val target: String?, val id: String? = null, val item: String? = null)
