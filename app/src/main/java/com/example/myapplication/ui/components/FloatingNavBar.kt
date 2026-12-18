package com.example.myapplication.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Elevation
import com.example.myapplication.ui.theme.IconSize
import com.example.myapplication.ui.theme.Spacing

private val Pill = RoundedCornerShape(percent = 50)

/**
 * Bottom navigation as a floating pill inset from the screen edges. The selected tab is an indigo-tinted pill; every tab keeps its label,
 * so nothing has to be learned by icon alone. [action] (the mic) sits beside the bar, where the thumb already is.
 */
@Composable
fun FloatingNavBar(labels: List<String>, icons: List<ImageVector>, selected: Int, onSelect: (Int) -> Unit, action: (@Composable () -> Unit)? = null) {
    val c = AppTheme.colors
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Surface(Modifier.weight(1f), shape = Pill, color = c.surface, border = BorderStroke(1.dp, c.border), shadowElevation = Elevation.menu) {
            Row(Modifier.padding(Spacing.xs).selectableGroup()) {
                labels.forEachIndexed { i, label ->
                    val on = i == selected
                    val fg = if (on) c.primaryTint.fg else c.textSecondary
                    Column(Modifier.weight(1f).clip(Pill).background(if (on) c.primaryTint.bg else Color.Transparent)
                        .selectable(on, role = Role.Tab, onClick = { onSelect(i) }).heightIn(min = 56.dp).padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(icons[i], null, Modifier.size(IconSize.standard), tint = fg)
                        Text(label, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        action?.invoke()
    }
}
