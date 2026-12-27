package com.example.myapplication.email

import com.example.myapplication.events.detectEventKind
import com.example.myapplication.events.isoDay
import java.util.TimeZone

const val MAIL_JOB = "job"
const val MAIL_EVENT = "event"
const val MAIL_BILL = "bill"
const val MAIL_SUBSCRIPTION = "subscription"
const val MAIL_TRAVEL = "travel"
const val MAIL_MEETING = "meeting"
const val MAIL_FOLLOW_UP = "follow_up"
const val MAIL_LEARNING = "learning"
const val MAIL_OTHER = "other" // no kind of its own, but it has a date to act on
const val MAIL_NONE = "none" // the user said it is not useful

enum class JobStatus(val label: String) { Offer("Offer"), Rejected("Not selected"), Interview("Interview"), Assessment("Assessment"), Shortlisted("Shortlisted"), Viewed("Application viewed"), Applied("Applied"), Update("Update") }

private val I = RegexOption.IGNORE_CASE

// ---------------------------------------------------------------- jobs

private val NOT_A_JOB = Regex("\\b(?:loans?|credit card|debit card|visa|passport|insurance|admission|scholarship|leave application|mobile application|web application)\\b", I)
private val ALERT_SENDER = Regex("job-?alerts?|jobs-listings|alerts?@", I)
/** Loans and visas, or a job site's alerts: never the user's own application, however alike the wording. */
internal fun neverJob(sender: String, subject: String) = NOT_A_JOB.containsMatchIn(subject) || ALERT_SENDER.containsMatchIn(sender)
private val JOB_ADVICE = Regex("\\b(?:interview (?:questions?|tips|prep\\w*|guide|skills|mistakes|experience)|(?:ace|crack|prepare for|nail|master) (?:\\w+ ){0,3}interviews?|how to|webinar|workshop|course|mock interview|resume tips|interview reviews?|job alerts?|(?:new|more|similar|recommended|matching|latest) (?:\\w+ ){0,3}(?:jobs|internships|openings)|jobs (?:for|in|matching|based|near|you)|\\d+\\+? (?:\\S+ ){0,3}(?:jobs|internships|openings)|(?:is|are) (?:now |actively )?(?:hiring|looking for)|hiring trends|career (?:fair|advice|tips))\\b", I)
private val JOB_RULES = listOf( // the first match wins, so the more decisive news comes first
    JobStatus.Offer to Regex("\\b(?:offer letter|job offer|offer of employment|employment offer|internship offer)\\b", I),
    JobStatus.Rejected to Regex("\\b(?:not (?:been )?(?:selected|shortlisted)|not (?:be )?moving forward|application (?:was |has been |is )?(?:rejected|unsuccessful|declined)|position (?:has been |is )?filled|unsuccessful application)\\b", I),
    JobStatus.Assessment to Regex("\\b(?:(?:online|technical|coding|hiring|recruitment|aptitude|design) (?:assessment|test|challenge)|take-?home (?:task|assignment)|hackerrank|codility|invited you to (?:take|complete) (?:a|an|the|our) (?:\\w+ ){0,3}(?:test|assessment|challenge))\\b", I),
    JobStatus.Interview to Regex("\\binterviews?\\b", I),
    JobStatus.Shortlisted to Regex("\\bshort-?listed\\b", I),
    JobStatus.Viewed to Regex("\\bapplication (?:was |has been )?viewed\\b|\\bviewed your application\\b", I),
    JobStatus.Applied to Regex("\\bapplication (?:was |has been |is )?(?:successfully )?(?:sent|received|submitted)\\b|\\bthank(?:s| you) for (?:applying|your application|your interest in (?:joining|working))\\b|\\b(?:received|submitted) your application\\b|\\bapplication confirmation\\b|\\byou(?:'ve| have)? (?:successfully )?applied (?:to|for)\\b|\\bthank(?:s| you) for your application\\b", I),
    JobStatus.Update to Regex("\\b(?:update (?:on|about|regarding) your (?:job )?application|application (?:status|update)|your (?:job )?application (?:to|for|at|with)|your candidature)\\b", I),
)

/** What the subject says happened to a job application, or null when it is not about one (alerts, advice and loan applications are not). */
fun jobStatus(subject: String): JobStatus? =
    if (NOT_A_JOB.containsMatchIn(subject) || JOB_ADVICE.containsMatchIn(subject)) null else JOB_RULES.firstOrNull { it.second.containsMatchIn(subject) }?.first

private const val NAME_END = "\\s*(?=$|[!|,;:(.]|\\s[-–—@]\\s|\\s(?:in (?=\\d)|on|for|has|have|was|is|as|tomorrow|today|and we)\\b)"
private val AT_COMPANY = Regex("\\bat (?!\\d)(.+?)$NAME_END", I)
private val TO_COMPANY = Regex("\\b(?:sent to|viewed by|applying (?:to|with)|application (?:to|with)|interview with|offer from|applied to|interest in (?:joining|working (?:at|with|for))) (.+?)$NAME_END", I)
private val VIEWER = Regex("^(?:.*, )?(?:(?:a )?recruiter (?:from|at) )?(.+?) (?:has )?(?:viewed your application|invited you to)", I)
private val FROM_COMPANY = Regex("\\b(?:with|from|regarding|joining) (?!you\\b|your\\b|our\\b|us\\b|the\\b|a\\b)(.+?)$NAME_END", I)
private val SENDER_NOISE = Regex("\\b(?:careers?|recruit(?:ing|ment|er|ers)|talent(?: acquisition)?|hiring|human resources|hr|people|campus|jobs?|team|no-?reply|notifications?|(?:talent |help)?desk|ops|operations|shared services|accounts|candidates|office|via .+)\\b", I)

/** Systems that write for many companies: their own name is never the company. */
private val PLATFORM = Regex("\\b(?:linkedin|naukri|internshala|indeed|calendly|hackerrank|hackerearth|codility|greenhouse(?:-mail)?|lever|ashbyhq|myworkday|workday|smartrecruiters|workable|icims|taleo|bamboohr|recruitee|zohorecruit|instahyre|cutshort|wellfound|unstop|apna|hirect|foundit|shine|timesjobs|glassdoor|hirist|mettl|testgorilla|docusign|docsend|placements?(?: cell| office)?|consultan(?:ts?|cy)|gmail|googlemail|outlook|hotmail|yahoo|google|zoom)\\b", I)

/** The name part of "Name <address>", or the address. */
fun senderName(sender: String): String = sender.substringBefore(" <").trim('<', '>', '"', ' ')

private val LEGAL = Regex(",? (?:HR$|pvt|private|ltd|limited|llp|inc)\\b.*$", I)
private val FREEMAIL = Regex("\\b(?:gmail|googlemail|outlook|hotmail|yahoo|rediffmail)\\b", I)
private fun squash(s: String) = s.lowercase().filter(Char::isLetterOrDigit)
private fun named(patterns: List<Regex>, s: String) = patterns.firstNotNullOfOrNull { it.find(s)?.groupValues?.get(1)?.trim()?.takeIf { n -> n.length in 2..60 && (n[0].isUpperCase() || n[0].isDigit()) } }
private val PROPER = Regex("\\p{Lu}[\\p{L}\\d]*(?: (?:&|\\p{Lu}[\\p{L}\\d]*|of|and)){0,3}")
private const val NAME = "(\\p{Lu}[\\p{L}\\d]*(?: (?:&|\\p{Lu}[\\p{L}\\d]*)){0,3})"
private val LEADS = Regex("^(?:(?i:re|fwd?|invitation|please sign|confirmed|reminder) ?: *)*$NAME (?:[-–—|]|<>|passed on|responded|results?\\b|shortlist\\b|Employment)").let { r -> { subject: String -> named(listOf(r), subject) } } // "Acme - Designer", from a job site
private val IN_TEXT = listOf(Regex("\\b(?:[Cc]ompany|[Ee]mployer|[Oo]rgani[sz]ation) ?: ?$NAME"), Regex("\\b(?:recruit(?:ing)? for|hiring for|on behalf of|client,?) $NAME"), Regex("$NAME (?:ke|ki|ka|ne) "), Regex("\\b(?:at|by|to|with|from|joining|join) (\\p{Lu}[\\p{L}\\d]*(?: (?:&|\\p{Lu}[\\p{L}\\d]*)){0,3})"), Regex("(?:^|[.!\\n] ?)(\\p{Lu}[\\p{L}\\d]*(?: (?:&|\\p{Lu}[\\p{L}\\d]*)){0,3}) (?:has|have|is|x|viewed|reviewed|opened|would|shortlisted|invited|invites)\\b"))
private val NO_NAME = Regex("^(?:An?|Someone|We|You|Your|It|This|The|Our|There|Hi|Hello|Dear|Dr|Google|Zoom|Figma|Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday|January|February|December|My|HR|UX|UI)\\b")

/**
 * Who the application is with. One the subject plainly states comes first ("at Acme"), then a company's own sender name; a person or a job site writes for someone else, so then it is the name in the subject or text
 * that fits their address, one the subject or text gives after "at", "with" and the like, and at last the address itself.
 */
fun jobCompany(subject: String, sender: String, text: String? = null): String = companyIn(subject, sender, text).let { it.replace(LEGAL, "").ifEmpty { it } }

private fun companyIn(subject: String, sender: String, text: String?): String {
    named(listOf(VIEWER, AT_COMPANY, TO_COMPANY), subject)?.takeUnless(NO_NAME::containsMatchIn)?.let { return it }
    val full = senderName(sender); val name = full.split(" at ", " from ", ", ", " - ", " (").last().trimEnd(')')
    val firm = name.replace(SENDER_NOISE, "").replace(Regex("\\s+"), " ").trim(' ', '-', ',', '|')
    val host = mailbox(sender).substringAfter('@', "").split('.').dropLast(1).lastOrNull { it.length > 3 }.orEmpty() // "co" in acme.co.in
    firm.split(' ').let { w -> (1 until w.size).firstOrNull { squash(w.drop(it).joinToString("")) == host }?.let { return w.drop(it).joinToString(" ") } } // "Vikram Glasswing" at glasswing.example
    val said = listOfNotNull(subject, text?.take(TEXT_MAX)); val proper = said.flatMap { PROPER.findAll(it).map { m -> m.value.removeSuffix(" and").removeSuffix(" of") }.toList() }
    val free = FREEMAIL.containsMatchIn(host); val site = PLATFORM.containsMatchIn(host)
    if (!site && host.length > squash(firm).length) proper.firstOrNull { squash(it) == host && !PLATFORM.containsMatchIn(it) }?.let { return it }
    val person = " via " in full || (!site || free) && name == full && mailbox(sender).substringBefore('@').split('.', '_', '-').any { it.length > 1 && it in firm.lowercase() } && squash(firm).let { it !in host && host !in it }
    if (firm.isNotEmpty() && !person && !PLATFORM.containsMatchIn(firm) && '@' !in firm) return firm
    if (!site && host.isNotEmpty()) proper.filter { squash(it).startsWith(host) && !PLATFORM.containsMatchIn(it) }.minByOrNull { it.length }?.let { return it }
    if (free) proper.firstOrNull { ' ' in it && it.substringBefore(' ').lowercase().let { w -> w.length > 3 && w in mailbox(sender).substringBefore('@') && w !in name.lowercase().substringBefore('@').split(' ') } }?.let { return it }
    return named(listOf(FROM_COMPANY), subject)?.takeUnless(NO_NAME::containsMatchIn)
        ?: LEADS(subject)?.takeUnless { NO_NAME.containsMatchIn(it) || PLATFORM.containsMatchIn(it) }
        ?: said.firstNotNullOfOrNull { t -> IN_TEXT.firstNotNullOfOrNull { r -> r.findAll(t).map { it.groupValues[1] }.firstOrNull { !NO_NAME.containsMatchIn(it) && !PLATFORM.containsMatchIn(it) } } }
        ?: if ((person || '@' in firm) && !site && host.isNotEmpty()) host.replaceFirstChar(Char::uppercase) else firm.ifEmpty { full }
}

private const val NO_REPLY_DAYS = 10

class JobStep(val status: JobStatus, val mail: MailItem)
/** One company's emails, newest first. [status] skips vague "update" mails when something more definite is known. */
class JobApplication(val company: String, val steps: List<JobStep>) {
    /** Days since the last email, for an application nobody has answered. */
    fun silentDays(now: Long): Int? = ((now - steps.first().mail.receivedAt) / 86_400_000L).toInt().takeIf { it >= NO_REPLY_DAYS && (status == JobStatus.Applied || status == JobStatus.Viewed) }
    val status get() = (steps.firstOrNull { it.status != JobStatus.Update } ?: steps.first()).status
}

/** shortcut: grouped by company, so two roles at one company share a history; split by role if that turns out to matter. */
fun jobApplications(items: List<MailItem>): List<JobApplication> =
    items.filter { it.kind == MAIL_JOB }.map { m -> m.company to JobStep(m.job ?: JobStatus.Update, m) }
        .groupBy { squash(it.first).ifEmpty { it.first } }.values
        .map { g -> g.sortedByDescending { it.second.mail.receivedAt }.let { s -> JobApplication(s.first().first, s.map { it.second }) } }
        .sortedByDescending { it.steps.first().mail.receivedAt }

// ---------------------------------------------------------------- the rest

private val SUBSCRIPTION = Regex("\\b(?:subscription|membership|auto-?renew\\w*|renewal|renews|(?:free )?trial (?:ends?|ending|expires?|is ending|will end|period)|plan (?:expires?|ends?|renews))\\b", I)
private val TRAVEL = Regex("\\b(?:itinerary|pnr|boarding pass|web check-?in|e-?ticket|flight|train ticket|bus ticket|hotel (?:booking|reservation)|(?:booking|reservation) (?:is )?confirm(?:ed|ation))\\b", I)
private val BILL = Regex("\\b(?:bill|invoice|payment (?:due|reminder)|(?:card|account) statement|rent (?:for \\w+ )?(?:is )?due|amount due|due date|emi|premium due|overdue|recharge)\\b", I)

private val MEETING = Regex("\\b(?:meeting|appointment|consultation|(?:call|demo|session) (?:is )?(?:scheduled|booked|confirmed)|(?:kick-?off|intro(?:ductory)?|discovery|phone|video|\\d+[ -]min(?:ute)?s?) (?:call|chat)|call (?:with|on|at)|(?:can|could|shall|let's|let us) (?:we )?(?:meet|catch up|talk|speak)|catch-?up|1:1|one-on-one|stand-?up)\\b|^(?:updated )?invitation:", I)
private val FOLLOW_UP = Regex("\\b(?:following up|follow-?up|gentle reminder|action (?:required|needed)|please (?:confirm|reply|respond|review|complete|sign|send|share|approve)|(?:waiting|awaiting) (?:for )?your|your (?:response|reply|feedback|approval) (?:is )?(?:needed|required|requested)|rsvp)\\b", I)
private val LEARNING = Regex("\\b(?:tutorial|lesson|your course|new course|course (?:starts|begins|update|material)|new (?:chapter|module)|module \\d+|learning path|study (?:guide|material)|case study)\\b", I)

/** Which part of myPal an email belongs to, from its subject alone, or null for mail that is not kept. */
fun mailKind(subject: String, receivedAt: Long, zone: TimeZone = TimeZone.getDefault()): String? = when {
    jobStatus(subject) != null -> MAIL_JOB
    SUBSCRIPTION.containsMatchIn(subject) && !isPromo(subject) -> MAIL_SUBSCRIPTION // receipts and cancellations too: they say what is being paid
    isNoise(subject) -> null
    TRAVEL.containsMatchIn(subject) -> MAIL_TRAVEL
    detectEventKind(subject, isoDay(receivedAt, zone)) != null -> MAIL_EVENT
    MEETING.containsMatchIn(subject) -> MAIL_MEETING
    BILL.containsMatchIn(subject) -> MAIL_BILL
    FOLLOW_UP.containsMatchIn(subject) -> MAIL_FOLLOW_UP
    subjectWhen(subject, receivedAt, zone) != null -> MAIL_OTHER
    LEARNING.containsMatchIn(subject) -> MAIL_LEARNING
    else -> null
}
