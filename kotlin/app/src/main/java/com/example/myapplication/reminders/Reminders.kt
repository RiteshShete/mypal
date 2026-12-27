package com.example.myapplication.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.myapplication.ai.toJsonArray
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.data.ReminderLogEntity
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.events.EventStatus
import com.example.myapplication.events.NOT_EVENT
import com.example.myapplication.events.eventStatus
import com.example.myapplication.events.eventZone
import com.example.myapplication.events.isoDay
import com.example.myapplication.events.missingFor
import com.example.myapplication.profile.Prefs
import com.example.myapplication.todo.reminderAt
import com.example.myapplication.todo.todoReminderId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.UUID

const val KIND_EVENT_START = "event_start"
const val KIND_EVENT_REG = "event_registration"
const val KIND_LEARNING = "learning"
const val KIND_FOLLOW_UP = "follow_up"
const val KIND_TODO = "todo"
const val KIND_WORKOUT = "workout"
const val KIND_CHECKIN = "checkin"
const val KIND_EMAIL = "email"
const val KIND_TEST = "test"
const val KIND_SUMMARY = "summary"
const val LOG_SCHEDULED = "scheduled"
const val LOG_DELIVERED = "delivered"
const val LOG_DISMISSED = "dismissed"
const val LOG_ACTED = "acted"
const val LOG_MISSED = "missed"
const val LOG_BLOCKED = "blocked"
const val LOG_HELD = "held"       // kept for the daily summary
const val LOG_SKIPPED = "skipped" // left out by the user's own frequency setting
const val LEVEL_ALL = "all"
const val LEVEL_FEWER = "fewer"
const val LEVEL_ESSENTIAL = "essential"
const val DAY_MIN = 1440
const val THREE_HOURS_MIN = 180
const val THIRTY_MIN = 30

private const val ANCHOR_HOUR = 9 // a date with no stated time is anchored at 09:00 local
private const val EARLY_SLACK_MS = 1_000L // was a minute, which made reminders due within a minute fire at once
private const val KEEP_LOG_MS = 30L * 24 * 60 * 60 * 1000
private const val LEARNING_STALE_MS = 24L * 60 * 60 * 1000
private const val SHORT_STALE_MS = 3L * 60 * 60 * 1000 // a workout or check-in reminder hours late is noise, not help
const val SNOOZE_MINUTES = 60 // the default; Prefs.snoozeMinutes is what the user chose

fun isEventKind(kind: String) = kind == KIND_EVENT_START || kind == KIND_EVENT_REG

/** Kinds where the app plans the next reminder itself, one at a time. */
private fun isRecurring(kind: String) = kind == KIND_WORKOUT || kind == KIND_CHECKIN || kind == KIND_SUMMARY

/** Kinds that wait for quiet hours to end. Events and workouts are tied to a moment, so they come on time without sound; check-ins are dropped. */
internal fun waitsForQuietEnd(kind: String) = !isEventKind(kind) && !isRecurring(kind) && kind != KIND_TEST

/**
 * What the frequency setting does to a due reminder: null = show it, LOG_HELD = keep it for the daily summary, LOG_SKIPPED = leave it out.
 * Only reminders nobody tied to a moment are affected. [timed] is a task with a time of day.
 */
fun levelEffect(level: String, kind: String, timed: Boolean): String? {
    val optional = kind == KIND_LEARNING || kind == KIND_FOLLOW_UP
    return when {
        level == LEVEL_FEWER && optional -> LOG_HELD
        level == LEVEL_ESSENTIAL && (optional || (kind == KIND_TODO && !timed)) -> LOG_SKIPPED
        else -> null
    }
}

internal suspend fun levelEffect(ctx: Context, rem: ReminderEntity): String? =
    levelEffect(Prefs.level(ctx), rem.kind, rem.kind == KIND_TODO && isPrecise(ctx, rem, null))

// ---------------------------------------------------------------- pure time logic

/** Local wall-clock instant for an ISO date and optional HH:mm. A missing time means 09:00, never midnight. */
fun anchorMillis(dateIso: String, time: String?, zone: TimeZone = TimeZone.getDefault()): Long? {
    val d = dateIso.split('-').map { it.toIntOrNull() ?: return null }
    if (d.size != 3) return null
    val t = time?.split(':')?.map { it.toIntOrNull() ?: return null }
    return GregorianCalendar(zone).apply { clear(); set(d[0], d[1] - 1, d[2], t?.getOrNull(0) ?: ANCHOR_HOUR, t?.getOrNull(1) ?: 0) }.timeInMillis
}

fun anchorFor(kind: String, e: EventEntity?, zone: TimeZone = TimeZone.getDefault()): Long? = when (kind) {
    KIND_EVENT_START -> e?.startDate?.let { anchorMillis(it, e.startTime, eventZone(e) ?: zone) }
    KIND_EVENT_REG -> e?.registrationDeadline?.let { anchorMillis(it, null, zone) }
    else -> null
}

/** Offset reminders follow the event (so edits and zone changes move them); everything else keeps its stored time. */
fun fireAtFor(rem: ReminderEntity, e: EventEntity?, zone: TimeZone = TimeZone.getDefault()): Long? =
    if (rem.offsetMinutes != null && isEventKind(rem.kind)) anchorFor(rem.kind, e, zone)?.minus(rem.offsetMinutes * 60_000L) else rem.fireAt

/** The same date and time of day as [ms] has in [from], in [to]. "9:00" stays 9:00 when you travel. */
fun sameWallClock(ms: Long, from: TimeZone, to: TimeZone): Long {
    val c = GregorianCalendar(from).apply { timeInMillis = ms }
    return GregorianCalendar(to).apply { clear(); set(c.get(1), c.get(2), c.get(5), c.get(11), c.get(12), c.get(13)) }.timeInMillis
}

/** When "Remind later" should come back for an event starting at [start]: after [snoozeMin], or halfway to the start if that is sooner. Null when it is about to start. */
fun eventLaterAt(start: Long?, now: Long, snoozeMin: Int = SNOOZE_MINUTES): Long? {
    val hour = now + snoozeMin * 60_000L
    if (start == null || hour < start) return hour
    return if (start - now < 10 * 60_000L) null else now + (start - now) / 2
}

/** Combines a date-picker result (UTC midnight of the chosen day) with a local hour and minute. */
fun combineLocal(utcDayMillis: Long, hour: Int, minute: Int): Long {
    val u = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcDayMillis }
    return GregorianCalendar().apply { clear(); set(u.get(1), u.get(2), u.get(5), hour, minute) }.timeInMillis
}

/** 09:00 local, [days] after today. Used for the "tomorrow" and "in 3 days" learning shortcuts. */
fun nineAmIn(days: Int, now: Long): Long = GregorianCalendar().apply { timeInMillis = now; add(5, days); set(11, ANCHOR_HOUR); set(12, 0); set(13, 0); set(14, 0) }.timeInMillis

/** Quiet hours in minutes after local midnight, [start] included and [end] not. Usually spans midnight. */
data class Quiet(val start: Int, val end: Int) {
    fun covers(minute: Int) = if (start <= end) minute in start until end else minute >= start || minute < end

    /** When the quiet period containing [ms] ends, or null if [ms] is not in one. */
    fun endAfter(ms: Long, zone: TimeZone = TimeZone.getDefault()): Long? {
        val cal = GregorianCalendar(zone).apply { timeInMillis = ms }
        if (!covers(cal.get(11) * 60 + cal.get(12))) return null
        return cal.apply { set(11, end / 60); set(12, end % 60); set(13, 0); set(14, 0); if (timeInMillis <= ms) add(5, 1) }.timeInMillis
    }
}

/** When a reminder may actually be shown: its own time, or the end of quiet hours for the kinds that wait. */
fun deliverAt(kind: String, fire: Long, now: Long, quiet: Quiet?): Long = if (waitsForQuietEnd(kind)) quiet?.endAfter(maxOf(fire, now)) ?: fire else fire

enum class Verdict { WAIT, FIRE, PAUSED, MISSED }

/** PAUSED = the event no longer warrants it (resumes if that is reversed). MISSED = too late to be useful, consume it. */
fun verdict(rem: ReminderEntity, e: EventEntity?, targetOk: Boolean, now: Long, quiet: Quiet? = null): Verdict {
    if (!targetOk) return Verdict.MISSED
    if (isEventKind(rem.kind)) {
        if (e == null || e.kind == NOT_EVENT || e.attendance == "attended" || e.attendance == "not_attending") return Verdict.PAUSED
        if (rem.kind == KIND_EVENT_REG && e.attendance == "registered") return Verdict.PAUSED
        val st = eventStatus(e, now)
        if (st == EventStatus.Cancelled || st == EventStatus.Completed || st == EventStatus.DateNotConfirmed) return Verdict.PAUSED
        if (rem.kind == KIND_EVENT_REG && st == EventStatus.RegistrationClosed) return Verdict.PAUSED
    }
    val fire = fireAtFor(rem, e) ?: return Verdict.PAUSED
    if (fire > now + EARLY_SLACK_MS) return Verdict.WAIT
    val stale = if (isEventKind(rem.kind)) anchorFor(rem.kind, e)?.let { now > it } ?: false else now - fire > (if (isRecurring(rem.kind)) SHORT_STALE_MS else LEARNING_STALE_MS)
    if (stale || (rem.kind == KIND_CHECKIN && quiet?.endAfter(now) != null)) return Verdict.MISSED
    return if (deliverAt(rem.kind, fire, now, quiet) > now + EARLY_SLACK_MS) Verdict.WAIT else Verdict.FIRE
}

// ---------------------------------------------------------------- scheduling

private val engine = Mutex() // planning and delivering read rows and write them back, so they take turns

private fun workName(id: String) = "reminder-$id"

/** Arms both wake-ups for [at]. WorkManager alone is not enough: Android holds its jobs back while the phone lies idle, often for hours. */
private fun schedule(ctx: Context, wm: WorkManager, id: String, at: Long, now: Long, precise: Boolean): Boolean {
    val req = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(maxOf(0L, at - now), java.util.concurrent.TimeUnit.MILLISECONDS)
        .setInputData(Data.Builder().putString("id", id).build()).build()
    wm.enqueueUniqueWork(workName(id), ExistingWorkPolicy.REPLACE, req) // same name: a reminder can never be queued twice
    return armAlarm(ctx, id, at, precise)
}

private fun unschedule(ctx: Context, wm: WorkManager, id: String) { wm.cancelUniqueWork(workName(id)); disarmAlarm(ctx, id) }

/** Only a moment somebody actually named needs an exact alarm: a timed task, or a reminder shortly before a timed event. The rest say "around". */
internal suspend fun isPrecise(ctx: Context, rem: ReminderEntity, e: EventEntity?): Boolean = when (rem.kind) {
    KIND_TEST -> true
    KIND_TODO -> rem.taskId?.let { AppDatabase.get(ctx).todos().get(it) }?.dueHasTime == true
    KIND_EVENT_START -> rem.offsetMinutes == null || (e?.startTime != null && rem.offsetMinutes < DAY_MIN)
    else -> false
}

/** Adds one line to the reminder's history. With [once], a line already there for the same due time is not repeated. */
internal suspend fun track(ctx: Context, rem: ReminderEntity, state: String, dueAt: Long, detail: String?, once: Boolean = false) {
    val dao = AppDatabase.get(ctx).reminders()
    if (once && dao.logged(rem.id, state, dueAt) > 0) return
    dao.log(ReminderLogEntity(reminderId = rem.id, kind = rem.kind, title = rem.title, state = state, dueAt = dueAt, at = System.currentTimeMillis(), detail = detail))
}

/**
 * The phone moved to another time zone: tasks and reminders keep their date and time of day. Offset event reminders and check-ins follow by themselves.
 * shortcut: a reminder within one snooze length is left alone, because it may be a snooze, which is a length of time and not a time of day.
 */
private suspend fun followZone(ctx: Context, now: Long) {
    val to = TimeZone.getDefault(); val old = Prefs.lastZone(ctx)
    if (old == to.id) return
    val db = AppDatabase.get(ctx)
    if (old != null) db.withTransaction {
        val from = TimeZone.getTimeZone(old)
        for (t in db.todos().all()) {
            val moved = t.copy(dueAt = sameWallClock(t.dueAt ?: continue, from, to)); db.todos().upsert(moved)
            val rem = db.reminders().get(todoReminderId(t.id)) ?: continue
            if (rem.firedAt == null && rem.fireAt == reminderAt(t, from)) db.reminders().upsert(rem.copy(fireAt = reminderAt(moved, to)!!))
        }
        for (rem in db.reminders().active()) {
            val fixed = rem.kind == KIND_LEARNING || rem.kind == KIND_FOLLOW_UP || rem.kind == KIND_WORKOUT || (rem.kind == KIND_EVENT_START && rem.offsetMinutes == null)
            if (fixed && rem.fireAt > now + Prefs.snoozeMinutes(ctx) * 60_000L) db.reminders().upsert(rem.copy(fireAt = sameWallClock(rem.fireAt, from, to)))
        }
    }
    Prefs.setLastZone(ctx, to.id)
}

private suspend fun targetOk(ctx: Context, rem: ReminderEntity): Boolean = rem.taskId?.let { id ->
    if (rem.kind == KIND_TODO) AppDatabase.get(ctx).todos().get(id)?.let { it.completedAt == null } ?: false
    else AppDatabase.get(ctx).learning().get(id)?.let { it.status != "completed" } ?: false
} ?: true

/**
 * Makes the alarms and queued jobs match the database. Idempotent and cheap, so it is safe to call from everywhere:
 * app start, every edit, boot, time-zone or clock change, app update.
 */
suspend fun reconcileReminders(ctx: Context) {
    engine.withLock { reconcileLocked(ctx) }
    com.example.myapplication.widgets.refreshWidgets(ctx) // edits, boot and clock changes all end here, so the widgets follow from here too
}

private suspend fun reconcileLocked(ctx: Context) {
    val db = AppDatabase.get(ctx); val wm = WorkManager.getInstance(ctx); val now = System.currentTimeMillis(); val quiet = Prefs.quiet(ctx)
    followZone(ctx, now)
    db.reminders().trimLog(now - KEEP_LOG_MS)
    com.example.myapplication.workout.planWorkoutReminder(ctx) // keep the single upcoming workout reminder in line with the schedule and log
    com.example.myapplication.mood.planCheckIns(ctx)
    planSummary(ctx, now)
    var missedRecurring = false
    for (rem in db.reminders().active()) {
        if (rem.resourceId?.let { db.resources().deletedAt(it) } != null) { unschedule(ctx, wm, rem.id); continue } // in Trash: paused, not consumed, so Restore re-arms it
        val e = rem.resourceId?.let { db.events().get(it) }
        val fire = fireAtFor(rem, e); val ok = targetOk(ctx, rem)
        if (fire != null && fire != rem.fireAt) db.reminders().upsert(rem.copy(fireAt = fire))
        when (verdict(rem, e, ok, now, quiet)) {
            Verdict.WAIT -> {
                val due = fire ?: now; val at = deliverAt(rem.kind, due, now, quiet)
                val exact = schedule(ctx, wm, rem.id, at, now, at == due && isPrecise(ctx, rem, e))
                track(ctx, rem, LOG_SCHEDULED, due, (if (exact) "Exact" else "Approximate") + if (at != due) ", after quiet hours" else "", once = true)
            }
            Verdict.FIRE -> schedule(ctx, wm, rem.id, now, now, false)
            Verdict.PAUSED -> {
                unschedule(ctx, wm, rem.id)
                // Still paused, not consumed: correcting the event's date brings it back. But it did not come in time, so say so.
                if (fire != null && e != null && e.attendance != "attended" && e.attendance != "not_attending" && eventStatus(e, now) == EventStatus.Completed) track(ctx, rem, LOG_MISSED, fire, MISSED_TEXT, once = true)
            }
            Verdict.MISSED -> { consumeUnseen(ctx, rem, now, ok); unschedule(ctx, wm, rem.id); if (isRecurring(rem.kind)) missedRecurring = true }
        }
    }
    if (missedRecurring) return reconcileLocked(ctx) // the missed one is consumed now, so this plans the next; otherwise the chain would stop here
    db.reminders().inactiveIds().forEach { unschedule(ctx, wm, it) }
}

private const val MISSED_TEXT = "Too late to be useful: the phone was off, the app was stopped, or Android held it back"

/** [wanted] is false when its task is already done or gone: nothing was missed then. */
private suspend fun consumeUnseen(ctx: Context, rem: ReminderEntity, now: Long, wanted: Boolean) {
    val dao = AppDatabase.get(ctx).reminders()
    if (dao.claim(rem.id, now) != 1) return
    dao.markNotIgnored(rem.id)
    if (wanted) track(ctx, rem, LOG_MISSED, rem.fireAt, MISSED_TEXT)
}

// ---------------------------------------------------------------- actions (all end by reconciling)

/** Creates an offset reminder for an event. Same event + kind + offset has the same id, so re-adding never duplicates. False if undatable or already past. */
suspend fun addEventReminder(ctx: Context, r: ResourceEntity, e: EventEntity, kind: String, offsetMinutes: Int): Boolean {
    val now = System.currentTimeMillis()
    val rem = ReminderEntity("${r.id}:$kind:$offsetMinutes", r.id, null, kind, e.name ?: r.title ?: r.originalShareText.take(60), offsetMinutes, 0, true, null, now)
    val fire = fireAtFor(rem, e) ?: return false
    if (fire <= now) return false
    AppDatabase.get(ctx).reminders().upsert(rem.copy(fireAt = fire)); reconcileReminders(ctx); return true
}

/** A reminder at a fixed time (custom event reminder, learning, follow-up). False if the time has passed. */
suspend fun addFixedReminder(ctx: Context, kind: String, title: String, resourceId: String?, taskId: String?, fireAt: Long): Boolean {
    val now = System.currentTimeMillis()
    if (fireAt <= now) return false
    AppDatabase.get(ctx).reminders().upsert(ReminderEntity(UUID.randomUUID().toString(), resourceId, taskId, kind, title.take(200), null, fireAt, true, null, now))
    reconcileReminders(ctx); return true
}

suspend fun deleteReminder(ctx: Context, id: String) { AppDatabase.get(ctx).reminders().delete(id); unschedule(ctx, WorkManager.getInstance(ctx), id) }

suspend fun setReminderEnabled(ctx: Context, rem: ReminderEntity, on: Boolean) { AppDatabase.get(ctx).reminders().upsert(rem.copy(enabled = on)); reconcileReminders(ctx) }

/** Editing a time makes the reminder a fixed-time one and re-arms it if it had already fired. False if the time has passed. */
suspend fun retimeReminder(ctx: Context, rem: ReminderEntity, fireAt: Long): Boolean {
    if (fireAt <= System.currentTimeMillis()) return false
    dismissNotification(ctx, rem.id)
    AppDatabase.get(ctx).reminders().upsert(rem.copy(offsetMinutes = null, fireAt = fireAt, firedAt = null, enabled = true)); reconcileReminders(ctx); return true
}

/** Call before deleting a saved item: the rows cascade, but their queued work must be cancelled too. */
suspend fun cancelRemindersFor(ctx: Context, resourceId: String) {
    val wm = WorkManager.getInstance(ctx)
    AppDatabase.get(ctx).reminders().idsFor(resourceId).forEach { unschedule(ctx, wm, it) }
}

suspend fun setAttendance(ctx: Context, e: EventEntity, attendance: String?) { AppDatabase.get(ctx).events().upsert(e.copy(attendance = attendance)); reconcileReminders(ctx) }

/** The user fixing a wrong or missing date/time. Protected from re-analysis (userSet); reminders move with it. */
suspend fun updateEventSchedule(ctx: Context, e: EventEntity, whenMillis: Long) {
    val cal = GregorianCalendar().apply { timeInMillis = whenMillis }
    val date = isoDay(whenMillis); val time = "%02d:%02d".format(cal.get(11), cal.get(12))
    val keepEnd = e.endDate?.takeIf { it >= date }
    val moved = e.copy(startDate = date, startTime = time, timeZone = null /* picked on this phone, so in its zone */, endDate = keepEnd, endTime = if (keepEnd == null) null else e.endTime,
        statusFlag = e.statusFlag.takeIf { it == "cancelled" || it == "closed" }, userSet = true)
    AppDatabase.get(ctx).events().upsert(moved.copy(missingJson = toJsonArray(missingFor(moved, false))))
    reconcileReminders(ctx)
}

// ---------------------------------------------------------------- delivery

/**
 * Shows a due reminder, whoever noticed it first (the alarm or the backup job): the atomic claim lets only one of them through.
 * Not cancellable, because re-planning cancels the job this may be running in, and a claimed reminder must still be shown.
 */
suspend fun deliverReminder(ctx: Context, id: String) = withContext(NonCancellable) {
    if (engine.withLock { deliverLocked(ctx, id) }) reconcileReminders(ctx)
}

/** True when the reminders need planning again afterwards. */
private suspend fun deliverLocked(ctx: Context, id: String): Boolean {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis(); val quiet = Prefs.quiet(ctx)
    val rem = db.reminders().get(id) ?: return false // deleted: nothing to do
    if (!rem.enabled || rem.firedAt != null) return false
    if (rem.resourceId?.let { db.resources().deletedAt(it) } != null) return false // in Trash: stay silent, leave unclaimed
    val e = rem.resourceId?.let { db.events().get(it) }; val ok = targetOk(ctx, rem)
    return when (verdict(rem, e, ok, now, quiet)) {
        Verdict.FIRE -> {
            if (db.reminders().claim(id, now) == 1) { // only the claim winner notifies
                val effect = levelEffect(ctx, rem)
                val held = if (rem.kind == KIND_SUMMARY) heldForSummary(ctx) else emptyList()
                val problem = when {
                    effect != null -> return isRecurring(rem.kind).also { track(ctx, rem, effect, rem.fireAt, if (effect == LOG_HELD) "Kept for the daily summary" else "Left out: notifications are set to essential only") }
                    rem.kind == KIND_SUMMARY && held.isEmpty() -> return true // nothing gathered today: stay quiet
                    else -> notifyReminder(ctx, rem, e)
                }
                val late = (now - deliverAt(rem.kind, rem.fireAt, rem.fireAt, quiet)) / 60_000
                if (problem == null) track(ctx, rem, LOG_DELIVERED, rem.fireAt, if (late >= 2) "$late min late" else "On time")
                else { db.reminders().markNotIgnored(id); track(ctx, rem, LOG_BLOCKED, rem.fireAt, problem) }
            }
            isRecurring(rem.kind) // plans the next one
        }
        Verdict.MISSED -> { consumeUnseen(ctx, rem, now, ok); isRecurring(rem.kind) }
        Verdict.WAIT, Verdict.PAUSED -> true // clock/zone/details/quiet hours changed since this was queued: re-plan
    }
}

/** Backup for the alarm: Android clears alarms when the exact-alarm permission is taken away, but keeps this job. */
class ReminderWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { inputData.getString("id")?.let { deliverReminder(ctx, it) }; return Result.success() }
}

class ReconcileWorker(private val ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { reconcileReminders(ctx); return Result.success() }
}

/** Runs [block] after onReceive returns, keeping the phone awake and the process alive for it. */
internal fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch { try { block() } finally { pending.finish() } }
}

/** Boot (Android drops all alarms), time-zone change, clock change, app update and the exact-alarm switch all just trigger a re-plan from the database. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == null) return // it is exported for system broadcasts, which always carry one
        val app = context.applicationContext
        // queued as well, in case the system ends this process before the re-plan is through
        WorkManager.getInstance(app).enqueueUniqueWork("reconcile-reminders", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ReconcileWorker>().build())
        async { reconcileReminders(app) }
    }
}

const val TEST_ID = "test"

/** Reminders kept back by "Fewer" since the last summary was shown. */
internal suspend fun heldForSummary(ctx: Context): List<ReminderLogEntity> {
    val dao = AppDatabase.get(ctx).reminders()
    return dao.logSince(LOG_HELD, dao.lastLogAt(KIND_SUMMARY, LOG_DELIVERED) ?: 0L).distinctBy { it.reminderId }
}

/** With "Fewer", one summary row a day at the chosen time, like the check-ins. Otherwise none. */
private suspend fun planSummary(ctx: Context, now: Long) {
    val dao = AppDatabase.get(ctx).reminders(); val rows = dao.byKind(KIND_SUMMARY)
    rows.filter { it.firedAt != null && it.firedAt < now - 2 * 86_400_000L }.forEach { dao.delete(it.id) }
    val waiting = rows.filter { it.firedAt == null }
    if (Prefs.level(ctx) != LEVEL_FEWER) return waiting.forEach { deleteReminder(ctx, it.id) }
    val m = Prefs.summaryMinutes(ctx); val time = "%d:%02d".format(java.util.Locale.US, m / 60, m % 60)
    var day = isoDay(now); var at = anchorMillis(day, time)!!
    if (at <= now) { day = isoDay(nineAmIn(1, now)); at = anchorMillis(day, time)!! }
    if (waiting.size == 1 && waiting[0].id == "summary:$day") { if (waiting[0].fireAt != at) dao.upsert(waiting[0].copy(fireAt = at)); return }
    waiting.forEach { deleteReminder(ctx, it.id) }
    if (dao.get("summary:$day") == null) dao.upsert(ReminderEntity("summary:$day", null, null, KIND_SUMMARY, "Today's learning reminders", null, at, true, null, now))
}

/** A real reminder that takes the same path as any other, so it proves the whole chain. Always the same row: a second test replaces the first. */
suspend fun testReminder(ctx: Context, delayMs: Long) {
    val now = System.currentTimeMillis()
    AppDatabase.get(ctx).reminders().upsert(ReminderEntity(TEST_ID, null, null, KIND_TEST, "Test reminder", null, now + delayMs, true, null, now))
    if (delayMs == 0L) deliverReminder(ctx, TEST_ID) else reconcileReminders(ctx)
}

/** User override: cancelled events stop all their reminders (they pause, and resume if this is undone). Protected from re-analysis. */
suspend fun setCancelled(ctx: Context, e: EventEntity, cancelled: Boolean) {
    AppDatabase.get(ctx).events().upsert(e.copy(statusFlag = if (cancelled) "cancelled" else e.statusFlag.takeIf { it != "cancelled" }, userSet = true))
    reconcileReminders(ctx)
}
