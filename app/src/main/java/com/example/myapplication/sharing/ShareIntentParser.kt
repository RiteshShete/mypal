package com.example.myapplication.sharing

const val MAX_SHARE_CHARS = 20_000

data class SharedPayload(val text: String, val title: String?, val url: String?, val contentType: String)

private val URL_RE = Regex("""https?://[^\s<>"]+""")
private const val TRAILING = ".,;:!?)]}'\""

/** Pure parsing of a text share. Returns null for blank input. Shared text is untrusted data. */
fun parseSharedText(text: String?, subject: String?): SharedPayload? {
    val clean = text?.replace(Regex("[ \\t]+"), " ")?.replace(Regex("\\n{3,}"), "\n\n")?.trim()?.take(MAX_SHARE_CHARS)
    if (clean.isNullOrEmpty()) return null
    val url = URL_RE.find(clean)?.value?.trimEnd { it in TRAILING }
    return SharedPayload(clean, subject?.trim()?.takeIf { it.isNotEmpty() }, url, contentTypeFor(url))
}

private fun contentTypeFor(url: String?): String {
    val host = url?.substringAfter("://")?.substringBefore('/')?.removePrefix("www.")?.lowercase() ?: return "message"
    return when {
        host == "youtu.be" || host.endsWith("youtube.com") || host.endsWith("vimeo.com") -> "video_link"
        host.endsWith("spotify.com") || host.endsWith("podcasts.apple.com") || host.endsWith("pca.st") || host.endsWith("overcast.fm") -> "podcast_link"
        else -> "article"
    }
}
