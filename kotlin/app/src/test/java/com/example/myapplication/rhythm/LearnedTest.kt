package com.example.myapplication.rhythm

import com.example.myapplication.data.ActivitySessionEntity
import com.example.myapplication.data.ExperienceRating
import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.WorkoutSessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class LearnedTest {
    private val zone = TimeZone.getTimeZone("Europe/London")
    private fun at(d: Int, h: Int) = GregorianCalendar(zone).apply { clear(); set(2026, 10, d, h, 0) }.timeInMillis // November 2026
    private fun day(d: Int) = "2026-11-%02d".format(d)
    private fun done(d: Int, h: Int, cat: String = CAT_FOCUS, r: ExperienceRating? = null) =
        ActivitySessionEntity("$cat$d-$h", null, at(d, h), at(d, h) + 3_600_000, title = "Write", category = cat, outcome = OUTCOME_DONE, rating = r, createdAt = 0, updatedAt = 0)
    private fun evening(d: Int, mood: Int, energy: Int = 3) = MoodEntryEntity(day(d), "evening", mood, energy, null, 0, 0)

    @Test fun aTimeOfDayFindingNeedsFiveOnEachSideAndAClearGap() {
        val mornings = (1..5).map { done(it, 9, r = ExperienceRating(presence = 5, clarity = 4)) }
        val evenings = (1..5).map { done(it, 20, r = ExperienceRating(presence = 2, clarity = 4)) }
        val p = timePatterns(mornings + evenings, zone).single()
        assertEquals("time:focus:presence", p.key)
        assertEquals("You're most present in Focus in the morning (5.0 of 5), least in the evening (2.0). The good ones usually start around 9:00 AM.", p.text)
        assertEquals(9 * 60, p.bestMin)
        assertEquals(0, p.best); assertEquals(2, p.worst)
        assertEquals(p, timeHint(listOf(p), CAT_FOCUS, 21 * 60)) // planning focus for 9 PM
        assertNull(timeHint(listOf(p), CAT_FOCUS, 10 * 60))
        assertTrue(timePatterns(mornings + evenings.drop(1), zone).isEmpty()) // 4 evenings: not enough to say
    }

    @Test fun daysWithAnActivityAreComparedByTheirEvenings() {
        val workouts = (1..5).map { WorkoutSessionEntity("w$it", day(it), "done", null, 30, null, null, 0) }
        val moods = (1..5).map { evening(it, 4) } + (6..10).map { evening(it, 2) }
        val p = liftPatterns(emptyList(), workouts, moods, zone).single()
        assertEquals("lift:workout:mood", p.key); assertEquals(2.0, p.lift, 0.001)
        assertEquals("On days with Workout, your evening mood is higher: 4.0 against 2.0.", p.text)
        assertEquals(listOf(p), lifters(listOf(p)))
        assertTrue(liftPatterns(emptyList(), workouts, moods.drop(1), zone).isEmpty()) // 4 evenings with a workout
    }

    @Test fun feedbackTunesSuggestionsAndOneNoStopsThem() {
        assertTrue(nudged(0.5f, helpful = false) < SUGGEST_FROM)
        assertEquals(0.65f, nudged(0.5f, helpful = true), 0.001f)
        assertEquals(1f, nudged(0.95f, helpful = true), 0.001f)
    }

    @Test fun theModelIsToldFindingsThenNewestDaysWithinTheLimit() {
        val p = Pattern("k", "Focus feels best in the morning.", "", CAT_FOCUS, 1.0)
        val sessions = (1..14).map { done(it, 9, r = ExperienceRating(presence = 4, ratingNote = "calm")) }
        val notes = personalNotes(listOf(p), sessions, listOf(evening(14, 3)), emptyList(), emptyList(), day(14), at(15, 0), zone, max = 600)
        assertTrue(notes.length <= 600)
        assertTrue(notes.contains("- Focus feels best in the morning."))
        val days = notes.lines().filter { it.startsWith("2026-") }
        assertEquals("2026-11-14: evening mood 3, energy 3; 9:00 Focus \"Write\" 1 h (presence 4, note: calm)", days.first())
        assertTrue(days.size in 2..13) // cut at the limit, oldest days dropped first
    }
}
