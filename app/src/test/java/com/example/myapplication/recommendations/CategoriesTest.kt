package com.example.myapplication.recommendations

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoriesTest {
    @Test fun commonTopicsLandInTheirCategory() {
        assertEquals("Design & UX", categoryOf("ux research")); assertEquals("Design & UX", categoryOf("design systems")); assertEquals("Design & UX", categoryOf("figma"))
        assertEquals("AI & emerging tech", categoryOf("ai")); assertEquals("AI & emerging tech", categoryOf("machine learning")); assertEquals("AI & emerging tech", categoryOf("LLM agents"))
        assertEquals("Product & business", categoryOf("product management")); assertEquals("Engineering", categoryOf("postgres sql")); assertEquals("Engineering", categoryOf("kotlin"))
        assertEquals("Science & health", categoryOf("sleep")); assertEquals("Learning & productivity", categoryOf("habits"))
    }
    @Test fun shortKeywordsNeedWholeWords() { assertEquals("Other", categoryOf("airline")); assertEquals("Other", categoryOf("fruit")); assertEquals("AI & emerging tech", categoryOf("ai ethics")) }
    @Test fun unknownTopicsGoToOtherAndFirstMatchWins() { assertEquals("Other", categoryOf("pasta")); assertEquals("Design & UX", categoryOf("ai design")) }
}
