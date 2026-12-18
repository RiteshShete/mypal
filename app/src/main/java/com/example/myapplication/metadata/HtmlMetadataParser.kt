package com.example.myapplication.metadata

import org.jsoup.Jsoup

data class PageMetadata(val title: String?, val description: String?, val publisher: String?, val thumbnailUrl: String?) {
    val isEmpty get() = title == null && description == null
}

/** Pure HTML -> metadata. Uses only title/meta tags; no JavaScript is executed. Page text is untrusted data. */
fun parseHtmlMetadata(html: String, baseUrl: String): PageMetadata {
    val doc = Jsoup.parse(html, baseUrl)
    fun meta(key: String) = doc.selectFirst("meta[property=$key], meta[name=$key]")?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }
    val thumb = doc.selectFirst("meta[property=og:image]")?.absUrl("content")?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    return PageMetadata(
        title = (meta("og:title") ?: meta("twitter:title") ?: doc.title().trim().takeIf { it.isNotEmpty() })?.take(300),
        description = (meta("og:description") ?: meta("description") ?: meta("twitter:description"))?.take(1000),
        publisher = meta("og:site_name")?.take(200),
        thumbnailUrl = thumb?.take(1000), // stored as a URL only, never downloaded
    )
}
