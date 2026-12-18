package com.example.myapplication.widgets

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import com.example.myapplication.MainActivity
import com.example.myapplication.R
import com.example.myapplication.ui.theme.AppColors
import com.example.myapplication.ui.theme.DarkAppColors
import com.example.myapplication.ui.theme.LightAppColors
import com.example.myapplication.ui.theme.ThemeMode
import com.composables.icons.lucide.R as Lucide

internal val LocalMode = staticCompositionLocalOf { ThemeMode.System }

/** The app's tokens for the phone's day or night theme; a Light or Dark choice in the app wins over the phone's. */
internal fun ThemeMode.colors(systemDark: Boolean) = if (isDark(systemDark)) DarkAppColors else LightAppColors

/** A colour from the app's tokens. The launcher swaps day and night by itself. */
@Composable
internal fun tone(pick: (AppColors) -> Color): androidx.glance.unit.ColorProvider {
    val mode = LocalMode.current
    return ColorProvider(day = pick(mode.colors(false)), night = pick(mode.colors(true)))
}

/** Opens the app at one action. The intent's action is unique per target, so two buttons never share extras. */
@Composable
internal fun open(target: String?, id: String? = null): Action = actionStartActivity(
    Intent(LocalContext.current, MainActivity::class.java).setAction("widget:$target:$id").putExtra("open", target).putExtra("id", id)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))

/** A tinted shape: drawables, because widget corner radii only exist from Android 12. */
@Composable
internal fun GlanceModifier.shape(res: Int, pick: (AppColors) -> Color) = background(ImageProvider(res), ContentScale.FillBounds, colorFilter = ColorFilter.tint(tone(pick)))

@Composable
internal fun Card(mode: ThemeMode, onClick: @Composable () -> Action, padding: Dp = 14.dp, content: @Composable () -> Unit) = CompositionLocalProvider(LocalMode provides mode) {
    val base = GlanceModifier.fillMaxSize().appWidgetBackground().clickable(onClick())
    Box((if (Build.VERSION.SDK_INT >= 31) base.background(tone { it.surface }).cornerRadius(android.R.dimen.system_app_widget_background_radius) else base.shape(R.drawable.w_card) { it.surface }).padding(padding)) { content() }
}

@Composable
internal fun Words(text: String, size: Int = 14, modifier: GlanceModifier = GlanceModifier, bold: Boolean = false, strike: Boolean = false, align: TextAlign = TextAlign.Start, lines: Int = 1, color: (AppColors) -> Color = { it.textPrimary }) =
    Text(text, modifier, TextStyle(tone(color), size.sp, if (bold) FontWeight.Medium else FontWeight.Normal, textAlign = align, textDecoration = if (strike) TextDecoration.LineThrough else TextDecoration.None), lines)

/** Headings use the phone's own condensed face: widgets cannot load the app's Oswald. */
@Composable
internal fun Title(text: String, size: Int = 20, modifier: GlanceModifier = GlanceModifier, lines: Int = 1) =
    Text(text, modifier, TextStyle(tone { it.textPrimary }, size.sp, FontWeight.Medium, fontFamily = FontFamily("sans-serif-condensed")), lines)

@Composable
internal fun Small(text: String, modifier: GlanceModifier = GlanceModifier) = Words(text, 12, modifier) { it.textSecondary }

internal enum class Look(val bg: (AppColors) -> Color, val fg: (AppColors) -> Color) {
    Ink({ it.ink }, { it.onInk }), Tinted({ it.primaryTint.bg }, { it.primaryTint.fg }), Soft({ it.track }, { it.textPrimary })
}

@Composable
internal fun Glyph(icon: Int, size: Dp = 22.dp, label: String? = null, color: (AppColors) -> Color) = Image(ImageProvider(icon), label, GlanceModifier.size(size), colorFilter = ColorFilter.tint(tone(color)))

@Composable
internal fun Pill(text: String, action: Action, modifier: GlanceModifier = GlanceModifier, icon: Int? = null, look: Look = Look.Ink) =
    Row(modifier.height(48.dp).shape(R.drawable.w_pill, look.bg).clickable(action).padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Glyph(icon, 18.dp, color = look.fg); Spacer(GlanceModifier.width(6.dp)) }
        Words(text, bold = true, color = look.fg)
    }

/** An icon-only button; [label] is what a screen reader says. */
@Composable
internal fun IconPill(icon: Int, label: String, action: Action, modifier: GlanceModifier = GlanceModifier.size(48.dp), look: Look = Look.Ink, shape: Int = R.drawable.w_pill) =
    Box(modifier.shape(shape, look.bg).clickable(action), Alignment.Center) { Glyph(icon, label = label, color = look.fg) }

private fun arc(ctx: Context, fraction: Float, size: Dp, stroke: Dp): Bitmap {
    val d = ctx.resources.displayMetrics.density; val px = (size.value * d).toInt(); val w = stroke.value * d
    return Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawArc(w / 2, w / 2, px - w / 2, px - w / 2, -90f, 360f * fraction, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w; strokeCap = Paint.Cap.ROUND; color = android.graphics.Color.WHITE })
    }
}

/** A progress ring. White pictures tinted on screen, so they follow the theme without being redrawn. */
@Composable
internal fun Ring(fraction: Float, size: Dp, stroke: Dp = 4.dp, label: String? = null, middle: @Composable () -> Unit = {}) {
    val ctx = LocalContext.current
    Box(GlanceModifier.size(size).let { m -> if (label == null) m else m.semantics { contentDescription = label } }, Alignment.Center) {
        Image(ImageProvider(arc(ctx, 1f, size, stroke)), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(tone { it.track }))
        if (fraction > 0) Image(ImageProvider(arc(ctx, fraction.coerceAtMost(1f), size, stroke)), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(tone { it.ring }))
        middle()
    }
}

@Composable
internal fun Inset(modifier: GlanceModifier, content: @Composable () -> Unit) = Box(modifier.shape(R.drawable.w_inset) { it.inset }, Alignment.Center) { content() }

@Composable
internal fun DoneBadge(size: Dp = 44.dp) = Box(GlanceModifier.size(size).shape(R.drawable.w_pill) { it.streak.bg }, Alignment.Center) { Glyph(Lucide.drawable.lucide_ic_check, size / 2) { it.streak.fg } }

/** Monday to Sunday: lime with a tick = kept, indigo ring = today, grey ring = planned. */
@Composable
internal fun Week(days: List<DayDot>, size: Dp, fullNames: Boolean, showMinutes: Boolean = false) = Row(GlanceModifier.fillMaxWidth()) {
    days.forEach { d ->
        val said = d.name + " " + d.number + when (d.dot) { Dot.Kept -> ", done"; Dot.Today -> ", today"; Dot.Planned -> ", planned"; Dot.Plain -> "" }
        Column(GlanceModifier.defaultWeight().semantics { contentDescription = said }, horizontalAlignment = Alignment.CenterHorizontally) {
            Words(if (fullNames) d.name else d.name.take(1), 11) { it.textSecondary }
            Spacer(GlanceModifier.height(4.dp))
            val dot = GlanceModifier.size(size)
            Box(dot.shape(R.drawable.w_pill) { when (d.dot) { Dot.Kept -> it.streak.bg; Dot.Plain -> it.track; else -> it.surface } }, Alignment.Center) {
                if (d.dot == Dot.Today || d.dot == Dot.Planned) Box(dot.shape(R.drawable.w_ring) { if (d.dot == Dot.Today) it.primary else it.track }) {}
                if (d.dot == Dot.Kept) Glyph(Lucide.drawable.lucide_ic_check, size / 2) { it.streak.fg }
                else Words(d.number, if (size > 30.dp) 13 else 11, bold = d.dot == Dot.Today) { if (d.dot == Dot.Plain) it.textSecondary else it.textPrimary }
            }
            if (showMinutes) Words(d.minutes?.let { "$it min" } ?: "", 11) { it.textSecondary }
        }
    }
}
