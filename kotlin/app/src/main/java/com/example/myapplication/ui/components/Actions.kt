package com.example.myapplication.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.theme.AppIcons
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.IconSize
import com.example.myapplication.ui.theme.Spacing

/*
 * How an action looks says how much it matters:
 *  1. Button (filled ink): the one main action of a screen, sheet or dialog.
 *  2. ActionButton (tinted pill): the main action of one card or row, of which there can be many on a screen.
 *  3. OutlinedButton: an alternative beside 1 or 2, and PickerButton for a value to change.
 *  4. TextButton (indigo): the least important, like Cancel, Later and Show all.
 * Indigo text always means "tap me": a status is never indigo. A row that opens something uses tapRow and ends in a Chevron.
 */

/** Material's text button is ink here, the same as body text, so it did not look like an action. */
@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, colors: ButtonColors = ButtonDefaults.textButtonColors(contentColor = AppTheme.colors.primaryTint.fg), content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.TextButton(onClick, modifier, enabled, colors = colors, content = content)

/** Material's outlined label is grey here, which looked switched off. */
@Composable
fun OutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, contentPadding: PaddingValues = ButtonDefaults.ContentPadding, content: @Composable RowScope.() -> Unit) =
    androidx.compose.material3.OutlinedButton(onClick, modifier, enabled, colors = ButtonDefaults.outlinedButtonColors(contentColor = AppTheme.colors.textPrimary), contentPadding = contentPadding, content = content)

@Composable
fun ActionButton(label: String, icon: ImageVector? = null, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val t = AppTheme.colors.primaryTint
    FilledTonalButton(onClick, modifier, enabled, colors = ButtonDefaults.filledTonalButtonColors(containerColor = t.bg, contentColor = t.fg), contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm)) { Labelled(label, icon) }
}

/** An alternative with an icon. */
@Composable
fun AltButton(label: String, icon: ImageVector? = null, onClick: () -> Unit) =
    OutlinedButton(onClick, contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.sm)) { Labelled(label, icon) }

/** Shows a value and changes it: a day or a time. */
@Composable
fun PickerButton(value: String, onClick: () -> Unit) =
    OutlinedButton(onClick, contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm)) { Text(value) }

/** Goes to the full list. */
@Composable
fun MoreButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = TextButton(onClick, modifier) { Text(label); Icon(AppIcons.KeyboardArrowRight, null, Modifier.size(IconSize.inline)) }

/** The confirming button of a dialog that deletes something. */
@Composable
fun DeleteButton(label: String, onClick: () -> Unit) =
    Button(onClick, colors = ButtonDefaults.buttonColors(containerColor = AppTheme.colors.error, contentColor = AppTheme.colors.surface)) { Text(label) }

@Composable
private fun Labelled(label: String, icon: ImageVector?) { icon?.let { Icon(it, null, Modifier.padding(end = Spacing.sm).size(IconSize.inline)) }; Text(label) }

/** A row that opens something: read out as a button, and at least 48dp tall. */
fun Modifier.tapRow(label: String? = null, onClick: () -> Unit) = clickable(onClickLabel = label, role = Role.Button, onClick = onClick).defaultMinSize(minHeight = 48.dp)

@Composable
fun Chevron() = Icon(AppIcons.KeyboardArrowRight, null, tint = AppTheme.colors.textTertiary)
