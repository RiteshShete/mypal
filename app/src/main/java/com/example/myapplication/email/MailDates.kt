package com.example.myapplication.email

import com.example.myapplication.events.daysBetween
import com.example.myapplication.events.extractDates
import com.example.myapplication.events.extractTimeZone
import com.example.myapplication.events.extractTimes
import com.example.myapplication.events.isoDay
import com.example.myapplication.events.zoneOf
import com.example.myapplication.reminders.anchorMillis
import com.example.myapplication.todo.dayStart
import com.example.myapplication.voice.extractWhen
import java.util.TimeZone

private const val GUESSED_YEAR_MAX_DAYS = 180
private const val EVIDENCE_MAX = 240

private val I = RegexOption.IGNORE_CASE
private val ACTION = Regex("\\b(?:bills?|invoice|payment|dues?(?! to\\b)|emi|premium|recharge|renew(?:al|s)?|expir(?:y|es?|ing)|appointment|interview|assessment|meeting|invitation|" +
    "booking|reservation|tickets?|flight|train|pnr|check-?in|trip|exam|assignment|submission|submit|registration|kyc|trial|subscription|consultation|demo|webinar|workshop|masterclass|hackathon|meet-?up|conference|seminar)\\b", I)
private val DONE = Regex("\\b(?:received|receipt|paid|payment (?:was |is )?successful|declined|cancell?ed|delivered|refund(?:ed)?)\\b|^accepted:", I)
private val PROMO = Regex("\\b(?:sale|discounts?|deals?|cashback|coupons?|(?:special|limited|exclusive|festive|great|best) offers?|offer (?:ends|valid|expires))\\b|% ?off\\b", I)
private val DAY_WORD = Regex("\\b(?:today|tonight|tomorrow|in \\d+ (?:days?|weeks?)|(?:mon|tues|wednes|thurs|fri|satur|sun)day)\\b", I)
private val NUMERIC = Regex("(?<![\\d/.-])(\\d{1,2})([/.-])(\\d{1,2})\\2(\\d{4})(?![\\d/-])")
/** Wording in an email's text that says the date next to it is the one to act on. */
private val DATED = Regex("\\b(?:due|pay (?:by|before)|on or before|expir(?:y|es?|ing)|renew(?:s|al|ed)?|valid (?:till|until)|deadline|last date|last day|ends? on|scheduled|interview|appointment|meeting|departure|departs|journey|check-?in|" +
    "(?:date|when|date (?:and|&) time)\\s*:)", I)
private val MEETING_LINK = Regex("https://(?:meet\\.google\\.com/[a-z-]+|(?:[\\w-]+\\.)*zoom\\.us/[jw]/[^\\s\"'<>]+|teams\\.microsoft\\.com/l/meetup-join/[^\\s\"'<>]+|teams\\.live\\.com/meet/[^\\s\"'<>]+|(?:[\\w-]+\\.)*webex\\.com/[^\\s\"'<>]+)", I)

/** A moment to act on. Without a time, [at] is local midnight (as in TodoEntity). [sure] is false when the user should check it; [evidence] is the sentence it came from. */
class MailWhen(val at: Long, val hasTime: Boolean, val endAt: Long? = null, val sure: Boolean = true, val evidence: String? = null)

internal fun isPromo(subject: String) = PROMO.containsMatchIn(subject)

/** Adverts, and mail about something already finished. */
internal fun isNoise(subject: String) = DONE.containsMatchIn(subject) || PROMO.containsMatchIn(subject)

/** 30/12/2026 as 2026-12-30. When both numbers could be a month it is read day first, and the caller is told by the second value. */
private fun spellDates(text: String): Pair<String, Boolean> {
    var unsure = false
    return NUMERIC.replace(text) { m ->
        val a = m.groupValues[1].toInt(); val b = m.groupValues[3].toInt()
        if (a <= 12 && b <= 12 && a != b) unsure = true
        val (d, mo) = if (b > 12) b to a else a to b
        "%s-%02d-%02d".format(m.groupValues[4], mo, d)
    } to unsure
}

/** The first date written out in [raw], a deadline before any other. */
private fun writtenDate(raw: String, receivedAt: Long, zone: TimeZone): MailWhen? {
    val (text, unsure) = spellDates(raw); val came = isoDay(receivedAt, zone)
    val dates = extractDates(text, came); val day = dates.deadline ?: dates.start ?: return null
    // "for 20 Dec", sent on 22 Dec, means the one just gone and not next year's
    if (dates.yearInferred && (daysBetween(came, day) ?: 0) > GUESSED_YEAR_MAX_DAYS) return null
    val times = extractTimes(text); val z = if (times.start == null) zone else extractTimeZone(text)?.let(::zoneOf) ?: zone
    val at = anchorMillis(day, times.start, z) ?: return null
    return if (times.start == null) MailWhen(dayStart(at, zone), false, sure = !unsure)
    else MailWhen(at, true, times.end?.let { anchorMillis(day, it, z) }?.takeIf { it > at }, !unsure)
}

/** When the subject says something must be done or attended, or null. Day words count from the day the email came. */
fun subjectWhen(subject: String, receivedAt: Long, zone: TimeZone = TimeZone.getDefault()): MailWhen? {
    if (isNoise(subject)) return null
    if (extractDates(subject, isoDay(receivedAt, zone)).deadline == null && !ACTION.containsMatchIn(subject)) return null
    writtenDate(subject, receivedAt, zone)?.let { return it }
    if (extractDates(spellDates(subject).first, isoDay(receivedAt, zone)).start != null || !DAY_WORD.containsMatchIn(subject)) return null
    val z = if (extractTimes(subject).start == null) zone else extractTimeZone(subject)?.let(::zoneOf) ?: zone
    return extractWhen(subject, receivedAt, z).due?.let { MailWhen(it.at, it.hasTime) }
}

/** The date in an email's text that its own wording marks as the one that matters. Never sure: the user is shown the sentence. */
fun textWhen(text: String, receivedAt: Long, zone: TimeZone = TimeZone.getDefault()): MailWhen? {
    val lines = text.split(Regex("[\\r\\n]+|(?<=[.!?])\\s+(?=[A-Z])")).map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
    lines.forEachIndexed { i, line ->
        if (!DATED.containsMatchIn(line) || isNoise(line)) return@forEachIndexed
        // tables put the label on one line and the date on the next
        val s = (if (line.length < 60 && writtenDate(line, receivedAt, zone) == null) line + " " + lines.getOrElse(i + 1) { "" } else line).take(EVIDENCE_MAX)
        val w = writtenDate(s, receivedAt, zone) ?: return@forEachIndexed
        if (w.at >= dayStart(receivedAt, zone)) return MailWhen(w.at, w.hasTime, w.endAt, false, s)
    }
    return null
}

internal fun calendarLocation(ics: String): String? = Regex("(?m)^LOCATION[^:\\r\\n]*:(.+)$").find(ics.replace(Regex("\\r?\\n[ \\t]"), "").substringAfter("BEGIN:VEVENT", ""))
    ?.groupValues?.get(1)?.replace("\\,", ",")?.replace("\\n", ", ")?.trim()?.ifEmpty { null }

/** Start, end and place from a calendar invitation. Null if it has none or was cancelled. */
fun calendarWhen(ics: String, zone: TimeZone = TimeZone.getDefault()): MailWhen? {
    val event = ics.replace(Regex("\\r?\\n[ \\t]"), "").takeIf { "METHOD:CANCEL" !in it }?.substringAfter("BEGIN:VEVENT", "")?.ifEmpty { null } ?: return null
    fun moment(name: String): Pair<Long, Boolean>? {
        val m = Regex("(?m)^$name(;[^:\\r\\n]*)?:(\\d{4})(\\d{2})(\\d{2})(?:T(\\d{2})(\\d{2})\\d{2}(Z)?)?").find(event)?.groupValues ?: return null
        val named = Regex("TZID=\"?([^;:\"]+)").find(m[1])?.groupValues?.get(1)?.takeIf { it in TimeZone.getAvailableIDs() }
        val z = when { m[7] == "Z" -> TimeZone.getTimeZone("UTC"); named != null -> TimeZone.getTimeZone(named); else -> zone }
        val timed = m[5].isNotEmpty(); val at = anchorMillis("${m[2]}-${m[3]}-${m[4]}", if (timed) "${m[5]}:${m[6]}" else null, if (timed) z else zone) ?: return null
        return (if (timed) at else dayStart(at, zone)) to timed
    }
    val (at, timed) = moment("DTSTART") ?: return null
    val place = calendarLocation(ics)
    return MailWhen(at, timed, if (timed) moment("DTEND")?.first?.takeIf { it > at } else null, true, place?.let { "Where: $it".take(EVIDENCE_MAX) })
}

/** A link to a video call, only on the services' own addresses: email text is untrusted. */
fun meetingLink(raw: String): String? = MEETING_LINK.find(raw)?.value?.replace("&amp;", "&")
