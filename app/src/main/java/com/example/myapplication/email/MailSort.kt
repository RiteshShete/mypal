package com.example.myapplication.email

import com.example.myapplication.ai.WordModel
import com.example.myapplication.ai.tokens
import java.util.TimeZone

// Sorts one email by sender, subject and text together, from labelled examples (resources/mail/training.tsv, all invented) and from what the user moved by hand.
// When a real email is sorted wrongly, add a similar invented one there and run MailSortTest, which scores the result.

data class Sorted(val kind: String, val job: JobStatus?)

internal const val TEXT_MAX = 800 // the news comes first; below it are footers
private const val SURE = 0.6 // below this, news about a job is only called an update
private const val RULE_WEIGHT = 3

private val ADDRESS_NOISE = setOf("com", "example", "in", "co", "org", "net")

private val FOOTER = Regex("\\b(?:unsubscribe|you(?:'re| are) receiving this|you received this (?:e-?mail|message)|this (?:e-?mail|message) was (?:sent|intended)|privacy policy|all rights reserved|manage (?:your )?(?:preferences|notifications)|download (?:our|the) app)\\b", RegexOption.IGNORE_CASE)
private const val FOOTER_FROM = 40 // some mail starts with such a line
private val QUOTE = Regex("^(?:>|On .{5,150} wrote:|-{3,} ?(?:Original|Forwarded) message|From: .+\\n(?:Sent|Date|To): )", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
private val LETTER = Regex("\\p{L}")
private fun unquoted(t: String) = QUOTE.find(t)?.let { q -> t.take(q.range.first).takeIf(LETTER::containsMatchIn) } ?: t // a forwarded mail is all quote
private fun body(text: String) = unquoted(text.trim()).let { t -> t.take(FOOTER.find(t, minOf(FOOTER_FROM, t.length))?.range?.first ?: t.length) }.take(TEXT_MAX)

/** Words and word pairs, those of the subject also on their own account, the sender's address, and what the subject rules think. */
private fun features(sender: String, subject: String, text: String?, rule: String): Map<String, Int> = buildMap {
    for ((mark, words) in listOf("s:" to tokens(subject), "b:" to tokens(body(text.orEmpty())))) {
        words.forEach { put(mark + it, 1); put(it, 1) }
        words.zipWithNext { a, b -> put("$a $b", 1) }
    }
    tokens(mailbox(sender)).filter { it !in ADDRESS_NOISE }.forEach { put("f:$it", 1) }
    put("r:$rule", RULE_WEIGHT)
}

private class Example(val kind: String, val status: String, val f: Map<String, Int>)
private val examples by lazy {
    Sorted::class.java.getResourceAsStream("/mail/training.tsv")!!.bufferedReader().useLines { l ->
        l.map { it.split('\t') }.map { (kind, status, _, sender, subject, text) -> Example(kind, status, features(sender, subject, text.replace("\\n", "\n"), ruleFor(subject, TRAINED_AT))) }.toList()
    }
}
private const val TRAINED_AT = 1_798_174_800_000L // 25 Dec 2026, when the examples "arrived"
private operator fun <T> List<T>.component6() = this[5]
private val kinds by lazy { WordModel(examples.map { it.f to it.kind }) }
private val statuses by lazy { WordModel(examples.filter { it.kind == MAIL_JOB }.map { it.f to it.status }) }

private fun ruleFor(subject: String, receivedAt: Long, zone: TimeZone = TimeZone.getDefault()) = jobStatus(subject)?.name ?: mailKind(subject, receivedAt, zone) ?: MAIL_NONE

// ---------------------------------------------------------------- learning from the user

private const val ALIKE = 0.5
private const val SAME_SENDER = 3 // this many moves of one sender's mail, all to one place, speak for the rest of it

private fun words(s: String) = Regex("\\p{L}{2,}").findAll(cleanSubject(s).lowercase()).map { it.value }.toSet()
internal fun mailbox(sender: String) = sender.substringAfterLast('<').trimEnd('>').trim().lowercase()

/** Where the user put mail like this before: the same sender with a similar subject, the closest first. [known]: it would be kept anyway. */
internal fun learnedKind(sender: String, subject: String, filed: List<MailItem>, known: Boolean): String? {
    val own = filed.filter { mailbox(it.sender) == mailbox(sender) }; val w = words(subject)
    own.map { it to words(it.subject).let { o -> w.intersect(o).size.toDouble() / w.union(o).size.coerceAtLeast(1) } }.filter { it.second >= ALIKE }
        .maxWithOrNull(compareBy({ it.second }, { it.first.receivedAt }))?.let { return it.first.kind }
    return own.map { it.kind }.distinct().singleOrNull()?.takeIf { known && own.size >= SAME_SENDER }
}

// ---------------------------------------------------------------- all together

/** Where an email belongs and what it says about a job, or null for mail that is not kept. [filed]: mail the user moved by hand, which outweighs the examples. */
fun sortMail(sender: String, subject: String, text: String?, receivedAt: Long, filed: List<MailItem> = emptyList(), zone: TimeZone = TimeZone.getDefault()): Sorted? {
    val f = features(sender, subject, text, ruleFor(subject, receivedAt, zone))
    val never = neverJob(sender, subject)
    val kind = kinds.guess(f, MAIL_JOB.takeIf { never }).first.let { if (it == MAIL_MEETING && !never && jobStatus(subject) != null) MAIL_JOB else it } // an invitation to an interview is both
    fun status() = statuses.guess(f).let { (s, p) -> if (p < SURE) JobStatus.Update else JobStatus.valueOf(s) }
    val job = if (kind == MAIL_JOB) status() else null
    val learned = learnedKind(sender, subject, filed, kind != MAIL_NONE)
    return when {
        learned == null || learned == MAIL_NONE && job != null && job != JobStatus.Update -> if (kind == MAIL_NONE) null else Sorted(kind, job) // real job news is never hidden by a guess
        learned == MAIL_NONE -> null
        else -> Sorted(learned, if (learned == MAIL_JOB) status() else null)
    }
}

private const val SURELY_NOTHING = 0.95

/** Whether sync should read the text too: not when the sender and subject alone show that the mail is of no use here. */
fun worthReading(m: Mail, filed: List<MailItem> = emptyList()): Boolean =
    sortMail(m.sender, m.subject, null, m.receivedAt, filed) != null || kinds.guess(features(m.sender, m.subject, null, ruleFor(m.subject, m.receivedAt))).second < SURELY_NOTHING
