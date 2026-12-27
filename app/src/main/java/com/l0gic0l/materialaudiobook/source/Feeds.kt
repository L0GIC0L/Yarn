package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Track
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import okhttp3.HttpUrl

/** RSS and Atom feeds: podcasts, and the books of LibriVox, which has a feed for each. */
object Feeds {
    fun looksLikeFeed(text: String): Boolean = text.take(4000).let { "<rss" in it || "<rdf:RDF" in it || "<feed" in it }

    internal fun book(text: String, at: HttpUrl): Book {
        val root = readXml(text)
        val channel = root.first("channel") ?: root
        val items = channel.all("item").ifEmpty { root.all("item") }.ifEmpty { channel.all("entry") }
        class Episode(val track: Track, val number: Int?, val day: Long?)
        val episodes = items.mapNotNull { item ->
            val sound = item.all("enclosure").firstOrNull { it.isSound("url") }?.get("url")
                ?: item.all("link").firstOrNull { it["rel"] == "enclosure" && it.isSound("href") }?.get("href")
                ?: item.all("media:content").firstOrNull { it.isSound("url") }?.get("url")
                ?: return@mapNotNull null
            val url = at.resolve(sound.trim())?.toString() ?: return@mapNotNull null
            val season = item.words("itunes:season")?.toIntOrNull() ?: 0
            Episode(
                Track(item.words("title", "itunes:title")?.plain() ?: nameOf(url), url, secondsOf(item.words("itunes:duration")), guid = item.words("guid", "id").orEmpty(), day = dayOf(item.words("pubDate", "published", "updated")) ?: 0),
                item.words("itunes:episode")?.toIntOrNull()?.let { season * 10_000 + it }, dayOf(item.words("pubDate", "published", "updated")),
            )
        }.distinctBy { it.track.url }.distinctBy { it.track.key }
        if (episodes.isEmpty()) throw Trouble("That feed has no audio in it.")
        // Most feeds do not say what they are, or say it wrongly. Stories are heard from the start all the same.
        val kinds = channel.all("itunes:category").flatMap { listOf(it) + it.all("itunes:category") }.mapNotNull { it["text"] }.distinct()
        val show = !channel.words("itunes:type").equals("serial", ignoreCase = true) && kinds.isNotEmpty() && kinds.none { it in Podcasts.STORIES } && "librivox" !in at.host && episodes.all { it.day != null }
        // Podcasts put the newest first; a book is heard from the start.
        val ordered = when {
            !show && episodes.all { it.number != null } && episodes.distinctBy { it.number }.size == episodes.size -> episodes.sortedBy { it.number }
            episodes.all { it.day != null } && episodes.distinctBy { it.day }.size > 1 -> episodes.withIndex().sortedWith(compareBy({ it.value.day }, { -it.index })).map { it.value }
            else -> episodes
        }
        val cover = channel.first("itunes:image")?.get("href") ?: channel.first("image")?.words("url") ?: channel.words("logo", "icon")
        return Book(
            id = idOf("feed", at.toString()), title = channel.words("title")?.plain() ?: at.host, author = (channel.words("itunes:author") ?: channel.first("author")?.words("name"))?.plain().orEmpty(),
            about = channel.words("description", "itunes:summary", "subtitle")?.plain().orEmpty(), cover = cover?.let { at.resolve(it)?.toString() }, origin = Origin.FEED, link = at.toString(),
            tracks = ordered.map { it.track }, genres = kinds.take(6), show = show,
        )
    }

    private fun Node.isSound(address: String) = this["type"].orEmpty().startsWith("audio") || this["medium"] == "audio" || this[address].orEmpty().isAudioName()

    private fun dayOf(text: String?): Long? = text?.let { t ->
        runCatching { OffsetDateTime.parse(t.replace(Regex("\\s*GMT$|\\s*UTC$"), " +0000"), DateTimeFormatter.RFC_1123_DATE_TIME) }.recoverCatching { OffsetDateTime.parse(t) }.getOrNull()?.toEpochSecond()
    }
}
