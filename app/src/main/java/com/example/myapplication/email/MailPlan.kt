package com.example.myapplication.email

import android.content.Context
import com.example.myapplication.dashboard.plusDays
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.mood.minuteOfDay
import com.example.myapplication.profile.Prefs
import com.example.myapplication.reminders.anchorMillis
import com.example.myapplication.reminders.retimeReminder
import com.example.myapplication.rhythm.CAT_EVENT
import com.example.myapplication.rhythm.CAT_FOCUS
import com.example.myapplication.rhythm.CAT_LEARNING
import com.example.myapplication.rhythm.CAT_PERSONAL
import com.example.myapplication.rhythm.LINK_TODO
import com.example.myapplication.rhythm.deleteBlock
import com.example.myapplication.rhythm.saveBlock
import com.example.myapplication.rhythm.sourceItems
import com.example.myapplication.todo.dayStart
import com.example.myapplication.todo.deleteTodo
import com.example.myapplication.todo.newTodo
import com.example.myapplication.todo.saveTodo
import com.example.myapplication.todo.todoReminderId
import java.util.TimeZone
import kotlinx.coroutines.flow.first

private const val HOUR_MS = 3_600_000L
private const val DAY_START = 8 * 60
private const val DAY_END = 22 * 60
private const val EVENING = 18 * 60
private const val STEP = 15
private val FLIGHT = Regex("\\b(?:flight|boarding pass|web check-?in|pnr)\\b", RegexOption.IGNORE_CASE)

/** One thing the plan would add: a task (reminding at [remindAt]), a stretch of time, or both together. [note] warns about a clash. */
class PlanStep(val todo: TodoEntity? = null, val remindAt: Long? = null, val block: TimeBlockEntity? = null, val note: String? = null) {
    val title get() = todo?.title ?: block!!.title
}

typealias Busy = Map<String, List<Pair<Int, Int>>> // ISO day to taken minutes

/** The free start nearest to [want] for [len] minutes: later that day first, then earlier. Null when nothing in [from]..[to] fits. */
fun freeSlot(taken: List<Pair<Int, Int>>, want: Int, len: Int, from: Int = DAY_START, to: Int = DAY_END): Int? {
    fun fits(s: Int) = s >= from && s + len <= to && taken.none { (a, b) -> s < b && a < s + len }
    return (want..to step STEP).firstOrNull(::fits) ?: (want downTo from step STEP).firstOrNull(::fits)
}

/** Somewhere to be in person at a set time. With a call link it is taken to be online. */
val MailItem.needsTravel get() = place != null && link == null && due?.hasTime == true && kind in setOf(MAIL_JOB, MAIL_MEETING, MAIL_EVENT)

/** What to do around one email. Only a proposal: nothing is saved here. Lengths nobody stated are the usual hour; [travelMin] is the user's own estimate. */
fun mailPlan(m: MailItem, busy: Busy, now: Long, zone: TimeZone = TimeZone.getDefault(), travelMin: Int = 0): List<PlanStep> {
    val out = mutableListOf<PlanStep>(); val today = isoDay(now, zone); val base = m.draft(); val title = base.title
    val status = m.job
    fun midnight(day: String) = dayStart(anchorMillis(day, null, zone)!!, zone)
    fun nine(day: String) = anchorMillis(day, null, zone)!!
    fun task(part: String, text: String, day: String) { out += PlanStep(newTodo(text, now, mailRef(m.id, part)).copy(notes = base.notes, dueAt = midnight(day)), nine(day).takeIf { it > now }) }
    fun block(part: String, text: String, day: String, start: Int, end: Int, category: String, link: TodoEntity? = null) =
        TimeBlockEntity(mailRef(m.id, part), day, start, end, text.take(200), category, link?.let { LINK_TODO }, link?.id, link?.title, null, base.notes, now, now)
    /** [len] minutes to get ready: the evening before, or else the same day before it starts. */
    fun prepare(text: String, len: Int, dueDay: String, startMin: Int, category: String) {
        val eve = plusDays(dueDay, -1); val nowMin = minuteOfDay(now, zone)
        fun earliest(day: String) = if (day == today) maxOf(DAY_START, (nowMin + 2 * STEP) / STEP * STEP) else DAY_START
        val (day, at) = (if (eve >= today) freeSlot(busy[eve].orEmpty(), maxOf(EVENING, earliest(eve)), len, earliest(eve))?.let { eve to it } else null)
            ?: freeSlot(busy[dueDay].orEmpty(), startMin - len - STEP, len, earliest(dueDay), startMin)?.let { dueDay to it } ?: return
        out += PlanStep(block = block("prep", text, day, at, at + len, category))
    }

    val due = m.due?.takeIf { it.at >= if (it.hasTime) now else dayStart(now, zone) }
    if (due == null) {
        val tomorrow = plusDays(today, 1)
        when {
            status == JobStatus.Offer -> task("do", "Reply to: $title", tomorrow)
            status == JobStatus.Applied || status == JobStatus.Viewed -> task("follow", "Follow up with ${m.company}", maxOf(tomorrow, plusDays(isoDay(m.receivedAt, zone), 7)))
            m.kind == MAIL_LEARNING -> freeSlot(busy[tomorrow].orEmpty(), EVENING, 30)?.let { out += PlanStep(block = block("learn", title, tomorrow, it, it + 30, CAT_LEARNING)) }
            m.kind == MAIL_FOLLOW_UP -> task("do", "Reply to: $title", tomorrow)
            m.kind == MAIL_SUBSCRIPTION -> task("do", "Keep or cancel: ${subscriptionName(m)}", tomorrow)
            else -> task("do", title, tomorrow)
        }
        return out
    }
    val day = isoDay(due.at, zone); val start = if (due.hasTime) minuteOfDay(due.at, zone) else DAY_START + 60
    val attend = due.hasTime && m.kind in setOf(MAIL_JOB, MAIL_MEETING, MAIL_EVENT) && status != JobStatus.Assessment
    // the thing itself
    val travel = if (attend && m.needsTravel) minOf(travelMin, start) else 0; val leave = start - travel
    val lead = when { attend -> maxOf(HOUR_MS, (travel + 30) * 60_000L); due.hasTime && m.kind == MAIL_TRAVEL -> 3 * HOUR_MS; else -> null }
    val remindAt = (if (lead != null) due.at - lead else if (due.hasTime) due.at - 24 * HOUR_MS else nine(plusDays(day, if (m.kind == MAIL_BILL || m.kind == MAIL_SUBSCRIPTION) -2 else -1)))
        .takeIf { it > now } ?: (if (due.hasTime) due.at else nine(day)).takeIf { it > now }
    val end = if (attend) start + (due.endAt?.let { ((it - due.at) / 60_000).toInt() }?.coerceIn(5, 24 * 60) ?: 60) else 0
    val clash = attend && busy[day].orEmpty().any { (a, b) -> start < b && a < end }
    val self = if (m.kind == MAIL_SUBSCRIPTION) base.copy(title = "Keep or cancel: ${subscriptionName(m)}".take(200)) else base
    out += PlanStep(self, remindAt, if (attend) block("self", self.title, day, start, end, CAT_EVENT, self) else null, if (clash) "Overlaps with something already in your day" else null)
    // around it
    when {
        status == JobStatus.Interview -> {
            prepare("Prepare: $title", 60, day, leave, CAT_FOCUS)
            task("follow", "Send a thank-you or follow up with ${m.company}", plusDays(day, 1))
        }
        status == JobStatus.Assessment -> prepare("Work on: $title", 90, day, start, CAT_FOCUS)
        m.kind == MAIL_MEETING && due.hasTime -> prepare("Prepare: $title", 30, day, leave, CAT_FOCUS)
        m.kind == MAIL_TRAVEL -> {
            prepare("Pack for: $title", 45, day, start, CAT_PERSONAL)
            if (FLIGHT.containsMatchIn(m.subject) && plusDays(day, -1) >= today) task("checkin", "Check in online: $title", plusDays(day, -1))
        }
    }
    if (travel > 0) out += PlanStep(block = block("travel", "Travel to: ${m.place}", day, leave, start, CAT_PERSONAL), // last, so changing the minutes keeps the other lines in place
        note = if (busy[day].orEmpty().any { (a, b) -> leave < b && a < start }) "Overlaps with something already in your day" else null)
    return out
}

/** The plan for [m], fitted around what the days already hold. */
suspend fun planFor(ctx: Context, m: MailItem, now: Long = System.currentTimeMillis(), travelMin: Int = 0): List<PlanStep> {
    val db = AppDatabase.get(ctx); val today = isoDay(now); val own = setOf(mailRef(m.id), mailRef(m.id, "self"), mailRef(m.id, "prep"), mailRef(m.id, "learn"), mailRef(m.id, "travel"))
    val days = listOfNotNull(plusDays(today, 1), m.due?.let { isoDay(it.at) }, m.due?.let { plusDays(isoDay(it.at), -1) }).distinct()
    val todos = db.todos().all(); val events = db.events().observeAll().first(); val slots = db.workouts().observeSlots().first(); val sessions = db.workouts().observeSessions().first()
    return mailPlan(m, days.associateWith { d ->
        val blocks = db.rhythm().blocksBetween(d, plusDays(d, 1)).filter { !it.skipped }
        blocks.filter { it.id !in own }.map { it.startMin to it.endMin } +
            sourceItems(d, blocks, todos, events, slots, sessions, Prefs.workoutOn(ctx)).filter { it.linkId !in own }.map { it.startMin to (it.endMin ?: (it.startMin + 60)) }
    }, now, travelMin = travelMin)
}

/** Saves the steps the user approved. Returns false if any could not be saved. */
suspend fun applyPlan(ctx: Context, ids: List<String>, steps: List<PlanStep>): Boolean {
    var ok = true
    for (s in steps) {
        s.todo?.let { t ->
            saveTodo(ctx, t, s.remindAt != null)
            if (s.remindAt != null) AppDatabase.get(ctx).reminders().get(todoReminderId(t.id))?.let { retimeReminder(ctx, it, s.remindAt) }
        }
        s.block?.let { if (saveBlock(ctx, it) != null) ok = false }
    }
    AppDatabase.get(ctx).emails().setHandled(ids); return ok
}

suspend fun undoPlan(ctx: Context, ids: List<String>, steps: List<PlanStep>) {
    steps.forEach { s -> s.block?.let { deleteBlock(ctx, it.id) }; s.todo?.let { deleteTodo(ctx, it.id) } }
    AppDatabase.get(ctx).emails().setOpen(ids)
}
