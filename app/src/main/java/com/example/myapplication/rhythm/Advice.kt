package com.example.myapplication.rhythm

import android.content.Context
import com.example.myapplication.dashboard.plusDays
import com.example.myapplication.data.ActivitySessionEntity
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.RoutineEntity
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.mood.minuteOfDay
import com.example.myapplication.profile.Prefs
import com.example.myapplication.todo.rescheduleTodo
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_PARTIAL
import com.example.myapplication.workout.setAllSlotTimes
import java.util.TimeZone
import java.util.UUID

// Small, evidence-backed changes myPal can suggest. Each one says why (the numbers it rests on) and exactly what it would change;
// nothing changes until the user taps Accept. Plain arithmetic over the user's own records, on the phone.

private const val DAY_MS = 86_400_000L
const val USUAL_DAYS = 7    // days with activity needed before "your usual day" means anything
const val PUT_OFF_TIMES = 3 // in the last 14 days

/** Exactly what accepting a suggestion does. Every change is one the user could also make by hand, and can undo by hand. */
sealed interface Change {
    data class MoveRoutine(val routineId: String, val title: String, val fromMin: Int, val toMin: Int) : Change
    data class MoveBlock(val blockId: String, val title: String, val date: String, val fromMin: Int, val toMin: Int) : Change
    data class ShortenBlock(val blockId: String, val title: String, val date: String, val fromLen: Int, val toLen: Int) : Change
    data class SkipBlock(val blockId: String, val title: String, val date: String) : Change
    data class AddRest(val date: String, val startMin: Int, val endMin: Int) : Change
    data class MoveWorkouts(val fromMin: Int, val toMin: Int) : Change
    data class MoveTask(val taskId: String, val title: String, val toDay: String) : Change
}

/** One suggestion. [why] is the evidence in words, [basis] how many records it rests on; [patternKey] links it to a finding, so feedback tunes that too. */
data class Advice(val key: String, val title: String, val why: String, val basis: String, val change: Change, val patternKey: String? = null)

fun changeText(c: Change): String = when (c) {
    is Change.MoveRoutine -> "Moves the routine “${c.title}” from ${clock12(c.fromMin)} to ${clock12(c.toMin)}, from today. Days you edited by hand and past days stay."
    is Change.MoveBlock -> "Moves “${c.title}” on ${c.date} from ${clock12(c.fromMin)} to ${clock12(c.toMin)}."
    is Change.ShortenBlock -> "Makes “${c.title}” on ${c.date} ${c.toLen} min instead of ${c.fromLen}."
    is Change.SkipBlock -> "Marks “${c.title}” on ${c.date} as skipped. You can bring it back from the day's timeline."
    is Change.AddRest -> "Adds a rest block on ${c.date}, ${clock12(c.startMin)}–${clock12(c.endMin)}."
    is Change.MoveWorkouts -> "Moves your workout days from ${clock12(c.fromMin)} to ${clock12(c.toMin)}, and their reminders with them."
    is Change.MoveTask -> "Moves the task “${c.title}” to ${c.toDay}, same time."
}

/** Everything the suggestions read. [now] decides "today"; [restAsked] is true when the user asked for more rest today. */
class AdviceInput(
    val now: Long, val zone: TimeZone, val patterns: List<Pattern>, val routines: List<RoutineEntity>, val blocks: List<TimeBlockEntity>,
    val sessions: List<ActivitySessionEntity>, val workouts: List<WorkoutSessionEntity>, val slots: List<WorkoutSlotEntity>,
    val moods: List<MoodEntryEntity>, val todos: List<TodoEntity>, val restAsked: Boolean,
)

fun findAdvice(i: AdviceInput): List<Advice> =
    timeAdvice(i) + listOfNotNull(workoutTimeAdvice(i)) + putOffAdvice(i) + overloadAdvice(i) + listOfNotNull(taskLoadAdvice(i), restAdvice(i))

private fun median(v: List<Int>) = v.sorted()[v.size / 2]
private fun len(b: TimeBlockEntity) = b.endMin - b.startMin

/** A finding says this kind of activity goes better at another time, and a routine (else an upcoming plan) sits in the worse part of the day. */
fun timeAdvice(i: AdviceInput): List<Advice> {
    val today = isoDay(i.now, i.zone); val nowMin = minuteOfDay(i.now, i.zone); val started = i.sessions.mapNotNull { it.blockId }.toSet()
    return i.patterns.filter { it.key.startsWith("time:") && it.bestMin != null && it.worst != null }.mapNotNull { p ->
        val to = p.bestMin!!; val why = "${p.text} ${p.basis}"
        i.routines.firstOrNull { it.active && it.category == p.category && partOfDay(it.startMin) == p.worst }?.let { r ->
            return@mapNotNull Advice("time:${p.key}:${r.id}:$to", "Try “${r.title}” around ${clock12(to)}", why, p.basis, Change.MoveRoutine(r.id, r.title, r.startMin, to), p.key)
        }
        i.blocks.filter { b -> b.category == p.category && !b.skipped && b.id !in started && b.routineId == null && partOfDay(b.startMin) == p.worst &&
            b.date >= today && b.date <= plusDays(today, 7) && (b.date > today || minOf(b.startMin, to) > nowMin) } // never into the past
            .minWithOrNull(compareBy({ it.date }, { it.startMin }))?.let { b ->
                Advice("time:${p.key}:${b.id}:$to", "Move “${b.title}” to ${clock12(to)}?", why, p.basis, Change.MoveBlock(b.id, b.title, b.date, b.startMin, to), p.key)
            }
    }
}

/** Your workout reminders are set for one time, but most workouts you logged with a time happened in another part of the day. */
fun workoutTimeAdvice(i: AdviceInput): Advice? {
    if (i.slots.isEmpty()) return null
    val planned = median(i.slots.map { it.minutes })
    val timed = i.workouts.filter { (it.status == STATUS_DONE || it.status == STATUS_PARTIAL) && it.timeMinutes != null }.sortedByDescending { it.date }.take(20)
    if (timed.size < MIN_EACH) return null
    val part = timed.groupBy { partOfDay(it.timeMinutes!!) }.maxBy { it.value.size }
    if (part.key == partOfDay(planned) || part.value.size * 10 < timed.size * 7) return null // 70% or more elsewhere
    val to = median(part.value.map { it.timeMinutes!! }) / 15 * 15
    val basis = "${part.value.size} of your last ${timed.size} timed workouts."
    return Advice("wslot:$to", "Move workout reminders to ${clock12(to)}?",
        "Your workouts are planned for ${clock12(planned)}, but ${part.value.size} of the last ${timed.size} you logged with a time were in the ${PART_NAMES[part.key]}, usually around ${clock12(to)}.",
        basis, Change.MoveWorkouts(planned, to))
}

/** The same plan skipped or let pass [PUT_OFF_TIMES]+ times in 14 days, with another one coming up: offer a smaller version of the next one. */
fun putOffAdvice(i: AdviceInput): List<Advice> {
    val today = isoDay(i.now, i.zone); val from = plusDays(today, -14); val started = i.sessions.mapNotNull { it.blockId }.toSet()
    val off = i.blocks.filter { it.date in from..<today && putOff(it, started, today) }.groupBy { it.title.trim().lowercase() }
    return off.filterValues { it.size >= PUT_OFF_TIMES }.mapNotNull { (name, missed) ->
        val next = i.blocks.filter { it.title.trim().lowercase() == name && it.date >= today && !it.skipped && it.id !in started && len(it) >= 30 }
            .minWithOrNull(compareBy({ it.date }, { it.startMin })) ?: return@mapNotNull null
        val to = (len(next) / 2 / 15 * 15).coerceAtLeast(15)
        val skipped = missed.count { it.skipped }
        Advice("putoff:$name", "Make “${next.title}” smaller?",
            "“${next.title}” was put off ${missed.size} times in the last 14 days ($skipped skipped, ${missed.size - skipped} not started). A shorter first step is often easier to start.",
            "${missed.size} plans in 14 days.", Change.ShortenBlock(next.id, next.title, next.date, len(next), to))
    }
}

/** Today (if it's still ahead) or tomorrow has clearly more planned than you usually record in a day: offer to skip the last plan of that day. */
fun overloadAdvice(i: AdviceInput): List<Advice> {
    val today = isoDay(i.now, i.zone); val nowMin = minuteOfDay(i.now, i.zone)
    val perDay = i.sessions.filter { it.endAt != null && it.startAt >= i.now - 28 * DAY_MS }.groupBy { isoDay(it.startAt, i.zone) }
        .filterKeys { it < today }.mapValues { (_, v) -> (v.sumOf { activeMs(it, i.now) } / 60_000).toInt() }
    if (perDay.size < USUAL_DAYS) return emptyList()
    val usual = median(perDay.values.toList()); val started = i.sessions.mapNotNull { it.blockId }.toSet()
    return listOf(today, plusDays(today, 1)).mapNotNull { d ->
        val plans = i.blocks.filter { it.date == d && !it.skipped }; val planned = plans.sumOf { len(it) }
        if (planned < usual * 3 / 2 || planned - usual < 60) return@mapNotNull null
        val last = plans.filter { it.id !in started && (d > today || it.startMin > nowMin) }.maxByOrNull { it.startMin } ?: return@mapNotNull null
        Advice("overload:$d", "${if (d == today) "Today" else "Tomorrow"} looks full",
            "${durationText(planned * 60_000L)} is planned in ${plans.size} blocks; on the last ${perDay.size} days with activity you usually recorded about ${durationText(usual * 60_000L)}.",
            "${perDay.size} days of activity.", Change.SkipBlock(last.id, last.title, d))
    }
}

/** Tomorrow has clearly more tasks due than you usually finish in a day: offer to move the least important one a day later. */
fun taskLoadAdvice(i: AdviceInput): Advice? {
    val today = isoDay(i.now, i.zone); val tomorrow = plusDays(today, 1)
    val perDay = i.todos.mapNotNull { t -> t.completedAt?.takeIf { it >= i.now - 28 * DAY_MS }?.let { isoDay(it, i.zone) } }.groupingBy { it }.eachCount()
    if (perDay.size < USUAL_DAYS) return null
    val usual = median(perDay.values.toList())
    val due = i.todos.filter { it.completedAt == null && it.dueAt != null && isoDay(it.dueAt, i.zone) == tomorrow }
    if (due.size < 4 || due.size < usual * 3 / 2 || due.size < usual + 2) return null
    val t = due.minWith(compareBy({ it.priority }, { -(it.dueAt ?: 0) }))
    return Advice("tasks:$tomorrow", "Tomorrow has ${due.size} tasks due",
        "On the ${perDay.size} days you finished tasks in the last 4 weeks, you usually finished $usual. “${t.title}” is the least important of tomorrow's.",
        "${perDay.size} days of finished tasks.", Change.MoveTask(t.id, t.title, plusDays(tomorrow, 1)))
}

/** Only when asked: the first free half hour for rest, today if the evening is still ahead, else tomorrow. */
fun restAdvice(i: AdviceInput): Advice? {
    if (!i.restAsked) return null
    val today = isoDay(i.now, i.zone); val nowMin = minuteOfDay(i.now, i.zone)
    fun gap(d: String, from: Int): Int? {
        val busy = i.blocks.filter { it.date == d && !it.skipped }
        return generateSequence((from + 14) / 15 * 15) { it + 15 }.takeWhile { it <= 21 * 60 + 30 }.firstOrNull { s -> busy.none { it.startMin < s + 30 && s < it.endMin } }
    }
    val (d, s) = gap(today, maxOf(nowMin + 15, 12 * 60))?.let { today to it } ?: (plusDays(today, 1) to (gap(plusDays(today, 1), 12 * 60) ?: return null))
    val energy = i.moods.filter { it.date >= plusDays(today, -7) }.map { it.energy }
    val why = "You asked for more rest." + if (energy.size >= 3) " Your energy averaged ${"%.1f".format(energy.average())} of 5 over your last ${energy.size} check-ins." else ""
    return Advice("rest:$today", "A half hour of rest", why, if (energy.size >= 3) "${energy.size} check-ins." else "Your request.", Change.AddRest(d, s, s + 30))
}

// ---------------------------------------------------------------- reading, answering, applying

suspend fun adviceInput(ctx: Context, now: Long = System.currentTimeMillis()): AdviceInput {
    val db = AppDatabase.get(ctx); val dao = db.rhythm(); val today = isoDay(now)
    ensureRoutineBlocks(ctx, today)
    return AdviceInput(now, TimeZone.getDefault(), suggestable(ctx, learnedPatterns(ctx, now)), dao.routines(),
        dao.blocksBetween(plusDays(today, -14), plusDays(today, 8)), dao.sessionsBetween(now - 28 * DAY_MS, now + 1),
        db.workouts().sessions(), if (Prefs.workoutOn(ctx)) db.workouts().slots() else emptyList(), db.moods().since(plusDays(today, -7)),
        db.todos().all(), Prefs.restAsked(ctx) == today)
}

/** Suggestions the user hasn't turned down: "Not for me" hides one for good, "Not now" until tomorrow, and an accepted one doesn't come back. */
suspend fun currentAdvice(ctx: Context, now: Long = System.currentTimeMillis()): List<Advice> {
    val today = isoDay(now)
    Prefs.pruneOld(ctx, plusDays(today, -30), plusDays(today, -56))
    return findAdvice(adviceInput(ctx, now)).filter { a -> Prefs.adviceState(ctx, a.key).let { it == null || (it.startsWith("later:") && it.removePrefix("later:") < today) } }
}

const val ADVICE_ACCEPTED = "accepted"
const val ADVICE_REJECTED = "rejected"

/** Records the answer; "later:<date>" for Not now. A finding behind a suggestion is tuned by the answer too. */
fun answerAdvice(ctx: Context, a: Advice, answer: String) {
    Prefs.setAdviceState(ctx, a.key, answer)
    if (a.patternKey != null && !answer.startsWith("later:")) Prefs.nudgePattern(ctx, a.patternKey, answer == ADVICE_ACCEPTED)
}

/** Makes the change, only after the user accepted it. Returns a problem in words, or null. */
suspend fun applyChange(ctx: Context, c: Change): String? {
    val dao = AppDatabase.get(ctx).rhythm(); val now = System.currentTimeMillis()
    val gone = "That plan is gone."
    // not ?.let { } ?: — a successful save returns null, which would read as "gone"
    return when (c) {
        is Change.MoveRoutine -> { val r = dao.routines().firstOrNull { it.id == c.routineId } ?: return "That routine is gone."
            saveRoutine(ctx, r.copy(startMin = c.toMin, endMin = c.toMin + (r.endMin - r.startMin))) }
        is Change.MoveBlock -> { val b = dao.block(c.blockId) ?: return gone; saveBlock(ctx, b.copy(startMin = c.toMin, endMin = c.toMin + len(b))) }
        is Change.ShortenBlock -> { val b = dao.block(c.blockId) ?: return gone; saveBlock(ctx, b.copy(endMin = b.startMin + c.toLen)) }
        is Change.SkipBlock -> { val b = dao.block(c.blockId) ?: return gone; saveBlock(ctx, b.copy(skipped = true)) }
        is Change.AddRest -> saveBlock(ctx, TimeBlockEntity(UUID.randomUUID().toString(), c.date, c.startMin, c.endMin, "Rest", CAT_REST, createdAt = now, updatedAt = now))
        is Change.MoveWorkouts -> { setAllSlotTimes(ctx, c.toMin); null }
        is Change.MoveTask -> {
            val t = AppDatabase.get(ctx).todos().get(c.taskId)?.takeIf { it.completedAt == null && it.dueAt != null } ?: return "That task is done or gone."
            rescheduleTodo(ctx, t, t.dueAt!! + DAY_MS, t.dueHasTime); null // shortcut: +24 h, an hour off across a DST change; use a calendar day if that matters
        }
    }
}
