package com.example.myapplication.events

import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.InterestEntity
import com.example.myapplication.data.ResourceEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar

class EventsTest {
    private val now = GregorianCalendar(2026, 11, 15, 12, 0).timeInMillis // 2026-12-15, device zone
    private val ref = "2026-12-15"

    private fun res(text: String, id: String = "r", title: String? = null, topics: String = "[]", feedback: String? = null) = ResourceEntity(
        id = id, originalShareText = text, canonicalUrl = null, title = title, contentType = "message", sourceApp = null,
        processingStatus = "complete", createdAt = now, updatedAt = now, topicsJson = topics, feedback = feedback)

    private fun ev(start: String? = "2027-03-15", end: String? = null, endTime: String? = null, deadline: String? = null, url: String? = null,
                   flag: String? = null, name: String? = "Design Summit", description: String? = null) = EventEntity(
        "r", "conference", name, description, null, null, start, end, null, endTime, null, null, null, null, url, deadline, null, null, null, "low", "[]", flag, now)

    private fun interest(t: String, w: Double, pinned: Boolean = false, muted: Boolean = false) = InterestEntity(t, w, 1, 0, 0, 0, pinned, muted)

    // ---- detection / classification

    @Test fun detectsEachKind() {
        assertEquals("hackathon", detectEventKind("Join our 24-hour hackathon on 12 April 2027. Register now!", ref))
        assertEquals("webinar", detectEventKind("Free webinar: Design systems at scale, 20 Jan 2027, 6 PM", ref))
        assertEquals("workshop", detectEventKind("UX research workshop on March 5, 2027. Venue: Bangalore", ref))
        assertEquals("conference", detectEventKind("Config Design Conference, 10-12 May 2027, speakers announced", ref))
        assertEquals("meetup", detectEventKind("Product design meetup this Saturday, RSVP on https://lu.ma/abc", ref))
        assertEquals("course", detectEventKind("Course starting 3 Feb 2027, enroll now", ref))
        assertEquals("lecture", detectEventKind("Guest lecture on AI at our campus, 9 Feb 2027, register here", ref))
    }

    @Test fun hackathonWinsOverWorkshop() = assertEquals("hackathon", detectEventKind("Hackathon workshop on 4 April 2027, register", ref))

    @Test fun generalContentIsNotAnEvent() {
        assertNull(detectEventKind("10 lessons I learned at a design conference. A long read on craft.", ref))
        assertNull(detectEventKind("Great article on design systems and tokens", ref))
        assertNull(detectEventKind("Watch the recording of last week's webinar on 5 March 2027, register for the next", ref))
    }

    @Test fun weakKindsNeedTwoSignals() {
        assertNull(detectEventKind("Interesting talk about type design, worth a listen", ref)) // no signals
        assertNull(detectEventKind("This course on Python is great. Register at the site", ref)) // one signal only
    }

    // ---- date extraction

    @Test fun parsesCommonDateShapes() {
        assertEquals("2027-03-15", extractDates("on 15 March 2027", ref).start)
        assertEquals("2027-03-15", extractDates("March 15, 2027", ref).start)
        assertEquals("2027-03-15", extractDates("15th Mar 2027", ref).start)
        assertEquals("2027-03-15", extractDates("2027-03-15", ref).start)
    }

    @Test fun parsesRangesIncludingAcrossMonths() {
        extractDates("15-17 March 2027", ref).let { assertEquals("2027-03-15", it.start); assertEquals("2027-03-17", it.end) }
        extractDates("March 30 - April 2, 2027", ref).let { assertEquals("2027-03-30", it.start); assertEquals("2027-04-02", it.end) }
        extractDates("Dec 30 - Jan 2", ref).let { assertEquals("2026-12-30", it.start); assertEquals("2027-01-02", it.end) }
    }

    @Test fun missingYearIsAssumedAsNextOccurrenceAndFlagged() {
        extractDates("5 March", ref).let { assertEquals("2027-03-05", it.start); assertTrue(it.yearInferred) }
        extractDates("20 December", ref).let { assertEquals("2026-12-20", it.start); assertTrue(it.yearInferred) }
        assertFalse(extractDates("15 March 2027", ref).yearInferred)
    }

    @Test fun impossibleAndAbsentDatesAreNull() {
        assertNull(extractDates("31 February 2027", ref).start)
        assertNull(extractDates("coming soon, stay tuned", ref).start)
        assertNull(extractDates("March 2027", ref).start)
    }

    @Test fun deadlineIsSeparatedFromEventDate() {
        val d = extractDates("Event on 20 April 2027. Register by 10 April 2027.", ref)
        assertEquals("2027-04-20", d.start); assertEquals("2027-04-10", d.deadline)
        assertEquals("2027-03-01", extractDates("Registration closes on 1 March 2027\nSummit: 5 March 2027", ref).deadline)
        assertEquals("2027-03-05", extractDates("Registration closes on 1 March 2027\nSummit: 5 March 2027", ref).start)
    }

    @Test fun deadlineWordingDoesNotLeakIntoTheNextSentence() {
        val d = extractDates("Registration closes 10 January 2027. Event on 20 January 2027 at 6 PM IST on Zoom.", ref)
        assertEquals("2027-01-20", d.start); assertEquals("2027-01-10", d.deadline)
    }

    @Test fun timesAndZone() {
        extractTimes("10 AM - 4 PM IST").let { assertEquals("10:00", it.start); assertEquals("16:00", it.end) }
        extractTimes("from 6:30 pm").let { assertEquals("18:30", it.start); assertNull(it.end) }
        extractTimes("14:00-16:30").let { assertEquals("14:00", it.start); assertEquals("16:30", it.end) }
        extractTimes("11 - 1 pm").let { assertEquals("11:00", it.start); assertEquals("13:00", it.end) }
        assertNull(extractTimes("no time given on 15 March").start)
        assertEquals("IST", extractTimeZone("6 PM IST")); assertEquals("UTC+5:30", extractTimeZone("at 6 PM UTC+5:30")); assertNull(extractTimeZone("6 PM"))
    }

    @Test fun formatPriceAndRegistrationLink() {
        assertEquals("online", extractFormat("Free webinar on Zoom")); assertEquals("hybrid", extractFormat("Hybrid event: in-person and online"))
        assertEquals("online", extractFormat("Venue: Online")); assertNull(extractFormat("Join us on 5 March"))
        assertEquals("Free", extractPrice("Free entry for all")); assertEquals("₹499", extractPrice("Ticket price ₹499 only")); assertNull(extractPrice("Also grab the ₹499 shirt at the merch stand"))
        assertEquals("https://lu.ma/abc", extractRegistrationUrl("RSVP: https://lu.ma/abc."))
        assertEquals("https://x.io/go", extractRegistrationUrl("Register here: https://x.io/go"))
        assertNull(extractRegistrationUrl("Read more at https://blog.example.com/post"))
    }

    // ---- missing fields: nothing invented

    @Test fun missingFieldsStayNullAndAreListed() {
        val e = buildEvent(res("Design workshop soon, details later. Register: https://lu.ma/x", title = "Design workshop"), "workshop", null, now)
        assertNull(e.startDate); assertNull(e.venue); assertNull(e.organiser); assertNull(e.ticketPrice); assertNull(e.timeZone)
        val missing = missingOf(e)
        assertTrue("start date" in missing && "venue" in missing && "organiser" in missing && "ticket price" in missing)
        assertEquals("low", e.confidence)
        assertEquals("https://lu.ma/x", e.registrationUrl)
    }

    @Test fun fullAnnouncementIsHighConfidenceAndComplete() {
        val text = "Design Systems Summit 15 March 2027, 10 AM - 4 PM IST at Taj Hall, Mumbai. Free entry. Register: https://lu.ma/dss"
        val llm = parseEventFields("""{"name":"Design Systems Summit","organiser":null,"speakers":[],"venue":"Taj Hall","city":"Mumbai","audience":null}""", text)
        val e = buildEvent(res(text, title = "Design Systems Summit"), "conference", llm, now)
        assertEquals("2027-03-15", e.startDate); assertEquals("10:00", e.startTime); assertEquals("16:00", e.endTime); assertEquals("IST", e.timeZone)
        assertEquals("Taj Hall", e.venue); assertEquals("Mumbai", e.city); assertEquals("Free", e.ticketPrice)
        assertEquals("high", e.confidence); assertTrue("organiser" in missingOf(e)); assertFalse("venue" in missingOf(e))
    }

    @Test fun modelInventionsAreDroppedBecauseTheyAreNotInTheText() {
        val text = "UX meetup on 5 March 2027 in Pune. Speaker: Asha Rao."
        val llm = parseEventFields("""{"name":"UX Meetup","organiser":"Google","speakers":["Asha Rao","Elon Musk"],"venue":"Hyatt","city":"Pune","audience":null}""", text)!!
        assertEquals(listOf("Asha Rao"), llm.speakers); assertNull(llm.organiser); assertNull(llm.venue); assertEquals("Pune", llm.city)
        assertNull(buildEvent(res(text), "meetup", llm, now).format) // never taken from the model
        assertNull(parseEventFields("not json", text))
        assertNull(parseEventFields("""{"name":"null","venue":"unknown"}""", text)!!.name) // "null" / "unknown" are not values
    }

    @Test fun tentativeAndCancelledFlagsLowerConfidence() {
        val t = buildEvent(res("Design conference 15 March 2027, dates tentative. Register: https://lu.ma/x", title = "Conf"), "conference", null, now)
        assertEquals("tentative", t.statusFlag); assertEquals("low", t.confidence)
        assertEquals("cancelled", extractStatusFlag("The meetup on 5 March has been cancelled"))
        assertEquals("closed", extractStatusFlag("Registrations are now closed"))
    }

    // ---- status and expired events

    @Test fun statusRules() {
        assertEquals(EventStatus.Upcoming, eventStatus(ev(), now))
        assertEquals(EventStatus.RegistrationOpen, eventStatus(ev(url = "https://lu.ma/x"), now))
        assertEquals(EventStatus.DeadlineApproaching, eventStatus(ev(deadline = "2026-12-17"), now))
        assertEquals(EventStatus.RegistrationOpen, eventStatus(ev(deadline = "2027-01-20"), now))
        assertEquals(EventStatus.RegistrationClosed, eventStatus(ev(deadline = "2026-12-10", url = "https://lu.ma/x"), now))
        assertEquals(EventStatus.RegistrationClosed, eventStatus(ev(flag = "closed"), now))
        assertEquals(EventStatus.Cancelled, eventStatus(ev(flag = "cancelled"), now))
        assertEquals(EventStatus.DateNotConfirmed, eventStatus(ev(start = null), now))
        assertEquals(EventStatus.DateNotConfirmed, eventStatus(ev(flag = "tentative"), now))
    }

    @Test fun expiredEventsAreCompletedNotUpcoming() {
        assertEquals(EventStatus.Completed, eventStatus(ev(start = "2026-12-01"), now))
        assertEquals(EventStatus.Completed, eventStatus(ev(start = "2026-12-10", end = "2026-12-14"), now))
        assertEquals(EventStatus.Upcoming, eventStatus(ev(start = "2026-12-14", end = "2026-12-16"), now)) // multi-day, still running
        assertEquals(EventStatus.Completed, eventStatus(ev(start = "2026-12-15", endTime = "09:00"), now)) // today, already ended at 09:00
        assertEquals(EventStatus.Upcoming, eventStatus(ev(start = "2026-12-15", endTime = "23:00"), now))
    }

    @Test fun cancelledBeatsEverythingElse() = assertEquals(EventStatus.Cancelled, eventStatus(ev(start = "2020-01-01", flag = "cancelled"), now))

    // ---- recommendations

    private fun rec(vararg rows: Pair<ResourceEntity, EventEntity>, interests: List<InterestEntity> = emptyList()) = recommendEvents(rows.toList(), interests, now)

    @Test fun expiredCancelledAndClosedAreNeverRecommended() {
        val rows = arrayOf(
            res("x", id = "past") to ev(start = "2026-11-01"), res("x", id = "cx") to ev(flag = "cancelled"),
            res("x", id = "closed") to ev(deadline = "2026-12-01"), res("x", id = "ok") to ev())
        assertEquals(listOf("ok"), rec(*rows).map { it.resource.id })
    }

    @Test fun onlyEventsWithARealReasonAreRecommended() {
        val ux = res("x", id = "ux") to ev(name = "UX Research Workshop")
        val cook = res("y", id = "cook") to ev(name = "Pasta Night Meetup")
        val r = rec(cook, ux)
        assertEquals(listOf("ux"), r.map { it.resource.id }) // the unrelated event is not suggested at all
        assertTrue(r[0].reason.contains("priority"))
    }

    @Test fun learnedInterestAndPinningDriveRelevanceAndReason() {
        val e = res("x", id = "id", topics = "[\"robotics\"]") to ev(name = "Robot Expo")
        assertTrue(rec(e, interests = listOf(interest("robotics", 0.9)))[0].reason.contains("Matches your interest in robotics"))
        assertTrue(rec(e, interests = listOf(interest("robotics", 0.1, pinned = true)))[0].reason.startsWith("Matches a topic you pinned"))
    }

    @Test fun mutedTopicAndNegativeFeedbackExcludeEvents() {
        val e = ev(name = "AI Summit")
        assertTrue(rec(res("x", topics = "[\"ai\"]") to e, interests = listOf(interest("ai", 0.9, muted = true))).isEmpty())
        assertTrue(rec(res("x", feedback = "not_relevant") to e).isEmpty())
    }

    @Test fun soonerEventOutranksLaterOneWhenRelevanceEqual() {
        val soon = res("s", id = "soon") to ev(start = "2026-12-20", name = "AI Meetup")
        val later = res("l", id = "later") to ev(start = "2027-06-20", name = "AI Meetup")
        assertEquals(listOf("soon", "later"), rec(later, soon).map { it.resource.id })
    }

    @Test fun displayHelpers() {
        assertEquals("Date not announced", eventWhen(ev(start = null)))
        assertTrue(eventWhen(ev(start = "2027-03-15", end = "2027-03-17")).contains("–"))
        assertNotNull(eventFormatLabel(ev()))
    }
}
