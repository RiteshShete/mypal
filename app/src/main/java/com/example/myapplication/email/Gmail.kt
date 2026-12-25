package com.example.myapplication.email

import java.util.Date
import java.util.Properties
import javax.mail.FetchProfile
import javax.mail.Folder
import javax.mail.Message
import javax.mail.MessagingException
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.UIDFolder
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.search.ComparisonTerm
import javax.mail.search.ReceivedDateTerm
import com.sun.mail.imap.IMAPFolder
import com.sun.mail.imap.IMAPMessage

const val FIRST_SYNC_DAYS = 180
const val FIRST_SYNC_MAX = 2000
private const val BATCH = 200
private const val TEXTS_MAX = 400 // per sync, newest first
private const val TEXT_BYTES_MAX = 400_000

class Mail(val messageId: String, val uid: Long, val sender: String, val subject: String, val receivedAt: Long, val text: String? = null, val calendar: String? = null)
class Fetched(val uidValidity: Long, val lastUid: Long, val mails: List<Mail>)

/** Google shows app passwords as four groups of four letters. Null for anything else, so a real account password is never sent or stored. */
fun cleanAppPassword(input: String): String? = input.filterNot { it.isWhitespace() }.lowercase().takeIf { Regex("[a-z]{16}").matches(it) }

private fun senderText(a: InternetAddress?) = listOfNotNull(a?.personal, a?.address?.let { "<$it>" }).joinToString(" ").take(300)

internal fun gmailProps() = Properties().apply {
    put("mail.store.protocol", "imaps")
    put("mail.imaps.host", "imap.gmail.com"); put("mail.imaps.port", "993")
    put("mail.imaps.ssl.checkserveridentity", "true") // off by default in this library
    put("mail.imaps.connectiontimeout", "15000"); put("mail.imaps.timeout", "30000"); put("mail.imaps.writetimeout", "15000")
}

/** The readable text and the calendar invitation of a message. The caller sets peek, so reading does not mark it as read. */
private fun texts(p: Part): Pair<String?, String?> = when {
    p.disposition.equals(Part.ATTACHMENT, true) || p.size > TEXT_BYTES_MAX && !p.isMimeType("multipart/*") -> null to null
    p.isMimeType("text/calendar") -> null to p.inputStream.bufferedReader().readText()
    p.isMimeType("text/plain") || p.isMimeType("text/html") -> (p.content as? String) to null
    p.isMimeType("multipart/*") -> (p.content as Multipart).let { mp -> (0 until mp.count).map { texts(mp.getBodyPart(it)) } }.let { all ->
        all.mapNotNull { it.first }.joinToString("\n").ifBlank { null } to all.firstNotNullOfOrNull { it.second }
    }
    else -> null to null
}

/**
 * Reads the headers of inbox mail, and for those that [wantsText] the text and calendar invitation too (never attachments), newer than [lastUid]; without a usable checkpoint, of the last 180 days (newest 2000). Blocking.
 * An app password could change mail, so the inbox is opened READ_ONLY and nothing here writes: keep it that way.
 * shortcut: inbox only, so mail that a filter archives on arrival is not seen; read "All Mail" if that matters.
 */
fun fetchNew(address: String, password: String, uidValidity: Long?, lastUid: Long, now: Long, props: Properties = gmailProps(), wantsText: (Mail) -> Boolean = { false }): Fetched {
    val store = Session.getInstance(props).store
    try {
        store.connect(address, password)
        val inbox = store.getFolder("INBOX") as IMAPFolder
        inbox.open(Folder.READ_ONLY)
        val validity = inbox.uidValidity
        val found: List<Message> = if (validity == uidValidity) inbox.getMessagesByUID(lastUid + 1, UIDFolder.LASTUID).toList()
        else inbox.search(ReceivedDateTerm(ComparisonTerm.GE, Date(now - FIRST_SYNC_DAYS * 86_400_000L))).toList().takeLast(FIRST_SYNC_MAX)
        val profile = FetchProfile().apply { add(FetchProfile.Item.ENVELOPE); add(UIDFolder.FetchProfileItem.UID) }
        val mails = found.chunked(BATCH).flatMap { part ->
            inbox.fetch(part.toTypedArray(), profile)
            part.filterNot { it.isExpunged }.map { m ->
                val uid = inbox.getUID(m)
                val from = m.from?.firstOrNull()
                Mail((m as MimeMessage).messageID ?: "uid:$validity:$uid", uid, senderText(from as? InternetAddress), (m.subject ?: "").take(500), (m.receivedDate ?: Date(now)).time)
            }
        }.filter { validity != uidValidity || it.uid > lastUid } // IMAP answers "n:*" with the newest message even when it is older than n
        val wanted = mails.filter(wantsText).sortedByDescending { it.uid }.take(TEXTS_MAX).map { it.uid }.toSet()
        val full = mails.map { m ->
            if (m.uid !in wanted) return@map m
            val (text, calendar) = try { inbox.getMessageByUID(m.uid)?.let { msg -> (msg as IMAPMessage).peek = true; texts(msg) } ?: (null to null) }
            catch (e: Exception) { if (!store.isConnected) throw MessagingException("Connection lost while reading", e); null to null } // one odd email must not stop the rest
            Mail(m.messageId, m.uid, m.sender, m.subject, m.receivedAt, text, calendar)
        }
        val base = if (validity == uidValidity) lastUid else (inbox.uidNext - 1).coerceAtLeast(0)
        return Fetched(validity, maxOf(base, mails.maxOfOrNull { it.uid } ?: 0), full)
    } finally { runCatching { store.close() } }
}
