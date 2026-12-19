package com.example.myapplication.rhythm

import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.RoutineEntity
import com.example.myapplication.data.TimeBlockEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.workout.STATUS_DONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class AdviceTest {
    private val zone = TimeZone.getTimeZone("Europe/London")
    private fun at(d: Int, h: Int, m: Int = 0) = GregorianCalendar(zone).apply { clear(); set(2026, 11, d, h, m) }.timeInMillis
    private val now = at(18, 10) // Fri 18 Dec, 10:00
    private fun day(d: Int) = "2026-12-%02d".format(d)
    private fun block(id: String, title: String, d: Int, start: Int, end: Int, cat: String = CAT_FOCUS, skipped: Boolean = false) =
        TimeBlockEntity(id, day(d), start, end, title, cat, createdAt = 0, updatedAt = 0, skipped = skipped)
    private fun input(patterns: List<Pattern> = emptyList(), routines: List<RoutineEntity> = emptyList(), blocks: List<TimeBlockEntity> = emptyList(),
                      sessions: List<com.example.myapplication.data.ActivitySessionEntity> = emptyList(), workouts: List<WorkoutSessionEntity> = emptyList(),
                      slots: List<WorkoutSlotEntity> = emptyList(), moods: List<MoodEntryEntity> = emptyList(), todos: List<TodoEntity> = emptyList(), rest: Boolean = false) =
        AdviceInput(now, zone, patterns, routines, blocks, sessions, workouts, slots, moods, todos, rest)

    @Test fun withoutEvidenceNothingIsSuggested() = assertEquals(emptyList<Advice>(), findAdvice(input(blocks = listOf(block("a", "Write", 18, 600, 1200)))))

    @Test fun aTimeFindingMovesTheRoutineThatSitsInTheWorsePart() {
        val p = Pattern("time:workout:fulfilment", "Workouts feel best in the morning.", "From 6 morning and 5 evening ratings.", CAT_WORKOUT, 1.2, best = 0, worst = 2, bestMin = 7 * 60)
        val r = RoutineEntity("r", "Gym", CAT_WORKOUT, 19 * 60, 20 * 60, 0x15, active = true, createdAt = 0, updatedAt = 0)
        val a = timeAdvice(input(listOf(p), listOf(r))).single()
        assertEquals(Change.MoveRoutine("r", "Gym", 19 * 60, 7 * 60), a.change); assertEquals("time:workout:fulfilment", a.patternKey)
        assertTrue(a.why.contains("From 6 morning"))
        assertEquals(emptyList<Advice>(), timeAdvice(input(listOf(p), listOf(r.copy(startMin = 6 * 60, endMin = 7 * 60))))) // already in the better part
    }

    @Test fun aPlanIsNeverMovedIntoThePast() {
        val p = Pattern("time:focus:fulfilment", "Focus feels best in the morning.", "From 6 morning and 5 evening ratings.", CAT_FOCUS, 1.2, best = 0, worst = 2, bestMin = 9 * 60)
        val tonight = block("t", "Write", 18, 19 * 60, 20 * 60); val tomorrow = block("n", "Write", 19, 19 * 60, 20 * 60)
        assertEquals(emptyList<Advice>(), timeAdvice(input(listOf(p), blocks = listOf(tonight)))) // 9:00 today is already gone at 10:00
        assertEquals(Change.MoveBlock("n", "Write", day(19), 19 * 60, 9 * 60), timeAdvice(input(listOf(p), blocks = listOf(tonight, tomorrow))).single().change)
    }

    @Test fun workoutRemindersFollowWhenYouActuallyWorkOut() {
        val logs = (1..6).map { WorkoutSessionEntity("w$it", day(it + 5), STATUS_DONE, null, 40, if (it == 6) 7 * 60 else 18 * 60 + 30, null, 0) }
        val a = workoutTimeAdvice(input(workouts = logs, slots = listOf(WorkoutSlotEntity(1, 7 * 60), WorkoutSlotEntity(3, 7 * 60))))!!
        assertEquals(Change.MoveWorkouts(7 * 60, 18 * 60 + 30), a.change); assertEquals("5 of your last 6 timed workouts.", a.basis)
        assertNull(workoutTimeAdvice(input(workouts = logs.take(4), slots = listOf(WorkoutSlotEntity(1, 7 * 60)))))      // too few
    }

    @Test fun aPlanPutOffThreeTimesIsOfferedSmaller() {
        val past = listOf(block("t1", "Taxes", 10, 600, 720), block("t2", "Taxes", 12, 600, 720, skipped = true), block("t3", "Taxes", 15, 600, 720))
        val a = putOffAdvice(input(blocks = past + block("t4", "Taxes", 19, 600, 720))).single()
        assertEquals(Change.ShortenBlock("t4", "Taxes", day(19), 120, 60), a.change)
        assertTrue(a.why.contains("put off 3 times")); assertTrue(a.why.contains("1 skipped, 2 not started"))
        assertEquals(emptyList<Advice>(), putOffAdvice(input(blocks = past)))                                             // nothing coming up to change
    }

    @Test fun aFullDayIsComparedWithYourUsualDay() {
        val sessions = (8..17).map { newSession("Work", CAT_FOCUS, at(it, 9), start = at(it, 9), end = at(it, 12)).copy(id = "s$it") } // 3 h a day, 10 days
        val tomorrow = (0..5).map { block("b$it", "Plan $it", 19, 8 * 60 + it * 90, 9 * 60 + 30 + it * 90) }                         // 6 × 90 min = 9 h
        val a = overloadAdvice(input(blocks = tomorrow, sessions = sessions)).single()
        assertEquals(Change.SkipBlock("b5", "Plan 5", day(19)), a.change); assertTrue(a.why.contains("usually recorded about 3 h"))
        assertEquals(emptyList<Advice>(), overloadAdvice(input(blocks = tomorrow, sessions = sessions.take(6))))           // under 7 days: no "usual"
    }

    @Test fun restIsOfferedOnlyWhenAskedInTheFirstFreeHalfHour() {
        assertNull(restAdvice(input()))
        val a = restAdvice(input(blocks = listOf(block("x", "Lunch", 18, 12 * 60, 13 * 60)), rest = true))!!
        assertEquals(Change.AddRest(day(18), 13 * 60, 13 * 60 + 30), a.change); assertEquals("You asked for more rest.", a.why)
    }
}
