package com.example.myapplication.email

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplication.PlanDialog
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.dashboard.plusDays
import com.example.myapplication.events.isoDay
import com.example.myapplication.todo.hasTodoReminder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** From a synced email to an approved plan and back. Undo removes what it made; the email row is removed at the end. */
class MailPlanFlowTest {
    @get:Rule val ui = createComposeRule()

    @Test fun approvingAddsThePlanAndUndoTakesItBack() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        if (android.os.Build.VERSION.SDK_INT >= 33) InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.POST_NOTIFICATIONS) // or its dialog covers the plan
        val db = AppDatabase.get(ctx); val now = System.currentTimeMillis(); val today = isoDay(now)
        fun tasks() = runBlocking { db.todos().all() }.filter { "flowtest.example" in it.notes.orEmpty() }
        fun blocks() = runBlocking { db.rhythm().blocksBetween(today, plusDays(today, 9)) }.filter { "flowtest.example" in it.notes.orEmpty() }
        fun stored() = runBlocking { observeMail(ctx).first() }.first { it.id == "flow-test" }
        try {
            val text = "Hello,\nYour interview is scheduled for ${plusDays(today, 3)} at 3 PM.\nJoin: https://meet.google.com/abc-defg-hij"
            runBlocking { db.emails().insert(listOfNotNull(keepMail(Mail("flow-test", 1, "Zoë <z@flowtest.example>", "Interview at Flowtest", now, text)))) }
            val m = stored(); assertEquals("https://meet.google.com/abc-defg-hij", m.link); assertEquals(false, m.due!!.sure)
            var open by mutableStateOf(true)
            ui.setContent { if (open) PlanDialog(OpenMail(m, listOf(m.id)), now) { open = false } }
            ui.waitUntil(10_000) { ui.onAllNodesWithText("Add 3").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(0, tasks().size) // showing the plan saves nothing
            ui.onNodeWithText("Add 3").performClick()
            ui.waitUntil(10_000) { ui.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(2, tasks().size); assertEquals(2, blocks().size); assertTrue(stored().handled)
            tasks().forEach { t -> assertTrue(runBlocking { hasTodoReminder(ctx, t.id) }) }
            ui.onNodeWithText("Undo").performClick()
            ui.waitUntil(10_000) { !open }
            assertEquals(0, tasks().size); assertEquals(0, blocks().size); assertEquals(false, stored().handled)
        } finally {
            runBlocking { tasks().forEach { com.example.myapplication.todo.deleteTodo(ctx, it.id) }; blocks().forEach { db.rhythm().deleteBlock(it.id) } }
            db.openHelper.writableDatabase.execSQL("DELETE FROM emails WHERE messageId = 'flow-test'")
        }
    }
}
