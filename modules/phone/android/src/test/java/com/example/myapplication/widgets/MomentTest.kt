package com.example.myapplication.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private const val MINUTE = 60_000L

class MomentTest {
    private fun day(at: Long, until: Long, day: String) = """{"at":$at,"until":$until,"day":"$day","hello":"","date":"","done":1,"total":3,"tasks":[
        {"id":"a","title":"A","meta":"","late":false},{"id":"b","title":"B","meta":"","late":false}]}"""

    @Test fun aTickStaysTwoMinutesAndCountsOnlyOnItsDay() {
        val before = Moment.parse("[${day(0, 600 * MINUTE, "2026-12-15")},${day(600 * MINUTE, 2000 * MINUTE, "2026-12-16")}]")
        val all = Moment.parse(Moment.ticked(before, "a", true, 5 * MINUTE)); val (today, tomorrow) = all
        assertEquals(listOf("a", "b"), today.rows(6 * MINUTE).map { it.id })
        assertEquals(listOf("b"), today.rows(7 * MINUTE).map { it.id })
        assertEquals(7 * MINUTE, Moment.next(all, 5 * MINUTE))
        assertEquals(600 * MINUTE, Moment.next(all, 7 * MINUTE))
        assertEquals(tomorrow, Moment.current(all, 600 * MINUTE))
        assertEquals(2000 * MINUTE, Moment.next(all, 600 * MINUTE))
        assertNull("the plan has run out", Moment.current(all, 2000 * MINUTE))
        assertNull(Moment.next(all, 2000 * MINUTE))
        assertEquals(2 to 3, today.done to today.total)
        assertEquals("the task isn't there any more tomorrow", 1 to 2, tomorrow.done to tomorrow.total)

        val undone = Moment.parse(Moment.ticked(all, "a", false, 6 * MINUTE)).first()
        assertEquals(listOf("a", "b"), undone.rows(9 * MINUTE).map { it.id })
        assertEquals(1 to 3, undone.done to undone.total)
    }
}
