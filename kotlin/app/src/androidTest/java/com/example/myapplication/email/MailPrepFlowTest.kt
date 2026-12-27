package com.example.myapplication.email

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplication.PlanDialog
import com.example.myapplication.PrepSheet
import com.example.myapplication.ai.askEmail
import com.example.myapplication.dashboard.plusDays
import com.example.myapplication.data.AppDatabase
import com.example.myapplication.data.EmailAccountEntity
import com.example.myapplication.events.isoDay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** An in-person interview from email to notes, travel time and an answer in Ask. Only on a device without a Gmail account; removes what it made. */
class MailPrepFlowTest {
    @get:Rule val ui = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = AppDatabase.get(ctx); private val now = System.currentTimeMillis()
    private var mine = false

    @Before fun add() = runBlocking {
        assumeTrue(db.emails().account() == null); mine = true
        val text = "Hi,\nYour interview is scheduled for ${plusDays(isoDay(now), 3)} at 3 PM.\nVenue: 4th Floor, Tower B, Powai, Mumbai"
        db.emails().saveAccount(EmailAccountEntity("a@preptest.example", "none", 1, 1, now, null))
        db.emails().insert(listOfNotNull(keepMail(Mail("prep-test", 1, "Zoë <z@preptest.example>", "Interview for UX Designer at Preptest", now, text)),
            keepMail(Mail("prep-sub", 2, "Musicbox <m@preptest.example>", "Your subscription has been renewed", now, "Total: Rs. 119 per month"))))
    }

    @After fun remove() { if (mine) db.openHelper.writableDatabase.run {
        execSQL("DELETE FROM emails WHERE messageId IN ('prep-test', 'prep-sub')"); execSQL("DELETE FROM email_account WHERE address = 'a@preptest.example'")
        execSQL("DELETE FROM interview_notes WHERE company = 'preptest'"); execSQL("DELETE FROM chat_messages WHERE createdAt >= $now") } }

    private fun mails() = runBlocking { observeMail(ctx).first() }

    @Test fun keepsNotesAndAddsTravelTime() {
        val m = mails().first { it.id == "prep-test" }; assertEquals("4th Floor, Tower B, Powai, Mumbai", m.place)
        var prep by mutableStateOf(true)
        ui.setContent { if (prep) PrepSheet(jobApplications(listOf(m)).single(), now) { prep = false } else PlanDialog(OpenMail(m, listOf(m.id)), now) {} }
        ui.onNodeWithText("Role: UX Designer").assertExists()
        ui.waitUntil(5_000) { runCatching { ui.onNode(hasSetTextAction()).performScrollTo().performTextInput("Ask about the team") }.isSuccess }
        ui.onNodeWithText("Done").performScrollTo().performClick()
        ui.waitUntil(5_000) { !prep }
        assertEquals("Ask about the team", runBlocking { db.emails().note("preptest") })
        ui.waitUntil(10_000) { ui.onAllNodesWithText("45 min").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("45 min").performClick()
        ui.waitUntil(10_000) { ui.onAllNodesWithText("Add 4").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Travel to: 4th Floor, Tower B, Powai, Mumbai").assertExists()
    }

    @Test fun answersFromEmailAndStoresTheAnswerEncrypted() = runBlocking {
        askEmail(ctx, "When is my interview at Preptest?"); askEmail(ctx, "How much are my subscriptions?")
        val said = db.chat().observeAll().first().filter { it.role == "mail" && it.createdAt >= now }
        assertEquals(2, said.size); assertFalse("Preptest" in said[0].text)
        assertTrue("Interview: Preptest" in Vault.decrypt(said[0].text)!!); assertTrue("₹119 a month" in Vault.decrypt(said[1].text)!!)
    }
}
