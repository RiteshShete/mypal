package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.myapplication.dashboard.plusDays
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.WeeklyInsightEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.email.emailWeek
import com.example.myapplication.email.observeMail
import com.example.myapplication.insights.Insight
import com.example.myapplication.insights.dayName
import com.example.myapplication.insights.loadWeek
import com.example.myapplication.insights.longerTermPatterns
import com.example.myapplication.insights.weeklyReview
import com.example.myapplication.profile.Prefs
import com.example.myapplication.rhythm.learnedPatterns
import com.example.myapplication.rhythm.weekStartOf
import com.example.myapplication.ui.components.SettingsGroup
import com.example.myapplication.ui.theme.AppIcons
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Review(val insights: List<Insight>, val stored: WeeklyInsightEntity?)

/**
 * One week at a time, Monday to Sunday, worked out on the phone from what was recorded. Each insight shows what it rests on and can be
 * opened to see those records, or hidden for that week. The week's note is the user's own and can be edited.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeeklyReviewScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current; val c = AppTheme.colors; val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    val now = remember { System.currentTimeMillis() }; val today = isoDay(now); val thisWeek = weekStartOf(today)
    var week by rememberSaveable { mutableStateOf(thisWeek) }
    var marks by remember { mutableIntStateOf(0) } // bumped after hiding or a note, so the week is read again
    var open by remember { mutableStateOf(emptySet<String>()) }
    var noting by remember { mutableStateOf(false) }
    val review by produceState<Review?>(null, week, marks) {
        value = withContext(Dispatchers.IO) {
            val w = loadWeek(ctx, week)
            Review(weeklyReview(w, today, now) + emailWeek(observeMail(ctx).first(), w.from, w.to) + longerTermPatterns(learnedPatterns(ctx, now)), AppDatabase.get(ctx).rhythm().insight(week))
        }
    }
    val hidden = remember(week, marks) { Prefs.reviewHidden(ctx, week) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = {
        TopAppBar(colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent), title = { Text("Weekly review") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(AppIcons.ArrowBack, "Back") } })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(start = Spacing.lg, top = Spacing.sm, end = Spacing.lg, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { week = plusDays(week, -7); open = emptySet() }) { Icon(AppIcons.ChevronRight, "Previous week", Modifier.rotate(180f)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${dayName(week)} – ${dayName(plusDays(week, 6))}", style = MaterialTheme.typography.titleMedium, color = c.textPrimary)
                        Text(if (week == thisWeek) "This week, so far" else "Monday to Sunday", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                    }
                    IconButton(enabled = week < thisWeek, onClick = { week = plusDays(week, 7); open = emptySet() }) { Icon(AppIcons.ChevronRight, "Next week") }
                }
            }
            val r = review
            if (r == null) item { Text("…", color = c.textSecondary) }
            else {
                items(r.insights.filter { it.key !in hidden }, key = { it.key }) { i ->
                    InsightCard(i, expanded = i.key in open, onToggle = { open = if (i.key in open) open - i.key else open + i.key },
                        onHide = { Prefs.setReviewHidden(ctx, week, hidden + i.key); marks++ })
                }
                val hiddenHere = r.insights.count { it.key in hidden }
                if (hiddenHere > 0) item { TextButton(onClick = { Prefs.setReviewHidden(ctx, week, emptySet()); marks++ }) { Text("Show $hiddenHere hidden") } }
                item {
                    SettingsGroup {
                        Column(Modifier.padding(Spacing.lg)) {
                            Text("Your note for this week", style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
                            Text(r.stored?.userNote ?: "None yet.", style = MaterialTheme.typography.bodyMedium, color = c.textSecondary)
                            ActionButton(if (r.stored?.userNote == null) "Add a note" else "Edit note", AppIcons.Edit) { noting = true }
                        }
                    }
                }
                item {
                    Text("Worked out on your phone from what you recorded; nothing leaves it. Things that happen together aren't necessarily cause and effect.",
                        style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                }
            }
        }
    }
    if (noting) {
        var note by remember { mutableStateOf(review?.stored?.userNote ?: "") }
        AlertDialog(onDismissRequest = { noting = false }, title = { Text("Note for ${dayName(week)} week") },
            text = { OutlinedTextField(note, { note = it }, label = { Text("Your note") }) },
            confirmButton = {
                Button(onClick = {
                    val stored = review?.stored; noting = false
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            // a week not summarised yet gets an empty summary; storePastWeeks fills it once the week is over
                            AppDatabase.get(ctx).rhythm().upsertInsight((stored ?: WeeklyInsightEntity(week, "", System.currentTimeMillis(), null))
                                .copy(userNote = note.trim().take(1000).ifBlank { null }))
                        }
                        marks++
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { noting = false }) { Text("Cancel") } })
    }
}

@Composable
private fun InsightCard(i: Insight, expanded: Boolean, onToggle: () -> Unit, onHide: () -> Unit) {
    val c = AppTheme.colors
    SettingsGroup {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(i.title, style = MaterialTheme.typography.titleSmall, color = c.textPrimary)
            i.lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = if (i.enough) c.textPrimary else c.textSecondary) }
            Text("Based on ${i.support} ${i.unit}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            Row {
                if (i.evidence.isNotEmpty()) TextButton(onClick = onToggle) { Text(if (expanded) "Hide records" else "See the records (${i.evidence.size})") }
                TextButton(onClick = onHide) { Text("Hide for this week") }
            }
            if (expanded) i.evidence.forEach { e ->
                Text("${dayName(e.day)} · ${e.text}", style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
        }
    }
}
