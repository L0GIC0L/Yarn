package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.AppJson
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Track
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl

/** A book as a list of results shows it. */
data class Hit(val id: String, val title: String, val author: String, val cover: String?, val seconds: Double = 0.0, val origin: Origin = Origin.LIBRIVOX, val link: String = "")

enum class Order(val label: String, internal val by: String) {
    POPULAR("Popular", "downloads desc"), WEEK("This week", "week desc"), NEW("New", "publicdate desc"), TITLE("A to Z", "titleSorter asc")
}

enum class Genre(val label: String, internal val words: String) {
    MYSTERY("Mystery", "mystery OR detective"), SCIFI("Science fiction", "\"science fiction\""), ADVENTURE("Adventure", "adventure"), FANTASY("Fantasy", "fantasy OR fairy"),
    ROMANCE("Romance", "romance OR love"), HORROR("Horror", "horror OR ghost OR gothic"), HUMOR("Humor", "humor OR humour OR comedy"), HISTORY("History", "history"),
    PHILOSOPHY("Philosophy", "philosophy"), SCIENCE("Science", "science OR nature"), CHILDREN("For children", "children"), POETRY("Poetry", "poetry OR poems"),
    SHORT("Short stories", "\"short stories\""), BIOGRAPHY("Biography", "biography OR autobiography OR memoirs"), DRAMA("Drama", "drama OR play"),
}

enum class Tongue(val label: String, internal val words: String) {
    ANY("Any language", ""), ENGLISH("English", "eng OR English"), GERMAN("German", "ger OR deu OR German"), FRENCH("French", "fre OR fra OR French"), SPANISH("Spanish", "spa OR Spanish"),
    ITALIAN("Italian", "ita OR Italian"), DUTCH("Dutch", "dut OR nld OR Dutch"), PORTUGUESE("Portuguese", "por OR Portuguese"), RUSSIAN("Russian", "rus OR Russian"), CHINESE("Chinese", "chi OR zho OR Chinese"),
}

/** Where to look for books. */
enum class Place(val label: String) { LIBRIVOX("LibriVox"), YOUTUBE("YouTube") }

/** What to look for. With [free], YouTube shows only what is under a Creative Commons license. */
data class Wish(val words: String = "", val genre: Genre? = null, val tongue: Tongue = Tongue.ENGLISH, val order: Order = Order.POPULAR, val place: Place = Place.LIBRIVOX, val free: Boolean = false)

/** The recordings of LibriVox, all in the public domain, which the Internet Archive keeps. */
class Archive(private val http: Http, private val root: String = "https://archive.org") {
    suspend fun search(wish: Wish, page: Int = 1, rows: Int = 30): List<Hit> {
        val url = "$root/advancedsearch.php".toHttpUrl().newBuilder().addQueryParameter("q", queryOf(wish))
        for (f in listOf("identifier", "title", "creator", "runtime")) url.addQueryParameter("fl[]", f)
        url.addQueryParameter("sort[]", wish.order.by).addQueryParameter("rows", "$rows").addQueryParameter("page", "$page").addQueryParameter("output", "json")
        val answer = parse(http.text(url.build().toString())).obj("response") ?: throw Trouble("The Internet Archive gave no answer. Try again.")
        return answer["docs"]?.jsonArray.orEmpty().map { it.jsonObject }.mapNotNull { d ->
            val id = d.words("identifier") ?: return@mapNotNull null
            Hit(id, cleanTitle(d.words("title") ?: id), d.words("creator").orEmpty(), coverOf(id), secondsOf(d.words("runtime")), link = "$root/details/$id")
        }
    }

    /** Everything about one item. With [small] files, the 64 kbit/s ones are taken where there are any. */
    suspend fun book(id: String, small: Boolean = false): Book {
        val all = parse(http.text("$root/metadata/$id"))
        val about = all.obj("metadata") ?: throw Trouble("The Internet Archive has nothing by that name.")
        val files = all["files"]?.jsonArray.orEmpty().map { it.jsonObject }.filter { it.words("private") != "true" }
        val tracks = pick(files, small).map { f ->
            val name = f.words("name")!!
            Track(chapterTitle(f.words("title"), name), "$root/download/$id".toHttpUrl().newBuilder().apply { name.split('/').forEach { addPathSegment(it) } }.build().toString(), secondsOf(f.words("length")))
        }
        if (tracks.isEmpty()) throw Trouble("There is no audio in that item that can be played.")
        val librivox = "librivoxaudio" in about.list("collection")
        // The largest picture that came with the recording; the Archive's own is a thumbnail.
        val picture = files.filter { it.words("name").orEmpty().extension() in setOf("jpg", "jpeg", "png") && it.words("format")?.contains("Thumb") != true && !it.words("name")!!.startsWith("__ia") }.maxByOrNull { it.words("size")?.toLongOrNull() ?: 0 }?.words("name")
        return Book(
            id = "ia-$id", title = cleanTitle(about.words("title") ?: id), author = about.list("creator").joinToString(", "),
            about = about.list("description").joinToString("\n\n").plain(),
            cover = if (picture != null) "$root/download/$id".toHttpUrl().newBuilder().apply { picture.split('/').forEach { addPathSegment(it) } }.build().toString() else coverOf(id),
            // The metadata names no magnets, only this file.
            torrent = files.firstOrNull { it.words("format") == "Archive BitTorrent" }?.words("name")?.let { "$root/download/$id".toHttpUrl().newBuilder().addPathSegment(it).build().toString() },
            origin = if (librivox) Origin.LIBRIVOX else Origin.ARCHIVE, link = "$root/details/$id", tracks = tracks,
            narrator = Regex("(?i)read (?:in \\w+ )?by ([^.\\n<]{3,60})").find(about.list("description").joinToString(" ").plain())?.groupValues?.get(1)?.trim().orEmpty(),
            genres = about.list("subject").flatMap { it.split(';', ',') }.map { it.trim() }.filter { it.isNotEmpty() && it.lowercase() !in DULL }.distinct().take(8),
        )
    }

    private fun coverOf(id: String) = "$root/services/img/$id"

    companion object {
        private val DULL = setOf("librivox", "audiobook", "audiobooks", "audio book", "literature")

        internal fun queryOf(wish: Wish): String = buildList {
            add("collection:(librivoxaudio)")
            add("mediatype:(audio)")
            // What means something to the search engine is taken as a blank.
            val words = wish.words.replace(Regex("[+\\-&|!(){}\\[\\]^\"~*?:\\\\/]"), " ").trim().split(Regex("\\s+")).filter { it.isNotEmpty() && it !in setOf("AND", "OR", "NOT", "TO") }
            if (words.isNotEmpty()) words.joinToString(" AND ").let { add("(title:($it) OR creator:($it) OR subject:($it))") }
            wish.genre?.let { add("subject:(${it.words})") }
            if (wish.tongue != Tongue.ANY) add("language:(${wish.tongue.words})")
        }.joinToString(" AND ")

        /** One file for each part, all of the same kind, in order. */
        internal fun pick(files: List<JsonObject>, small: Boolean): List<JsonObject> {
            val audio = files.filter { it.words("name")?.isAudioName() == true && it.words("name")!!.extension() !in setOf("wav", "flac", "mp4", "webm") }
            val kinds = audio.groupBy { it.words("format").orEmpty() }
            val wanted = if (small) listOf("64Kbps MP3", "128Kbps MP3", "VBR MP3") else listOf("128Kbps MP3", "VBR MP3", "64Kbps MP3")
            val most = kinds.values.maxOfOrNull { it.size } ?: return emptyList()
            // A kind with only some of the parts is no use, nor is the whole book in one file beside its parts.
            val chosen = wanted.firstNotNullOfOrNull { kinds[it]?.takeIf { k -> k.size * 10 >= most * 9 } } ?: kinds.values.first { it.size == most }
            return chosen.sortedWith(compareBy(naturally) { it.words("name")!! })
        }

        /** "Emma (version 2)" stays, "Emma, by Jane Austen | LibriVox" does not need its end. */
        internal fun cleanTitle(title: String) = title.unescaped().replace(Regex("(?i)\\s*[|-]\\s*librivox.*$"), "").trim()
        private fun chapterTitle(title: String?, name: String) = title?.unescaped()?.replace(Regex("^\\d{1,3}\\s*[-.:]\\s*(?=\\D)"), "")?.trim()?.ifEmpty { null } ?: nameOf(name)

        /** The name of the item in an address of the Internet Archive, or in the page of LibriVox about it. */
        fun idIn(url: String): String? = Regex("^https?://(?:www\\.)?archive\\.org/(?:details|embed|metadata)/([^/?#]+)").find(url)?.groupValues?.get(1)
    }
}

internal fun parse(text: String): JsonObject = runCatching { AppJson.parseToJsonElement(text).jsonObject }.getOrElse { throw Trouble("The answer could not be read.", it) }
internal fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject
internal fun JsonObject.arr(key: String): List<JsonElement> = (get(key) as? JsonArray).orEmpty()

/** The text at [key]; the first one where there are several. */
internal fun JsonObject.words(key: String): String? = list(key).firstOrNull()
internal fun JsonObject.list(key: String): List<String> = when (val v = get(key)) {
    is JsonPrimitive -> listOfNotNull(v.contentOrNull)
    is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    else -> emptyList()
}
