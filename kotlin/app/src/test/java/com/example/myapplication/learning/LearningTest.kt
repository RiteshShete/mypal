package com.example.myapplication.learning

import com.example.myapplication.data.ResourceEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningTest {
    private fun res(type: String, title: String? = "T", url: String? = "https://a.b") = ResourceEntity(
        id = "r1", originalShareText = "shared text", canonicalUrl = url, title = title, contentType = type, sourceApp = null,
        processingStatus = "complete", createdAt = 0, updatedAt = 0)

    private val base = newTask(res("article"), 100L, "t1")
    private fun rf(c: Boolean = false, u: Boolean = false, a: Boolean = false, take: String? = null, note: String? = null) = Reflection(c, u, a, take, note)

    @Test fun titlesUseTheRightVerbAndFallBack() {
        assertEquals("Watch: T", taskTitleFor(res("video_link")))
        assertEquals("Listen to: T", taskTitleFor(res("podcast_link")))
        assertEquals("Read: T", taskTitleFor(res("article")))
        assertEquals("Review: T", taskTitleFor(res("message")))
        assertEquals("Read: https://a.b", taskTitleFor(res("article", title = null)))
    }

    @Test fun newTaskStartsPlannedWithNothingAchieved() {
        assertEquals("planned", base.status); assertFalse(base.consumed || base.understood || base.applied); assertNull(base.completedAt)
        assertEquals("https://a.b", base.resourceUrl)
    }

    @Test fun stagesNestAppliedImpliesUnderstoodImpliesConsumed() {
        val t = reflect(base, rf(a = true), 200L)
        assertTrue(t.consumed && t.understood && t.applied); assertEquals("completed", t.status); assertEquals(200L, t.completedAt)
        val u = reflect(base, rf(u = true), 200L)
        assertTrue(u.consumed && u.understood); assertFalse(u.applied)
    }

    @Test fun consumedAloneCompletesButIsNotUnderstoodOrApplied() {
        val t = reflect(base, rf(c = true), 200L)
        assertEquals("completed", t.status); assertFalse(t.understood); assertFalse(t.applied)
    }

    @Test fun nothingTickedKeepsItOpen() = assertEquals("planned", reflect(base, rf(take = "note"), 200L).status)

    @Test fun clearingEverythingReopensACompletedTaskAndDropsCompletionTime() {
        val done = reflect(base, rf(c = true), 200L)
        val reopened = reflect(done, rf(), 300L)
        assertEquals("in_progress", reopened.status); assertNull(reopened.completedAt)
    }

    @Test fun reReflectingKeepsTheFirstCompletionTime() {
        val first = reflect(base, rf(c = true), 200L)
        assertEquals(200L, reflect(first, rf(u = true), 999L).completedAt)
    }

    @Test fun textIsTrimmedCappedAndApplyNoteNeedsApplied() {
        val t = reflect(base, rf(c = true, take = "  " + "x".repeat(900) + "  ", note = "used it"), 200L)
        assertEquals(600, t.takeaway!!.length); assertNull(t.applyNote)
        assertEquals("used it", reflect(base, rf(a = true, note = " used it "), 200L).applyNote)
        assertNull(reflect(base, rf(c = true, take = "   "), 200L).takeaway)
    }
}
