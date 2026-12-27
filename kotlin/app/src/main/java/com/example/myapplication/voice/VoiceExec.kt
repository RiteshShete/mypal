package com.example.myapplication.voice

import android.content.Context
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.todo.deleteTodo
import com.example.myapplication.todo.newTodo
import com.example.myapplication.todo.rescheduleTodo
import com.example.myapplication.todo.saveTodo
import com.example.myapplication.todo.setTodoDone
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.deleteSession
import com.example.myapplication.workout.saveSession
import java.util.Calendar
import java.util.UUID

/** What happened, and how to take it back (null = nothing to undo). */
class Outcome(val message: String, val undo: (suspend () -> Unit)?)

/** Every function here is the same code the screens call, so voice and touch can never disagree. Call from a background dispatcher. */
suspend fun runAddTask(ctx: Context, p: Plan.AddTask): Outcome {
    val now = System.currentTimeMillis()
    val t = newTodo(p.title, now).copy(dueAt = p.due?.at, dueHasTime = p.due?.hasTime ?: false, priority = p.priority)
    saveTodo(ctx, t, p.remind)
    return Outcome("Added “${t.title}”" + if (p.remind) " with a reminder." else ".") { deleteTodo(ctx, t.id) }
}

suspend fun runComplete(ctx: Context, t: TodoEntity): Outcome {
    setTodoDone(ctx, t.id, true)
    return Outcome("Marked “${t.title}” as done.") { setTodoDone(ctx, t.id, false) }
}

/** A date-only answer on a task that has a time keeps that time of day. */
suspend fun runReschedule(ctx: Context, t: TodoEntity, due: Due): Outcome {
    val newAt = if (!due.hasTime && t.dueHasTime && t.dueAt != null) {
        val old = Calendar.getInstance().apply { timeInMillis = t.dueAt }
        Calendar.getInstance().apply { timeInMillis = due.at; set(Calendar.HOUR_OF_DAY, old.get(Calendar.HOUR_OF_DAY)); set(Calendar.MINUTE, old.get(Calendar.MINUTE)) }.timeInMillis
    } else due.at
    val hasTime = due.hasTime || t.dueHasTime
    rescheduleTodo(ctx, t, newAt, hasTime)
    return Outcome("Moved “${t.title}”.") { rescheduleTodo(ctx, t, t.dueAt, t.dueHasTime) }
}

suspend fun runWorkout(ctx: Context, p: Plan.Workout): Outcome {
    val s = WorkoutSessionEntity(UUID.randomUUID().toString(), p.date, p.status, null, null, null, null, System.currentTimeMillis())
    saveSession(ctx, s)
    return Outcome("Logged your workout as ${if (p.status == STATUS_DONE) "done" else "skipped"}.") { deleteSession(ctx, s.id) }
}

/** A notification setting from voice. The same rules as the Notifications screen: a check-in may not sit inside quiet hours. */
suspend fun runSetting(ctx: Context, cmd: Command): Outcome {
    val P = com.example.myapplication.profile.Prefs
    val replan: suspend () -> Unit = { com.example.myapplication.reminders.reconcileReminders(ctx) }
    fun inQuiet(q: com.example.myapplication.reminders.Quiet?, slot: String) = q?.covers(P.checkInMinutes(ctx, slot)) == true
    val off = if (com.example.myapplication.reminders.notificationsAllowed(ctx)) "" else " Notifications are off for myPal, so nothing can show until you allow them in Profile."
    return when (cmd) {
        is Command.SetReminders -> {
            val slots = when (cmd.what) { "morning" -> listOf("morning"); "evening" -> listOf("evening"); "checkins" -> listOf("morning", "evening"); else -> emptyList() }
            if (cmd.on) slots.firstOrNull { inQuiet(P.quiet(ctx), it) }?.let { return Outcome("Your $it check-in at ${clockText(P.checkInMinutes(ctx, it))} is inside quiet hours. Change one of them in Profile, Notifications.", null) }
            val before = if (slots.isNotEmpty()) slots.map { P.checkInOn(ctx, it) } else listOf(if (cmd.what == "workout") P.workoutOn(ctx) else P.channelOn(ctx, cmd.what))
            fun set(values: List<Boolean>) = if (slots.isNotEmpty()) slots.forEachIndexed { i, s -> P.setCheckInOn(ctx, s, values[i]) }
                else if (cmd.what == "workout") P.setWorkoutOn(ctx, values[0]) else P.setChannelOn(ctx, cmd.what, values[0])
            set(before.map { cmd.on }); replan()
            Outcome((if (cmd.on) "Turned on." else "Turned off.") + if (cmd.on) off else "") { set(before); replan() }
        }
        is Command.SetQuiet -> {
            val wasOn = P.quietOn(ctx); val was = P.quietHours(ctx)
            val q = if (cmd.start != null && cmd.end != null) com.example.myapplication.reminders.Quiet(cmd.start, cmd.end) else was
            if (cmd.on && q.start == q.end) return Outcome("Quiet hours need a different start and end.", null)
            if (cmd.on) listOf("morning", "evening").firstOrNull { P.checkInOn(ctx, it) && inQuiet(q, it) }?.let {
                return Outcome("Your $it check-in at ${clockText(P.checkInMinutes(ctx, it))} would be inside quiet hours. Move it first in Profile, Notifications.", null)
            }
            P.setQuietHours(ctx, q); P.setQuietOn(ctx, cmd.on); replan()
            Outcome(if (cmd.on) "Quiet hours are ${clockText(q.start)} to ${clockText(q.end)}." else "Quiet hours are off.") { P.setQuietHours(ctx, was); P.setQuietOn(ctx, wasOn); replan() }
        }
        is Command.SetSnooze -> {
            val was = P.snoozeMinutes(ctx); P.setSnoozeMinutes(ctx, cmd.minutes)
            Outcome("Snooze is now ${com.example.myapplication.reminders.snoozeText(cmd.minutes)}.") { P.setSnoozeMinutes(ctx, was) }
        }
        is Command.SetLevel -> {
            val was = P.level(ctx); P.setLevel(ctx, cmd.level); replan()
            Outcome("Done.") { P.setLevel(ctx, was); replan() }
        }
        else -> Outcome("Nothing to change.", null)
    }
}

/** "What reminders do I have?": the next few, with when each will really come. */
suspend fun upcomingSummary(ctx: Context, now: Long): String {
    val quiet = com.example.myapplication.profile.Prefs.quiet(ctx)
    val next = com.example.myapplication.data.AppDatabase.get(ctx).reminders().active().filter { it.kind != com.example.myapplication.reminders.KIND_TEST }.sortedBy { it.fireAt }
    if (next.isEmpty()) return "No reminders are waiting."
    val lines = next.take(5).map { r -> "${r.title}: " + com.example.myapplication.whenText(com.example.myapplication.reminders.deliverAt(r.kind, r.fireAt, now, quiet)) }
    val more = if (next.size > 5) "\nand ${next.size - 5} more in the Notification centre." else ""
    val off = if (com.example.myapplication.reminders.notificationsAllowed(ctx)) "" else "\nNotifications are off for myPal, so none of these can show."
    return lines.joinToString("\n") + more + off
}
