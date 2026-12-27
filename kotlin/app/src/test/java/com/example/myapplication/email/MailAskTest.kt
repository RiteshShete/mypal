package com.example.myapplication.email

import java.util.GregorianCalendar
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MailAskTest {
    private val ist = TimeZone.getTimeZone("Asia/Kolkata"); private val before = TimeZone.getDefault()
    @Before fun zone() = TimeZone.setDefault(ist)
    @After fun back() = TimeZone.setDefault(before)
    private fun at(y: Int, m: Int, d: Int, h: Int = 0) = GregorianCalendar(ist).apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis
    private val now = at(2026, 12, 23, 10) // a Wednesday
    private fun mail(s: String, from: String = "Zoë <z@example.com>", daysAgo: Int = 0, place: String? = null, amount: String? = null, link: String? = null): MailItem {
        val came = now - daysAgo * 86_400_000L
        return MailItem(s + daysAgo, from, s, came, mailKind(s, came) ?: MAIL_OTHER, false, subjectWhen(s, came), link, place, amount?.let(::parseAmount))
    }
    private val box by lazy { listOf(mail("Interview for UX Designer at Acme on 25 Dec at 3 PM"), mail("Interview at Globex on 29 Dec at 11 AM"), mail("Interview with Initech", daysAgo = 3),
        mail("Your application was sent to Hooli", "LinkedIn <jobs@linkedin.com>", 15), mail("Electricity bill due on 26 Dec", "Power Co <b@power.example>", amount = "₹1,240")) } // lazy: made after the time zone is set
    private fun ask(q: String) = answerFromMail(q, box, now)

    @Test fun listsWhatIsAskedForAndOnlyThat() {
        val week = ask("What interviews do I have this week?")!!
        assertTrue(week, week.startsWith("You have 1 interview this week:\n• Interview: Acme: Fri 25 Dec, 3:00 PM")); assertFalse("Globex" in week)
        assertTrue(week, "No date found" in week && "Initech" in week) // never silently left out
        assertTrue(ask("interviews next week")!!.let { "Globex" in it && "Acme" !in it })
        assertTrue(ask("What is due on Saturday?")!!.let { "Electricity" in it && "₹1,240" in it })
        assertTrue(ask("Any bills tomorrow?")!!.startsWith("I found no bills tomorrow."))
        assertEquals("None of your synced emails mention “Umbrella”.", ask("When is my interview with Umbrella?"))
        assertTrue(ask("When is my interview with Acme?")!!.let { "Acme" in it && "Globex" !in it })
        assertTrue(ask("What is my job application status?")!!.let { "4 applications" in it && "Hooli: Applied" in it && "no news for 15 days" in it })
        assertTrue(ask("What did I get last week?")!!.let { "Initech" in it || "I found no" in it })
        assertNull(ask("Who is recruiting at Hooli?")); assertEquals(1, mailMatches("Tell me about Hooli", box).size); assertEquals(0, mailMatches("Tell me about cats", box).size)
    }

    @Test fun readsPrices() {
        mapOf("Your plan\nTotal: Rs. 649.00 per month" to "₹649/month", "You will be charged ₹1,499/year" to "₹1,499/year", "Save ₹200 today\nAmount due\n₹1,240.50" to "₹1,240.50",
            "Free trial, then $9.99 a month" to "$9.99/month", "Monthly plan\nINR 199" to "₹199/month").forEach { (t, a) -> assertEquals(t, a, mailAmount(t)?.toString()); assertEquals(mailAmount(t), parseAmount(a)) }
        listOf("Get ₹500 cashback on your payment", "Your plan is active", "We raised $5 million").forEach { assertNull(it, mailAmount(it)) }
    }

    @Test fun totalsSubscriptionsOncePerServiceWithoutCancelledOnes() {
        val google = "Google Play <no-reply@google.example>"
        val subs = subscriptions(listOf(mail("Your subscription has been renewed", "Netflix <i@n.example>", 2, amount = "₹649/month"), mail("Your subscription has been renewed", "Netflix <i@n.example>", 32, amount = "₹499/month"),
            mail("Payment received for your subscription", "Gym <g@g.example>", 1, amount = "₹1,000"), mail("Payment received for your subscription", "Gym <g@g.example>", 31),
            mail("Your subscription to Calm will renew on 30 Dec", google, amount = "₹1,200/year"), mail("Your Notion subscription", google, amount = "$8"),
            mail("Your subscription has been cancelled", "Hulu <h@h.example>", 1), mail("Your subscription renews soon", "Hulu <h@h.example>", 9, amount = "₹300/month")))
        assertEquals(setOf("Netflix", "Gym", "Calm", "Notion"), subs.map { it.name }.toSet())
        assertEquals("₹1,749", monthlyTotal(subs)); assertTrue("not counted" in subscriptionText(subs)); assertNull(monthlyTotal(emptyList()))
        assertNull(mailKind("50% off your subscription", now))
        assertEquals("Keep or cancel: Netflix", mailPlan(mail("Your subscription has been renewed", "Netflix <i@n.example>"), emptyMap(), now).single().title)
    }

    @Test fun findsRolesAndPlacesWithoutGuessing() {
        mapOf("Interview for UX Designer at Acme on 25 Dec" to "UX Designer", "Your application for the position of Data Analyst - Acme" to "Data Analyst", "Interview scheduled for 28 Dec" to null,
            "Thank you for applying to Acme" to null, "Interview at Globex" to null, "Interview scheduled for tomorrow" to null).forEach { (s, r) -> assertEquals(s, r, jobRole(s)) }
        assertEquals("4th Floor, Tower B, Powai, Mumbai", textPlace("Hi,\nVenue: 4th Floor, Tower B, Powai, Mumbai\nThanks")); assertEquals("12 Hill Road", textPlace("Address:\n12 Hill Road"))
        listOf("Location: Online", "Venue: https://zoom.us/j/1", "Where: Google Meet", "We love this place").forEach { assertNull(it, textPlace(it)) }
        assertNull(calendarPlace("BEGIN:VEVENT\nLOCATION:Microsoft Teams Meeting\nEND:VEVENT"))
    }

    @Test fun leavesTimeToGetThere() {
        val s = "Interview at Acme on 28 Dec at 3 PM"
        val p = mailPlan(mail(s, place = "Powai, Mumbai"), emptyMap(), now, travelMin = 90)
        val go = p.last().block!!; assertEquals("Travel to: Powai, Mumbai", go.title); assertEquals(810 to 900, go.startMin to go.endMin)
        assertEquals(at(2026, 12, 28, 13), p[0].remindAt) // half an hour before leaving
        val base = mailPlan(mail(s), emptyMap(), now).size
        assertEquals(base, mailPlan(mail(s, place = "Powai", link = "https://meet.google.com/x"), emptyMap(), now, travelMin = 90).size); assertEquals(base + 1, p.size)
        assertEquals(base, mailPlan(mail(s, place = "Powai"), emptyMap(), now, travelMin = 0).size)
    }
}
