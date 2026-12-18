package com.example.myapplication

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayTitleTest {
    @Test fun prettyUrlDropsSchemeWwwQueryAndSlash() {
        assertEquals("instagram.com/reel/Dg7LYSbx18c", prettyUrl("https://www.instagram.com/reel/Dg7LYSbx18c/?igsh=abc"))
        assertEquals("example.com/a", prettyUrl("http://example.com/a#top"))
        assertEquals("youtu.be/xyz", prettyUrl("youtu.be/xyz"))
    }

    @Test fun cleanTitleDropsSiteAndAuthorTags() {
        assertEquals("Become AI ready for 2027", cleanTitle("Become AI ready for 2027 · Luma"))
        assertEquals("Making Web Apps Agent-Ready", cleanTitle("Making Web Apps Agent-Ready – Ajay Dandge"))
        assertEquals("How indexes work", cleanTitle("How indexes work | Engineering | Acme Blog"))
    }

    @Test fun cleanTitleKeepsWhatIsPartOfTheTitle() {
        assertEquals("Kotlin - the good parts", cleanTitle("Kotlin - the good parts")) // plain hyphen kept
        assertEquals("AI · Luma", cleanTitle("AI · Luma")) // too little left after trimming
        assertEquals("Design talk | a long subtitle that keeps on going", cleanTitle("Design talk | a long subtitle that keeps on going")) // tail too long to be a site name
    }
}
