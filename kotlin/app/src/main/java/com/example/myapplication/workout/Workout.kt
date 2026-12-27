package com.example.myapplication.workout

import android.content.Context
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.profile.Prefs
import com.example.myapplication.reminders.KIND_WORKOUT
import com.example.myapplication.reminders.deleteReminder
import com.example.myapplication.reminders.dismissNotification
import com.example.myapplication.reminders.reconcileReminders
import com.example.myapplication.mood.minuteOfDay
import com.example.myapplication.widgets.refreshWidgets
import com.example.myapplication.widgets.runningSince
import com.example.myapplication.widgets.workoutMinutes
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs

const val STATUS_DONE = "done"
const val STATUS_SKIPPED = "skipped"
const val STATUS_PARTIAL = "partial"

fun statusLabel(status: String) = when (status) { STATUS_DONE -> "Done"; STATUS_PARTIAL -> "Partly done"; else -> "Skipped" }

/** After this many reminders in a row with no response, reminders pause until the user says to resume. */
const val PAUSE_AFTER_IGNORED = 3
private const val SUGGEST_MIN_SESSIONS = 4
private const val SUGGEST_MIN_GAP_MIN = 60
private const val LOOKAHEAD_DAYS = 14

// ---------------------------------------------------------------- pure logic

class Occurrence(val date: String, val fireAt: Long)

/** ISO weekday of a calendar: Monday = 1 .. Sunday = 7. */
fun isoDow(cal: GregorianCalendar): Int = (cal.get(7) + 5) % 7 + 1

fun workoutReminderId(date: String) = "workout:$date"
fun dateOfReminder(id: String) = id.removePrefix("workout:")

/** Every scheduled slot from [from] on, in time order, for the next [LOOKAHEAD_DAYS] days. */
fun occurrences(slots: List<WorkoutSlotEntity>, from: Long, zone: TimeZone = TimeZone.getDefault()): List<Occurrence> {
    val byDow = slots.associateBy { it.dayOfWeek }
    return (0..LOOKAHEAD_DAYS).mapNotNull { d ->
        val day = GregorianCalendar(zone).apply { timeInMillis = from; add(5, d); set(11, 0); set(12, 0); set(13, 0); set(14, 0) }
        val slot = byDow[isoDow(day)] ?: return@mapNotNull null
        val fire = (day.clone() as GregorianCalendar).apply { set(11, slot.minutes / 60); set(12, slot.minutes % 60) }.timeInMillis
        Occurrence(isoDay(fire, zone), fire).takeIf { fire > from }
    }
}

/** The one reminder worth having now: the next scheduled slot in the future whose day has not already been logged. */
fun nextReminder(slots: List<WorkoutSlotEntity>, handledDates: Set<String>, now: Long, zone: TimeZone = TimeZone.getDefault()): Occurrence? =
    occurrences(slots, now, zone).firstOrNull { it.date !in handledDates }

class FiredReminder(val date: String, val firedAt: Long)

/**
 * How many of the most recent past reminders were ignored (the day was never logged as done or skipped), stopping at the first one
 * that was answered. Today's reminder does not count yet: the user may still log it tonight. Reminders fired before [ignoreBefore]
 * (the moment the user chose Resume) are forgotten.
 */
fun ignoredStreak(fired: List<FiredReminder>, handledDates: Set<String>, today: String, ignoreBefore: Long): Int {
    var n = 0
    for (f in fired.filter { it.date < today && it.firedAt >= ignoreBefore }.sortedByDescending { it.date }) { if (f.date in handledDates) break; n++ }
    return n
}

internal fun median(v: List<Int>): Int = v.sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

/**
 * A suggested reminder time from times the user explicitly entered, or null. Needs [SUGGEST_MIN_SESSIONS] of them and a clear gap
 * from the current schedule; rounded to 15 minutes. It is only ever offered, never applied on its own.
 */
fun suggestedMinutes(loggedTimes: List<Int>, slotMinutes: List<Int>): Int? {
    if (loggedTimes.size < SUGGEST_MIN_SESSIONS || slotMinutes.isEmpty()) return null
    val usual = median(loggedTimes)
    return if (abs(usual - median(slotMinutes)) >= SUGGEST_MIN_GAP_MIN) ((usual + 7) / 15 * 15).coerceIn(0, 24 * 60 - 1) else null
}

class WeekSummary(val scheduled: Int, val done: Int, val skipped: Int, val partial: Int)

/** This calendar week, Monday to Sunday: how many days are scheduled and how many sessions were logged. */
fun weekSummary(slots: List<WorkoutSlotEntity>, sessions: List<WorkoutSessionEntity>, now: Long, zone: TimeZone = TimeZone.getDefault()): WeekSummary {
    val monday = GregorianCalendar(zone).apply { timeInMillis = now; add(5, -(isoDow(this) - 1)) }
    val days = (0..6).map { isoDay(GregorianCalendar(zone).apply { timeInMillis = monday.timeInMillis; add(5, it) }.timeInMillis, zone) }.toSet()
    val inWeek = sessions.filter { it.date in days }
    return WeekSummary(slots.size, inWeek.count { it.status == STATUS_DONE }, inWeek.count { it.status == STATUS_SKIPPED }, inWeek.count { it.status == STATUS_PARTIAL })
}

enum class DayState { Done, Partial, Skipped, Planned, NotLogged, Rest }

/** Monday-to-Sunday for this week, one state per day. NotLogged = a scheduled day that has passed with nothing logged: shown plainly, never as failure. */
fun weekDays(slots: List<WorkoutSlotEntity>, sessions: List<WorkoutSessionEntity>, now: Long, zone: TimeZone = TimeZone.getDefault()): List<Pair<String, DayState>> {
    val monday = GregorianCalendar(zone).apply { timeInMillis = now; add(5, -(isoDow(this) - 1)) }
    val today = isoDay(now, zone); val scheduled = slots.map { it.dayOfWeek }.toSet()
    return (0..6).map { i ->
        val iso = isoDay(GregorianCalendar(zone).apply { timeInMillis = monday.timeInMillis; add(5, i) }.timeInMillis, zone)
        val logged = sessions.filter { it.date == iso }
        iso to when {
            logged.any { it.status == STATUS_DONE } -> DayState.Done
            logged.any { it.status == STATUS_PARTIAL } -> DayState.Partial
            logged.any { it.status == STATUS_SKIPPED } -> DayState.Skipped
            (i + 1) !in scheduled -> DayState.Rest
            iso >= today -> DayState.Planned
            else -> DayState.NotLogged
        }
    }
}

// ---------------------------------------------------------------- actions

/** One-time: workout days/time saved in Profile before the schedule existed become schedule rows. */
private suspend fun seedSlotsFromPrefs(ctx: Context) {
    val dao = AppDatabase.get(ctx).workouts()
    if (!Prefs.workoutOn(ctx) || dao.slots().isNotEmpty() || Prefs.slotsSeeded(ctx)) return
    val mask = Prefs.workoutDays(ctx); val minutes = Prefs.workoutMinutes(ctx)
    for (i in 0..6) if (mask and (1 shl i) != 0) dao.upsertSlot(WorkoutSlotEntity(i + 1, minutes))
    Prefs.setSlotsSeeded(ctx)
}

/**
 * Keeps exactly one future workout reminder in line with the schedule and the log. Database-only (never calls reconcile; reconcile calls this).
 * Reminder ids are per date, so a day can never be notified twice; a reminder is dropped once its day is logged.
 */
suspend fun planWorkoutReminder(ctx: Context) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    seedSlotsFromPrefs(ctx)
    val rems = db.reminders().byKind(KIND_WORKOUT)
    val handled = db.workouts().sessionDates().toSet()
    suspend fun drop(list: List<ReminderEntity>) = list.forEach { deleteReminder(ctx, it.id) }
    drop(rems.filter { it.firedAt == null && dateOfReminder(it.id) in handled })
    val unfired = rems.filter { it.firedAt == null && dateOfReminder(it.id) !in handled }
    val streak = ignoredStreak(rems.filter { it.firedAt != null && it.enabled }.map { FiredReminder(dateOfReminder(it.id), it.firedAt!!) }, handled, isoDay(now), Prefs.workoutIgnoreBefore(ctx))
    if (!Prefs.workoutOn(ctx) || streak >= PAUSE_AFTER_IGNORED) { drop(unfired); return }
    if (unfired.isNotEmpty()) return // one pending reminder at a time, planned or snoozed; a schedule change clears it first (replanWorkout)
    val next = nextReminder(db.workouts().slots(), handled, now) ?: return
    val id = workoutReminderId(next.date)
    if (db.reminders().get(id) == null) db.reminders().upsert(ReminderEntity(id, null, null, KIND_WORKOUT, "Workout time", null, next.fireAt, true, null, now))
}

/** The schedule changed: forget the pending reminder and plan again from the new schedule. */
suspend fun replanWorkout(ctx: Context) {
    AppDatabase.get(ctx).reminders().byKind(KIND_WORKOUT).filter { it.firedAt == null }.forEach { deleteReminder(ctx, it.id) }
    reconcileReminders(ctx)
}

suspend fun setSlot(ctx: Context, dayOfWeek: Int, minutes: Int?) {
    val dao = AppDatabase.get(ctx).workouts()
    if (minutes == null) dao.deleteSlot(dayOfWeek) else dao.upsertSlot(WorkoutSlotEntity(dayOfWeek, minutes.coerceIn(0, 24 * 60 - 1)))
    replanWorkout(ctx)
}

suspend fun setAllSlotTimes(ctx: Context, minutes: Int) {
    val dao = AppDatabase.get(ctx).workouts()
    dao.slots().forEach { dao.upsertSlot(it.copy(minutes = minutes)) }
    replanWorkout(ctx)
}

/** Logs or edits a session. Logging a day also removes that day's pending reminder. */
suspend fun saveSession(ctx: Context, s: WorkoutSessionEntity) {
    AppDatabase.get(ctx).workouts().upsertSession(s)
    dismissNotification(ctx, workoutReminderId(s.date)) // its buttons would log the same day again
    reconcileReminders(ctx)
}

/** Starts the timer the Workout widget also uses. Does nothing when it already runs or the day is logged. */
suspend fun startWorkout(ctx: Context, now: Long) {
    val dao = AppDatabase.get(ctx).workouts()
    if (runningSince(Prefs.workoutStartedAt(ctx), dao.sessions(), now) == null && dao.statusesOn(isoDay(now)).isEmpty()) Prefs.setWorkoutStartedAt(ctx, now)
    refreshWidgets(ctx)
}

/** A notification's answer for [date]. One entry a day however often it is tapped; a running timer gives the length and time of day. */
suspend fun answerWorkout(ctx: Context, date: String, status: String) {
    val now = System.currentTimeMillis(); val dao = AppDatabase.get(ctx).workouts()
    val running = if (status == STATUS_SKIPPED) null else runningSince(Prefs.workoutStartedAt(ctx), dao.sessions(), now)
    if (running == null && dao.statusesOn(date).isNotEmpty()) return
    if (running == null) logQuick(ctx, date, status)
    else saveSession(ctx, WorkoutSessionEntity(UUID.randomUUID().toString(), isoDay(running), status, null, workoutMinutes(running, Prefs.workoutClock(ctx, now)), minuteOfDay(running), null, now))
    Prefs.setWorkoutStartedAt(ctx, 0)
}

suspend fun logQuick(ctx: Context, date: String, status: String) =
    saveSession(ctx, WorkoutSessionEntity(UUID.randomUUID().toString(), date, status, null, null, null, null, System.currentTimeMillis()))

suspend fun deleteSession(ctx: Context, id: String) { AppDatabase.get(ctx).workouts().deleteSession(id); reconcileReminders(ctx) }

/** The user chose to keep getting reminders after they paused: forget the ignored ones. */
suspend fun resumeWorkoutReminders(ctx: Context) { Prefs.setWorkoutIgnoreBefore(ctx, System.currentTimeMillis()); reconcileReminders(ctx) }

suspend fun ignoredReminderCount(ctx: Context): Int {
    val db = AppDatabase.get(ctx)
    val fired = db.reminders().byKind(KIND_WORKOUT).filter { it.firedAt != null && it.enabled }.map { FiredReminder(dateOfReminder(it.id), it.firedAt!!) }
    return ignoredStreak(fired, db.workouts().sessionDates().toSet(), isoDay(System.currentTimeMillis()), Prefs.workoutIgnoreBefore(ctx))
}
