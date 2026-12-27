package com.example.myapplication

import com.example.myapplication.ui.components.AltButton
import com.example.myapplication.ui.components.tapRow
import com.example.myapplication.ui.components.Chevron
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import com.example.myapplication.ui.theme.AppIcons
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import com.example.myapplication.ui.components.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.myapplication.ai.fromJsonArray
import com.example.myapplication.data.EventEntity
import com.example.myapplication.ui.components.ResourceCard
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.events.EventStatus
import com.example.myapplication.events.eventFormatLabel
import com.example.myapplication.events.eventStatus
import com.example.myapplication.events.eventWhen
import com.example.myapplication.events.eventWhere
import com.example.myapplication.events.missingOf

private fun open(ctx: android.content.Context, url: String) { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }

@Composable
internal fun StatusChip(s: EventStatus) {
    val c = com.example.myapplication.ui.theme.AppTheme.colors
    val tint = when (com.example.myapplication.events.statusTone(s)) {
        com.example.myapplication.events.Tone.Primary -> c.primaryTint
        com.example.myapplication.events.Tone.Success -> c.successTint
        com.example.myapplication.events.Tone.Warning -> c.warningTint
        com.example.myapplication.events.Tone.Error -> c.errorTint
        com.example.myapplication.events.Tone.Muted -> com.example.myapplication.ui.theme.Tint(c.track, c.textSecondary)
    }
    val icon = when (s) {
        EventStatus.Upcoming -> AppIcons.Event; EventStatus.RegistrationOpen -> AppIcons.Ticket; EventStatus.DeadlineApproaching -> AppIcons.Schedule
        EventStatus.RegistrationClosed -> AppIcons.Block; EventStatus.Completed -> AppIcons.CheckCircle; EventStatus.Cancelled -> AppIcons.EventBusy
        EventStatus.DateNotConfirmed -> AppIcons.CalendarMonth
    }
    StateChip(s.label, icon, tint.bg, tint.fg)
}

/** List card: name, when, format, where, organiser, registration status and why it matters to you. */
@Composable
fun EventCard(r: ResourceEntity, e: EventEntity, now: Long, relevance: String?, stage: com.example.myapplication.events.Stage,
              selectionMode: Boolean = false, selected: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val status = eventStatus(e, now)
    ResourceCard(eventTitle(r, e), com.example.myapplication.ui.theme.Category.Events, emptyList(), onClick, footer = resourceFooter(r),
        selectionMode = selectionMode, selected = selected, onLongClick = onLongClick,
        icon = com.example.myapplication.ui.components.eventKindIcon(e.kind), label = com.example.myapplication.events.kindLabel(e.kind), strikeTitle = status == EventStatus.Cancelled) {
        Text(eventWhen(e), style = MaterialTheme.typography.titleSmall, color = com.example.myapplication.ui.theme.AppTheme.colors.textPrimary)
        listOfNotNull(e.format?.let { eventFormatLabel(e) }, eventWhere(e), e.organiser?.let { "by $it" }).takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        relevance?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        val ac = com.example.myapplication.ui.theme.AppTheme.colors
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(status)
            if (e.attendance != null && e.attendance != "not_attending") StateChip(stage.label, AppIcons.HowToReg, ac.successTint.bg, ac.successTint.fg)
        }
    }
}

/** Detail block shown inside the item view. Unknown details are listed as missing instead of being left to look complete. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventDetail(e: EventEntity, now: Long, showStatus: Boolean = true, onNotInterested: () -> Unit) {
    val ctx = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    fun row(label: String, v: String?) = v?.let { "$label: $it" }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (showStatus) StatusChip(eventStatus(e, now))
            Text(eventWhen(e), style = MaterialTheme.typography.titleMedium)
            listOfNotNull(
                row("Format", e.format?.let { eventFormatLabel(e) }), row("Where", eventWhere(e)),
                row("Organiser", e.organiser), row("Speakers", fromJsonArray(e.speakersJson).joinToString(", ").ifEmpty { null }),
                row("Price", e.ticketPrice), row("For", e.audience), row("Registration deadline", e.registrationDeadline),
            ).forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            e.description?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted) }
            missingOf(e).takeIf { it.isNotEmpty() }?.let { Text("Not in the announcement: " + it.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = muted) }
            if (e.registrationUrl != null) Text("This only opens the page. Nothing is registered for you; mark Registered below once you have.", style = MaterialTheme.typography.bodySmall, color = muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                e.registrationUrl?.let { u -> Button(onClick = { open(ctx, u) }) { Icon(AppIcons.OpenInNew, null, Modifier.padding(end = 8.dp).size(18.dp)); Text("Open registration page") } }
                e.sourceUrl?.let { u -> AltButton("Original source", AppIcons.OpenInNew) { open(ctx, u) } }
                OutlinedButton(onClick = onNotInterested) { Text("Not interested") }
            }
        }
    }
}

/** Manual override for when detection missed (or wrongly found) an event. Picking a type creates or updates the event; "Not an event" removes it from Events. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventTypePicker(current: String?, onPick: (String?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Event type", style = MaterialTheme.typography.labelLarge)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.example.myapplication.events.EVENT_KINDS.forEach { k -> FilterChip(current == k, { onPick(k) }, { Text(com.example.myapplication.events.kindLabel(k)) }) }
            FilterChip(false, { onPick(null) }, { Text("Not an event") })
        }
    }
}

/** How this event relates to the rest of the library and to other events: stage, duplicates, clashes, and what to read first. */
@Composable
fun EventLinksBlock(r: ResourceEntity, e: EventEntity, library: List<ResourceEntity>, rows: List<Pair<ResourceEntity, EventEntity>>, stage: com.example.myapplication.events.Stage, now: Long, onOpen: (String) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val others = rows.map { it.second }
    val nameOf = rows.associate { it.second.resourceId to eventTitle(it.first, it.second) }
    val dups = com.example.myapplication.events.duplicatesOf(e, others)
    val clashes = if (!com.example.myapplication.events.isActionable(eventStatus(e, now))) emptyList() else others.filter { it.resourceId != e.resourceId && it.attendance != "not_attending" && com.example.myapplication.events.isActionable(eventStatus(it, now)) }
        .mapNotNull { o -> com.example.myapplication.events.overlapKind(e, o)?.let { o to it } }
    val prep = remember(r.id, e, library) { com.example.myapplication.events.prepResources(r, e, library) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Stage: ${stage.label}", style = MaterialTheme.typography.labelLarge)
            dups.forEach { d -> LinkRow("Possible duplicate of “${nameOf[d.resourceId]}”", MaterialTheme.colorScheme.error) { onOpen(d.resourceId) } }
            clashes.forEach { (o, kind) -> LinkRow("Clashes with “${nameOf[o.resourceId]}”: $kind", MaterialTheme.colorScheme.error) { onOpen(o.resourceId) } }
            if (prep.isNotEmpty()) {
                Text("Prepare with your library", style = MaterialTheme.typography.labelLarge)
                prep.forEach { p ->
                    LinkRow(p.resource.title ?: p.resource.canonicalUrl ?: p.resource.originalShareText.take(60), sub = p.reason) { onOpen(p.resource.id) }
                }
            }
        }
    }
}

/** After the event: confirm attendance, then four reflection prompts. Attendance is never assumed from a link or a date. */
@Composable
fun EventReflectionBlock(r: ResourceEntity, e: EventEntity, now: Long) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val passed = eventStatus(e, now) == EventStatus.Completed
    fun io(b: suspend () -> Unit) = scope.launch(Dispatchers.IO) { b() }
    if (e.attendance != "attended") {
        if (passed && e.attendance != "not_attending") Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This event has passed. Did you attend?", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { io { com.example.myapplication.events.setIntent(ctx, e, "attended") } }) { Text("Yes, I attended") }
                    OutlinedButton(onClick = { io { com.example.myapplication.events.setIntent(ctx, e, "not_attending") } }) { Text("No") }
                }
            }
        }
        return
    }
    var learned by remember(e.resourceId, e.reflectedAt) { mutableStateOf(e.reflLearned ?: "") }
    var takeaways by remember(e.resourceId, e.reflectedAt) { mutableStateOf(e.reflTakeaways ?: "") }
    var apply by remember(e.resourceId, e.reflectedAt) { mutableStateOf(e.reflApply ?: "") }
    var next by remember(e.resourceId, e.reflectedAt) { mutableStateOf(e.reflNext ?: "") }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (e.reflectedAt == null) "Reflect on this event" else "Your reflection", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(learned, { learned = it }, Modifier.fillMaxWidth(), label = { Text("What did I learn?") })
            OutlinedTextField(takeaways, { takeaways = it }, Modifier.fillMaxWidth(), label = { Text("Key takeaways") })
            OutlinedTextField(apply, { apply = it }, Modifier.fillMaxWidth(), label = { Text("What can I apply to my work?") })
            OutlinedTextField(next, { next = it }, Modifier.fillMaxWidth(), label = { Text("What should I explore next?") })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = listOf(learned, takeaways, apply, next).any { it.isNotBlank() },
                    onClick = { io { com.example.myapplication.events.reflectOnEvent(ctx, r, e, com.example.myapplication.events.EventReflection(learned, takeaways, apply, next)) } }) { Text("Save reflection") }
                if (e.reflNext != null) OutlinedButton(onClick = { io { com.example.myapplication.events.planExploreNext(ctx, e.reflNext) } }) { Text("Add “explore next” to my learning plan") }
            }
        }
    }
}

/** On a learning item: upcoming events that build on it. */
@Composable
fun RelatedEventsBlock(item: ResourceEntity, rows: List<Pair<ResourceEntity, EventEntity>>, now: Long, onOpen: (String) -> Unit) {
    val rel = remember(item.id, rows, now / 60_000) { com.example.myapplication.events.relatedEvents(item, rows, now) }
    if (rel.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Upcoming events related to this", style = MaterialTheme.typography.labelLarge)
            rel.forEach { x ->
                LinkRow(eventTitle(x.resource, x.event), sub = com.example.myapplication.events.eventWhen(x.event) + " · " + x.reason) { onOpen(x.resource.id) }
            }
        }
    }
}

/** Opens another saved item. */
@Composable
private fun LinkRow(title: String, color: Color = MaterialTheme.colorScheme.onSurface, sub: String? = null, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().tapRow("Open", onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = color)
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Chevron()
    }
