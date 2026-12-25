package com.example.myapplication.email

import java.util.Locale

private val I = RegexOption.IGNORE_CASE

// ---------------------------------------------------------------- places

private val PLACE = Regex("^(?:venue|location|(?:office |interview |clinic |full )?address|where|place)\\s*[:\\-–]\\s*(.*)$", I)
private val NOT_A_PLACE = Regex("https?:|www\\.|@|\\b(?:online|virtual(?:ly)?|remote|zoom|google meet|microsoft teams|teams|webex|skype|phone|telephonic|video call|tbd|tba|to be (?:decided|announced|confirmed))\\b", I)

private fun String.asPlace() = trim(' ', '.', ',').takeIf { it.length in 4..200 && !NOT_A_PLACE.containsMatchIn(it) }

/** Somewhere to go, only when the text labels it as the place. */
fun textPlace(text: String): String? {
    val lines = text.lines().map { it.replace(Regex("\\s+"), " ").trim(' ', '*') }.filter { it.isNotEmpty() }
    return lines.withIndex().firstNotNullOfOrNull { (i, l) -> PLACE.find(l)?.let { m -> m.groupValues[1].ifBlank { lines.getOrElse(i + 1) { "" } }.asPlace() } }
}

/** The place of a calendar invitation, which can also be a call link or "Online". */
fun calendarPlace(ics: String): String? = calendarLocation(ics)?.asPlace()

// ---------------------------------------------------------------- money

private const val CURRENCY = "₹|\\bRs\\.?|\\bINR|US\\$|\\$|\\bUSD|€|\\bEUR|£|\\bGBP"
private val MONEY = Regex("($CURRENCY)\\s?(\\d[\\d,]*(?:\\.\\d{1,2})?)", I)
private val CHARGE = Regex("\\b(?:total|amount|charged?|price|paid|payment|pay|due|bill(?:ed)?|renew\\w*|fee|plan)\\b", I)
private val SAVING = Regex("\\b(?:save|saved|savings|discount|cashback|off|refund(?:ed)?|credits?|reward|win|worth)\\b", I)
private val EACH = listOf(12 to "year|yr|annum|annual(?:ly)?|yearly", 3 to "quarter(?:ly)?", 1 to "month(?:ly)?|mo")
    .map { (n, w) -> Triple(n, Regex("^\\s*(?:/|per|a|an|every|each)?\\s*(?:$w)\\b", I), Regex("(?:/|\\b(?:per|every|each|billed) )(?:$w)\\b|\\b(?:monthly|yearly|annual(?:ly)?|quarterly)\\b(?<=$w)", I)) }

/** A price as an email states it. [months] is how often it is charged, null when the email does not say. */
data class Amount(val currency: String, val value: Double, val months: Int?) {
    override fun toString() = money(currency, value) + when (months) { 1 -> "/month"; 3 -> "/quarter"; 12 -> "/year"; else -> "" }
}

fun money(currency: String, v: Double) = currency + (if (v % 1.0 == 0.0) "%,.0f" else "%,.2f").format(Locale.US, v)

private fun symbol(s: String) = when (s.uppercase().trimEnd('.')) { "₹", "RS", "INR" -> "₹"; "$", "US$", "USD" -> "$"; "€", "EUR" -> "€"; else -> "£" }

/** The price an email asks for: near words such as total or charged, or with "per month". Savings and offers are not prices. */
fun mailAmount(text: String): Amount? {
    val lines = text.lines().map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
    return lines.flatMapIndexed { i, line ->
        // tables put the label on one line and the price on the next
        val near = if (line.length < 40 && i > 0) lines[i - 1].takeLast(60) + " " + line else line
        if (SAVING.containsMatchIn(line)) emptyList() else MONEY.findAll(line).mapNotNull { m ->
            val v = m.groupValues[2].replace(",", "").toDoubleOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val after = line.substring(m.range.last + 1)
            val months = EACH.firstOrNull { it.second.containsMatchIn(after) }?.first ?: EACH.filter { it.third.containsMatchIn(near) }.singleOrNull()?.first
            val score = (if (CHARGE.containsMatchIn(near)) 1 else 0) + (if (months != null) 2 else 0)
            if (score == 0) null else score to Amount(symbol(m.groupValues[1]), v, months)
        }.toList()
    }.maxByOrNull { it.first }?.second
}

/** Reads back what [Amount.toString] wrote. */
internal fun parseAmount(s: String): Amount? = MONEY.find(s)?.let { m ->
    Amount(symbol(m.groupValues[1]), m.groupValues[2].replace(",", "").toDoubleOrNull() ?: return null, when (s.substringAfter('/', "")) { "month" -> 1; "quarter" -> 3; "year" -> 12; else -> null })
}

// ---------------------------------------------------------------- subscriptions

private const val DAY_MS = 86_400_000L
private val BILLER = Regex("\\b(?:google(?: play)?|apple|app store|paypal|razorpay|stripe|paytm|phonepe)\\b", I)
private val SUB_NAMED = listOf(Regex("\\b(?:subscription|membership|trial) (?:to|for|of|with) (?:the )?(.+?)(?=$|[!|,;:(.]|\\s(?:will|has|is|was|renews?|ends?|expires?|on|in|-)\\b)", I),
    Regex("\\byour (.+?) (?:subscription|membership|trial|plan)\\b", I))
private val NOT_A_NAME = Regex("^(?:(?:free|paid|monthly|annual|yearly|premium|new|current|a|the)\\s*)+$", I)
private val ENDED = Regex("\\b(?:cancell?ed|cancellation|has (?:ended|expired))\\b", I)

class Subscription(val name: String, val amount: Amount?, val lastMail: Long)

/** What is still being paid for, as far as the emails say: one line per service, newest mail first, without cancelled ones. */
fun subscriptions(items: List<MailItem>): List<Subscription> = items.filter { it.kind == MAIL_SUBSCRIPTION }.groupBy { subscriptionName(it).lowercase() }.values.mapNotNull { g ->
    val mails = g.sortedByDescending { it.receivedAt }
    if (ENDED.containsMatchIn(mails[0].subject)) return@mapNotNull null
    // no period stated, but it writes every month
    val monthly = mails.zipWithNext().any { (a, b) -> (a.receivedAt - b.receivedAt) / DAY_MS in 26..35 }
    Subscription(subscriptionName(mails[0]), mails.firstNotNullOfOrNull { it.amount }?.let { if (it.months == null && monthly) it.copy(months = 1) else it }, mails[0].receivedAt)
}.sortedByDescending { it.lastMail }

/** The service; when a store collects the money for it, the name is in the subject. */
fun subscriptionName(m: MailItem): String {
    val sender = senderName(m.sender)
    val named = if (BILLER.containsMatchIn(sender)) SUB_NAMED.firstNotNullOfOrNull { r -> r.find(m.subject)?.groupValues?.get(1)?.trim()?.takeIf { it.length in 2..60 && !NOT_A_NAME.matches(it) } } else null
    return named ?: sender
}

/** "₹848" a month, per currency; null when no price with a period is known. */
fun monthlyTotal(subs: List<Subscription>): String? = subs.mapNotNull { it.amount?.takeIf { a -> a.months != null } }.groupBy { it.currency }
    .map { (c, l) -> money(c, l.sumOf { it.value / it.months!! }.let { Math.round(it).toDouble() }) }.joinToString(" + ").ifEmpty { null }

// ---------------------------------------------------------------- interviews

private val ROLE = Regex("\\b(?:interview|application|applied|applying|assessment|test|challenge|shortlisted|selected|invitation|offer)\\b(?: \\w+){0,3}? for (?:the |a |an |our )?(?:(?:position|role|post) of )?(.+?)(?: (?:role|position|post|opening))?" +
    "(?=$|[!|,;:(.]|\\s[-–—@]\\s|\\s(?:at|with|in|on|has|is|was|tomorrow|today)\\b)", I)
private val NOT_A_ROLE = Regex("^\\d|^(?:your|you|this|applying)\\b|\\b(?:today|tomorrow|(?:mon|tues|wednes|thurs|fri|satur|sun)day|(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]* \\d)", I)

/** The role an email about a job names in its subject, or null: never guessed. */
fun jobRole(subject: String): String? = ROLE.find(subject)?.groupValues?.get(1)?.trim()?.takeIf { it.length in 2..80 && !NOT_A_ROLE.containsMatchIn(it) }

val JobApplication.role get() = steps.firstNotNullOfOrNull { jobRole(it.mail.subject) }

/** General questions to practise. They hold for any interview, so nothing here claims to be what this company asks. */
fun prepQuestions(company: String, role: String?): List<String> = listOf(
    "Tell me about yourself. Why ${role?.let { "the $it role" } ?: "this role"}?",
    "Why do you want to work at $company?",
    "Which project are you most proud of, and what was your part in it?",
    "Tell me about a time something went wrong. What did you change?",
    "What would you like to ask us?")
