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
