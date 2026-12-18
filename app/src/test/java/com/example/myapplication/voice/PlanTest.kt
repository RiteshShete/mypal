package com.example.myapplication.voice

import com.example.myapplication.data.TodoEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.GregorianCalendar
import java.util.TimeZone

class PlanTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private fun at(d: Int, h: Int = 0) = GregorianCalendar(utc).apply { clear(); set(2026, 11, d, h, 0) }.timeInMillis
    private val now = at(15, 14)
    private fun t(title: String, due: Long? = null, today: Boolean = false) = TodoEntity(title, title, null, due, false, 0, null, today, 1, 1)

    @Test fun aSpecificNameFindsOneTask() {
        val c = resolveTargets("the design review", listOf(t("Finish design review"), t("Pay invoice")))
        assertEquals(listOf("Finish design review"), c.map { it.title })
    }

    @Test fun aGenericPhraseMatchesEveryPendingTask_soTheUserChooses() {
        assertEquals(2, resolveTargets("the pending task", listOf(t("A"), t("B"))).size)
        assertEquals(1, resolveTargets("the pending task", listOf(t("A"))).size)
    }

    @Test fun onlyTheBestMatchesAreKept() {
        val c = resolveTargets("design review slides", listOf(t("Design review slides"), t("Design review"), t("Slides")))
        assertEquals(listOf("Design review slides"), c.map { it.title })
    }

    @Test fun noMatchGivesAMessageNotAGuess() {
        val p = buildPlan(Command.Complete("taxes"), listOf(t("Pay invoice")), emptyList(), now)
        assertTrue(p is Plan.Message)
    }

    @Test fun focusListsOverdueTodayAndPinned() {
        val s = focusSummary(listOf(t("Old", at(10)), t("Now", at(15)), t("Pin", at(30), today = true), t("Later", at(30))), now, "Workout at 18:00")
        assertTrue(s.contains("Overdue (1): Old")); assertTrue(s.contains("Due today (1): Now")); assertTrue(s.contains("Pinned to Today (1): Pin")); assertTrue(s.contains("Workout at 18:00"))
        assertFalse(s.contains("Later"))
    }

    @Test fun emptyDayIsSaidPlainly() { assertTrue(focusSummary(emptyList(), now, null).startsWith("Nothing is due today")) }

    @Test fun aReminderWithoutATimeOrInThePastIsNotPromised() {
        val none = buildPlan(Command.AddTask("X", null, 0, true), emptyList(), emptyList(), now) as Plan.AddTask
        assertFalse(none.remind); assertTrue(none.note!!.contains("No time"))
        val past = buildPlan(Command.AddTask("X", Due(at(15, 9), true), 0, true), emptyList(), emptyList(), now) as Plan.AddTask
        assertFalse(past.remind)
        val ok = buildPlan(Command.AddTask("X", Due(at(16, 9), true), 0, true), emptyList(), emptyList(), now) as Plan.AddTask
        assertTrue(ok.remind)
    }

    @Test fun unknownOffersToAddTheTextAsATask() {
        val p = buildPlan(Command.Unknown("buy stamps"), emptyList(), emptyList(), now) as Plan.Message
        assertEquals("Buy stamps", p.addAsTask)
    }
}
