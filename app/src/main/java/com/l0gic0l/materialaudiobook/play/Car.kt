package com.l0gic0l.materialaudiobook.play

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Shelf
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.part
import com.l0gic0l.materialaudiobook.source.Series

/** The library as Android Auto shows it: four tabs, and the books, chapters and groups below them. [playing] is the book in the player. */
internal class Car(private val shelf: Shelf, private val playing: Book?, private val cover: (Book) -> Uri) {
    fun root() = folder(ROOT, "Material Audiobook")

    /** What is in the folder [id]; null when there is no such folder. */
    fun inside(id: String): List<MediaItem>? = when {
        id == ROOT -> listOf(folder(LISTEN, "Listen", grid = true), folder(CHAPTERS, "Chapters"), folder(DOWNLOADED, "Downloaded", grid = true), folder(LIBRARY, "Library"))
        id == LISTEN -> {
            val current = shelf.current.take(12)
            val next = current.mapNotNull(shelf::after).filter { it !in current }.distinctBy { it.id }
            val new = shelf.books.filter { shelf.of(it).heard == 0L && it !in next && it.tracks.isNotEmpty() }.sortedByDescending { it.added }.take(12)
            current.map { item(it, "Continue") } + next.map { item(it, "Next in the series") } + new.map { item(it, "Waiting for you") }
        }
        id == CHAPTERS -> (playing ?: shelf.current.firstOrNull())?.let { chapters(it) }.orEmpty()
        id == DOWNLOADED -> shelf.books.filter { it.downloaded > 0 }.sortedByDescending { maxOf(shelf.of(it).heard, it.added) }.map { item(it) }
        id == LIBRARY -> listOf(folder(ALL, "All books", shelf.books.size, grid = true)) +
            shelf.seriesNames.map { folder("$SERIES$it", it, shelf.series(it).size, "Series", true) } +
            shelf.categories.map { c -> folder("$CATEGORY$c", c, shelf.books.count { c in it.shelves }, "Categories", true) } +
            shelf.books.filter { it.author.isNotEmpty() }.groupBy { it.author }.toList().sortedBy { it.first.substringBefore(',').substringAfterLast(' ').lowercase() }.map { (a, b) -> folder("$AUTHOR$a", a, b.size, "Authors", true) }
        id == ALL -> shelf.books.sortedBy { it.title.lowercase() }.map { item(it) }
        id.startsWith(SERIES) -> shelf.series(id.removePrefix(SERIES)).map { item(it, number = true) }
        id.startsWith(CATEGORY) -> id.removePrefix(CATEGORY).let { c -> shelf.books.filter { c in it.shelves } }.map { item(it) }
        id.startsWith(AUTHOR) -> id.removePrefix(AUTHOR).let { a -> shelf.books.filter { it.author == a } }.sortedBy { it.title.lowercase() }.map { item(it) }
        else -> null
    }

    /** The one item that goes by [id], whatever it is. */
    fun find(id: String): MediaItem? = shelf.book(id)?.let { item(it) } ?: if (id == ROOT) root() else (inside(ROOT)!! + inside(LIBRARY)!!).firstOrNull { it.mediaId == id }

    /** The books that have all of [words] somewhere, best first, and chapters of the one that plays. */
    fun search(words: String): List<MediaItem> {
        val asked = words.lowercase().split(' ').filter { it.isNotEmpty() }
        if (asked.isEmpty()) return emptyList()
        val books = shelf.books.filter { b -> "${b.title} ${b.series} ${b.author} ${b.narrator} ${b.shelves.joinToString(" ")}".lowercase().let { t -> asked.all { it in t } } }
            .sortedWith(compareBy({ b -> asked.count { it !in b.title.lowercase() } }, { -shelf.of(it).heard }))
        val inside = (playing ?: shelf.current.firstOrNull())?.let { b -> chapters(b).filter { c -> c.mediaMetadata.title.toString().lowercase().let { t -> asked.all { it in t } } }.take(10) }.orEmpty()
        return books.map { item(it, "Books") } + inside
    }

    private fun chapters(book: Book): List<MediaItem> {
        val p = shelf.of(book)
        val here = if (p.started) book.chapterAt(p.spot) else -1
        // Of a show the newest are wanted, and a car takes only so many.
        return book.chapters.withIndex().let { all -> if (book.isShow) all.reversed().take(100) else all }.map { (i, c) ->
            val seconds = book.chapterEnd(i)?.let { (it - c.at) / 1000 }
            val extras = Bundle().apply {
                putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, book.title)
                putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, if (if (book.isShow) book.tracks[c.track].key in p.done else p.finished || i < here) MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED else if (i == here) MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED else MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_NOT_PLAYED)
                if (book.tracks[c.track].onDevice) putLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS, MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED)
            }
            MediaItem.Builder().setMediaId("${book.id}$CHAPTER$i").setMediaMetadata(
                MediaMetadata.Builder().setTitle(if (i == here) "\u25B6 ${c.title}" else c.title).setSubtitle(seconds?.let { "${it / 60}:${"%02d".format(it % 60)}" }).setIsBrowsable(false).setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER).setArtworkUri(cover(book)).setExtras(extras).build(),
            ).build()
        }
    }

    private fun item(book: Book, group: String? = null, number: Boolean = false): MediaItem {
        val part = shelf.of(book).part(book)
        val extras = Bundle().apply {
            if (group != null) putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, group)
            putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, if (part == 1f) MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_FULLY_PLAYED else if (shelf.of(book).started) MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED else MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_NOT_PLAYED)
            putDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE, part.toDouble())
            if (book.onDevice) putLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS, MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED)
        }
        val title = if (number && book.number != null) "${Series.written(book.number)}. ${book.title}" else book.title
        return MediaItem.Builder().setMediaId(book.id).setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setArtist(book.author).setSubtitle(book.author).setIsBrowsable(false).setIsPlayable(book.tracks.isNotEmpty()).setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK).setArtworkUri(cover(book)).setExtras(extras).build(),
        ).build()
    }

    private fun folder(id: String, title: String, count: Int? = null, group: String? = null, grid: Boolean = false): MediaItem = MediaItem.Builder().setMediaId(id).setMediaMetadata(
        MediaMetadata.Builder().setTitle(title).setSubtitle(count?.let { if (it == 1) "1 book" else "$it books" }).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_AUDIO_BOOKS)
            .setExtras(style(grid).apply { if (group != null) putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, group) }).build(),
    ).build()

    companion object {
        const val ROOT = "root"
        const val LISTEN = "folder:listen"
        const val CHAPTERS = "folder:chapters"
        const val DOWNLOADED = "folder:downloaded"
        const val LIBRARY = "folder:library"
        private const val ALL = "folder:all"
        private const val SERIES = "series:"
        private const val CATEGORY = "category:"
        private const val AUTHOR = "author:"
        private const val CHAPTER = "/c"

        /** Covers side by side, or one below the other. */
        fun style(grid: Boolean) = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
        }

        /** The book and, for a chapter, the place that the item [id] stands for. */
        fun chosen(shelf: Shelf, id: String?): Pair<Book, Spot?>? {
            if (id == null) return null
            shelf.book(id)?.let { return it to null }
            val book = shelf.book(id.substringBeforeLast('/')) ?: return null
            val chapter = id.substringAfterLast(CHAPTER, "").toIntOrNull()?.let(book.chapters::getOrNull)
            return book to chapter?.let { Spot(it.track, it.at) }
        }
    }
}
