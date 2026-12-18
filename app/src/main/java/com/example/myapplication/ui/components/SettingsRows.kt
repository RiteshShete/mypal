package com.example.myapplication.ui.components

import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.IconSize
import com.example.myapplication.ui.theme.Radius
import com.example.myapplication.ui.theme.Spacing

/** A bordered card that holds a stack of settings rows. */
@Composable
fun SettingsGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = Radius.large, color = AppTheme.colors.surface, border = BorderStroke(1.dp, AppTheme.colors.border)) {
        Column(content = content)
    }
}

@Composable
fun SettingsDivider() = HorizontalDivider(Modifier.padding(start = Spacing.lg), color = AppTheme.colors.border)

@Composable
private fun RowText(title: String, subtitle: String?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = AppTheme.colors.textPrimary)
        subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = AppTheme.colors.textSecondary) }
    }
}

/** A tappable row that opens something. Grows with large text; the touch target is at least 56dp tall. */
@Composable
fun SettingsRow(icon: ImageVector, title: String, subtitle: String? = null, onClick: () -> Unit) {
    val tint = AppTheme.colors.primaryTint
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).defaultMinSize(minHeight = 56.dp).padding(Spacing.lg),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Box(Modifier.size(36.dp).clip(Radius.small).background(tint.bg), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(IconSize.inline + 2.dp), tint = tint.fg) }
        RowText(title, subtitle, Modifier.weight(1f))
        Icon(AppIcons.KeyboardArrowRight, null, tint = AppTheme.colors.textTertiary)
    }
}

/** A row with an on/off switch; the whole row toggles, and screen readers get one switch. */
@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).defaultMinSize(minHeight = 56.dp).padding(Spacing.lg),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        RowText(title, subtitle, Modifier.weight(1f))
        Switch(checked, null, enabled = enabled)
    }
}

/** A single-choice row. */
@Composable
fun RadioRow(title: String, selected: Boolean, onSelect: () -> Unit, subtitle: String? = null) {
    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect).defaultMinSize(minHeight = 56.dp).padding(Spacing.lg),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        RadioButton(selected, null)
        RowText(title, subtitle, Modifier.weight(1f))
    }
}
