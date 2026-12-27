package com.example.myapplication.reminders

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.myapplication.MainActivity
import com.example.myapplication.R
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.dueLabel
import com.example.myapplication.events.isoDay
import com.example.myapplication.learning.Reflection
import com.example.myapplication.learning.saveReflection
import com.example.myapplication.learning.startTask
import com.example.myapplication.learning.taskForReminder
import com.example.myapplication.mood.ENERGY_LABELS
import com.example.myapplication.mood.MOOD_LABELS
import com.example.myapplication.mood.checkInText
import com.example.myapplication.mood.parseCheckInId
import com.example.myapplication.mood.saveMood
import com.example.myapplication.profile.Prefs
import com.example.myapplication.todo.PRIORITY_HIGH
import com.example.myapplication.todo.addProgress
import com.example.myapplication.email.answerMailAlert
import com.example.myapplication.email.draft
import com.example.myapplication.todo.rescheduleTodo
import com.example.myapplication.todo.setTodoDone
import com.example.myapplication.tomorrowAt
import com.example.myapplication.widgets.refreshWidgets
import com.example.myapplication.widgets.runningSince
import com.example.myapplication.widgets.taps
import com.example.myapplication.widgets.usualMinutes
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_PARTIAL
import com.example.myapplication.workout.STATUS_SKIPPED
import com.example.myapplication.workout.answerWorkout
import com.example.myapplication.workout.dateOfReminder
import com.example.myapplication.workout.startWorkout
import kotlinx.coroutines.sync.withLock
import java.util.GregorianCalendar

// What a reminder looks like and what its buttons do. When it appears is decided in Reminders.kt.

private const val CH_EVENTS = "event_alerts"
private const val CH_LEARNING = "learning_reminders"
private const val CH_TODO = "task_alerts"
private const val CH_WORKOUT = "workout_alerts"
private const val CH_CHECKIN = "checkin_reminders"
private const val CH_EMAIL = "email_alerts"
private const val GROUP_HELD = "held_overnight"
private const val HELD_SUMMARY_ID = 1
private const val HELD_BURST_MS = 5 * 60_000L

private const val ACTION = "com.example.myapplication.action."
const val ACTION_DONE = ACTION + "DONE"
const val ACTION_SNOOZE = ACTION + "SNOOZE"
const val ACTION_SKIP = ACTION + "SKIP"
private const val ACTION_PARTIAL = ACTION + "PARTIAL"
private const val ACTION_START = ACTION + "START"
private const val ACTION_PAGE = ACTION + "PAGE"
private const val ACTION_MOVE = ACTION + "MOVE" // extra: how many days from today
private const val ACTION_REPLY = ACTION + "REPLY"
private const val ACTION_MOOD = ACTION + "MOOD"
private const val ACTION_ENERGY = ACTION + "ENERGY"
private const val ACTION_SUBMIT = ACTION + "SUBMIT"
private const val ACTION_DISMISSED = ACTION + "DISMISSED"
private const val REPLY = "reply"

// Android shows at most three buttons, so the rest sit behind "More", which swaps the buttons in place.
private const val PAGE_MAIN = 0
private const val PAGE_MORE = 1
private const val PAGE_WHEN = 2

// ---------------------------------------------------------------- channels

/** Tasks, workouts and events may pop up on screen (high importance); learning and check-ins only make a sound. The user can change each in system settings. */
fun ensureChannels(ctx: Context) {
    if (Build.VERSION.SDK_INT < 26) return
    val nm = ctx.getSystemService(NotificationManager::class.java)
    fun channel(id: String, name: String, about: String, importance: Int, replaces: String? = null) {
        val c = NotificationChannel(id, name, importance).apply { description = about }
        // An app cannot raise the importance of a channel it already made, so these have new ids. What the user changed on the old one is kept.
        val old = replaces?.let { nm.getNotificationChannel(it) }
        if (old != null) {
            if (old.importance != NotificationManager.IMPORTANCE_DEFAULT) c.importance = old.importance
            if (Build.VERSION.SDK_INT >= 30 && old.hasUserSetSound()) c.setSound(old.sound, old.audioAttributes)
        }
        nm.createNotificationChannel(c)
        if (old != null && nm.activeNotifications.none { it.notification.channelId == old.id }) nm.deleteNotificationChannel(old.id) // deleting would take its notifications away
    }
    channel(CH_EVENTS, "Event reminders", "Before events and registration deadlines", NotificationManager.IMPORTANCE_HIGH, "event_reminders")
    channel(CH_TODO, "Task reminders", "To-dos that are due", NotificationManager.IMPORTANCE_HIGH, "todo_reminders")
    channel(CH_WORKOUT, "Workout reminders", "Your scheduled workout days", NotificationManager.IMPORTANCE_HIGH, "workout_reminders")
    channel(CH_LEARNING, "Learning reminders", "Saved items, learning tasks and follow-ups", NotificationManager.IMPORTANCE_DEFAULT)
    channel(CH_CHECKIN, "Check-ins", "Morning and evening mood check-ins, if you turn them on", NotificationManager.IMPORTANCE_DEFAULT)
    channel(CH_EMAIL, "Email alerts", "Interviews, offers and deadlines found in your Gmail", NotificationManager.IMPORTANCE_DEFAULT)
}

fun notificationsAllowed(ctx: Context) = NotificationManagerCompat.from(ctx).areNotificationsEnabled() &&
    (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

/** Pref key for a reminder kind. */
private fun channelKey(kind: String) = when { isEventKind(kind) -> "events"; kind == KIND_TODO || kind == KIND_TEST -> "tasks"; kind == KIND_WORKOUT -> "workout"; kind == KIND_CHECKIN -> "checkin"; kind == KIND_EMAIL -> "gmail"; else -> "learning" }
fun channelId(kind: String) = when (channelKey(kind)) { "events" -> CH_EVENTS; "tasks" -> CH_TODO; "workout" -> CH_WORKOUT; "checkin" -> CH_CHECKIN; "gmail" -> CH_EMAIL; else -> CH_LEARNING }

const val SWITCHED_OFF = "Switched off in myPal's notification settings"

/** Why a reminder of this kind cannot be shown right now, or null when it can. */
fun blockedBecause(ctx: Context, kind: String): String? {
    ensureChannels(ctx)
    return when {
        !notificationsAllowed(ctx) -> "Notifications are off for myPal"
        !Prefs.channelOn(ctx, channelKey(kind)) -> SWITCHED_OFF
        Build.VERSION.SDK_INT >= 26 && NotificationManagerCompat.from(ctx).getNotificationChannel(channelId(kind))?.importance == NotificationManager.IMPORTANCE_NONE -> "This category is blocked in the phone's settings"
        else -> null
    }
}

// ---------------------------------------------------------------- building

private fun tapIntent(ctx: Context, rem: ReminderEntity, action: String, extra: Int = 0, flag: Int = PendingIntent.FLAG_IMMUTABLE): PendingIntent {
    // the data is unique per reminder and extra, so two buttons can never share a PendingIntent
    val i = Intent(ctx, ReminderActionReceiver::class.java).setAction(action).setData(reminderUri(rem.id).buildUpon().fragment("$extra").build()).putExtra("id", rem.id).putExtra("extra", extra)
    return PendingIntent.getBroadcast(ctx, 0, i, flag or PendingIntent.FLAG_UPDATE_CURRENT)
}

/** Opens a screen. The reminder's id goes along, for targets that act on it ("checkin", "reschedule") and to clear the notification. */
private fun openIntent(ctx: Context, rem: ReminderEntity, target: String): PendingIntent {
    val i = Intent(ctx, MainActivity::class.java).setAction("$target:${rem.id}").putExtra("open", target).putExtra("id", rem.id).putExtra("item", rem.resourceId)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    return PendingIntent.getActivity(ctx, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

private fun screenFor(rem: ReminderEntity) = when { rem.kind == KIND_TEST || rem.kind == KIND_SUMMARY -> "diagnostics"; isEventKind(rem.kind) -> "event"; rem.kind == KIND_WORKOUT -> "workouts"; else -> channelKey(rem.kind) }

private suspend fun workoutRunning(ctx: Context) = runningSince(Prefs.workoutStartedAt(ctx), AppDatabase.get(ctx).workouts().sessions(), System.currentTimeMillis())

private suspend fun build(ctx: Context, rem: ReminderEntity, e: EventEntity?, page: Int, note: String?): NotificationCompat.Builder {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    val b = NotificationCompat.Builder(ctx, channelId(rem.kind)).setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(rem.title)
        .setContentIntent(openIntent(ctx, rem, screenFor(rem))).setDeleteIntent(tapIntent(ctx, rem, ACTION_DISMISSED)).setAutoCancel(true).setOnlyAlertOnce(true)
        .setCategory(if (isEventKind(rem.kind)) NotificationCompat.CATEGORY_EVENT else NotificationCompat.CATEGORY_REMINDER)
        .setPriority(if (channelId(rem.kind) in setOf(CH_LEARNING, CH_CHECKIN, CH_EMAIL)) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH) // Android 7; newer ones use the channel
        // A locked phone set to hide sensitive content shows only this
        .setVisibility(if (Prefs.lockDetails(ctx)) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(NotificationCompat.Builder(ctx, channelId(rem.kind)).setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("myPal")
            .setContentText(when (channelKey(rem.kind)) { "events" -> "Event reminder"; "tasks" -> "Task reminder"; "workout" -> "Workout reminder"; "checkin" -> "Check-in"; "gmail" -> "Email alert"; else -> "Learning reminder" }).build())
    fun button(label: String, action: String, extra: Int = 0) = b.addAction(0, label, tapIntent(ctx, rem, action, extra))
    fun opens(label: String, target: String) = b.addAction(0, label, openIntent(ctx, rem, target))
    val snooze = Prefs.snoozeMinutes(ctx); val snoozeLabel = "Snooze " + snoozeText(snooze)
    var text = reminderText(ctx, rem, e)
    when {
        rem.kind == KIND_TEST -> {}
        rem.kind == KIND_SUMMARY -> {
            val held = heldForSummary(ctx)
            b.setContentTitle(if (held.size == 1) "1 learning reminder today" else "${held.size} learning reminders today")
            b.setStyle(NotificationCompat.InboxStyle().also { s -> held.take(6).forEach { s.addLine(it.title) }; if (held.size > 6) s.setSummaryText("and ${held.size - 6} more") })
            text = held.joinToString(", ") { it.title }
        }
        isEventKind(rem.kind) -> { opens("View details", "event"); if (eventLaterAt(anchorFor(rem.kind, e), now, snooze) != null) button("Remind later", ACTION_SNOOZE) }
        rem.kind == KIND_TODO -> {
            rem.taskId?.let { db.todos().get(it) }?.let { text = listOfNotNull(dueLabel(it, now)?.let { d -> "Due: $d" }, "high priority".takeIf { _ -> it.priority == PRIORITY_HIGH }).joinToString(" · ").ifEmpty { text } }
            when (page) {
                PAGE_MORE -> {
                    b.addAction(NotificationCompat.Action.Builder(0, "Add progress", tapIntent(ctx, rem, ACTION_REPLY, flag = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)) // the system writes the reply into it
                        .addRemoteInput(RemoteInput.Builder(REPLY).setLabel("How is it going?").build()).setAllowGeneratedReplies(false).build())
                    button("Reschedule", ACTION_PAGE, PAGE_WHEN); button("Back", ACTION_PAGE, PAGE_MAIN)
                }
                PAGE_WHEN -> { button("Tomorrow", ACTION_MOVE, 1); button("In a week", ACTION_MOVE, 7); opens("Pick a time", "reschedule") }
                else -> { button("Complete", ACTION_DONE); button(snoozeLabel, ACTION_SNOOZE); button("More", ACTION_PAGE, PAGE_MORE) }
            }
        }
        rem.kind == KIND_WORKOUT -> {
            val running = workoutRunning(ctx)
            when {
                running != null -> {
                    val pausedAt = Prefs.workoutPausedAt(ctx)
                    if (pausedAt > 0) { b.setContentTitle("Workout paused"); text = "${(pausedAt - running) / 60_000} min so far. Resume it in myPal, or tap when you finish" }
                    else { b.setContentTitle("Workout in progress").setWhen(running).setShowWhen(true).setUsesChronometer(true); text = "Tap when you finish" }
                    button("Completed", ACTION_DONE); button("Partly done", ACTION_PARTIAL)
                }
                page == PAGE_MORE -> { button("Partly done", ACTION_PARTIAL); button("Skip", ACTION_SKIP); button("Remind later", ACTION_SNOOZE) }
                else -> { button("Start", ACTION_START); button("Completed", ACTION_DONE); button("More", ACTION_PAGE, PAGE_MORE) }
            }
        }
        rem.kind == KIND_CHECKIN -> {
            text = checkInText(ctx, rem.id)
            b.setStyle(NotificationCompat.DecoratedCustomViewStyle()).setCustomBigContentView(checkInView(ctx, rem, note))
            button("Submit", ACTION_SUBMIT); button("Remind later", ACTION_SNOOZE); button("Skip today", ACTION_SKIP)
        }
        rem.kind == KIND_LEARNING -> {
            val t = taskForReminder(ctx, rem.taskId, rem.resourceId, create = false)
            if (t?.status == "in_progress") {
                text = "In progress"
                t.resourceUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { url ->
                    b.addAction(0, "Open link", PendingIntent.getActivity(ctx, 0, Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
                }
            } else button("Start learning", ACTION_START)
            button("Completed", ACTION_DONE); button("Remind later", ACTION_SNOOZE)
        }
        rem.kind == KIND_EMAIL -> { button("Add to Today", ACTION_START); button(snoozeLabel, ACTION_SNOOZE); button("Handled", ACTION_DONE) }
        else -> { button(snoozeLabel, ACTION_SNOOZE); opens("Reschedule", "reschedule") }
    }
    return b.setContentText(note ?: text)
}

private suspend fun reminderText(ctx: Context, rem: ReminderEntity, e: EventEntity?): String = when (rem.kind) {
    KIND_EVENT_START -> e?.let { ev ->
        val flags = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL or if (ev.startTime != null) DateUtils.FORMAT_SHOW_TIME else 0
        anchorFor(rem.kind, ev)?.let { "Starts " + DateUtils.formatDateTime(ctx, it, flags) + (com.example.myapplication.events.eventWhere(ev)?.let { w -> " · $w" } ?: "") }
    } ?: "Coming up: see details"
    KIND_EVENT_REG -> "Registration deadline " + (e?.registrationDeadline ?: "soon")
    KIND_FOLLOW_UP -> "What will you take from this and apply?"
    KIND_TODO -> "This task is due"
    KIND_EMAIL -> com.example.myapplication.email.mailForAlert(ctx, rem.id)?.let { m -> listOfNotNull(dueLabel(m.draft(), System.currentTimeMillis()), "From " + com.example.myapplication.email.senderName(m.sender)).joinToString(" · ") } ?: "From your email"
    KIND_WORKOUT -> "Ready when you are" + (usualMinutes(AppDatabase.get(ctx).workouts().sessions())?.let { ". Usually about $it min" } ?: "")
    KIND_TEST -> "It works: reminders can reach you."
    else -> "Time to look at this"
}

private val FACES = listOf(R.id.mood1, R.id.mood2, R.id.mood3, R.id.mood4, R.id.mood5)
private val LEVELS = listOf(R.id.energy1, R.id.energy2, R.id.energy3, R.id.energy4, R.id.energy5)

/** Five faces and five energy levels. Half an answer is kept where the Mood widget keeps it, so one can finish what the other began. */
private fun checkInView(ctx: Context, rem: ReminderEntity, note: String?) = RemoteViews(ctx.packageName, R.layout.notification_checkin).apply {
    val (slot, date) = parseCheckInId(rem.id) ?: return@apply
    val (mood, energy) = Prefs.pendingMood(ctx, slot, date)
    fun row(ids: List<Int>, labels: List<String>, picked: Int, what: String, action: String) = ids.forEachIndexed { i, id ->
        setInt(id, "setBackgroundResource", if (picked == i + 1) R.drawable.notification_picked else 0)
        setContentDescription(id, "$what: ${labels[i]}" + if (picked == i + 1) ", selected" else "")
        setOnClickPendingIntent(id, tapIntent(ctx, rem, action, i + 1))
    }
    setTextViewText(R.id.title, note ?: (rem.title + if (mood > 0) " ${MOOD_LABELS[mood - 1]}" else ""))
    row(FACES, MOOD_LABELS, mood, "Mood", ACTION_MOOD); row(LEVELS, ENERGY_LABELS, energy, "Energy", ACTION_ENERGY)
}

/** "10 min", "1 hour", "2 hours". */
fun snoozeText(minutes: Int) = when { minutes % 60 != 0 -> "$minutes min"; minutes == 60 -> "1 hour"; else -> "${minutes / 60} hours" }

// ---------------------------------------------------------------- showing

private var lastHeldAt = 0L

/** Puts a due reminder on screen. Null if it was shown, otherwise the reason it could not be. */
@SuppressLint("MissingPermission") // guarded by blockedBecause()
internal suspend fun notifyReminder(ctx: Context, rem: ReminderEntity, e: EventEntity?): String? {
    blockedBecause(ctx, rem.kind)?.let { return it }
    val nm = NotificationManagerCompat.from(ctx); val now = System.currentTimeMillis(); val quiet = Prefs.quiet(ctx)
    val b = build(ctx, rem, e, PAGE_MAIN, null)
    if (quiet?.endAfter(now) != null && rem.kind != KIND_TEST) b.setSilent(true)
    // Reminders held overnight all arrive together: one sound, one group.
    if (waitsForQuietEnd(rem.kind) && quiet?.endAfter(rem.fireAt) != null) {
        b.setGroup(GROUP_HELD)
        if (now - lastHeldAt < HELD_BURST_MS) {
            b.setSilent(true)
            nm.notify(HELD_SUMMARY_ID, NotificationCompat.Builder(ctx, channelId(rem.kind)).setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle("Reminders from quiet hours")
                .setGroup(GROUP_HELD).setGroupSummary(true).setSilent(true).setAutoCancel(true).build())
        }
        lastHeldAt = now
    }
    nm.notify(rem.id.hashCode(), b.build())
    return null
}

/** Redraws a notification after one of its buttons, without a sound. Only if it is still there: a late tap must not bring it back. */
@SuppressLint("MissingPermission") // it is on screen, so it was allowed
private suspend fun redraw(ctx: Context, rem: ReminderEntity, page: Int = PAGE_MAIN, note: String? = null) {
    val nm = NotificationManagerCompat.from(ctx); val id = rem.id.hashCode()
    val shown = nm.activeNotifications.firstOrNull { it.id == id } ?: return
    val b = build(ctx, rem, rem.resourceId?.let { AppDatabase.get(ctx).events().get(it) }, page, note)
    shown.notification.group?.let { b.setGroup(it) }
    nm.notify(id, b.build())
}

/** Removes a reminder's notification, and the group header once nothing is left under it. */
fun dismissNotification(ctx: Context, reminderId: String) {
    val nm = NotificationManagerCompat.from(ctx); val id = reminderId.hashCode()
    nm.cancel(id)
    if (nm.activeNotifications.none { it.notification.group == GROUP_HELD && it.id != HELD_SUMMARY_ID && it.id != id }) nm.cancel(HELD_SUMMARY_ID)
}

// ---------------------------------------------------------------- buttons

/** Notification buttons. They run without the app open, through the same functions the screens use. */
class ReminderActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return; val action = intent.action ?: return
        val app = context.applicationContext; val extra = intent.getIntExtra("extra", 0)
        val reply = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY)?.toString()
        async { taps.withLock { handle(app, id, action, extra, reply) } } // one at a time, so a double tap sees what the first one did
    }
}

private suspend fun handle(ctx: Context, id: String, action: String, extra: Int, reply: String?) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    val rem = db.reminders().get(id) ?: return dismissNotification(ctx, id) // deleted meanwhile
    suspend fun finish(what: String, block: suspend () -> Unit) { dismissNotification(ctx, id); track(ctx, rem, LOG_ACTED, rem.fireAt, what, once = true); block() }
    val checkIn = parseCheckInId(id)
    when (action) {
        ACTION_DISMISSED -> track(ctx, rem, LOG_DISMISSED, rem.fireAt, null, once = true)
        ACTION_PAGE -> redraw(ctx, rem, extra)
        ACTION_SNOOZE -> {
            if (rem.firedAt == null) return dismissNotification(ctx, id) // the first tap re-armed it already
            val snooze = Prefs.snoozeMinutes(ctx)
            val at = if (isEventKind(rem.kind)) eventLaterAt(anchorFor(rem.kind, rem.resourceId?.let { db.events().get(it) }), now, snooze) else now + snooze * 60_000L
            if (at == null) redraw(ctx, rem, note = "It starts in a few minutes") else finish("Remind later") { retimeReminder(ctx, rem, at) }
        }
        ACTION_DONE -> finish("Completed") {
            when (rem.kind) {
                KIND_WORKOUT -> answerWorkout(ctx, dateOfReminder(id), STATUS_DONE)
                KIND_EMAIL -> answerMailAlert(ctx, id, addToToday = false)
                KIND_LEARNING -> taskForReminder(ctx, rem.taskId, rem.resourceId, create = true)?.takeIf { it.status != "completed" }
                    ?.let { saveReflection(ctx, it, Reflection(true, it.understood, it.applied, it.takeaway, it.applyNote)); reconcileReminders(ctx) }
                else -> rem.taskId?.let { setTodoDone(ctx, it, true) }
            }
        }
        ACTION_PARTIAL -> finish("Partly done") { answerWorkout(ctx, dateOfReminder(id), STATUS_PARTIAL) }
        ACTION_SKIP -> finish("Skipped") { if (rem.kind == KIND_WORKOUT) answerWorkout(ctx, dateOfReminder(id), STATUS_SKIPPED) else db.reminders().markNotIgnored(id) }
        ACTION_START -> {
            if (rem.kind == KIND_EMAIL) return finish("Added to Today") { answerMailAlert(ctx, id, addToToday = true) }
            if (rem.kind == KIND_WORKOUT) startWorkout(ctx, now) else taskForReminder(ctx, rem.taskId, rem.resourceId, create = true)?.let { startTask(ctx, it) }
            track(ctx, rem, LOG_ACTED, rem.fireAt, "Started", once = true)
            redraw(ctx, rem)
        }
        ACTION_MOVE -> finish("Rescheduled") {
            rem.taskId?.let { db.todos().get(it) }?.takeIf { it.completedAt == null }?.let { t ->
                rescheduleTodo(ctx, t, GregorianCalendar().apply { timeInMillis = tomorrowAt(t); add(5, extra - 1) }.timeInMillis, t.dueHasTime)
            }
        }
        ACTION_REPLY -> redraw(ctx, rem, note = if (rem.taskId != null && addProgress(ctx, rem.taskId, reply ?: "")) "Progress saved to the task's notes" else "Couldn't save that. Open the task to add it.") // redrawing also stops the reply spinner
        ACTION_MOOD, ACTION_ENERGY -> checkIn?.let { (slot, date) ->
            val (mood, energy) = Prefs.pendingMood(ctx, slot, date)
            if (action == ACTION_MOOD) Prefs.setPendingMood(ctx, slot, date, extra, energy) else Prefs.setPendingMood(ctx, slot, date, mood, extra)
            redraw(ctx, rem); refreshWidgets(ctx)
        }
        ACTION_SUBMIT -> checkIn?.let { (slot, date) ->
            val (mood, energy) = Prefs.pendingMood(ctx, slot, date)
            when {
                db.moods().get(date, slot) != null -> dismissNotification(ctx, id) // checked in meanwhile, maybe with a note: never overwrite it
                mood == 0 || energy == 0 -> redraw(ctx, rem, note = if (mood == 0) "Pick a mood first" else "Pick an energy level first")
                else -> finish("Checked in") { Prefs.clearPendingMood(ctx); saveMood(ctx, MoodEntryEntity(date, slot, mood, energy, null, now, now)) }
            }
        }
    }
}
