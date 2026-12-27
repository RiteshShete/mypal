package com.example.myapplication.ui.components

import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Category
import com.example.myapplication.ui.theme.IconSize
import com.example.myapplication.ui.theme.Radius
import com.example.myapplication.ui.theme.Spacing

/**
 * One saved thing. The category shows as a tinted icon badge and a tinted label in the metadata line; the card itself stays neutral.
 * In selection mode the badge becomes a check indicator and the whole card toggles. Nothing has a fixed height, so large text just wraps.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ResourceCard(
    title: String,
    category: Category,
    meta: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null, // overrides the category icon (event types)
    label: String? = null, // overrides the category label
    strikeTitle: Boolean = false,
    footer: Pair<String, String>? = null, // source on the left, date on the right, under a hairline
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val c = AppTheme.colors
    val tint = c.category(category)
    val shape = Radius.large
    Surface(
        modifier = modifier.fillMaxWidth().clip(shape).semantics { this.selected = selected }
            .combinedClickable(onLongClickLabel = "Select", onLongClick = onLongClick, onClick = onClick),
        shape = shape, color = if (selected) c.primaryTint.bg else c.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c.primary else c.border),
    ) {
        Row(Modifier.padding(Spacing.lg), horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Box(Modifier.size(40.dp).clip(Radius.medium).background(if (selectionMode) androidx.compose.ui.graphics.Color.Transparent else tint.bg), contentAlignment = Alignment.Center) {
                if (selectionMode) Icon(if (selected) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked, if (selected) "Selected" else "Not selected",
                    Modifier.size(IconSize.standard + 4.dp), tint = if (selected) c.primary else c.textTertiary)
                else Icon(icon ?: category.icon(), null, Modifier.size(IconSize.standard), tint = tint.fg)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs + 2.dp)) {
                Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium.let { if (strikeTitle) it.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough) else it }, color = if (strikeTitle) c.textSecondary else c.textPrimary)
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(color = tint.fg, fontWeight = FontWeight.SemiBold)) { append(label ?: category.label()) }
                    meta.forEach { append(" · "); append(it) }
                }, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
                summary?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = c.textSecondary) }
                content()
                footer?.let { (start, end) ->
                    androidx.compose.material3.HorizontalDivider(Modifier.padding(top = Spacing.xs), color = c.border)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(start, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(end, style = MaterialTheme.typography.bodySmall, color = c.textTertiary, maxLines = 1)
                    }
                }
            }
        }
    }
}
