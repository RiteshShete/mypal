package com.example.myapplication.email

import android.content.Context
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EmailEntity
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.events.extractDates
import com.example.myapplication.events.isoDay
import com.example.myapplication.events.rescanEvents
import com.example.myapplication.events.setEventType
import com.example.myapplication.reminders.KIND_EMAIL
import com.example.myapplication.reminders.reconcileReminders
import com.example.myapplication.sharing.parseSharedText
import com.example.myapplication.sharing.saveShared
import com.example.myapplication.todo.isOverdue
import com.example.myapplication.todo.newTodo
import com.example.myapplication.todo.saveTodo
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.jsoup.Jsoup

private const val DAY_MS = 86_400_000L
private const val UNDATED_DAYS = 30 // an undated email is history after this
private const val NEWS_MS = 2 * DAY_MS
private const val ALERTS_AT_ONCE = 3
private val REPLY = Regex("^(?:(?:re|fwd?)\\s*:\\s*)+", RegexOption.IGNORE_CASE)

enum class MailPriority(val label: String) { Urgent("Urgent"), Important("Important"), Useful("Useful"), Info("For information") }

/** A kept email, decrypted. [due] is null when it has no date to act on. */
class MailItem(val id: String, val sender: String, val subject: String, val receivedAt: Long, val kind: String, val handled: Boolean = false, val due: MailWhen? = null, val link: String? = null,
    val place: String? = null, val amount: Amount? = null, private val outcome: JobStatus? = null, private val firm: String? = null) {
    /** Who a job email is about. */
    val company get() = firm ?: jobCompany(subject, sender)
    /** What happened to the application this is about, from its text where that says more than the subject. Null for other mail. */
    val job get() = if (kind == MAIL_JOB) outcome ?: jobStatus(subject) ?: JobStatus.Update else null
}

/** An email still to deal with. [ids]: every email that says the same, so one answer covers a whole thread. */
class OpenMail(val item: MailItem, val ids: List<String>)

fun cleanSubject(s: String) = s.trim().replace(REPLY, "")

/** The same email always gives the same id, so approving it twice cannot make two of anything. */
fun mailRef(messageId: String, part: String = "") = UUID.nameUUIDFromBytes("$messageId#$part".toByteArray()).toString()

/** The task this email would become. */
fun MailItem.draft(): TodoEntity = newTodo(cleanSubject(subject), System.currentTimeMillis(), mailRef(id))
    .copy(notes = listOfNotNull("From an email by $sender", due?.evidence, place?.takeIf { it !in due?.evidence.orEmpty() }, link).joinToString("\n"), dueAt = due?.at, dueHasTime = due?.hasTime ?: false)

/** What sync keeps of one email, encrypted, or null when it is of no use here. Its text is only read, never stored: at most the sentence with the date is. */
fun keepMail(m: Mail, filed: List<MailItem> = emptyList()): EmailEntity? {
    val body = m.text?.let(::plainText)
    val (kind, status) = sortMail(m.sender, m.subject, body, m.receivedAt, filed) ?: return null
    val text = body?.takeIf { kind != MAIL_LEARNING }
    val due = m.calendar?.let { calendarWhen(it) } ?: subjectWhen(m.subject, m.receivedAt) ?: text?.let { textWhen(it, m.receivedAt) }
    // "Location: Mumbai" in other job mail is where the job is, not somewhere to go
    val place = if (kind == MAIL_MEETING || kind == MAIL_EVENT || status == JobStatus.Interview) m.calendar?.let(::calendarPlace) ?: text?.let(::textPlace) else null
    val amount = if (kind == MAIL_SUBSCRIPTION || kind == MAIL_BILL) mailAmount(m.subject + "\n" + text.orEmpty()) else null
    return EmailEntity(m.messageId, m.uid, Vault.encrypt(m.sender), Vault.encrypt(m.subject), m.receivedAt, kind, due?.at, due?.hasTime ?: false, due?.endAt, due?.sure ?: true,
        due?.evidence?.let(Vault::encrypt), listOfNotNull(m.calendar, m.text).firstNotNullOfOrNull(::meetingLink)?.let(Vault::encrypt),
        place = place?.let(Vault::encrypt), amount = amount?.let { Vault.encrypt(it.toString()) }, status = status?.takeIf { it != jobStatus(m.subject) }?.let { Vault.encrypt(it.name) },
        company = if (kind == MAIL_JOB) jobCompany(m.subject, m.sender, body).takeIf { it != jobCompany(m.subject, m.sender) }?.let(Vault::encrypt) else null)
}

/** For mail an older version stored by its subject alone: where that put it, and where it belongs now ([kind], null when it is of no use). Null when there is nothing to change or to be sure of. */
internal fun refiled(m: Mail, kind: String?, filed: List<MailItem> = emptyList()): Pair<String, String>? {
    val was = mailKind(m.subject, m.receivedAt) ?: return null
    val now = kind ?: MAIL_NONE.takeIf { m.text != null || !worthReading(m, filed) } ?: return null
    return (was to now).takeIf { was != now }
}

/** Readable lines of a plain or HTML text. */
internal fun plainText(raw: String): String = if (!Regex("<(?:html|body|div|p|table|br)\\b", RegexOption.IGNORE_CASE).containsMatchIn(raw)) raw
    else Jsoup.parse(raw).apply { select("script,style").remove(); select("br,p,div,tr,td,th,li,h1,h2,h3").append("\\n") }.text().replace("\\n", "\n")

fun observeMail(ctx: Context): Flow<List<MailItem>> = AppDatabase.get(ctx).emails().observeEmails().map { it.items() }.flowOn(Dispatchers.IO)

/** What the user moved by hand, for [sortMail] to learn from. */
suspend fun filedMail(ctx: Context): List<MailItem> = AppDatabase.get(ctx).emails().moved().items()

private fun List<EmailEntity>.items() = mapNotNull { e ->
        val subject = Vault.decrypt(e.subject) ?: return@mapNotNull null
        MailItem(e.messageId, Vault.decrypt(e.sender).orEmpty(), subject, e.receivedAt, e.kind, e.handled,
            e.dueAt?.let { MailWhen(it, e.dueHasTime, e.endAt, e.sure, e.evidence?.let(Vault::decrypt)) }, e.link?.let(Vault::decrypt), e.place?.let(Vault::decrypt), e.amount?.let(Vault::decrypt)?.let(::parseAmount),
            e.status?.let(Vault::decrypt)?.let { s -> JobStatus.entries.firstOrNull { it.name == s } }, e.company?.let(Vault::decrypt))
    }

fun priorityOf(m: MailItem, now: Long): MailPriority {
    val left = m.due?.let { it.at - now }; val job = m.job
    return when {
        left != null && left <= NEWS_MS -> MailPriority.Urgent
        job == JobStatus.Offer || job == JobStatus.Interview || job == JobStatus.Assessment -> if (now - m.receivedAt < NEWS_MS) MailPriority.Urgent else MailPriority.Important
        job == JobStatus.Rejected || job == JobStatus.Shortlisted || m.kind == MAIL_FOLLOW_UP -> MailPriority.Important
        left != null && left <= 7 * DAY_MS -> MailPriority.Important
        left != null || m.kind == MAIL_EVENT || m.kind == MAIL_LEARNING || m.kind == MAIL_MEETING -> MailPriority.Useful
        else -> MailPriority.Info
    }
}

/** Not answered yet and not past, the most pressing first. */
fun openMail(items: List<MailItem>, now: Long): List<OpenMail> = items.groupBy { cleanSubject(it.subject).lowercase() to it.due?.at }.values
    .filter { same -> same.none { it.handled } }.map { same -> OpenMail(same.maxBy { it.receivedAt }, same.map { it.id }) }
    .filter { (it.item.due?.let { _ -> !isOverdue(it.item.draft(), now) }) ?: (it.item.receivedAt > now - UNDATED_DAYS * DAY_MS) }
    .sortedWith(compareBy({ priorityOf(it.item, now) }, { it.item.due?.at ?: Long.MAX_VALUE }, { -it.item.receivedAt }))

/** What Today shows without being asked: only what presses, and undated news only while it is news. */
fun pressing(items: List<MailItem>, now: Long): List<OpenMail> =
    openMail(items, now).filter { priorityOf(it.item, now) <= MailPriority.Important && (it.item.due != null || now - it.item.receivedAt < NEWS_MS) }

/** Saves the email to the Inbox; one filed under events becomes an event at once, without waiting for the model. A date the event rules would miss is spelled out. */
suspend fun addMailToInbox(ctx: Context, m: MailItem): Boolean {
    val d = extractDates(m.subject, isoDay(m.receivedAt))
    val at = m.due?.takeIf { d.start == null && d.deadline == null }
    val time = at?.takeIf { it.hasTime }?.let { java.text.SimpleDateFormat(" HH:mm", java.util.Locale.US).format(java.util.Date(it.at)) }.orEmpty()
    val payload = parseSharedText(listOfNotNull(m.subject, at?.let { "On ${isoDay(it.at)}$time" }, "From an email by ${senderName(m.sender)}").joinToString("\n"), m.subject) ?: return false
    if (!saveShared(ctx, payload, null)) return false
    val db = AppDatabase.get(ctx)
    if (m.kind == MAIL_EVENT) {
        rescanEvents(ctx)
        db.resources().withoutEvent().firstOrNull { it.originalShareText == payload.text }?.let { setEventType(ctx, it, "other_event") } // the user filed it here, whatever the rules think
    }
    db.emails().setHandled(listOf(m.id)); return true
}

// ---------------------------------------------------------------- alerts

fun mailAlertTitle(m: MailItem): String = m.job?.let { "${it.label}: ${m.company}" } ?: cleanSubject(m.subject)

/** One alert per urgent email, ever. It goes through the reminder engine, so quiet hours, the switch and the history all apply. */
suspend fun alertUrgentMail(ctx: Context) {
    val dao = AppDatabase.get(ctx).reminders(); val now = System.currentTimeMillis()
    val new = pressing(observeMail(ctx).first(), now).map { it.item }.filter { priorityOf(it, now) == MailPriority.Urgent && dao.get(alertId(it.id)) == null }.take(ALERTS_AT_ONCE)
    new.forEach { dao.upsert(ReminderEntity(alertId(it.id), null, null, KIND_EMAIL, mailAlertTitle(it).take(200), null, now, true, null, now)) }
    if (new.isNotEmpty()) reconcileReminders(ctx)
}

private fun alertId(messageId: String) = "email:" + mailRef(messageId)

suspend fun mailForAlert(ctx: Context, reminderId: String): MailItem? = observeMail(ctx).first().firstOrNull { alertId(it.id) == reminderId }

/** The alert's buttons: Handled, or a task on Today. */
suspend fun answerMailAlert(ctx: Context, reminderId: String, addToToday: Boolean) {
    val m = mailForAlert(ctx, reminderId) ?: return
    if (addToToday) saveTodo(ctx, m.draft().copy(onToday = true), m.due != null)
    AppDatabase.get(ctx).emails().setHandled(listOf(m.id))
}
