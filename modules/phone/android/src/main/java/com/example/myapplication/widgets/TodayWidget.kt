package com.example.myapplication.widgets

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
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
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import com.example.myapplication.R
import com.example.myapplication.phone.Shared
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

// shortcut: only the wide Today widget, in the phone's own light or dark mode; the other sizes, the three other widgets and myPal's own theme choice come with step 9 of the build plan

private val changes = MutableStateFlow(0)

/** Phones remember a placed widget by this name, which is the Kotlin app's. */
class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TodayWidget()

    override fun onReceive(context: Context, intent: Intent) {
        changes.update { it + 1 } // Glance keeps a widget open for a while after drawing it, and wouldn't read the file again
        super.onReceive(context, intent)
    }
}

private fun redrawIntent(ctx: Context): Intent? {
    val receiver = ComponentName(ctx, TodayWidgetReceiver::class.java)
    val placed = AppWidgetManager.getInstance(ctx)?.getAppWidgetIds(receiver) ?: return null // null on devices without widgets
    return if (placed.isEmpty()) null else Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setComponent(receiver).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, placed)
}

internal fun redraw(ctx: Context) { redrawIntent(ctx)?.let(ctx::sendBroadcast) }

/** Reads the file, and has the widget drawn again at its next change. That doesn't wake the phone: nobody looks at a widget while it sleeps. */
private suspend fun load(ctx: Context): List<Moment> = withContext(Dispatchers.IO) {
    Moment.all(ctx).also { all ->
        val next = Moment.next(all, System.currentTimeMillis()); val redraw = redrawIntent(ctx)
        if (next != null && redraw != null) ctx.getSystemService(AlarmManager::class.java).setWindow(AlarmManager.RTC, next, 10 * 60_000L,
            PendingIntent.getBroadcast(ctx, 0, redraw, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }
}

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact // the real size decides how many tasks fit

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = load(context)
        provideContent {
            val change by changes.collectAsState()
            val moments by produceState(first, change) { value = load(context) }
            val now = System.currentTimeMillis()
            Today(Moment.current(moments, now), now)
        }
    }
}

private val ID = ActionParameters.Key<String>("id")
private val DONE = ActionParameters.Key<Boolean>("done")

/** Runs without opening myPal. */
class TickTask : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        withContext(Dispatchers.IO) { Shared.setDone(context, parameters[ID]!!, parameters[DONE]!!) }
}

/** Colours from src/theme/tokens.ts, under the same names; tokens.test.ts checks that they are the same. */
@Suppress("EnumEntryName")
private enum class Tone(val light: Long, val dark: Long) {
    surface(0xFFFFFFFF, 0xFF1E1E1E),
    inset(0xFFF2F2F2, 0xFF2A2A2A),
    track(0xFFE6E6E6, 0xFF333333),
    ring(0xFF7CC243, 0xFFB9E063),
    primary(0xFF5B5FD6, 0xFFA5A9FF),
    onPrimary(0xFFFFFFFF, 0xFF1B1D5E),
    textPrimary(0xFF2B2B2B, 0xFFEDEDED),
    textSecondary(0xFF5F5F5F, 0xFFB0B0B0),
    textTertiary(0xFF6B6B6B, 0xFF9A9A9A),
    error(0xFFBC2F34, 0xFFFF8A8E);

    /** The launcher swaps the two by itself. */
    val color get() = ColorProvider(day = Color(light), night = Color(dark))
    val tint get() = ColorFilter.tint(color)
}

/** A tinted drawable, because rounded corners in widgets only exist from Android 12. */
private fun GlanceModifier.shape(res: Int, tone: Tone) = background(ImageProvider(res), ContentScale.FillBounds, colorFilter = tone.tint)

@Composable
private fun Words(text: String, size: Int = 14, modifier: GlanceModifier = GlanceModifier, bold: Boolean = false, strike: Boolean = false, tone: Tone = Tone.textPrimary) =
    Text(text, modifier, TextStyle(tone.color, size.sp, if (bold) FontWeight.Medium else FontWeight.Normal, textDecoration = if (strike) TextDecoration.LineThrough else TextDecoration.None), 1)

@Composable
private fun Today(moment: Moment?, now: Long) {
    val ctx = LocalContext.current
    val card = GlanceModifier.fillMaxSize().appWidgetBackground().clickable(actionStartActivity(Intent(Intent.ACTION_VIEW, Uri.parse("mypal://plan")).setPackage(ctx.packageName)))
    Box((if (Build.VERSION.SDK_INT >= 31) card.background(Tone.surface.color).cornerRadius(android.R.dimen.system_app_widget_background_radius) else card.shape(R.drawable.w_card, Tone.surface)).padding(12.dp)) {
        if (moment == null) Words("Open myPal once to fill this widget", tone = Tone.textSecondary)
        else Row(GlanceModifier.fillMaxSize()) {
            Column(GlanceModifier.width(108.dp).fillMaxHeight().padding(start = 6.dp, top = 4.dp, bottom = 2.dp)) {
                // the phone's own condensed face: widgets can't load the app's Oswald
                Text(moment.hello, style = TextStyle(Tone.textPrimary.color, 20.sp, FontWeight.Medium, fontFamily = FontFamily("sans-serif-condensed")), maxLines = 2)
                Words(moment.date, 12, tone = Tone.textSecondary)
                Spacer(GlanceModifier.defaultWeight())
                Ring(moment.done, moment.total, 48.dp)
            }
            Spacer(GlanceModifier.width(8.dp))
            Box(GlanceModifier.defaultWeight().fillMaxHeight().shape(R.drawable.w_inset, Tone.inset), Alignment.Center) { Tasks(moment, now) }
        }
    }
}

@Composable
private fun Tasks(moment: Moment, now: Long) = Column(GlanceModifier.fillMaxWidth().padding(horizontal = 12.dp)) {
    val rows = moment.rows(now)
    if (rows.isEmpty()) Words(if (moment.total == 0) "Nothing due today" else "All done for today", tone = Tone.textSecondary)
    rows.take(((LocalSize.current.height - 24.dp) / 48.dp).toInt().coerceIn(1, 3)).forEach { row ->
        val done = row.tickedAt > 0
        val said = "${row.title}, ${if (done) "done. Tap to undo" else "${row.meta}. Tap to mark done"}"
        Row(GlanceModifier.fillMaxWidth().height(48.dp).clickable(actionRunCallback<TickTask>(actionParametersOf(ID to row.id, DONE to !done))).semantics { contentDescription = said }, verticalAlignment = Alignment.CenterVertically) {
            if (done) Box(GlanceModifier.size(22.dp).shape(R.drawable.w_box, Tone.primary), Alignment.Center) { Image(ImageProvider(R.drawable.w_check), null, GlanceModifier.size(14.dp), colorFilter = Tone.onPrimary.tint) }
            else Image(ImageProvider(R.drawable.w_box_empty), null, GlanceModifier.size(22.dp), colorFilter = Tone.textTertiary.tint)
            Spacer(GlanceModifier.width(10.dp))
            Words(row.title, modifier = GlanceModifier.defaultWeight(), strike = done, tone = if (done) Tone.textSecondary else Tone.textPrimary)
            if (!done) { Spacer(GlanceModifier.width(6.dp)); Words(row.meta, 12, tone = if (row.late) Tone.error else Tone.textSecondary) }
        }
    }
}

private fun arc(ctx: Context, fraction: Float, size: Dp): Bitmap {
    val density = ctx.resources.displayMetrics.density; val px = (size.value * density).toInt(); val width = 4 * density
    return Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawArc(width / 2, width / 2, px - width / 2, px - width / 2, -90f, 360 * fraction, false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = width; strokeCap = Paint.Cap.ROUND; color = android.graphics.Color.WHITE })
    }
}

/** White pictures, tinted on screen, so they follow light and dark without being drawn again. */
@Composable
private fun Ring(done: Int, total: Int, size: Dp) {
    val ctx = LocalContext.current; val fraction = if (total == 0) 0f else (done / total.toFloat()).coerceAtMost(1f)
    Box(GlanceModifier.size(size).semantics { contentDescription = "$done of $total tasks done" }, Alignment.Center) {
        Image(ImageProvider(arc(ctx, 1f, size)), null, GlanceModifier.size(size), colorFilter = Tone.track.tint)
        if (fraction > 0) Image(ImageProvider(arc(ctx, fraction, size)), null, GlanceModifier.size(size), colorFilter = Tone.ring.tint)
        Words("$done/$total", 13, bold = true)
    }
}
