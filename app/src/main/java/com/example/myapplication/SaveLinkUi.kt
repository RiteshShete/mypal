package com.example.myapplication

import com.example.myapplication.ui.components.TextButton
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.myapplication.sharing.MAX_SHARE_CHARS
import com.example.myapplication.sharing.parseSharedText
import com.example.myapplication.sharing.saveShared
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Spacing
import kotlinx.coroutines.launch

/** Save a link or text without sharing it from another app. The clipboard is read only when Paste is tapped. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveLinkSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun say(s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.lg).padding(bottom = Spacing.xxl), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text("Save a link", style = MaterialTheme.typography.titleLarge)
            Text("It goes to your Inbox, the same as sharing it from another app.", style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary)
            OutlinedTextField(text, { text = it.take(MAX_SHARE_CHARS) }, Modifier.fillMaxWidth(), label = { Text("Link or text") }, maxLines = 5)
            TextButton(onClick = {
                val clip = ctx.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
                if (clip.isNullOrBlank()) say("Nothing to paste") else text = clip.trim().take(MAX_SHARE_CHARS)
            }) { Text("Paste") }
            Button(enabled = text.isNotBlank() && !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), onClick = {
                parseSharedText(text, null)?.let { payload ->
                    busy = true
                    scope.launch {
                        if (saveShared(ctx, payload, null)) { say("Saved to your learning inbox"); onDismiss() }
                        else { busy = false; say("Could not save") } // stays open, so the text is not lost
                    }
                }
            }) { Text("Save") }
        }
    }
}
