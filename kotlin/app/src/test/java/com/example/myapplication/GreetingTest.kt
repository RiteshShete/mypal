package com.example.myapplication

import java.util.GregorianCalendar
import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingTest {
    @Test fun morningStartsAtFive() = mapOf(0 to "Good evening", 4 to "Good evening", 5 to "Good morning", 11 to "Good morning", 12 to "Good afternoon", 17 to "Good evening")
        .forEach { (h, g) -> assertEquals("$h:08", g, greeting(GregorianCalendar(2026, 11, 25, h, 8).timeInMillis)) }
}
