package com.l0gic0l.materialaudiobook.source

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Chapter
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Track
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a file says about itself. */
class Tags(val title: String?, val album: String?, val author: String?, val narrator: String?, val seconds: Double, val number: Int, val marks: List<Pair<String, Long>>, val picture: ByteArray?)

/** Books from audio files that are on the phone already. They stay where they are. */
class Device(private val context: Context, private val folderOf: (String) -> File) {
    private class Item(val uri: Uri, val name: String)

    /** The [files] a person picked, as one book. */
    suspend fun files(files: List<Uri>): Book = withContext(Dispatchers.IO) {
        for (u in files) runCatching { context.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        book(files.map { Item(it, nameOfFile(it)) }, null, null) ?: throw Trouble("None of those files is audio this phone can play.")
    }

    /** [book] with the [files] a person picked for it, behind those it has. */
    suspend fun attach(book: Book, files: List<Uri>): Book {
        val new = files(files)
        val from = book.tracks.size
        val known = book.tracks.map { it.url }.toSet()
        if (new.tracks.any { it.url in known }) throw Trouble("Some of those files are in the book already.")
        return book.copy(tracks = book.tracks + new.tracks, marks = book.marks + new.marks.map { it.copy(track = it.track + from) }, author = book.author.ifEmpty { new.author }, narrator = book.narrator.ifEmpty { new.narrator }, cover = book.cover ?: new.cover)
    }

    /** Every folder under [tree] with audio in it is a book. */
    suspend fun tree(tree: Uri, onFound: (Int) -> Unit = {}): List<Book> = withContext(Dispatchers.IO) {
        runCatching { context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val books = ArrayList<Book>()
        fun walk(id: String, name: String?, above: String?, depth: Int) {
            val sounds = ArrayList<Item>()
            val folders = ArrayList<Pair<String, String>>()
            var cover: Uri? = null
            val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE)
            context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val child = c.getString(0)
                    val label = c.getString(1).orEmpty()
                    val type = c.getString(2).orEmpty()
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, child)
                    when {
                        type == DocumentsContract.Document.MIME_TYPE_DIR -> folders += child to label
                        type.startsWith("audio/") || label.isAudioName() -> sounds += Item(uri, label)
                        type.startsWith("image/") && (cover == null || label.lowercase().startsWith("cover") || label.lowercase().startsWith("folder")) -> cover = uri
                    }
                }
            }
            if (sounds.isNotEmpty()) {
                // Whole books in one file each, side by side in a folder, are not parts of one another.
                val whole = sounds.filter { it.name.extension() == "m4b" }
                val groups = if (whole.size == sounds.size && whole.size > 1 && !numbered(whole.map { it.name })) whole.map { listOf(it) } else listOf(sounds)
                for (g in groups) book(g, name.takeIf { groups.size == 1 }, cover, above)?.let { books += it; onFound(books.size) }
            }
            if (depth < 6) for ((child, label) in folders.sortedWith(compareBy(naturally) { it.second })) walk(child, label, name, depth + 1)
        }
        walk(DocumentsContract.getTreeDocumentId(tree), DocumentsContract.getTreeDocumentId(tree).substringAfterLast(':').substringAfterLast('/').ifEmpty { null }, null, 0)
        if (books.isEmpty()) throw Trouble("There is no audio in that folder.")
        books
    }

    private fun book(items: List<Item>, folder: String?, cover: Uri?, above: String? = null): Book? {
        val read = items.map { it to tagsOf(it.uri) }.filter { it.second != null || it.first.name.isAudioName() }
        if (read.isEmpty()) return null
        val numbers = read.map { it.second?.number ?: 0 }
        val byNumber = numbers.all { it > 0 } && numbers.distinct().size == numbers.size
        val sorted = if (byNumber) read.sortedBy { it.second!!.number } else read.sortedWith(compareBy(naturally) { it.first.name })
        val tags = sorted.mapNotNull { it.second }
        val id = idOf("device", sorted.map { it.first.uri.toString() }.sorted().joinToString("\n"))
        val picture = cover?.let { u -> runCatching { context.contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() } ?: tags.firstNotNullOfOrNull { it.picture }
        val saved = picture?.let { bytes -> runCatching { File(folderOf(id).apply { mkdirs() }, "cover.img").apply { writeBytes(bytes) }.path }.getOrNull() }
        return Book(
            id = id, title = tags.firstNotNullOfOrNull { it.album } ?: folder ?: tags.firstOrNull()?.title.takeIf { sorted.size == 1 } ?: nameOf(sorted.first().first.name), author = tags.firstNotNullOfOrNull { it.author } ?: above.orEmpty(),
            narrator = tags.firstNotNullOfOrNull { it.narrator }.orEmpty(), cover = saved, origin = Origin.DEVICE,
            tracks = sorted.map { (item, t) -> Track(t?.title ?: nameOf(item.name), item.uri.toString(), t?.seconds ?: 0.0) },
            marks = sorted.flatMapIndexed { i, (_, t) -> t?.marks.orEmpty().map { Chapter(it.first, i, it.second) } },
        )
    }

    private fun nameOfFile(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment ?: "Audio"

    /** Null when the phone cannot make sense of the file. */
    fun tagsOf(uri: Uri): Tags? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")!!.use { d ->
            val marks = FileInputStream(d.fileDescriptor).channel.let(Marks::read)
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(context, uri)
                fun of(key: Int) = r.extractMetadata(key)?.trim()?.ifEmpty { null }
                Tags(
                    of(MediaMetadataRetriever.METADATA_KEY_TITLE), of(MediaMetadataRetriever.METADATA_KEY_ALBUM), of(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: of(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    of(MediaMetadataRetriever.METADATA_KEY_COMPOSER), (of(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null) / 1000.0,
                    of(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.substringBefore('/')?.toIntOrNull() ?: 0, marks, r.embeddedPicture,
                )
            } finally {
                r.release()
            }
        }
    }.getOrNull()

    private companion object {
        /** "Book 1", "Book 2": the same name but for its number. */
        fun numbered(names: List<String>) = names.map { it.replace(Regex("[0-9]+"), "#") }.distinct().size == 1
    }
}
