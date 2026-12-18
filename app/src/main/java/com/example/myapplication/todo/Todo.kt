package com.example.myapplication.todo

import android.content.Context
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.reminders.KIND_TODO
import com.example.myapplication.reminders.deleteReminder
import com.example.myapplication.reminders.dismissNotification
import com.example.myapplication.reminders.reconcileReminders
import com.example.myapplication.widgets.refreshWidgets
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.UUID

const val PRIORITY_NONE = 0
const val PRIORITY_LOW = 1
const val PRIORITY_MEDIUM = 2
const val PRIORITY_HIGH = 3
private const val REMINDER_HOUR = 9 // a due date with no time reminds at 09:00 local, like events

// ---------------------------------------------------------------- pure logic

fun dayStart(ms: Long, zone: TimeZone = TimeZone.getDefault()): Long =
    GregorianCalendar(zone).apply { timeInMillis = ms; set(11, 0); set(12, 0); set(13, 0); set(14, 0) }.timeInMillis

fun isOverdue(t: TodoEntity, now: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
    val due = t.dueAt ?: return false
    return t.completedAt == null && (if (t.dueHasTime) due < now else due < dayStart(now, zone))
}

fun isDueToday(t: TodoEntity, now: Long, zone: TimeZone = TimeZone.getDefault()) = t.dueAt?.let { dayStart(it, zone) == dayStart(now, zone) } ?: false

/** When the task's reminder should fire, or null without a due date. */
fun reminderAt(t: TodoEntity, zone: TimeZone = TimeZone.getDefault()): Long? = t.dueAt?.let { due ->
    if (t.dueHasTime) due else GregorianCalendar(zone).apply { timeInMillis = due; set(11, REMINDER_HOUR); set(12, 0) }.timeInMillis
}

enum class Section(val label: String) { Overdue("Overdue"), Today("Today"), Upcoming("Upcoming"), NoDate("No date") }

fun sectionOf(t: TodoEntity, now: Long, zone: TimeZone = TimeZone.getDefault()) = when {
    isOverdue(t, now, zone) -> Section.Overdue
    t.dueAt == null -> Section.NoDate
    isDueToday(t, now, zone) -> Section.Today
    else -> Section.Upcoming
}

/** Pending tasks: overdue first, then today, upcoming, undated; within a section by due time, then highest priority, then oldest. */
fun pendingSorted(all: List<TodoEntity>, now: Long): List<TodoEntity> =
    all.filter { it.completedAt == null }.sortedWith(compareBy({ sectionOf(it, now) }, { it.dueAt ?: Long.MAX_VALUE }, { -it.priority }, { it.createdAt }))

fun completedSorted(all: List<TodoEntity>): List<TodoEntity> = all.filter { it.completedAt != null }.sortedByDescending { it.completedAt }

/** What Today shows: overdue, due today, and anything the user pinned. Never completed tasks. */
fun forToday(all: List<TodoEntity>, now: Long): List<TodoEntity> =
    pendingSorted(all, now).filter { it.onToday || isOverdue(it, now) || isDueToday(it, now) }

fun newTodo(title: String, now: Long, id: String = UUID.randomUUID().toString()) =
    TodoEntity(id, title.trim().take(200), null, null, false, PRIORITY_NONE, null, false, now, now)

// ---------------------------------------------------------------- actions

fun todoReminderId(todoId: String) = "todo:$todoId"

suspend fun hasTodoReminder(ctx: Context, todoId: String) = AppDatabase.get(ctx).reminders().get(todoReminderId(todoId)) != null

/**
 * Makes the task's reminder match the task: one deterministic row per task, so it can never duplicate.
 * Returns false when a reminder was wanted but its time has already passed (nothing is scheduled then).
 */
suspend fun syncTodoReminder(ctx: Context, t: TodoEntity, remind: Boolean, sameDue: Boolean = false): Boolean {
    val id = todoReminderId(t.id); val now = System.currentTimeMillis()
    val at = reminderAt(t)
    if (!remind || t.completedAt != null) { deleteReminder(ctx, id); return true } // no reminder wanted: nothing to fail
    // the due time did not change, so neither does the reminder: it may be snoozed to later than the due time
    if (sameDue) AppDatabase.get(ctx).reminders().get(id)?.takeIf { it.firedAt == null && it.fireAt > now }?.let {
        AppDatabase.get(ctx).reminders().upsert(it.copy(title = t.title.take(200), enabled = true)); reconcileReminders(ctx); return true
    }
    if (at == null || at <= now) { deleteReminder(ctx, id); return false }
    AppDatabase.get(ctx).reminders().upsert(ReminderEntity(id, null, t.id, KIND_TODO, t.title.take(200), null, at, true, null, now))
    reconcileReminders(ctx); return true
}

/** Creates or edits a task. False means a reminder was wanted but could not be set (no due date, or the time has passed); the task is still saved. */
suspend fun saveTodo(ctx: Context, t: TodoEntity, remind: Boolean): Boolean {
    val dao = AppDatabase.get(ctx).todos(); val old = dao.get(t.id)
    dao.upsert(t.copy(updatedAt = System.currentTimeMillis()))
    return syncTodoReminder(ctx, t, remind, old != null && old.dueAt == t.dueAt && old.dueHasTime == t.dueHasTime).also { refreshWidgets(ctx) }
}

/**
 * Complete or undo. A completed task's reminder is kept but goes quiet (the reminder check sees the task is done), so undo can re-arm it
 * if its time is still ahead. Idempotent, so a notification button and the UI can both call it.
 */
suspend fun setTodoDone(ctx: Context, id: String, done: Boolean) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    val t = db.todos().get(id) ?: return
    if ((t.completedAt != null) == done) return
    val updated = t.copy(completedAt = if (done) now else null, updatedAt = now)
    db.todos().upsert(updated)
    if (done) dismissNotification(ctx, todoReminderId(id)) // wherever it was ticked, the notification has served its purpose
    if (!done) db.reminders().get(todoReminderId(id))?.let { r -> reminderAt(updated)?.takeIf { it > now }?.let { db.reminders().upsert(r.copy(fireAt = it, firedAt = null, enabled = true)) } }
    reconcileReminders(ctx)
}

const val NOTES_MAX = 10_000

/** [notes] with a dated progress line added. The same line twice (a repeated tap) is added once; null means there is no room left. */
fun withProgress(notes: String?, text: String, stamp: String): String? {
    val line = "$stamp: ${text.trim().take(500)}"
    if (notes != null && (notes == line || notes.endsWith("\n$line"))) return notes
    return (if (notes.isNullOrEmpty()) line else "$notes\n$line").takeIf { it.length <= NOTES_MAX }
}

/** Adds what the user typed to the task's notes. False if it could not be saved. */
suspend fun addProgress(ctx: Context, id: String, text: String): Boolean {
    val dao = AppDatabase.get(ctx).todos(); val t = dao.get(id) ?: return false; val now = System.currentTimeMillis()
    if (text.isBlank()) return false
    val stamp = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(now))
    dao.upsert(t.copy(notes = withProgress(t.notes, text, stamp) ?: return false, updatedAt = now))
    refreshWidgets(ctx); return true
}

/** Changes the due date, keeping an existing reminder in step. */
suspend fun rescheduleTodo(ctx: Context, t: TodoEntity, dueAt: Long?, hasTime: Boolean) {
    val had = hasTodoReminder(ctx, t.id)
    saveTodo(ctx, t.copy(dueAt = dueAt, dueHasTime = hasTime && dueAt != null), had)
}

suspend fun deleteTodo(ctx: Context, id: String) { deleteReminder(ctx, todoReminderId(id)); AppDatabase.get(ctx).todos().delete(id); refreshWidgets(ctx) }
