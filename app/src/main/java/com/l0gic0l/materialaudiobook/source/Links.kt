package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Track
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Turns an address into a book. It understands audio files, feeds, playlists, audiobook manifests, items of the Internet
 * Archive, YouTube, folders of files, and any page about a book.
 */
class Links(private val http: Http, private val archive: Archive, private val youtube: YouTube, private val folders: Folders) {
    suspend fun book(typed: String, small: Boolean = false): Book {
        val url = addressIn(typed) ?: throw Trouble("That is not a web address.")
        Archive.idIn(url)?.let { return archive.book(it, small) }
        if (YouTube.knows(url)) return youtube.book(url)
        val answer = try {
            http.open(url)
        } catch (e: Locked) {
            throw e
        } catch (e: Trouble) {
            // A folder of WebDAV cannot be opened like a page.
            return runCatching { folders.book(url) }.getOrNull() ?: throw e
        }
        // LibriVox keeps its audio at the Internet Archive, and links to it.
        if (answer.url.host.removePrefix("www.") == "librivox.org" && answer.text != null) ITEM.find(answer.text)?.groupValues?.get(1)?.let { return archive.book(it, small) }
        for (name in listOf("Audiobookshelf", "Jellyfin")) if (answer.text != null && "<title>$name" in answer.text.take(8000)) throw Trouble("That is a server with $name. Add it under \"A server\" to see its books.")
        return read(answer, deep = true)
    }

    private suspend fun read(answer: Answer, deep: Boolean): Book {
        val at = answer.url
        val text = answer.text
        return when {
            text == null && (answer.type.startsWith("audio/") || at.toString().isAudioName() || answer.name?.isAudioName() == true) -> single(at, answer.name ?: at.toString())
            text == null -> throw Trouble("That address leads to a file that is not audio.")
            text.trimStart().startsWith("#EXTM3U") || "mpegurl" in answer.type || at.toString().extension() in setOf("m3u", "m3u8") -> m3u(text, at)
            text.trimStart().startsWith("[playlist]", ignoreCase = true) || at.toString().extension() == "pls" -> pls(text, at)
            text.trimStart().startsWith("{") -> manifest(text, at)
            // Some servers call every file text.
            at.toString().isAudioName() && "<" !in text.take(200) -> single(at)
            Feeds.looksLikeFeed(text) && "<html" !in text.take(1000).lowercase() -> Feeds.book(text, at)
            else -> page(text, at, deep)
        }
    }

    private fun single(at: HttpUrl, name: String = at.toString()) = Book(idOf("link", at.toString()), nameOf(name), origin = Origin.LINK, link = at.toString(), tracks = listOf(Track(nameOf(name), at.toString())))

    private fun listed(tracks: List<Track>, at: HttpUrl, title: String = nameOf(at.toString()).removeSuffix(".m3u8").removeSuffix(".m3u").removeSuffix(".pls"), cover: String? = null, author: String = ""): Book {
        if (tracks.isEmpty()) throw Trouble("There is no audio in that list.")
        return Book(idOf("link", at.toString()), title.ifEmpty { at.host }, author, cover = cover, origin = Origin.LINK, link = at.toString(), tracks = tracks)
    }

    internal fun m3u(text: String, at: HttpUrl): Book {
        // A stream cut into pieces of a few seconds is one track, not a thousand.
        if ("#EXT-X-" in text) return single(at)
        var name: String? = null
        var seconds = 0.0
        val tracks = ArrayList<Track>()
        for (line in text.lines().map { it.trim() }) when {
            line.startsWith("#EXTINF:") -> { seconds = line.substringAfter(':').substringBefore(',').trim().substringBefore(' ').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0; name = line.substringAfter(',', "").trim().ifEmpty { null } }
            line.isEmpty() || line.startsWith("#") -> {}
            else -> { at.resolve(line)?.toString()?.let { tracks += Track(name ?: nameOf(it), it, seconds) }; name = null; seconds = 0.0 }
        }
        return listed(tracks, at)
    }

    internal fun pls(text: String, at: HttpUrl): Book {
        val fields = text.lines().mapNotNull { l -> l.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim().lowercase() to it[1].trim() } }.toMap()
        val tracks = fields.keys.filter { it.startsWith("file") }.mapNotNull { it.drop(4).toIntOrNull() }.sorted().mapNotNull { n ->
            at.resolve(fields.getValue("file$n"))?.toString()?.let { Track(fields["title$n"] ?: nameOf(it), it, fields["length$n"]?.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0) }
        }
        return listed(tracks, at)
    }

    /** The Readium manifest that audiobook libraries hand out. */
    internal fun manifest(text: String, at: HttpUrl): Book {
        val m = parse(text)
        val about = m.obj("metadata")
        fun name(key: String) = about?.words(key) ?: about?.obj(key)?.words("name") ?: about?.arr(key)?.firstNotNullOfOrNull { (it as? kotlinx.serialization.json.JsonObject)?.words("name") }
        val tracks = m.arr("readingOrder").mapNotNull { it as? kotlinx.serialization.json.JsonObject }.mapIndexedNotNull { i, t ->
            t.words("href")?.let { at.resolve(it) }?.let { Track(t.words("title") ?: "Part ${i + 1}", it.toString(), t.words("duration")?.toDoubleOrNull() ?: 0.0) }
        }
        if (tracks.isEmpty()) throw Trouble("There is no audiobook at that address.")
        val cover = (m.arr("resources") + m.arr("links")).mapNotNull { it as? kotlinx.serialization.json.JsonObject }.firstOrNull { "cover" in it.list("rel") }?.words("href")?.let { at.resolve(it)?.toString() }
        return listed(tracks, at, about?.words("title") ?: at.host, cover, name("author").orEmpty()).copy(narrator = name("narrator").orEmpty(), about = about?.words("description")?.plain().orEmpty())
    }

    /** A page about a book. Without audio on it, the book has no tracks yet, and the person can add files of their own. */
    private suspend fun page(html: String, at: HttpUrl, deep: Boolean): Book {
        val l = Pages.read(html, at)
        val folder = l.title.startsWith("Index of ") || l.title.startsWith("Directory listing for ")
        // A page that names its own feed knows best, but the feed of a whole site is not the book on this page.
        if (deep && l.feed != null) runCatching { read(http.open(l.feed), deep = false) }.getOrNull()?.takeIf { it.tracks.size >= l.sounds.size && (it.tracks.map { t -> t.url }.containsAll(l.sounds)) && (l.sounds.isNotEmpty() || it.title.equals(l.title, true)) }?.let { return it }
        // The same recording in several formats is one recording.
        val best = l.sounds.groupBy { it.extension() }.values.maxByOrNull { it.size }.orEmpty().sortedWith(naturally)
        return Book(
            idOf("link", at.toString()), if (folder) nameOf(at.toString()) else l.title, if (folder) "" else l.author, l.narrator, l.about, l.cover, Origin.LINK, at.toString(),
            best.map { Track(nameOf(it), it) },
        )
    }

    companion object {
        private val ITEM = Regex("https?://(?:www\\.)?archive\\.org/details/([\\w.-]+)")

        /** The first address in what was typed or shared, with https:// put in front where nothing was. */
        fun addressIn(text: String): String? {
            Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(text)?.value?.trimEnd('.', ',', ')', '>', '"')?.let { return it.toHttpUrlOrNull()?.toString() }
            val t = text.trim()
            val host = t.substringBefore('/').substringAfterLast('@')
            if (t.isEmpty() || t.any { it.isWhitespace() } || "://" in t || '.' !in host && !Regex("[^:?]+:\\d+").matches(host)) return null
            return "${if (isHome(host.substringBefore(':'))) "http" else "https"}://$t".toHttpUrlOrNull()?.toString()
        }

        /** Whether a host is in the person's own network, where servers mostly speak plain http. */
        internal fun isHome(host: String): Boolean {
            if ('.' !in host || listOf(".local", ".lan", ".home", ".internal", ".home.arpa").any { host.endsWith(it) }) return true
            val n = host.split('.').map { it.toIntOrNull() ?: return false }
            return n.size == 4 && (n[0] == 10 || n[0] == 127 || n[0] == 192 && n[1] == 168 || n[0] == 172 && n[1] in 16..31 || n[0] == 100 && n[1] in 64..127)
        }
    }
}
