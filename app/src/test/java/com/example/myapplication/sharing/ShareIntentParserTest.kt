package com.example.myapplication.sharing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareIntentParserTest {
    @Test fun blankIsNull() = assertNull(parseSharedText("  \n ", null))

    @Test fun plainMessage() {
        val p = parseSharedText("great idea", null)!!
        assertEquals("message", p.contentType); assertNull(p.url)
    }

    @Test fun urlWithTrailingPunctuation() {
        val p = parseSharedText("look (https://example.com/post).", " My title ")!!
        assertEquals("https://example.com/post", p.url); assertEquals("article", p.contentType); assertEquals("My title", p.title)
    }

    @Test fun youtubeAndPodcast() {
        assertEquals("video_link", parseSharedText("https://youtu.be/abc", null)!!.contentType)
        assertEquals("podcast_link", parseSharedText("https://open.spotify.com/episode/1", null)!!.contentType)
    }

    @Test fun lengthIsCapped() = assertEquals(MAX_SHARE_CHARS, parseSharedText("a".repeat(MAX_SHARE_CHARS + 500), null)!!.text.length)
}
