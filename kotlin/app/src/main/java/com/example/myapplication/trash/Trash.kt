package com.example.myapplication.trash

import android.content.Context
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.reminders.cancelRemindersFor
import com.example.myapplication.reminders.reconcileReminders

const val TRASH_DAYS = 30
private const val DAY_MS = 24L * 60 * 60 * 1000

fun daysLeftInTrash(deletedAt: Long, now: Long): Int = (TRASH_DAYS - (now - deletedAt) / DAY_MS).toInt().coerceIn(0, TRASH_DAYS)

/** Hides the items everywhere and pauses their reminders; nothing is destroyed, so Undo/Restore is exact. */
suspend fun moveToTrash(ctx: Context, ids: Collection<String>) {
    if (ids.isEmpty()) return
    AppDatabase.get(ctx).resources().trash(ids.toList(), System.currentTimeMillis()); reconcileReminders(ctx)
}

suspend fun restoreFromTrash(ctx: Context, ids: Collection<String>) {
    if (ids.isEmpty()) return
    AppDatabase.get(ctx).resources().restore(ids.toList()); reconcileReminders(ctx)
}

/** The only permanent delete. Queued reminder work is cancelled first because the rows cascade away. */
suspend fun deleteForever(ctx: Context, ids: Collection<String>) {
    val dao = AppDatabase.get(ctx).resources()
    ids.forEach { cancelRemindersFor(ctx, it) }
    ids.chunked(500).forEach { dao.deleteAll(it) }
}

suspend fun emptyTrash(ctx: Context) = deleteForever(ctx, AppDatabase.get(ctx).resources().trashedIds())

suspend fun purgeExpiredTrash(ctx: Context, now: Long = System.currentTimeMillis()) =
    deleteForever(ctx, AppDatabase.get(ctx).resources().trashedBefore(now - TRASH_DAYS * DAY_MS))
