package com.example.myapplication.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.IconSize
import com.example.myapplication.ui.theme.Radius
import com.example.myapplication.ui.theme.Spacing

/** Empty or prompt state: a short title, one grey line, and at most one action as a full-width pill. Used instead of a bare "nothing here" line. */
@Composable
fun PromptCard(title: String, subtitle: String, modifier: Modifier = Modifier, icon: ImageVector? = null, action: String? = null, onAction: () -> Unit = {}) {
    val c = AppTheme.colors
    Surface(modifier.fillMaxWidth(), shape = Radius.large, color = c.surface, border = BorderStroke(1.dp, c.border)) {
        Column(Modifier.padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            icon?.let { Icon(it, null, Modifier.size(IconSize.feature), tint = c.textTertiary) }
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.textPrimary, textAlign = TextAlign.Center)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = c.textSecondary, textAlign = TextAlign.Center)
            action?.let { Button(onClick = onAction, Modifier.fillMaxWidth().padding(top = Spacing.sm)) { Text(it) } }
        }
    }
}
