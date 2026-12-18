package com.example.myapplication.recommendations

import com.example.myapplication.data.InterestEntity
import com.example.myapplication.data.ResourceEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationsTest {
    private val now = 1_000_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun res(id: String, topics: String, ageDays: Double = 0.0, status: String = "complete", feedback: String? = null,
                    dismissed: Boolean = false, snooze: Long? = null) = ResourceEntity(
        id = id, originalShareText = id, canonicalUrl = null, title = id, contentType = "article", sourceApp = null,
        processingStatus = status, createdAt = now - (ageDays * day).toLong(), updatedAt = 0, isDismissed = dismissed,
        topicsJson = topics, feedback = feedback, snoozedUntil = snooze)

    private fun interest(t: String, w: Double, pinned: Boolean = false, muted: Boolean = false) =
        InterestEntity(t, w, 1, 0, 0, 0, pinned, muted)

    private fun ids(rs: List<Recommendation>) = rs.map { it.resource.id }

    @Test fun coldStartRanksByRecencyAndLabelsNewTopics() {
        val r = recommend(listOf(res("old", "[\"a\"]", 10.0), res("new", "[\"b\"]", 0.0)), emptyList(), now)
        assertEquals(listOf("new", "old"), ids(r)); assertTrue(r[0].reason.startsWith("New topic"))
    }

    @Test fun knownStrongInterestBeatsSlightlyNewerUnknown() {
        val r = recommend(listOf(res("known", "[\"design\"]", 2.0), res("fresh", "[\"cooking\"]", 0.0)), listOf(interest("design", 0.9)), now)
        assertEquals("known", r[0].resource.id); assertTrue(r[0].reason.contains("design"))
    }

    @Test fun mutedTopicIsExcluded() =
        assertEquals(listOf("b"), ids(recommend(listOf(res("a", "[\"spam\"]"), res("b", "[\"ok\"]")), listOf(interest("spam", 0.9, muted = true)), now)))

    @Test fun pinnedTopicActsAsStrongInterest() {
        val r = recommend(listOf(res("p", "[\"x\"]", 3.0), res("q", "[\"y\"]", 0.0)), listOf(interest("x", 0.1, pinned = true)), now)
        assertEquals("p", r[0].resource.id); assertTrue(r[0].reason.startsWith("Matches a topic you pinned"))
    }

    @Test fun onlyCompleteUndismissedUnactedItemsQualify() {
        val items = listOf(res("pending", "[\"a\"]", status = "pending"), res("skipped", "[\"a\"]", status = "skipped"), res("dismissed", "[\"a\"]", dismissed = true),
            res("acted", "[\"a\"]", feedback = "more"), res("ok", "[\"a\"]"))
        assertEquals(listOf("ok"), ids(recommend(items, emptyList(), now)))
    }

    @Test fun snoozeHidesUntilItExpires() {
        assertTrue(recommend(listOf(res("s", "[\"a\"]", feedback = "later", snooze = now + day)), emptyList(), now).isEmpty())
        assertEquals(listOf("s"), ids(recommend(listOf(res("s", "[\"a\"]", feedback = "later", snooze = now - 1)), emptyList(), now)))
    }

    @Test fun atMostThreeAndPrefersDistinctTopics() {
        val items = listOf(res("a1", "[\"ai\"]", 0.0), res("a2", "[\"ai\"]", 0.1), res("b", "[\"design\"]", 0.5), res("c", "[\"money\"]", 1.0), res("a3", "[\"ai\"]", 0.2))
        val r = recommend(items, emptyList(), now)
        assertEquals(3, r.size); assertEquals(setOf("ai", "design", "money"), r.map { it.topics.first() }.toSet())
    }

    @Test fun fewDistinctTopicsStillFillsUpToMax() =
        assertEquals(3, recommend(listOf(res("1", "[\"ai\"]"), res("2", "[\"ai\"]"), res("3", "[\"ai\"]"), res("4", "[\"ai\"]")), emptyList(), now).size)

    @Test fun feedbackMovesWeightGraduallyAndStaysBounded() {
        var i = interest("t", 0.5)
        i = applyFeedback(i, "more", now); assertEquals(0.65, i.weight, 1e-9); assertEquals(1, i.positiveFeedbackCount)
        repeat(10) { i = applyFeedback(i, "more", now) }; assertEquals(1.0, i.weight, 1e-9)
        var j = interest("t", 0.1); repeat(5) { j = applyFeedback(j, "not_relevant", now) }
        assertEquals(0.0, j.weight, 1e-9); assertEquals(5, j.negativeFeedbackCount)
        assertEquals(0.5, applyFeedback(interest("t", 0.5), "later", now).weight, 1e-9)
    }

    @Test fun savingAloneNeverRaisesInterestAboveHalf() {
        var i = newInterest("t", now); repeat(100) { i = bumpEvidence(i, now) }
        assertEquals(0.5, i.weight, 1e-9); assertEquals(101, i.evidenceCount)
    }
}
