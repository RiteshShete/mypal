package com.example.myapplication.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class KindTest {
    private fun k(url: String?, type: String = "article", title: String? = null, text: String? = null) = kindOf(type, url, title, text)

    @Test fun documentsByExtensionOrHost() {
        assertEquals(Kind.Document, k("https://example.com/files/Guide.PDF"))
        assertEquals(Kind.Document, k("https://docs.google.com/document/d/abc/edit"))
    }

    @Test fun reelsBeforeVideosAndPosts() {
        assertEquals(Kind.Reel, k("https://www.instagram.com/reel/Dg7LYSbx18c/?igsh=x"))
        assertEquals(Kind.Reel, k("https://youtube.com/shorts/abc", "video_link"))
        assertEquals(Kind.Video, k("https://youtu.be/abc", "video_link"))
        assertEquals(Kind.Post, k("https://www.instagram.com/p/abc/"))
        assertEquals(Kind.Post, k("https://www.linkedin.com/posts/someone_activity-1"))
    }

    @Test fun podcastNewsletterBlogEvent() {
        assertEquals(Kind.Podcast, k("https://open.spotify.com/episode/1", "podcast_link"))
        assertEquals(Kind.Podcast, k("https://youtu.be/abc", "video_link", title = "The Design Podcast #12"))
        assertEquals(Kind.Newsletter, k("https://someone.substack.com/p/issue-4"))
        assertEquals(Kind.Blog, k("https://medium.com/@a/post-1"))
        assertEquals(Kind.Blog, k("https://acme.com/blog/launch"))
        assertEquals(Kind.Event, k("https://lu.ma/abc"))
    }

    @Test fun plainLinkIsArticleAndNoLinkIsMessage() {
        assertEquals(Kind.Article, k("https://example.com/how-indexes-work"))
        assertEquals(Kind.Message, k(null, "message", text = "Call mom about the trip"))
        assertEquals(Kind.Newsletter, k(null, "message", text = "This week's newsletter: five tools"))
        // a word inside a link must not decide the kind
        assertEquals(Kind.Message, k(null, "message", text = "see https://x.example/podcast-ish later"))
    }
}
