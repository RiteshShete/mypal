package com.example.myapplication.recommendations

import android.content.Context
import androidx.room.withTransaction
import com.example.myapplication.ai.fromJsonArray
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.InterestEntity
import com.example.myapplication.data.ResourceEntity
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

const val MAX_TODAY = 3
private const val UNKNOWN_TOPIC_PRIOR = 0.3 // unseen topics are neutral, so a new interest can surface without being buried
private const val SNOOZE_MS = 3L * 24 * 60 * 60 * 1000
private const val DAY_MS = 24 * 60 * 60 * 1000.0

data class Recommendation(val resource: ResourceEntity, val topics: List<String>, val score: Double, val reason: String)

fun normalizeTopic(s: String) = s.trim().lowercase().take(40)
fun topicsOf(r: ResourceEntity) = fromJsonArray(r.topicsJson).map(::normalizeTopic).filter { it.isNotEmpty() }.distinct()

/** Pinned topics never rank below 0.8; everything else uses its learned weight. */
fun effectiveWeight(i: InterestEntity) = if (i.isUserPinned) max(i.weight, 0.8) else i.weight

private fun clamp(x: Double) = min(1.0, max(0.0, x))

/** Gradual, bounded weight change from explicit feedback. "later" does not change interest. */
fun feedbackDelta(kind: String) = when (kind) { "more" -> 0.15; "less" -> -0.15; "not_relevant" -> -0.2; "known" -> -0.05; else -> 0.0 }

fun applyFeedback(i: InterestEntity, kind: String, now: Long): InterestEntity {
    val d = feedbackDelta(kind)
    return i.copy(
        weight = clamp(i.weight + d), lastUpdatedAt = now,
        positiveFeedbackCount = i.positiveFeedbackCount + if (d > 0) 1 else 0,
        negativeFeedbackCount = i.negativeFeedbackCount + if (kind == "less" || kind == "not_relevant") 1 else 0)
}

/** Merely saving something is weak evidence: new topics start low and repeat saves nudge only up to 0.5. */
fun newInterest(topic: String, now: Long, weight: Double = 0.1) = InterestEntity(topic, weight, 1, 0, 0, now, isUserPinned = false, isUserMuted = false)
fun bumpEvidence(i: InterestEntity, now: Long) = i.copy(weight = if (i.weight < 0.5) min(0.5, i.weight + 0.02) else i.weight, evidenceCount = i.evidenceCount + 1, lastUpdatedAt = now)

internal fun eligible(r: ResourceEntity, muted: Set<String>, topics: List<String>, now: Long): Boolean =
    r.processingStatus == "complete" && !r.isArchived && !r.isDismissed &&
        (r.feedback == null || (r.feedback == "later" && (r.snoozedUntil ?: 0L) <= now)) &&
        topics.none { it in muted }

/**
 * Transparent ranking, owned by code (the small model is not trusted to judge relevance):
 * score = 0.6 * strongest matching interest (or a neutral prior) + 0.4 * recency (half-life 7 days).
 * Picks at most [max], preferring distinct leading topics.
 */
fun recommend(items: List<ResourceEntity>, interests: List<InterestEntity>, now: Long, max: Int = MAX_TODAY): List<Recommendation> {
    val byTopic = interests.associateBy { it.topic }
    val muted = interests.filter { it.isUserMuted }.map { it.topic }.toSet()
    val scored = items.mapNotNull { r ->
        val topics = topicsOf(r)
        if (!eligible(r, muted, topics, now)) return@mapNotNull null
        val known = topics.mapNotNull { byTopic[it] }
        val best = known.maxByOrNull { effectiveWeight(it) }
        val match = best?.let { effectiveWeight(it) } ?: UNKNOWN_TOPIC_PRIOR
        val recency = 0.5.pow(max(0.0, (now - r.createdAt) / DAY_MS) / 7.0)
        val reason = when {
            best != null && best.isUserPinned -> "Matches a topic you pinned: ${best.topic}"
            best != null && best.weight >= 0.5 -> "Matches your interest in ${best.topic}"
            best != null -> "Touches ${best.topic}, which you are still building interest in"
            topics.isNotEmpty() -> "New topic for you: ${topics.first()}"
            else -> "Recently saved"
        }
        Recommendation(r, topics, 0.6 * match + 0.4 * recency, reason)
    }.sortedByDescending { it.score }

    val picked = mutableListOf<Recommendation>()
    for (c in scored) { if (picked.size == max) break; val k = c.topics.firstOrNull(); if (k == null || picked.none { it.topics.firstOrNull() == k }) picked += c }
    for (c in scored) { if (picked.size == max) break; if (c !in picked) picked += c } // not enough variety: relax
    return picked.sortedByDescending { it.score }
}

/** Records an item's topics as weak evidence of interest after it is analysed. */
suspend fun recordTopicEvidence(ctx: Context, topics: List<String>) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    db.withTransaction {
        for (t in topics.map(::normalizeTopic).filter { it.isNotEmpty() }.distinct()) {
            val cur = db.interests().get(t)
            db.interests().upsert(if (cur == null) newInterest(t, now) else bumpEvidence(cur, now))
        }
    }
}

/** Applies explicit feedback to the item and to each of its topics in one transaction. */
suspend fun giveFeedback(ctx: Context, r: ResourceEntity, kind: String) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    db.withTransaction {
        for (t in topicsOf(r)) {
            val cur = db.interests().get(t) ?: newInterest(t, now, UNKNOWN_TOPIC_PRIOR)
            db.interests().upsert(applyFeedback(cur, kind, now))
        }
        db.resources().update(r.copy(
            feedback = kind, updatedAt = now,
            isDismissed = r.isDismissed || kind == "not_relevant" || kind == "known",
            snoozedUntil = if (kind == "later") now + SNOOZE_MS else r.snoozedUntil))
    }
}

/** Puts a handled item back on Today. shortcut: topic weights already adjusted by the feedback are not rolled back. */
suspend fun undoFeedback(ctx: Context, r: ResourceEntity) {
    AppDatabase.get(ctx).resources().update(r.copy(feedback = null, isDismissed = false, snoozedUntil = null, updatedAt = System.currentTimeMillis()))
}
