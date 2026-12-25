package com.example.myapplication.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/** A soft tinted background with a readable foreground: used for chips, icon badges and status rows. */
@Immutable class Tint(val bg: Color, val fg: Color)

/** What a saved thing is. Colour is applied to its icon and chip only; cards stay neutral. */
enum class Category { Documents, Videos, Articles, Events, Podcasts, Messages, Learning }

/**
 * The one place colours are defined. Screens read these (directly or through the Material colour scheme built from them);
 * nothing else in the app should contain a colour literal. Text-on-surface pairs are checked in TokensTest (WCAG AA, 4.5:1).
 */
@Immutable
class AppColors(
    val isDark: Boolean,
    val background: Color, val surface: Color, val border: Color,
    val inset: Color, // a quiet panel inside a card
    val primary: Color, val onPrimary: Color, val primaryTint: Tint,
    val ink: Color, val onInk: Color, // the main action colour (pill buttons, the round mic button): near-black in light, near-white in dark
    val secondary: Color, val tertiary: Color, val tertiaryTint: Tint,
    val textPrimary: Color, val textSecondary: Color, val textTertiary: Color,
    val success: Color, val successTint: Tint,
    val warning: Color, val warningTint: Tint,
    val error: Color, val errorTint: Tint,
    val disabled: Color, val track: Color, val control: Color, // control: the edge of an outlined button or chip, 3:1 against what it sits on
    val ring: Color, val streak: Tint, // progress rings; a day that was kept (tick on lime)
    val moods: List<Color>, val onMood: Color, // glow per mood level, very low to great, and the face drawn on it
    private val categories: Map<Category, Tint>,
) {
    fun category(c: Category): Tint = categories.getValue(c)
}

private val MoodGlows = listOf(Color(0xFFFF9B6E), Color(0xFFB9A3F2), Color(0xFF82B2FF), Color(0xFFFFCB4D), Color(0xFF7FEBA0))

val LightAppColors = AppColors(
    isDark = false,
    background = Color(0xFFF2F2F2), surface = Color(0xFFFFFFFF), border = Color(0xFFE2E2E2), inset = Color(0xFFF2F2F2),
    primary = Color(0xFF5B5FD6), onPrimary = Color(0xFFFFFFFF), primaryTint = Tint(Color(0xFFE9EAFD), Color(0xFF4A4EC4)),
    ink = Color(0xFF1B1B1B), onInk = Color(0xFFFFFFFF),
    secondary = Color(0xFF5F5F5F), tertiary = Color(0xFF00796B), tertiaryTint = Tint(Color(0xFFDDF3EF), Color(0xFF00695C)),
    textPrimary = Color(0xFF2B2B2B), textSecondary = Color(0xFF5F5F5F), textTertiary = Color(0xFF6B6B6B),
    success = Color(0xFF1B7544), successTint = Tint(Color(0xFFE6F6EC), Color(0xFF1B7544)),
    warning = Color(0xFF9A5B00), warningTint = Tint(Color(0xFFFFF3D6), Color(0xFF8A5200)),
    error = Color(0xFFBC2F34), errorTint = Tint(Color(0xFFFCE8E8), Color(0xFFA82226)),
    disabled = Color(0xFF9E9E9E), track = Color(0xFFE6E6E6), control = Color(0xFF858585),
    ring = Color(0xFF7CC243), streak = Tint(Color(0xFFB9E063), Color(0xFF1B1B1B)), moods = MoodGlows, onMood = Color(0xFF1B1B1B),
    categories = mapOf(
        Category.Documents to Tint(Color(0xFFE8ECF1), Color(0xFF475569)),
        Category.Videos to Tint(Color(0xFFFCE9E4), Color(0xFFB4412A)),
        Category.Articles to Tint(Color(0xFFDDF3EF), Color(0xFF00695C)),
        Category.Events to Tint(Color(0xFFFFF3D6), Color(0xFF8A5200)),
        Category.Podcasts to Tint(Color(0xFFEFE8FB), Color(0xFF6B3FB5)),
        Category.Messages to Tint(Color(0xFFEBEBEB), Color(0xFF5F5F5F)),
        Category.Learning to Tint(Color(0xFFE9EAFD), Color(0xFF4A4EC4)),
    ),
)

val DarkAppColors = AppColors(
    isDark = true,
    background = Color(0xFF121212), surface = Color(0xFF1E1E1E), border = Color(0xFF383838), inset = Color(0xFF2A2A2A),
    primary = Color(0xFFA5A9FF), onPrimary = Color(0xFF1B1D5E), primaryTint = Tint(Color(0xFF2A2B4A), Color(0xFFA5A9FF)),
    ink = Color(0xFFEDEDED), onInk = Color(0xFF151515),
    secondary = Color(0xFFB0B0B0), tertiary = Color(0xFF4DB6AC), tertiaryTint = Tint(Color(0xFF16332F), Color(0xFF4DB6AC)),
    textPrimary = Color(0xFFEDEDED), textSecondary = Color(0xFFB0B0B0), textTertiary = Color(0xFF9A9A9A),
    success = Color(0xFF6CD29A), successTint = Tint(Color(0xFF1F3A2B), Color(0xFF6CD29A)),
    warning = Color(0xFFF2B84B), warningTint = Tint(Color(0xFF3F3420), Color(0xFFF2B84B)),
    error = Color(0xFFFF8A8E), errorTint = Tint(Color(0xFF4A2A2B), Color(0xFFFF8A8E)),
    disabled = Color(0xFF5C5C5C), track = Color(0xFF333333), control = Color(0xFF7D7D7D),
    ring = Color(0xFFB9E063), streak = Tint(Color(0xFFB9E063), Color(0xFF1B1B1B)), moods = MoodGlows, onMood = Color(0xFF1B1B1B),
    categories = mapOf(
        Category.Documents to Tint(Color(0xFF262B33), Color(0xFF9FB0C4)),
        Category.Videos to Tint(Color(0xFF3A2520), Color(0xFFF0907A)),
        Category.Articles to Tint(Color(0xFF16332F), Color(0xFF4DB6AC)),
        Category.Events to Tint(Color(0xFF3F3420), Color(0xFFF2B84B)),
        Category.Podcasts to Tint(Color(0xFF2E2540), Color(0xFFC3A6F2)),
        Category.Messages to Tint(Color(0xFF2A2A2A), Color(0xFFB0B0B0)),
        Category.Learning to Tint(Color(0xFF2A2B4A), Color(0xFFA5A9FF)),
    ),
)

val LocalAppColors = staticCompositionLocalOf { LightAppColors }

/** 4-point spacing scale. */
object Spacing { val xs = 4.dp; val sm = 8.dp; val md = 12.dp; val lg = 16.dp; val xl = 24.dp; val xxl = 32.dp }

/** Corner radii: small = chips and badges, medium = inputs, large = cards, xl = dialogs, sheets and the bottom bar. Buttons are full pills (Material default). */
object Radius {
    val small = RoundedCornerShape(8.dp); val medium = RoundedCornerShape(12.dp)
    val large = RoundedCornerShape(20.dp); val xl = RoundedCornerShape(28.dp)
}

/** Mostly flat: cards use a border, not a shadow. */
object Elevation { val card = 0.dp; val menu = 3.dp; val dialog = 6.dp }

/** Icon sizes: inline with text, default, and empty-state illustration. */
object IconSize { val inline = 18.dp; val standard = 24.dp; val feature = 32.dp }
