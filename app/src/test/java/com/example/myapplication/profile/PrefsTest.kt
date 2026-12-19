package com.example.myapplication.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class PrefsTest {
    @Test fun onlyOldDatedAnswersAndOldWeeksAreDropped() {
        val keys = setOf(
            "advice_overload:2026-10-01", "advice_rest:2026-12-18", // old and recent dated answers
            "advice_putoff:gym", "advice_wslot:420",                 // undated: kept for good
            "review_hidden_2026-09-28", "review_hidden_2026-12-14", "level",
        )
        assertEquals(setOf("advice_overload:2026-10-01", "review_hidden_2026-09-28"), Prefs.staleKeys(keys, "2026-11-19", "2026-10-24").toSet())
    }
}
