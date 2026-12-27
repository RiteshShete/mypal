package com.example.myapplication.events

import android.content.Context
import com.example.myapplication.ai.toJsonArray
import com.example.myapplication.ai.fromJsonArray
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.reminders.reconcileReminders
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale

// ---------------------------------------------------------------- status look

/** How loud a status chip is. Success = open for registration, Warning = closing soon, Error = cancelled; everything that is over or unknown is Muted. */
enum class Tone { Primary, Success, Warning, Error, Muted }

fun statusTone(s: EventStatus) = when (s) {
    EventStatus.Upcoming -> Tone.Primary
    EventStatus.RegistrationOpen -> Tone.Success
    EventStatus.DeadlineApproaching -> Tone.Warning
    EventStatus.Cancelled -> Tone.Error
    EventStatus.RegistrationClosed, EventStatus.Completed, EventStatus.DateNotConfirmed -> Tone.Muted
}

// ---------------------------------------------------------------- grouping for the Events screen

typealias EventRow = Pair<ResourceEntity, EventEntity>

class EventGroups(val saved: List<EventRow>, val upcoming: List<EventRow>, val past: List<EventRow>)

private val SAVED = setOf("saved", "interested", "registered")
private val DONE = setOf("attended", "not_attending")

/**
 * Saved = you saved, showed interest or registered, and the event is still ahead. Upcoming = everything else still actionable (undated last).
 * Past = completed, cancelled, registration closed, attended or "not attending". Events you marked "not interested" are left out entirely.
 */
fun groupEvents(rows: List<EventRow>, now: Long): EventGroups {
    val saved = mutableListOf<EventRow>(); val upcoming = mutableListOf<EventRow>(); val past = mutableListOf<EventRow>()
    for (row in rows) {
        val (r, e) = row
        if (r.isDismissed) continue
        when {
            !isActionable(eventStatus(e, now)) || e.attendance in DONE -> past += row
            e.attendance in SAVED -> saved += row
            else -> upcoming += row
        }
    }
    val ahead = compareBy<EventRow>({ it.second.startDate ?: "9999-99-99" }, { it.second.startTime ?: "" })
    return EventGroups(saved.sortedWith(ahead), upcoming.sortedWith(ahead), past.sortedByDescending { it.second.startDate ?: "" })
}

fun isSaved(e: EventEntity) = e.attendance != null && e.attendance != "not_attending"

// ---------------------------------------------------------------- Today / this week

enum class Focus(val label: String) { Today("Today"), Week("This week") }

fun weekStartIso(iso: String): String {
    val d = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso) ?: return iso
    val c = GregorianCalendar().apply { firstDayOfWeek = Calendar.MONDAY; time = d; set(Calendar.DAY_OF_WEEK, Calendar.MONDAY) }
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.time)
}

/** Pins lapse by themselves: a pin for another day or week counts as no pin. */
fun focusOf(e: EventEntity, todayIso: String): Focus? = when {
    e.focusDay == todayIso -> Focus.Today
    e.focusWeek != null && e.focusWeek == weekStartIso(todayIso) -> Focus.Week
    else -> null
}

/** Pinned events that are still worth showing (not over, cancelled, closed, attended or declined), "Today" ones first, then by date. */
fun focusedEvents(rows: List<EventRow>, now: Long): List<Triple<ResourceEntity, EventEntity, Focus>> {
    val today = isoDay(now)
    return rows.mapNotNull { (r, e) ->
        val f = focusOf(e, today) ?: return@mapNotNull null
        if (r.isDismissed || !isActionable(eventStatus(e, now)) || e.attendance in DONE) null else Triple(r, e, f)
    }.sortedWith(compareBy({ it.third.ordinal }, { it.second.startDate ?: "9999-99-99" }, { it.second.startTime ?: "" }))
}

suspend fun toggleFocus(ctx: Context, e: EventEntity, which: Focus, now: Long = System.currentTimeMillis()) {
    val today = isoDay(now); val week = weekStartIso(today)
    val moved = when (which) {
        Focus.Today -> e.copy(focusDay = if (e.focusDay == today) null else today)
        Focus.Week -> e.copy(focusWeek = if (e.focusWeek == week) null else week)
    }
    AppDatabase.get(ctx).events().upsert(moved)
}

// ---------------------------------------------------------------- editing details by hand

/** What the user typed in the edit sheet. Blank means "not stated". */
class EventEdit(
    val name: String, val organiser: String, val speakers: String, val venue: String, val city: String, val format: String?,
    val registrationUrl: String, val registrationDeadline: String, val ticketPrice: String,
)

/** Either the updated event or a message per field. Nothing is saved when there is any error. */
class EditResult(val event: EventEntity?, val errors: Map<String, String>)

private fun validIso(s: String): Boolean = Regex("\\d{4}-\\d{2}-\\d{2}").matches(s) && epochDay(s)?.let { isoDay(it * 86_400_000L, java.util.TimeZone.getTimeZone("UTC")) } == s
private val HTTP = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

/** Only what the user typed is stored, marked user-set so re-analysis never overwrites it. Date and time are changed with the existing date picker. */
fun applyEventEdit(e: EventEntity, ed: EventEdit): EditResult {
    val errors = mutableMapOf<String, String>()
    fun t(s: String, max: Int = 200) = s.trim().take(max).ifEmpty { null }
    val url = t(ed.registrationUrl, 500)?.also { if (!HTTP.matches(it)) errors["url"] = "Must start with http:// or https://" }
    val deadline = t(ed.registrationDeadline)?.also { if (!validIso(it)) errors["deadline"] = "Use the format YYYY-MM-DD" }
    if (ed.format != null && ed.format !in setOf("online", "offline", "hybrid")) errors["format"] = "Unknown format"
    if (errors.isNotEmpty()) return EditResult(null, errors)
    val speakers = ed.speakers.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(20).map { it.take(100) }
    val moved = e.copy(
        name = t(ed.name), organiser = t(ed.organiser), speakersJson = speakers.takeIf { it.isNotEmpty() }?.let(::toJsonArray),
        venue = t(ed.venue), city = t(ed.city), format = ed.format, registrationUrl = url, registrationDeadline = deadline,
        ticketPrice = t(ed.ticketPrice, 60), userSet = true)
    return EditResult(moved.copy(missingJson = toJsonArray(missingFor(moved, false))), emptyMap())
}

suspend fun saveEventEdit(ctx: Context, moved: EventEntity) {
    AppDatabase.get(ctx).events().upsert(moved)
    reconcileReminders(ctx) // a changed deadline moves its reminders
}

fun speakersText(e: EventEntity) = fromJsonArray(e.speakersJson).joinToString(", ")
