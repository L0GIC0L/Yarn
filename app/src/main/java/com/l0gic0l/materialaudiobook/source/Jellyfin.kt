package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Chapter
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Source
import com.l0gic0l.materialaudiobook.data.Track
import java.net.URLEncoder
import java.time.Instant
import java.util.UUID
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Audiobooks of a Jellyfin server. Jellyfin knows every file as an item of its own, with its own place in it, so books of many
 * files are put together here and their place is taken apart again.
 */
internal class Jellyfin(private val http: Http) {
    suspend fun signIn(source: Source, name: String, password: String): Source {
        // Jellyfin has one sign-in for each device, so another phone needs another name.
        val device = source.device.ifEmpty { UUID.randomUUID().toString() }
        val answer = http.signIn("${source.url.trimEnd('/')}/Users/AuthenticateByName", buildJsonObject { put("Username", name); put("Pw", password) }.toString(), "Authorization" to words(device, null))
        val token = answer.words("AccessToken")
        val user = answer.obj("User")?.words("Id")
        if (token == null || user == null) throw Trouble("That address does not answer like Jellyfin.")
        return source.copy(token = token, user = user, device = device)
    }

    /** Every audiobook of the server, or those that have the words after "?q=" in their title or author. */
    suspend fun open(source: Source, path: String?): Leaf {
        val groups = booksOf(items(source, "recursive" to "true", "fields" to "ParentId"))
        // A book of files without an album goes by its folder.
        val nameless = groups.filter { it.size > 1 && it[0].words("Album") == null }.mapNotNull { it[0].words("ParentId") }.distinct()
        val folders = nameless.chunked(MANY).flatMap { items(source, "ids" to it.joinToString(","), type = null) }.associate { it.words("Id") to it.words("Name") }
        val root = source.url.trimEnd('/')
        val all = groups.map { files ->
            Hit(files[0].words("Id")!!, titleOf(files, folders[files[0].words("ParentId")]), authorOf(files), coverOf(files, root), files.sumOf { it.ticks("RunTimeTicks") } / 1e7, Origin.SERVER)
        }.sortedWith(compareBy(naturally) { it.title })
        val asked = path?.substringAfter("?q=", "").orEmpty().trim()
        return Leaf(source.name, books = all.filter { it.title.contains(asked, ignoreCase = true) || it.author.contains(asked, ignoreCase = true) }, search = "")
    }

    /** The book that the file [id] belongs to. */
    suspend fun book(source: Source, id: String): Book {
        val root = source.url.trimEnd('/')
        val parent = items(source, "ids" to id, "fields" to "ParentId", type = null).firstOrNull()?.words("ParentId") ?: throw Trouble("The server does not have that book any more.")
        val files = booksOf(items(source, "parentId" to parent, "fields" to "ParentId,Overview,Genres,Chapters")).firstOrNull { b -> b.any { it.words("Id") == id } } ?: throw Trouble("The server has no audio for that book.")
        val folder = if (files.size > 1 && files[0].words("Album") == null) items(source, "ids" to parent, type = null).firstOrNull()?.words("Name") else null
        val tracks = files.mapIndexed { i, f -> Track(f.words("Name") ?: "Part ${i + 1}", "$root/Audio/${f.words("Id")}/stream?static=true", f.ticks("RunTimeTicks") / 1e7) }
        val marks = files.flatMapIndexed { i, f -> f.arr("Chapters").mapNotNull { it as? JsonObject }.map { c -> Chapter(c.words("Name") ?: "Chapter", i, c.ticks("StartPositionTicks") / MILLI) }.ifEmpty { listOf(Chapter(tracks[i].title, i, 0)) } }
        return Book(
            id = idOf("abs", "${source.id}/${files[0].words("Id")}"), title = titleOf(files, folder), author = authorOf(files), about = files.firstNotNullOfOrNull { it.words("Overview") }?.plain().orEmpty(),
            cover = coverOf(files, root), origin = Origin.SERVER, link = "$root/web/#/details?id=${files[0].words("Id")}", tracks = tracks, genres = files[0].list("Genres").take(8), marks = if (marks.size > tracks.size) marks else emptyList(),
        )
    }

    /** Leaves the place on the file it is in. The files before it count as played, which is how other apps find the right one. */
    suspend fun report(source: Source, book: Book, elapsed: Long, finished: Boolean) {
        val spot = book.spotAt(elapsed)
        val now = Instant.now()
        val here = if (finished) book.tracks.size - 1 else spot.track
        val known = files(source, book)
        for (id in book.tracks.take(here).mapNotNull(::fileOf)) if (known[id]?.words("Played") != "true") tell(source, id, 0, true, now.minusSeconds(1))
        val last = fileOf(book.tracks.getOrNull(here) ?: return) ?: return
        tell(source, last, if (finished) 0 else spot.at * MILLI, finished, now)
    }

    /** The place is in the file that was played last, or at the start of the one after it when that one was heard to its end. */
    suspend fun heard(source: Source, book: Book): Heard? {
        val known = files(source, book)
        val (i, data) = book.tracks.mapIndexedNotNull { i, t -> known[fileOf(t)]?.let { i to it } }.filter { (_, d) -> d.words("LastPlayedDate") != null }.maxByOrNull { (i, d) -> d.date() + i } ?: return null
        val before = book.tracks.take(i).sumOf { (it.seconds * 1000).toLong() }
        if (data.words("Played") != "true") return Heard(before + data.ticks("PlaybackPositionTicks") / MILLI, data.date(), false)
        return if (i == book.tracks.size - 1) Heard(0, data.date(), true) else Heard(before + (book.tracks[i].seconds * 1000).toLong(), data.date(), false)
    }

    private fun JsonObject.date() = words("LastPlayedDate")?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L

    /** What the server knows of the person and each file of [book]. */
    private suspend fun files(source: Source, book: Book): Map<String, JsonObject> =
        book.tracks.mapNotNull(::fileOf).chunked(MANY).flatMap { items(source, "ids" to it.joinToString(","), type = null) }.mapNotNull { f -> f.obj("UserData")?.let { f.words("Id")!! to it } }.toMap()

    private suspend fun tell(source: Source, id: String, ticks: Long, played: Boolean, at: Instant) =
        http.send("POST", "${source.url.trimEnd('/')}/UserItems/$id/UserData?userId=${source.user}", buildJsonObject { put("PlaybackPositionTicks", ticks); put("Played", played); put("LastPlayedDate", at.toString()) }.toString())

    private suspend fun items(source: Source, vararg asked: Pair<String, String>, type: String? = "AudioBook"): List<JsonObject> {
        val url = "${source.url.trimEnd('/')}/Items".toHttpUrl().newBuilder().addQueryParameter("userId", source.user).addQueryParameter("limit", "$PAGE")
        if (type != null) url.addQueryParameter("includeItemTypes", type).addQueryParameter("sortBy", "SortName")
        for ((name, value) in asked) url.addQueryParameter(name, value)
        val all = ArrayList<JsonObject>()
        while (true) {
            val answer = parse(http.text(url.setQueryParameter("startIndex", "${all.size}").build().toString()))
            val new = answer.arr("Items").mapNotNull { it as? JsonObject }.filter { it.words("Id") != null }
            all += new
            if (new.isEmpty() || all.size >= (answer.words("TotalRecordCount")?.toIntOrNull() ?: 0)) return all
        }
    }

    companion object {
        private const val PAGE = 1000
        private const val MANY = 100

        /** Jellyfin counts time in ten-millionths of a second. */
        private const val MILLI = 10_000L

        fun words(device: String, token: String?): String =
            listOfNotNull("Client" to "Material Audiobook", "Device" to "Android", "DeviceId" to device, "Version" to "1.0", token?.let { "Token" to it }).joinToString(", ", "MediaBrowser ") { (k, v) -> "$k=\"${URLEncoder.encode(v, "UTF-8").replace("+", "%20")}\"" }

        private fun JsonObject.ticks(key: String) = words(key)?.toLongOrNull() ?: 0L

        private fun fileOf(track: Track): String? = track.url.substringAfter("/Audio/", "").substringBefore('/').ifEmpty { null }

        private val PART = Regex("^\\d|\\b(chapter|part|disc|disk|cd|track|kapitel|teil)\\s*\\d", RegexOption.IGNORE_CASE)

        /** Files of one folder and album are a book. Without an album, only names that count parts belong together, as a folder can also hold all the books of an author. */
        internal fun booksOf(items: List<JsonObject>): List<List<JsonObject>> = items.groupBy { f ->
            f.words("ParentId").orEmpty() to (f.words("Album") ?: if (PART.containsMatchIn(f.words("Name").orEmpty())) "" else "/${f.words("Id")}")
        }.values.map { files ->
            val places = files.map { (it.words("ParentIndexNumber")?.toIntOrNull() ?: 1) to it.words("IndexNumber")?.toIntOrNull() }
            // Numbers are only worth something when every file has one of its own.
            if (places.none { it.second == null } && places.toSet().size == files.size) files.sortedWith(compareBy({ it.words("ParentIndexNumber")?.toIntOrNull() ?: 1 }, { it.words("IndexNumber")!!.toInt() }))
            else files.sortedWith(compareBy(naturally) { it.words("Name").orEmpty() })
        }

        private fun titleOf(files: List<JsonObject>, folder: String?) = files[0].words("Album") ?: folder.takeIf { files.size > 1 } ?: files[0].words("Name") ?: "Untitled"
        private fun authorOf(files: List<JsonObject>) = files[0].words("AlbumArtist") ?: files[0].list("Artists").joinToString(", ")

        /** The picture in a file, or the one that lies in its folder. */
        private fun coverOf(files: List<JsonObject>, root: String): String? =
            (files.firstOrNull { it.obj("ImageTags")?.words("Primary") != null }?.words("Id") ?: files[0].words("ParentId"))?.let { "$root/Items/$it/Images/Primary?maxHeight=1000" }
    }
}
