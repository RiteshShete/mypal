package com.example.myapplication.dashboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeekTest {
    @Test fun mondayToSundayWithTodayMarked() {
        val w = weekCells("2026-12-15", emptySet(), emptySet(), emptySet())
        assertEquals(listOf(14, 15, 16, 17, 18, 19, 20), w.map { it.dayOfMonth })
        assertEquals(listOf("2026-12-15"), w.filter { it.isToday }.map { it.iso })
        assertTrue(w.none { it.busy })
    }

    @Test fun busyFromTasksEventsOrWorkoutDays() {
        val w = weekCells("2026-12-15", setOf("2026-12-14"), setOf("2026-12-18", "2026-12-30"), setOf(7))
        assertEquals(listOf(14, 18, 20), w.filter { it.busy }.map { it.dayOfMonth })
    }

    @Test fun weekCrossingAMonth() {
        assertEquals(listOf(28, 29, 30, 31, 1, 2, 3), weekCells("2027-01-01", emptySet(), emptySet(), emptySet()).map { it.dayOfMonth })
    }

    @Test fun otherWeeksByOffset() {
        assertEquals(listOf(21, 22, 23, 24, 25, 26, 27), weekCells("2026-12-15", emptySet(), emptySet(), emptySet(), 1).map { it.dayOfMonth })
        assertEquals(listOf(7, 8, 9, 10, 11, 12, 13), weekCells("2026-12-15", emptySet(), emptySet(), emptySet(), -1).map { it.dayOfMonth })
        assertTrue(weekCells("2026-12-15", emptySet(), emptySet(), emptySet(), 1).none { it.isToday })
        assertEquals("2026-12-22", plusDays("2026-12-15", 7)); assertEquals(2, isoDowOf("2026-12-15")); assertEquals(7, isoDowOf("2026-12-20"))
    }

    private val utc = java.util.TimeZone.getTimeZone("UTC")
    private fun ms(d: Int, h: Int = 0) = java.util.GregorianCalendar(utc).apply { clear(); set(2026, 11, d, h, 0) }.timeInMillis
    private fun todo(id: String, due: Long?, done: Boolean = false) = com.example.myapplication.data.TodoEntity(id, id, null, due, false, 0, if (done) 1 else null, false, 1, 1)
    private fun res(id: String, dismissed: Boolean = false) = com.example.myapplication.data.ResourceEntity(id = id, originalShareText = "x", canonicalUrl = null, title = id,
        contentType = "message", sourceApp = null, processingStatus = "complete", createdAt = 1, updatedAt = 1, isDismissed = dismissed)
    private fun ev(id: String, start: String, end: String? = null, flag: String? = null) = com.example.myapplication.data.EventEntity(
        id, "meetup", id, null, null, null, start, end, null, null, null, null, null, null, null, null, null, null, null, "low", "[]", flag, 1)

    @Test fun agendaForADay() {
        val a = dayAgenda("2026-12-17",
            listOf(todo("due", ms(17, 10)), todo("doneAlready", ms(17), done = true), todo("other", ms(18))),
            listOf(res("multi") to ev("multi", "2026-12-16", "2026-12-18"), res("off") to ev("off", "2026-12-17", flag = "cancelled"), res("gone", true) to ev("gone", "2026-12-17")),
            listOf(com.example.myapplication.data.WorkoutSlotEntity(4, 18 * 60)), emptyList(), workoutOn = true, zone = utc)
        assertEquals(listOf("due"), a.tasks.map { it.id }); assertEquals(listOf("multi"), a.events.map { it.first.id })
        assertEquals(18 * 60, a.workoutMinutes); assertEquals(null, a.workoutStatus)
    }

    @Test fun aLoggedWorkoutReplacesThePlanAndAnEmptyDayIsEmpty() {
        val logged = dayAgenda("2026-12-17", emptyList(), emptyList(), listOf(com.example.myapplication.data.WorkoutSlotEntity(4, 600)),
            listOf(com.example.myapplication.data.WorkoutSessionEntity("s", "2026-12-17", "skipped", null, null, null, null, 0)), true, utc)
        assertEquals("skipped", logged.workoutStatus); assertEquals(null, logged.workoutMinutes)
        assertTrue(dayAgenda("2026-12-19", emptyList(), emptyList(), listOf(com.example.myapplication.data.WorkoutSlotEntity(4, 600)), emptyList(), true, utc).isEmpty)
        assertTrue(dayAgenda("2026-12-17", emptyList(), emptyList(), listOf(com.example.myapplication.data.WorkoutSlotEntity(4, 600)), emptyList(), false, utc).isEmpty) // reminders off
    }
}
