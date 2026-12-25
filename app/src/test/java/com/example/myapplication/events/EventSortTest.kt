package com.example.myapplication.events

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scores event detection on labelled shared items (kind, text; all invented) that are not in main/resources/events/training.tsv. First score: 95 of 100 events found, 7 false alarms in 80, kind right for 157 of 180. Never copy from the exam into the training file. */
class EventSortTest {
    private val ref = "2026-12-15"

    @Test fun scoresWellOnTheExam() {
        val rows = javaClass.getResourceAsStream("/events/exam.tsv")!!.bufferedReader().readLines().map { it.split('\t') }
        val got = rows.map { (kind, text) -> Triple(kind, eventKindOf(text.replace("\\n", "\n"), ref) ?: "none", text) }
        val found = got.count { it.first != "none" && it.second != "none" }; val wrong = got.count { it.first == "none" && it.second != "none" }; val exact = got.count { it.first == it.second }
        assertTrue("found $found, false alarms $wrong, kind right $exact\n" + got.filter { it.first != it.second }.joinToString("\n"), found >= 93 && wrong <= 8 && exact >= 153)
    }

    @Test fun findsInvitationsThatNeverSayEvent() {
        assertEquals("design_session", eventKindOf("Sketch walk at Sion Fort this Sunday 7 am, bring a pen and come draw with us!", ref))
        assertNull(eventKindOf("How to run a better design critique: 7 tips for beginners", ref))
        assertNull(eventKindOf("Flat 50% off on running shoes, sale ends Sunday 11:59 PM. Shop now", ref))
    }
}
