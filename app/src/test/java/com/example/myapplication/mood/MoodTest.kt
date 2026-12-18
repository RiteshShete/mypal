package com.example.myapplication.mood

import com.example.myapplication.data.MoodEntryEntity
import com.example.myapplication.data.ReminderEntity
import com.example.myapplication.data.TodoEntity
import com.example.myapplication.data.WorkoutSessionEntity
import com.example.myapplication.data.WorkoutSlotEntity
import com.example.myapplication.reminders.KIND_WORKOUT
import com.example.myapplication.reminders.Quiet
import com.example.myapplication.workout.STATUS_DONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.GregorianCalendar

class MoodTest {
    private fun at(d: Int, h: Int = 12, m: Int = 0) = GregorianCalendar(2026, 11, d, h, m).timeInMillis // Dec 2026: the 16th is a Wednesday
    private fun iso(d: Int) = "2026-12-%02d".format(d)
    private fun entry(d: Int, energy: Int, slot: String = MORNING, created: Long = at(d, 8)) = MoodEntryEntity(iso(d), slot, 3, energy, null, created, created)
    private fun todo(id: String, due: Long? = null, done: Long? = null, priority: Int = 0, pinned: Boolean = false) = TodoEntity(id, id, null, due, false, priority, done, pinned, 0, 0)

    @Test fun checkInIdsRoundTripAndRejectOthers() {
        assertEquals(EVENING to iso(16), parseCheckInId(checkInReminderId(EVENING, iso(16))))
        assertNull(parseCheckInId("workout:2026-12-16")); assertNull(parseCheckInId("checkin:noon:2026-12-16"))
    }

    @Test fun slotSwitchesInTheAfternoon() { assertEquals(MORNING, slotNow(at(16, 14, 59))); assertEquals(EVENING, slotNow(at(16, 15))) }

    @Test fun dayProgressCountsDoneThatDayAndOpenUpToIt() {
        val all = listOf(todo("done", done = at(16)), todo("doneEarlier", done = at(15)), todo("due", due = at(16, 0)), todo("overdue", due = at(14, 0)), todo("later", due = at(18, 0)), todo("pinned", pinned = true), todo("undated"))
        val p = dayProgress(all, iso(16), iso(16))
        assertEquals(listOf("done"), p.done.map { it.id }); assertEquals(listOf("due", "overdue", "pinned"), p.open.map { it.id })
        assertEquals(listOf("overdue"), dayProgress(all, iso(15), iso(16)).open.map { it.id })
    }

    // ---- suggestions

    private val history = listOf(entry(1, 1), entry(2, 2), entry(3, 2), entry(4, 4), entry(5, 4), entry(6, 5)) // 3 low days, 3 others
    private val finished = listOf(todo("a", done = at(1)), todo("b", done = at(2)), todo("c", done = at(3))) + (4..6).flatMap { d -> (1..4).map { todo("$d-$it", done = at(d)) } }
    private val open = listOf(todo("high", at(16, 0), priority = 3), todo("med", at(16, 0), priority = 2), todo("none", at(16, 0)), todo("pinned", pinned = true))

    @Test fun lighterDayUsesHistoryAndNeverOffersHighPriorityOrUndatedTasks() {
        val s = lighterDay(history + entry(16, 2), finished + open, at(16))!!
        assertEquals(1, s.usual); assertEquals(listOf("none", "med"), s.tasks.map { it.id })
    }

    @Test fun lighterDayStaysSilentWithoutEvidence() {
        assertNull(lighterDay(history + entry(16, 4), finished + open, at(16)))                                // energy is fine
        assertNull(lighterDay(history, finished + open, at(16)))                                               // not checked in today
        assertNull(lighterDay(history.drop(1) + entry(16, 2), finished + open, at(16)))                        // only 2 low days
        assertNull(lighterDay(history + entry(16, 2), finished + open.take(2), at(16)))                        // few tasks open
        assertNull(lighterDay(history + entry(16, 2), open, at(16)))                                           // no difference between days
        assertNull(lighterDay(history + entry(16, 2) + entry(16, 4, EVENING), finished + open, at(16, 20)))    // evening is newer
    }

    private fun fired(d: Int, shown: Boolean = true) = ReminderEntity("workout:" + iso(d), null, null, KIND_WORKOUT, "t", null, at(d), shown, at(d), 0)
    private fun workout(d: Int) = WorkoutSessionEntity(iso(d), iso(d), STATUS_DONE, null, null, null, null, 0)
    private val wed = listOf(WorkoutSlotEntity(3, 18 * 60))
    private val fourWeds = listOf(2, 9, 16, 23)

    @Test fun missedWorkoutDayNeedsFourShownReminders() {
        val s = missedWorkoutDay(fourWeds.map { fired(it) }, listOf(workout(9)), wed, iso(24))!!
        assertEquals(3, s.missed); assertEquals(3, s.dayOfWeek)
        assertNull(missedWorkoutDay(fourWeds.map { fired(it) }, listOf(workout(9), workout(16)), wed, iso(24)))
        assertNull(missedWorkoutDay(fourWeds.map { fired(it, shown = it != 2) }, emptyList(), wed, iso(24))) // one was never shown
        assertNull(missedWorkoutDay(fourWeds.map { fired(it) }, emptyList(), wed, iso(23)))                  // today does not count yet
    }

    @Test fun laterCheckInOnlySuggestsLaterTimesOutsideQuietHours() {
        fun week(h: Int, slot: String) = (1..5).map { entry(it, 3, slot, at(it, h, 30)) }
        assertEquals(9 * 60 + 30, laterCheckIn(week(9, MORNING), MORNING, 8 * 60, null)!!.minutes)
        assertNull(laterCheckIn(week(6, MORNING), MORNING, 8 * 60, null))                                    // earlier than the reminder
        assertNotNull(laterCheckIn(week(22, EVENING), EVENING, 20 * 60 + 30, null))
        assertNull(laterCheckIn(week(22, EVENING), EVENING, 20 * 60 + 30, Quiet(22 * 60, 7 * 60)))
        assertNull(laterCheckIn((1..5).map { entry(it, 3, MORNING, at(it + 1, 12)) }, MORNING, 8 * 60, null)) // filled in the next day
    }
}
