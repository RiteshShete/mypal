package com.example.myapplication

import com.example.myapplication.ui.components.tapRow
import androidx.compose.foundation.layout.size
import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.recommendations.INTEREST_CATEGORIES
import com.example.myapplication.recommendations.categoryOf
import com.example.myapplication.recommendations.effectiveWeight
import com.example.myapplication.recommendations.newInterest
import com.example.myapplication.recommendations.normalizeTopic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The interest profile the user can inspect and edit: pin (always strong), mute (never recommended), remove, or add. */
@Composable
fun ProfileScreen() {
    val dao = AppDatabase.get(LocalContext.current).interests()
    val interests by dao.observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var newTopic by remember { mutableStateOf("") }
    var collapsed by remember { mutableStateOf(setOf<String>()) }
    val grouped = remember(interests) { interests.groupBy { categoryOf(it.topic) } }
    fun io(block: suspend () -> Unit) { scope.launch(Dispatchers.IO) { block() } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Topics come from what you save and from your feedback. Pin what you care about, mute what you never want suggested.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(newTopic, { newTopic = it }, Modifier.weight(1f), singleLine = true, label = { Text("Add a topic") })
                Button(enabled = normalizeTopic(newTopic).isNotEmpty(), onClick = {
                    val t = normalizeTopic(newTopic); newTopic = ""
                    io { dao.upsert(newInterest(t, System.currentTimeMillis(), 0.8).copy(isUserPinned = true)) }
                }) { Text("Add") }
            }
        }
        if (interests.isEmpty()) item { Text("No topics yet. They appear as your shares are analysed.", style = MaterialTheme.typography.bodyLarge) }
        INTEREST_CATEGORIES.forEach { cat ->
            val group = grouped[cat] ?: return@forEach
            item(key = "cat-$cat") {
                Row(Modifier.fillMaxWidth().tapRow(if (cat in collapsed) "Expand" else "Collapse") { collapsed = if (cat in collapsed) collapsed - cat else collapsed + cat }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    com.example.myapplication.ui.theme.Eyebrow("$cat · ${group.size}", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                    Icon(if (cat in collapsed) AppIcons.ExpandMore else AppIcons.ExpandLess, null, tint = MaterialTheme.colorScheme.outline)
                }
            }
            if (cat !in collapsed) items(group, key = { it.topic }) { i ->
            val c = MaterialTheme.colorScheme
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(i.topic, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { io { dao.upsert(i.copy(isUserPinned = !i.isUserPinned)) } }) {
                            Icon(AppIcons.PushPin, if (i.isUserPinned) "Unpin" else "Pin", tint = if (i.isUserPinned) c.primary else c.outline)
                        }
                        IconButton(onClick = { io { dao.upsert(i.copy(isUserMuted = !i.isUserMuted)) } }) {
                            Icon(AppIcons.VisibilityOff, if (i.isUserMuted) "Unmute" else "Mute", tint = if (i.isUserMuted) c.error else c.outline)
                        }
                        IconButton(onClick = { io { dao.delete(i.topic) } }) { Icon(AppIcons.Delete, "Remove", tint = c.outline) }
                    }
                    LinearProgressIndicator(progress = { effectiveWeight(i).toFloat() }, Modifier.fillMaxWidth(),
                        color = if (i.isUserMuted) c.outline else c.primary)
                    Text(
                        listOfNotNull(if (i.isUserPinned) "Pinned" else null, if (i.isUserMuted) "Muted: never recommended" else null,
                            "seen ${i.evidenceCount}×", "👍 ${i.positiveFeedbackCount}  👎 ${i.negativeFeedbackCount}").joinToString(" · "),
                        Modifier.padding(top = 6.dp, bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
            }
            }
        }
    }
}
