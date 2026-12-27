package com.example.myapplication.email

import java.util.GregorianCalendar
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Scores the sorting on labelled emails (kind, job status, company, sender, subject, text; all invented).
 * The sorter learns from main/resources/mail/training.tsv. tuning.tsv was used to choose how; exam.tsv was only scored at the end (first score: kind 95%, status 88%, company 80%); exam2.tsv is a later, messier one (before its lessons were learnt: kind 90%, status 78%, company 64%). Never copy from these into the training file.
 */
class MailSortTest {
    private val ist = TimeZone.getTimeZone("Asia/Kolkata"); private val before = TimeZone.getDefault()
    @Before fun zone() = TimeZone.setDefault(ist)
    @After fun back() = TimeZone.setDefault(before)
    private val came = GregorianCalendar(ist).apply { clear(); set(2026, 11, 25, 10, 0) }.timeInMillis

    private class Score(val kind: Double, val status: Double, val company: Double, val misses: List<String>)
    private fun rows(set: String) = javaClass.getResourceAsStream("/mail/$set.tsv")!!.bufferedReader().readLines().map { it.split('\t') }
    private fun score(set: String): Score {
        val all = rows(set); val jobs = all.count { it[0] == MAIL_JOB }; var kind = 0; var status = 0; var company = 0; val misses = mutableListOf<String>()
        for (r in all) {
            val (k, s, c, from, subject) = r; val got = sortMail(from, subject, r[5].replace("\\n", "\n"), came)
            val name = if (got?.kind == MAIL_JOB) jobCompany(subject, from, r[5].replace("\\n", "\n")) else "-"
            if ((got?.kind ?: MAIL_NONE) == k) kind++
            if (k == MAIL_JOB && got?.job?.name == s) status++
            if (k == MAIL_JOB && name.equals(c, true)) company++
            if ((got?.kind ?: MAIL_NONE) != k || (got?.job?.name ?: "-") != s || k == MAIL_JOB && !name.equals(c, true)) misses += "$k/$s/$c but got ${got?.kind}/${got?.job}/$name: $from | $subject | ${r[5]}"
        }
        return Score(kind.toDouble() / all.size, status.toDouble() / jobs, company.toDouble() / jobs, misses)
    }

    @Test fun footersDoNotChangeMuch() {
        val footer = "\n" + "You are receiving this email because you have an account with us. Manage your preferences or unsubscribe at any time. Download our app. Follow us on LinkedIn and Instagram. Privacy policy. Terms of use. All rights reserved. ".repeat(4)
        val r = rows("tuning"); val same = r.count { val t = it[5].replace("\\n", "\n"); sortMail(it[3], it[4], t, came)?.kind == sortMail(it[3], it[4], t + footer, came)?.kind }
        assertTrue("$same of ${r.size}", same >= r.size * 0.9)
    }

    private fun moved(from: String, subject: String, kind: String) = MailItem(subject, from, subject, came, kind)

    @Test fun followsWhereTheUserMovedMailLikeIt() {
        val club = "Pune Sketchers <hi@sketchers.example>"; val filed = listOf(moved(club, "Sunday sketch walk, 20 December", MAIL_LEARNING))
        assertEquals(MAIL_LEARNING, sortMail(club, "Sunday sketch walk, 27 December", "Meet us at 8 AM.", came, filed)!!.kind)
        assertTrue(sortMail("Other <x@other.example>", "Sunday sketch walk, 27 December", "Meet us at 8 AM.", came, filed)?.kind != MAIL_LEARNING) // someone else's mail is not affected
        // "not useful" hides mail like it, but never news about a job
        val hr = "Acme HR <hr@acme.example>"; val useless = listOf(moved(hr, "Interview schedule for UX Designer", MAIL_NONE), moved(club, "Sunday sketch walk, 20 December", MAIL_NONE))
        assertNull(sortMail(club, "Sunday sketch walk, 27 December", "Meet us at 8 AM.", came, useless))
        assertEquals(JobStatus.Interview, sortMail(hr, "Interview schedule for Product Designer", "Your interview is scheduled for 29 December at 3 PM.", came, useless)!!.job)
        // three moves of one sender's different mail speak for the rest
        val three = listOf("Alpha beta", "Gamma delta", "Epsilon zeta").map { moved("MSEDCL <e@msedcl.example>", it, MAIL_OTHER) }
        val bill = "Your electricity bill is due on 5 January"
        assertEquals(MAIL_BILL, sortMail("MSEDCL <e@msedcl.example>", bill, "", came, three.take(2))!!.kind); assertEquals(MAIL_OTHER, sortMail("MSEDCL <e@msedcl.example>", bill, "", came, three)!!.kind)
    }

    @Test fun readsTheOutcomeFromTheText() {
        fun job(text: String) = sortMail("Hooli Careers <careers@hooli.example>", "Update on your application", text, came)?.job
        assertEquals(JobStatus.Rejected, job("Unfortunately, we have decided to move forward with other candidates."))
        assertEquals(JobStatus.Interview, job("We would like to invite you for an interview on 29 December at 3 PM. Please confirm your availability."))
        assertEquals(JobStatus.Offer, job("We are delighted to offer you the position of Product Designer. Please sign the offer letter."))
        assertNull(sortMail("HDFC Bank <loans@hdfc.example>", "Update on your loan application", "Thank you for applying. Your application is under review.", came)?.job)
    }

    @Test fun mailFiledByItsSubjectAloneIsFiledAgain() {
        fun again(from: String, subject: String, text: String?) = Mail("m", 1, from, subject, came, text).let { refiled(it, sortMail(from, subject, text, came)?.kind) }
        assertEquals(MAIL_FOLLOW_UP to MAIL_JOB, again("Hooli Careers <careers@hooli.example>", "Action required: next steps", "Congratulations! You are shortlisted for the UX Designer role. Please complete the online assessment before your interview."))
        assertNull(again("Acme HR <hr@acme.example>", "Interview schedule for UX Designer", "Your interview is on 29 December at 3 PM.")) // already right
        assertNull(again("Asha <asha@gmail.com>", "Hello", "How are you?")) // the old rules never stored it
    }

    @Test fun quotedMailBelowAReplyDoesNotCount() {
        val quoted = "\n\nOn Mon, 21 Dec 2026 at 10:02, Hooli Careers <careers@hooli.example> wrote:\n> Your interview is scheduled for 23 December at 3 PM. Please confirm your interview slot."
        assertEquals(JobStatus.Rejected, sortMail("Hooli Careers <careers@hooli.example>", "Re: your application", "Unfortunately, we have decided to move forward with other candidates.$quoted", came)?.job)
        assertEquals(JobStatus.Interview, sortMail("Hooli Careers <careers@hooli.example>", "Fwd: your application", quoted.trim(), came)?.job) // nothing but the quote: read it
    }

    private fun atLeast(set: String, kind: Double, status: Double, company: Double) = score(set).let { s ->
        assertTrue("$set: kind ${s.kind}, status ${s.status}, company ${s.company}\n" + s.misses.joinToString("\n"), s.kind >= kind && s.status >= status && s.company >= company)
    }
    @Test fun scoresWellOnTheTuningSet() = atLeast("tuning", 0.97, 0.93, 0.9)
    @Test fun scoresWellOnTheExam() = atLeast("exam", 0.94, 0.86, 0.9)
    @Test fun scoresWellOnMessyMail() = atLeast("exam2", 0.92, 0.84, 0.7)
}
