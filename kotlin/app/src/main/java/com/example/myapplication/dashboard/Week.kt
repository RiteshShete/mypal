package com.example.myapplication.dashboard

import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.events.epochDay
import com.example.myapplication.events.isoDay
import com.example.myapplication.events.weekStartIso
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_PARTIAL
import java.util.TimeZone

private val UTC = TimeZone.getTimeZone("UTC")

/** One day of the Today week strip. [busy] = something is due that day: a pending task, an event, or a scheduled workout. */
class DayCell(val iso: String, val dayOfMonth: Int, val dow: Int, val isToday: Boolean, val busy: Boolean)

fun plusDays(iso: String, n: Int): String = epochDay(iso)?.let { isoDay((it + n) * 86_400_000L, UTC) } ?: iso

/** ISO day of week, 1 = Monday ... 7 = Sunday (1970-01-01 was a Thursday). */
fun isoDowOf(iso: String): Int = epochDay(iso)?.let { ((it + 3) % 7 + 7).toInt() % 7 + 1 } ?: 1

/** Monday-to-Sunday cells for the week [weekOffset] weeks from the one containing [todayIso]. [workoutDows] use 1 = Monday ... 7 = Sunday. */
fun weekCells(todayIso: String, todoDays: Set<String>, eventDays: Set<String>, workoutDows: Set<Int>, weekOffset: Int = 0): List<DayCell> {
    val start = epochDay(weekStartIso(todayIso))?.plus(7L * weekOffset) ?: return emptyList()
    return (0 until 7).map { i ->
        val iso = isoDay((start + i) * 86_400_000L, UTC)
        DayCell(iso, iso.takeLast(2).toInt(), i + 1, iso == todayIso, iso in todoDays || iso in eventDays || (i + 1) in workoutDows)
    }
}

/** What one day holds. [workoutStatus] is a logged session's status; [workoutMinutes] the scheduled time when nothing is logged yet. */
class DayAgenda(val tasks: List<TodoEntity>, val events: List<Pair<ResourceEntity, EventEntity>>, val workoutStatus: String?, val workoutMinutes: Int?) {
    val isEmpty get() = tasks.isEmpty() && events.isEmpty() && workoutStatus == null && workoutMinutes == null
}

/** Pending tasks due that day, events running that day (not cancelled, declined or dismissed), and the workout for that day. Read-only. */
fun dayAgenda(iso: String, todos: List<TodoEntity>, rows: List<Pair<ResourceEntity, EventEntity>>, slots: List<WorkoutSlotEntity>,
              sessions: List<WorkoutSessionEntity>, workoutOn: Boolean, zone: TimeZone = TimeZone.getDefault()): DayAgenda {
    val tasks = todos.filter { it.completedAt == null && it.dueAt != null && isoDay(it.dueAt, zone) == iso }.sortedBy { it.dueAt }
    val events = rows.filter { (r, e) ->
        val start = e.startDate ?: return@filter false
        !r.isDismissed && e.attendance != "not_attending" && e.statusFlag != "cancelled" && iso >= start && iso <= (e.endDate ?: start)
    }.sortedBy { it.second.startTime ?: "" }
    val logged = sessions.filter { it.date == iso }
    val status = when { logged.any { it.status == STATUS_DONE } -> STATUS_DONE; logged.any { it.status == STATUS_PARTIAL } -> STATUS_PARTIAL; logged.isNotEmpty() -> logged.first().status; else -> null }
    val minutes = if (status == null && workoutOn) slots.firstOrNull { it.dayOfWeek == isoDowOf(iso) }?.minutes else null
    return DayAgenda(tasks, events, status, minutes)
}

/** ISO 8601 week number: weeks start on Monday, and week 1 is the one holding the year's first Thursday. */
fun isoWeekOf(iso: String): Int {
    val (y, m, d) = iso.split('-').map { it.toInt() }
    return java.util.GregorianCalendar().apply { firstDayOfWeek = java.util.Calendar.MONDAY; minimalDaysInFirstWeek = 4; clear(); set(y, m - 1, d) }.get(java.util.Calendar.WEEK_OF_YEAR)
}

/**
 * Today's three: the tasks you chose (finished ones stay, so a tick can be undone there), or else the first three open tasks for today,
 * marked as a suggestion. [chosen] ids of deleted tasks are skipped.
 */
fun todayPriorities(chosen: List<String>, all: List<TodoEntity>, forToday: List<TodoEntity>): Pair<List<TodoEntity>, Boolean> {
    val byId = all.associateBy { it.id }
    val picked = chosen.mapNotNull { byId[it] }.take(3)
    return if (picked.isNotEmpty()) picked to false else forToday.take(3) to true
}

/** Something coming up: a reminder about to fire, or an event today or tomorrow. [allDay]: an event without a start time. */
data class UpNext(val at: Long, val allDay: Boolean, val title: String, val what: String, val taskId: String?, val resourceId: String?)

private fun reminderWhat(kind: String) = when (kind) {
    com.example.myapplication.reminders.KIND_TODO -> "Task reminder"; com.example.myapplication.reminders.KIND_WORKOUT -> "Workout"
    com.example.myapplication.reminders.KIND_CHECKIN -> "Check-in"; com.example.myapplication.reminders.KIND_EVENT_START -> "Event"
    com.example.myapplication.reminders.KIND_EVENT_REG -> "Registration"; com.example.myapplication.reminders.KIND_LEARNING -> "Learning"
    com.example.myapplication.reminders.KIND_FOLLOW_UP -> "Follow-up"; com.example.myapplication.reminders.KIND_SUMMARY -> "Daily summary"
    else -> "Reminder"
}

/**
 * The next [limit] things in the coming 24 hours: reminders still to fire, and today's or tomorrow's events that have no reminder of
 * their own (so an event never shows twice). Timed events already started are left out; all-day ones stay for the day.
 */
fun upNext(reminders: List<com.example.myapplication.data.ReminderEntity>, events: List<Pair<String, EventEntity>>, now: Long,
           zone: TimeZone = TimeZone.getDefault(), limit: Int = 3): List<UpNext> {
    val soon = reminders.filter { it.enabled && it.firedAt == null && it.fireAt >= now && it.fireAt < now + 86_400_000L && it.kind != com.example.myapplication.reminders.KIND_TEST }
        .map { UpNext(it.fireAt, false, it.title, reminderWhat(it.kind), it.taskId, it.resourceId) }
    val covered = soon.mapNotNull { it.resourceId }.toSet()
    val today = isoDay(now, zone); val days = setOf(today, plusDays(today, 1))
    val evs = events.filter { (_, e) -> e.startDate in days && e.resourceId !in covered && e.statusFlag != "cancelled" && e.attendance != "not_attending" }
        .mapNotNull { (title, e) ->
            val timed = e.startTime?.let { com.example.myapplication.reminders.anchorMillis(e.startDate!!, it, com.example.myapplication.events.eventZone(e) ?: zone) }
            when {
                timed != null -> timed.takeIf { it >= now }?.let { UpNext(it, false, title, "Event", null, e.resourceId) }
                else -> com.example.myapplication.reminders.anchorMillis(e.startDate!!, null, zone)?.let { UpNext(it, true, title, "Event", null, e.resourceId) }
            }
        }
    return (soon + evs).sortedBy { it.at }.take(limit)
}
