package com.example.myapplication.email

import com.icegreen.greenmail.user.GreenMailUser
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetup
import java.util.Date
import java.util.Properties
import javax.mail.AuthenticationFailedException
import javax.mail.Flags
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMultipart
import javax.mail.internet.MimeMessage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

/** Runs the real sync code against an in-memory IMAP server. */
class GmailTest {
    private val server = GreenMail(ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAP))
    private lateinit var user: GreenMailUser
    private val now = System.currentTimeMillis()

    @Before fun start() { server.start(); user = server.setUser("me@example.com", "me@example.com", "secret") }
    @After fun stop() = server.stop()

    private val inbox get() = server.managers.imapHostManager.getInbox(user)
    private fun props() = Properties().apply { put("mail.store.protocol", "imap"); put("mail.imap.host", "127.0.0.1"); put("mail.imap.port", server.imap.port.toString()) }
    private fun fetch(validity: Long? = null, last: Long = 0, pw: String = "secret") = fetchNew("me@example.com", pw, validity, last, now, props())
    private fun deliver(subject: String, daysAgo: Int = 0) {
        val m = MimeMessage(Session.getInstance(Properties()))
        m.setFrom(InternetAddress("jobs@example.com", "Zoë", "UTF-8")); m.setSubject(subject, "UTF-8"); m.setText("body"); m.saveChanges()
        inbox.appendMessage(m, Flags(), Date(now - daysAgo * 86_400_000L))
    }

    @Test fun firstSyncReadsRecentMailOnlyAndLeavesItUnread() {
        deliver("old", daysAgo = 200); deliver("Interview – tomorrow", daysAgo = 1)
        val m = fetch().mails.single()
        assertEquals("Interview – tomorrow", m.subject); assertEquals("Zoë <jobs@example.com>", m.sender)
        assertFalse(inbox.messages.any { it.flags.contains(Flags.Flag.SEEN) })
    }

    @Test fun laterSyncsReadOnlyWhatIsNew() {
        deliver("one"); val a = fetch()
        val b = fetch(a.uidValidity, a.lastUid)
        assertEquals(0, b.mails.size); assertEquals(a.lastUid, b.lastUid)
        deliver("two")
        assertEquals(listOf("two"), fetch(b.uidValidity, b.lastUid).mails.map { it.subject })
    }

    @Test fun readsTextAndInvitationOnlyWhereWantedAndLeavesItUnread() {
        fun part(body: String, type: String, file: String? = null) = MimeBodyPart().apply { setContent(body, type); setHeader("Content-Type", type); file?.let { fileName = it; disposition = "attachment" } }
        val m = MimeMessage(Session.getInstance(Properties())); m.setFrom(InternetAddress("a@example.com")); m.setSubject("Invitation: review")
        m.setContent(MimeMultipart(part("See you there", "text/plain; charset=utf-8"), part("BEGIN:VEVENT", "text/calendar; charset=utf-8"), part("secret file", "text/plain", "notes.txt"))); m.saveChanges()
        inbox.appendMessage(m, Flags(), Date(now)); deliver("Newsletter")
        val mails = fetchNew("me@example.com", "secret", null, 0, now, props()) { it.subject.startsWith("Invitation") }.mails
        val a = mails.first { it.subject == "Invitation: review" }
        assertEquals("See you there", a.text?.trim()); assertEquals("BEGIN:VEVENT", a.calendar?.trim())
        assertNull(mails.first { it.subject == "Newsletter" }.text)
        assertFalse(inbox.messages.any { it.flags.contains(Flags.Flag.SEEN) })
    }

    @Test fun emptyInboxStillSetsACheckpoint() {
        val a = fetch(); assertEquals(0, a.mails.size)
        deliver("first"); assertEquals(1, fetch(a.uidValidity, a.lastUid).mails.size)
    }

    @Test fun changedUidValidityStartsOver() {
        deliver("one"); val a = fetch()
        assertEquals(1, fetch(a.uidValidity + 1, a.lastUid).mails.size)
    }

    @Test fun wrongPasswordIsAnAuthError() { assertThrows(AuthenticationFailedException::class.java) { fetch(pw = "nope") } }

    @Test fun onlyAppPasswordsAreAccepted() {
        assertEquals("abcdefghijklmnop", cleanAppPassword(" abcd efgh ijkl mnop "))
        assertNull(cleanAppPassword("MyRealPassword1!")); assertNull(cleanAppPassword("abcd"))
    }
}
