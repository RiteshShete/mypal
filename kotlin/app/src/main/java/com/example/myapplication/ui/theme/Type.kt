package com.example.myapplication.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.myapplication.R

/*
 * Type system modelled on hermesagent.com (values read from its CSS):
 *  - headings: Oswald, light (200-300), tight tracking (-0.03em to -0.04em on the site)
 *  - body:     Mona Sans, regular, 16px body / 14px label / 12px small
 *  - labels:   Mona Sans at width 75 (the site's "label width 75%"), tracked out ~0.1em, uppercase for eyebrows
 * Both fonts are SIL OFL (see docs/FONT_LICENSES.md). They are variable fonts: weight and width axes need API 26+;
 * on API 24-25 Android shows the font's default instance (Oswald regular, Mona Sans extra-light), so body text would look thin there.
 */
@OptIn(ExperimentalTextApi::class)
private fun oswald(w: Int) = Font(R.font.oswald, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

@OptIn(ExperimentalTextApi::class)
private fun mona(w: Int, width: Float = 100f) = Font(R.font.mona_sans, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w), FontVariation.width(width)))

val HeadingFamily = FontFamily(oswald(200), oswald(300), oswald(400), oswald(500), oswald(600))
val BodyFamily = FontFamily(mona(400), mona(500), mona(600), mona(700))
val LabelFamily = FontFamily(mona(400, 75f), mona(500, 75f), mona(600, 75f))

private fun heading(size: Int, line: Int, weight: FontWeight, tracking: Double) =
    TextStyle(fontFamily = HeadingFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

private fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = BodyFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp)

private fun label(size: Int, line: Int, tracking: Double, weight: FontWeight = FontWeight.Medium) =
    TextStyle(fontFamily = LabelFamily, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.em)

val Typography = Typography(
    displayLarge = heading(56, 60, FontWeight.ExtraLight, -0.04),
    displayMedium = heading(44, 48, FontWeight.ExtraLight, -0.04),
    displaySmall = heading(36, 40, FontWeight.Light, -0.03),
    headlineLarge = heading(32, 38, FontWeight.Light, -0.03),
    headlineMedium = heading(28, 34, FontWeight.Light, -0.03),
    headlineSmall = heading(24, 30, FontWeight.Light, -0.02),
    titleLarge = heading(22, 28, FontWeight.Normal, -0.01),
    titleMedium = body(16, 22, FontWeight.Medium),
    titleSmall = body(14, 20, FontWeight.Medium),
    bodyLarge = body(16, 24),
    bodyMedium = body(14, 20),
    bodySmall = body(12, 16),
    labelLarge = label(14, 20, 0.05),
    labelMedium = label(12, 16, 0.08),
    labelSmall = label(11, 16, 0.1),
)

/** Small uppercase section label, the site's "eyebrow": condensed, tracked out. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) =
    Text(text.uppercase(), modifier, color = color, style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.1.em))
