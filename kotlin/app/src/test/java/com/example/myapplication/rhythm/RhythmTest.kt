package com.example.myapplication.rhythm

import com.example.myapplication.data.ActivitySessionEntity
import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.RoutineEntity
import com.example.myapplication.data.RoutineExperimentEntity
import com.example.myapplication.data.ExperienceRating
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.events.isoDay
import com.example.myapplication.mood.minuteOfDay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class RhythmTest {
    private val london = TimeZone.getTimeZone("Europe/London")
    private val min = 60_000L
    private val hour = 60 * min
    private fun at(zone: TimeZone, y: Int, mo: Int, d: Int, h: Int, m: Int = 0) = GregorianCalendar(zone).apply { clear(); set(y, mo - 1, d, h, m) }.timeInMillis
    private val t0 = at(london, 2026, 12, 15, 9) // Tuesday
    private fun s(id: String, start: Long = t0, end: Long? = null) = newSession("A", CAT_FOCUS, start, start = start, end = end).copy(id = id)
    private fun block(id: String = "b", date: String = "2026-12-15", start: Int = 9 * 60, end: Int = 10 * 60, link: String? = null) =
        TimeBlockEntity(id, date, start, end, "Write", CAT_FOCUS, link?.let { LINK_TODO }, link, null, null, null, 0, 0)

    // ---- pause, resume, interruptions

    @Test fun pausesAreLeftOutOfTheActiveTime() {
        var a = s("a")
        a = pauseRow(a, t0 + 20 * min)!!                                       // 20 min of work
        assertEquals(20 * min, activeMs(a, t0 + 50 * min))                      // the clock stands still while paused
        a = resumeRows(listOf(a), a, t0 + 50 * min).single()                    // 30 min away
        a = completeRow(a, t0 + 70 * min, OUTCOME_DONE, null)!!                 // 20 more
        assertEquals(40 * min, activeMs(a, t0 + 5 * hour))
        assertEquals(30 * min, a.pausedMs)
    }

    @Test fun startingSomethingElsePausesWhatRunsAndNeverEndsIt() {
        val a = s("a"); val b = s("b", t0 + 10 * min); val ended = s("e", t0 - hour, t0 - 30 * min)
        val rows = startRows(listOf(a, ended), b, t0 + 10 * min)
        assertEquals(listOf("a", "b"), rows.map { it.id })                      // the ended one is not touched
        assertEquals(SessionState.Paused, stateOf(rows[0])); assertNull(rows[0].endAt)
        assertEquals(SessionState.Running, stateOf(rows[1]))
    }

    @Test fun resumingOnePausesTheOther() {
        val a = pauseRow(s("a"), t0 + 10 * min)!!; val b = s("b", t0 + 10 * min)
        val rows = resumeRows(listOf(a, b), a, t0 + 40 * min)
        assertEquals(SessionState.Paused, stateOf(rows.first { it.id == "b" }))
        assertEquals(SessionState.Running, stateOf(rows.first { it.id == "a" }))
        assertEquals(30 * min, rows.first { it.id == "a" }.pausedMs)
    }

    @Test fun finishingWhilePausedCountsThePauseAndFinishingTwiceDoesNothing() {
        val a = pauseRow(s("a"), t0 + 15 * min)!!
        val done = completeRow(a, t0 + hour, OUTCOME_PARTIAL, null)!!
        assertEquals(15 * min, activeMs(done, t0 + 9 * hour)); assertNull(done.pausedAt)
        assertNull(completeRow(done, t0 + 2 * hour, OUTCOME_DONE, null))          // a second tap changes nothing
    }

    @Test fun manualOverlapsAreKeptAndEachCountsForItsBlock() {
        // two sessions in one block, overlapping (say, a call during the work): both stay, actual = their sum
        val one = s("1", t0, t0 + 40 * min).copy(blockId = "b"); val two = s("2", t0 + 30 * min, t0 + 50 * min).copy(blockId = "b")
        assertEquals(60 * min, actualMs(listOf(one, two), t0 + 9 * hour))
        assertEquals(60 * min, plannedMs(block()))
    }

    // ---- editing actual times

    @Test fun editedTimesAreCheckedAndPausesFitTheNewSpan() {
        val done = s("a", t0, t0 + hour).copy(pausedMs = 40 * min)
        assertTrue(editTimes(done, t0 + hour, t0 + 30 * min, t0 + 9 * hour).isFailure)        // end before start
        assertTrue(editTimes(done, t0, t0 + 10 * hour, t0 + 9 * hour).isFailure)              // in the future
        assertEquals(30 * min, editTimes(done, t0 + 30 * min, t0 + hour, t0 + 9 * hour).getOrThrow().pausedMs) // paused can't exceed the span
        val paused = pauseRow(s("p"), t0 + 10 * min)!!
        val moved = editTimes(paused, t0 + 20 * min, null, t0 + hour).getOrThrow()           // started later than the pause began
        assertEquals(t0 + 20 * min, moved.pausedAt); assertEquals(0L, activeMs(moved, t0 + hour))
    }

    // ---- crossing midnight, and daylight saving

    @Test fun anActivityOverMidnightCountsOnBothDays() {
        val late = s("a", at(london, 2026, 12, 15, 23, 30), at(london, 2026, 12, 16, 0, 45))
        val (d1s, d1e) = dayBounds("2026-12-15", london); val (d2s, d2e) = dayBounds("2026-12-16", london)
        assertEquals(30 * min, activeMsWithin(late, d1s, d1e, 0)); assertEquals(45 * min, activeMsWithin(late, d2s, d2e, 0))
        val running = s("r", at(london, 2026, 12, 15, 23, 0))                                  // still running at 01:00
        assertEquals(hour, activeMsWithin(running, d1s, d1e, at(london, 2026, 12, 16, 1)))
    }

    @Test fun daysFollowDaylightSaving() {
        val (s, e) = dayBounds("2026-03-29", london) // clocks go forward
        assertEquals(23 * hour, e - s)
        assertEquals(25 * hour, dayBounds("2026-10-25", london).let { it.second - it.first })
    }

    // ---- time zones

    @Test fun aZoneChangeMovesNeitherLengthsNorPlans() {
        val done = s("a", t0, t0 + 90 * min)
        val tokyo = TimeZone.getTimeZone("Asia/Tokyo")
        assertEquals(90 * min, activeMs(done, t0 + hour * 30))                                // instants: the same anywhere
        assertEquals("2026-12-15", isoDay(done.startAt, london)); assertEquals(18 * 60, minuteOfDay(done.startAt, tokyo)) // it shows at local time
        val b = block(); assertEquals(60 * min, plannedMs(b))                                  // a plan is wall-clock: 9:00 stays 9:00
        val (ts, te) = dayBounds(b.date, tokyo); assertEquals(24 * hour, te - ts)
    }

    // ---- what the day already holds

    @Test fun theDayShowsTasksEventsAndWorkoutsOnceAndInLocalTime() {
        val todo = TodoEntity("t", "Call", null, at(london, 2026, 12, 15, 14), true, 0, null, false, 0, 0)
        val untimed = todo.copy(id = "u", dueHasTime = false)
        val ev = EventEntity("e", "webinar", "Talk", null, null, null, "2026-12-15", null, "08:00", "09:00", "EST", null, null, "online",
            null, null, null, null, null, "high", "[]", null, 0)
        val slot = WorkoutSlotEntity(2, 18 * 60)
        val items = sourceItems("2026-12-15", emptyList(), listOf(todo, untimed), listOf(ev), listOf(slot), emptyList(), true, london)
        assertEquals(listOf("t" to 14 * 60, "e" to 13 * 60, "slot:2" to 18 * 60).sortedBy { it.second }, items.map { it.linkId to it.startMin })
        assertEquals(14 * 60, items.first { it.linkId == "e" }.endMin)                          // 9:00 New York = 14:00 London

        // attached to a block: shown as the block, not twice; a logged workout replaces the planned one
        val logged = WorkoutSessionEntity("w", "2026-12-15", "done", null, 30, 7 * 60, null, 0)
        val after = sourceItems("2026-12-15", listOf(block(link = "t")), listOf(todo), emptyList(), listOf(slot), listOf(logged), true, london)
        assertEquals(listOf("w"), after.map { it.linkId }); assertEquals(7 * 60 + 30, after.single().endMin)
    }

    @Test fun blocksMustMakeSense() {
        assertEquals("Give it a name", blockProblem(" ", 60, 120))
        assertEquals("The end must be after the start", blockProblem("Sleep", 23 * 60, 7 * 60))
        assertEquals(31 * 60, endAfter(23 * 60, 7 * 60))                                           // 7:00 picked after 23:00 = next morning
        assertNull(blockProblem("Sleep", 23 * 60, endAfter(23 * 60, 7 * 60)))
        assertEquals(8 * hour, plannedMs(block(start = 23 * 60, end = 31 * 60)))
        assertEquals("A block can last 24 hours at most", blockProblem("Long", 60, 26 * 60))
        assertNull(blockProblem("Evening", 22 * 60, 24 * 60))
        assertEquals("1 h 20 min", durationText(80 * min)); assertEquals("45 min", durationText(45 * min)); assertEquals("2 h", durationText(2 * hour))
    }

    // ---- each pause on its own day

    @Test fun aPauseCountsOnTheDayItHappened() {
        val (d1s, d1e) = dayBounds("2026-12-15", london); val (d2s, d2e) = dayBounds("2026-12-16", london)
        var a = s("a", at(london, 2026, 12, 15, 23, 0))
        a = pauseRow(a, at(london, 2026, 12, 15, 23, 10))!!
        a = resumeRows(listOf(a), a, at(london, 2026, 12, 15, 23, 40)).single()                  // 30 min off before midnight
        a = pauseRow(a, at(london, 2026, 12, 16, 0, 30))!!
        a = completeRow(a, at(london, 2026, 12, 16, 1, 0), OUTCOME_DONE, null)!!                 // finished while paused: 30 min off after midnight
        assertEquals(2, pausesOf(a).size); assertEquals(60 * min, a.pausedMs)
        assertEquals(30 * min, activeMsWithin(a, d1s, d1e, 0)); assertEquals(30 * min, activeMsWithin(a, d2s, d2e, 0))
        // a pause recorded before each one was kept (version 17) is still spread evenly
        val old = s("o", at(london, 2026, 12, 15, 23, 0), at(london, 2026, 12, 16, 1, 0)).copy(pausedMs = 60 * min)
        assertEquals(30 * min, activeMsWithin(old, d1s, d1e, 0))
    }

    @Test fun editingTimesCutsPausesToFit() {
        var a = pauseRow(s("a"), t0 + 10 * min)!!
        a = resumeRows(listOf(a), a, t0 + 30 * min).single()
        a = completeRow(a, t0 + hour, OUTCOME_DONE, null)!!
        val later = editTimes(a, t0 + 20 * min, t0 + hour, t0 + 2 * hour).getOrThrow()            // start moved into the pause
        assertEquals(listOf(t0 + 20 * min to t0 + 30 * min), pausesOf(later)); assertEquals(30 * min, activeMs(later, 0))
    }

    // ---- routines, experiments, weeks

    private fun routine(mask: Int = 0x1f, created: Long = at(london, 2026, 11, 1, 9)) =
        RoutineEntity("r", "Read", CAT_LEARNING, 21 * 60, 22 * 60, mask, active = true, createdAt = created, updatedAt = created)

    @Test fun aRoutineChangeIsDescribedBeforeItHappens() {
        val r = routine()
        assertEquals(RC_ADD, routineChangeKind(null, r)); assertEquals(RC_PAUSE, routineChangeKind(r, r.copy(active = false, startMin = 0)))
        assertEquals(RC_RESUME, routineChangeKind(r.copy(active = false), r)); assertEquals(RC_EDIT, routineChangeKind(r, r.copy(startMin = 20 * 60)))
        assertEquals("3 upcoming planned days you haven't edited will be removed. Past days and anything you recorded stay.", routineChangeText(RC_DELETE, "Read", 3))
        assertEquals("1 upcoming planned day you haven't edited will be updated to match. Past days and days you edited stay as they are.", routineChangeText(RC_EDIT, "Read", 1))
        assertEquals("Pick at least one day", routineProblem(r.copy(daysMask = 0)))
    }

    @Test fun theDayInReviewListsDoneAndOpenOnce() {
        val task = com.example.myapplication.data.TodoEntity("t", "Report", null, null, false, 0, t0, false, 1, 1)
        val open = task.copy(id = "o", title = "Call", completedAt = null)
        val sessions = listOf(s("a", t0, t0 + hour).copy(title = "Write", outcome = OUTCOME_DONE, blockId = "b1"),
            s("b", t0 + 2 * hour, t0 + 3 * hour).copy(title = "Report", outcome = OUTCOME_DONE, linkType = LINK_TODO, linkId = "t"),
            s("c", t0 + 4 * hour, t0 + 5 * hour).copy(title = "Gym", outcome = OUTCOME_STOPPED))
        val (done, left) = dayInReview("2026-12-15", listOf(block("b1"), block("b2"), block("b3").copy(skipped = true)), sessions, listOf(task), listOf(open), t0 + 6 * hour)
        assertEquals(listOf("Write · 1 h", "Report · 1 h"), done) // the task ticked by its activity isn't listed again; a stopped one isn't done
        assertEquals(listOf("Write · not started", "Task: Call"), left)
    }

    @Test fun routinesFillTheirDaysOnceAndNeverBeforeTheyExisted() {
        val r = routine(created = at(london, 2026, 12, 10, 9)); val now = t0
        assertEquals("r", routineBlocks("2026-12-15", listOf(r), emptySet(), now, london).single().routineId)  // Tuesday
        assertEquals(1, routineBlocks("2026-12-10", listOf(r), emptySet(), now, london).size)                // the day it was made
        assertTrue(routineBlocks("2026-12-09", listOf(r), emptySet(), now, london).isEmpty())                // before it existed
        assertTrue(routineBlocks("2026-12-19", listOf(r), emptySet(), now, london).isEmpty())                // Saturday
        assertTrue(routineBlocks("2026-12-15", listOf(r), setOf("r"), now, london).isEmpty())                 // already there, or skipped
        assertTrue(routineBlocks("2026-12-15", listOf(r.copy(active = false)), emptySet(), now, london).isEmpty())
    }

    @Test fun anExperimentIsComparedWithTheDaysBefore() {
        assertEquals(2 to 5, followedDays(0x1f, setOf("2026-12-14", "2026-12-16", "2026-12-19"), "2026-12-14", "2026-12-20"))
        val x = RoutineExperimentEntity("x", "r", "Read", "Earlier", "2026-12-14", "2026-12-20", X_RUNNING, null, 0, 0)
        val rated = ExperienceRating(fulfilment = 4, enjoyment = 2)
        val sessions = listOf("2026-12-14", "2026-12-15", "2026-12-16", "2026-12-08").map { d ->
            val (y, m, dd) = d.split('-').map { it.toInt() }; s(d, at(london, y, m, dd, 21), at(london, y, m, dd, 22)).copy(rating = rated)
        }
        assertEquals("During: 3 of 5 days · fulfilment 4.0\nBefore: 1 of 5 days", experimentResult(x, routine(), sessions, "2026-12-20", london))
        assertEquals("The routine was deleted.", experimentResult(x, null, sessions, "2026-12-20", london))
    }

    @Test fun ratingsKeepOnlyRealAnswers() {
        assertNull(cleanRating(ExperienceRating(presence = 0, clarity = 6, ratingNote = "  ")))
        assertNull(cleanRating(null))
        assertEquals(ExperienceRating(presence = 4, fulfilment = 5, ratingNote = "calm", enjoyment = 3),
            cleanRating(ExperienceRating(presence = 4, clarity = 9, fulfilment = 5, ratingNote = " calm ", enjoyment = 3)))
    }

    @Test fun aWeekInPlainWords() {
        val (from, _) = dayBounds("2026-12-14", london); val to = dayBounds("2026-12-21", london).first
        val blocks = listOf(block("b1"), block("b2", "2026-12-16"), block("b3", "2026-12-17"), block("b4", "2026-12-18").copy(skipped = true))
        val sessions = listOf(s("x", t0, t0 + hour).copy(blockId = "b1", rating = ExperienceRating(fulfilment = 5)), s("y", t0 + 2 * hour, t0 + 3 * hour).copy(rating = ExperienceRating(fulfilment = 3)))
        val text = weekSummary(blocks, sessions, from, to, 2, "2026-12-20", t0)
        assertEquals(listOf("Planned 3 h in 3 blocks; 1 of them were started.", "Recorded 2 h in 2 sessions.", "Most time: Focus 2 h.",
            "Most fulfilling: Focus (4.0 of 5).", "Not started most often: Write (2 times).", "You reflected on 2 days."), text.lines()) // the skipped day b4 is not "not started"
        assertEquals("Nothing planned or recorded.", weekSummary(emptyList(), emptyList(), from, to, 0, "2026-12-20", t0))
        assertEquals("2026-12-14", weekStartOf("2026-12-20")); assertEquals("2026-12-14", weekStartOf("2026-12-14"))
    }
}
