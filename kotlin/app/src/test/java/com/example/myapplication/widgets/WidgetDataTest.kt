package com.example.myapplication.widgets

import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.workout.STATUS_DONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.GregorianCalendar

class WidgetDataTest {
    private fun at(d: Int, h: Int, m: Int = 0) = GregorianCalendar(2026, 11, d, h, m).timeInMillis
    private fun todo(id: String, due: Long?, done: Long? = null) = TodoEntity(id, id, null, due, false, 0, done, false, 0, 0)
    private fun session(d: Int, logged: Long, min: Int? = null) = WorkoutSessionEntity("s$logged", "2026-12-%02d".format(d), STATUS_DONE, null, min, null, null, logged)

    @Test fun theLifeRhythmLineShowsNowThenNextAndWhenItGoesStale() {
        fun b(id: String, s: Int, e: Int, skipped: Boolean = false) = com.example.myapplication.data.TimeBlockEntity(id, "2026-12-18", s, e, id, "focus", createdAt = 0, updatedAt = 0, skipped = skipped)
        val plan = listOf(b("Write", 540, 600), b("Gym", 1080, 1140), b("Skip", 700, 760, skipped = true))
        assertEquals("Planned now: Write · until ${com.example.myapplication.timeLabel(600)}" to 600, rhythmLine(plan, null, emptySet(), 560))
        assertEquals("Next: Gym · ${com.example.myapplication.timeLabel(1080)}" to 1080, rhythmLine(plan, null, setOf("Write"), 560)) // started: passed over
        val rec = com.example.myapplication.rhythm.newSession("Walk", "rest", at(18, 9)).copy(pausedAt = at(18, 9, 30))
        assertEquals("Paused: Walk" to null, rhythmLine(plan, rec, emptySet(), 560))
        assertEquals(null to null, rhythmLine(plan, null, emptySet(), 1200))
    }

    @Test fun aTickedTaskKeepsItsPlaceThenLeaves() {
        val now = at(16, 10)
        val all = listOf(todo("a", at(14, 0)), todo("b", at(15, 0), done = now - 1000), todo("c", at(16, 0)), todo("old", at(16, 0), done = at(16, 8)))
        assertEquals(listOf("a" to false, "b" to true, "c" to false), widgetTasks(all, now).map { it.id to (it.completedAt != null) })
        assertEquals(listOf("a", "c"), widgetTasks(all, now + TICK_KEEP_MS).map { it.id })
    }

    @Test fun nextChangeIsTheNextBoundary() {
        assertEquals(at(16, 12), nextWidgetChange(at(16, 9), false)); assertEquals(at(16, 15), nextWidgetChange(at(16, 12), false))
        assertEquals(at(17, 0), nextWidgetChange(at(16, 17), false)); assertEquals(at(16, 9) + TICK_KEEP_MS, nextWidgetChange(at(16, 9), true))
    }

    @Test fun timerSurvivesMidnightButNotBeingForgottenOrLogged() {
        val start = at(16, 23, 30)
        assertEquals(start, runningSince(start, emptyList(), at(17, 0, 20)))
        assertNull(runningSince(start, emptyList(), at(17, 9))); assertNull(runningSince(0, emptyList(), start))
        assertNull(runningSince(start, listOf(session(16, start + 1)), start + 2)); assertEquals(start, runningSince(start, listOf(session(16, start - 1)), start + 2))
        assertEquals(50, workoutMinutes(start, at(17, 0, 20))); assertEquals(1, workoutMinutes(start, start + 5)); assertNull(workoutMinutes(start, at(17, 9)))
    }

    @Test fun usualLengthIgnoresSessionsWithoutOne() {
        assertEquals(40, usualMinutes(listOf(session(1, 1), session(2, 2, 30), session(3, 3, 40), session(4, 4, 60))))
        assertNull(usualMinutes(listOf(session(1, 1))))
    }
}
