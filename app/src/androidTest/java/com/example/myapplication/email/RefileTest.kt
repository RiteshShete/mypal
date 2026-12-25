package com.example.myapplication.email

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EmailEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** Mail the old rules misfiled is filed again; mail the user moved, or that is not where the rules put it, stays. */
class RefileTest {
    @Test fun onlyMovesWhatTheRulesFiled() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build(); val dao = db.emails()
        fun kinds() = db.query("SELECT kind FROM emails ORDER BY messageId", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        dao.insert(listOf("a", "b", "c").map { EmailEntity(it, 1, "s", "x", 1, MAIL_BILL) }); dao.setKind(listOf("b"), MAIL_BILL); dao.setKind(listOf("c"), MAIL_EVENT)
        listOf("a", "b", "c").forEach { dao.refile(it, MAIL_BILL, MAIL_JOB) }
        assertEquals(listOf(MAIL_JOB, MAIL_BILL, MAIL_EVENT), kinds()); db.close()
    }
}
