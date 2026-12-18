package com.example.myapplication.events

import android.content.Context
import androidx.room.withTransaction
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EventEntity
import com.example.myapplication.data.LearningTaskEntity
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.recommendations.applyFeedback
import com.example.myapplication.recommendations.newInterest
import com.example.myapplication.recommendations.topicsOf
import java.util.UUID
import kotlin.math.abs

// ---------------------------------------------------------------- lifecycle

enum class Stage(val label: String) { Discovered("Discovered"), Saved("Saved"), Recommended("Recommended"), Interested("Interested"), Registered("Registered"), Attended("Attended"), Reflected("Reflected") }

/**
 * Discovered -> Saved -> Recommended -> Interested -> Registered -> Attended -> Reflected. Saved, Interested, Registered and Attended exist
 * only because the user said so; Recommended is derived from whether the engine is offering the event right now; Reflected from a saved reflection.
 */
fun eventStage(e: EventEntity, recommendedNow: Boolean): Stage = when {
    e.reflectedAt != null -> Stage.Reflected
    e.attendance == "attended" -> Stage.Attended
    e.attendance == "registered" -> Stage.Registered
    e.attendance == "interested" -> Stage.Interested
    e.attendance == "saved" -> Stage.Saved
    recommendedNow -> Stage.Recommended
    else -> Stage.Discovered
}

/** Re-analysis rebuilds an event from its text; everything the user did must survive it. */
fun EventEntity.keepingUserState(prev: EventEntity?): EventEntity = if (prev == null) this else copy(
    attendance = prev.attendance, reflLearned = prev.reflLearned, reflTakeaways = prev.reflTakeaways, reflApply = prev.reflApply, reflNext = prev.reflNext, reflectedAt = prev.reflectedAt, focusDay = prev.focusDay, focusWeek = prev.focusWeek)

// ---------------------------------------------------------------- library <-> event matching

fun eventText(r: ResourceEntity, e: EventEntity): String = norm(listOfNotNull(e.name, e.kind.replace('_', ' '), e.description, r.title, topicsOf(r).joinToString(" ")).joinToString(" "))

/** Topics of one side that the other side shares: an identical topic, or a topic phrase that appears in the other's text. */
fun sharedTopics(topicsA: List<String>, textB: String, topicsB: List<String>): List<String> =
    topicsA.filter { t -> t.length >= 2 && (t in topicsB || norm(t) in textB) }.distinct()

class Related(val resource: ResourceEntity, val reason: String)

/** Saved learning items worth reading before an event: ranked by shared topics, then most recently saved. */
fun prepResources(r: ResourceEntity, e: EventEntity, library: List<ResourceEntity>, max: Int = 3): List<Related> {
    val text = eventText(r, e); val topics = topicsOf(r)
    return library.filter { it.id != r.id && !it.isDismissed }.mapNotNull { lib -> sharedTopics(topicsOf(lib), text, topics).takeIf { it.isNotEmpty() }?.let { lib to it } }
        .sortedWith(compareByDescending<Pair<ResourceEntity, List<String>>> { it.second.size }.thenByDescending { it.first.createdAt })
        .take(max).map { (lib, t) -> Related(lib, "Shares ${t.first()} with this event") }
}

class RelatedEvent(val resource: ResourceEntity, val event: EventEntity, val reason: String)

/** Upcoming, actionable events that overlap a saved item's topics. Used on a learning item's page. */
fun relatedEvents(item: ResourceEntity, rows: List<Pair<ResourceEntity, EventEntity>>, now: Long, max: Int = 2): List<RelatedEvent> {
    val topics = topicsOf(item)
    if (topics.isEmpty()) return emptyList()
    return rows.filter { (r, e) -> r.id != item.id && !r.isDismissed && isActionable(eventStatus(e, now)) && e.attendance !in setOf("attended", "not_attending") }
        .mapNotNull { (r, e) -> sharedTopics(topics, eventText(r, e), topicsOf(r)).takeIf { it.isNotEmpty() }?.let { Triple(r, e, it) } }
        .sortedWith(compareByDescending<Triple<ResourceEntity, EventEntity, List<String>>> { it.third.size }.thenBy { it.second.startDate ?: "9999" })
        .take(max).map { (r, e, t) -> RelatedEvent(r, e, "Matches the ${t.first()} item you saved") }
}

// ---------------------------------------------------------------- duplicates and clashes

private fun urlKey(u: String?): String? = u?.lowercase()?.substringAfter("://")?.removePrefix("www.")?.substringBefore('?')?.substringBefore('#')?.trimEnd('/')?.takeIf { it.contains('/') }

/** Several keys per event, so the same event shared once as text and once as a link can still be recognised. Never empty. */
fun duplicateKeys(e: EventEntity): Set<String> = buildSet {
    urlKey(e.registrationUrl)?.let { add("u:$it") }
    urlKey(e.sourceUrl)?.let { add("u:$it") }
    val name = e.name?.let { norm(it).trim() }?.takeIf { it.length >= 6 }
    if (name != null && e.startDate != null) add("n:$name|${e.startDate}")
    if (isEmpty()) add("id:${e.resourceId}")
}

fun duplicatesOf(e: EventEntity, others: List<EventEntity>): List<EventEntity> {
    val mine = duplicateKeys(e)
    return others.filter { it.resourceId != e.resourceId && duplicateKeys(it).any { k -> k in mine } }
}

private fun minutes(t: String): Int? = t.split(':').takeIf { it.size == 2 }?.let { (h, m) -> (h.toIntOrNull() ?: return null) * 60 + (m.toIntOrNull() ?: return null) }
private const val ASSUMED_DURATION_MIN = 120 // no end time is stored for most events; two starts closer than this are treated as clashing

/** Null when the two events do not overlap; otherwise a short human description. */
fun overlapKind(a: EventEntity, b: EventEntity): String? {
    val sa = a.startDate ?: return null; val sb = b.startDate ?: return null
    val ea = a.endDate ?: sa; val eb = b.endDate ?: sb
    if (sa > eb || sb > ea) return null
    if (sa == ea && sb == eb) { // both single-day, same day
        val ta = a.startTime?.let(::minutes); val tb = b.startTime?.let(::minutes)
        return if (ta != null && tb != null) (if (abs(ta - tb) < ASSUMED_DURATION_MIN) "overlaps in time" else null) else "same day"
    }
    return "overlapping dates"
}

// ---------------------------------------------------------------- reflection

class EventReflection(val learned: String?, val takeaways: String?, val apply: String?, val next: String?)

private fun clean(s: String?) = s?.trim()?.take(600)?.ifEmpty { null }

/**
 * Saves what the user learned. Only meaningful after they confirmed attending. The first time they write down something they will apply,
 * the event's topics get one explicit "more" nudge, the same signal a completed learning task gives. Blank reflections are ignored.
 */
suspend fun reflectOnEvent(ctx: Context, r: ResourceEntity, e: EventEntity, rf: EventReflection) {
    val l = clean(rf.learned); val t = clean(rf.takeaways); val a = clean(rf.apply); val n = clean(rf.next)
    if (l == null && t == null && a == null && n == null) return
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    db.withTransaction {
        db.events().upsert(e.copy(reflLearned = l, reflTakeaways = t, reflApply = a, reflNext = n, reflectedAt = e.reflectedAt ?: now))
        if (e.reflApply == null && a != null) for (topic in topicsOf(r)) db.interests().upsert(applyFeedback(db.interests().get(topic) ?: newInterest(topic, now, 0.3), "more", now))
    }
}

/** Turns "what to explore next" into a learning task. Explicit button only, never automatic. */
suspend fun planExploreNext(ctx: Context, text: String) {
    val now = System.currentTimeMillis()
    AppDatabase.get(ctx).learning().insert(LearningTaskEntity(UUID.randomUUID().toString(), null, "Explore: ${text.trim().take(180)}", null, "planned", false, false, false, null, null, now, now, null))
}

/** User-chosen intent or confirmation. Never called from detection, extraction or a link tap. */
suspend fun setIntent(ctx: Context, e: EventEntity, attendance: String?) {
    AppDatabase.get(ctx).events().upsert(e.copy(attendance = attendance))
    com.example.myapplication.reminders.reconcileReminders(ctx)
}

fun recContext(items: List<ResourceEntity>, events: List<EventEntity>, activeTasks: Int, homeCity: String?): RecContext {
    val ids = events.map { it.resourceId }.toSet()
    return RecContext(items.filter { it.id !in ids && !it.isDismissed && it.processingStatus == "complete" }, activeTasks, homeCity, events.filter { it.attendance == "registered" })
}

fun homeCity(ctx: Context): String? = ctx.getSharedPreferences("app", Context.MODE_PRIVATE).getString("home_city", null)?.takeIf { it.isNotBlank() }
fun setHomeCity(ctx: Context, v: String) { ctx.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putString("home_city", v.trim()).apply() }
