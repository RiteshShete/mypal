package com.example.myapplication.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/** Maps the tokens onto Material roles so stock Material widgets follow the same palette. Fixed colours: no wallpaper-derived scheme. */
private fun AppColors.toScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        // solid actions (filled buttons, FABs, selected chips, checkboxes, switches) are ink; indigo is the accent: lighter actions (see ui/components/Actions.kt), the selected tab, today, dots
        // primaryContainer is what floating action buttons fill with: the same ink as every other primary action
        primary = ink, onPrimary = onInk, primaryContainer = ink, onPrimaryContainer = onInk,
        secondary = secondary, onSecondary = surface, // secondaryContainer fills a selected chip: ink, so a chosen filter or tab reads at a glance
        secondaryContainer = ink, onSecondaryContainer = onInk,
        tertiary = tertiary, onTertiary = surface, tertiaryContainer = tertiaryTint.bg, onTertiaryContainer = tertiaryTint.fg,
        background = background, onBackground = textPrimary,
        surface = surface, onSurface = textPrimary, surfaceVariant = track, onSurfaceVariant = textSecondary,
        surfaceTint = primary, // tonal overlay is not wanted: cards are flat with a border
        surfaceContainerLowest = surface, surfaceContainerLow = surface, surfaceContainer = surface,
        surfaceContainerHigh = surface, surfaceContainerHighest = surface,
        outline = textTertiary, outlineVariant = control, // chips and outlined buttons; cards and dividers name their own quieter border
        error = error, onError = surface, errorContainer = errorTint.bg, onErrorContainer = errorTint.fg,
    )
}

@Composable
fun MyApplicationTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkAppColors else LightAppColors
    CompositionLocalProvider(LocalAppColors provides colors) {
        MaterialTheme(colorScheme = colors.toScheme(), typography = Typography, content = content)
    }
}

/** Access to the semantic tokens: `AppTheme.colors.success`, `AppTheme.colors.category(Category.Videos)`. */
object AppTheme { val colors: AppColors @Composable get() = LocalAppColors.current }
