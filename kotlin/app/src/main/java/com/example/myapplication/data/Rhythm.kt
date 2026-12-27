package com.example.myapplication.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

// Life Rhythm. Plans are wall-clock minutes on a date (they keep their time of day when the phone moves zone, like workout slots);
// what actually happened is real instants, so a session's length never changes with the clock or zone.
// Links to tasks, events, learning and workouts are an id plus a copy of the title, without foreign keys: tasks and workout logs are
// deleted outright, and the history must outlive them (the same pattern as reminders.taskId).

/**
 * How an activity felt, 1..5 each, all optional, and apart from the daily mood and energy check-in. Stored as columns on the record it rates.
 * presence keeps the old "focus" column (it asked the same thing); enjoyment and energyAfter were asked before version 19 and stay as history.
 */
data class ExperienceRating(
    @ColumnInfo(name = "focus") val presence: Int? = null,
    val clarity: Int? = null,
    val fulfilment: Int? = null,
    val ratingNote: String? = null,
    val enjoyment: Int? = null,
    val energyAfter: Int? = null,
)

/**
 * A planned stretch of a day. category: task, workout, event, learning, personal, rest, unstructured, focus, other.
 * endMin > startMin; past 1440 it runs into the next morning (at most 24 h). skipped: a routine's block the user removed, kept so it isn't made again.
 */
@Entity(tableName = "time_blocks", indices = [Index("date"), Index("routineId")],
    foreignKeys = [ForeignKey(entity = RoutineEntity::class, parentColumns = ["id"], childColumns = ["routineId"], onDelete = ForeignKey.SET_NULL)])
data class TimeBlockEntity(
    @PrimaryKey val id: String,
    val date: String,
    val startMin: Int,
    val endMin: Int,
    val title: String,
    val category: String,
    val linkType: String? = null, // todo, workout_session, event, learning_task, resource
    val linkId: String? = null,
    val linkTitle: String? = null,
    val routineId: String? = null,
    val notes: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "0") val skipped: Boolean = false,
)

/**
 * One stretch of doing something. endAt null = still open: running, or paused when pausedAt is set. Only the user ends it.
 * Active time = (endAt or now) - startAt - pausedMs - (the current pause, if any). outcome: done, partial, stopped; null while open.
 * The block may be deleted later: the session stays, with its own title and category.
 */
@Entity(tableName = "activity_sessions", indices = [Index("blockId"), Index("startAt")],
    foreignKeys = [ForeignKey(entity = TimeBlockEntity::class, parentColumns = ["id"], childColumns = ["blockId"], onDelete = ForeignKey.SET_NULL)])
data class ActivitySessionEntity(
    @PrimaryKey val id: String,
    val blockId: String?,
    val startAt: Long,
    val endAt: Long?,
    val pausedAt: Long? = null,
    @ColumnInfo(defaultValue = "0") val pausedMs: Long = 0,
    val title: String,
    val category: String,
    val linkType: String? = null,
    val linkId: String? = null,
    val linkTitle: String? = null,
    val outcome: String? = null,
    @Embedded val rating: ExperienceRating? = null,
    val createdAt: Long,
    val updatedAt: Long,
    @ColumnInfo(defaultValue = "") val pauses: String = "", // each finished pause, "start-end,start-end"; pausedMs is their total
)

/** The day in words. Mood and energy are not repeated here: they are the evening check-in in mood_entries. */
@Entity(tableName = "daily_reflections")
data class DailyReflectionEntity(
    @PrimaryKey val date: String,
    val wentWell: String?,
    val drained: String?,
    val tomorrow: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

/** A block that repeats. daysMask: bit 0 = Monday .. bit 6 = Sunday. Workouts are not routines here: workout_slots already are. */
@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String,
    val startMin: Int,
    val endMin: Int,
    val daysMask: Int,
    val linkType: String? = null,
    val linkId: String? = null,
    val linkTitle: String? = null,
    val active: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Trying a change to a routine for a while. status: running, kept, dropped. */
@Entity(tableName = "routine_experiments", indices = [Index("routineId")],
    foreignKeys = [ForeignKey(entity = RoutineEntity::class, parentColumns = ["id"], childColumns = ["routineId"], onDelete = ForeignKey.SET_NULL)])
data class RoutineExperimentEntity(
    @PrimaryKey val id: String,
    val routineId: String?,
    val routineTitle: String,
    val change: String,
    val startDate: String,
    val endDate: String?,
    val status: String,
    val resultNote: String?,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Only what cannot be recomputed: the written summary and the user's note. Totals come from blocks and sessions when shown. */
@Entity(tableName = "weekly_insights")
data class WeeklyInsightEntity(
    @PrimaryKey val weekStart: String, // ISO Monday
    val summary: String,
    val generatedAt: Long,
    val userNote: String?,
)

@Dao
interface RhythmDao {
    /** The day's blocks, and the previous day's that run past midnight into it. */
    @Query("SELECT * FROM time_blocks WHERE skipped = 0 AND (date = :date OR (date = :prev AND endMin > 1440)) ORDER BY startMin")
    fun observeBlocks(date: String, prev: String): Flow<List<TimeBlockEntity>>
    @Query("SELECT * FROM time_blocks WHERE date >= :from AND date < :to") suspend fun blocksBetween(from: String, to: String): List<TimeBlockEntity>
    @Query("SELECT routineId FROM time_blocks WHERE date = :date AND routineId IS NOT NULL") suspend fun routinesOn(date: String): List<String>
    /** A routine's plans from [today] on that nobody touched: made again from the routine as it is now. */
    @Query("DELETE FROM time_blocks WHERE routineId = :routineId AND date >= :today AND skipped = 0 AND createdAt = updatedAt AND id NOT IN (SELECT blockId FROM activity_sessions WHERE blockId IS NOT NULL)")
    suspend fun clearRoutineBlocks(routineId: String, today: String)
    @Query("SELECT COUNT(*) FROM time_blocks WHERE routineId = :routineId AND date >= :today AND skipped = 0 AND createdAt = updatedAt AND id NOT IN (SELECT blockId FROM activity_sessions WHERE blockId IS NOT NULL)")
    suspend fun countRoutineBlocks(routineId: String, today: String): Int
    @Query("SELECT * FROM time_blocks WHERE id = :id") suspend fun block(id: String): TimeBlockEntity?
    // @Upsert updates in place: REPLACE deletes first, and ON DELETE SET NULL would cut a block from its sessions (and a routine from its blocks)
    @androidx.room.Upsert suspend fun upsertBlock(b: TimeBlockEntity)
    @Query("DELETE FROM time_blocks WHERE id = :id") suspend fun deleteBlock(id: String)

    /** Sessions that touch [from, to): started before its end and not ended before its start (open ones always reach now). */
    @Query("SELECT * FROM activity_sessions WHERE startAt < :to AND (endAt IS NULL OR endAt > :from) ORDER BY startAt")
    fun observeSessions(from: Long, to: Long): Flow<List<ActivitySessionEntity>>
    @Query("SELECT * FROM activity_sessions WHERE startAt < :to AND (endAt IS NULL OR endAt > :from)") suspend fun sessionsBetween(from: Long, to: Long): List<ActivitySessionEntity>
    @Query("SELECT s.* FROM activity_sessions s JOIN time_blocks b ON b.id = s.blockId WHERE b.routineId = :routineId") suspend fun sessionsOfRoutine(routineId: String): List<ActivitySessionEntity>
    @Query("SELECT * FROM activity_sessions WHERE endAt IS NULL ORDER BY startAt") fun observeOpen(): Flow<List<ActivitySessionEntity>>
    @Query("SELECT * FROM activity_sessions WHERE endAt IS NULL") suspend fun open(): List<ActivitySessionEntity>
    @Query("SELECT * FROM activity_sessions WHERE blockId = :blockId ORDER BY startAt") suspend fun sessionsFor(blockId: String): List<ActivitySessionEntity>
    @Query("SELECT * FROM activity_sessions WHERE id = :id") suspend fun session(id: String): ActivitySessionEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertSession(s: ActivitySessionEntity)
    @Query("DELETE FROM activity_sessions WHERE id = :id") suspend fun deleteSession(id: String)

    @Query("SELECT * FROM daily_reflections WHERE date = :date") suspend fun reflection(date: String): DailyReflectionEntity?
    @Query("SELECT * FROM daily_reflections WHERE date = :date") fun observeReflection(date: String): Flow<DailyReflectionEntity?>
    @Query("SELECT COUNT(*) FROM daily_reflections WHERE date >= :from AND date < :to") suspend fun reflectionCount(from: String, to: String): Int
    @Query("SELECT * FROM daily_reflections WHERE date >= :from AND date < :to") suspend fun reflectionsBetween(from: String, to: String): List<DailyReflectionEntity>
    @Query("SELECT * FROM routines ORDER BY startMin") fun observeRoutines(): Flow<List<RoutineEntity>>
    @Query("SELECT * FROM routine_experiments ORDER BY startDate DESC") fun observeExperiments(): Flow<List<RoutineExperimentEntity>>
    @Query("DELETE FROM routine_experiments WHERE id = :id") suspend fun deleteExperiment(id: String)
    @Query("SELECT * FROM weekly_insights ORDER BY weekStart DESC") fun observeInsights(): Flow<List<WeeklyInsightEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertReflection(r: DailyReflectionEntity)
    @Query("SELECT * FROM routines ORDER BY startMin") suspend fun routines(): List<RoutineEntity>
    @androidx.room.Upsert suspend fun upsertRoutine(r: RoutineEntity)
    @Query("DELETE FROM routines WHERE id = :id") suspend fun deleteRoutine(id: String)
    @Query("SELECT * FROM routine_experiments ORDER BY startDate DESC") suspend fun experiments(): List<RoutineExperimentEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertExperiment(x: RoutineExperimentEntity)
    @Query("SELECT * FROM weekly_insights WHERE weekStart = :week") suspend fun insight(week: String): WeeklyInsightEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertInsight(i: WeeklyInsightEntity)
}
