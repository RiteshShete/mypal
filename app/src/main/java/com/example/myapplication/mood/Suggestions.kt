package com.example.myapplication.mood

import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.dashboard.isoDowOf
import com.example.myapplication.events.isoDay
import com.example.myapplication.reminders.Quiet
import com.example.myapplication.todo.PRIORITY_HIGH
import com.example.myapplication.todo.forToday
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_PARTIAL
import com.example.myapplication.workout.dateOfReminder
import com.example.myapplication.workout.suggestedMinutes
import java.util.TimeZone
import kotlin.math.roundToInt

private const val LOW_ENERGY = 2
private const val MIN_DAYS_EACH = 3
private const val HISTORY_MS = 60L * 24 * 60 * 60 * 1000
private const val RECENT = 8

/** Something the user may want to change. Only ever offered: nothing happens until they tap it. [key] identifies it for "Not now". */
sealed class Suggestion(val key: String) {
    /** Usually finishes about [usual] tasks on low-energy days; [tasks] could move to tomorrow if the user picks them. */
    class LighterDay(val usual: Int, val tasks: List<TodoEntity>) : Suggestion("lighter_day")
    class MissedWorkoutDay(val dayOfWeek: Int, val missed: Int, val of: Int) : Suggestion("missed_day_$dayOfWeek")
    class WorkoutTime(val minutes: Int) : Suggestion("workout_time")
    class CheckInTime(val slot: String, val minutes: Int) : Suggestion("checkin_time_$slot")
    /** A heavy day by today's check-in, and a kind of activity that comes with better evenings. */
    class Lift(val p: com.example.myapplication.rhythm.Pattern) : Suggestion("lift")
}

/** Offered only before 9 PM, so there's still time for it. [lifters] are already filtered by the user's feedback. */
fun liftSuggestion(entries: List<MoodEntryEntity>, lifters: List<com.example.myapplication.rhythm.Pattern>, now: Long, zone: TimeZone = TimeZone.getDefault()): Suggestion.Lift? {
    if (minuteOfDay(now, zone) >= 21 * 60) return null
    val e = entries.filter { it.date == isoDay(now, zone) }.maxByOrNull { it.updatedAt } ?: return null
    if (e.energy > LOW_ENERGY && e.mood > LOW_ENERGY) return null
    return lifters.firstOrNull()?.let { Suggestion.Lift(it) }
}

/** Low energy today, and history shows fewer tasks get finished on such days than on others. High-priority tasks are never offered for moving. */
fun lighterDay(entries: List<MoodEntryEntity>, todos: List<TodoEntity>, now: Long, zone: TimeZone = TimeZone.getDefault()): Suggestion.LighterDay? {
    val today = isoDay(now, zone); val since = isoDay(now - HISTORY_MS, zone)
    val latest = entries.filter { it.date == today }.minByOrNull { it.slot } ?: return null // "evening" < "morning"
    if (latest.energy > LOW_ENERGY) return null
    val doneOn = todos.mapNotNull { t -> t.completedAt?.let { isoDay(it, zone) } }.groupingBy { it }.eachCount()
    val (low, other) = entries.filter { it.date < today && it.date >= since }.groupBy { it.date }.entries
        .partition { (_, day) -> day.map { it.energy }.average() <= LOW_ENERGY }
    if (low.size < MIN_DAYS_EACH || other.size < MIN_DAYS_EACH) return null
    val lowAvg = low.map { doneOn[it.key] ?: 0 }.average()
    val open = forToday(todos, now)
    if (lowAvg >= other.map { doneOn[it.key] ?: 0 }.average() || open.size <= lowAvg + 1) return null
    val movable = open.filter { it.dueAt != null && it.priority < PRIORITY_HIGH }.sortedBy { it.priority }
    return if (movable.isEmpty()) null else Suggestion.LighterDay(lowAvg.roundToInt(), movable)
}

/** A weekday where at least 3 of the last 4 workout reminders that were really shown did not end in a workout. */
fun missedWorkoutDay(reminders: List<ReminderEntity>, sessions: List<WorkoutSessionEntity>, slots: List<WorkoutSlotEntity>, today: String): Suggestion.MissedWorkoutDay? {
    val done = sessions.filter { it.status == STATUS_DONE || it.status == STATUS_PARTIAL }.map { it.date }.toSet()
    val byDow = reminders.filter { it.firedAt != null && it.enabled }.map { dateOfReminder(it.id) }.filter { it < today }.groupBy { isoDowOf(it) }
    return slots.firstNotNullOfOrNull { s ->
        val last = byDow[s.dayOfWeek].orEmpty().sortedDescending().take(4)
        val missed = last.count { it !in done }
        if (last.size == 4 && missed >= 3) Suggestion.MissedWorkoutDay(s.dayOfWeek, missed, last.size) else null
    }
}

/** Check-ins that usually happen well after the reminder. Only counts entries made on their own day, and never suggests a time in quiet hours. */
fun laterCheckIn(entries: List<MoodEntryEntity>, slot: String, current: Int, quiet: Quiet?, zone: TimeZone = TimeZone.getDefault()): Suggestion.CheckInTime? {
    val times = entries.filter { it.slot == slot && isoDay(it.createdAt, zone) == it.date }.sortedByDescending { it.date }.take(RECENT).map { minuteOfDay(it.createdAt, zone) }
    val m = suggestedMinutes(times, listOf(current)) ?: return null
    return if (m > current && quiet?.covers(m) != true) Suggestion.CheckInTime(slot, m) else null
}
