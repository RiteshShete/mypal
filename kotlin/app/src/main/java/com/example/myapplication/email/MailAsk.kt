package com.example.myapplication.email

import com.example.myapplication.dashboard.plusDays
import com.example.myapplication.events.isoDay
import com.example.myapplication.events.weekStartIso
import com.example.myapplication.search.mentions
import com.example.myapplication.search.queryTerms
import com.example.myapplication.voice.extractWhen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val I = RegexOption.IGNORE_CASE
private const val LINES = 10
private const val RECENT_MS = 30 * 86_400_000L

private fun job(vararg s: JobStatus): (MailItem) -> Boolean = { it.job in s }
private fun kind(k: String): (MailItem) -> Boolean = { it.kind == k }

private enum class Topic(words: String, val one: String, val many: String, val has: (MailItem) -> Boolean) {
    Interview("interviews?", "interview", "interviews", job(JobStatus.Interview)),
    Assessment("assessments?|tests?|challenges?", "assessment", "assessments", job(JobStatus.Assessment)),
    Offer("offers?", "offer", "offers", job(JobStatus.Offer)),
    Rejection("reject\\w*", "rejection", "rejections", job(JobStatus.Rejected)),
    Job("jobs?|appl(?:y|ied|ying|ications?)", "job update", "job updates", kind(MAIL_JOB)),
    Meeting("meetings?|appointments?|calls?", "meeting or appointment", "meetings and appointments", kind(MAIL_MEETING)),
    Event("events?|webinars?|workshops?|hackathons?|conferences?", "event", "events", kind(MAIL_EVENT)),
    Subscription("subscriptions?|subscribed|memberships?|trials?|renewals?|renew(?:s|ing)?", "subscription email", "subscription emails", kind(MAIL_SUBSCRIPTION)),
    Bill("bills?|invoices?|payments?|pay|owe|emi", "bill", "bills", kind(MAIL_BILL)),
    Travel("travel(?:l?ing)?|flights?|trips?|trains?|hotels?|bookings?", "travel email", "travel emails", kind(MAIL_TRAVEL)),
    Waiting("waiting|follow-?ups?|(?:need|have) to (?:reply|respond)", "email waiting for you", "emails waiting for you", kind(MAIL_FOLLOW_UP)),
    Course("courses?|lessons?|tutorials?", "learning email", "learning emails", kind(MAIL_LEARNING));
    val re = Regex("\\b(?:$words)\\b", I)
}

private val FILLER = ("today tonight tomorrow yesterday week weekend weeks day days month months year next last past upcoming coming soon email emails mail mails inbox gmail got get getting there schedule scheduled " +
    "date dates time times many much status update updates latest recent recently new happened happening happen need due list look like company companies going cost costs total spend spending price paying per each " +
    "still yet hear heard back anything something everything please know remind reply replied respond ago monday tuesday wednesday thursday friday saturday sunday first now currently been them they our").split(' ').toSet()
private val NAMED = Regex("\\b(?:with|from|at|appl\\w+ (?:to|for)) (?:the )?([\\p{L}\\p{N}]+)", I)
private val HOW_MUCH = Regex("\\b(?:how much|total|spend(?:ing)?|cost|paying|list|which|what)\\b", I)

/** Days asked about. [came]: the day an email arrived, for questions about the past; otherwise the day something is due. */
private class Days(val from: String, val to: String, val label: String, val came: Boolean = false)

private fun daysAsked(q: String, now: Long, zone: TimeZone): Days? {
    val today = isoDay(now, zone); val monday = weekStartIso(today); fun has(re: String) = Regex("\\b(?:$re)\\b", I).containsMatchIn(q)
    val first = today.take(8) + "01"; val nextFirst = plusDays(first, 32).take(8) + "01"; val lastFirst = plusDays(first, -1).take(8) + "01"
    return when {
        has("yesterday") -> plusDays(today, -1).let { Days(it, it, "from yesterday", true) }
        has("(?:last|past) week") -> Days(plusDays(monday, -7), plusDays(monday, -1), "from last week", true)
        has("last month") -> Days(lastFirst, plusDays(first, -1), "from last month", true)
        has("next week") -> Days(plusDays(monday, 7), plusDays(monday, 13), "next week")
        has("(?:this )?weekend") -> Days(maxOf(today, plusDays(monday, 5)), plusDays(monday, 6), "this weekend")
        has("this week") -> Days(today, plusDays(monday, 6), "this week")
        has("next month") -> Days(nextFirst, plusDays(plusDays(nextFirst, 32).take(8) + "01", -1), "next month")
        has("this month") -> Days(today, plusDays(nextFirst, -1), "this month")
        else -> Regex("\\b(?:next|coming) (\\d{1,2}) days\\b", I).find(q)?.let { m -> Days(today, plusDays(today, m.groupValues[1].toInt()), "in the next ${m.groupValues[1]} days") }
            ?: extractWhen(q, now, zone).due?.let { isoDay(it.at, zone) }?.let { d -> Days(d, d, when (d) { today -> "today"; plusDays(today, 1) -> "tomorrow"; else -> "on " + SimpleDateFormat("EEE d MMM", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(d)!!) }) }
    }
}

private fun day(ms: Long, zone: TimeZone, time: Boolean = false) = SimpleDateFormat(if (time) "EEE d MMM, h:mm a" else "EEE d MMM", Locale.US).apply { timeZone = zone }.format(Date(ms))

/** One email on one line, with only what was read from it. */
fun mailLine(m: MailItem, zone: TimeZone = TimeZone.getDefault()): String = "• " + listOfNotNull(
    mailAlertTitle(m) + (m.due?.let { ": " + day(it.at, zone, it.hasTime) + if (it.sure) "" else " (check this date)" } ?: ""),
    m.amount?.toString(), m.place, "email of ${day(m.receivedAt, zone)}".takeIf { m.due == null }).joinToString(" · ")

private fun List<MailItem>.once() = distinctBy { cleanSubject(it.subject).lowercase() to it.due?.at }
private fun list(l: List<MailItem>, zone: TimeZone) = l.take(LINES).joinToString("\n") { mailLine(it, zone) } + if (l.size > LINES) "\n…and ${l.size - LINES} more in Profile → Gmail." else ""

/** The words in [q] that some email also uses: a company, a person or a subject. */
private fun known(q: String, items: List<MailItem>) = queryTerms(q).filter { t -> t !in FILLER && !t.all(Char::isDigit) && Topic.entries.none { it.re.containsMatchIn(t) } }
    .partition { t -> items.any { mentions(t, it.subject + " " + senderName(it.sender)) } }

private fun about(names: List<String>, items: List<MailItem>): List<MailItem> {
    fun hits(m: MailItem) = names.count { mentions(it, m.subject + " " + senderName(m.sender)) }
    val best = items.maxOfOrNull(::hits) ?: 0
    return if (best == 0) emptyList() else items.filter { hits(it) == best }
}

/** The emails that best match a free question, newest first. */
fun mailMatches(q: String, items: List<MailItem>, max: Int = 8): List<MailItem> = about(known(q, items).first, items).once().sortedByDescending { it.receivedAt }.take(max)

/** Answers questions about what, when and how much straight from the stored fields, so dates and counts are never the model's guess. Null for any other question. */
fun answerFromMail(q: String, all: List<MailItem>, now: Long, zone: TimeZone = TimeZone.getDefault()): String? {
    val items = all.filterNot { it.kind == MAIL_OTHER && it.handled } // marked "not useful"
    val topics = Topic.entries.filter { it.re.containsMatchIn(q) }.let { t -> if (t.size > 1) t - Topic.Job else t }
    val days = daysAsked(q, now, zone)
    if (topics.isEmpty() && days == null) return null
    val (names, unknown) = known(q, items)
    if (names.isEmpty()) NAMED.findAll(q).map { it.groupValues[1] }.firstOrNull { it.lowercase() in unknown }?.let { return "None of your synced emails mention “$it”." }
    val named = if (names.isEmpty()) items else about(names, items)
    val pool = named.filter { m -> topics.isEmpty() || topics.any { it.has(m) } }.once().ifEmpty { if (names.isEmpty()) emptyList() else named.once() }
    fun count(n: Int) = "$n " + (topics.singleOrNull()?.let { if (n == 1) it.one else it.many } ?: if (n == 1) "thing" else "things")
    val none = topics.singleOrNull()?.many ?: if (topics.isEmpty()) "dates" else "matching emails"

    if (days == null && topics == listOf(Topic.Subscription) && names.isEmpty() && HOW_MUCH.containsMatchIn(q)) return subscriptionText(subscriptions(items))
    if (days == null && topics == listOf(Topic.Job)) {
        val jobs = jobApplications(pool); if (jobs.isEmpty()) return "I found no job applications in your synced emails."
        if (names.isNotEmpty()) return jobs.joinToString("\n\n") { j -> "${j.company}: ${j.status.label}\n" + list(j.steps.map { it.mail }, zone) }
        return "You have ${jobs.size} ${if (jobs.size == 1) "application" else "applications"}:\n" + jobs.take(LINES).joinToString("\n") { j ->
            "• ${j.company}: ${j.status.label}, ${day(j.steps.first().mail.receivedAt, zone)}" + (j.silentDays(now)?.let { " · no news for $it days" } ?: "") } + if (jobs.size > LINES) "\n…and ${jobs.size - LINES} more in Profile → Gmail." else ""
    }
    if (days?.came == true) return pool.filter { isoDay(it.receivedAt, zone) in days.from..days.to }.sortedByDescending { it.receivedAt }.let { if (it.isEmpty()) "I found no $none ${days.label}." else "${count(it.size).replaceFirstChar(Char::uppercase)} ${days.label}:\n" + list(it, zone) }

    val undated = if (topics.isEmpty()) emptyList() else pool.filter { it.due == null && now - it.receivedAt < RECENT_MS }.sortedByDescending { it.receivedAt }
    val dated = pool.filter { m -> m.due != null && isoDay(m.due.at, zone).let { if (days != null) it in days.from..days.to else it >= isoDay(now, zone) } }.sortedBy { it.due!!.at }
    val label = days?.label ?: "coming up"
    return listOfNotNull(
        if (dated.isEmpty()) "I found no $none $label." else "You have ${count(dated.size)} $label:\n" + list(dated, zone),
        undated.takeIf { it.isNotEmpty() }?.let { "No date found in ${if (it.size == 1) "this one" else "these"}, so check the email:\n" + list(it, zone) },
        // nothing ahead and nothing new: say what the last one was
        pool.filter { it.due != null }.maxByOrNull { it.due!!.at }?.takeIf { days == null && dated.isEmpty() && undated.isEmpty() }?.let { "The last one was:\n" + mailLine(it, zone) },
    ).joinToString("\n\n")
}

fun subscriptionText(subs: List<Subscription>): String {
    if (subs.isEmpty()) return "I found no active subscriptions in your synced emails."
    return listOfNotNull(monthlyTotal(subs)?.let { "About $it a month, going by the prices in your emails:" } ?: "None of these emails state a price and how often it is charged:",
        subs.joinToString("\n") { "• ${it.name}: ${amountText(it.amount)}" }).joinToString("\n")
}

fun amountText(a: Amount?) = when { a == null -> "price not found"; a.months == null -> "$a, not counted: how often is not stated"; else -> a.toString() }
