package com.example.myapplication.widgets

import android.content.Context
import com.example.myapplication.data.ActivitySessionEntity
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.rhythm.dayBounds
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.greeting
import com.example.myapplication.mood.MORNING
import com.example.myapplication.mood.SLOTS
import com.example.myapplication.mood.dayProgress
import com.example.myapplication.mood.minuteOfDay
import com.example.myapplication.mood.slotNow
import com.example.myapplication.profile.Prefs
import com.example.myapplication.timeLabel
import com.example.myapplication.todo.forToday
import com.example.myapplication.todo.isOverdue
import com.example.myapplication.workout.DayState
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_PARTIAL
import com.example.myapplication.workout.isoDow
import com.example.myapplication.workout.median
import com.example.myapplication.workout.weekDays
import java.text.SimpleDateFormat
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

const val TICK_KEEP_MS = 2 * 60_000L // a ticked task stays in place this long, so a wrong tap can be undone
private const val LONGEST_WORKOUT_MS = 6L * 60 * 60 * 1000 // past this the timer was forgotten, so its length means nothing
private val CHANGE_HOURS = listOf(12, 15, 17) // afternoon greeting, evening check-in, evening greeting

// ---------------------------------------------------------------- pure logic

fun justTicked(t: TodoEntity, now: Long) = t.completedAt?.let { now - it in 0 until TICK_KEEP_MS } ?: false

/** Today's tasks in order, with those ticked a moment ago still in their place. */
fun widgetTasks(all: List<TodoEntity>, now: Long): List<TodoEntity> {
    val recent = all.filter { justTicked(it, now) }.associateBy { it.id }
    return forToday(all.map { if (it.id in recent) it.copy(completedAt = null) else it }, now).map { recent[it.id] ?: it }
}

/** When the widgets next need redrawing without anybody touching anything. */
fun nextWidgetChange(now: Long, ticked: Boolean, zone: TimeZone = TimeZone.getDefault()): Long {
    fun at(days: Int, hour: Int) = GregorianCalendar(zone).apply { timeInMillis = now; add(5, days); set(11, hour); set(12, 0); set(13, 0); set(14, 0) }.timeInMillis
    val next = CHANGE_HOURS.map { at(0, it) }.firstOrNull { it > now } ?: at(1, 0)
    return if (ticked) minOf(next, now + TICK_KEEP_MS) else next
}

/** The start of the workout being timed, or null: never started, already logged some other way, or forgotten since another day. */
fun runningSince(started: Long, sessions: List<WorkoutSessionEntity>, now: Long, zone: TimeZone = TimeZone.getDefault()): Long? = started.takeIf {
    it > 0 && sessions.none { s -> s.date == isoDay(it, zone) && s.loggedAt >= it } && (isoDay(it, zone) == isoDay(now, zone) || now - it <= LONGEST_WORKOUT_MS)
}

fun workoutMinutes(started: Long, now: Long): Int? = (now - started).takeIf { it in 0..LONGEST_WORKOUT_MS }?.let { (it / 60_000).toInt().coerceAtLeast(1) }

/** Typical length of the last few workouts that have one, or null. */
fun usualMinutes(sessions: List<WorkoutSessionEntity>): Int? =
    sessions.filter { it.status == STATUS_DONE }.mapNotNull { it.durationMin }.take(8).takeIf { it.isNotEmpty() }?.let(::median)

// ---------------------------------------------------------------- what each widget shows

class TaskLine(val id: String, val title: String, val meta: String, val late: Boolean, val done: Boolean)
/** [rhythm]: the Life Rhythm line, what's on now or next today, or null. */
class TodayData(val hello: String, val day: String, val longDay: String, val tasks: List<TaskLine>, val done: Int, val total: Int, val rhythm: String? = null)

/**
 * What's on in Life Rhythm: the activity being recorded, else today's plan under way or coming next, with the minute the line goes stale.
 * Plans already started (done or not) are passed over, so a finished one never shows as "next".
 */
fun rhythmLine(blocks: List<TimeBlockEntity>, open: ActivitySessionEntity?, started: Set<String>, nowMin: Int): Pair<String?, Int?> {
    if (open != null) return (if (open.pausedAt != null) "Paused: ${open.title}" else "Now: ${open.title} · since ${timeLabel(minuteOfDay(open.startAt))}") to null
    val b = blocks.filter { !it.skipped && it.id !in started && it.endMin > nowMin }.minByOrNull { it.startMin } ?: return null to null
    return if (b.startMin <= nowMin) "Planned now: ${b.title} · until ${timeLabel(b.endMin % (24 * 60))}" to b.endMin else "Next: ${b.title} · ${timeLabel(b.startMin)}" to b.startMin
}

suspend fun loadToday(ctx: Context): TodayData {
    val now = System.currentTimeMillis(); val today = isoDay(now); val db = AppDatabase.get(ctx)
    val all = db.todos().all()
    val rhythm = rhythmLine(db.rhythm().blocksBetween(today, com.example.myapplication.dashboard.plusDays(today, 1)), db.rhythm().open().maxByOrNull { it.startAt },
        db.rhythm().sessionsBetween(dayBounds(today).first, now + 1).mapNotNull { it.blockId }.toSet(), minuteOfDay(now)).first
    val done = dayProgress(all, today, today).done.size
    fun day(pattern: String) = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(now))
    return TodayData(greeting(now), day("EEE d MMM"), day("EEEE d MMMM"), widgetTasks(all, now).take(3).map { t ->
        val late = isOverdue(t, now)
        TaskLine(t.id, t.title, if (late) "Overdue" else if (t.dueHasTime && t.dueAt != null && isoDay(t.dueAt) == today) timeLabel(minuteOfDay(t.dueAt)) else "Today", late, t.completedAt != null)
    }, done, done + forToday(all, now).size, rhythm)
}

/** When the Life Rhythm line changes by itself (a plan starts or ends), so the widget clock can wake then and not before. */
suspend fun nextRhythmChange(ctx: Context, now: Long): Long? {
    val today = isoDay(now); val dao = AppDatabase.get(ctx).rhythm()
    val min = rhythmLine(dao.blocksBetween(today, com.example.myapplication.dashboard.plusDays(today, 1)), dao.open().maxByOrNull { it.startAt },
        dao.sessionsBetween(dayBounds(today).first, now + 1).mapNotNull { it.blockId }.toSet(), minuteOfDay(now)).second ?: return null
    return dayBounds(today).first + min * 60_000L // shortcut: off by an hour on a DST-change day, which only redraws early or late once
}

enum class Dot { Kept, Today, Planned, Plain }
class DayDot(val name: String, val number: String, val dot: Dot, val minutes: Int? = null)

private fun dayName(iso: String) = SimpleDateFormat("EEE", Locale.getDefault()).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)!!)
private fun dayNumber(iso: String) = iso.takeLast(2).trimStart('0')

/** Only whether you checked in, never what you answered: the home screen is visible to others. [mood] and [energy] are half-finished taps, 0 = none. */
class MoodData(val checkedIn: Boolean, val slot: String, val date: String, val mood: Int, val energy: Int, val week: List<DayDot>)

suspend fun loadMood(ctx: Context): MoodData {
    val now = System.currentTimeMillis(); val today = isoDay(now); val slot = slotNow(now); val dao = AppDatabase.get(ctx).moods()
    val days = SLOTS.associateWith { dao.dates(it).toSet() }
    val (mood, energy) = Prefs.pendingMood(ctx, slot, today)
    return MoodData(today in days.getValue(slot), slot, today, mood, energy, weekDays(emptyList(), emptyList(), now).map { (d, _) ->
        DayDot(dayName(d), dayNumber(d), if (days.values.any { d in it }) Dot.Kept else if (d == today) Dot.Today else Dot.Plain)
    })
}

fun MoodData.slotLabel() = if (slot == MORNING) "This morning" else "This evening"

enum class WorkoutState { Idle, Running, Done, Partial, Skipped }
class WorkoutData(val state: WorkoutState, val plan: String, val usual: Int?, val startedAt: Long, val pausedAt: Long, val minutes: Int?, val sessionId: String?, val canUndo: Boolean, val week: List<DayDot>, val summary: String)

suspend fun loadWorkout(ctx: Context): WorkoutData {
    val now = System.currentTimeMillis(); val today = isoDay(now); val dao = AppDatabase.get(ctx).workouts()
    val sessions = dao.sessions(); val slots = if (Prefs.workoutOn(ctx)) dao.slots() else emptyList()
    val running = runningSince(Prefs.workoutStartedAt(ctx), sessions, now)
    val mine = sessions.filter { it.date == today }
    val shown = mine.firstOrNull { it.status == STATUS_DONE } ?: mine.firstOrNull { it.status == STATUS_PARTIAL } ?: mine.firstOrNull()
    val week = weekDays(slots, sessions, now)
    val planned = slots.map { it.dayOfWeek }.toSet(); val done = week.withIndex().filter { it.value.second == DayState.Done }
    return WorkoutData(
        state = when { running != null -> WorkoutState.Running; shown == null -> WorkoutState.Idle; shown.status == STATUS_DONE -> WorkoutState.Done; shown.status == STATUS_PARTIAL -> WorkoutState.Partial; else -> WorkoutState.Skipped },
        plan = slots.firstOrNull { it.dayOfWeek == isoDow(GregorianCalendar()) }?.let { "Today, ${timeLabel(it.minutes)}" } ?: "Nothing planned",
        usual = usualMinutes(sessions), startedAt = running ?: 0, pausedAt = if (running != null) Prefs.workoutPausedAt(ctx) else 0, minutes = shown?.durationMin, sessionId = shown?.id,
        canUndo = shown != null && shown.id == Prefs.widgetSession(ctx), // only what the widget itself logged: anything else may hold notes
        week = week.map { (d, s) ->
            DayDot(dayName(d), dayNumber(d), when { s == DayState.Done -> Dot.Kept; d == today -> Dot.Today; s == DayState.Planned || s == DayState.NotLogged -> Dot.Planned; else -> Dot.Plain },
                sessions.firstOrNull { it.date == d && it.status == STATUS_DONE && it.durationMin != null }?.durationMin)
        },
        summary = if (planned.isEmpty()) "${done.size} done this week" else "${done.count { it.index + 1 in planned }} of ${planned.size} planned days done")
}
