package com.example.myapplication.email

import java.util.Date
import java.util.Properties
import javax.mail.FetchProfile
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Session
import javax.mail.UIDFolder
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage
import javax.mail.search.ComparisonTerm
import javax.mail.search.ReceivedDateTerm
import com.sun.mail.imap.IMAPFolder

const val FIRST_SYNC_DAYS = 30
const val FIRST_SYNC_MAX = 200
private const val BATCH = 200

class Mail(val messageId: String, val uid: Long, val sender: String, val subject: String, val receivedAt: Long)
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

/**
 * Reads the headers of inbox mail newer than [lastUid]; without a usable checkpoint, of the last 30 days (newest 200). Blocking.
 * An app password could change mail, so the inbox is opened READ_ONLY and nothing here writes: keep it that way.
 * shortcut: inbox only, so mail that a filter archives on arrival is not seen; read "All Mail" if that matters.
 */
fun fetchNew(address: String, password: String, uidValidity: Long?, lastUid: Long, now: Long, props: Properties = gmailProps()): Fetched {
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
        val base = if (validity == uidValidity) lastUid else (inbox.uidNext - 1).coerceAtLeast(0)
        return Fetched(validity, maxOf(base, mails.maxOfOrNull { it.uid } ?: 0), mails)
    } finally { runCatching { store.close() } }
}
