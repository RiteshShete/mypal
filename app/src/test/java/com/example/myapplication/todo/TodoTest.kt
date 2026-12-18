package com.example.myapplication.todo

import com.example.myapplication.data.TodoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class TodoTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private fun at(d: Int, h: Int = 0, m: Int = 0) = GregorianCalendar(utc).apply { clear(); set(2026, 11, d, h, m) }.timeInMillis
    private val now = at(15, 14, 0)
    private fun t(id: String, due: Long? = null, time: Boolean = false, pri: Int = 0, done: Long? = null, today: Boolean = false, created: Long = 1) =
        TodoEntity(id, id, null, due, time, pri, done, today, created, created)

    @Test fun overdueRespectsWhetherATimeWasSet() {
        assertTrue(isOverdue(t("a", at(15, 13), time = true), now, utc))      // 13:00 today, already past
        assertFalse(isOverdue(t("b", at(15, 15), time = true), now, utc))     // 15:00 today, still ahead
        assertFalse(isOverdue(t("c", at(15), time = false), now, utc))        // date only: due all day today
        assertTrue(isOverdue(t("d", at(14), time = false), now, utc))
        assertFalse(isOverdue(t("e", at(10), done = 5), now, utc))            // completed is never overdue
        assertFalse(isOverdue(t("f"), now, utc))
    }

    @Test fun dateOnlyRemindsAtNineElseAtTheDueTime() {
        assertEquals(at(16, 9), reminderAt(t("a", at(16)), utc))
        assertEquals(at(16, 17, 30), reminderAt(t("b", at(16, 17, 30), time = true), utc))
        assertNull(reminderAt(t("c"), utc))
    }

    @Test fun pendingOrderIsOverdueThenTodayThenUpcomingThenUndated() {
        val list = listOf(t("undated"), t("later", at(20)), t("today-low", at(15), pri = 1), t("overdue", at(10)), t("today-high", at(15), pri = 3, created = 2))
        assertEquals(listOf("overdue", "today-high", "today-low", "later", "undated"), pendingSorted(list, now).map { it.id })
    }

    @Test fun todayShowsOverdueDueTodayAndPinnedButNeverCompleted() {
        val list = listOf(t("overdue", at(10)), t("today", at(15)), t("pinned", at(30), today = true), t("later", at(30)), t("done", at(15), done = 9, today = true))
        assertEquals(setOf("overdue", "today", "pinned"), forToday(list, now).map { it.id }.toSet())
    }

    @Test fun completedNewestFirst() {
        assertEquals(listOf("b", "a"), completedSorted(listOf(t("a", done = 5), t("b", done = 9), t("c"))).map { it.id })
    }

    @Test fun progressIsAddedOnceAndNeverReplacesNotes() {
        assertEquals("a: hi", withProgress(null, " hi ", "a"))
        assertEquals("old\na: hi", withProgress("old", "hi", "a"))
        assertEquals("old\na: hi", withProgress("old\na: hi", "hi", "a")) // repeated tap
        assertNull(withProgress("x".repeat(NOTES_MAX), "hi", "a"))         // full: refuse, never cut
    }
}
