package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import com.example.myapplication.ui.components.ActionButton
import com.example.myapplication.ui.components.AltButton
import androidx.compose.material3.Button
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.defaultMinSize
import com.example.myapplication.ui.theme.AppIcons
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Radius
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.LearningTaskEntity
import com.example.myapplication.learning.Reflection
import com.example.myapplication.learning.saveReflection
import com.example.myapplication.learning.startTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Tasks you chose to plan. Nothing here is created automatically, and nothing is an obligation. */
@Composable
fun LearningScreen() {
    val ctx = LocalContextCompat()
    val p = todayPalette()
    val dao = AppDatabase.get(ctx).learning()
    val tasks by dao.observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var reflecting by remember { mutableStateOf<LearningTaskEntity?>(null) }
    var remindFor by remember { mutableStateOf<LearningTaskEntity?>(null) }
    fun io(block: suspend () -> Unit) { scope.launch(Dispatchers.IO) { block() } }

    val groups = listOf("In progress" to "in_progress", "Planned" to "planned", "Completed" to "completed")
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (tasks.isEmpty()) item {
            Text("No learning tasks yet. Open a pick on Today and tap the plan icon to turn it into something you will learn. Nothing is added for you.",
                Modifier.padding(16.dp), color = p.muted, fontSize = 15.sp)
        }
        for ((label, status) in groups) {
            val group = tasks.filter { it.status == status }
            if (group.isEmpty()) continue
            item(key = "h-$status") { com.example.myapplication.ui.theme.Eyebrow("$label · ${group.size}", Modifier.padding(start = 8.dp, top = 4.dp), color = p.muted) }
            items(group, key = { it.id }) { t ->
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(t.title, color = p.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    StageRow(t, p)
                    t.takeaway?.let { Text("“$it”", color = p.ink, fontSize = 14.sp, lineHeight = 20.sp) }
                    t.applyNote?.let { Text("Applied: $it", color = p.muted, fontSize = 13.sp) }
                    FlowRow(Modifier.fillMaxWidth(), itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (t.status != "completed" && t.resourceUrl != null) PillButton("Start", filled = true) {
                            io { startTask(ctx, t) }
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(t.resourceUrl))) }
                        } else if (t.resourceUrl != null) PillButton("Open", filled = false) {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(t.resourceUrl))) }
                        }
                        PillButton(if (t.status == "completed") "Edit reflection" else "Reflect", filled = t.resourceUrl == null && t.status != "completed") { reflecting = t }
                        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                            if (t.status != "completed") IconButton(onClick = { remindFor = t }) { Icon(AppIcons.Notifications, "Remind me", tint = p.muted) }
                            IconButton(onClick = { io { dao.delete(t.id) } }) { Icon(AppIcons.Delete, "Delete task", tint = p.muted) }
                        }
                    }
                }
            }
        }
    }

    remindFor?.let { t -> ReminderQuickDialog({ ms -> remindFor = null; io { com.example.myapplication.reminders.addFixedReminder(ctx, com.example.myapplication.reminders.KIND_LEARNING, t.title, null, t.id, ms) } }, { remindFor = null }) }
    reflecting?.let { t -> ReflectDialog(t, onDismiss = { reflecting = null }) { rf -> io { saveReflection(ctx, t, rf) }; reflecting = null } }
}

@Composable
private fun LocalContextCompat() = androidx.compose.ui.platform.LocalContext.current

@Composable
private fun PillButton(label: String, filled: Boolean, onClick: () -> Unit) {
    val icon = if (label == "Start" || label == "Open") AppIcons.OpenInNew else AppIcons.EditNote
    if (filled) ActionButton(label, icon, onClick = onClick) else AltButton(label, icon, onClick)
}

/** Consumed, understood and applied are shown separately so "I read it" is never mistaken for "I learned it". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StageRow(t: LearningTaskEntity, p: TodayPalette) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Consumed" to t.consumed, "Understood" to t.understood, "Applied" to t.applied).forEachIndexed { i, (label, on) ->
            // lavender -> green -> amber: progress, never the red used for warnings
            val tint = when (i) { 0 -> p.tints[0]; 1 -> p.tints[2]; else -> AppTheme.colors.warningTint }
            Row(Modifier.padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (on) Icon(AppIcons.CheckCircle, null, Modifier.size(15.dp), tint = if (on) tint.fg else p.muted)
                Text(if (on) " $label" else "Not ${label.lowercase()}", color = if (on) tint.fg else p.muted, fontSize = 12.sp)
            }
        }
    }
}

/** Reflection prompts: what you took away, whether you could explain it, whether you used it. */
@Composable
private fun ReflectDialog(t: LearningTaskEntity, onDismiss: () -> Unit, onSave: (Reflection) -> Unit) {
    var consumed by remember(t.id) { mutableStateOf(t.consumed) }
    var understood by remember(t.id) { mutableStateOf(t.understood) }
    var applied by remember(t.id) { mutableStateOf(t.applied) }
    var takeaway by remember(t.id) { mutableStateOf(t.takeaway ?: "") }
    var note by remember(t.id) { mutableStateOf(t.applyNote ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reflect") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(t.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                CheckLine("I've gone through it", consumed) { consumed = it; if (!it) { understood = false; applied = false } }
                OutlinedTextField(takeaway, { takeaway = it }, Modifier.fillMaxWidth(), minLines = 2, label = { Text("What's the one thing you took away?") })
                CheckLine("I understood it well enough to explain it", understood) { understood = it; if (it) consumed = true else applied = false }
                CheckLine("I've applied it", applied) { applied = it; if (it) { understood = true; consumed = true } }
                if (applied) OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), minLines = 2, label = { Text("Where or how did you use it?") })
            }
        },
        confirmButton = { Button(onClick = { onSave(Reflection(consumed, understood, applied, takeaway, note)) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun CheckLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox, onValueChange = onChange).defaultMinSize(minHeight = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, null); Text(label, Modifier.padding(start = 12.dp), fontSize = 15.sp)
    }
}
