package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import androidx.compose.material3.Button
import com.example.myapplication.ui.theme.AppIcons
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.example.myapplication.ai.askAboutMe
import com.example.myapplication.ai.askEmail
import com.example.myapplication.ai.askLibrary
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.data.ChatMessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Chat look: a thin view over the shared tokens so existing call sites keep working. */
class ChatPalette(val bg: Color, val bubble: Color, val composer: Color, val border: Color, val ink: Color, val muted: Color)

@Composable
fun chatPalette(): ChatPalette {
    val c = AppTheme.colors
    return ChatPalette(c.background, c.track, c.surface, c.border, c.textPrimary, c.textSecondary)
}

/** What a question is answered from. */
private enum class AskFrom(val label: String, val hint: String, val prompt: String, val privacy: String) {
    Saved("Saved items", "Ask about anything you've saved.", "Ask your library…", "Private, answers only from your saved items"),
    Days("My days", "Ask about your days, like “How should I plan tomorrow?”", "Ask about your days…", "Private, answers only from what you logged"),
    Mail("Email", "Ask about your email, like “What interviews do I have this week?”", "Ask about your email…", "Private, answers only from your synced emails"),
}

/** Chat grounded in saved items: each question retrieves the best 3 and the local model answers only from them. */
@Composable
fun AskScreen(onClose: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val p = chatPalette()
    val chat = AppDatabase.get(ctx).chat()
    val messages by chat.observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var from by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(AskFrom.Saved) }

    LaunchedEffect(messages.size, busy) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size) }

    Column(Modifier.fillMaxSize().background(p.bg).imePadding()) {
        // header: close, privacy pill, clear
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onClose != null) IconButton(onClick = onClose) { Icon(AppIcons.Close, "Close", tint = p.ink) } else androidx.compose.foundation.layout.Spacer(Modifier.size(48.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text("On your phone · Gemma 3 1B", Modifier.clip(RoundedCornerShape(10.dp)).background(p.bubble).padding(horizontal = 14.dp, vertical = 8.dp),
                    color = p.ink, fontSize = 13.sp)
            }
            IconButton(enabled = messages.isNotEmpty(), onClick = { confirmClear = true }) {
                Icon(AppIcons.DeleteSweep, "Clear chat", tint = if (messages.isNotEmpty()) p.ink else p.muted.copy(alpha = 0.4f))
            }
        }

        if (messages.isEmpty() && !busy) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(AppIcons.AutoAwesome, null, Modifier.size(40.dp), tint = p.ink)
                Text(greeting(System.currentTimeMillis()), Modifier.padding(top = 16.dp), color = p.ink, style = MaterialTheme.typography.headlineMedium)
                Text(from.hint,
                    Modifier.padding(top = 6.dp, start = 24.dp, end = 24.dp), color = p.muted, fontSize = 14.sp)
            }
        } else {
            LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                items(messages, key = { it.id }) { m -> Message(m, p, ctx) }
                if (busy) item {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = p.muted)
                        Text("Thinking on your phone…", color = p.muted, fontSize = 13.sp)
                    }
                }
            }
        }

        // composer card
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(24.dp)).background(p.composer)
            .border(1.dp, p.border, RoundedCornerShape(24.dp)).padding(start = 4.dp, end = 10.dp, bottom = 10.dp)) {
            Row(Modifier.padding(start = 8.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AskFrom.entries.forEach { m ->
                    AssistChip(onClick = { from = m }, label = { Text(m.label, fontSize = 13.sp, color = p.ink) },
                        modifier = Modifier.semantics { selected = from == m },
                        colors = AssistChipDefaults.assistChipColors(containerColor = if (from == m) p.bubble else Color.Transparent),
                        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = p.border))
                }
            }
            TextField(input, { input = it }, Modifier.fillMaxWidth(), enabled = !busy, maxLines = 4,
                placeholder = { Text(from.prompt, color = p.muted) },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
                    focusedTextColor = p.ink, unfocusedTextColor = p.ink, disabledTextColor = p.muted, cursorColor = p.ink))
            Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(from.privacy, Modifier.weight(1f), color = p.muted, fontSize = 12.sp)
                IconButton(enabled = !busy && input.isNotBlank(), colors = IconButtonDefaults.iconButtonColors(
                    containerColor = p.ink, contentColor = p.bg, disabledContainerColor = p.bubble, disabledContentColor = p.muted),
                    onClick = {
                        val q = input; val source = from; input = ""; busy = true
                        scope.launch { withContext(Dispatchers.IO) { runCatching { when (source) { AskFrom.Saved -> askLibrary(ctx, q); AskFrom.Days -> askAboutMe(ctx, q); AskFrom.Mail -> askEmail(ctx, q) } } }; busy = false }
                    }) { Icon(AppIcons.ArrowUpward, "Send") }
            }
        }
    }

    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear this chat?") },
        text = { Text("This deletes the conversation only. Your saved items are not affected.") },
        confirmButton = { Button(onClick = { confirmClear = false; scope.launch(Dispatchers.IO) { chat.clear() } }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
}

/** You: small grey bubble on the right. Assistant: plain text, faint copy action, quiet source links. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Message(m: ChatMessageEntity, p: ChatPalette, ctx: Context) {
    if (m.role == "user") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Text(m.text, Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp)).background(p.bubble).padding(horizontal = 14.dp, vertical = 10.dp),
                color = p.ink, fontSize = 15.sp, lineHeight = 21.sp)
        }
        return
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val text = remember(m.id) { if (m.role == "mail") com.example.myapplication.email.Vault.decrypt(m.text) ?: "This answer can no longer be read on this phone." else m.text }
        Text(text, color = p.ink, fontSize = 15.sp, lineHeight = 22.sp)
        val sources = runCatching { JSONArray(m.sourcesJson ?: "[]") }.getOrDefault(JSONArray())
        if (sources.length() > 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (i in 0 until sources.length()) {
                val o = sources.getJSONObject(i); val url = o.optString("u")
                AssistChip(onClick = { if (url.isNotEmpty()) runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } },
                    label = { Text("${i + 1}. ${o.optString("t").take(36)}", fontSize = 12.sp, color = p.muted) },
                    leadingIcon = { Icon(AppIcons.Link, null, Modifier.size(14.dp), tint = p.muted) },
                    colors = AssistChipDefaults.assistChipColors(containerColor = Color.Transparent),
                    border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = p.border))
            }
        }
        IconButton(onClick = {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("answer", text))
        }, Modifier.size(32.dp)) { Icon(AppIcons.ContentCopy, "Copy answer", Modifier.size(16.dp), tint = p.muted.copy(alpha = 0.7f)) }
    }
}
