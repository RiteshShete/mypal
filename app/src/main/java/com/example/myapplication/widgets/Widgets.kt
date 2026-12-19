package com.example.myapplication.widgets

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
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
import androidx.glance.text.TextAlign
import com.example.myapplication.R
import com.example.myapplication.mood.ENERGY_LABELS
import com.example.myapplication.mood.MOOD_LABELS
import com.example.myapplication.mood.MORNING
import com.example.myapplication.mood.checkInReminderId
import com.example.myapplication.ui.theme.ThemeMode
import com.composables.icons.lucide.R as Lucide

private val WIDE = 310.dp
private val MEDIUM = 220.dp

/** Loads, draws, and loads again whenever [refreshWidgets] says something changed while Glance still has the widget open. */
abstract class DataWidget<T : Any> : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact // the real size decides the layout, so it adapts to every launcher grid
    override val previewSizeMode: PreviewSizeMode = SizeMode.Responsive(setOf(DpSize(356.dp, 170.dp)))
    protected abstract suspend fun load(ctx: Context): T
    protected abstract val sample: T
    @Composable abstract fun Content(d: T, mode: ThemeMode)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = load(context)
        provideContent {
            val change by widgetChanges.collectAsState()
            val d by produceState(first, change) { value = load(context) }
            Content(d, ThemeMode.load(context))
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) = provideContent { Content(sample, ThemeMode.System) }
}

@Composable private fun Gap(w: Dp) = Spacer(GlanceModifier.width(w))
@Composable private fun Space(h: Dp) = Spacer(GlanceModifier.height(h))

// ---------------------------------------------------------------- Today

class TodayWidget : DataWidget<TodayData>() {
    override suspend fun load(ctx: Context) = loadToday(ctx)
    override val sample = TodayData("Good morning", "Wed 16 Dec", "Wednesday 16 December",
        listOf(TaskLine("1", "Send invoice", "Overdue", true, false), TaskLine("2", "Call plumber", "5:00 PM", false, false), TaskLine("3", "Read chapter 3", "Today", false, false)), 2, 5,
        "Next: Deep work · 2:00 PM")

    @Composable
    override fun Content(d: TodayData, mode: ThemeMode) = Card(mode, { open("tasks") }, 12.dp) {
        val size = LocalSize.current; val inner = size.height - 24.dp
        val left = d.total - d.done
        val status = if (d.total == 0) "Nothing due" else if (left == 0) "All done" else "$left left"
        when {
            size.width < MEDIUM -> Column(GlanceModifier.fillMaxSize().padding(4.dp)) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(GlanceModifier.defaultWeight()) { Title("Today"); Small(status) }; Progress(d, 44.dp) }
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) { d.tasks.firstOrNull { !it.done }?.let { Words(it.title, lines = 2); Small("Next") } }
                    Gap(8.dp); Add()
                }
            }
            size.height >= 300.dp -> Column(GlanceModifier.fillMaxSize().padding(4.dp)) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(GlanceModifier.defaultWeight()) { Title(d.hello, 28); Small(d.longDay); d.rhythm?.let { Small(it) } }; Progress(d, 52.dp) }
                Space(14.dp)
                Inset(GlanceModifier.fillMaxWidth().defaultWeight()) { Tasks(d, 3, 56.dp, true, GlanceModifier.padding(horizontal = 16.dp)) }
                Space(14.dp)
                Row(GlanceModifier.fillMaxWidth()) {
                    Pill("Add task", open("addtask"), GlanceModifier.defaultWeight(), Lucide.drawable.lucide_ic_plus); Gap(8.dp)
                    Pill("All tasks", open("tasks"), GlanceModifier.defaultWeight(), look = Look.Soft)
                }
            }
            size.width >= WIDE -> Row(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.width(122.dp).fillMaxHeight().padding(start = 6.dp, top = 4.dp, bottom = 2.dp)) {
                    Title(d.hello, if (d.hello.length > 12) 18 else 20, lines = 2); Small(d.day); d.rhythm?.let { Words(it, 12, lines = 2) { c -> c.textSecondary } }
                    Spacer(GlanceModifier.defaultWeight())
                    Row { Progress(d, 48.dp); Gap(10.dp); Add() }
                }
                Gap(12.dp)
                Inset(GlanceModifier.defaultWeight().fillMaxHeight()) { Tasks(d, rows(inner), 48.dp, false, GlanceModifier.padding(horizontal = 12.dp)) }
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) { Title(d.hello); Small(d.rhythm ?: status) }
                    Progress(d, 44.dp); Gap(8.dp); Add()
                }
                Tasks(d, rows(inner - 48.dp), 48.dp, true, GlanceModifier.padding(start = 4.dp))
            }
        }
    }

    /** As many full-height rows as fit, at most three. */
    private fun rows(space: Dp) = (space / 48.dp).toInt().coerceIn(1, 3)

    @Composable
    private fun Add() = IconPill(Lucide.drawable.lucide_ic_plus, "Add task", open("addtask"))

    @Composable
    private fun Progress(d: TodayData, size: Dp) = Ring(if (d.total == 0) 0f else d.done / d.total.toFloat(), size, label = "${d.done} of ${d.total} tasks done") { Words("${d.done}/${d.total}", 13, bold = true) }

    @Composable
    private fun Tasks(d: TodayData, rows: Int, height: Dp, meta: Boolean, modifier: GlanceModifier) = Column(modifier.fillMaxWidth()) {
        if (d.tasks.isEmpty()) Words(if (d.total == 0) "Nothing due today" else "All done for today", modifier = GlanceModifier.padding(vertical = 12.dp)) { it.textSecondary }
        d.tasks.take(rows).forEach { t ->
            val said = "${t.title}, ${if (t.done) "done. Tap to undo" else "${t.meta}. Tap to mark done"}"
            Row(GlanceModifier.fillMaxWidth().height(height).clickable(tick(t.id, !t.done)).semantics { contentDescription = said }, verticalAlignment = Alignment.CenterVertically) {
                if (t.done) Box(GlanceModifier.size(22.dp).shape(R.drawable.w_box) { it.primary }, Alignment.Center) { Glyph(Lucide.drawable.lucide_ic_check, 14.dp) { it.onPrimary } }
                else Image(ImageProvider(R.drawable.w_box_empty), null, GlanceModifier.size(22.dp), colorFilter = ColorFilter.tint(tone { it.textTertiary }))
                Gap(10.dp)
                Words(t.title, modifier = GlanceModifier.defaultWeight(), strike = t.done) { if (t.done) it.textSecondary else it.textPrimary }
                if (meta && !t.done) { Gap(6.dp); Words(t.meta, 12) { if (t.late) it.error else it.textSecondary } }
            }
        }
    }
}

// ---------------------------------------------------------------- Quick capture: only opens the app

class CaptureWidget : DataWidget<Unit>() {
    override val previewSizeMode: PreviewSizeMode = SizeMode.Responsive(setOf(DpSize(356.dp, 76.dp))) // it is added one row high
    override suspend fun load(ctx: Context) = Unit
    override val sample = Unit

    private class Shortcut(val icon: Int, val label: String, val target: String)
    private val wave = Lucide.drawable.lucide_ic_audio_lines
    private val more = listOf(Shortcut(Lucide.drawable.lucide_ic_square_check, "Add task", "addtask"), Shortcut(Lucide.drawable.lucide_ic_link, "Save link", "savelink"), Shortcut(Lucide.drawable.lucide_ic_message_square, "Ask", "ask"))

    @Composable
    override fun Content(d: Unit, mode: ThemeMode) = Card(mode, { open(null) }) {
        val size = LocalSize.current
        when {
            size.height < 130.dp -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (size.width >= WIDE) Talk(GlanceModifier.defaultWeight().height(48.dp)) else IconPill(wave, "Speak", open("voice"), GlanceModifier.defaultWeight().height(48.dp))
                more.take((((size.width - 28.dp) / 56.dp).toInt() - 1).coerceAtLeast(0)).forEach { Gap(8.dp); IconPill(it.icon, it.label, open(it.target), look = Look.Tinted) }
            }
            size.width >= 280.dp -> Column(GlanceModifier.fillMaxSize()) {
                Talk(GlanceModifier.fillMaxWidth().height(60.dp)); Space(10.dp)
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    more.forEachIndexed { i, s ->
                        if (i > 0) Gap(8.dp)
                        Column(GlanceModifier.defaultWeight().fillMaxHeight().shape(R.drawable.w_tile) { it.primaryTint.bg }.clickable(open(s.target)), Alignment.CenterVertically, Alignment.CenterHorizontally) {
                            Glyph(s.icon) { it.primaryTint.fg }; Space(4.dp); Words(s.label, 13, bold = true) { it.primaryTint.fg }
                        }
                    }
                }
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    IconPill(wave, "Speak", open("voice"), GlanceModifier.defaultWeight().fillMaxHeight(), shape = R.drawable.w_tile); Gap(8.dp)
                    Tile(GlanceModifier.defaultWeight(), more[0])
                }
                Space(8.dp)
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) { Tile(GlanceModifier.defaultWeight(), more[1]); Gap(8.dp); Tile(GlanceModifier.defaultWeight(), more[2]) }
            }
        }
    }

    @Composable
    private fun Talk(m: GlanceModifier) = Row(m.shape(R.drawable.w_pill) { it.ink }.clickable(open("voice")).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Words("Tap to speak", 15, GlanceModifier.defaultWeight(), bold = true) { it.onInk }; Glyph(wave) { it.onInk }
    }

    @Composable
    private fun Tile(m: GlanceModifier, s: Shortcut) = IconPill(s.icon, s.label, open(s.target), m.fillMaxHeight(), Look.Tinted, R.drawable.w_tile)
}

// ---------------------------------------------------------------- Mood

private val FACES = listOf(R.drawable.w_mood_1, R.drawable.w_mood_2, R.drawable.w_mood_3, R.drawable.w_mood_4, R.drawable.w_mood_5)

class MoodWidget : DataWidget<MoodData>() {
    override suspend fun load(ctx: Context) = loadMood(ctx)
    override val sample = MoodData(false, MORNING, "", 0, 0, emptyList())

    @Composable
    override fun Content(d: MoodData, mode: ThemeMode) {
        val sheet = checkInReminderId(d.slot, d.date) // opens the same sheet as a check-in reminder
        Card(mode, { if (d.checkedIn) open("mood") else open("checkin", sheet) }, 10.dp) {
            val size = LocalSize.current; val narrow = size.width < 260.dp; val large = !narrow && size.height >= 300.dp
            val ask = if (d.slot == MORNING) "How are you feeling?" else "How was your day?"
            val hint = if (d.mood > 0) "Now your energy" else if (d.energy > 0) "Now your mood" else "Not checked in"
            when {
                d.checkedIn && narrow -> Column(GlanceModifier.fillMaxSize().padding(6.dp)) { DoneBadge(); Spacer(GlanceModifier.defaultWeight()); Title("Checked in"); Small(d.slotLabel()) }
                d.checkedIn -> Column(GlanceModifier.fillMaxSize().padding(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { DoneBadge(if (large) 52.dp else 44.dp); Gap(14.dp); Column { Title("Checked in", if (large) 26 else 20); Small(d.slotLabel()) } }
                    Spacer(GlanceModifier.defaultWeight())
                    if (large) { WeekBox(d, 34.dp); Spacer(GlanceModifier.defaultWeight()) }
                    Row(GlanceModifier.fillMaxWidth()) { Pill("Edit", open("checkin", sheet), GlanceModifier.defaultWeight(), look = Look.Soft); Gap(8.dp); Pill("History", open("mood"), GlanceModifier.defaultWeight(), look = Look.Soft) }
                }
                narrow -> Column(GlanceModifier.fillMaxSize().padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(ImageProvider(FACES[3]), null, GlanceModifier.size(52.dp))
                    Words(if (d.slot == MORNING) "How are you?" else ask, 15, GlanceModifier.fillMaxWidth(), bold = true, align = TextAlign.Center)
                    Spacer(GlanceModifier.defaultWeight())
                    Pill("Check in", open("checkin", sheet), GlanceModifier.fillMaxWidth())
                }
                large -> Column(GlanceModifier.fillMaxSize().padding(6.dp)) {
                    Title(ask, 26); Small(hint); Space(10.dp); Moods(d, 52.dp); Space(8.dp); Energies(d, 44.dp); Spacer(GlanceModifier.defaultWeight()); WeekBox(d, 28.dp)
                }
                size.width >= WIDE && size.height >= 165.dp -> Column(GlanceModifier.fillMaxSize()) {
                    Row(GlanceModifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Title(ask, 18, GlanceModifier.defaultWeight()); Small(hint) }
                    Moods(d, 42.dp); Spacer(GlanceModifier.defaultWeight()); Energies(d, 38.dp); Spacer(GlanceModifier.defaultWeight())
                }
                else -> Column(GlanceModifier.fillMaxSize()) { // no room for both: one question at a time
                    Column(GlanceModifier.padding(start = 6.dp, top = 4.dp)) { Title(if (d.mood == 0) ask else "And your energy?"); Small(if (d.mood == 0) "Not checked in" else "One more tap to finish") }
                    Spacer(GlanceModifier.defaultWeight())
                    if (d.mood == 0) Moods(d, 46.dp) else Energies(d, 46.dp)
                    Spacer(GlanceModifier.defaultWeight())
                }
            }
        }
    }

    @Composable
    private fun WeekBox(d: MoodData, dot: Dp) = Inset(GlanceModifier.fillMaxWidth()) {
        Column(GlanceModifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 12.dp)) { Small("Check-ins this week", GlanceModifier.padding(start = 4.dp)); Space(8.dp); Week(d.week, dot, dot > 30.dp) }
    }

    @Composable
    private fun Moods(d: MoodData, size: Dp) = Choices(MOOD_LABELS, "Mood", d.mood, size) { i ->
        Image(ImageProvider(FACES[i]), null, GlanceModifier.size(size))
        if (d.mood == i + 1) Image(ImageProvider(R.drawable.w_halo), null, GlanceModifier.size(size), colorFilter = ColorFilter.tint(tone { it.moods[i] }))
    }

    @Composable
    private fun Energies(d: MoodData, size: Dp) = Choices(ENERGY_LABELS, "Energy", d.energy, size) { i ->
        Ring((i + 1) / 5f, size - 10.dp, 5.dp) { if (d.energy == i + 1) Glyph(Lucide.drawable.lucide_ic_check, 14.dp) { it.textPrimary } }
    }

    @Composable
    private fun Choices(labels: List<String>, what: String, picked: Int, size: Dp, picture: @Composable (Int) -> Unit) = Row(GlanceModifier.fillMaxWidth()) {
        labels.forEachIndexed { i, l ->
            Column(GlanceModifier.defaultWeight().clickable(pick(what, i + 1)).semantics { contentDescription = "$what: $l" }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(GlanceModifier.size(size), Alignment.Center) { picture(i) }
                Words(l, 11, bold = picked == i + 1) { if (picked == 0 || picked == i + 1) it.textPrimary else it.textSecondary }
            }
        }
    }
}

// ---------------------------------------------------------------- Workout

class WorkoutWidget : DataWidget<WorkoutData>() {
    override suspend fun load(ctx: Context) = loadWorkout(ctx)
    override val sample = WorkoutData(WorkoutState.Idle, "Today, 6:00 PM", 40, 0, 0, null, null, false,
        listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").mapIndexed { i, n -> DayDot(n, "${14 + i}", when (i) { 0 -> Dot.Kept; 2 -> Dot.Today; 4 -> Dot.Planned; else -> Dot.Plain }, if (i == 0) 38 else null) }, "1 of 3 planned days done")

    @Composable
    override fun Content(d: WorkoutData, mode: ThemeMode) = Card(mode, { open("workouts") }) {
        val size = LocalSize.current
        val running = d.state == WorkoutState.Running; val idle = d.state == WorkoutState.Idle
        when {
            size.width >= 280.dp && size.height >= 240.dp -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (d.state == WorkoutState.Done) { DoneBadge(48.dp); Gap(14.dp) }
                    if (running) Column(GlanceModifier.defaultWeight()) { Small(if (d.pausedAt > 0) "Paused" else "Workout"); Timer(d.startedAt, d.pausedAt, 30f) } else Title(heading(d), 26, GlanceModifier.defaultWeight())
                    if (!running) Column(horizontalAlignment = Alignment.End) { Detail(d) }
                }
                Spacer(GlanceModifier.defaultWeight())
                Week(d.week, 36.dp, true, true)
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth().shape(R.drawable.w_strip) { it.warningTint.bg }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(Lucide.drawable.lucide_ic_trophy, 20.dp) { it.warningTint.fg }; Gap(10.dp); Words(d.summary, bold = true) { it.warningTint.fg }
                }
                Spacer(GlanceModifier.defaultWeight())
                Row(GlanceModifier.fillMaxWidth()) {
                    if (idle) { Start(GlanceModifier.defaultWeight()); Gap(8.dp); Pill("Skip today", workout("skip"), GlanceModifier.width(112.dp), look = Look.Soft) }
                    else if (running) { Complete(GlanceModifier.defaultWeight()); Gap(8.dp); Pill("Cancel", workout("cancel"), GlanceModifier.width(96.dp), look = Look.Soft) }
                    else { Details(d, GlanceModifier.defaultWeight()); if (d.canUndo) { Gap(8.dp); Undo(GlanceModifier.defaultWeight()) } }
                }
            }
            size.width >= WIDE -> Row(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.width(126.dp).fillMaxHeight()) { Compact(d) }
                Gap(12.dp)
                Inset(GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Column(GlanceModifier.fillMaxWidth().padding(horizontal = 10.dp)) { Week(d.week, 24.dp, false); Space(10.dp); Small(d.summary, GlanceModifier.padding(start = 2.dp)) }
                }
            }
            size.width >= MEDIUM -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) { if (running) { Small(if (d.pausedAt > 0) "Paused" else "Workout"); Timer(d.startedAt, d.pausedAt, 24f) } else { Title(heading(d)); Detail(d) } }
                    when {
                        running -> { Cancel(); Gap(6.dp); Pill("Complete", workout("complete"), GlanceModifier.width(90.dp)) }
                        idle -> Start(GlanceModifier.width(92.dp))
                        d.canUndo -> Undo(GlanceModifier.width(80.dp))
                        d.state == WorkoutState.Done -> DoneBadge()
                    }
                }
                Spacer(GlanceModifier.defaultWeight())
                Week(d.week, 30.dp, true)
            }
            else -> Column(GlanceModifier.fillMaxSize()) { Compact(d) }
        }
    }

    private fun heading(d: WorkoutData) = when (d.state) { WorkoutState.Done -> "Workout done"; WorkoutState.Partial -> "Partly done"; WorkoutState.Skipped -> "Skipped today"; else -> "Workout" }

    @Composable
    private fun Detail(d: WorkoutData) {
        if (d.state == WorkoutState.Idle) { Small(d.plan); d.usual?.let { Small("Usually $it min") } } else Small(d.minutes?.let { "$it min today" } ?: "Today")
    }

    /** Facts or timer above one full-width button: the small widget, and the left side of the wide one. */
    @Composable
    private fun ColumnScope.Compact(d: WorkoutData) {
        if (d.state == WorkoutState.Running) Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(GlanceModifier.defaultWeight()) { Small(if (d.pausedAt > 0) "Paused" else "Workout"); Timer(d.startedAt, d.pausedAt, 24f) }; Cancel() }
        else { Title(heading(d)); Detail(d) }
        Spacer(GlanceModifier.defaultWeight())
        when {
            d.state == WorkoutState.Idle -> Start(GlanceModifier.fillMaxWidth())
            d.state == WorkoutState.Running -> Complete(GlanceModifier.fillMaxWidth())
            d.canUndo -> Undo(GlanceModifier.fillMaxWidth())
            else -> Details(d, GlanceModifier.fillMaxWidth())
        }
    }

    @Composable private fun Start(m: GlanceModifier) = Pill("Start", workout("start"), m, Lucide.drawable.lucide_ic_play)
    @Composable private fun Complete(m: GlanceModifier) = Pill("Complete", workout("complete"), m, Lucide.drawable.lucide_ic_check)
    @Composable private fun Cancel() = IconPill(Lucide.drawable.lucide_ic_x, "Cancel timer", workout("cancel"), look = Look.Soft)
    @Composable private fun Undo(m: GlanceModifier) = Pill("Undo", workout("undo"), m, look = Look.Soft)
    @Composable private fun Details(d: WorkoutData, m: GlanceModifier) = Pill("Details", open("workoutlog", d.sessionId), m, look = Look.Soft)

    /** Counts by itself on the home screen: the launcher draws it, so the app does no work while it runs. Paused, it shows the time it stopped at. */
    @Composable
    private fun Timer(startedAt: Long, pausedAt: Long, size: Float) {
        val ctx = LocalContext.current; val mode = LocalMode.current
        val day = mode.colors(false).textPrimary.toArgb(); val night = mode.colors(true).textPrimary.toArgb()
        AndroidRemoteViews(RemoteViews(ctx.packageName, R.layout.widget_timer).apply {
            setChronometer(R.id.timer, SystemClock.elapsedRealtime() - ((if (pausedAt > 0) pausedAt else System.currentTimeMillis()) - startedAt), null, pausedAt == 0L)
            setTextViewTextSize(R.id.timer, TypedValue.COMPLEX_UNIT_SP, size)
            if (Build.VERSION.SDK_INT >= 31) setColorInt(R.id.timer, "setTextColor", day, night)
            else setTextColor(R.id.timer, if (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES) night else day)
        })
    }
}

// ---------------------------------------------------------------- receivers, named in the manifest

abstract class LiveWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) { super.onEnabled(context); scheduleWidgetClock(context, false) }
}
class TodayWidgetReceiver : LiveWidgetReceiver() { override val glanceAppWidget = TodayWidget() }
class MoodWidgetReceiver : LiveWidgetReceiver() { override val glanceAppWidget = MoodWidget() }
class WorkoutWidgetReceiver : LiveWidgetReceiver() { override val glanceAppWidget = WorkoutWidget() }
class CaptureWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget = CaptureWidget() }
