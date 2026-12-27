package com.example.myapplication.trash

import org.junit.Assert.assertEquals
import org.junit.Test

class TrashTest {
    private val day = 24L * 60 * 60 * 1000
    @Test fun countsDownAndNeverGoesNegative() {
        assertEquals(30, daysLeftInTrash(1000, 1000))
        assertEquals(20, daysLeftInTrash(0, 10 * day))
        assertEquals(0, daysLeftInTrash(0, 99 * day))
    }
}
