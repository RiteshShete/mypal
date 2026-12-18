package com.example.myapplication.workout

import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class WorkoutTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private fun at(d: Int, h: Int = 0, m: Int = 0) = GregorianCalendar(utc).apply { clear(); set(2026, 11, d, h, m) }.timeInMillis // Dec 2026: the 15th is a Tuesday
    private val monWedFri18 = listOf(WorkoutSlotEntity(1, 18 * 60), WorkoutSlotEntity(3, 18 * 60), WorkoutSlotEntity(5, 18 * 60))
    private fun session(date: String, status: String = STATUS_DONE, time: Int? = null) = WorkoutSessionEntity(date, date, status, null, null, time, null, 0)

    @Test fun isoWeekdayMondayIsOne() {
        assertEquals(2, isoDow(GregorianCalendar(utc).apply { timeInMillis = at(15) }))  // Tuesday
        assertEquals(7, isoDow(GregorianCalendar(utc).apply { timeInMillis = at(20) }))  // Sunday
    }

    @Test fun nextReminderIsTheNextFutureSlot() {
        val n = nextReminder(monWedFri18, emptySet(), at(15, 10), utc)!!   // Tuesday morning -> Wednesday 18:00
        assertEquals("2026-12-16", n.date); assertEquals(at(16, 18), n.fireAt)
    }

    @Test fun aSlotLaterTodayStillCounts_andOnePastDoesNot() {
        assertEquals("2026-12-16", nextReminder(monWedFri18, emptySet(), at(16, 17), utc)!!.date)  // Wed 17:00, slot 18:00 today
        assertEquals("2026-12-18", nextReminder(monWedFri18, emptySet(), at(16, 19), utc)!!.date)  // Wed 19:00, today's passed
    }

    @Test fun aLoggedDayIsSkipped() {
        assertEquals("2026-12-18", nextReminder(monWedFri18, setOf("2026-12-16"), at(15, 10), utc)!!.date)
    }

    @Test fun noSlotsMeansNoReminder() { assertNull(nextReminder(emptyList(), emptySet(), at(15), utc)) }

    @Test fun ignoredStreakStopsAtTheFirstAnsweredReminderAndIgnoresToday() {
        val fired = listOf(FiredReminder("2026-12-07", 1), FiredReminder("2026-12-09", 1), FiredReminder("2026-12-11", 1), FiredReminder("2026-12-14", 1), FiredReminder("2026-12-15", 1))
        assertEquals(3, ignoredStreak(fired, setOf("2026-12-07"), "2026-12-15", 0))        // 14th, 11th, 9th ignored; the 7th was answered; today not counted
        assertEquals(0, ignoredStreak(fired, setOf("2026-12-14"), "2026-12-15", 0))        // newest answered
    }

    @Test fun resumeForgetsEarlierIgnoredReminders() {
        val fired = listOf(FiredReminder("2026-12-09", 100), FiredReminder("2026-12-11", 100), FiredReminder("2026-12-14", 300))
        assertEquals(1, ignoredStreak(fired, emptySet(), "2026-12-15", 200))
    }

    @Test fun suggestionNeedsEnoughSessionsAndAClearGap() {
        val evening = listOf(19 * 60, 19 * 60 + 10, 18 * 60 + 50, 19 * 60 + 5)
        assertEquals(19 * 60, suggestedMinutes(evening, listOf(7 * 60)))
        assertNull(suggestedMinutes(evening.take(3), listOf(7 * 60)))                  // too few sessions
        assertNull(suggestedMinutes(evening, listOf(19 * 60 + 30)))                    // already close to the schedule
        assertNull(suggestedMinutes(evening, emptyList()))
    }

    @Test fun weekSummaryCountsOnlyThisWeekMondayToSunday() {
        val sessions = listOf(session("2026-12-14"), session("2026-12-15", STATUS_SKIPPED), session("2026-12-13"), session("2026-12-21"))  // 13th = last Sunday, 21st = next Monday
        val w = weekSummary(monWedFri18, sessions, at(16), utc)
        assertEquals(3, w.scheduled); assertEquals(1, w.done); assertEquals(1, w.skipped)
    }

    @Test fun weekDaysShowsEachStateWithoutJudgement() {
        // Tue 15 Dec, schedule Mon/Wed/Fri: Mon passed with nothing logged, Tue had an unscheduled run, Wed skipped early
        val days = weekDays(monWedFri18, listOf(session("2026-12-15"), session("2026-12-16", STATUS_SKIPPED)), at(15, 12), utc)
        assertEquals(listOf(DayState.NotLogged, DayState.Done, DayState.Skipped, DayState.Rest, DayState.Planned, DayState.Rest, DayState.Rest), days.map { it.second })
        assertEquals("2026-12-14", days.first().first); assertEquals("2026-12-20", days.last().first)
    }

    @Test fun aPartWorkoutIsItsOwnState() {
        val now = GregorianCalendar(2026, 11, 16, 12, 0).timeInMillis
        val day = com.example.myapplication.events.isoDay(now)
        val s = com.example.myapplication.data.WorkoutSessionEntity("p", day, STATUS_PARTIAL, null, null, null, null, now)
        val w = weekSummary(emptyList(), listOf(s), now)
        assertEquals(listOf(0, 1, 0), listOf(w.done, w.partial, w.skipped))
        assertEquals(DayState.Partial, weekDays(emptyList(), listOf(s), now).first { it.first == day }.second)
        assertEquals(DayState.Done, weekDays(emptyList(), listOf(s, s.copy(id = "d", status = STATUS_DONE)), now).first { it.first == day }.second)
    }
}
