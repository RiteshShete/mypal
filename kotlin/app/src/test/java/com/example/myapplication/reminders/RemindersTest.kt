package com.example.myapplication.reminders

import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.ReminderEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class RemindersTest {
    private val now = GregorianCalendar(2026, 11, 15, 12, 0).timeInMillis // 2026-12-15 12:00 device zone
    private val hour = 3_600_000L
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) = GregorianCalendar(y, mo - 1, d, h, mi).timeInMillis

    private fun ev(start: String? = "2026-12-20", time: String? = "10:00", deadline: String? = null, flag: String? = null, attendance: String? = null, kind: String = "workshop") =
        EventEntity("r", kind, "Design Day", null, null, null, start, null, time, null, null, null, null, null, null, deadline, null, null, null, "low", "[]", flag, 0L, attendance = attendance)

    private fun rem(kind: String = KIND_EVENT_START, offset: Int? = DAY_MIN, fireAt: Long = 0, enabled: Boolean = true) =
        ReminderEntity("id", "r", null, kind, "t", offset, fireAt, enabled, null, 0L)

    // ---- timing

    @Test fun anchorUsesTimeOrNineAmNeverMidnight() {
        assertEquals(at(2026, 12, 20, 10), anchorMillis("2026-12-20", "10:00"))
        assertEquals(at(2026, 12, 20, 9), anchorMillis("2026-12-20", null))
        assertNull(anchorMillis("garbage", null))
    }

    @Test fun offsetsAreRelativeToTheEvent() {
        val e = ev()
        assertEquals(at(2026, 12, 19, 10), fireAtFor(rem(offset = DAY_MIN), e))
        assertEquals(at(2026, 12, 20, 7), fireAtFor(rem(offset = THREE_HOURS_MIN), e))
        assertEquals(at(2026, 12, 20, 9, 30), fireAtFor(rem(offset = THIRTY_MIN), e))
    }

    @Test fun registrationReminderAnchorsOnTheDeadlineDay() {
        val e = ev(deadline = "2026-12-18")
        assertEquals(at(2026, 12, 17, 9), fireAtFor(rem(KIND_EVENT_REG, DAY_MIN), e))
        assertEquals(at(2026, 12, 18, 9), fireAtFor(rem(KIND_EVENT_REG, 0), e))
        assertNull(fireAtFor(rem(KIND_EVENT_REG, DAY_MIN), ev(deadline = null)))
    }

    @Test fun fixedRemindersKeepTheirStoredTime() = assertEquals(12345L, fireAtFor(rem(KIND_LEARNING, null, fireAt = 12345L), null))

    // ---- event date changes and time zones

    @Test fun editingTheEventDateMovesTheReminder() {
        val r = rem(offset = DAY_MIN)
        assertEquals(at(2026, 12, 19, 10), fireAtFor(r, ev(start = "2026-12-20")))
        assertEquals(at(2027, 1, 9, 10), fireAtFor(r, ev(start = "2027-01-10")))
    }

    @Test fun zoneChangeKeepsWallClockTime() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata"); val la = TimeZone.getTimeZone("America/Los_Angeles")
        val a = fireAtFor(rem(), ev(), ist)!!; val b = fireAtFor(rem(), ev(), la)!!
        assertNotEquals(a, b) // different absolute instant...
        assertEquals(GregorianCalendar(la).apply { timeInMillis = b }.get(11), GregorianCalendar(ist).apply { timeInMillis = a }.get(11)) // ...same local hour
    }

    @Test fun pickerResultCombinesChosenDayWithLocalTime() {
        val utcDay = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, 11, 25) }.timeInMillis
        assertEquals(at(2026, 12, 25, 14, 30), combineLocal(utcDay, 14, 30))
        assertEquals(at(2026, 12, 16, 9), nineAmIn(1, now))
    }

    // ---- verdicts

    @Test fun futureReminderWaitsAndDueOneFires() {
        assertEquals(Verdict.WAIT, verdict(rem(), ev(), true, now))
        assertEquals(Verdict.FIRE, verdict(rem(), ev(), true, at(2026, 12, 19, 10, 5)))
    }

    @Test fun cancelledAttendedAndNotAttendingPauseEventReminders() {
        val due = at(2026, 12, 19, 11)
        assertEquals(Verdict.PAUSED, verdict(rem(), ev(flag = "cancelled"), true, due))
        assertEquals(Verdict.PAUSED, verdict(rem(), ev(attendance = "attended"), true, due))
        assertEquals(Verdict.PAUSED, verdict(rem(), ev(attendance = "not_attending"), true, due))
        assertEquals(Verdict.FIRE, verdict(rem(), ev(attendance = "registered"), true, due)) // registered still wants the event reminder
    }

    @Test fun registeredPausesTheRegistrationReminderOnly() {
        assertEquals(Verdict.PAUSED, verdict(rem(KIND_EVENT_REG, 0), ev(deadline = "2026-12-18", attendance = "registered"), true, at(2026, 12, 18, 10)))
        assertEquals(Verdict.PAUSED, verdict(rem(KIND_EVENT_REG, 0), ev(deadline = "2026-12-10"), true, now)) // deadline already gone
    }

    @Test fun deletedUndatedTentativeOrNoLongerAnEventAreNotFired() {
        assertEquals(Verdict.PAUSED, verdict(rem(), null, true, now))
        assertEquals(Verdict.PAUSED, verdict(rem(), ev(kind = "not_event"), true, now))
        assertEquals(Verdict.PAUSED, verdict(rem(), ev(start = null), true, now))
        assertEquals(Verdict.PAUSED, verdict(rem(), ev(flag = "tentative"), true, now))
    }

    @Test fun pausedReminderResumesWhenReversed() {
        val due = at(2026, 12, 19, 11)
        assertEquals(Verdict.PAUSED, verdict(rem(), ev(flag = "cancelled"), true, due))
        assertEquals(Verdict.FIRE, verdict(rem(), ev(flag = null), true, due))
    }

    @Test fun lateEventReminderIsDroppedOnceTheEventHasStarted() {
        assertEquals(Verdict.MISSED, verdict(rem(offset = THIRTY_MIN), ev(), true, at(2026, 12, 20, 10, 20))) // event began at 10:00
        assertEquals(Verdict.FIRE, verdict(rem(offset = THIRTY_MIN), ev(), true, at(2026, 12, 20, 9, 45))) // late but still before the event
    }

    @Test fun learningReminderFiresThenGoesStaleAfterADay() {
        val fixed = rem(KIND_LEARNING, null, fireAt = now)
        assertEquals(Verdict.FIRE, verdict(fixed, null, true, now + 3 * hour))
        assertEquals(Verdict.MISSED, verdict(fixed, null, true, now + 25 * hour))
        assertEquals(Verdict.WAIT, verdict(fixed.copy(fireAt = now + 5 * hour), null, true, now))
    }

    @Test fun completedOrDeletedTaskIsConsumedNotNotified() = assertEquals(Verdict.MISSED, verdict(rem(KIND_LEARNING, null, fireAt = now), null, false, now + hour))

    // ---- quiet hours

    private val night = Quiet(22 * 60, 7 * 60)

    @Test fun quietHoursSpanMidnightAndEndAtTheRightMorning() {
        assertEquals(at(2026, 12, 16, 7), night.endAfter(at(2026, 12, 15, 22)))
        assertEquals(at(2026, 12, 16, 7), night.endAfter(at(2026, 12, 16, 3)))
        assertNull(night.endAfter(at(2026, 12, 16, 7)))
        assertNull(night.endAfter(at(2026, 12, 15, 21, 59)))
        assertEquals(at(2026, 12, 15, 15), Quiet(13 * 60, 15 * 60).endAfter(at(2026, 12, 15, 14))) // same-day range
    }

    @Test fun tasksWaitForQuietHoursToEndThenFire() {
        val r = rem(KIND_TODO, null, fireAt = at(2026, 12, 15, 23))
        assertEquals(at(2026, 12, 16, 7), deliverAt(KIND_TODO, r.fireAt, now, night))
        assertEquals(Verdict.WAIT, verdict(r, null, true, at(2026, 12, 15, 23, 1), night))
        assertEquals(Verdict.FIRE, verdict(r, null, true, at(2026, 12, 16, 7), night))
        assertEquals(Verdict.FIRE, verdict(r, null, true, at(2026, 12, 15, 23, 1), null)) // quiet hours off
        val late = rem(KIND_TODO, null, fireAt = at(2026, 12, 15, 21, 50)) // due before, delivered late by the system: still waits
        assertEquals(Verdict.WAIT, verdict(late, null, true, at(2026, 12, 15, 22, 10), night))
    }

    @Test fun eventsAndWorkoutsAreNotHeldAndCheckInsAreDropped() {
        assertEquals(Verdict.FIRE, verdict(rem(offset = THREE_HOURS_MIN), ev(time = "08:00"), true, at(2026, 12, 20, 5), night))
        assertEquals(Verdict.FIRE, verdict(rem(KIND_WORKOUT, null, fireAt = at(2026, 12, 16, 6)), null, true, at(2026, 12, 16, 6), night))
        assertEquals(Verdict.MISSED, verdict(rem(KIND_CHECKIN, null, fireAt = at(2026, 12, 15, 22, 10)), null, true, at(2026, 12, 15, 22, 10), night))
    }

    @Test fun aCheckInHoursLateIsDropped() {
        val r = rem(KIND_CHECKIN, null, fireAt = at(2026, 12, 15, 8))
        assertEquals(Verdict.FIRE, verdict(r, null, true, at(2026, 12, 15, 10), night))
        assertEquals(Verdict.MISSED, verdict(r, null, true, at(2026, 12, 15, 11, 30), night))
    }

    @Test fun followUpIgnoresEventAttendanceRules() = assertEquals(Verdict.FIRE, verdict(rem(KIND_FOLLOW_UP, null, fireAt = now), ev(attendance = "attended"), true, now + hour))

    // ---- moving between zones, events stated in another zone, "Remind later"

    @Test fun aFixedTimeKeepsItsTimeOfDayWhenThePhoneMoves() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata"); val la = TimeZone.getTimeZone("America/Los_Angeles")
        fun nine(z: TimeZone) = GregorianCalendar(z).apply { clear(); set(2026, 11, 20, 9, 0) }.timeInMillis
        assertEquals(nine(la), sameWallClock(nine(ist), ist, la))
        assertEquals(nine(ist), sameWallClock(sameWallClock(nine(ist), ist, la), la, ist)) // and back again
    }

    @Test fun anEventInAnotherZoneFiresAtItsRealMoment() {
        val e = ev(time = "18:00").copy(timeZone = "PST"); val ist = TimeZone.getTimeZone("Asia/Kolkata")
        val start = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply { clear(); set(2026, 11, 21, 2, 0) }.timeInMillis // 18:00 on the 20th in Los Angeles
        assertEquals(start, anchorFor(KIND_EVENT_START, e, ist))
        assertEquals(start - 13 * hour - hour / 2, anchorFor(KIND_EVENT_START, e.copy(timeZone = null), ist)) // without a zone it is the phone's own time
        // it is already the 21st on a phone in India: the event must not count as over before it starts
        val before = TimeZone.getDefault()
        try { TimeZone.setDefault(ist); assertEquals(Verdict.FIRE, verdict(rem(offset = THIRTY_MIN), e, true, start - hour / 2)) } finally { TimeZone.setDefault(before) }
    }

    @Test fun eventZonesAreReadAsPeopleMeanThem() {
        fun off(z: String) = com.example.myapplication.events.eventZone(ev().copy(timeZone = z))?.rawOffset?.div(60_000)
        assertEquals(330, off("IST")); assertEquals(0, off("BST")); assertEquals(330, off("GMT+5:30")); assertEquals(-480, off("UTC-8")); assertNull(off("XYZ"))
        assertNull(com.example.myapplication.events.eventZone(ev(time = null).copy(timeZone = "PST"))) // a bare date has no zone
    }

    @Test fun remindLaterNeverComesAfterTheEventStarts() {
        assertEquals(now + hour, eventLaterAt(now + 3 * hour, now))
        assertEquals(now + hour / 4, eventLaterAt(now + hour / 2, now))
        assertNull(eventLaterAt(now + 5 * 60_000, now))
        assertEquals(now + hour, eventLaterAt(null, now))
    }

    @Test fun aTestReminderIgnoresQuietHours() {
        val night = at(2026, 12, 15, 23)
        assertEquals(Verdict.FIRE, verdict(rem(KIND_TEST, null, fireAt = night), null, true, night, Quiet(22 * 60, 7 * 60)))
    }

    @Test fun frequencyLevelsOnlyTouchOptionalReminders() {
        assertNull(levelEffect(LEVEL_ALL, KIND_LEARNING, false))
        assertEquals(LOG_HELD, levelEffect(LEVEL_FEWER, KIND_FOLLOW_UP, false))
        assertNull(levelEffect(LEVEL_FEWER, KIND_TODO, false))
        assertEquals(LOG_SKIPPED, levelEffect(LEVEL_ESSENTIAL, KIND_LEARNING, false))
        assertEquals(LOG_SKIPPED, levelEffect(LEVEL_ESSENTIAL, KIND_TODO, false))
        assertNull(levelEffect(LEVEL_ESSENTIAL, KIND_TODO, true))
        listOf(KIND_EVENT_START, KIND_EVENT_REG, KIND_WORKOUT, KIND_CHECKIN, KIND_TEST, KIND_SUMMARY).forEach { assertNull(it, levelEffect(LEVEL_ESSENTIAL, it, false)) }
    }

    @Test fun remindLaterFollowsTheChosenSnooze() {
        assertEquals(now + hour / 2, eventLaterAt(now + 3 * hour, now, 30))
        assertEquals(now + hour, eventLaterAt(now + 2 * hour, now, 180)) // never past the start: halfway instead
    }
}
