package com.example.myapplication.voice

import com.example.myapplication.todo.PRIORITY_HIGH
import com.example.myapplication.todo.PRIORITY_LOW
import com.example.myapplication.todo.PRIORITY_NONE
import com.example.myapplication.workout.STATUS_DONE
import com.example.myapplication.workout.STATUS_SKIPPED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class VoiceIntentTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private fun at(d: Int, h: Int = 0, m: Int = 0) = GregorianCalendar(utc).apply { clear(); set(2026, 11, d, h, m) }.timeInMillis
    private val now = at(15, 14, 0) // Tuesday 15 Dec 2026, 14:00
    private fun parse(s: String) = parseCommand(s, now, utc)
    private fun task(s: String) = parse(s) as Command.AddTask

    // ---- the five example sentences

    @Test fun addTaskWithAWeekdayDeadline() {
        val t = task("Add a task to finish my design review by Friday.")
        assertEquals("Finish my design review", t.title)
        assertEquals(at(18), t.due!!.at); assertFalse(t.due!!.hasTime); assertFalse(t.remind)
    }

    @Test fun remindMeTomorrowMorningMeansNineAm() {
        val t = task("Remind me to work out tomorrow morning.")
        assertEquals("Work out", t.title); assertTrue(t.remind)
        assertEquals(at(16, 9), t.due!!.at); assertTrue(t.due!!.hasTime)
    }

    @Test fun completedWorkoutToday() {
        val c = parse("I completed my workout today.") as Command.LogWorkout
        assertEquals(STATUS_DONE, c.status); assertEquals("2026-12-15", c.date)
    }

    @Test fun movePendingTaskToTomorrow() {
        val c = parse("Move the pending task to tomorrow.") as Command.Reschedule
        assertEquals("the pending task", c.target); assertEquals(at(16), c.due!!.at); assertFalse(c.due!!.hasTime)
    }

    @Test fun whatShouldIFocusOn() {
        assertEquals(Command.Focus, parse("What should I focus on today?"))
        assertEquals(Command.Focus, parse("what's due today"))
    }

    // ---- dates and times

    @Test fun clockTimesAndMeridiem() {
        assertEquals(at(15, 17), extractWhen("call mom at 5pm", now, utc).due!!.at)
        assertEquals(at(16, 8, 30), extractWhen("standup at 8:30 am", now, utc).due!!.at) // 8:30am today has passed -> tomorrow
        assertEquals(at(15, 17, 30), extractWhen("meeting 17:30 today", now, utc).due!!.at)
        assertEquals("meeting", extractWhen("meeting 17:30 today", now, utc).text)
    }

    @Test fun aTimeAloneMeansTodayUnlessItHasPassed() {
        assertEquals(at(15, 17), extractWhen("do it at 5pm", now, utc).due!!.at)
        assertEquals(at(16, 9), extractWhen("do it at 9am", now, utc).due!!.at)
    }

    @Test fun nextWeekdayIsNextWeekAndPlainWeekdayIsThisComingOne() {
        assertEquals(at(18), extractWhen("report friday", now, utc).due!!.at)
        assertEquals(at(25), extractWhen("report next friday", now, utc).due!!.at)
        assertEquals(at(15), extractWhen("report tuesday", now, utc).due!!.at) // today is Tuesday
    }

    @Test fun relativeAndNamedDates() {
        assertEquals(at(17), extractWhen("thing in 2 days", now, utc).due!!.at)
        assertEquals(at(15, 16), extractWhen("thing in 2 hours", now, utc).due!!.at)
        assertEquals(at(21), extractWhen("thing next week", now, utc).due!!.at)   // Monday of next week
        assertEquals(at(19), extractWhen("thing this weekend", now, utc).due!!.at) // Saturday
        assertEquals(at(20), extractWhen("thing on December 20th", now, utc).due!!.at)
        assertEquals(at(16, 18), extractWhen("thing tomorrow evening", now, utc).due!!.at)
    }

    @Test fun priorityWordsAreRemovedFromTheTitle() {
        val hi = task("add an urgent task to send the invoice by friday")
        assertEquals(PRIORITY_HIGH, hi.priority); assertEquals("Send the invoice", hi.title)
        assertEquals(PRIORITY_LOW, task("add a task to tidy the desk, low priority").priority)
        assertEquals(PRIORITY_NONE, task("add a task to tidy the desk").priority)
    }

    // ---- other intents

    @Test fun skippedAndYesterdayWorkouts() {
        assertEquals(STATUS_SKIPPED, (parse("I skipped my workout today") as Command.LogWorkout).status)
        val y = parse("I did my workout yesterday") as Command.LogWorkout
        assertEquals("2026-12-14", y.date); assertEquals(STATUS_DONE, y.status)
    }

    @Test fun completeAndMarkDone() {
        assertEquals("the design review", (parse("complete the design review") as Command.Complete).target)
        assertEquals("invoice", (parse("mark invoice as done") as Command.Complete).target)
    }

    @Test fun otherWaysToAddATask() {
        assertEquals("Buy milk", task("add buy milk to my to-do list").title)
        assertEquals("Call the dentist", task("I need to call the dentist tomorrow").title)
        assertNotNull(task("remind me to take out the bins at 7pm").due)
    }

    @Test fun anAddedTaskWorkoutIsNotMistakenForALoggedWorkout() {
        assertTrue(parse("remind me to do my workout tomorrow morning") is Command.AddTask)
    }

    @Test fun rescheduleWithoutAUsableDateKeepsTheTargetButNoDue() {
        val c = parse("move the report to whenever it suits") as Command.Reschedule
        assertEquals("the report", c.target); assertNull(c.due)
    }

    @Test fun gibberishAndEmptyAreUnknown() {
        assertTrue(parse("blah blah purple") is Command.Unknown)
        assertTrue(parse("   ") is Command.Unknown)
        assertTrue(parse("add") is Command.Unknown)
    }

    // ---- notification settings by voice

    private fun sw(s: String) = parse(s) as Command.SetReminders

    @Test fun reminderSwitchesAreHeard() {
        listOf("turn off learning reminders" to ("learning" to false), "Switch on task notifications" to ("tasks" to true),
            "turn my workout reminders off" to ("workout" to false), "stop event reminders" to ("events" to false),
            "turn off the morning check-in" to ("morning" to false), "resume mood check-ins" to ("checkins" to true),
            "pause evening check-ins" to ("evening" to false)).forEach { (said, want) ->
            val c = sw(said); assertEquals(said, want, c.what to c.on)
        }
    }

    @Test fun quietHoursAndSnoozeAreHeard() {
        val q = parse("quiet hours 10pm to 7am") as Command.SetQuiet
        assertEquals(listOf(true, 22 * 60, 7 * 60), listOf(q.on, q.start, q.end))
        assertEquals(listOf(23 * 60 + 30, 6 * 60), (parse("set quiet hours from 23:30 until 6:00") as Command.SetQuiet).let { listOf(it.start, it.end) })
        assertFalse((parse("turn off quiet hours") as Command.SetQuiet).on)
        assertTrue((parse("quiet hours on") as Command.SetQuiet).on)
        assertEquals(30, (parse("set snooze to 30 minutes") as Command.SetSnooze).minutes)
        assertEquals(120, (parse("snooze for two hours") as Command.SetSnooze).minutes)
    }

    @Test fun frequencyAndUpcomingAreHeard() {
        assertEquals("essential", (parse("essential notifications only") as Command.SetLevel).level)
        assertEquals("fewer", (parse("set notifications to fewer") as Command.SetLevel).level)
        assertEquals("fewer", (parse("set notifications to balanced") as Command.SetLevel).level)
        assertEquals("all", (parse("show me all reminders") as Command.SetLevel).level)
        assertEquals(Command.Upcoming, parse("What reminders do I have?"))
        assertEquals(Command.Upcoming, parse("what's my next reminder"))
    }

    @Test fun tasksThatMentionSettingsStayTasks() {
        assertTrue(parse("remind me to turn off the oven at 6pm") is Command.AddTask)
        assertTrue(parse("add a task to check notification settings") is Command.AddTask)
        assertTrue(parse("turn off notifications") is Command.Unknown) // which ones? never guess
    }

    @Test fun clockTimesAreRead() {
        assertEquals(listOf(22 * 60, 0, 12 * 60, 7 * 60 + 15, 12 * 60 + 30), listOf("10pm", "12 am", "noon", "7:15", "12:30 p.m.").map { clockMinutes(it) })
        assertNull(clockMinutes("25:00")); assertNull(clockMinutes("13pm"))
        assertEquals("10:00 PM", clockText(22 * 60)); assertEquals("12:05 AM", clockText(5))
    }
}
