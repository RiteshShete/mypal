package com.example.myapplication.rhythm

import android.content.Context
import com.example.myapplication.data.ActivitySessionEntity
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.ExperienceRating
import com.example.myapplication.data.RhythmDao
import com.example.myapplication.data.RoutineEntity
import com.example.myapplication.data.RoutineExperimentEntity
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.mood.minuteOfDay
import com.example.myapplication.profile.Prefs
import com.example.myapplication.widgets.refreshWidgets
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_PARTIAL
import kotlinx.coroutines.sync.withLock
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.UUID

const val CAT_TASK = "task"
const val CAT_WORKOUT = "workout"
const val CAT_EVENT = "event"
const val CAT_LEARNING = "learning"
const val CAT_PERSONAL = "personal"
const val CAT_REST = "rest"
const val CAT_UNSTRUCTURED = "unstructured"
const val CAT_FOCUS = "focus"
const val CAT_OTHER = "other"
val CATEGORIES = listOf(CAT_FOCUS, CAT_TASK, CAT_LEARNING, CAT_WORKOUT, CAT_EVENT, CAT_PERSONAL, CAT_REST, CAT_UNSTRUCTURED, CAT_OTHER)
fun categoryLabel(c: String) = when (c) { CAT_UNSTRUCTURED -> "Unstructured"; else -> c.replaceFirstChar { it.uppercase() } }

const val LINK_TODO = "todo"
const val LINK_WORKOUT = "workout_session"
const val LINK_EVENT = "event"
const val LINK_LEARNING = "learning_task"
const val LINK_RESOURCE = "resource"

const val OUTCOME_DONE = "done"
const val OUTCOME_PARTIAL = "partial"
const val OUTCOME_STOPPED = "stopped"

private const val DAY_MIN = 24 * 60

// ---------------------------------------------------------------- pure rules (unit-tested)

enum class SessionState { Running, Paused, Ended }

fun stateOf(s: ActivitySessionEntity) = when { s.endAt != null -> SessionState.Ended; s.pausedAt != null -> SessionState.Paused; else -> SessionState.Running }

/** Time actually spent, pauses taken out. An open session counts up to [now]; a paused one stands still. */
fun activeMs(s: ActivitySessionEntity, now: Long): Long = ((s.endAt ?: s.pausedAt ?: now) - s.startAt - s.pausedMs).coerceAtLeast(0)

/** [start, end) of a local day. Not always 24 hours: a daylight-saving day has 23 or 25. */
fun dayBounds(dateIso: String, zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
    val (y, m, d) = dateIso.split('-').map { it.toInt() }
    val c = GregorianCalendar(zone).apply { clear(); set(y, m - 1, d) }
    val start = c.timeInMillis; c.add(5, 1)
    return start to c.timeInMillis
}

/** Finished pauses as (start, end), oldest first. */
fun pausesOf(s: ActivitySessionEntity): List<Pair<Long, Long>> = s.pauses.split(',').mapNotNull { p ->
    val ab = p.split('-'); val a = ab.getOrNull(0)?.toLongOrNull(); val b = ab.getOrNull(1)?.toLongOrNull()
    if (ab.size == 2 && a != null && b != null && b > a) a to b else null
}
private fun pausesText(list: List<Pair<Long, Long>>) = list.filter { it.second > it.first }.joinToString(",") { "${it.first}-${it.second}" }
/** Paused time not in the list: sessions paused before each pause was kept (version 17). */
private fun unlistedPauseMs(s: ActivitySessionEntity) = (s.pausedMs - pausesOf(s).sumOf { it.second - it.first }).coerceAtLeast(0)

/** The part of [s] that falls on the day [from, to), for an activity that crosses midnight. Each pause counts on the day it happened. */
fun activeMsWithin(s: ActivitySessionEntity, from: Long, to: Long, now: Long): Long {
    val end = s.endAt ?: s.pausedAt ?: now
    val span = end - s.startAt
    if (span <= 0) return 0
    fun inside(a: Long, b: Long) = (minOf(b, to) - maxOf(a, from)).coerceAtLeast(0)
    val here = inside(s.startAt, end)
    return (here - pausesOf(s).sumOf { inside(it.first, it.second) } - unlistedPauseMs(s) * here / span).coerceAtLeast(0) // old pauses: spread evenly
}

/** A block's planned length, and the time its sessions actually took. */
fun plannedMs(b: TimeBlockEntity) = (b.endMin - b.startMin) * 60_000L
fun actualMs(sessions: List<ActivitySessionEntity>, now: Long) = sessions.sumOf { activeMs(it, now) }

/** Problems with a block as entered, or null. Times are minutes after midnight on [TimeBlockEntity.date]; an end past 1440 is the next morning. */
fun blockProblem(title: String, startMin: Int, endMin: Int): String? = when {
    title.isBlank() -> "Give it a name"
    startMin !in 0 until DAY_MIN -> "Pick a start time"
    endMin <= startMin -> "The end must be after the start"
    endMin - startMin > DAY_MIN -> "A block can last 24 hours at most"
    else -> null
}

/** An end time picked on a clock: at or before the start means the next morning. */
fun endAfter(startMin: Int, picked: Int) = if (picked <= startMin) picked + DAY_MIN else picked

/** Starting [new] interrupts whatever is running: those are paused, never ended. Returns every row to write. */
fun startRows(open: List<ActivitySessionEntity>, new: ActivitySessionEntity, now: Long): List<ActivitySessionEntity> =
    open.filter { it.id != new.id && stateOf(it) == SessionState.Running }.map { it.copy(pausedAt = now, updatedAt = now) } + new

fun pauseRow(s: ActivitySessionEntity, now: Long) = if (stateOf(s) == SessionState.Running) s.copy(pausedAt = now, updatedAt = now) else null

/** Resuming one also pauses anything else that is running: one activity has your attention at a time. */
fun resumeRows(open: List<ActivitySessionEntity>, s: ActivitySessionEntity, now: Long): List<ActivitySessionEntity> {
    val p = s.pausedAt ?: return emptyList()
    return open.filter { it.id != s.id && stateOf(it) == SessionState.Running }.map { it.copy(pausedAt = now, updatedAt = now) } +
        s.copy(pausedAt = null, pausedMs = s.pausedMs + (now - p).coerceAtLeast(0), pauses = pausesText(pausesOf(s) + (p to now)), updatedAt = now)
}

/** Ending folds a pause that is still going into the paused total, so the length is right. Only ever called by the user. */
fun completeRow(s: ActivitySessionEntity, now: Long, outcome: String, rating: ExperienceRating?): ActivitySessionEntity? {
    if (s.endAt != null) return null
    val paused = s.pausedMs + (s.pausedAt?.let { now - it } ?: 0L).coerceAtLeast(0)
    return s.copy(endAt = now, pausedAt = null, pausedMs = paused, pauses = pausesText(pausesOf(s) + listOfNotNull(s.pausedAt?.let { it to now })),
        outcome = outcome, rating = rating ?: s.rating, updatedAt = now)
}

/**
 * New actual times for a session, or an error. The paused total is kept but never more than the new span, and an ongoing
 * pause is moved inside it. [end] null keeps the session open.
 */
fun editTimes(s: ActivitySessionEntity, start: Long, end: Long?, now: Long): Result<ActivitySessionEntity> {
    if (start > now) return Result.failure(IllegalArgumentException("The start can't be in the future"))
    if (end != null && end <= start) return Result.failure(IllegalArgumentException("The end must be after the start"))
    if (end != null && end > now) return Result.failure(IllegalArgumentException("The end can't be in the future"))
    val pausedAt = if (end == null) s.pausedAt?.coerceIn(start, now) else null
    val upTo = end ?: pausedAt ?: now
    // pauses outside the new times are cut off; a pause still going ends with the session
    val kept = (pausesOf(s) + listOfNotNull(s.pausedAt?.takeIf { end != null }?.let { it to end!! }))
        .map { (a, b) -> maxOf(a, start) to minOf(b, upTo) }.filter { it.second > it.first }
    val paused = (kept.sumOf { it.second - it.first } + unlistedPauseMs(s)).coerceIn(0, upTo - start)
    return Result.success(s.copy(startAt = start, endAt = end, pausedAt = pausedAt, pausedMs = paused, pauses = pausesText(kept), updatedAt = now))
}

fun newSession(title: String, category: String, now: Long, blockId: String? = null, linkType: String? = null, linkId: String? = null, linkTitle: String? = null,
               start: Long = now, end: Long? = null, outcome: String? = null) =
    ActivitySessionEntity(UUID.randomUUID().toString(), blockId, start, end, null, 0, title.trim().take(200), category, linkType, linkId, linkTitle, outcome, null, now, now)

// ---------------------------------------------------------------- storage (thin: the rules above decide)

suspend fun RhythmDao.start(new: ActivitySessionEntity, now: Long) = startRows(open(), new, now).forEach { upsertSession(it) }
suspend fun RhythmDao.pause(id: String, now: Long) = session(id)?.let { pauseRow(it, now) }?.let { upsertSession(it) }
suspend fun RhythmDao.resume(id: String, now: Long) = session(id)?.let { s -> resumeRows(open(), s, now).forEach { upsertSession(it) } }

// ---------------------------------------------------------------- actions with their side effects, for the screens

suspend fun saveBlock(ctx: Context, b: TimeBlockEntity): String? {
    blockProblem(b.title, b.startMin, b.endMin)?.let { return it }
    AppDatabase.get(ctx).rhythm().upsertBlock(b.copy(title = b.title.trim().take(200), updatedAt = System.currentTimeMillis())); refreshWidgets(ctx); return null
}

/** The plan goes; what was done in it stays (its sessions keep their own title and category). A routine's block is kept as skipped, so it isn't made again. */
suspend fun deleteBlock(ctx: Context, id: String) {
    val dao = AppDatabase.get(ctx).rhythm(); val b = dao.block(id) ?: return
    if (b.routineId != null) dao.upsertBlock(b.copy(skipped = true, updatedAt = System.currentTimeMillis())) else dao.deleteBlock(id)
}

/**
 * Starts an activity, pausing whatever else runs. A workout also starts the workout timer the widget and notification show,
 * and a learning task is marked as started, as their own Start buttons do.
 */
suspend fun startActivity(ctx: Context, s: ActivitySessionEntity) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    db.rhythm().start(s, now)
    if (s.category == CAT_WORKOUT) com.example.myapplication.workout.startWorkout(ctx, now)
    syncWorkoutTimer(ctx, now)
    if (s.linkType == LINK_LEARNING) s.linkId?.let { db.learning().get(it) }?.takeIf { it.status == "planned" }?.let { com.example.myapplication.learning.startTask(ctx, it) }
    refreshWidgets(ctx)
}

/**
 * Ends a session with the user's own verdict. Nothing linked changes unless [markLinked]: then a task is ticked, and a workout is logged
 * with the active time (pauses left out) and linked to this session. A workout that is not logged stops the workout timer.
 */
suspend fun completeActivity(ctx: Context, id: String, outcome: String, rating: ExperienceRating?, markLinked: Boolean) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    var s = db.rhythm().session(id)?.let { completeRow(it, now, outcome, rating) } ?: return
    if (markLinked && outcome != OUTCOME_STOPPED) when {
        s.linkType == LINK_TODO && outcome == OUTCOME_DONE -> s.linkId?.let { com.example.myapplication.todo.setTodoDone(ctx, it, true) }
        s.category == CAT_WORKOUT && s.linkType != LINK_WORKOUT -> {
            val w = WorkoutSessionEntity(UUID.randomUUID().toString(), isoDay(s.startAt), if (outcome == OUTCOME_DONE) STATUS_DONE else STATUS_PARTIAL, null,
                (activeMs(s, now) / 60_000).toInt().coerceAtLeast(1), minuteOfDay(s.startAt), null, now, rating)
            com.example.myapplication.workout.saveSession(ctx, w)
            s = s.copy(linkType = LINK_WORKOUT, linkId = w.id, linkTitle = "Workout")
        }
    }
    db.rhythm().upsertSession(s)
    if (s.category == CAT_WORKOUT && s.linkType != LINK_WORKOUT && Prefs.workoutStartedAt(ctx) >= s.startAt) Prefs.setWorkoutStartedAt(ctx, 0)
    refreshWidgets(ctx)
}

/** Keeps only 1..5 answers and a short note; null when nothing is left, so "not rated" stays distinguishable. Older answers are kept. */
fun cleanRating(r: ExperienceRating?): ExperienceRating? = r?.let {
    fun ok(v: Int?) = v?.takeIf { n -> n in 1..5 }
    ExperienceRating(ok(it.presence), ok(it.clarity), ok(it.fulfilment), it.ratingNote?.trim()?.take(500)?.ifBlank { null }, ok(it.enjoyment), ok(it.energyAfter))
}?.takeIf { it != ExperienceRating() }

/** Rates (or re-rates) a session any time after it ends. A workout log made from it carries the same rating. */
suspend fun rateActivity(ctx: Context, id: String, rating: ExperienceRating?) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis(); val r = cleanRating(rating)
    val s = db.rhythm().session(id)?.takeIf { it.endAt != null } ?: return
    db.rhythm().upsertSession(s.copy(rating = r, updatedAt = now))
    if (s.linkType == LINK_WORKOUT) s.linkId?.let { w -> db.workouts().session(w)?.let { db.workouts().upsertSession(it.copy(rating = r)) } }
}

suspend fun pauseActivity(ctx: Context, id: String) { val now = System.currentTimeMillis(); AppDatabase.get(ctx).rhythm().pause(id, now); syncWorkoutTimer(ctx, now); refreshWidgets(ctx) }
suspend fun resumeActivity(ctx: Context, id: String) { val now = System.currentTimeMillis(); AppDatabase.get(ctx).rhythm().resume(id, now); syncWorkoutTimer(ctx, now); refreshWidgets(ctx) }

/**
 * The workout timer the widget and notification show follows an open workout activity: it stops while that is paused, and on resume its start
 * moves forward by the pause, so it always shows active time.
 */
private suspend fun syncWorkoutTimer(ctx: Context, now: Long) {
    val started = Prefs.workoutStartedAt(ctx); if (started == 0L) return
    val w = AppDatabase.get(ctx).rhythm().open().firstOrNull { it.category == CAT_WORKOUT } ?: return
    val pausedAt = Prefs.workoutPausedAt(ctx)
    when {
        w.pausedAt != null && pausedAt == 0L -> Prefs.setWorkoutPausedAt(ctx, w.pausedAt)
        w.pausedAt == null && pausedAt != 0L -> Prefs.setWorkoutStartedAt(ctx, started + (now - pausedAt).coerceAtLeast(0)) // also ends the pause
        else -> return
    }
    refreshWidgets(ctx)
}

/** Something done without pressing Start. Never pauses anything: it is in the past. */
suspend fun recordActivity(ctx: Context, s: ActivitySessionEntity): String? {
    val end = s.endAt ?: return "Pick an end time"
    if (end <= s.startAt) return "The end must be after the start"
    if (end > System.currentTimeMillis()) return "The end can't be in the future"
    AppDatabase.get(ctx).rhythm().upsertSession(s); return null
}

suspend fun editActivityTimes(ctx: Context, id: String, start: Long, end: Long?): String? {
    val dao = AppDatabase.get(ctx).rhythm()
    val s = dao.session(id) ?: return "It was deleted"
    return editTimes(s, start, end, System.currentTimeMillis()).fold({ dao.upsertSession(it); null }, { it.message })
}

suspend fun deleteActivity(ctx: Context, id: String) = AppDatabase.get(ctx).rhythm().deleteSession(id)

// ---------------------------------------------------------------- what the day already holds, read from its own tables

/** Something on the day that lives elsewhere: shown on the timeline, never copied. [endMin] null = a moment, not a span. */
data class SourceItem(val linkType: String, val linkId: String, val title: String, val category: String, val startMin: Int, val endMin: Int?)

/**
 * Timed tasks, timed events and the workout for [date], in local minutes. Anything a block of that day is already attached to is left out,
 * so nothing shows twice. A planned workout disappears once one is logged that day; a logged one with a time is shown instead.
 */
fun sourceItems(date: String, blocks: List<TimeBlockEntity>, todos: List<com.example.myapplication.data.TodoEntity>, events: List<com.example.myapplication.data.EventEntity>,
                slots: List<com.example.myapplication.data.WorkoutSlotEntity>, workouts: List<WorkoutSessionEntity>, workoutOn: Boolean, zone: TimeZone = TimeZone.getDefault()): List<SourceItem> {
    val taken = blocks.mapNotNull { it.linkId }.toSet()
    val out = mutableListOf<SourceItem>()
    todos.filter { it.completedAt == null && it.dueHasTime && it.dueAt != null && isoDay(it.dueAt, zone) == date && it.id !in taken }
        .forEach { out += SourceItem(LINK_TODO, it.id, it.title, CAT_TASK, minuteOfDay(it.dueAt!!, zone), null) }
    events.filter { it.startTime != null && it.statusFlag != "cancelled" && it.attendance != "not_attending" && it.resourceId !in taken }.forEach { e ->
        val start = com.example.myapplication.reminders.anchorFor(com.example.myapplication.reminders.KIND_EVENT_START, e, zone) ?: return@forEach
        if (isoDay(start, zone) != date) return@forEach
        val end = e.endTime?.let { com.example.myapplication.reminders.anchorMillis(e.endDate ?: e.startDate!!, it, com.example.myapplication.events.eventZone(e) ?: zone) }
            ?.takeIf { it > start && isoDay(it, zone) == date }
        out += SourceItem(LINK_EVENT, e.resourceId, e.name ?: "Event", CAT_EVENT, minuteOfDay(start, zone), end?.let { minuteOfDay(it, zone) })
    }
    val logged = workouts.filter { it.date == date }
    logged.filter { it.timeMinutes != null && it.id !in taken }.forEach { w ->
        out += SourceItem(LINK_WORKOUT, w.id, "Workout · " + com.example.myapplication.workout.statusLabel(w.status).lowercase(), CAT_WORKOUT, w.timeMinutes!!,
            w.durationMin?.let { (w.timeMinutes + it).coerceAtMost(DAY_MIN) })
    }
    if (workoutOn && logged.isEmpty() && blocks.none { it.category == CAT_WORKOUT }) {
        val dow = com.example.myapplication.dashboard.isoDowOf(date)
        slots.firstOrNull { it.dayOfWeek == dow }?.let { out += SourceItem(CAT_WORKOUT, "slot:$dow", "Workout", CAT_WORKOUT, it.minutes, null) }
    }
    return out.sortedBy { it.startMin }
}

/** "45 min", "1 h", "1 h 20 min". */
fun durationText(ms: Long): String { val m = (ms / 60_000).toInt(); return when { m < 60 -> "$m min"; m % 60 == 0 -> "${m / 60} h"; else -> "${m / 60} h ${m % 60} min" } }

// ---------------------------------------------------------------- routines, experiments, reflections, weeks

const val X_RUNNING = "running"
const val X_KEPT = "kept"
const val X_DROPPED = "dropped"

private fun dowBit(date: String) = 1 shl (com.example.myapplication.dashboard.isoDowOf(date) - 1)
private fun datesFrom(from: String, to: String) = generateSequence(from) { com.example.myapplication.dashboard.plusDays(it, 1) }.takeWhile { it <= to }

/**
 * Blocks [date] needs from routines that run that weekday and have not made one there yet (a skipped one counts as made).
 * Never a day before the routine existed.
 */
fun routineBlocks(date: String, routines: List<RoutineEntity>, made: Set<String>, now: Long, zone: TimeZone = TimeZone.getDefault()): List<TimeBlockEntity> {
    return routines.filter { it.active && it.daysMask and dowBit(date) != 0 && it.id !in made && isoDay(it.createdAt, zone) <= date }.map {
        TimeBlockEntity(UUID.randomUUID().toString(), date, it.startMin, it.endMin, it.title, it.category, it.linkType, it.linkId, it.linkTitle, it.id, null, now, now)
    }
}

/** Of the days a routine was due between [from] and [to], how many had a session in one of its blocks. */
fun followedDays(daysMask: Int, sessionDays: Set<String>, from: String, to: String): Pair<Int, Int> {
    val due = datesFrom(from, to).filter { daysMask and dowBit(it) != 0 }.toList()
    return due.count { it in sessionDays } to due.size
}

private fun avgFulfilment(s: List<ActivitySessionEntity>) = s.mapNotNull { it.rating?.fulfilment }.takeIf { it.size >= 2 }?.average()

/** How a change went: follow-through and fulfilment while trying it, against the same number of days just before (never before the routine existed). */
fun experimentResult(x: RoutineExperimentEntity, r: RoutineEntity?, sessions: List<ActivitySessionEntity>, today: String, zone: TimeZone = TimeZone.getDefault()): String {
    if (r == null) return "The routine was deleted."
    val to = minOf(x.endDate ?: today, today); if (to < x.startDate) return "Starts ${x.startDate}."
    val len = datesFrom(x.startDate, to).count()
    val before = maxOf(com.example.myapplication.dashboard.plusDays(x.startDate, -len), isoDay(r.createdAt, zone))
    val days = sessions.map { isoDay(it.startAt, zone) }.toSet()
    fun part(a: String, b: String): String {
        val (done, due) = followedDays(r.daysMask, days, a, b)
        val worth = avgFulfilment(sessions.filter { isoDay(it.startAt, zone) in a..b })
        return "$done of $due days" + (worth?.let { " · fulfilment %.1f".format(it) } ?: "")
    }
    val prev = com.example.myapplication.dashboard.plusDays(x.startDate, -1)
    return "During: ${part(x.startDate, to)}" + if (before <= prev) "\nBefore: ${part(before, prev)}" else ""
}

/** Monday of the week holding [date]. */
fun weekStartOf(date: String) = com.example.myapplication.dashboard.plusDays(date, 1 - com.example.myapplication.dashboard.isoDowOf(date))

/** A week in plain words, from its blocks (skipped ones too) and sessions. Nothing here judges: it says what was planned and what happened. */
fun weekSummary(blocks: List<TimeBlockEntity>, sessions: List<ActivitySessionEntity>, from: Long, to: Long, reflections: Int, today: String, now: Long): String {
    val shown = blocks.filter { !it.skipped }
    val followed = sessions.mapNotNull { it.blockId }.toSet()
    val actual = sessions.sumOf { activeMsWithin(it, from, to, now) }
    if (shown.isEmpty() && sessions.isEmpty()) return "Nothing planned or recorded."
    val lines = mutableListOf<String>()
    if (shown.isNotEmpty()) lines += "Planned ${durationText(shown.sumOf { plannedMs(it) })} in ${shown.size} blocks; ${shown.count { it.id in followed }} of them were started."
    lines += "Recorded ${durationText(actual)} in ${sessions.size} session${if (sessions.size == 1) "" else "s"}."
    sessions.groupBy { it.category }.mapValues { (_, v) -> v.sumOf { activeMsWithin(it, from, to, now) } }.filterValues { it >= 60_000 }
        .entries.sortedByDescending { it.value }.take(3).takeIf { it.isNotEmpty() }
        ?.let { top -> lines += "Most time: " + top.joinToString(", ") { "${categoryLabel(it.key)} ${durationText(it.value)}" } + "." }
    sessions.filter { it.endAt != null }.groupBy { it.category }.mapNotNull { (k, v) -> avgFulfilment(v)?.let { k to it } }.maxByOrNull { it.second }
        ?.let { (k, v) -> lines += "Most fulfilling: ${categoryLabel(k)} (%.1f of 5).".format(v) }
    val missed = shown.filter { it.date < today && it.id !in followed }
    missed.groupBy { it.title }.maxByOrNull { it.value.size }?.takeIf { it.value.size >= 2 }?.let { lines += "Not started most often: ${it.key} (${it.value.size} times)." }
    if (reflections > 0) lines += "You reflected on $reflections day${if (reflections == 1) "" else "s"}."
    return lines.joinToString("\n")
}

private val routineLock = kotlinx.coroutines.sync.Mutex()

/**
 * Puts routines on [date] (today or later) and on every past day not filled yet, even days the app was never opened, so weeks and
 * experiments count them. A past day is filled once and then kept as it was. Showing a day twice at the same moment can't make two.
 * shortcut: a past day gets the routines as they are now (whether a routine was off back then isn't kept); keep routine history if that matters.
 */
suspend fun ensureRoutineBlocks(ctx: Context, date: String) = routineLock.withLock {
    val dao = AppDatabase.get(ctx).rhythm(); val now = System.currentTimeMillis(); val today = isoDay(now)
    val routines = dao.routines(); if (routines.isEmpty()) return@withLock
    val last = Prefs.routinesFilled(ctx)
    val days = datesFrom(maxOf(last?.let { com.example.myapplication.dashboard.plusDays(it, 1) } ?: today, com.example.myapplication.dashboard.plusDays(today, -55)), today).toList() +
        listOf(date).filter { it > today }
    days.forEach { d -> routineBlocks(d, routines, dao.routinesOn(d).toSet(), now).forEach { dao.upsertBlock(it) } }
    Prefs.setRoutinesFilled(ctx, today)
}

/** Saves a routine; days already made from it that nobody touched are made again from the new version. */
/** A plan was put off if it was skipped, or its day passed without it being started. Shared by suggestions and the weekly review. */
fun putOff(b: TimeBlockEntity, started: Set<String>, today: String) = b.skipped || (b.date < today && b.id !in started)

fun routineProblem(r: RoutineEntity): String? = blockProblem(r.title, r.startMin, r.endMin) ?: if (r.daysMask and 0x7f == 0) "Pick at least one day" else null

const val RC_ADD = "add"
const val RC_EDIT = "edit"
const val RC_PAUSE = "pause"
const val RC_RESUME = "resume"
const val RC_DELETE = "delete"

/** [old] is null for a new routine. Switching it off or on is named as such, even if other fields changed too. */
fun routineChangeKind(old: RoutineEntity?, new: RoutineEntity) = when {
    old == null -> RC_ADD; old.active && !new.active -> RC_PAUSE; !old.active && new.active -> RC_RESUME; else -> RC_EDIT
}

/** What a routine change will do, said before it happens: nothing changes until the user agrees. [upcoming]: planned days from today it would redo or remove. */
fun routineChangeText(kind: String, title: String, upcoming: Int): String {
    val days = "$upcoming upcoming planned day${if (upcoming == 1) "" else "s"} you haven't edited"
    return when (kind) {
        RC_ADD -> "“$title” will appear on its days from today. You can still move or skip any day."
        RC_PAUSE -> (if (upcoming > 0) "$days will be removed. " else "") + "Past days and anything you recorded stay. Turn it back on any time."
        RC_RESUME -> "“$title” will appear on its days again from today."
        RC_DELETE -> (if (upcoming > 0) "$days will be removed. " else "") + "Past days and anything you recorded stay."
        else -> (if (upcoming > 0) "$days will be updated to match. " else "") + "Past days and days you edited stay as they are."
    }
}

/**
 * A day in two lists for the reflection: done (finished activities, ticked tasks) and still open (plans not started, open tasks).
 * A task finished through its own activity is listed once.
 */
fun dayInReview(date: String, blocks: List<TimeBlockEntity>, sessions: List<ActivitySessionEntity>, doneTasks: List<com.example.myapplication.data.TodoEntity>,
                openTasks: List<com.example.myapplication.data.TodoEntity>, now: Long): Pair<List<String>, List<String>> {
    val finished = sessions.filter { it.endAt != null && it.outcome != OUTCOME_STOPPED }.sortedBy { it.startAt }
    val viaSession = finished.filter { it.linkType == LINK_TODO }.mapNotNull { it.linkId }.toSet()
    val started = sessions.mapNotNull { it.blockId }.toSet()
    val done = finished.map { "${it.title.ifBlank { categoryLabel(it.category) }} · ${durationText(activeMs(it, now))}" + if (it.outcome == OUTCOME_PARTIAL) " · partly done" else "" } +
        doneTasks.filter { it.id !in viaSession }.map { "Task: ${it.title}" }
    val open = blocks.filter { it.date == date && !it.skipped && it.id !in started }.sortedBy { it.startMin }.map { "${it.title} · not started" } +
        openTasks.map { "Task: ${it.title}" }
    return done to open
}

suspend fun saveRoutine(ctx: Context, r: RoutineEntity): String? {
    routineProblem(r)?.let { return it }
    val dao = AppDatabase.get(ctx).rhythm(); val now = System.currentTimeMillis()
    routineLock.withLock { dao.upsertRoutine(r.copy(title = r.title.trim().take(200), updatedAt = now)); dao.clearRoutineBlocks(r.id, isoDay(now)) }
    refreshWidgets(ctx) // today's routine plan may have changed
    return null
}

/** Past plans stay (no longer tied to it); upcoming ones nobody touched go. */
suspend fun deleteRoutine(ctx: Context, id: String) = routineLock.withLock {
    val dao = AppDatabase.get(ctx).rhythm(); dao.clearRoutineBlocks(id, isoDay(System.currentTimeMillis())); dao.deleteRoutine(id)
}

/** Stores summaries for the last [weeks] finished weeks that have none, so they outlive later edits and deletions. */
suspend fun storePastWeeks(ctx: Context, weeks: Int = 8) {
    ensureRoutineBlocks(ctx, isoDay(System.currentTimeMillis()))
    val dao = AppDatabase.get(ctx).rhythm(); val now = System.currentTimeMillis(); val today = isoDay(now)
    val thisWeek = weekStartOf(today)
    for (i in 1..weeks) {
        val start = com.example.myapplication.dashboard.plusDays(thisWeek, -7 * i)
        if (dao.insight(start) != null) continue
        val end = com.example.myapplication.dashboard.plusDays(start, 7)
        val from = dayBounds(start).first; val to = dayBounds(end).first
        val blocks = dao.blocksBetween(start, end); val sessions = dao.sessionsBetween(from, to)
        if (blocks.isEmpty() && sessions.isEmpty()) continue
        dao.upsertInsight(com.example.myapplication.data.WeeklyInsightEntity(start, weekSummary(blocks, sessions, from, to, dao.reflectionCount(start, end), today, now), now, null))
    }
}
