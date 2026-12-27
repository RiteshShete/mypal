package com.example.myapplication.ui.components

import com.example.myapplication.ui.theme.AppIcons
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.myapplication.ui.theme.AppTheme
import com.example.myapplication.ui.theme.Category
import com.example.myapplication.ui.theme.IconSize
import com.example.myapplication.ui.theme.Radius

/**
 * What a saved item is, as people name it. Several kinds share one category colour (a reel is a video, a newsletter is
 * reading), so the palette stays calm while the icon and label still tell them apart.
 */
enum class Kind(val label: String, val category: Category) {
    Document("Document", Category.Documents), Video("Video", Category.Videos), Reel("Reel", Category.Videos),
    Podcast("Podcast", Category.Podcasts), Article("Article", Category.Articles), Blog("Blog post", Category.Articles),
    Newsletter("Newsletter", Category.Articles), Post("Social post", Category.Messages), Event("Event", Category.Events),
    Message("Message", Category.Messages),
}

private val DOC_EXT = Regex("""\.(pdf|docx?|pptx?|xlsx?|odt|epub|key)$""")
private val URL_IN_TEXT = Regex("""https?://\S+""")

/**
 * Detects the kind from the link and the words around it, at display time, so items saved before this existed are named too.
 * The stored contentType is only the share-time guess (video / podcast / article / message).
 */
fun kindOf(contentType: String, url: String?, title: String?, text: String?): Kind {
    val u = url?.lowercase().orEmpty()
    val host = u.substringAfter("://").substringBefore('/').removePrefix("www.").removePrefix("m.")
    val path = u.substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#')
    val words = listOfNotNull(title, text?.replace(URL_IN_TEXT, " ")).joinToString(" ").lowercase()
    fun said(vararg w: String) = w.any { Regex("""\b${Regex.escape(it)}\b""").containsMatchIn(words) }
    fun on(vararg h: String) = h.any { host == it || host.endsWith(".$it") }
    return when {
        DOC_EXT.containsMatchIn(path) || on("docs.google.com", "drive.google.com", "notion.so", "notion.site", "scribd.com", "slideshare.net", "dropbox.com") -> Kind.Document
        path.startsWith("reel") || path.startsWith("shorts/") || on("tiktok.com") -> Kind.Reel
        contentType == "podcast_link" || on("anchor.fm", "podcasters.spotify.com", "podbean.com", "buzzsprout.com") || said("podcast") -> Kind.Podcast
        contentType == "video_link" -> Kind.Video
        on("lu.ma", "luma.com", "meetup.com", "devfolio.co", "unstop.com", "konfhub.com", "townscript.com", "allevents.in") || host.contains("eventbrite.") -> Kind.Event
        on("substack.com", "beehiiv.com", "buttondown.email", "buttondown.com", "mailchi.mp", "convertkit.com", "kit.com") || "newsletter" in u || said("newsletter") -> Kind.Newsletter
        on("instagram.com", "x.com", "twitter.com", "threads.net", "facebook.com") || (on("linkedin.com") && (path.startsWith("posts/") || path.startsWith("feed/"))) -> Kind.Post
        on("medium.com", "dev.to", "hashnode.dev", "blogspot.com", "wordpress.com", "ghost.io") || host.startsWith("blog.") || path.startsWith("blog/") || "/blog/" in path || said("blog", "blog post") -> Kind.Blog
        url == null -> Kind.Message
        else -> Kind.Article
    }
}

/** The kind of a saved item: its link (or the first link in what was shared), its title and its text. */
fun com.example.myapplication.data.ResourceEntity.kind(): Kind =
    kindOf(contentType, canonicalUrl ?: URL_IN_TEXT.find(originalShareText)?.value, title, originalShareText)

/** Maps a ResourceEntity.contentType to its category (share-time guess only; prefer [kind]). */
fun categoryForContentType(t: String) = when (t) { "video_link" -> Category.Videos; "podcast_link" -> Category.Podcasts; "article" -> Category.Articles; else -> Category.Messages }

@Composable
fun Kind.icon(): ImageVector = when (this) {
    Kind.Document -> AppIcons.Description; Kind.Video -> AppIcons.PlayCircle; Kind.Reel -> AppIcons.Reel; Kind.Podcast -> AppIcons.Headphones
    Kind.Article -> AppIcons.Article; Kind.Blog -> AppIcons.EditNote; Kind.Newsletter -> AppIcons.Mail; Kind.Post -> AppIcons.AtSign
    Kind.Event -> AppIcons.Event; Kind.Message -> AppIcons.ChatBubble
}

fun Category.label() = when (this) {
    Category.Documents -> "Document"; Category.Videos -> "Video"; Category.Articles -> "Article"; Category.Events -> "Event"
    Category.Podcasts -> "Podcast"; Category.Messages -> "Message"; Category.Learning -> "Learning task"
}

@Composable
fun Category.icon(): ImageVector = when (this) {
    Category.Documents -> AppIcons.Description; Category.Videos -> AppIcons.PlayCircle; Category.Articles -> AppIcons.Article
    Category.Events -> AppIcons.Event; Category.Podcasts -> AppIcons.Headphones; Category.Messages -> AppIcons.ChatBubble; Category.Learning -> AppIcons.School
}

/** One icon per event type, so a hackathon and a webinar differ by shape and label while sharing the single Events colour. */
@Composable
fun eventKindIcon(kind: String): ImageVector = when (kind) {
    "hackathon" -> AppIcons.Code; "webinar" -> AppIcons.Videocam; "workshop" -> AppIcons.Build; "design_session" -> AppIcons.Palette
    "conference" -> AppIcons.Groups; "meetup" -> AppIcons.People; "college_event" -> AppIcons.School; "course" -> AppIcons.MenuBook
    "lecture" -> AppIcons.Mic; else -> AppIcons.Event
}

/** The one tag for "what kind of thing is this": kind icon and label on its category tint. A tag, not a button: it does nothing on tap. */
@Composable
fun CategoryChip(kind: Kind) {
    val t = AppTheme.colors.category(kind.category)
    SuggestionChip(onClick = {}, label = { Text(kind.label) }, icon = { Icon(kind.icon(), null, Modifier.size(IconSize.inline), tint = t.fg) },
        shape = Radius.small, border = null,
        colors = SuggestionChipDefaults.suggestionChipColors(containerColor = t.bg, labelColor = t.fg, iconContentColor = t.fg))
}
