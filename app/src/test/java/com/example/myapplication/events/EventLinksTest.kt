package com.example.myapplication.events

import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.InterestEntity
import com.example.myapplication.data.ResourceEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar

class EventLinksTest {
    private val now = GregorianCalendar(2026, 11, 15, 12, 0).timeInMillis
    private val day = 86_400_000L

    private fun res(id: String, topics: String = "[]", title: String? = id, ageDays: Double = 0.0, dismissed: Boolean = false) = ResourceEntity(
        id = id, originalShareText = id, canonicalUrl = null, title = title, contentType = "article", sourceApp = null, processingStatus = "complete",
        createdAt = now - (ageDays * day).toLong(), updatedAt = now, isDismissed = dismissed, topicsJson = topics)

    private fun ev(id: String, name: String? = "Gathering", start: String? = "2027-01-20", time: String? = null, end: String? = null, city: String? = null, format: String? = null,
                   attendance: String? = null, reg: String? = null, source: String? = null, url: String? = null, reflectedAt: Long? = null) = EventEntity(
        id, "workshop", name, null, null, null, start, end, time, null, null, null, city, format, url, reg, null, null, source, "low", "[]", null, 0L, attendance = attendance, reflectedAt = reflectedAt)

    private fun rec(rows: List<Pair<ResourceEntity, EventEntity>>, rc: RecContext = RecContext(), interests: List<InterestEntity> = emptyList()) = recommendEvents(rows, interests, now, rc)

    // ---- relationship between saved resources and events

    @Test fun savingSeveralResourcesOnATopicSurfacesMatchingEventsAndSaysWhy() {
        val lib = listOf(res("a", "[\"robotics\"]"), res("b", "[\"robotics\"]"), res("c", "[\"robotics\"]"))
        val r = rec(listOf(res("e1", "[\"robotics\"]") to ev("e1", "Robot Builders Day")), RecContext(library = lib))
        assertEquals(1, r.size); assertEquals("You saved 3 resources about robotics", r[0].reason)
    }

    @Test fun withoutAnyLibraryOrInterestAnUnrelatedEventIsNotRecommended() =
        assertTrue(rec(listOf(res("e1", "[\"robotics\"]") to ev("e1", "Robot Builders Day"))).isEmpty())

    @Test fun moreSavedResourcesRankAnEventHigher() {
        val one = rec(listOf(res("e", "[\"robotics\"]") to ev("e", "Robot Day")), RecContext(library = listOf(res("a", "[\"robotics\"]"))))[0].score
        val three = rec(listOf(res("e", "[\"robotics\"]") to ev("e", "Robot Day")), RecContext(library = List(3) { res("a$it", "[\"robotics\"]") }))[0].score
        assertTrue(three > one)
    }

    @Test fun prepResourcesAreFoundByTopicAndExplained() {
        val e = res("ev", "[\"design systems\"]") to ev("ev", "Design Systems Conf")
        val lib = listOf(res("tokens", "[\"design systems\"]", "Design tokens"), res("pasta", "[\"cooking\"]"), res("gone", "[\"design systems\"]", dismissed = true))
        val prep = prepResources(e.first, e.second, lib)
        assertEquals(listOf("tokens"), prep.map { it.resource.id }); assertTrue(prep[0].reason.contains("design systems"))
    }

    @Test fun relatedEventsAppearOnALearningItemButNotPastOnes() {
        val item = res("ux", "[\"ux research\"]")
        val upcoming = res("e1", "[\"ux research\"]") to ev("e1", "UX Research Workshop")
        val past = res("e2", "[\"ux research\"]") to ev("e2", "Old UX Research Meetup", start = "2026-01-10")
        val other = res("e3", "[\"cooking\"]") to ev("e3", "Pasta Night")
        assertEquals(listOf("e1"), relatedEvents(item, listOf(upcoming, past, other), now).map { it.resource.id })
    }

    // ---- selectivity, commitments, location, registration

    @Test fun commitmentsLowerTheScoreButNeverBelowTheFloor() {
        val rows = listOf(res("e", "[\"ai\"]") to ev("e", "AI Summit"))
        val free = rec(rows)[0].score; val busy = rec(rows, RecContext(activeTasks = 4))[0].score; val swamped = rec(rows, RecContext(activeTasks = 40))[0].score
        assertTrue(busy < free); assertEquals(free * 0.7, swamped, 1e-9)
    }

    @Test fun homeCityFavoursLocalAndOnlineOverFarAwayInPerson() {
        fun score(city: String?, format: String?) = rec(listOf(res("e", "[\"ai\"]") to ev("e", "AI Summit", city = city, format = format)), RecContext(homeCity = "Pune"))[0].score
        assertTrue(score("Pune", "offline") > score("Delhi", "offline")); assertEquals(score("Pune", "offline"), score("Delhi", "online"), 1e-9)
        assertTrue(score(null, "offline") in score("Delhi", "offline")..score("Pune", "offline"))
        assertEquals(rec(listOf(res("e", "[\"ai\"]") to ev("e", "AI Summit", city = "Delhi", format = "offline")))[0].score, // no city set: location ignored
            rec(listOf(res("e", "[\"ai\"]") to ev("e", "AI Summit", city = "Pune", format = "offline")))[0].score, 1e-9)
    }

    @Test fun openRegistrationOutranksNoRegistrationInfo() {
        val withUrl = rec(listOf(res("e", "[\"ai\"]") to ev("e", "AI Summit", url = "https://lu.ma/x")))[0].score
        assertTrue(withUrl > rec(listOf(res("e", "[\"ai\"]") to ev("e", "AI Summit")))[0].score)
    }

    @Test fun eventsYouRegisteredForAttendedOrDeclinedAreNotRecommended() {
        for (a in listOf("registered", "attended", "not_attending")) assertTrue(a, rec(listOf(res("e", "[\"ai\"]") to ev("e", "AI Summit", attendance = a))).isEmpty())
        assertEquals(1, rec(listOf(res("e", "[\"ai\"]") to ev("e", "AI Summit", attendance = "saved"))).size) // saved/interested stay on the radar
    }

    @Test fun eventClashingWithARegisteredOneIsNotRecommended() {
        val registered = ev("reg", "Booked Event", start = "2027-01-20", time = "10:00", attendance = "registered")
        val clash = res("e", "[\"ai\"]") to ev("e", "AI Summit", start = "2027-01-20", time = "11:00")
        val free = res("f", "[\"ai\"]") to ev("f", "AI Meetup", start = "2027-01-22", time = "11:00")
        assertEquals(listOf("f"), rec(listOf(clash, free), RecContext(committed = listOf(registered))).map { it.resource.id })
    }

    @Test fun duplicatesCollapseToOneRecommendation() {
        val a = res("a", "[\"ai\"]") to ev("a", "AI Summit 2027", url = "https://lu.ma/ai-summit?ref=wa")
        val b = res("b", "[\"ai\"]") to ev("b", "Totally different title", url = "https://www.lu.ma/ai-summit/")
        val c = res("c", "[\"ai\"]") to ev("c", "AI Summit 2027", start = "2027-01-20") // same name and date, no link
        assertEquals(1, rec(listOf(a, b, c)).size)
    }

    // ---- duplicates and clashes

    @Test fun duplicateKeysMatchOnLinkOrOnNamePlusDate() {
        assertEquals(1, duplicatesOf(ev("a", url = "https://lu.ma/x"), listOf(ev("b", url = "https://lu.ma/x?utm=1"), ev("c", "Something else entirely", url = "https://lu.ma/y"))).size)
        assertEquals(1, duplicatesOf(ev("a", "Design Systems Summit"), listOf(ev("b", "design systems summit!"), ev("c", "Design Systems Summit", start = "2027-02-01"))).size)
        assertTrue(duplicatesOf(ev("a", name = null, start = null), listOf(ev("b", name = null, start = null))).isEmpty()) // nothing to match on: never guess
    }

    @Test fun overlapKinds() {
        assertEquals("overlaps in time", overlapKind(ev("a", time = "10:00"), ev("b", time = "11:00")))
        assertNull(overlapKind(ev("a", time = "09:00"), ev("b", time = "14:00")))
        assertEquals("same day", overlapKind(ev("a"), ev("b", time = "14:00")))
        assertEquals("overlapping dates", overlapKind(ev("a", start = "2027-01-20", end = "2027-01-22"), ev("b", start = "2027-01-21")))
        assertNull(overlapKind(ev("a", start = "2027-01-20"), ev("b", start = "2027-01-21"))); assertNull(overlapKind(ev("a", start = null), ev("b")))
    }

    // ---- lifecycle

    @Test fun lifecycleIsOnlyAdvancedByWhatTheUserConfirmed() {
        assertEquals(Stage.Discovered, eventStage(ev("a"), false))
        assertEquals(Stage.Recommended, eventStage(ev("a"), true))
        assertEquals(Stage.Saved, eventStage(ev("a", attendance = "saved"), true))
        assertEquals(Stage.Interested, eventStage(ev("a", attendance = "interested"), false))
        assertEquals(Stage.Registered, eventStage(ev("a", attendance = "registered"), true))
        assertEquals(Stage.Attended, eventStage(ev("a", attendance = "attended"), false))
        assertEquals(Stage.Reflected, eventStage(ev("a", attendance = "attended", reflectedAt = 5L), false))
    }

    @Test fun aRegistrationLinkAloneNeverImpliesRegistration() {
        val e = buildEvent(res("e", title = "Webinar"), "webinar", null, now).copy(registrationUrl = "https://lu.ma/x")
        assertNull(e.attendance); assertEquals(Stage.Discovered, eventStage(e, false))
    }

    @Test fun reAnalysisKeepsEverythingTheUserDid() {
        val prev = ev("a", attendance = "attended", reflectedAt = 9L).copy(reflLearned = "L", reflNext = "N")
        val rebuilt = ev("a", name = "Renamed").keepingUserState(prev)
        assertEquals("attended", rebuilt.attendance); assertEquals("L", rebuilt.reflLearned); assertEquals("N", rebuilt.reflNext); assertEquals(9L, rebuilt.reflectedAt); assertEquals("Renamed", rebuilt.name)
        assertFalse(ev("a").keepingUserState(null).attendance != null)
    }
}
