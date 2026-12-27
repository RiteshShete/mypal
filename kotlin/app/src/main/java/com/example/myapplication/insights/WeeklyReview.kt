package com.example.myapplication.insights

import com.example.myapplication.data.ActivitySessionEntity
import com.example.myapplication.data.ExperienceRating
import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.RoutineEntity
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.dashboard.plusDays
import com.example.myapplication.events.isoDay
import com.example.myapplication.mood.ENERGY_LABELS
import com.example.myapplication.mood.MOOD_LABELS
import com.example.myapplication.rhythm.OUTCOME_STOPPED
import com.example.myapplication.rhythm.Pattern
import com.example.myapplication.rhythm.activeMsWithin
import com.example.myapplication.rhythm.categoryLabel
import com.example.myapplication.rhythm.durationText
import com.example.myapplication.rhythm.followedDays
import com.example.myapplication.rhythm.plannedMs
import com.example.myapplication.rhythm.putOff
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

// The weekly review: plain, deterministic arithmetic over what is stored on the phone. Nothing is estimated or sent anywhere.
// Every insight says how many records it rests on, says "not enough yet" below its minimum, and carries those records for inspection.

/** Below these, an insight says what is missing instead of drawing a conclusion. */
const val MIN_RATINGS = 3
const val MIN_CHECK_INS = 3
const val MIN_PER_ACTIVITY = 3
const val MIN_REPEATS = 2

/** One stored record an insight rests on, shown when the user inspects it. */
data class Evidence(val day: String, val text: String)

/**
 * One insight about a week. [support] records of kind [unit] back it; when [enough] is false, [lines] only say what is missing.
 * [key] is stable across weeks, so hiding it for one week doesn't hide it for another.
 */
data class Insight(val key: String, val title: String, val lines: List<String>, val support: Int, val unit: String, val enough: Boolean, val evidence: List<Evidence>)

/** Everything stored about one week, Monday [start] to the next Monday; [from] and [to] are those midnights as instants. */
class WeekData(
    val start: String,
    val from: Long,
    val to: Long,
    val blocks: List<TimeBlockEntity>,
    val sessions: List<ActivitySessionEntity>,
    val moods: List<MoodEntryEntity>,
    val routines: List<RoutineEntity>,
) {
    val end: String get() = plusDays(start, 7)
}

fun weeklyReview(w: WeekData, today: String, now: Long, zone: TimeZone = TimeZone.getDefault()): List<Insight> = listOf(
    plannedVsActual(w, now, zone), timeByCategory(w, now, zone), experience(w, zone), moodAndEnergy(w),
    routineConsistency(w, today, zone), postponed(w, today), satisfaction(w, zone),
)

/** The longer view: findings over the last 90 days, each already held to its own minimum of entries. */
fun longerTermPatterns(ps: List<Pattern>) = Insight("patterns", "Patterns over the last 90 days",
    ps.map { "${it.text} ${it.basis}" }.ifEmpty { listOf("Nothing certain yet: each pattern needs at least 5 entries on each side.") },
    ps.size, if (ps.size == 1) "pattern" else "patterns", ps.isNotEmpty(), emptyList())

// ---------------------------------------------------------------- the insights

fun plannedVsActual(w: WeekData, now: Long, zone: TimeZone): Insight {
    val plans = w.blocks.filter { !it.skipped }
    val started = w.sessions.mapNotNull { it.blockId }.toSet()
    val planned = plans.sumOf { plannedMs(it) }; val actual = w.sessions.sumOf { activeMsWithin(it, w.from, w.to, now) }
    val cats = (plans.map { it.category } + w.sessions.map { it.category }).distinct()
    val lines = listOf("Planned ${durationText(planned)} in ${plural(plans.size, "block")}; recorded ${durationText(actual)} in ${plural(w.sessions.size, "session")}.") +
        (if (plans.isNotEmpty()) listOf("${plans.count { it.id in started }} of ${plural(plans.size, "planned block")} were started.") else emptyList()) +
        cats.map { c ->
            "${categoryLabel(c)}: planned ${durationText(plans.filter { it.category == c }.sumOf { plannedMs(it) })}, " +
                "actual ${durationText(w.sessions.filter { it.category == c }.sumOf { activeMsWithin(it, w.from, w.to, now) })}"
        }
    val evidence = plans.sortedWith(compareBy({ it.date }, { it.startMin })).map { Evidence(it.date, "Planned: ${it.title} · ${durationText(plannedMs(it))} · ${if (it.id in started) "started" else "not started"}") } +
        w.sessions.map { sessionEvidence(it, w, now, zone) }
    val enough = plans.isNotEmpty() || w.sessions.isNotEmpty()
    return Insight("planned", "Planned and actual time", if (enough) lines else listOf("Nothing planned or recorded this week."),
        plans.size + w.sessions.size, "plans and sessions", enough, evidence)
}

fun timeByCategory(w: WeekData, now: Long, zone: TimeZone): Insight {
    val byCat = w.sessions.groupBy { it.category }.mapValues { (_, v) -> v.sumOf { activeMsWithin(it, w.from, w.to, now) } }.filterValues { it > 0 }
    val total = byCat.values.sum()
    val lines = byCat.entries.sortedByDescending { it.value }.map { (c, ms) -> "${categoryLabel(c)}: ${durationText(ms)} (${(ms * 100 / total)}%)" }
    return Insight("categories", "Where the time went", lines.ifEmpty { listOf("No sessions recorded this week.") },
        w.sessions.size, "sessions", total > 0, w.sessions.map { sessionEvidence(it, w, now, zone) })
}

fun experience(w: WeekData, zone: TimeZone): Insight {
    val rated = w.sessions.filter { it.endAt != null && it.rating != null }
    fun line(name: String, get: (ExperienceRating) -> Int?): Pair<String, Boolean> {
        val v = rated.mapNotNull { get(it.rating!!) }
        return if (v.size >= MIN_RATINGS) "$name: ${f1(v.average())} of 5 (${plural(v.size, "rating")})" to true
        else "$name: not enough yet (${v.size} of $MIN_RATINGS ratings)" to false
    }
    val lines = listOf(line("Presence") { it.presence }, line("Clarity") { it.clarity }, line("Fulfilment") { it.fulfilment })
    return Insight("experience", "How activities felt", lines.map { it.first }, rated.size, "rated sessions", lines.any { it.second },
        rated.map { Evidence(isoDay(it.startAt, zone), "${it.title} · ${ratingText(it.rating!!)}") })
}

fun moodAndEnergy(w: WeekData): Insight {
    val enough = w.moods.size >= MIN_CHECK_INS
    val lines = if (!enough) listOf("Not enough check-ins yet (${w.moods.size} of $MIN_CHECK_INS).") else
        w.moods.groupBy { it.slot }.toSortedMap(compareBy { it != "morning" }).map { (slot, e) ->
            "${slot.replaceFirstChar { it.uppercase() }}s: mood ${f1(e.map { it.mood }.average())}, energy ${f1(e.map { it.energy }.average())} (${plural(e.size, "check-in")})"
        } + w.moods.filter { it.slot == "evening" }.takeIf { it.size >= MIN_CHECK_INS }?.let { ev ->
            val hi = ev.maxBy { it.mood }; val lo = ev.minBy { it.mood }
            if (hi.mood == lo.mood) listOf("Your evening mood was the same each day.") else listOf("Best evening: ${dayName(hi.date)} (${MOOD_LABELS[hi.mood - 1].lowercase()}); lowest: ${dayName(lo.date)} (${MOOD_LABELS[lo.mood - 1].lowercase()}).")
        }.orEmpty()
    return Insight("mood", "Mood and energy", lines, w.moods.size, "check-ins", enough,
        w.moods.sortedWith(compareBy({ it.date }, { it.slot != "morning" })).map {
            Evidence(it.date, "${it.slot}: mood ${MOOD_LABELS[it.mood - 1].lowercase()}, energy ${ENERGY_LABELS[it.energy - 1].lowercase()}" + (it.note?.let { n -> " · “${n.take(60)}”" } ?: ""))
        })
}

/**
 * Of the days each routine was due this week (since it was made, up to today), how many had a session in its block.
 * shortcut: only routines that are on now are counted, as on/off history isn't kept; keep that history if paused weeks need judging.
 */
fun routineConsistency(w: WeekData, today: String, zone: TimeZone): Insight {
    val last = minOf(plusDays(w.end, -1), today)
    val rows = w.routines.filter { it.active }.mapNotNull { r ->
        val from = maxOf(w.start, isoDay(r.createdAt, zone)); if (from > last) return@mapNotNull null
        val blockIds = w.blocks.filter { it.routineId == r.id }.map { it.id }.toSet()
        val days = w.sessions.filter { it.blockId in blockIds }.map { isoDay(it.startAt, zone) }.toSet()
        val (done, due) = followedDays(r.daysMask, days, from, last)
        if (due == 0) null else Triple(r, done, due)
    }
    val due = rows.sumOf { it.third }
    return Insight("routines", "Routine consistency",
        rows.map { (r, done, d) -> "${r.title}: $done of ${plural(d, "day")}" }.ifEmpty { listOf("No routine was due this week.") },
        due, "routine days", rows.isNotEmpty(),
        w.blocks.filter { b -> b.routineId != null && rows.any { it.first.id == b.routineId } && b.date <= last }.sortedBy { it.date }.map { b ->
            Evidence(b.date, "${b.title}: " + when { b.skipped -> "skipped"; w.sessions.any { it.blockId == b.id } -> "done"; else -> "not started" })
        })
}

/**
 * Plans put off at least [MIN_REPEATS] times this week, grouped by name: skipped, or their day passed without being started.
 * shortcut: moving a plan to another day isn't recorded, so moves aren't counted; add a counter column to time_blocks if they should be.
 */
fun postponed(w: WeekData, today: String): Insight {
    val started = w.sessions.mapNotNull { it.blockId }.toSet()
    val offs = w.blocks.filter { putOff(it, started, today) }
    val groups = offs.groupBy { it.title.trim().lowercase() }.values.filter { it.size >= MIN_REPEATS }.sortedByDescending { it.size }
    val lines = groups.map { g ->
        g.first().title + ": " + listOfNotNull(g.count { it.skipped }.takeIf { it > 0 }?.let { "skipped ${times(it)}" },
            g.count { !it.skipped }.takeIf { it > 0 }?.let { "not started ${times(it)}" }).joinToString(", ")
    }
    return Insight("postponed", "Put off more than once", lines.ifEmpty { listOf("Nothing was put off more than once.") }, offs.size, "plans put off",
        w.blocks.isNotEmpty(), offs.sortedBy { it.date }.map { Evidence(it.date, it.title + ": " + if (it.skipped) "skipped" else "not started") })
}

/** Activities (by name) rated more fulfilling than others, each with at least [MIN_PER_ACTIVITY] ratings. Which came first isn't known. */
fun satisfaction(w: WeekData, zone: TimeZone): Insight {
    val rated = w.sessions.filter { it.endAt != null && it.outcome != OUTCOME_STOPPED && it.rating?.fulfilment != null }
    val groups = rated.groupBy { it.title.trim().lowercase() }.values.filter { it.size >= MIN_PER_ACTIVITY }
        .map { g -> g to g.map { it.rating!!.fulfilment!! }.average() }.sortedByDescending { it.second }
    val enough = groups.size >= 2
    val lines = if (!enough) listOf("Not enough to compare yet: needs 2 activities with $MIN_PER_ACTIVITY fulfilment ratings each (${groups.size} so far).")
    else groups.take(3).map { (g, avg) -> "${g.first().title}: fulfilment ${f1(avg)} of 5 (${plural(g.size, "session")})" } +
        "These went together with higher ratings; that doesn't show the activity caused them."
    return Insight("satisfaction", "Most fulfilling activities", lines, groups.sumOf { it.first.size }, "rated sessions", enough,
        groups.flatMap { it.first }.map { Evidence(isoDay(it.startAt, zone), "${it.title} · fulfilment ${it.rating!!.fulfilment}") })
}

// ---------------------------------------------------------------- wording

private fun f1(v: Double) = "%.1f".format(v)
private fun plural(n: Int, word: String) = "$n $word${if (n == 1) "" else "s"}"
private fun times(n: Int) = if (n == 1) "once" else "$n times"
private fun ratingText(r: ExperienceRating) =
    listOfNotNull(r.presence?.let { "presence $it" }, r.clarity?.let { "clarity $it" }, r.fulfilment?.let { "fulfilment $it" }).joinToString(", ").ifEmpty { "only older answers" }
private fun sessionEvidence(s: ActivitySessionEntity, w: WeekData, now: Long, zone: TimeZone) =
    Evidence(isoDay(s.startAt, zone), "${s.title.ifBlank { categoryLabel(s.category) }} · ${durationText(activeMsWithin(s, w.from, w.to, now))}" + if (s.endAt == null) " · still going" else "")

// SimpleDateFormat isn't thread-safe, so each call makes its own
fun dayName(iso: String): String = runCatching { SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)!!) }.getOrDefault(iso)
