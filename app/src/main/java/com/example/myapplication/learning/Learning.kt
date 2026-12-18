package com.example.myapplication.learning

import android.content.Context
import androidx.room.withTransaction
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.LearningTaskEntity
import com.example.myapplication.data.ResourceEntity
import com.example.myapplication.recommendations.applyFeedback
import com.example.myapplication.recommendations.newInterest
import com.example.myapplication.recommendations.topicsOf
import java.util.UUID

fun taskTitleFor(r: ResourceEntity): String {
    val verb = when (r.contentType) { "video_link" -> "Watch"; "podcast_link" -> "Listen to"; "article" -> "Read"; else -> "Review" }
    return "$verb: ${r.title ?: r.canonicalUrl ?: r.originalShareText.take(60)}".take(200)
}

fun newTask(r: ResourceEntity, now: Long, id: String = UUID.randomUUID().toString()) = LearningTaskEntity(
    id = id, resourceId = r.id, title = taskTitleFor(r), resourceUrl = r.canonicalUrl, status = "planned",
    consumed = false, understood = false, applied = false, takeaway = null, applyNote = null, createdAt = now, updatedAt = now, completedAt = null)

class Reflection(val consumed: Boolean, val understood: Boolean, val applied: Boolean, val takeaway: String?, val applyNote: String?)

/**
 * Applies the user's reflection. The stages nest: applied implies understood implies consumed. A task is completed once it is
 * consumed; clearing everything reopens it. completedAt is kept from the first completion so re-reflecting does not move it.
 */
fun reflect(t: LearningTaskEntity, rf: Reflection, now: Long): LearningTaskEntity {
    val applied = rf.applied
    val understood = rf.understood || applied
    val consumed = rf.consumed || understood
    return t.copy(
        consumed = consumed, understood = understood, applied = applied,
        takeaway = rf.takeaway?.trim()?.take(600)?.ifEmpty { null },
        applyNote = if (applied) rf.applyNote?.trim()?.take(600)?.ifEmpty { null } else null,
        status = when { consumed -> "completed"; t.status == "completed" -> "in_progress"; else -> t.status },
        completedAt = if (consumed) (t.completedAt ?: now) else null,
        updatedAt = now)
}

/** Creates a task from a saved item (once at a time) and takes the item off Today. Never automatic. */
suspend fun planTask(ctx: Context, r: ResourceEntity) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    db.withTransaction {
        if (db.learning().activeCountFor(r.id) > 0) return@withTransaction
        db.learning().insert(newTask(r, now))
        db.resources().update(r.copy(feedback = "planned", updatedAt = now))
    }
}

/** Saves a reflection. Applying something is the strongest signal of interest, so its topics get one explicit "more" nudge. */
suspend fun saveReflection(ctx: Context, t: LearningTaskEntity, rf: Reflection) {
    val db = AppDatabase.get(ctx); val now = System.currentTimeMillis()
    val updated = reflect(t, rf, now)
    db.withTransaction {
        db.learning().update(updated)
        if (!t.applied && updated.applied && t.resourceId != null) {
            val topics = db.resources().get(t.resourceId)?.let { topicsOf(it) } ?: emptyList()
            for (topic in topics) db.interests().upsert(applyFeedback(db.interests().get(topic) ?: newInterest(topic, now, 0.3), "more", now))
        }
    }
}

/** The task a learning reminder is about. A saved item that was never planned gets a task, because starting or finishing it is the user planning it. */
suspend fun taskForReminder(ctx: Context, taskId: String?, resourceId: String?, create: Boolean): LearningTaskEntity? {
    val db = AppDatabase.get(ctx)
    if (taskId != null) return db.learning().get(taskId)
    val rid = resourceId ?: return null
    return db.learning().latestFor(rid) ?: if (create) db.resources().get(rid)?.let { planTask(ctx, it); db.learning().latestFor(rid) } else null
}

suspend fun startTask(ctx: Context, t: LearningTaskEntity) {
    if (t.status == "planned") AppDatabase.get(ctx).learning().update(t.copy(status = "in_progress", updatedAt = System.currentTimeMillis()))
}
