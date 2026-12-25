package com.example.myapplication.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

// Phase 2 subset of the plan's ResourceEntity; later phases add columns via migrations.
@Entity(tableName = "resources")
data class ResourceEntity(
    @PrimaryKey val id: String,
    val originalShareText: String,
    val canonicalUrl: String?,
    val title: String?,
    val contentType: String, // article, video_link, podcast_link, message
    val sourceApp: String?,
    val processingStatus: String, // pending, enriching, analysing, complete, failed, skipped
    val createdAt: Long,
    val updatedAt: Long,
    val isArchived: Boolean = false,
    val isDismissed: Boolean = false,
    val description: String? = null,
    val publisher: String? = null,
    val thumbnailUrl: String? = null,
    // pending, done, incomplete, failed, skipped (no URL)
    @ColumnInfo(defaultValue = "'skipped'") val enrichmentStatus: String = "skipped",
    @ColumnInfo(defaultValue = "0") val enrichmentAttempts: Int = 0,
    val aiSummary: String? = null,
    val topicsJson: String? = null, // JSON array of strings
    val keyPointsJson: String? = null, // JSON array of strings
    val analysisBasis: String? = null, // shared_text, metadata_only
    @ColumnInfo(defaultValue = "0") val analysisAttempts: Int = 0,
    val feedback: String? = null, // more, less, not_relevant, known, later
    val snoozedUntil: Long? = null,
    val deletedAt: Long? = null, // non-null = in Trash (hidden everywhere, restorable); purged after TRASH_DAYS
)

/** One learned or user-set topic. Weight is bounded 0..1; explicit feedback moves it gradually. */
@Entity(tableName = "interests")
data class InterestEntity(
    @PrimaryKey val topic: String, // normalised: trimmed, lowercase
    val weight: Double,
    val evidenceCount: Int,
    val positiveFeedbackCount: Int,
    val negativeFeedbackCount: Int,
    val lastUpdatedAt: Long,
    val isUserPinned: Boolean,
    val isUserMuted: Boolean,
)

/** One local chat thread. sourcesJson snapshots the titles/links an answer drew on, so it survives deleting the item. */
@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // user, assistant, mail (an answer from email, its text encrypted)
    val text: String,
    val sourcesJson: String?,
    val createdAt: Long,
)

/**
 * Structured event details for a resource that was detected as an event. One row per resource; deleting the resource deletes it.
 * Every detail is nullable: null means the announcement did not say, never "assumed". Dates are ISO yyyy-MM-dd, times HH:mm.
 */
@Entity(tableName = "events", foreignKeys = [ForeignKey(entity = ResourceEntity::class, parentColumns = ["id"], childColumns = ["resourceId"], onDelete = ForeignKey.CASCADE)])
data class EventEntity(
    @PrimaryKey val resourceId: String,
    val kind: String, // hackathon, webinar, workshop, conference, meetup, course, lecture, other_event
    val name: String?,
    val description: String?,
    val organiser: String?,
    val speakersJson: String?,
    val startDate: String?,
    val endDate: String?,
    val startTime: String?,
    val endTime: String?,
    val timeZone: String?,
    val venue: String?,
    val city: String?,
    val format: String?, // online, offline, hybrid
    val registrationUrl: String?,
    val registrationDeadline: String?,
    val ticketPrice: String?,
    val audience: String?,
    val sourceUrl: String?,
    val confidence: String, // low, medium, high
    val missingJson: String,
    val statusFlag: String?, // cancelled, closed, tentative, or null
    val detectedAt: Long,
    @ColumnInfo(defaultValue = "0") val userSet: Boolean = false, // type chosen by the user: never overwritten by re-analysis or rescans
    val attendance: String? = null, // saved, interested, registered, attended, not_attending: only ever set by the user
    val reflLearned: String? = null,
    val reflTakeaways: String? = null,
    val reflApply: String? = null,
    val reflNext: String? = null,
    val reflectedAt: Long? = null,
    val focusDay: String? = null, // ISO date this event is pinned to Today for; stops counting the next day
    val focusWeek: String? = null, // ISO Monday of the week it is pinned to; stops counting the next week
)

/**
 * A local reminder. Offset-based event reminders keep their offset and have fireAt recomputed from the event, so date edits move them;
 * others keep a fixed fireAt. firedAt is set exactly once when the reminder is delivered or consumed as missed (that is the de-duplication).
 * A workout or check-in row with firedAt set and enabled false was never shown (or was skipped), so it does not count as ignored.
 * resourceId cascades; taskId has no FK because a learning task deliberately outlives the saved item.
 */
@Entity(tableName = "reminders", indices = [Index("resourceId")],
    foreignKeys = [ForeignKey(entity = ResourceEntity::class, parentColumns = ["id"], childColumns = ["resourceId"], onDelete = ForeignKey.CASCADE)])
data class ReminderEntity(
    @PrimaryKey val id: String,
    val resourceId: String?,
    val taskId: String?,
    val kind: String, // event_start, event_registration, learning, follow_up, todo, workout, checkin
    val title: String,
    val offsetMinutes: Int?,
    val fireAt: Long,
    val enabled: Boolean,
    val firedAt: Long?,
    val createdAt: Long,
)

/**
 * What happened to a reminder, newest last: scheduled, delivered, dismissed, acted, missed (too late to be useful) or blocked (notifications off).
 * No FK: the history outlives the reminder. Only for the diagnostics screen: the reminders row stays the one source of truth. Trimmed after 30 days.
 */
@Entity(tableName = "reminder_log", indices = [Index("reminderId"), Index("at")])
data class ReminderLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val reminderId: String,
    val kind: String,
    val title: String,
    val state: String,
    val dueAt: Long,
    val at: Long,
    val detail: String?,
)

@Dao
interface ReminderDao {
    @Insert suspend fun log(l: ReminderLogEntity)
    @Query("SELECT * FROM reminder_log ORDER BY id DESC LIMIT 100") fun observeLog(): Flow<List<ReminderLogEntity>>
    @Query("SELECT COUNT(*) FROM reminder_log WHERE reminderId = :id AND state = :state AND dueAt = :dueAt") suspend fun logged(id: String, state: String, dueAt: Long): Int
    @Query("DELETE FROM reminder_log WHERE at < :before") suspend fun trimLog(before: Long)
    @Query("SELECT MAX(at) FROM reminder_log WHERE kind = :kind AND state = :state") suspend fun lastLogAt(kind: String, state: String): Long?
    @Query("SELECT * FROM reminder_log WHERE state = :state AND at > :after ORDER BY at") suspend fun logSince(state: String, after: Long): List<ReminderLogEntity>
    @Query("SELECT * FROM reminders ORDER BY (firedAt IS NOT NULL), fireAt") fun observeAll(): Flow<List<ReminderEntity>>
    @Query("SELECT * FROM reminders WHERE id = :id") suspend fun get(id: String): ReminderEntity?
    @Query("SELECT * FROM reminders WHERE enabled = 1 AND firedAt IS NULL") suspend fun active(): List<ReminderEntity>
    @Query("SELECT * FROM reminders WHERE kind = :kind") suspend fun byKind(kind: String): List<ReminderEntity>
    @Query("SELECT id FROM reminders WHERE resourceId = :rid") suspend fun idsFor(rid: String): List<String>
    @Query("SELECT id FROM reminders WHERE enabled = 0 OR firedAt IS NOT NULL") suspend fun inactiveIds(): List<String>
    /** Atomic claim: only one caller can ever win, so a replayed worker cannot notify twice. */
    @Query("UPDATE reminders SET firedAt = :now WHERE id = :id AND firedAt IS NULL AND enabled = 1") suspend fun claim(id: String, now: Long): Int
    /** Delivered but never seen (notifications blocked, too late) or skipped on purpose: not a reminder the user ignored. */
    @Query("UPDATE reminders SET enabled = 0 WHERE id = :id") suspend fun markNotIgnored(id: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(r: ReminderEntity)
    @Query("DELETE FROM reminders WHERE id = :id") suspend fun delete(id: String)
}

@Dao
interface EventDao {
    // kind "not_event" is the user saying "this is not an event": kept as a row so rescans do not resurrect it, hidden everywhere else.
    @Query("SELECT * FROM events WHERE kind != 'not_event'") fun observeAll(): Flow<List<EventEntity>>
    // Online events legitimately have no venue or city, so only offline/unknown-format ones count as missing those.
    @Query("SELECT * FROM events WHERE kind != 'not_event' AND (name IS NULL OR organiser IS NULL OR (format IS NOT 'online' AND (venue IS NULL OR city IS NULL)))")
    suspend fun needingDetails(): List<EventEntity>
    @Query("SELECT * FROM events WHERE resourceId = :id") suspend fun get(id: String): EventEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(e: EventEntity)
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY id") fun observeAll(): Flow<List<ChatMessageEntity>>
    @Insert suspend fun insert(m: ChatMessageEntity)
    @Query("DELETE FROM chat_messages") suspend fun clear()
    @Query("DELETE FROM chat_messages WHERE role = 'mail'") suspend fun clearMail()
}

/**
 * A learning action the user chose to plan. Deliberately three separate facts, not one "done" flag:
 * consumed (read/watched/listened) -> understood (could explain it) -> applied (used it). Each implies the one before.
 * No FK on resourceId: the title and link are snapshotted so the task survives deleting the saved item.
 */
@Entity(tableName = "learning_tasks")
data class LearningTaskEntity(
    @PrimaryKey val id: String,
    val resourceId: String?,
    val title: String,
    val resourceUrl: String?,
    val status: String, // planned, in_progress, completed
    val consumed: Boolean,
    val understood: Boolean,
    val applied: Boolean,
    val takeaway: String?,
    val applyNote: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val completedAt: Long?,
)

@Dao
interface LearningDao {
    @Query("SELECT * FROM learning_tasks ORDER BY CASE status WHEN 'in_progress' THEN 0 WHEN 'planned' THEN 1 ELSE 2 END, updatedAt DESC")
    fun observeAll(): Flow<List<LearningTaskEntity>>

    @Insert suspend fun insert(t: LearningTaskEntity)
    @Update suspend fun update(t: LearningTaskEntity)
    @Query("SELECT * FROM learning_tasks WHERE id = :id") suspend fun get(id: String): LearningTaskEntity?
    @Query("SELECT * FROM learning_tasks WHERE resourceId = :rid ORDER BY createdAt DESC LIMIT 1") suspend fun latestFor(rid: String): LearningTaskEntity?
    @Query("DELETE FROM learning_tasks WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT COUNT(*) FROM learning_tasks WHERE resourceId = :rid AND status IN ('planned', 'in_progress')")
    suspend fun activeCountFor(rid: String): Int
}

@Dao
interface InterestDao {
    @Query("SELECT * FROM interests ORDER BY isUserPinned DESC, weight DESC, topic")
    fun observeAll(): Flow<List<InterestEntity>>

    @Query("SELECT * FROM interests WHERE topic = :topic") suspend fun get(topic: String): InterestEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(i: InterestEntity)

    @Query("DELETE FROM interests WHERE topic = :topic") suspend fun delete(topic: String)
}

@Dao
interface ResourceDao {
    @Insert suspend fun insert(r: ResourceEntity)

    @Query("SELECT * FROM resources WHERE isArchived = 0 AND deletedAt IS NULL ORDER BY createdAt DESC")
    fun observeInbox(): Flow<List<ResourceEntity>>

    @Query("SELECT * FROM resources WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC") fun observeTrash(): Flow<List<ResourceEntity>>
    @Query("UPDATE resources SET deletedAt = :now WHERE id IN (:ids)") suspend fun trash(ids: List<String>, now: Long)
    @Query("UPDATE resources SET deletedAt = NULL WHERE id IN (:ids)") suspend fun restore(ids: List<String>)
    @Query("DELETE FROM resources WHERE id IN (:ids)") suspend fun deleteAll(ids: List<String>)
    @Query("SELECT id FROM resources WHERE deletedAt IS NOT NULL AND deletedAt < :before") suspend fun trashedBefore(before: Long): List<String>
    @Query("SELECT id FROM resources WHERE deletedAt IS NOT NULL") suspend fun trashedIds(): List<String>
    @Query("SELECT deletedAt FROM resources WHERE id = :id") suspend fun deletedAt(id: String): Long?

    @Update suspend fun update(r: ResourceEntity)

    @Query("SELECT * FROM resources WHERE enrichmentStatus = 'pending' ORDER BY createdAt LIMIT :n")
    suspend fun pendingEnrichment(n: Int): List<ResourceEntity>

    // Analysis waits for the enrichment stage to finish (done/incomplete/failed/skipped) so it can use page metadata.
    @Query("SELECT * FROM resources WHERE processingStatus = 'pending' AND enrichmentStatus != 'pending' ORDER BY createdAt LIMIT 1")
    suspend fun nextToAnalyse(): ResourceEntity?

    @Query("SELECT COUNT(*) FROM resources WHERE processingStatus = 'pending' AND enrichmentStatus != 'pending'")
    suspend fun countToAnalyse(): Int

    @Query("SELECT * FROM resources WHERE id = :id") suspend fun get(id: String): ResourceEntity?

    @Query("SELECT * FROM resources WHERE isArchived = 0 AND deletedAt IS NULL") suspend fun allForSearch(): List<ResourceEntity>

    @Query("SELECT COUNT(*) FROM resources WHERE enrichmentStatus = 'pending'") suspend fun countPendingEnrichment(): Int

    @Query("SELECT * FROM resources WHERE id NOT IN (SELECT resourceId FROM events)") suspend fun withoutEvent(): List<ResourceEntity>

    @Query("DELETE FROM resources WHERE id = :id") suspend fun delete(id: String)
}

/**
 * A general to-do. completedAt null = pending; clearing it is "undo". dueAt is local epoch millis; when dueHasTime is false it is local
 * midnight of the due day and its reminder anchors at 09:00. priority: 0 none, 1 low, 2 medium, 3 high. Its reminder (if any) is a
 * reminders row with kind "todo" and taskId = id.
 */
@Entity(tableName = "todos")
data class TodoEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String?,
    val dueAt: Long?,
    val dueHasTime: Boolean,
    val priority: Int,
    val completedAt: Long?,
    val onToday: Boolean, // pinned to the Today dashboard regardless of due date
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface TodoDao {
    @Query("SELECT * FROM todos") fun observeAll(): Flow<List<TodoEntity>>
    @Query("SELECT * FROM todos") suspend fun all(): List<TodoEntity>
    @Query("SELECT * FROM todos WHERE id = :id") suspend fun get(id: String): TodoEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(t: TodoEntity)
    @Query("DELETE FROM todos WHERE id = :id") suspend fun delete(id: String)
}

/** One scheduled workout weekday (ISO: 1 = Monday .. 7 = Sunday) and the time the user wants the reminder, in minutes after local midnight. A row exists = scheduled. */
@Entity(tableName = "workout_slots")
data class WorkoutSlotEntity(@PrimaryKey val dayOfWeek: Int, val minutes: Int)

/**
 * What actually happened. date is ISO yyyy-MM-dd; status "done", "partial" or "skipped". timeMinutes is the time of day the user says they worked out,
 * null when it was logged with a single tap (so quick logs never teach the assistant a wrong preferred time).
 */
@Entity(tableName = "workout_sessions", indices = [Index("date")])
data class WorkoutSessionEntity(
    @PrimaryKey val id: String,
    val date: String,
    val status: String,
    val type: String?,
    val durationMin: Int?,
    val timeMinutes: Int?,
    val notes: String?,
    val loggedAt: Long,
    @androidx.room.Embedded val rating: ExperienceRating? = null,
)

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM workout_slots ORDER BY dayOfWeek") fun observeSlots(): Flow<List<WorkoutSlotEntity>>
    @Query("SELECT * FROM workout_slots ORDER BY dayOfWeek") suspend fun slots(): List<WorkoutSlotEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertSlot(s: WorkoutSlotEntity)
    @Query("DELETE FROM workout_slots WHERE dayOfWeek = :dow") suspend fun deleteSlot(dow: Int)
    @Query("SELECT * FROM workout_sessions ORDER BY date DESC, loggedAt DESC") fun observeSessions(): Flow<List<WorkoutSessionEntity>>
    @Query("SELECT * FROM workout_sessions ORDER BY date DESC, loggedAt DESC") suspend fun sessions(): List<WorkoutSessionEntity>
    @Query("SELECT date FROM workout_sessions") suspend fun sessionDates(): List<String>
    @Query("SELECT status FROM workout_sessions WHERE date = :date") suspend fun statusesOn(date: String): List<String>
    @Query("SELECT * FROM workout_sessions WHERE id = :id") suspend fun session(id: String): WorkoutSessionEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertSession(s: WorkoutSessionEntity)
    @Query("DELETE FROM workout_sessions WHERE id = :id") suspend fun deleteSession(id: String)
}

/** One optional check-in. The key is the day and slot, so checking in twice edits the same entry. The evening note is the day's reflection. */
@Entity(tableName = "mood_entries", primaryKeys = ["date", "slot"])
data class MoodEntryEntity(
    val date: String, // ISO yyyy-MM-dd
    val slot: String, // morning, evening
    val mood: Int, // 1 (very low) .. 5 (great)
    val energy: Int, // 1 (drained) .. 5 (high)
    val note: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface MoodDao {
    @Query("SELECT * FROM mood_entries ORDER BY date DESC, slot") fun observeAll(): Flow<List<MoodEntryEntity>> // "evening" sorts before "morning": newest first
    @Query("SELECT * FROM mood_entries WHERE date = :date AND slot = :slot") suspend fun get(date: String, slot: String): MoodEntryEntity?
    @Query("SELECT date FROM mood_entries WHERE slot = :slot") suspend fun dates(slot: String): List<String>
    @Query("SELECT * FROM mood_entries WHERE date >= :from") suspend fun since(from: String): List<MoodEntryEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(e: MoodEntryEntity)
    @Query("DELETE FROM mood_entries WHERE date = :date AND slot = :slot") suspend fun delete(date: String, slot: String)
}

// Schemas are exported to app/schemas from v11, and MigrationTest (androidTest) runs against them: add a test for every new migration.
// shortcut: v1->v2 .. v9->v10 were only checked by upgrading a real install; v10->v11 has not been run against a real v10 database yet.
@Database(entities = [ResourceEntity::class, InterestEntity::class, ChatMessageEntity::class, LearningTaskEntity::class, EventEntity::class, ReminderEntity::class, TodoEntity::class, WorkoutSlotEntity::class, WorkoutSessionEntity::class, MoodEntryEntity::class, ReminderLogEntity::class,
    TimeBlockEntity::class, ActivitySessionEntity::class, DailyReflectionEntity::class, RoutineEntity::class, RoutineExperimentEntity::class, WeeklyInsightEntity::class, EmailAccountEntity::class, EmailEntity::class, InterviewNoteEntity::class], version = 23, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun todos(): TodoDao
    abstract fun workouts(): WorkoutDao
    abstract fun moods(): MoodDao
    abstract fun resources(): ResourceDao
    abstract fun interests(): InterestDao
    abstract fun chat(): ChatDao
    abstract fun learning(): LearningDao
    abstract fun events(): EventDao
    abstract fun reminders(): ReminderDao
    abstract fun rhythm(): RhythmDao
    abstract fun emails(): EmailDao

    companion object {
        @Volatile private var instance: AppDatabase? = null
        fun get(ctx: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(ctx.applicationContext, AppDatabase::class.java, "app.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20, MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23).build().also { instance = it }
        }
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE resources ADD COLUMN description TEXT")
        db.execSQL("ALTER TABLE resources ADD COLUMN publisher TEXT")
        db.execSQL("ALTER TABLE resources ADD COLUMN thumbnailUrl TEXT")
        db.execSQL("ALTER TABLE resources ADD COLUMN enrichmentStatus TEXT NOT NULL DEFAULT 'skipped'")
        db.execSQL("ALTER TABLE resources ADD COLUMN enrichmentAttempts INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE resources SET enrichmentStatus = 'pending' WHERE canonicalUrl IS NOT NULL")
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE resources ADD COLUMN aiSummary TEXT")
        db.execSQL("ALTER TABLE resources ADD COLUMN topicsJson TEXT")
        db.execSQL("ALTER TABLE resources ADD COLUMN keyPointsJson TEXT")
        db.execSQL("ALTER TABLE resources ADD COLUMN analysisBasis TEXT")
        db.execSQL("ALTER TABLE resources ADD COLUMN analysisAttempts INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE resources ADD COLUMN feedback TEXT")
        db.execSQL("ALTER TABLE resources ADD COLUMN snoozedUntil INTEGER")
        db.execSQL("CREATE TABLE IF NOT EXISTS interests (topic TEXT NOT NULL, weight REAL NOT NULL, evidenceCount INTEGER NOT NULL, " +
            "positiveFeedbackCount INTEGER NOT NULL, negativeFeedbackCount INTEGER NOT NULL, lastUpdatedAt INTEGER NOT NULL, " +
            "isUserPinned INTEGER NOT NULL, isUserMuted INTEGER NOT NULL, PRIMARY KEY(topic))")
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS chat_messages (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, role TEXT NOT NULL, " +
            "text TEXT NOT NULL, sourcesJson TEXT, createdAt INTEGER NOT NULL)")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS learning_tasks (id TEXT NOT NULL, resourceId TEXT, title TEXT NOT NULL, resourceUrl TEXT, " +
            "status TEXT NOT NULL, consumed INTEGER NOT NULL, understood INTEGER NOT NULL, applied INTEGER NOT NULL, takeaway TEXT, applyNote TEXT, " +
            "createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, completedAt INTEGER, PRIMARY KEY(id))")
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS events (resourceId TEXT NOT NULL, kind TEXT NOT NULL, name TEXT, description TEXT, organiser TEXT, " +
            "speakersJson TEXT, startDate TEXT, endDate TEXT, startTime TEXT, endTime TEXT, timeZone TEXT, venue TEXT, city TEXT, format TEXT, " +
            "registrationUrl TEXT, registrationDeadline TEXT, ticketPrice TEXT, audience TEXT, sourceUrl TEXT, confidence TEXT NOT NULL, " +
            "missingJson TEXT NOT NULL, statusFlag TEXT, detectedAt INTEGER NOT NULL, PRIMARY KEY(resourceId), " +
            "FOREIGN KEY(resourceId) REFERENCES resources(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) { db.execSQL("ALTER TABLE events ADD COLUMN userSet INTEGER NOT NULL DEFAULT 0") }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN attendance TEXT")
        db.execSQL("CREATE TABLE IF NOT EXISTS reminders (id TEXT NOT NULL, resourceId TEXT, taskId TEXT, kind TEXT NOT NULL, title TEXT NOT NULL, " +
            "offsetMinutes INTEGER, fireAt INTEGER NOT NULL, enabled INTEGER NOT NULL, firedAt INTEGER, createdAt INTEGER NOT NULL, PRIMARY KEY(id), " +
            "FOREIGN KEY(resourceId) REFERENCES resources(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reminders_resourceId ON reminders(resourceId)")
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        for (c in listOf("reflLearned", "reflTakeaways", "reflApply", "reflNext")) db.execSQL("ALTER TABLE events ADD COLUMN $c TEXT")
        db.execSQL("ALTER TABLE events ADD COLUMN reflectedAt INTEGER")
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) { db.execSQL("ALTER TABLE resources ADD COLUMN deletedAt INTEGER") }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS todos (id TEXT NOT NULL, title TEXT NOT NULL, notes TEXT, dueAt INTEGER, dueHasTime INTEGER NOT NULL, " +
            "priority INTEGER NOT NULL, completedAt INTEGER, onToday INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id))")
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS workout_slots (dayOfWeek INTEGER NOT NULL, minutes INTEGER NOT NULL, PRIMARY KEY(dayOfWeek))")
        db.execSQL("CREATE TABLE IF NOT EXISTS workout_sessions (id TEXT NOT NULL, date TEXT NOT NULL, status TEXT NOT NULL, type TEXT, durationMin INTEGER, " +
            "timeMinutes INTEGER, notes TEXT, loggedAt INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_workout_sessions_date ON workout_sessions(date)")
    }
}

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE events ADD COLUMN focusDay TEXT")
        db.execSQL("ALTER TABLE events ADD COLUMN focusWeek TEXT")
    }
}

val MIGRATION_14_15 = object : Migration(14, 15) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS mood_entries (date TEXT NOT NULL, slot TEXT NOT NULL, mood INTEGER NOT NULL, energy INTEGER NOT NULL, " +
            "note TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(date, slot))")
    }
}

val MIGRATION_15_16 = object : Migration(15, 16) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS reminder_log (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, reminderId TEXT NOT NULL, kind TEXT NOT NULL, title TEXT NOT NULL, " +
            "state TEXT NOT NULL, dueAt INTEGER NOT NULL, at INTEGER NOT NULL, detail TEXT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reminder_log_reminderId ON reminder_log(reminderId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_reminder_log_at ON reminder_log(at)")
    }
}

/** Life Rhythm: new tables only, plus optional rating columns on workout logs. No existing row changes. */
val MIGRATION_16_17 = object : Migration(16, 17) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf("enjoyment INTEGER", "energyAfter INTEGER", "focus INTEGER", "ratingNote TEXT").forEach { db.execSQL("ALTER TABLE workout_sessions ADD COLUMN $it") }
        db.execSQL("CREATE TABLE IF NOT EXISTS routines (id TEXT NOT NULL, title TEXT NOT NULL, category TEXT NOT NULL, startMin INTEGER NOT NULL, endMin INTEGER NOT NULL, " +
            "daysMask INTEGER NOT NULL, linkType TEXT, linkId TEXT, linkTitle TEXT, active INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("CREATE TABLE IF NOT EXISTS time_blocks (id TEXT NOT NULL, date TEXT NOT NULL, startMin INTEGER NOT NULL, endMin INTEGER NOT NULL, title TEXT NOT NULL, " +
            "category TEXT NOT NULL, linkType TEXT, linkId TEXT, linkTitle TEXT, routineId TEXT, notes TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id), " +
            "FOREIGN KEY(routineId) REFERENCES routines(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_time_blocks_date ON time_blocks(date)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_time_blocks_routineId ON time_blocks(routineId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS activity_sessions (id TEXT NOT NULL, blockId TEXT, startAt INTEGER NOT NULL, endAt INTEGER, pausedAt INTEGER, " +
            "pausedMs INTEGER NOT NULL DEFAULT 0, title TEXT NOT NULL, category TEXT NOT NULL, linkType TEXT, linkId TEXT, linkTitle TEXT, outcome TEXT, " +
            "enjoyment INTEGER, energyAfter INTEGER, focus INTEGER, ratingNote TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id), " +
            "FOREIGN KEY(blockId) REFERENCES time_blocks(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_activity_sessions_blockId ON activity_sessions(blockId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_activity_sessions_startAt ON activity_sessions(startAt)")
        db.execSQL("CREATE TABLE IF NOT EXISTS daily_reflections (date TEXT NOT NULL, wentWell TEXT, drained TEXT, tomorrow TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(date))")
        db.execSQL("CREATE TABLE IF NOT EXISTS routine_experiments (id TEXT NOT NULL, routineId TEXT, routineTitle TEXT NOT NULL, change TEXT NOT NULL, startDate TEXT NOT NULL, " +
            "endDate TEXT, status TEXT NOT NULL, resultNote TEXT, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(id), " +
            "FOREIGN KEY(routineId) REFERENCES routines(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_routine_experiments_routineId ON routine_experiments(routineId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS weekly_insights (weekStart TEXT NOT NULL, summary TEXT NOT NULL, generatedAt INTEGER NOT NULL, userNote TEXT, PRIMARY KEY(weekStart))")
    }
}

/** Experience ratings ask presence (the old focus column), clarity and fulfilment; both tables embed the rating. */
val MIGRATION_18_19 = object : Migration(18, 19) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf("activity_sessions", "workout_sessions").forEach { t ->
            db.execSQL("ALTER TABLE $t ADD COLUMN clarity INTEGER")
            db.execSQL("ALTER TABLE $t ADD COLUMN fulfilment INTEGER")
        }
    }
}

/** Gmail connection: new tables only. */
val MIGRATION_19_20 = object : Migration(19, 20) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS email_account (address TEXT NOT NULL, secret TEXT NOT NULL, uidValidity INTEGER NOT NULL, lastUid INTEGER NOT NULL, " +
            "lastSyncAt INTEGER NOT NULL, lastError TEXT, PRIMARY KEY(address))")
        db.execSQL("CREATE TABLE IF NOT EXISTS emails (messageId TEXT NOT NULL, uid INTEGER NOT NULL, sender TEXT NOT NULL, subject TEXT NOT NULL, receivedAt INTEGER NOT NULL, PRIMARY KEY(messageId))")
    }
}

/** Emails get a kind, their date and an answered mark. The old rows have no kind and only 30 days of mail, so they go, and the reset checkpoint makes the next sync read further back. */
val MIGRATION_20_21 = object : Migration(20, 21) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE emails")
        db.execSQL("CREATE TABLE IF NOT EXISTS emails (messageId TEXT NOT NULL, uid INTEGER NOT NULL, sender TEXT NOT NULL, subject TEXT NOT NULL, receivedAt INTEGER NOT NULL, " +
            "kind TEXT NOT NULL, dueAt INTEGER, dueHasTime INTEGER NOT NULL DEFAULT 0, endAt INTEGER, sure INTEGER NOT NULL DEFAULT 1, evidence TEXT, link TEXT, handled INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(messageId))")
        db.execSQL("UPDATE email_account SET uidValidity = 0")
    }
}

/** Emails get a place and a price, and interviews get notes. The reset checkpoint makes the next sync read the texts again to fill them in. */
val MIGRATION_21_22 = object : Migration(21, 22) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE emails ADD COLUMN place TEXT")
        db.execSQL("ALTER TABLE emails ADD COLUMN amount TEXT")
        db.execSQL("CREATE TABLE IF NOT EXISTS interview_notes (company TEXT NOT NULL, text TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(company))")
        db.execSQL("UPDATE email_account SET uidValidity = 0")
    }
}

/** Emails get what their text says about a job, and whether the user filed them. The reset checkpoint makes the next sync read again, which also finds mail the older rules missed. */
val MIGRATION_22_23 = object : Migration(22, 23) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE emails ADD COLUMN status TEXT")
        db.execSQL("ALTER TABLE emails ADD COLUMN company TEXT")
        db.execSQL("ALTER TABLE emails ADD COLUMN moved INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE email_account SET uidValidity = 0")
    }
}

val MIGRATION_17_18 = object : Migration(17, 18) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE time_blocks ADD COLUMN skipped INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE activity_sessions ADD COLUMN pauses TEXT NOT NULL DEFAULT ''")
    }
}
