package com.example.myapplication.rhythm

import android.content.Context
import com.example.myapplication.data.ActivitySessionEntity
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.DailyReflectionEntity
import com.example.myapplication.data.ExperienceRating
import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.profile.Prefs
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_PARTIAL
import java.util.GregorianCalendar
import java.util.TimeZone
import kotlinx.coroutines.flow.first
import kotlin.math.abs

// What myPal learns from your own entries, on the phone. No model is trained: each finding is plain arithmetic over your ratings,
// check-ins and activities, worked out again whenever it is read, so new entries count at once and deleted ones are forgotten.
// The on-device model then reasons over these findings (askAboutMe), and your "Helpful" / "Not for me" tunes what gets suggested.

/** Each side of a comparison needs this many entries, so 2 good mornings never become a "pattern". */
const val MIN_EACH = 5
private const val GAP = 0.8 // on a 1..5 rating
private const val LIFT_GAP = 0.5 // on the 1..5 mood and energy check-in
private const val DAY_MS = 86_400_000L
const val LEARN_DAYS = 90
const val SUGGEST_FROM = 0.3f

/** 0 morning (5:00–12:00), 1 afternoon (12:00–17:00), 2 evening (the rest). */
fun partOfDay(minute: Int) = when (minute % (24 * 60)) { in 300 until 720 -> 0; in 720 until 1020 -> 1; else -> 2 }
val PART_NAMES = listOf("morning", "afternoon", "evening")
val PART_START = listOf(9 * 60, 14 * 60, 19 * 60)

/**
 * One finding. key is stable for the same finding, so "Not true" and feedback stick to it. time: [best] and [worst] are parts of the day;
 * lift: [lift] is how much higher (or lower) the evening check-in is on days with [category].
 */
data class Pattern(val key: String, val text: String, val basis: String, val category: String, val strength: Double,
                   val best: Int? = null, val worst: Int? = null, val lift: Double = 0.0, val example: String? = null, val bestMin: Int? = null)

private fun f1(v: Double) = "%.1f".format(v)
/** 9:00 AM: the same words the app uses, so the model has an exact time to repeat. */
fun clock12(min: Int) = "%d:%02d %s".format(((min / 60) % 12).let { if (it == 0) 12 else it }, min % 60, if ((min / 60) % 24 < 12) "AM" else "PM")
private fun minuteIn(ms: Long, zone: TimeZone) = GregorianCalendar(zone).apply { timeInMillis = ms }.let { it.get(11) * 60 + it.get(12) }

private class Dim(val key: String, val get: (ExperienceRating) -> Int?, val say: (cat: String, best: String, b: String, worst: String, w: String) -> String)
private val DIMS = listOf(
    Dim("presence", { it.presence }) { c, best, b, worst, w -> "You're most present in $c in the $best ($b of 5), least in the $worst ($w)." },
    Dim("clarity", { it.clarity }) { c, best, b, worst, w -> "$c leaves you clearest in the $best ($b of 5), least in the $worst ($w)." },
    Dim("fulfilment", { it.fulfilment }) { c, best, b, worst, w -> "$c feels most worthwhile in the $best ($b of 5), least in the $worst ($w)." },
)
private class Rated(val part: Int, val minute: Int, val value: Int)

/** For each kind of activity, the part of the day that rates clearly better than another; only the strongest of the three questions. */
fun timePatterns(sessions: List<ActivitySessionEntity>, zone: TimeZone): List<Pattern> =
    sessions.filter { it.endAt != null && it.rating != null }.groupBy { it.category }.mapNotNull { (cat, list) ->
        DIMS.mapNotNull { d ->
            val parts = list.mapNotNull { s -> d.get(s.rating!!)?.let { v -> minuteIn(s.startAt, zone).let { m -> Rated(partOfDay(m), m, v) } } }
                .groupBy { it.part }.filterValues { it.size >= MIN_EACH }
            fun avg(r: List<Rated>) = r.map { it.value }.average()
            val best = parts.maxByOrNull { avg(it.value) } ?: return@mapNotNull null
            val worst = parts.minByOrNull { avg(it.value) }!!
            val gap = avg(best.value) - avg(worst.value)
            val usual = best.value.map { it.minute }.sorted()[best.value.size / 2] / 15 * 15 // the middle start time of the good ones
            if (gap < GAP) null else Pattern("time:$cat:${d.key}",
                d.say(categoryLabel(cat), PART_NAMES[best.key], f1(avg(best.value)), PART_NAMES[worst.key], f1(avg(worst.value))) + " The good ones usually start around ${clock12(usual)}.",
                "From ${best.value.size} ${PART_NAMES[best.key]} and ${worst.value.size} ${PART_NAMES[worst.key]} ratings.", cat, gap, best.key, worst.key, bestMin = usual)
        }.maxByOrNull { it.strength }
    }

/**
 * Kinds of activity whose days end with a clearly different evening check-in. A day counts if an activity of that kind started then
 * (and wasn't stopped), or, for workouts, a workout was logged.
 * shortcut: it compares days, it can't tell cause from coincidence (and an evening check-in can come before a late activity); the text says "on days with", never "because".
 */
fun liftPatterns(sessions: List<ActivitySessionEntity>, workouts: List<WorkoutSessionEntity>, moods: List<MoodEntryEntity>, zone: TimeZone): List<Pattern> {
    val evenings = moods.filter { it.slot == "evening" }
    if (evenings.size < 2 * MIN_EACH) return emptyList()
    val done = sessions.filter { it.endAt != null && it.outcome != OUTCOME_STOPPED }
    val daysOf = done.groupBy { it.category }.mapValues { (_, v) -> v.map { isoDay(it.startAt, zone) }.toSet() }.toMutableMap()
    val logged = workouts.filter { it.status == STATUS_DONE || it.status == STATUS_PARTIAL }.map { it.date }
    if (logged.isNotEmpty()) daysOf[CAT_WORKOUT] = daysOf[CAT_WORKOUT].orEmpty() + logged
    return daysOf.mapNotNull { (cat, days) ->
        val (with, without) = evenings.partition { it.date in days }
        if (with.size < MIN_EACH || without.size < MIN_EACH) return@mapNotNull null
        listOf<Pair<String, (MoodEntryEntity) -> Int>>("mood" to { it.mood }, "energy" to { it.energy }).mapNotNull { (what, get) ->
            val a = with.map(get).average(); val b = without.map(get).average(); val d = a - b
            if (abs(d) < LIFT_GAP) null else Pattern("lift:$cat:$what",
                "On days with ${categoryLabel(cat)}, your evening $what is ${if (d > 0) "higher" else "lower"}: ${f1(a)} against ${f1(b)}.",
                "From ${with.size} evening check-ins on those days and ${without.size} on others.", cat, abs(d), lift = d,
                example = done.filter { it.category == cat }.groupingBy { it.title }.eachCount().maxByOrNull { it.value }?.key)
        }.maxByOrNull { it.strength }
    }
}

/** The kinds of activity you rate most and least worthwhile, when they clearly differ. */
fun worthPattern(sessions: List<ActivitySessionEntity>): Pattern? {
    val avg = sessions.filter { it.endAt != null }.mapNotNull { s -> s.rating?.fulfilment?.let { s.category to it } }
        .groupBy({ it.first }, { it.second }).filterValues { it.size >= MIN_EACH }.mapValues { it.value.average() }
    if (avg.size < 2) return null
    val top = avg.entries.maxBy { it.value }; val low = avg.entries.minBy { it.value }
    if (top.value - low.value < GAP) return null
    return Pattern("worth:${top.key}:${low.key}", "${categoryLabel(top.key)} feels the most worthwhile (${f1(top.value)} of 5); ${categoryLabel(low.key)} the least (${f1(low.value)}).",
        "From fulfilment ratings, at least $MIN_EACH for each.", top.key, top.value - low.value)
}

fun findPatterns(sessions: List<ActivitySessionEntity>, workouts: List<WorkoutSessionEntity>, moods: List<MoodEntryEntity>, zone: TimeZone = TimeZone.getDefault()) =
    (timePatterns(sessions, zone) + liftPatterns(sessions, workouts, moods, zone) + listOfNotNull(worthPattern(sessions))).sortedByDescending { it.strength }

/** Your findings from the last [LEARN_DAYS] days, read fresh from the database. Blocking: call off the main thread. */
suspend fun learnedPatterns(ctx: Context, now: Long = System.currentTimeMillis()): List<Pattern> {
    val db = AppDatabase.get(ctx); val from = now - LEARN_DAYS * DAY_MS; val fromDay = isoDay(from)
    return findPatterns(db.rhythm().sessionsBetween(from, now + 1), db.workouts().sessions().filter { it.date >= fromDay }, db.moods().since(fromDay))
}

/** "Helpful" raises how readily a finding is suggested from; one "Not for me" drops it below [SUGGEST_FROM]. */
fun nudged(weight: Float, helpful: Boolean) = (weight + if (helpful) 0.15f else -0.25f).coerceIn(0f, 1f)

/** Findings you haven't marked "Not true" and still want suggestions from. */
fun suggestable(ctx: Context, ps: List<Pattern>) = ps.filter { !Prefs.patternHidden(ctx, it.key) && Prefs.patternWeight(ctx, it.key) >= SUGGEST_FROM }

/** A time finding for this kind of block when the block sits in the part of the day that has gone worst. */
fun timeHint(ps: List<Pattern>, category: String, startMin: Int) =
    ps.firstOrNull { it.key.startsWith("time:") && it.category == category && it.worst == partOfDay(startMin) }

/** Kinds of activity that come with better evenings, strongest first. */
fun lifters(ps: List<Pattern>) = ps.filter { it.key.startsWith("lift:") && it.lift > 0 }.sortedByDescending { it.lift }

// ---------------------------------------------------------------- what the on-device model is told

private fun clockText(min: Int) = "%d:%02d".format((min / 60) % 24, min % 60)

private fun ratingText(r: ExperienceRating?) = r?.let {
    listOfNotNull(it.presence?.let { v -> "presence $v" }, it.clarity?.let { v -> "clarity $v" }, it.fulfilment?.let { v -> "fulfilment $v" },
        it.ratingNote?.let { n -> "note: ${n.take(80)}" }).joinToString(", ")
}?.takeIf { it.isNotEmpty() }

/**
 * Your findings, tomorrow's plan, then recent days newest first, cut at [max] characters so the small on-device model can take it all.
 * Only what you entered goes in; it never leaves the phone.
 */
fun personalNotes(patterns: List<Pattern>, sessions: List<ActivitySessionEntity>, moods: List<MoodEntryEntity>, reflections: List<DailyReflectionEntity>,
                  tomorrow: List<TimeBlockEntity>, today: String, now: Long, zone: TimeZone = TimeZone.getDefault(), max: Int = 2400,
                  advice: List<String> = emptyList(), experiments: List<String> = emptyList()): String = buildString {
    appendLine("Findings from the user's own data:")
    if (patterns.isEmpty()) appendLine("- Nothing certain yet (each finding needs at least $MIN_EACH entries on each side).")
    patterns.take(6).forEach { appendLine("- ${it.text}") }
    if (advice.isNotEmpty()) { appendLine("Suggestions myPal is showing (the user accepts or declines them in the app; nothing changes by itself):"); advice.take(4).forEach { appendLine("- $it") } }
    if (experiments.isNotEmpty()) { appendLine("Routine experiments:"); experiments.take(3).forEach { appendLine("- $it") } }
    tomorrow.filter { !it.skipped }.sortedBy { it.startMin }.takeIf { it.isNotEmpty() }
        ?.let { appendLine("Planned for tomorrow: " + it.joinToString("; ") { b -> "${clockText(b.startMin)}-${clockText(b.endMin)} ${b.title} (${categoryLabel(b.category)})" }) }
    appendLine("Recent days, newest first (ratings and check-ins are 1-5):")
    val byDay = sessions.filter { it.endAt != null }.groupBy { isoDay(it.startAt, zone) }
    val days = (byDay.keys + moods.map { it.date } + reflections.map { it.date }).filter { it <= today }.distinct().sortedDescending()
    for (d in days) {
        val parts = moods.filter { it.date == d }.sortedBy { it.slot != "morning" }.map { "${it.slot} mood ${it.mood}, energy ${it.energy}" } +
            byDay[d].orEmpty().sortedBy { it.startAt }.map { s ->
                "${clockText(minuteIn(s.startAt, zone))} ${categoryLabel(s.category)} \"${s.title.take(40)}\" ${durationText(activeMs(s, now))}" + (ratingText(s.rating)?.let { " ($it)" } ?: "")
            } + reflections.filter { it.date == d }.flatMap { r -> listOfNotNull(r.wentWell?.let { "went well: ${it.take(80)}" }, r.drained?.let { "drained: ${it.take(80)}" }) }
        val line = "$d: " + parts.joinToString("; ")
        if (length + line.length + 1 > max) break
        appendLine(line)
    }
}.trimEnd()

/** [personalNotes] from the database: findings you haven't marked "Not true" and the last 14 days. */
suspend fun personalNotes(ctx: Context, now: Long = System.currentTimeMillis()): String {
    val db = AppDatabase.get(ctx); val dao = db.rhythm(); val today = isoDay(now); val from = now - 14 * DAY_MS
    val tomorrow = com.example.myapplication.dashboard.plusDays(today, 1)
    return personalNotes(learnedPatterns(ctx, now).filter { !Prefs.patternHidden(ctx, it.key) }, dao.sessionsBetween(from, now + 1), db.moods().since(isoDay(from)),
        dao.reflectionsBetween(isoDay(from), tomorrow), dao.blocksBetween(tomorrow, com.example.myapplication.dashboard.plusDays(tomorrow, 1)), today, now,
        advice = currentAdvice(ctx, now).map { "${it.title}. Why: ${it.why}" },
        experiments = dao.observeExperiments().first().sortedByDescending { it.startDate }.take(3).map { x ->
            "${x.routineTitle}: tried \"${x.change.take(80)}\" from ${x.startDate} (${x.status}). " + experimentResult(x, dao.routines().firstOrNull { it.id == x.routineId }, x.routineId?.let { dao.sessionsOfRoutine(it) }.orEmpty(), today)
        })
}
