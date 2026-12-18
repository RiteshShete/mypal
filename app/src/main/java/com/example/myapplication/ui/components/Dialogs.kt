package com.example.myapplication.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Radius

/** The app's one confirmation dialog. Destructive confirmations use the error colour so they read as final. */
@Composable
fun ConfirmDialog(title: String, text: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit, destructive: Boolean = false) {
    val c = AppTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss, shape = Radius.xl, containerColor = c.surface,
        title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm, colors = if (destructive) ButtonDefaults.textButtonColors(contentColor = c.error) else ButtonDefaults.textButtonColors()) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
