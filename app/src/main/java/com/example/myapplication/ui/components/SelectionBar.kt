package com.example.myapplication.ui.components

import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Spacing

/** Contextual toolbar for multi-selection: an always-visible close button, the count, then the caller's actions. */
@Composable
fun SelectionBar(count: Int, onClose: () -> Unit, actions: @Composable RowScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = AppTheme.colors.primaryTint.bg, contentColor = AppTheme.colors.primaryTint.fg) {
        Row(Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(AppIcons.Close, "Exit selection mode") }
            Text("$count selected", Modifier.weight(1f).padding(horizontal = Spacing.xs), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            actions()
        }
    }
}
