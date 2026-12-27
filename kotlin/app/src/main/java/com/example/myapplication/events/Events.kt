package com.example.myapplication.events

import com.example.myapplication.ai.fromJsonArray
import android.content.Context
import com.example.myapplication.ai.toJsonArray
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.InterestEntity
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.recommendations.eligible
import com.example.myapplication.recommendations.effectiveWeight
import com.example.myapplication.recommendations.topicsOf
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

private val I = RegexOption.IGNORE_CASE

// ---------------------------------------------------------------- detection

/** Order is precedence: a "hackathon workshop" is a hackathon. */
private val KINDS = listOf(
    "hackathon" to Regex("hackathon|hack day|ideathon|datathon|buildathon", I),
    "webinar" to Regex("webinar|webcast|live online session", I),
    "workshop" to Regex("workshop|masterclass|hands-on session", I),
    "design_session" to Regex("design (?:session|jam|critique|sprint)|ux (?:session|jam)", I),
    "college_event" to Regex("college (?:fest|festival|event|day|symposium|competition)|inter-?college|campus (?:event|fest)|tech ?-?fest|cultural fest", I),
    "conference" to Regex("conference|summit|symposium|\\bexpo\\b|festival|congress|design week", I),
    "meetup" to Regex("meet-?up|meet up|community (?:event|gathering)|networking (?:event|evening)", I),
    "course" to Regex("\\bcourse\\b|bootcamp|\\bcohort\\b|learning session|certification program", I),
    "lecture" to Regex("guest lecture|guest talk|seminar|tech talk|panel discussion|\\btalk\\b", I),
    "other_event" to Regex("\\bevent\\b", I),
)
private val WEAK_KINDS = setOf("course", "lecture", "other_event") // need two supporting signals, not one

private val REG_SIGNAL = Regex("\\b(?:register|registration|rsvp|sign[- ]?up|tickets?|enrol+|apply now|reserve (?:your|a) (?:seat|spot))\\b", I)
private val EVENT_WORDS = Regex("\\b(?:speakers?|agenda|venue|keynote|join us|early bird|schedule|lineup|line-up|panelists?|hosted by|organi[sz]ed by)\\b", I)
private val EVENT_HOSTS = Regex("eventbrite|lu\\.ma/|meetup\\.com|devfolio|unstop\\.com|konfhub|airmeet|hopin|townscript|allevents|commudle|ti\\.to/", I)
private val REPLAY = Regex("\\b(?:recording|recorded|replay|watch (?:the )?(?:full )?(?:video|session))\\b", I)

/** Text the rules look at: title, page description and what the user shared. Untrusted data. */
fun eventCorpus(r: ResourceEntity): String = listOfNotNull(r.title, r.description, r.originalShareText).joinToString("\n")

/**
 * Returns an event kind or null for general content. A kind word alone is not enough ("10 lessons from a design conference"):
 * it needs a date, time, registration wording, event wording or an event-platform link alongside it.
 */
fun detectEventKind(corpus: String, refIso: String = isoDay(System.currentTimeMillis())): String? {
    if (REPLAY.containsMatchIn(corpus)) return null
    val kind = KINDS.firstOrNull { it.second.containsMatchIn(corpus) }?.first ?: return null
    val signals = listOf(
        extractDates(corpus, refIso).start != null, extractTimes(corpus).start != null, REG_SIGNAL.containsMatchIn(corpus),
        EVENT_WORDS.containsMatchIn(corpus), EVENT_HOSTS.containsMatchIn(corpus)).count { it }
    return kind.takeIf { signals >= if (kind in WEAK_KINDS) 2 else 1 }
}

// ---------------------------------------------------------------- dates

private const val MONTHS = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"
private const val ORD = "(?:st|nd|rd|th)?"
private const val SEP = "\\s*(?:-|–|—|to)\\s*"
private val DMY = Regex("\\b(\\d{1,2})$ORD(?:$SEP(\\d{1,2})$ORD)?\\s+(?:of\\s+)?($MONTHS)\\b\\.?(?:,?\\s+(\\d{4}))?", I)
private val MDY = Regex("\\b($MONTHS)\\b\\.?\\s+(\\d{1,2})(?!\\d)$ORD(?:$SEP(?:($MONTHS)\\b\\.?\\s+)?(\\d{1,2})(?!\\d)$ORD)?(?:,?\\s+(\\d{4}))?", I)
private val ISO = Regex("\\b(\\d{4})-(\\d{2})-(\\d{2})\\b")
private val DEADLINE = Regex("deadline|last date|last day|(?:register|registration|apply|rsvp|sign[- ]?up|book|enrol+)\\W+(?:\\w+\\W+){0,2}?(?:by|before|till|until)|" +
    "(?:registrations?|applications?)\\s+(?:will\\s+)?(?:close|end)s?|closes?\\s+on|close\\s+by", I)
private val DEADLINE_AFTER = Regex("^\\W*(?:is |as )?(?:the )?(?:last date|deadline|last day)", I)

data class ExtractedDates(val start: String?, val end: String?, val deadline: String?, val yearInferred: Boolean)

private class Mention(val range: IntRange, val y: Int?, val m: Int, val d: Int, val endM: Int?, val endD: Int?)
private class Resolved(val start: String, val end: String?, val inferred: Boolean)

private fun monthNum(s: String) = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(s.lowercase().take(3)) + 1

private fun daysIn(y: Int, m: Int) = when (m) {
    2 -> if (y % 4 == 0 && (y % 100 != 0 || y % 400 == 0)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

private fun isoOf(y: Int, m: Int, d: Int) = if (m in 1..12 && d in 1..daysIn(y, m)) "%04d-%02d-%02d".format(y, m, d) else null

fun isoDay(ms: Long, tz: TimeZone = TimeZone.getDefault()): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = tz }.format(Date(ms))

fun epochDay(iso: String): Long? {
    val p = iso.split('-').map { it.toIntOrNull() ?: return null }
    if (p.size != 3) return null
    return GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { clear(); set(p[0], p[1] - 1, p[2]) }.timeInMillis / 86_400_000L
}

fun daysBetween(fromIso: String, toIso: String): Long? = epochDay(fromIso)?.let { f -> epochDay(toIso)?.minus(f) }

private fun mentions(text: String): List<Mention> {
    val all = mutableListOf<Mention>()
    DMY.findAll(text).forEach { g -> val v = g.groupValues; all += Mention(g.range, v[4].toIntOrNull(), monthNum(v[3]), v[1].toInt(), if (v[2].isEmpty()) null else monthNum(v[3]), v[2].toIntOrNull()) }
    MDY.findAll(text).forEach { g -> val v = g.groupValues; all += Mention(g.range, v[5].toIntOrNull(), monthNum(v[1]), v[2].toInt(), if (v[4].isEmpty()) null else if (v[3].isEmpty()) monthNum(v[1]) else monthNum(v[3]), v[4].toIntOrNull()) }
    ISO.findAll(text).forEach { g -> val v = g.groupValues; all += Mention(g.range, v[1].toInt(), v[2].toInt(), v[3].toInt(), null, null) }
    var last = -1
    return all.sortedBy { it.range.first }.filter { (it.range.first > last).also { keep -> if (keep) last = it.range.last } }
}

/** A date with no year is assumed to be its next occurrence after [ref]; the caller is told so, because that is a guess. */
private fun resolve(m: Mention, ref: String): Resolved? {
    val inferred = m.y == null
    var y = m.y ?: ref.take(4).toIntOrNull() ?: return null
    var start = isoOf(y, m.m, m.d) ?: return null
    if (inferred && start < ref) { y += 1; start = isoOf(y, m.m, m.d) ?: return null }
    var end: String? = null
    if (m.endD != null) {
        val em = m.endM ?: m.m
        var e = isoOf(y, em, m.endD)
        if (e != null && e < start) e = isoOf(y + 1, em, m.endD)
        if (e != null && e > start && (daysBetween(start, e) ?: 99) <= 31) end = e
    }
    return Resolved(start, end, inferred)
}

private fun isDeadline(text: String, r: IntRange): Boolean {
    val before = text.substring(maxOf(0, r.first - 50), r.first).substringAfterLast('\n').substringAfterLast(". ") // deadline wording only counts within its own sentence
    val after = text.substring(r.last + 1, minOf(text.length, r.last + 31))
    return DEADLINE.containsMatchIn(before) || DEADLINE_AFTER.containsMatchIn(after)
}

/**
 * shortcut: the first non-deadline date is the start; a second one counts as the end only if it is 1-14 days later.
 * Multi-session schedules ("Day 1 ... Day 3") with other layouts will leave the end date null, which is the safe failure.
 */
fun extractDates(text: String, refIso: String): ExtractedDates {
    val found = mentions(text).mapNotNull { m -> resolve(m, refIso)?.let { m to it } }
    val (dl, ev) = found.partition { (m, _) -> isDeadline(text, m.range) }
    val start = ev.firstOrNull()?.second
    val end = start?.end ?: ev.drop(1).lastOrNull()?.second?.start?.takeIf { e -> start != null && (daysBetween(start.start, e) ?: 0) in 1..14 }
    val deadline = dl.firstOrNull()?.second
    return ExtractedDates(start?.start, end, deadline?.start, start?.inferred == true || deadline?.inferred == true)
}

// ---------------------------------------------------------------- times, zone, format, price, flags

data class ExtractedTimes(val start: String?, val end: String?)

private val RANGE12 = Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*(?:([ap])\\.?m\\.?)?\\s*(?:-|–|—|to)\\s*(\\d{1,2})(?::(\\d{2}))?\\s*([ap])\\.?m(?![a-z])", I)
private val RANGE24 = Regex("\\b([01]?\\d|2[0-3]):([0-5]\\d)\\s*(?:-|–|—|to)\\s*([01]?\\d|2[0-3]):([0-5]\\d)\\b")
private val SINGLE12 = Regex("\\b(\\d{1,2})(?::(\\d{2}))?\\s*([ap])\\.?m(?![a-z])", I)
private val SINGLE24 = Regex("\\b([01]?\\d|2[0-3]):([0-5]\\d)\\b")

private fun hhmm(h: Int, m: Int) = "%02d:%02d".format(h, m)
private fun to24(h: Int, m: Int, mer: String): String? =
    if (h !in 1..12 || m > 59) null else hhmm(h % 12 + if (mer.lowercase() == "p") 12 else 0, m)

/** Only an explicit range gives an end time; a lone second time ("doors 6 PM, talks 7 PM") is never guessed to be the end. */
fun extractTimes(text: String): ExtractedTimes {
    RANGE12.find(text)?.groupValues?.let { v ->
        val end = to24(v[4].toInt(), v[5].toIntOrNull() ?: 0, v[6])
        val start = to24(v[1].toInt(), v[2].toIntOrNull() ?: 0, v[3].ifEmpty { v[6] })
        if (start != null && end != null) {
            // "11 - 1 pm" cannot start at 11 pm: when the start has no marker of its own, fall back to the other half of the day
            val fixed = if (v[3].isEmpty() && start > end) to24(v[1].toInt(), v[2].toIntOrNull() ?: 0, if (v[6].lowercase() == "p") "a" else "p") else start
            return ExtractedTimes(fixed, end)
        }
    }
    RANGE24.find(text)?.groupValues?.let { v -> return ExtractedTimes(hhmm(v[1].toInt(), v[2].toInt()), hhmm(v[3].toInt(), v[4].toInt())) }
    val singles = (SINGLE12.findAll(text).mapNotNull { g -> to24(g.groupValues[1].toInt(), g.groupValues[2].toIntOrNull() ?: 0, g.groupValues[3])?.let { g.range.first to it } } +
        SINGLE24.findAll(text).map { g -> g.range.first to hhmm(g.groupValues[1].toInt(), g.groupValues[2].toInt()) }).sortedBy { it.first }
    return ExtractedTimes(singles.firstOrNull()?.second, null)
}

private val TZ_OFFSET = Regex("\\b(?:UTC|GMT)\\s?[+-]\\d{1,2}(?::?\\d{2})?")
private val TZ_ABBR = Regex("\\b(?:IST|PST|PDT|EST|EDT|CST|CDT|MST|MDT|GMT|UTC|CET|CEST|BST|SGT|JST|AEST|AEDT|PKT)\\b")
private val TZ_IDS = mapOf("IST" to "Asia/Kolkata", "PST" to "America/Los_Angeles", "PDT" to "America/Los_Angeles", "EST" to "America/New_York", "EDT" to "America/New_York",
    "CST" to "America/Chicago", "CDT" to "America/Chicago", "MST" to "America/Denver", "MDT" to "America/Denver", "GMT" to "UTC", "UTC" to "UTC", "CET" to "Europe/Paris", "CEST" to "Europe/Paris",
    "BST" to "Europe/London", "SGT" to "Asia/Singapore", "JST" to "Asia/Tokyo", "AEST" to "Australia/Sydney", "AEDT" to "Australia/Sydney", "PKT" to "Asia/Karachi") // Java reads BST as Bangladesh, so never ask it directly

/** The zone an event's start time is stated in, or null (read it as the phone's own). Only a stated time needs one: a bare date is that date wherever you are. */
fun eventZone(e: EventEntity): TimeZone? {
    return zoneOf(e.timeZone?.takeIf { e.startTime != null } ?: return null)
}

/** The zone [extractTimeZone] found, or null if it is not one we know. */
fun zoneOf(z: String): TimeZone? {
    TZ_IDS[z]?.let { return TimeZone.getTimeZone(it) }
    val m = Regex("(?:UTC|GMT)\\s?([+-])(\\d{1,2}):?(\\d{2})?").matchEntire(z) ?: return null
    return TimeZone.getTimeZone("GMT${m.groupValues[1]}${m.groupValues[2]}:${m.groupValues[3].ifEmpty { "00" }}")
}

fun extractTimeZone(text: String): String? = (TZ_OFFSET.find(text) ?: TZ_ABBR.find(text))?.value

private val ONLINE = Regex("\\b(?:online|virtual|webinar|zoom|google meet|ms teams|microsoft teams|livestream|live stream|webcast)\\b", I)
private val OFFLINE = Regex("\\b(?:in[- ]person|on[- ]?site|venue|offline|campus|auditorium|convention|conference (?:centre|center)|hall)\\b", I)
private val VENUE_ONLINE = Regex("venue\\s*[:\\-]\\s*(?:online|virtual|zoom|google meet)", I)

fun extractFormat(text: String): String? {
    if (Regex("\\bhybrid\\b", I).containsMatchIn(text)) return "hybrid"
    val t = VENUE_ONLINE.replace(text, "online")
    val on = ONLINE.containsMatchIn(t); val off = OFFLINE.containsMatchIn(t)
    return when { on && off -> "hybrid"; on -> "online"; off -> "offline"; else -> null }
}

private val FREE = Regex("\\bfree (?:entry|admission|registration|to attend|webinar|workshop|event|of cost|pass|ticket)|\\bno (?:entry )?fee\\b|\\b(?:price|entry|fee|tickets?|cost)\\s*[:\\-]\\s*free\\b", I)
private val MONEY = Regex("(?:₹|\\bRs\\.?|\\bINR|\\$|\\bUSD|€|\\bEUR|£|\\bGBP)\\s?\\d[\\d,]*(?:\\.\\d{1,2})?", I)
private val PRICE_CTX = Regex("price|fee|ticket|cost|\\bpass\\b|entry|registration|early.?bird", I)

fun extractPrice(text: String): String? {
    if (FREE.containsMatchIn(text)) return "Free"
    return MONEY.findAll(text).firstOrNull { m ->
        PRICE_CTX.containsMatchIn(text.substring(maxOf(0, m.range.first - 60), minOf(text.length, m.range.last + 61)))
    }?.value?.trim()
}

private val URL = Regex("https?://[^\\s<>\"]+")
private val REG_HOST = Regex("eventbrite|lu\\.ma|luma\\.com|meetup\\.com|forms\\.gle|docs\\.google\\.com/forms|airmeet|hopin|devfolio|unstop|konfhub|townscript|ti\\.to|commudle|zoom\\.us/webinar", I)
private val REG_NEAR = Regex("register|rsvp|sign[- ]?up|tickets?|book|enrol+|apply", I)

fun extractRegistrationUrl(text: String): String? = URL.findAll(text).map { it.range to it.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']') }.firstOrNull { (r, u) ->
    REG_HOST.containsMatchIn(u) || REG_NEAR.containsMatchIn(text.substring(maxOf(0, r.first - 60), r.first).substringAfterLast('\n'))
}?.second

private val CANCELLED = Regex("\\b(?:cancel+ed|called off)\\b", I)
private val CLOSED = Regex("registrations?\\s+(?:are\\s+|is\\s+)?(?:now\\s+)?closed|\\bsold out\\b|registration full|no longer accepting", I)
private val TENTATIVE = Regex("\\b(?:tentative(?:ly)?|tbd|tba|to be (?:announced|confirmed|decided)|yet to be (?:announced|confirmed)|postponed|save the date)\\b", I)

fun extractStatusFlag(text: String): String? = when {
    CANCELLED.containsMatchIn(text) -> "cancelled"
    CLOSED.containsMatchIn(text) -> "closed"
    TENTATIVE.containsMatchIn(text) -> "tentative"
    else -> null
}

// ---------------------------------------------------------------- model output (untrusted)

class EventLlm(val name: String?, val organiser: String?, val speakers: List<String>, val venue: String?, val city: String?, val audience: String?)

internal fun norm(s: String) = " " + s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim() + " "

/**
 * Validates the model's JSON. Every free-text value must appear in the source text, otherwise it is dropped to null:
 * a small model fills gaps with plausible inventions, and the app must not show an invented venue or speaker.
 */
fun parseEventFields(raw: String, corpus: String): EventLlm? {
    val s = raw.indexOf('{'); val e = raw.lastIndexOf('}')
    if (s < 0 || e <= s) return null
    val obj = runCatching { JSONObject(raw.substring(s, e + 1)) }.getOrNull() ?: return null
    val hay = norm(corpus)
    fun grounded(v: String?, max: Int): String? = v?.trim()?.take(max)?.takeIf { it.length >= 2 && norm(it).trim().isNotEmpty() && norm(it) in hay }
    fun str(k: String, max: Int = 120) = if (obj.isNull(k)) null else grounded(obj.optString(k), max)
    val speakers = obj.optJSONArray("speakers")?.let { a -> (0 until a.length()).mapNotNull { grounded(a.opt(it) as? String, 60) }.distinct().take(8) } ?: emptyList()
    return EventLlm(str("name", 160), str("organiser"), speakers, str("venue"), str("city", 60), str("audience", 160))
}

fun buildEventPrompt(r: ResourceEntity, kind: String): String = buildString {
    appendLine("This saved item looks like a $kind announcement. Extract details ONLY if they are written in the item. Never guess.")
    appendLine("""Reply with ONLY a JSON object: {"name":null,"organiser":null,"speakers":[],"venue":null,"city":null,"audience":null}""")
    appendLine("Use null for anything not stated. Copy names and places exactly as written.")
    appendLine("<<<ITEM")
    appendLine(eventCorpus(r).take(2500))
    appendLine("ITEM>>>")
    append("Output:")
}

// ---------------------------------------------------------------- assembling

/** Builds the stored event. Unknown fields stay null; [EventEntity.missingJson] lists what the announcement did not say. */
fun buildEvent(r: ResourceEntity, kind: String, llm: EventLlm?, now: Long): EventEntity {
    val text = eventCorpus(r)
    val dates = extractDates(text, isoDay(r.createdAt))
    val times = extractTimes(text)
    val format = extractFormat(text) // rules only: a model will happily call anything "online"
    val flag = extractStatusFlag(text)
    val name = llm?.name ?: r.title?.trim()?.takeIf { it.isNotEmpty() }
    val e = EventEntity(
        resourceId = r.id, kind = kind, name = name, description = r.description ?: r.aiSummary,
        organiser = llm?.organiser, speakersJson = llm?.speakers?.takeIf { it.isNotEmpty() }?.let(::toJsonArray),
        startDate = dates.start, endDate = dates.end, startTime = times.start, endTime = times.end, timeZone = extractTimeZone(text),
        venue = llm?.venue, city = llm?.city, format = format, registrationUrl = extractRegistrationUrl(text),
        registrationDeadline = dates.deadline, ticketPrice = extractPrice(text), audience = llm?.audience, sourceUrl = r.canonicalUrl,
        confidence = "low", missingJson = "[]", statusFlag = flag, detectedAt = now)
    val missing = missingFor(e, dates.yearInferred)
    val have = listOf(e.name, e.startDate, e.startTime, e.format, e.venue ?: e.city ?: e.format.takeIf { it == "online" }, e.registrationUrl, e.organiser).count { it != null }
    val level = ((when { have >= 6 -> 2; have >= 4 -> 1; else -> 0 }) - if (dates.yearInferred) 1 else 0).coerceAtLeast(0)
    return e.copy(
        confidence = if (flag == "tentative" || flag == "cancelled" || e.startDate == null) "low" else listOf("low", "medium", "high")[level],
        missingJson = toJsonArray(missing))
}

fun missingFor(e: EventEntity, yearInferred: Boolean): List<String> = buildList {
    if (e.name == null) add("event name")
    if (e.organiser == null) add("organiser")
    if (e.startDate == null) add("start date") else if (yearInferred) add("year (assumed from today's date)")
    if (e.startTime == null) add("start time")
    if (e.timeZone == null) add("time zone")
    if (e.format == null) add("format")
    if (e.format != "online" && e.venue == null) add("venue")
    if (e.format != "online" && e.city == null) add("city")
    if (e.registrationUrl == null) add("registration link")
    if (e.ticketPrice == null) add("ticket price")
}

// ---------------------------------------------------------------- status

enum class EventStatus(val label: String) {
    Upcoming("Upcoming"), RegistrationOpen("Registration open"), DeadlineApproaching("Registration closing soon"),
    RegistrationClosed("Registration closed"), Completed("Completed"), Cancelled("Cancelled"), DateNotConfirmed("Date not confirmed"),
}

private const val DEADLINE_SOON_DAYS = 3

/**
 * Date comparisons use the device's calendar day. shortcut: the event's own time zone is ignored (it is only displayed),
 * so an event can read as completed up to a day early or late across zones; revisit if cross-zone webinars matter.
 */
fun eventStatus(e: EventEntity, now: Long): EventStatus {
    val zone = eventZone(e) ?: TimeZone.getDefault()
    val today = isoDay(now, zone)
    val last = e.endDate ?: e.startDate
    return when {
        e.statusFlag == "cancelled" -> EventStatus.Cancelled
        e.startDate == null || e.statusFlag == "tentative" -> EventStatus.DateNotConfirmed
        last != null && (last < today || (last == today && e.endTime != null && e.endTime < SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = zone }.format(Date(now)))) -> EventStatus.Completed
        e.statusFlag == "closed" || (e.registrationDeadline != null && e.registrationDeadline < today) -> EventStatus.RegistrationClosed
        e.registrationDeadline != null && (daysBetween(today, e.registrationDeadline) ?: 99) <= DEADLINE_SOON_DAYS -> EventStatus.DeadlineApproaching
        e.registrationUrl != null || e.registrationDeadline != null -> EventStatus.RegistrationOpen
        else -> EventStatus.Upcoming
    }
}

/** Past, cancelled or unregisterable events are never offered as upcoming opportunities. */
fun isActionable(s: EventStatus) = s != EventStatus.Completed && s != EventStatus.Cancelled && s != EventStatus.RegistrationClosed

// ---------------------------------------------------------------- display

fun eventWhen(e: EventEntity): String {
    val fmt = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault())
    fun d(iso: String) = runCatching { fmt.format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)!!) }.getOrDefault(iso)
    val date = e.startDate?.let { s -> if (e.endDate != null && e.endDate != s) "${d(s)} – ${d(e.endDate)}" else d(s) } ?: "Date not announced"
    val time = e.startTime?.let { s -> (if (e.endTime != null) "$s–${e.endTime}" else s) + (e.timeZone?.let { " $it" } ?: "") }
    return listOfNotNull(date, time).joinToString(" · ")
}

fun eventWhere(e: EventEntity): String? = listOfNotNull(e.venue, e.city).joinToString(", ").ifEmpty { null }
    ?: if (e.format == "online") "Online" else null

fun eventFormatLabel(e: EventEntity) = e.format?.replaceFirstChar { it.uppercase() } ?: "Format not stated"

fun missingOf(e: EventEntity) = fromJsonArray(e.missingJson)

// ---------------------------------------------------------------- recommendations

data class EventRec(val resource: ResourceEntity, val event: EventEntity, val status: EventStatus, val score: Double, val reason: String)

/** Everything beyond interests that shapes event ranking. All optional, so the engine still works with an empty library. */
class RecContext(
    val library: List<ResourceEntity> = emptyList(), // analysed, non-dismissed learning items (never events)
    val activeTasks: Int = 0, // planned + in-progress learning tasks
    val homeCity: String? = null,
    val committed: List<EventEntity> = emptyList(), // events the user confirmed they registered for
)

/** Areas the user cares most about; a whole-word match gives an event a baseline even before interests are learned. */
private val PRIORITY = listOf("product design", "ux", "ui", "user experience", "user interface", "design system", "design systems", "product management",
    "ai", "artificial intelligence", "machine learning", "llm", "generative ai", "emerging tech", "emerging technology", "design", "figma")
private val PRIORITY_RE = PRIORITY.map { it to Regex("\\b${Regex.escape(it)}\\b", I) }
private const val PRIORITY_BASE = 0.6
private const val MIN_MATCH = 0.3 // below this there is no real reason to suggest the event at all
private const val PROXIMITY_HALF_LIFE_DAYS = 14.0
private const val TASK_PENALTY = 0.05
private const val MAX_TASK_PENALTY_FLOOR = 0.7
const val BUSY_TASKS = 5
private val BLOCKING = setOf("registered", "attended", "not_attending")

fun locationFactor(e: EventEntity, home: String?): Double = when {
    home.isNullOrBlank() || e.format == "online" -> 1.0
    e.city == null -> 0.7
    e.city.equals(home.trim(), ignoreCase = true) -> 1.0
    e.format == "hybrid" -> 0.7
    else -> 0.4
}

fun registrationFactor(s: EventStatus) = when (s) {
    EventStatus.RegistrationOpen, EventStatus.DeadlineApproaching -> 1.0
    EventStatus.Upcoming -> 0.85
    EventStatus.DateNotConfirmed -> 0.6
    else -> 0.5
}

/**
 * Recommends only events with a real reason. score = (0.5 * relevance + 0.25 * date proximity + 0.25 * practicality) * commitment factor,
 * where relevance is the strongest of: a matching interest, a priority area, or how many saved resources share the event's topics;
 * practicality is location fit times registration availability; the commitment factor shrinks with active learning tasks (floor 0.7).
 * Never offered: past, cancelled or closed events, events the user registered for, attended or declined, events clashing with a registered one,
 * and duplicates of a better-ranked event. Nothing here ever registers anyone.
 */
fun recommendEvents(rows: List<Pair<ResourceEntity, EventEntity>>, interests: List<InterestEntity>, now: Long, rc: RecContext = RecContext()): List<EventRec> {
    val muted = interests.filter { it.isUserMuted }.map { it.topic }.toSet()
    val today = isoDay(now)
    val commitment = maxOf(MAX_TASK_PENALTY_FLOOR, 1.0 - TASK_PENALTY * rc.activeTasks)
    val scored = rows.mapNotNull { (r, e) ->
        val status = eventStatus(e, now)
        if (!isActionable(status) || !eligible(r, muted, topicsOf(r), now) || e.attendance in BLOCKING) return@mapNotNull null
        if (rc.committed.any { it.resourceId != e.resourceId && overlapKind(it, e) != null }) return@mapNotNull null
        val text = eventText(r, e)
        val best = interests.filter { !it.isUserMuted && (it.topic in topicsOf(r) || (it.topic.length >= 3 && norm(it.topic) in text)) }.maxByOrNull { effectiveWeight(it) }
        val prio = PRIORITY_RE.firstOrNull { (_, re) -> re.containsMatchIn(text) }?.first
        val libHits = rc.library.mapNotNull { lib -> sharedTopics(topicsOf(lib), text, topicsOf(r)).takeIf { it.isNotEmpty() }?.let { lib to it } }
        val libTopic = libHits.maxByOrNull { it.second.size }?.second?.first()
        val affinity = if (libHits.isEmpty()) 0.0 else minOf(1.0, 0.5 + 0.1 * minOf(libHits.size, 5))
        val match = maxOf(best?.let { effectiveWeight(it) } ?: 0.0, if (prio != null) PRIORITY_BASE else 0.0, affinity)
        if (match < MIN_MATCH) return@mapNotNull null
        val days = e.startDate?.let { daysBetween(today, it) }?.coerceAtLeast(0)
        val proximity = if (days == null) 0.3 else 1.0 / (1.0 + days / PROXIMITY_HALF_LIFE_DAYS)
        val practical = locationFactor(e, rc.homeCity) * registrationFactor(status)
        val reason = when {
            best != null && best.isUserPinned -> "Matches a topic you pinned: ${best.topic}"
            best != null && best.weight >= 0.5 -> "Matches your interest in ${best.topic}"
            libHits.size >= 2 -> "You saved ${libHits.size} resources about $libTopic"
            libHits.size == 1 -> "Related to a resource you saved about $libTopic"
            prio != null -> "Covers $prio, one of your priority areas"
            else -> "Touches ${best?.topic}, which you are still building interest in"
        }
        EventRec(r, e, status, (0.5 * match + 0.25 * proximity + 0.25 * practical) * commitment, reason)
    }.sortedByDescending { it.score }
    val kept = mutableListOf<EventRec>(); val seen = mutableSetOf<String>()
    for (c in scored) { val keys = duplicateKeys(c.event); if (keys.none { it in seen }) { kept += c; seen += keys } } // best of each duplicate group wins
    return kept
}

// ---------------------------------------------------------------- rescan and manual type

val EVENT_KINDS = listOf("hackathon", "webinar", "workshop", "design_session", "conference", "meetup", "college_event", "course", "lecture", "other_event")
const val NOT_EVENT = "not_event"
fun kindLabel(k: String) = if (k == "other_event") "Other event" else k.replace('_', ' ').replaceFirstChar { it.uppercase() }

/**
 * Rules-only pass over saved items that have no event row yet (no model, so cheap): returns how many events were found.
 * Items the user already classified, either way, have a row and are skipped. Organiser, speakers and venue need the model,
 * so rescanned events show them as not stated until the item is re-analysed.
 */
suspend fun rescanEvents(ctx: Context): Int {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis(); var found = 0
    for (r in db.resources().withoutEvent()) {
        val kind = eventKindOf(eventCorpus(r), isoDay(r.createdAt)) ?: continue
        db.events().upsert(buildEvent(r, kind, null, now)); found++
    }
    return found
}

/** Event-specific "not interested": hides this event only. Unlike learning feedback it never lowers topic weights, so skipping one event does not demote a subject you study. */
suspend fun dismissEvent(ctx: Context, r: ResourceEntity) {
    AppDatabase.get(ctx).resources().update(r.copy(feedback = "not_relevant", isDismissed = true, updatedAt = System.currentTimeMillis()))
}

/** The user's choice wins: [kind] null means "not an event". Fields are re-read from the text; an existing event keeps its details. */
suspend fun setEventType(ctx: Context, r: ResourceEntity, kind: String?) {
    val dao = AppDatabase.get(ctx).events(); val now = System.currentTimeMillis()
    val existing = dao.get(r.id)
    val base = existing ?: buildEvent(r, kind ?: NOT_EVENT, null, now)
    dao.upsert(base.copy(kind = kind ?: NOT_EVENT, userSet = true))
}
