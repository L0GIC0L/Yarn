package com.l0gic0l.materialaudiobook.data

import kotlinx.serialization.Serializable

/** Where a book came from. */
enum class Origin(val label: String) {
    LIBRIVOX("LibriVox"), ARCHIVE("Internet Archive"), FEED("Feed"), LINK("Link"), DEVICE("This device"), YOUTUBE("YouTube"), SERVER("Your server"), CATALOG("Catalog")
}

/** One audio file of a book. */
@Serializable
data class Track(
    val title: String,
    /** An address on the web, or a content:// one of a file on the device. */
    val url: String,
    /** 0 while nobody has said how long it is. */
    val seconds: Double = 0.0,
    /** The name of the downloaded copy in the folder of the book, or its content:// address when that folder is outside the app. */
    val file: String? = null,
    val bytes: Long = 0,
    /** [url] is a web page that yt-dlp has to fetch the audio from, so it only plays once downloaded. */
    val page: Boolean = false,
    /** The copy came by itself ahead of listening, and goes again after it. */
    val ahead: Boolean = false,
) {
    val onDevice: Boolean get() = file != null || url.startsWith("content:") || url.startsWith("file:")
}

/** A chapter that starts [at] milliseconds into a track. */
@Serializable
data class Chapter(val title: String, val track: Int, val at: Long = 0)

@Serializable
data class Book(
    val id: String,
    val title: String,
    val author: String = "",
    val narrator: String = "",
    val about: String = "",
    /** An address, or the path of a file. */
    val cover: String? = null,
    val origin: Origin = Origin.LINK,
    /** The page or feed it came from. */
    val link: String = "",
    val tracks: List<Track> = emptyList(),
    /** The chapters inside the files, where files have any; otherwise every track is one. */
    val marks: List<Chapter> = emptyList(),
    val genres: List<String> = emptyList(),
    val added: Long = 0,
    /** The address of its .torrent file, for items of the Internet Archive; see Torrents. */
    val torrent: String? = null,
    /** The content:// address of its folder in the one the person chose for downloads. */
    val folder: String? = null,
    /** The series it is in, empty for none, and its place there; 2.5 comes between two books. */
    val series: String = "",
    val number: Double? = null,
    /** How many episodes have come that the person has not seen. */
    val fresh: Int = 0,
    /** The categories the person put it in. */
    val shelves: List<String> = emptyList(),
) {
    val chapters: List<Chapter> by lazy {
        val inside = marks.groupBy { it.track }
        tracks.flatMapIndexed { i, t -> inside[i]?.sortedBy { it.at } ?: listOf(Chapter(t.title, i)) }
    }

    /** Milliseconds from the start of the book to the start of each track. */
    private val starts: List<Long> by lazy { tracks.runningFold(0L) { sum, t -> sum + (t.seconds * 1000).toLong() } }

    /** Milliseconds, or 0 when the length of some track is unknown. */
    val length: Long get() = if (tracks.isEmpty() || tracks.any { it.seconds <= 0 }) 0 else starts.last()

    fun elapsed(spot: Spot): Long = starts.getOrElse(spot.track) { 0 } + spot.at

    /** The place [ms] milliseconds from the start of the book. */
    fun spotAt(ms: Long): Spot {
        val at = ms.coerceIn(0, starts.last())
        val track = (tracks.indices.lastOrNull { starts[it] <= at } ?: 0).coerceAtLeast(0)
        return Spot(track, at - starts[track])
    }

    /** The number of the chapter [spot] is in. */
    fun chapterAt(spot: Spot): Int =
        chapters.indexOfLast { it.track < spot.track || it.track == spot.track && it.at <= spot.at }.coerceAtLeast(0)

    /** Where chapter [index] ends in its track, or null at the end of the track when its length is unknown. */
    fun chapterEnd(index: Int): Long? {
        val c = chapters.getOrNull(index) ?: return null
        val next = chapters.getOrNull(index + 1)
        return if (next != null && next.track == c.track) next.at else tracks[c.track].seconds.takeIf { it > 0 }?.let { (it * 1000).toLong() }
    }

    val downloaded: Int get() = tracks.count { it.onDevice }
    val onDevice: Boolean get() = tracks.isNotEmpty() && tracks.all { it.onDevice }
    val bytes: Long get() = tracks.sumOf { it.bytes }
}

/** A place in a book: a track, and milliseconds into it. */
@Serializable
data class Spot(val track: Int = 0, val at: Long = 0)

@Serializable
data class Bookmark(val made: Long, val spot: Spot, val note: String = "", /** What is said there, word for word. */ val quote: String = "") {
    /** Its note or its quote, or else the chapter it is in. */
    fun words(book: Book): String = note.ifEmpty { if (quote.isNotEmpty()) "\u201C$quote\u201D" else book.chapters.getOrNull(book.chapterAt(spot))?.title.orEmpty() }
}

/** How long a book was listened to, by day, in seconds. It outlives the book. */
@Serializable
data class Heard(val title: String, val author: String = "", val days: Map<String, Long> = emptyMap())

/** How far someone is with a book. */
@Serializable
data class Progress(
    val spot: Spot = Spot(),
    /** When it was last listened to, in milliseconds since 1970; 0 for never. */
    val heard: Long = 0,
    val finished: Boolean = false,
    /** Its own speed, where it has one. */
    val speed: Float? = null,
    val bookmarks: List<Bookmark> = emptyList(),
    /** Where the person began to listen lately, the newest first. */
    val trail: List<Bookmark> = emptyList(),
) {
    val started: Boolean get() = heard > 0 && !finished
}

/** How much of [book] has been heard, from 0 to 1. Without lengths, tracks are counted. */
fun Progress.part(book: Book): Float = when {
    finished -> 1f
    book.length > 0 -> (book.elapsed(spot).toFloat() / book.length).coerceIn(0f, 1f)
    book.tracks.isEmpty() -> 0f
    else -> (spot.track.toFloat() / book.tracks.size).coerceIn(0f, 1f)
}

enum class SourceKind(val label: String) { SHELF("Audiobookshelf"), JELLYFIN("Jellyfin"), FOLDER("Web folder"), OPDS("OPDS catalog") }

/** A place the person added to look for books in. */
@Serializable
data class Source(
    val id: String,
    val kind: SourceKind,
    val name: String,
    val url: String,
    /** What a server gave at the sign-in, a key of Audiobookshelf, or the password that belongs to [user]. Locked by the Vault on disk. */
    val token: String = "",
    /** The name that goes with a password. Jellyfin has its own id for the person here. */
    val user: String = "",
    /** Gets a new [token] from Audiobookshelf when the old one has run out; good for one time. Locked as well. */
    val renew: String = "",
    /** The name Jellyfin knows this sign-in by. It keeps one for each. */
    val device: String = "",
)
