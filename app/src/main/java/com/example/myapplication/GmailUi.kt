package com.example.myapplication

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EmailAccountEntity
import com.example.myapplication.email.connectGmail
import com.example.myapplication.email.disconnectGmail
import com.example.myapplication.email.syncGmail
import com.example.myapplication.ui.components.ConfirmDialog
import com.example.myapplication.ui.components.SettingsGroup
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Spacing
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private class Loaded(val account: EmailAccountEntity?)

@Composable
internal fun GmailSettings() {
    val ctx = LocalContext.current
    val dao = remember { AppDatabase.get(ctx).emails() }
    val loaded by remember { dao.observeAccount().map { Loaded(it) } }.collectAsState(null)
    val l = loaded ?: return // still reading: don't flash the sign-in form at someone who is connected
    if (l.account == null) ConnectForm() else Connected(l.account)
}

@Composable
private fun ConnectForm() {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") } // not saveable: it must not be written into saved state
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val small = MaterialTheme.typography.bodySmall; val grey = AppTheme.colors.textSecondary
    Text("Connect with an app password: a separate 16-letter password you create in your Google account. It needs 2-Step Verification, and some work or school accounts don't allow it.", style = small, color = grey)
    TextButton(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://myaccount.google.com/apppasswords"))) } }) { Text("Create an app password") }
    OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true, label = { Text("Gmail address") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
    OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true, label = { Text("App password") },
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    problem?.let { Text(it, style = small, color = MaterialTheme.colorScheme.error) }
    Button(enabled = !busy && address.isNotBlank() && password.isNotBlank(), onClick = {
        busy = true; problem = null
        scope.launch { try { problem = connectGmail(ctx, address, password) } finally { busy = false } }
    }) { Text(if (busy) "Connecting…" else "Connect Gmail") }
    Text("myPal only reads your inbox. It never sends, changes or deletes email. An app password itself allows full mail access, so it is stored encrypted on this phone, and you can remove it in your Google account at any time.", style = small, color = grey)
}

@Composable
private fun Connected(a: EmailAccountEntity) {
    val ctx = LocalContext.current; val scope = rememberCoroutineScope()
    val count by remember { AppDatabase.get(ctx).emails().observeCount() }.collectAsState(0)
    val now by rememberMinute()
    var busy by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    val small = MaterialTheme.typography.bodySmall; val grey = AppTheme.colors.textSecondary
    SettingsGroup {
        Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(a.address, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
            Text("Last synced ${DateUtils.getRelativeTimeSpanString(a.lastSyncAt, maxOf(now, a.lastSyncAt), DateUtils.MINUTE_IN_MILLIS)} · $count ${if (count == 1) "email" else "emails"} read", style = small, color = grey)
            a.lastError?.let { Text(it, style = small, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextButton(enabled = !busy, onClick = { busy = true; scope.launch { try { syncGmail(ctx) } finally { busy = false } } }) { Text(if (busy) "Syncing…" else "Sync now") }
                TextButton(enabled = !busy, onClick = { asking = true }) { Text("Disconnect") }
            }
        }
    }
    Text("Syncs about every 6 hours when you're online and the battery isn't low. Only the sender, subject and date are kept, encrypted on this phone.", style = small, color = grey)
    if (asking) ConfirmDialog("Disconnect Gmail?", "The app password and all email details stored in myPal will be deleted. Your Gmail is not changed. To cancel the app password too, remove it in your Google account.", "Disconnect",
        { asking = false; busy = true; scope.launch { try { disconnectGmail(ctx) } finally { busy = false } } }, { asking = false }, destructive = true)
}
