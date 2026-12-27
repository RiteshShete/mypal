package com.example.myapplication.insights

import com.example.myapplication.data.ExperienceRating
import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.RoutineEntity
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.rhythm.CAT_FOCUS
import com.example.myapplication.rhythm.CAT_WORKOUT
import com.example.myapplication.rhythm.OUTCOME_DONE
import com.example.myapplication.rhythm.newSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class WeeklyReviewTest {
    private val zone = TimeZone.getTimeZone("Europe/London")
    private val hour = 3_600_000L
    private fun at(d: Int, h: Int) = GregorianCalendar(zone).apply { clear(); set(2026, 11, d, h, 0) }.timeInMillis
    private fun day(d: Int) = "2026-12-%02d".format(d)
    private fun session(id: String, title: String, d: Int, cat: String = CAT_FOCUS, block: String? = null, r: ExperienceRating? = null) =
        newSession(title, cat, at(d, 9), start = at(d, 9), end = at(d, 10)).copy(id = id, outcome = OUTCOME_DONE, blockId = block, rating = r)
    private fun block(id: String, title: String, d: Int, routine: String? = null, skipped: Boolean = false) =
        TimeBlockEntity(id, day(d), 9 * 60, 10 * 60, title, CAT_FOCUS, routineId = routine, createdAt = 0, updatedAt = 0, skipped = skipped)
    private fun week(blocks: List<TimeBlockEntity> = emptyList(), sessions: List<com.example.myapplication.data.ActivitySessionEntity> = emptyList(),
                     moods: List<MoodEntryEntity> = emptyList(), routines: List<RoutineEntity> = emptyList()) =
        WeekData(day(14), at(14, 0), at(21, 0), blocks, sessions, moods, routines)

    @Test fun belowTheMinimumItSaysWhatIsMissingInsteadOfConcluding() {
        val w = week(sessions = listOf(session("a", "Run", 14, r = ExperienceRating(fulfilment = 5)), session("b", "Read", 15, r = ExperienceRating(fulfilment = 2))),
            moods = listOf(MoodEntryEntity(day(14), "evening", 4, 3, null, 0, 0)))
        val e = experience(w, zone)
        assertFalse(e.enough); assertEquals(2, e.support); assertEquals("Fulfilment: not enough yet (2 of 3 ratings)", e.lines[2])
        assertEquals(2, e.evidence.size)                                   // the records can still be inspected
        assertFalse(moodAndEnergy(w).enough); assertFalse(satisfaction(w, zone).enough)
    }

    @Test fun satisfactionComparesOnlyWellRatedActivitiesAndSaysItIsNotCause() {
        val runs = (14..16).map { session("r$it", "Run", it, CAT_WORKOUT, r = ExperienceRating(fulfilment = 5)) }
        val reads = (14..16).map { session("d$it", "Read", it, r = ExperienceRating(fulfilment = 3)) }
        val once = session("x", "Swim", 17, r = ExperienceRating(fulfilment = 5))
        val s = satisfaction(week(sessions = runs + reads + once), zone)
        assertTrue(s.enough); assertEquals(6, s.support)                    // Swim, rated once, is left out
        assertEquals("Run: fulfilment 5.0 of 5 (3 sessions)", s.lines[0])
        assertTrue(s.lines.last().contains("doesn't show the activity caused"))
    }

    @Test fun routineDaysAndPutOffPlansAreCountedFromWhatHappened() {
        val r = RoutineEntity("r", "Read", CAT_FOCUS, 21 * 60, 22 * 60, 0x7f, active = true, createdAt = at(14, 8), updatedAt = 0)
        val blocks = listOf(block("b14", "Read", 14, "r"), block("b15", "Read", 15, "r"), block("b16", "Read", 16, "r", skipped = true),
            block("g1", "Gym", 14), block("g2", "Gym", 15, skipped = true), block("t", "Tax", 15))
        val w = week(blocks, listOf(session("s", "Read", 14, block = "b14")), routines = listOf(r))
        val c = routineConsistency(w, today = day(16), zone)
        assertEquals(listOf("Read: 1 of 3 days"), c.lines); assertEquals(3, c.support)
        val p = postponed(w, today = day(16))
        assertEquals(listOf("Read: skipped once, not started once", "Gym: skipped once, not started once"), p.lines) // Tax, once, isn't "more than once"
        assertEquals(5, p.support)
    }
}
