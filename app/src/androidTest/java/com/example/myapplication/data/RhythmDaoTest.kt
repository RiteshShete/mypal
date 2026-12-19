package com.example.myapplication.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplication.rhythm.CAT_FOCUS
import com.example.myapplication.rhythm.SessionState
import com.example.myapplication.rhythm.activeMs
import com.example.myapplication.rhythm.newSession
import com.example.myapplication.rhythm.pause
import com.example.myapplication.rhythm.resume
import com.example.myapplication.rhythm.start
import com.example.myapplication.rhythm.stateOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Sessions against a real database file, opened and closed again like an app restart. Uses its own file, never the app's data. */
class RhythmDaoTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "rhythm-test.db"
    private fun open() = Room.databaseBuilder(ctx, AppDatabase::class.java, name).build()
    private val t0 = 1_800_000_000_000L
    private val min = 60_000L

    @After fun cleanUp() { ctx.deleteDatabase(name) }

    @Test fun anOpenSessionSurvivesARestartAndKeepsCounting() = runBlocking {
        var db = open()
        db.rhythm().start(newSession("Write", CAT_FOCUS, t0).copy(id = "a"), t0)
        db.rhythm().pause("a", t0 + 25 * min)
        db.close()                                       // the app is closed or killed

        db = open()
        val back = db.rhythm().open().single()
        assertEquals(SessionState.Paused, stateOf(back))
        assertEquals(25 * min, activeMs(back, t0 + 3 * 60 * min))
        db.rhythm().resume("a", t0 + 60 * min)
        assertEquals(35 * min, activeMs(db.rhythm().session("a")!!, t0 + 70 * min))
        db.close()
    }

    @Test fun anInterruptionPausesTheFirstAndBothStayOpen() = runBlocking {
        val db = open()
        db.rhythm().start(newSession("Write", CAT_FOCUS, t0).copy(id = "a"), t0)
        db.rhythm().start(newSession("Call", CAT_FOCUS, t0 + 10 * min).copy(id = "b"), t0 + 10 * min)
        val open = db.rhythm().open().associateBy { it.id }
        assertEquals(SessionState.Paused, stateOf(open.getValue("a"))); assertEquals(SessionState.Running, stateOf(open.getValue("b")))
        db.close()
    }

    @Test fun deletingAPlanKeepsWhatWasDoneAndADaySeesSessionsOverMidnight() = runBlocking {
        val db = open()
        db.rhythm().upsertBlock(TimeBlockEntity("b", "2026-12-15", 23 * 60, 24 * 60, "Read", CAT_FOCUS, createdAt = 0, updatedAt = 0))
        db.rhythm().upsertSession(newSession("Read", CAT_FOCUS, t0, blockId = "b", start = t0, end = t0 + 90 * min).copy(id = "s"))
        db.rhythm().deleteBlock("b")
        val kept = db.rhythm().session("s")!!
        assertNull(kept.blockId); assertEquals("Read", kept.title)
        // the range query finds it from a day that starts in the middle of it
        assertEquals(listOf("s"), db.rhythm().observeSessions(t0 + 60 * min, t0 + 24 * 60 * min).first().map { it.id })
        assertEquals(emptyList<String>(), db.rhythm().observeSessions(t0 + 90 * min, t0 + 24 * 60 * min).first().map { it.id }) // ended exactly at the start
        db.close()
    }

    @Test fun workoutRatingsAreOptional() = runBlocking {
        val db = open()
        db.workouts().upsertSession(WorkoutSessionEntity("w", "2026-12-15", "done", null, 30, null, null, t0))
        db.workouts().upsertSession(WorkoutSessionEntity("x", "2026-12-15", "done", null, 30, null, null, t0, ExperienceRating(enjoyment = 4)))
        assertNull(db.workouts().session("w")!!.rating)
        assertEquals(4, db.workouts().session("x")!!.rating!!.enjoyment)
        db.close()
    }

    @Test fun anOvernightBlockShowsNextMorningAndASkippedRoutineDayStaysSkipped() = runBlocking {
        val db = open(); val dao = db.rhythm()
        dao.upsertRoutine(RoutineEntity("r", "Sleep", CAT_FOCUS, 23 * 60, 31 * 60, 0x7f, active = true, createdAt = 0, updatedAt = 0))
        dao.upsertBlock(TimeBlockEntity("b", "2026-12-15", 23 * 60, 31 * 60, "Sleep", CAT_FOCUS, routineId = "r", createdAt = 0, updatedAt = 0))
        dao.upsertBlock(TimeBlockEntity("c", "2026-12-15", 9 * 60, 10 * 60, "Write", CAT_FOCUS, createdAt = 0, updatedAt = 0))
        assertEquals(listOf("b"), dao.observeBlocks("2026-12-16", "2026-12-15").first().map { it.id })
        dao.upsertBlock(dao.block("b")!!.copy(skipped = true))
        assertEquals(emptyList<String>(), dao.observeBlocks("2026-12-16", "2026-12-15").first().map { it.id })
        assertEquals(listOf("r"), dao.routinesOn("2026-12-15"))                  // so it isn't made again
        dao.clearRoutineBlocks("r", "2026-12-01"); assertEquals(true, dao.block("b")!!.skipped) // a skipped day is not cleared
        db.close()
    }

    @Test fun editingARoutineOrABlockKeepsWhatPointsToIt() = runBlocking {
        val db = open(); val dao = db.rhythm()
        val r = RoutineEntity("r", "Read", CAT_FOCUS, 21 * 60, 22 * 60, 0x7f, active = true, createdAt = 0, updatedAt = 0)
        dao.upsertRoutine(r)
        dao.upsertBlock(TimeBlockEntity("b", "2026-12-15", 21 * 60, 22 * 60, "Read", CAT_FOCUS, routineId = "r", createdAt = 0, updatedAt = 0))
        dao.upsertRoutine(r.copy(active = false, updatedAt = 1))                  // pausing it
        assertEquals("r", dao.block("b")!!.routineId)
        assertEquals(1, dao.countRoutineBlocks("r", "2026-12-01"))               // so pausing can find and remove it
        dao.upsertSession(newSession("Read", CAT_FOCUS, t0, "b").copy(id = "s"))
        assertEquals(0, dao.countRoutineBlocks("r", "2026-12-01"))               // a plan you started is yours: never removed
        dao.upsertBlock(dao.block("b")!!.copy(startMin = 20 * 60, updatedAt = 1)) // moving the plan
        assertEquals("b", dao.session("s")!!.blockId)
        db.close()
    }
}
