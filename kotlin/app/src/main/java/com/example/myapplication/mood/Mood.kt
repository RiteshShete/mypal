package com.example.myapplication.mood

import android.content.Context
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.profile.Prefs
import com.example.myapplication.reminders.KIND_CHECKIN
import com.example.myapplication.reminders.anchorMillis
import com.example.myapplication.reminders.deleteReminder
import com.example.myapplication.reminders.dismissNotification
import com.example.myapplication.reminders.reconcileReminders
import com.example.myapplication.workout.FiredReminder
import com.example.myapplication.workout.PAUSE_AFTER_IGNORED
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_PARTIAL
import com.example.myapplication.workout.ignoredStreak
import com.example.myapplication.workout.nextReminder
import java.util.GregorianCalendar
import java.util.TimeZone

const val MORNING = "morning"
const val EVENING = "evening"
val SLOTS = listOf(MORNING, EVENING)
val MOOD_LABELS = listOf("Very low", "Low", "Okay", "Good", "Great")
val ENERGY_LABELS = listOf("Drained", "Low", "Steady", "Good", "High")
private const val EVENING_FROM_HOUR = 15
private const val KEEP_FIRED_MS = 30L * 24 * 60 * 60 * 1000

// ---------------------------------------------------------------- pure logic

fun minuteOfDay(ms: Long, zone: TimeZone = TimeZone.getDefault()): Int = GregorianCalendar(zone).apply { timeInMillis = ms }.let { it.get(11) * 60 + it.get(12) }

fun slotNow(now: Long, zone: TimeZone = TimeZone.getDefault()) = if (minuteOfDay(now, zone) < EVENING_FROM_HOUR * 60) MORNING else EVENING

fun checkInReminderId(slot: String, date: String) = "checkin:$slot:$date"
/** slot to date */
fun parseCheckInId(id: String): Pair<String, String>? = id.split(':').takeIf { it.size == 3 && it[0] == "checkin" && it[1] in SLOTS }?.let { it[1] to it[2] }

class DayProgress(val done: List<TodoEntity>, val open: List<TodoEntity>)

/** Tasks finished on a day, and those still open that were due by then (or are pinned to Today). */
fun dayProgress(all: List<TodoEntity>, date: String, today: String, zone: TimeZone = TimeZone.getDefault()) = DayProgress(
    all.filter { t -> t.completedAt?.let { isoDay(it, zone) == date } ?: false },
    all.filter { t -> t.completedAt == null && ((t.onToday && date == today) || t.dueAt?.let { isoDay(it, zone) <= date } ?: false) })

// ---------------------------------------------------------------- reminders

private suspend fun ignoredCheckIns(ctx: Context, slot: String, rows: List<ReminderEntity>, handled: Set<String>) =
    ignoredStreak(rows.filter { it.firedAt != null }.map { FiredReminder(it.id.substringAfterLast(':'), it.firedAt!!) }, handled, isoDay(System.currentTimeMillis()), Prefs.checkInIgnoreBefore(ctx, slot))

private suspend fun rowsFor(ctx: Context, slot: String) = AppDatabase.get(ctx).reminders().byKind(KIND_CHECKIN).filter { it.id.startsWith("checkin:$slot:") }

/** Days that need no reminder and were not ignored: checked in, skipped, or never shown. */
private suspend fun handledDates(ctx: Context, slot: String, rows: List<ReminderEntity>): Set<String> =
    AppDatabase.get(ctx).moods().dates(slot).toSet() + rows.filter { it.firedAt != null && !it.enabled }.map { it.id.substringAfterLast(':') }

suspend fun checkInPaused(ctx: Context, slot: String): Boolean {
    val rows = rowsFor(ctx, slot)
    return ignoredCheckIns(ctx, slot, rows, handledDates(ctx, slot, rows)) >= PAUSE_AFTER_IGNORED
}

/** Keeps at most one upcoming reminder per slot. Database-only, like planWorkoutReminder: reconcile calls this, never the other way round. */
suspend fun planCheckIns(ctx: Context) {
    val dao = AppDatabase.get(ctx).reminders(); val now = System.currentTimeMillis()
    for (slot in SLOTS) {
        val all = rowsFor(ctx, slot)
        val (old, rows) = all.partition { (it.firedAt ?: now) < now - KEEP_FIRED_MS }
        old.forEach { dao.delete(it.id) }
        val handled = handledDates(ctx, slot, rows)
        val active = Prefs.checkInOn(ctx, slot) && ignoredCheckIns(ctx, slot, rows, handled) < PAUSE_AFTER_IGNORED
        val (keep, drop) = rows.filter { it.firedAt == null }.partition { active && it.id.substringAfterLast(':') !in handled }
        drop.forEach { deleteReminder(ctx, it.id) }
        if (!active) continue
        val minutes = Prefs.checkInMinutes(ctx, slot)
        if (keep.isEmpty()) {
            val next = nextReminder((1..7).map { WorkoutSlotEntity(it, minutes) }, handled, now) ?: continue
            val id = checkInReminderId(slot, next.date)
            if (dao.get(id) == null) dao.upsert(ReminderEntity(id, null, null, KIND_CHECKIN, if (slot == MORNING) "How are you this morning?" else "How was your day?", null, next.fireAt, true, null, now))
        } else keep.forEach { r ->
            // Follows a changed time or time zone. If today's time has passed, the row is snoozed: leave it.
            val at = anchorMillis(r.id.substringAfterLast(':'), "%d:%d".format(java.util.Locale.US, minutes / 60, minutes % 60))
            if (at != null && at > now && at != r.fireAt) dao.upsert(r.copy(fireAt = at))
        }
    }
}

/** The notification line. The evening one carries the day's progress, so there is one notification, not three. */
suspend fun checkInText(ctx: Context, reminderId: String): String {
    val (slot, date) = parseCheckInId(reminderId) ?: return "A quick check-in, if you like"
    if (slot == MORNING) return "Note your mood and energy, if you like"
    val db = AppDatabase.get(ctx)
    val p = dayProgress(db.todos().all(), date, isoDay(System.currentTimeMillis()))
    val workout = db.workouts().statusesOn(date).let { if (STATUS_DONE in it) "workout done" else if (STATUS_PARTIAL in it) "workout partly done" else null }
    return listOfNotNull(if (p.done.isEmpty() && p.open.isEmpty()) null else "Tasks: ${p.done.size} done, ${p.open.size} open", workout)
        .joinToString(" · ").ifEmpty { "Look back on today, if you like" }
}

// ---------------------------------------------------------------- actions

/** Adds or edits a check-in; the day's reminder and notification go away. */
suspend fun saveMood(ctx: Context, e: MoodEntryEntity) {
    AppDatabase.get(ctx).moods().upsert(e)
    dismissNotification(ctx, checkInReminderId(e.slot, e.date))
    reconcileReminders(ctx)
}

suspend fun deleteMood(ctx: Context, e: MoodEntryEntity) { AppDatabase.get(ctx).moods().delete(e.date, e.slot); reconcileReminders(ctx) }
