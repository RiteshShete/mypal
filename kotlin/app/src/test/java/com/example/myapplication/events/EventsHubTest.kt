package com.example.myapplication.events

import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.ResourceEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar

class EventsHubTest {
    private val now = GregorianCalendar(2026, 11, 15, 12, 0).timeInMillis // Tuesday 2026-12-15
    private val ref = "2026-12-15"

    private fun res(id: String, dismissed: Boolean = false) = ResourceEntity(
        id = id, originalShareText = "x", canonicalUrl = null, title = id, contentType = "message", sourceApp = null,
        processingStatus = "complete", createdAt = now, updatedAt = now, isDismissed = dismissed)

    private fun ev(id: String, start: String? = "2027-01-10", deadline: String? = null, flag: String? = null, attendance: String? = null,
                   focusDay: String? = null, focusWeek: String? = null) = EventEntity(
        id, "webinar", id, null, null, null, start, null, null, null, null, null, null, null, null, deadline, null, null, null, "low", "[]", flag, now,
        attendance = attendance, focusDay = focusDay, focusWeek = focusWeek)

    private fun row(id: String, e: EventEntity = ev(id), dismissed: Boolean = false) = res(id, dismissed) to e

    // ---- new event types

    @Test fun detectsDesignSessionsAndCollegeEvents() {
        assertEquals("design_session", detectEventKind("Open design critique session on 20 Jan 2027 at 6 PM. Register here", ref))
        assertEquals("college_event", detectEventKind("Annual tech fest at our college on 12 March 2027, register now", ref))
        assertEquals("college_event", detectEventKind("Inter-college coding competition, 5 Feb 2027, RSVP below", ref))
    }

    @Test fun existingKindsAreUnchangedByTheNewOnes() {
        assertEquals("lecture", detectEventKind("Guest lecture on AI at our campus, 9 Feb 2027, register here", ref))
        assertEquals("hackathon", detectEventKind("Inter-college hackathon on 12 April 2027. Register now!", ref))
        assertEquals("Design session", kindLabel("design_session")); assertEquals("College event", kindLabel("college_event"))
    }

    @Test fun aKindWordAloneStillIsNotAnEvent() {
        assertNull(detectEventKind("10 lessons I learned from a design critique", ref))
    }

    // ---- status tones

    @Test fun everyStatusHasADistinctMeaning() {
        assertEquals(Tone.Success, statusTone(EventStatus.RegistrationOpen)); assertEquals(Tone.Warning, statusTone(EventStatus.DeadlineApproaching))
        assertEquals(Tone.Error, statusTone(EventStatus.Cancelled)); assertEquals(Tone.Muted, statusTone(EventStatus.Completed))
        assertEquals(Tone.Muted, statusTone(EventStatus.RegistrationClosed)); assertEquals(Tone.Primary, statusTone(EventStatus.Upcoming))
    }

    // ---- grouping

    @Test fun groupsSavedUpcomingAndPast() {
        val g = groupEvents(listOf(
            row("saved", ev("saved", attendance = "saved")), row("reg", ev("reg", start = "2027-01-05", attendance = "registered")),
            row("open", ev("open", start = "2027-02-01")), row("undated", ev("undated", start = null)),
            row("done", ev("done", start = "2026-11-01")), row("cancel", ev("cancel", flag = "cancelled")),
            row("no", ev("no", attendance = "not_attending")), row("gone", dismissed = true)), now)
        assertEquals(listOf("reg", "saved"), g.saved.map { it.first.id })        // earliest first
        assertEquals(listOf("open", "undated"), g.upcoming.map { it.first.id })  // undated last
        assertEquals(setOf("done", "cancel", "no"), g.past.map { it.first.id }.toSet())
        assertTrue(g.saved.size + g.upcoming.size + g.past.size == 7)            // the dismissed one is in no group
    }

    @Test fun registrationClosedEventsAreNotOffered() {
        val g = groupEvents(listOf(row("late", ev("late", deadline = "2026-12-01"))), now)
        assertEquals(listOf("late"), g.past.map { it.first.id }); assertTrue(g.upcoming.isEmpty())
    }

    // ---- today / this week pins

    @Test fun weekStartIsMonday() {
        assertEquals("2026-12-14", weekStartIso("2026-12-15")); assertEquals("2026-12-14", weekStartIso("2026-12-20")); assertEquals("2026-12-21", weekStartIso("2026-12-21"))
    }

    @Test fun pinsLapseByThemselves() {
        assertEquals(Focus.Today, focusOf(ev("a", focusDay = ref), ref))
        assertNull(focusOf(ev("a", focusDay = "2026-12-14"), ref))                       // yesterday's pin
        assertEquals(Focus.Week, focusOf(ev("a", focusWeek = "2026-12-14"), ref))
        assertNull(focusOf(ev("a", focusWeek = "2026-12-07"), ref))                      // last week's pin
    }

    @Test fun focusedEventsSkipOnesThatAreOverOrDeclined() {
        val list = focusedEvents(listOf(
            row("week", ev("week", start = "2026-12-18", focusWeek = "2026-12-14")), row("today", ev("today", start = "2026-12-30", focusDay = ref)),
            row("over", ev("over", start = "2026-12-01", focusDay = ref)), row("no", ev("no", focusDay = ref, attendance = "not_attending")),
            row("plain")), now)
        assertEquals(listOf("today", "week"), list.map { it.first.id })
    }

    // ---- editing

    private val base = ev("e")
    private fun edit(url: String = "", deadline: String = "", format: String? = null, speakers: String = "") =
        EventEdit("My event", " Org ", speakers, "", "", format, url, deadline, "")

    @Test fun editStoresOnlyWhatWasTyped() {
        val r = applyEventEdit(base, edit(url = "https://x.org/reg", deadline = "2026-12-30", format = "online", speakers = "Ann, Bob,\nAnn"))
        val e = r.event!!
        assertEquals("My event", e.name); assertEquals("Org", e.organiser); assertEquals("https://x.org/reg", e.registrationUrl)
        assertEquals("""["Ann","Bob"]""", e.speakersJson); assertNull(e.venue); assertNull(e.ticketPrice)
        assertTrue(e.userSet); assertTrue("ticket price" in com.example.myapplication.ai.fromJsonArray(e.missingJson)); assertTrue("registration link" !in com.example.myapplication.ai.fromJsonArray(e.missingJson))
    }

    @Test fun badInputIsRejectedNotGuessed() {
        assertEquals(setOf("url"), applyEventEdit(base, edit(url = "not a link")).errors.keys)
        assertEquals(setOf("deadline"), applyEventEdit(base, edit(deadline = "30/12/2026")).errors.keys)
        assertEquals(setOf("deadline"), applyEventEdit(base, edit(deadline = "2026-02-31")).errors.keys)
        assertNull(applyEventEdit(base, edit(url = "ftp://x")).event)
    }

    @Test fun clearingAFieldMakesItNotStatedAgain() {
        val filled = applyEventEdit(base, edit(url = "https://x.org")).event!!
        assertNull(applyEventEdit(filled, edit(url = "")).event!!.registrationUrl)
    }
}
