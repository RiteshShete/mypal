package com.example.myapplication.voice

import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.todo.isOverdue
import com.example.myapplication.todo.isDueToday
import com.example.myapplication.todo.pendingSorted

/** What the review card shows before anything is changed. Building a plan only reads data. */
sealed interface Plan {
    class AddTask(val title: String, val due: Due?, val priority: Int, val remind: Boolean, val note: String?) : Plan
    /** One candidate is used as is; several make the user choose. */
    class Complete(val candidates: List<TodoEntity>) : Plan
    class Reschedule(val candidates: List<TodoEntity>, val due: Due) : Plan
    class Workout(val status: String, val date: String, val existing: List<WorkoutSessionEntity>) : Plan
    class Focus(val summary: String) : Plan
    /** A notification setting to change. [question] and [detail] are what the card shows. */
    class Setting(val question: String, val detail: String, val cmd: Command) : Plan
    class Info(val title: String, val text: String) : Plan
    /** Could not act. [addAsTask] offers the heard text as a task instead. */
    class Message(val text: String, val addAsTask: String? = null) : Plan
}

// Words that name "a task" rather than a particular one: "the pending task", "my next one".
private val GENERIC = setOf("pending", "task", "tasks", "todo", "to-do", "one", "next", "latest", "last", "current", "open", "my", "the", "a", "an", "that", "this", "it", "item", "thing", "first", "overdue", "remaining", "of")

private fun words(s: String) = s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 }.map { it.removeSuffix("s") }

/** Pending tasks that match what was said, best matches only. A generic phrase ("the pending task") matches every pending task. */
fun resolveTargets(query: String, pending: List<TodoEntity>): List<TodoEntity> {
    val q = words(query).filter { it !in GENERIC }
    if (q.isEmpty()) return pending
    val scored = pending.map { t -> t to words(t.title).count { it in q } }.filter { it.second > 0 }
    val best = scored.maxOfOrNull { it.second } ?: return emptyList()
    return scored.filter { it.second == best }.map { it.first }
}

private fun names(list: List<TodoEntity>) = list.take(3).joinToString(", ") { it.title } + if (list.size > 3) " and ${list.size - 3} more" else ""

/** A plain answer to "what should I focus on today?" from tasks and the workout line (null = no workout today). No health advice, just the list. */
fun focusSummary(todos: List<TodoEntity>, now: Long, workoutLine: String?): String {
    val pending = pendingSorted(todos, now)
    val overdue = pending.filter { isOverdue(it, now) }
    val today = pending.filter { !isOverdue(it, now) && isDueToday(it, now) }
    val pinned = pending.filter { it.onToday && it !in overdue && it !in today }
    val lines = listOfNotNull(
        overdue.takeIf { it.isNotEmpty() }?.let { "Overdue (${it.size}): ${names(it)}" },
        today.takeIf { it.isNotEmpty() }?.let { "Due today (${it.size}): ${names(it)}" },
        pinned.takeIf { it.isNotEmpty() }?.let { "Pinned to Today (${it.size}): ${names(it)}" },
        workoutLine,
    )
    return if (lines.isEmpty()) "Nothing is due today and nothing is pinned. A clear day." else lines.joinToString("\n")
}

private val KIND_NAMES = mapOf("tasks" to "task reminders", "workout" to "workout reminders", "learning" to "learning reminders", "events" to "event reminders",
    "morning" to "the morning check-in", "evening" to "the evening check-in", "checkins" to "both mood check-ins")

/** [upcoming] answers "what reminders do I have", read by the caller because a plan reads no reminders itself. */
fun buildPlan(cmd: Command, todos: List<TodoEntity>, sessions: List<WorkoutSessionEntity>, now: Long, workoutLine: String? = null, upcoming: String? = null): Plan {
    val pending = pendingSorted(todos, now)
    return when (cmd) {
        is Command.AddTask -> {
            val d = cmd.due
            val note = when {
                !cmd.remind -> null
                d == null -> "No time heard, so no reminder will be set."
                d.hasTime && d.at <= now -> "That time has already passed, so no reminder will be set."
                !d.hasTime -> "The reminder will be at 9:00 on that day."
                else -> null
            }
            Plan.AddTask(cmd.title, d, cmd.priority, cmd.remind && d != null && (!d.hasTime || d.at > now), note)
        }
        is Command.Complete -> resolveTargets(cmd.target, pending).let { c ->
            if (c.isEmpty()) Plan.Message("I couldn't find a pending task matching “${cmd.target}”.") else Plan.Complete(c.take(6))
        }
        is Command.Reschedule -> when {
            cmd.due == null -> Plan.Message("I didn't catch the new date. Try “move the report to tomorrow”.")
            else -> resolveTargets(cmd.target, pending).let { c ->
                if (c.isEmpty()) Plan.Message("I couldn't find a pending task matching “${cmd.target}”.") else Plan.Reschedule(c.take(6), cmd.due)
            }
        }
        is Command.LogWorkout -> Plan.Workout(cmd.status, cmd.date, sessions.filter { it.date == cmd.date })
        Command.Focus -> Plan.Focus(focusSummary(todos, now, workoutLine))
        Command.Upcoming -> Plan.Info("Coming up", upcoming ?: "No reminders are waiting.")
        is Command.SetReminders -> Plan.Setting((if (cmd.on) "Turn on " else "Turn off ") + KIND_NAMES.getValue(cmd.what) + "?",
            if (cmd.on) "They will come again from the next one." else "Ones that come due while off are skipped, not delayed.", cmd)
        is Command.SetQuiet -> Plan.Setting(if (!cmd.on) "Turn off quiet hours?" else if (cmd.start != null && cmd.end != null) "Quiet hours from ${clockText(cmd.start)} to ${clockText(cmd.end)}?" else "Turn on quiet hours?",
            if (cmd.on) "Task and learning reminders wait until they end. Events and workouts come on time, without sound." else "Reminders can make a sound at any hour.", cmd)
        is Command.SetSnooze -> if (cmd.minutes !in 5..1440) Plan.Message("Snooze can be from 5 minutes to 24 hours.")
            else Plan.Setting("Snooze for ${com.example.myapplication.reminders.snoozeText(cmd.minutes)}?", "Used by Snooze and Remind later on notifications.", cmd)
        is Command.SetLevel -> Plan.Setting(when (cmd.level) { "fewer" -> "Balanced notifications?"; "essential" -> "Essential notifications only?"; else -> "All notifications?" }, when (cmd.level) {
            "fewer" -> "Learning reminders and follow-ups come together once a day."
            "essential" -> "Only timed tasks, events, workouts and check-ins."
            else -> "Every reminder at its own time."
        }, cmd)
        is Command.Unknown -> Plan.Message(
            if (cmd.text.isBlank()) "I didn't hear anything to act on." else "I didn't catch a command in “${cmd.text.trim()}”. You can edit the text, or add it as a task.",
            cmd.text.trim().takeIf { it.isNotBlank() }?.replaceFirstChar { it.titlecase() }?.take(200))
    }
}

/** 22:00 as "10:00 PM". Kept here because voice/ has no Compose and must stay testable on the JVM. */
fun clockText(minutes: Int): String = "%d:%02d %s".format(java.util.Locale.US, (minutes / 60 + 11) % 12 + 1, minutes % 60, if (minutes < 720) "AM" else "PM")
