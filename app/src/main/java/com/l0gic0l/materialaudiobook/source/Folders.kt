package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Track
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup

/** Folders on a web server: through WebDAV where it is spoken, and else through the list a browser would show. */
class Folders(private val http: Http) {
    internal class Item(val url: HttpUrl, val name: String, val folder: Boolean)

    internal suspend fun list(url: String): List<Item> {
        val at = (if (url.endsWith("/")) url else "$url/").toHttpUrlOrNull() ?: throw Trouble("That is not a web address.")
        val dav = http.propfind(at.toString())
        val items = if (dav != null) dav(dav, at) else html(http.text(at.toString()), at)
        return items.sortedWith(compareBy(naturally) { it.name })
    }

    /** The folders in a folder, and the books: all its files together, or each M4B when there are several that do not belong together. */
    suspend fun open(url: String): Leaf {
        val items = list(url)
        val doors = items.filter { it.folder }.map { Door(it.name, "", it.url.toString()) }
        val sounds = items.filter { !it.folder && it.name.isAudioName() }
        val cover = coverIn(items)
        val at = if (url.endsWith("/")) url else "$url/"
        val title = nameOf(at)
        val apart = sounds.size > 1 && sounds.all { it.name.extension() == "m4b" } && sounds.map { it.name.replace(Regex("[0-9]+"), "#") }.distinct().size > 1
        val books = when {
            sounds.isEmpty() -> emptyList()
            apart -> sounds.map { Hit(idOf("web", it.url.toString()), nameOf(it.name), "", null, origin = Origin.LINK, link = it.url.toString()) }
            else -> listOf(Hit(idOf("web", at), title, "", cover, origin = Origin.LINK, link = at))
        }
        return Leaf(title, doors, books)
    }

    /** All the audio in the folder at [url] as one book. */
    suspend fun book(url: String): Book {
        val items = list(url)
        val sounds = items.filter { !it.folder && it.name.isAudioName() }
        if (sounds.isEmpty()) throw Trouble(if (items.any { it.folder }) "There are only folders there. Paste the address of one with audio in it, or add the server under \"A server\"." else "There is no audio in that folder.")
        val at = if (url.endsWith("/")) url else "$url/"
        return Book(idOf("web", at), nameOf(at), cover = coverIn(items), origin = Origin.LINK, link = at, tracks = sounds.map { Track(nameOf(it.name), it.url.toString()) })
    }

    private fun coverIn(items: List<Item>): String? {
        val pictures = items.filter { !it.folder && it.name.extension() in setOf("jpg", "jpeg", "png", "webp") }
        return (pictures.firstOrNull { it.name.lowercase().let { n -> n.startsWith("cover") || n.startsWith("folder") } } ?: pictures.firstOrNull())?.url?.toString()
    }

    companion object {
        internal fun dav(xml: String, at: HttpUrl): List<Item> = readXml(xml).children.filter { it.plainName() == "response" }.mapNotNull { r ->
            val url = r.children.firstOrNull { it.plainName() == "href" }?.text?.let { at.resolve(it) } ?: return@mapNotNull null
            // The folder itself comes first in its own list.
            if (url.encodedPath.trimEnd('/') == at.encodedPath.trimEnd('/')) return@mapNotNull null
            fun has(n: Node): Boolean = n.plainName() == "collection" || n.children.any(::has)
            Item(url, url.pathSegments.last { it.isNotEmpty() }, has(r))
        }

        internal fun html(html: String, at: HttpUrl): List<Item> = Jsoup.parse(html, at.toString()).select("a[href]").mapNotNull { it.absUrl("href").toHttpUrlOrNull() }
            .map { it.newBuilder().query(null).fragment(null).build() }.distinct()
            // Only what lies right in this folder: neither the way up nor links to elsewhere.
            .filter { it.host == at.host && it.port == at.port && it.encodedPath.startsWith(at.encodedPath) && it.encodedPath.removePrefix(at.encodedPath).trimEnd('/').let { rest -> rest.isNotEmpty() && '/' !in rest } }
            .map { Item(it, it.pathSegments.last { s -> s.isNotEmpty() }, it.encodedPath.endsWith("/")) }

        private fun Node.plainName() = name.substringAfter(':')
    }
}
