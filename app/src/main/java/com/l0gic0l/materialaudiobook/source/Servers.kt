package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Chapter
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Source
import com.l0gic0l.materialaudiobook.data.SourceKind
import com.l0gic0l.materialaudiobook.data.Track
import java.io.IOException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A page of something to look through: further pages, and books. With a [search], the path "[search]?q=words" finds some of them. */
data class Leaf(val title: String, val doors: List<Door> = emptyList(), val books: List<Hit> = emptyList(), val next: String? = null, val search: String? = null)

/** A way to another page. */
data class Door(val title: String, val about: String, val path: String)

/** How far someone is in a book, [at] when and in milliseconds from its start. */
data class Heard(val elapsed: Long, val at: Long, val finished: Boolean)

/** Looks through the places a person added: servers with Audiobookshelf or Jellyfin, folders and OPDS catalogs. */
class Servers(private val http: Http, private val links: Links, private val folders: Folders) {
    private val jellyfin = Jellyfin(http)

    /** Trades a name and a password for what the server wants to see from then on. The password is not kept. */
    suspend fun signIn(source: Source, name: String, password: String): Source = when (source.kind) {
        SourceKind.JELLYFIN -> jellyfin.signIn(source, name, password)
        SourceKind.SHELF -> {
            val json = buildJsonObject { put("username", name); put("password", password) }.toString()
            val user = http.signIn("${source.url.trimEnd('/')}/login", json, "x-return-tokens" to "true").obj("user")
            // Before version 2.26 there was only the one token, which does not run out.
            val token = user?.words("accessToken") ?: user?.words("token")
            if (user == null || token == null) throw Trouble("That address does not answer like Audiobookshelf.")
            source.copy(token = token, renew = user.words("refreshToken").orEmpty())
        }
        else -> source.copy(user = name, token = password)
    }

    /** Opens a page of [source]; its first one without a [path]. */
    suspend fun open(source: Source, path: String? = null): Leaf = when (source.kind) {
        SourceKind.SHELF -> shelf(source, path)
        SourceKind.JELLYFIN -> jellyfin.open(source, path)
        SourceKind.OPDS -> Opds.read(http.open(path ?: source.url))
        SourceKind.FOLDER -> folders.open(path ?: source.url).let { if (path == null) it.copy(title = source.name) else it }
    }

    suspend fun book(source: Source, hit: Hit): Book = when (source.kind) {
        SourceKind.SHELF -> shelfBook(source, hit.id)
        SourceKind.JELLYFIN -> jellyfin.book(source, hit.id)
        SourceKind.OPDS -> links.book(hit.link).let { b -> b.copy(title = hit.title, author = hit.author.ifEmpty { b.author }, cover = hit.cover ?: b.cover, origin = Origin.CATALOG) }
        SourceKind.FOLDER -> (if (hit.link.endsWith("/")) folders.book(hit.link) else links.book(hit.link)).copy(title = hit.title)
    }

    private suspend fun shelf(source: Source, path: String?): Leaf {
        val root = source.url.trimEnd('/')
        if (path == null) {
            val all = parse(http.text("$root/api/libraries")).arr("libraries").mapNotNull { it as? JsonObject }.filter { it.words("mediaType") != "podcast" }
            val doors = all.mapNotNull { l -> l.words("id")?.let { Door(l.words("name") ?: "Library", "Books", "$it?page=0") } }
            return if (doors.size == 1) shelf(source, doors[0].path).copy(title = source.name) else Leaf(source.name, doors)
        }
        val id = path.substringBefore('?')
        if ("?q=" in path) {
            val found = parse(http.text("$root/api/libraries/$id/search".toHttpUrl().newBuilder().addQueryParameter("q", path.substringAfter("?q=")).addQueryParameter("limit", "$PAGE").build().toString()))
            return Leaf(source.name, books = found.arr("book").mapNotNull { (it as? JsonObject)?.obj("libraryItem")?.let { b -> hit(b, root) } }, search = id)
        }
        val page = path.substringAfter("page=", "0").toIntOrNull() ?: 0
        val answer = parse(http.text("$root/api/libraries/$id/items?limit=$PAGE&page=$page&sort=media.metadata.title&minified=1"))
        val books = answer.arr("results").mapNotNull { (it as? JsonObject)?.let { b -> hit(b, root) } }
        val more = (page + 1) * PAGE < (answer.words("total")?.toIntOrNull() ?: 0)
        return Leaf(source.name, books = books, next = if (more) "$id?page=${page + 1}" else null, search = id)
    }

    private fun hit(item: JsonObject, root: String): Hit? {
        val media = item.obj("media") ?: return null
        val about = media.obj("metadata") ?: return null
        // A book can be there to read only.
        if ((media.words("numTracks")?.toIntOrNull() ?: 1) == 0) return null
        val key = item.words("id") ?: return null
        val author = about.words("authorName") ?: about.arr("authors").mapNotNull { (it as? JsonObject)?.words("name") }.joinToString(", ")
        return Hit(key, about.words("title") ?: "Untitled", author, "$root/api/items/$key/cover", media.words("duration")?.toDoubleOrNull() ?: 0.0, Origin.SERVER)
    }

    private suspend fun shelfBook(source: Source, id: String): Book {
        val root = source.url.trimEnd('/')
        return shelfBook(parse(http.text("$root/api/items/$id?expanded=1")), root, source.id)
    }

    /** Tells the server how far the person is, for its other apps. */
    suspend fun report(source: Source, book: Book, elapsed: Long, finished: Boolean) {
        if (source.kind == SourceKind.JELLYFIN) return jellyfin.report(source, book, elapsed, finished)
        val length = book.length / 1000.0
        val item = book.link.substringAfterLast('/')
        http.send("PATCH", "${source.url.trimEnd('/')}/api/me/progress/$item", buildJsonObject {
            put("currentTime", elapsed / 1000.0); put("duration", length); put("isFinished", finished)
            put("progress", if (finished) 1.0 else if (length > 0) (elapsed / 1000.0 / length).coerceIn(0.0, 1.0) else 0.0)
        }.toString())
    }

    /** How far another app told the server the person is; null if none did, or it can't be reached. */
    suspend fun heard(source: Source, book: Book): Heard? = try {
        if (source.kind == SourceKind.JELLYFIN) jellyfin.heard(source, book)
        else parse(http.text("${source.url.trimEnd('/')}/api/me/progress/${book.link.substringAfterLast('/')}")).let { p ->
            p.words("currentTime")?.toDoubleOrNull()?.let { Heard((it * 1000).toLong(), p.words("lastUpdate")?.toLongOrNull() ?: 0L, p.words("isFinished") == "true") }
        }
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        private const val PAGE = 50

        internal fun shelfBook(item: JsonObject, root: String, source: String): Book {
            val media = item.obj("media") ?: throw Trouble("The server has no audio for that book.")
            val about = media.obj("metadata") ?: JsonObject(emptyMap())
            val files = media.arr("tracks").mapNotNull { it as? JsonObject }
            val tracks = files.mapIndexedNotNull { i, t ->
                // Addresses begin at the root of the host, and carry its base path when it has one.
                val at = t.words("contentUrl")?.let { u -> "$root/".toHttpUrl().let { r -> if (u.startsWith("/") && !u.startsWith(r.encodedPath)) "$root$u".toHttpUrlOrNull() else r.resolve(u) } } ?: return@mapIndexedNotNull null
                Track(nameOf(t.words("title") ?: "Part ${i + 1}"), at.toString(), t.words("duration")?.toDoubleOrNull() ?: 0.0)
            }
            if (tracks.isEmpty()) throw Trouble("The server has no audio for that book.")
            val id = item.words("id").orEmpty()
            // A book can be in several; the first is the main one.
            val series = about.arr("series").firstNotNullOfOrNull { it as? JsonObject }
            val book = Book(
                id = idOf("abs", "$source/$id"), title = about.words("title") ?: "Untitled",
                author = about.words("authorName") ?: about.arr("authors").mapNotNull { (it as? JsonObject)?.words("name") }.joinToString(", "),
                narrator = about.words("narratorName") ?: about.list("narrators").joinToString(", "), about = about.words("description")?.plain().orEmpty(), cover = "$root/api/items/$id/cover",
                origin = Origin.SERVER, link = "$root/item/$id", tracks = tracks, genres = about.list("genres").take(8),
            ).let { b -> series?.words("name")?.let { b.copy(series = it, number = series.words("sequence")?.toDoubleOrNull()) } ?: b }
            // Its chapters count from the start of the book.
            val marks = media.arr("chapters").mapNotNull { it as? JsonObject }.mapNotNull { c -> c.words("start")?.toDoubleOrNull()?.let { s -> book.spotAt((s * 1000).toLong()).let { Chapter(c.words("title") ?: "Chapter", it.track, it.at) } } }
            // A track that no chapter starts in goes on with the one before.
            return if (marks.isNotEmpty() && marks.first().let { it.track == 0 }) book.copy(marks = marks) else book
        }
    }
}

/** Catalogs in OPDS 1 (Atom) and 2 (JSON). Only what can be listened to is shown. */
internal object Opds {
    private const val GET = "http://opds-spec.org/acquisition"

    fun read(answer: Answer): Leaf {
        val text = answer.text?.trimStart() ?: throw Trouble("That address is not a catalog.")
        val at = answer.url
        return if (text.startsWith("{")) json(parse(text), at) else if (Feeds.looksLikeFeed(text)) atom(readXml(text), at) else throw Trouble("That address is not a catalog.")
    }

    private fun sound(type: String?, href: String) = type.orEmpty().let { it.startsWith("audio/") || "audiobook+json" in it } || href.isAudioName()

    private fun atom(feed: Node, at: okhttp3.HttpUrl): Leaf {
        val doors = ArrayList<Door>()
        val books = ArrayList<Hit>()
        for (e in feed.all("entry")) {
            val links = e.all("link").filter { it["href"] != null }
            val title = e.words("title")?.plain() ?: continue
            fun full(n: Node) = at.resolve(n["href"]!!)?.toString()
            val audio = links.firstOrNull { it["rel"].orEmpty().startsWith(GET) && sound(it["type"], it["href"]!!) }
            if (audio != null) {
                val picture = links.firstOrNull { it["rel"] == "http://opds-spec.org/image" } ?: links.firstOrNull { it["rel"] == "http://opds-spec.org/image/thumbnail" }
                full(audio)?.let { books += Hit(idOf("opds", it), title, e.first("author")?.words("name").orEmpty(), picture?.let(::full), origin = Origin.CATALOG, link = it) }
            } else if (links.none { it["rel"].orEmpty().startsWith(GET) }) {
                links.firstOrNull { "atom+xml" in it["type"].orEmpty() && it["rel"] != "self" }?.let(::full)?.let { doors += Door(title, e.words("content", "summary")?.plain().orEmpty(), it) }
            }
        }
        return Leaf(feed.words("title")?.plain() ?: at.host, doors, books, feed.all("link").firstOrNull { it["rel"] == "next" }?.get("href")?.let { at.resolve(it)?.toString() })
    }

    private fun json(feed: JsonObject, at: okhttp3.HttpUrl): Leaf {
        fun objects(o: JsonObject, key: String) = o.arr(key).mapNotNull { it as? JsonObject }
        fun doors(o: JsonObject) = objects(o, "navigation").mapNotNull { n -> n.words("href")?.let { at.resolve(it) }?.let { Door(n.words("title") ?: "More", "", it.toString()) } }
        fun books(o: JsonObject) = objects(o, "publications").mapNotNull { p ->
            val about = p.obj("metadata") ?: return@mapNotNull null
            val get = objects(p, "links").firstOrNull { l -> l.words("href")?.let { sound(l.words("type"), it) } == true }?.words("href")?.let { at.resolve(it)?.toString() } ?: return@mapNotNull null
            val author = about.words("author") ?: about.obj("author")?.words("name") ?: objects(about, "author").firstNotNullOfOrNull { it.words("name") }
            Hit(idOf("opds", get), about.words("title") ?: "Untitled", author.orEmpty(), objects(p, "images").firstNotNullOfOrNull { it.words("href") }?.let { at.resolve(it)?.toString() }, about.words("duration")?.toDoubleOrNull() ?: 0.0, Origin.CATALOG, get)
        }
        val groups = objects(feed, "groups")
        return Leaf(
            feed.obj("metadata")?.words("title") ?: at.host, doors(feed) + groups.flatMap(::doors), books(feed) + groups.flatMap(::books),
            objects(feed, "links").firstOrNull { "next" in it.list("rel") }?.words("href")?.let { at.resolve(it)?.toString() },
        )
    }
}
