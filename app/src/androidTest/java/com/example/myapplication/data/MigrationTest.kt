package com.example.myapplication.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    // Add an N -> N+1 test with each new migration. Needs app/schemas/<N>.json, which the build exports.
    @Test fun migrates11To12KeepingResources() {
        helper.createDatabase("migration-test", 11).apply {
            execSQL("INSERT INTO resources (id, originalShareText, contentType, processingStatus, createdAt, updatedAt, isArchived, isDismissed, enrichmentStatus, enrichmentAttempts, analysisAttempts) " +
                "VALUES ('r1', 'hello', 'message', 'pending', 1, 1, 0, 0, 'skipped', 0, 0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test", 12, true, MIGRATION_11_12)
        db.query("SELECT COUNT(*) FROM resources").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM todos").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test fun migrates12To13WithEmptyWorkoutTables() {
        helper.createDatabase("migration-test-2", 12).close()
        val db = helper.runMigrationsAndValidate("migration-test-2", 13, true, MIGRATION_12_13)
        db.query("SELECT COUNT(*) FROM workout_slots").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM workout_sessions").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test fun migrates14To15KeepingTodosWithNoMoods() {
        helper.createDatabase("migration-test-4", 14).apply {
            execSQL("INSERT INTO todos (id, title, dueHasTime, priority, onToday, createdAt, updatedAt) VALUES ('t1', 'hello', 0, 0, 0, 1, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-4", 15, true, MIGRATION_14_15)
        db.query("SELECT COUNT(*) FROM todos").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM mood_entries").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test fun migrates13To14KeepingEventsWithNoPins() {
        helper.createDatabase("migration-test-3", 13).apply {
            execSQL("INSERT INTO resources (id, originalShareText, contentType, processingStatus, createdAt, updatedAt, isArchived, isDismissed, enrichmentStatus, enrichmentAttempts, analysisAttempts) " +
                "VALUES ('r1', 'hello', 'message', 'pending', 1, 1, 0, 0, 'skipped', 0, 0)")
            execSQL("INSERT INTO events (resourceId, kind, missingJson, confidence, detectedAt, userSet) VALUES ('r1','webinar','[]','low',1,0)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-3", 14, true, MIGRATION_13_14)
        db.query("SELECT kind, focusDay, focusWeek FROM events").use { it.moveToFirst(); assertEquals("webinar", it.getString(0)); assertEquals(true, it.isNull(1) && it.isNull(2)) }
    }

    @Test fun migrates15To16KeepingReminders() {
        helper.createDatabase("migration-test-5", 15).apply {
            execSQL("INSERT INTO reminders (id, kind, title, fireAt, enabled, createdAt) VALUES ('todo:1', 'todo', 'hello', 5, 1, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-5", 16, true, MIGRATION_15_16)
        db.query("SELECT fireAt FROM reminders").use { it.moveToFirst(); assertEquals(5, it.getInt(0)) }
        db.query("SELECT COUNT(*) FROM reminder_log").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test fun migrates16To17KeepingWorkoutsUnrated() {
        helper.createDatabase("migration-test-6", 16).apply {
            execSQL("INSERT INTO workout_sessions (id, date, status, loggedAt) VALUES ('w1', '2026-12-15', 'done', 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-6", 17, true, MIGRATION_16_17)
        db.query("SELECT status, enjoyment FROM workout_sessions").use { it.moveToFirst(); assertEquals("done", it.getString(0)); assertEquals(true, it.isNull(1)) }
        listOf("time_blocks", "activity_sessions", "daily_reflections", "routines", "routine_experiments", "weekly_insights").forEach { t ->
            db.query("SELECT COUNT(*) FROM $t").use { it.moveToFirst(); assertEquals(t, 0, it.getInt(0)) }
        }
    }

    @Test fun migrates17To18KeepingPlansAndSessions() {
        helper.createDatabase("migration-test-7", 17).apply {
            execSQL("INSERT INTO time_blocks (id, date, startMin, endMin, title, category, createdAt, updatedAt) VALUES ('b', '2026-12-15', 540, 600, 'Write', 'focus', 1, 1)")
            execSQL("INSERT INTO activity_sessions (id, blockId, startAt, endAt, pausedMs, title, category, createdAt, updatedAt) VALUES ('s', 'b', 1, 2, 0, 'Write', 'focus', 1, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-7", 18, true, MIGRATION_17_18)
        db.query("SELECT skipped FROM time_blocks").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        db.query("SELECT pauses, blockId FROM activity_sessions").use { it.moveToFirst(); assertEquals("", it.getString(0)); assertEquals("b", it.getString(1)) }
    }

    @Test fun migrates18To19KeepingOldRatingsAsPresence() {
        helper.createDatabase("migration-test-8", 18).apply {
            execSQL("INSERT INTO activity_sessions (id, startAt, endAt, pausedMs, title, category, createdAt, updatedAt, enjoyment, focus) VALUES ('s', 1, 2, 0, 'Write', 'focus', 1, 1, 4, 3)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-8", 19, true, MIGRATION_18_19)
        db.query("SELECT focus, enjoyment, clarity, fulfilment FROM activity_sessions").use {
            it.moveToFirst(); assertEquals(3, it.getInt(0)); assertEquals(4, it.getInt(1)); assertEquals(true, it.isNull(2)); assertEquals(true, it.isNull(3))
        }
    }

    @Test fun migrates20To21KeepingTheAccountAndReadingAgain() {
        helper.createDatabase("migration-test-10", 20).apply {
            execSQL("INSERT INTO emails (messageId, uid, sender, subject, receivedAt) VALUES ('m1', 7, 's', 'x', 1)")
            execSQL("INSERT INTO email_account (address, secret, uidValidity, lastUid, lastSyncAt) VALUES ('a', 's', 5, 7, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-10", 21, true, MIGRATION_20_21)
        db.query("SELECT COUNT(*) FROM emails").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
        db.query("SELECT secret, uidValidity FROM email_account").use { it.moveToFirst(); assertEquals("s", it.getString(0)); assertEquals(0, it.getInt(1)) }
    }

    @Test fun migrates21To22KeepingEmailsAndReadingAgain() {
        helper.createDatabase("migration-test-11", 21).apply {
            execSQL("INSERT INTO emails (messageId, uid, sender, subject, receivedAt, kind, handled) VALUES ('m1', 7, 's', 'x', 1, 'job', 1)")
            execSQL("INSERT INTO email_account (address, secret, uidValidity, lastUid, lastSyncAt) VALUES ('a', 's', 5, 7, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-11", 22, true, MIGRATION_21_22)
        db.query("SELECT handled, place FROM emails").use { it.moveToFirst(); assertEquals(1, it.getInt(0)); assertEquals(true, it.isNull(1)) }
        db.query("SELECT secret, uidValidity FROM email_account").use { it.moveToFirst(); assertEquals("s", it.getString(0)); assertEquals(0, it.getInt(1)) }
    }

    @Test fun migrates22To23KeepingEmailsWhereTheyAreAndReadingAgain() {
        helper.createDatabase("migration-test-12", 22).apply {
            execSQL("INSERT INTO emails (messageId, uid, sender, subject, receivedAt, kind, handled, amount) VALUES ('m1', 7, 's', 'x', 1, 'bill', 1, 'a')")
            execSQL("INSERT INTO email_account (address, secret, uidValidity, lastUid, lastSyncAt) VALUES ('a', 's', 5, 7, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-12", 23, true, MIGRATION_22_23)
        db.query("SELECT kind, handled, amount, status, moved FROM emails").use { it.moveToFirst(); assertEquals("bill", it.getString(0)); assertEquals(1, it.getInt(1)); assertEquals("a", it.getString(2)); assertEquals(true, it.isNull(3)); assertEquals(0, it.getInt(4)) }
        db.query("SELECT secret, uidValidity FROM email_account").use { it.moveToFirst(); assertEquals("s", it.getString(0)); assertEquals(0, it.getInt(1)) }
    }

    @Test fun migrates19To20KeepingTodosWithNoGmail() {
        helper.createDatabase("migration-test-9", 19).apply {
            execSQL("INSERT INTO todos (id, title, dueHasTime, priority, onToday, createdAt, updatedAt) VALUES ('t1', 'hello', 0, 0, 0, 1, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test-9", 20, true, MIGRATION_19_20)
        listOf("todos" to 1, "email_account" to 0, "emails" to 0).forEach { (t, n) -> db.query("SELECT COUNT(*) FROM $t").use { it.moveToFirst(); assertEquals(t, n, it.getInt(0)) } }
    }
}
