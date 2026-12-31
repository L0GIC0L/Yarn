package com.l0gic0l.materialaudiobook.said

import java.util.zip.ZipOutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipEntry
import java.io.OutputStream
import java.io.InputStream
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.data.AppJson
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Spot
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** What is said in a track between two times, word by word; [at] has when each word begins. All in milliseconds. */
@Serializable
data class Piece(val from: Long, val until: Long, val words: List<String> = emptyList(), val at: List<Long> = emptyList())

data class Word(val text: String, val at: Long)

/** A few words of [track] that fit a search, with what is said around them. */
data class Found(val spot: Spot, val before: String, val match: String, val after: String)

/** Keeps what has been written down, in one file for each track. Every line of it is a [Piece]. */
class Texts(private val dir: File) {
    /** The tracks that were looked at last. All words of a full library would not fit into memory. */
    private val open = LinkedHashMap<File, MutableStateFlow<List<Piece>>>(16, 0.75f, true)
    /** Which stretches are written down, without their words. */
    private val spans = HashMap<File, List<Piece>>()

    private fun folder(book: String) = File(dir, safe(book))
    private fun file(book: String, url: String) = File(folder(book), url.hashCode().toUInt().toString(16) + ".txt")
    private fun flow(book: String, url: String) = synchronized(this) {
        val f = file(book, url)
        open.getOrPut(f) { MutableStateFlow(read(f)) }.also {
            val old = open.entries.iterator()
            while (open.size > OPEN && old.hasNext()) old.next().let { (k, v) -> if (k != f && v.subscriptionCount.value == 0) old.remove() }
        }
    }
    private fun peek(f: File): List<Piece> = synchronized(this) { open[f]?.value } ?: read(f)
    private fun spansOf(book: String, url: String): List<Piece> = synchronized(this) { file(book, url).let { f -> spans.getOrPut(f) { peek(f).map { Piece(it.from, it.until) } } } }

    private fun read(f: File): List<Piece> = if (!f.exists()) emptyList() else f.readLines().mapNotNull { l -> runCatching { AppJson.decodeFromString(Piece.serializer(), l) }.getOrNull()?.takeIf { it.words.size == it.at.size } }.sortedBy { it.from }

    /** The pieces of the track at [url], in order. */
    fun of(book: String, url: String): StateFlow<List<Piece>> = flow(book, url)

    /** Keeps [new], but for what somebody else has written down meanwhile. */
    fun add(book: String, url: String, new: Piece) = synchronized(this) {
        val f = file(book, url)
        val had = spansOf(book, url)
        if (gap(had, new.from, new.until) == null && had.any { it.until > new.from }) return@synchronized
        val free = new.at.indices.filter { i -> had.none { new.at[i] in it.from until it.until } }
        val piece = if (free.size == new.at.size) new else new.copy(words = free.map { new.words[it] }, at = free.map { new.at[it] })
        f.parentFile?.mkdirs()
        f.appendText(AppJson.encodeToString(Piece.serializer(), piece) + "\n")
        spans[f] = (had + Piece(piece.from, piece.until)).sortedBy { it.from }
        open[f]?.let { o -> o.value = (o.value + piece).sortedBy { it.from } }
    }

    fun gap(book: Book, n: Int, from: Long, until: Long): LongRange? = gap(spansOf(book.id, book.tracks[n].url), from, until)

    /** How much between [from] and [until] is missing of track [n], in ms. Of a track of unknown length only what comes before its last words counts. */
    fun left(book: Book, n: Int, from: Long, until: Long): Long {
        val all = spansOf(book.id, book.tracks[n].url)
        val end = if (until < DAY) until else all.maxOfOrNull { it.until } ?: return 0
        var at = from
        var sum = 0L
        while (true) { val g = gap(all, at, end) ?: return sum; sum += g.last - g.first; at = g.last }
    }

    /** Everything that is written down of track [n], in order. */
    fun words(book: Book, n: Int): List<Word> = wordsOf(peek(file(book.id, book.tracks[n].url))).sortedBy { it.at }

    /** The last whole sentence before [spot] and where it begins, when the words around there are written down. */
    fun lastSaid(book: Book, spot: Spot): Pair<Spot, String>? {
        val words = book.tracks.getOrNull(spot.track)?.let { words(book, spot.track) }.orEmpty().filter { it.at <= spot.at }
        // The very last word may still have been on its way.
        val last = (words.size - 2 downTo 0).firstOrNull { ends(words[it]) } ?: return null
        if (spot.at - words[last].at > 60_000) return null
        return sentence(words, listOf(words[last])).let { Spot(spot.track, it[0].at) to it.joinToString(" ") { w -> w.text } }
    }

    /** From when to when [text] is said that begins at [spot]. Where nothing is written down, as long as it takes to say so many words. */
    fun time(book: Book, spot: Spot, text: String): LongRange {
        val count = text.split(' ').size
        val words = words(book, spot.track)
        val first = words.indexOfFirst { it.at == spot.at }
        val last = words.getOrNull(first + count - 1).takeIf { first >= 0 }
        // The last word ends before the next begins, and has a second at the most.
        val until = if (last == null) spot.at + count * 420L + 600 else minOf(words.getOrNull(first + count)?.at ?: Long.MAX_VALUE, last.at + 1_000)
        return (spot.at - 120).coerceAtLeast(0)..until
    }

    /** What is missing of track [n]; null when all of it is there. */
    fun missing(book: Book, n: Int): LongRange? = book.tracks[n].let { t -> gap(spansOf(book.id, t.url), 0, end(t)) }

    /** Everything that was written down, in one file. */
    fun pack(to: OutputStream) = ZipOutputStream(to).use { zip ->
        for (f in dir.walk().filter { it.isFile && it.extension == "txt" }.sorted()) {
            zip.putNextEntry(ZipEntry("${f.parentFile!!.name}/${f.name}"))
            synchronized(this) { f.inputStream().use { it.copyTo(zip) } }
            zip.closeEntry()
        }
    }

    /** Takes in what [pack] made. What is here already stays. Says how many parts came. */
    fun unpack(from: InputStream): Int {
        var n = 0
        ZipInputStream(from).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val (book, name) = NAME.matchEntire(e.name)?.destructured ?: continue
                val f = File(File(dir, book), name)
                if (f.exists()) continue
                synchronized(this) { f.parentFile?.mkdirs(); f.outputStream().use { zip.copyTo(it) }; spans.remove(f); open[f]?.value = read(f) }
                n++
            }
        }
        return n
    }

    fun drop(book: String) = synchronized(this) {
        val f = folder(book)
        spans.keys.removeAll { it.parentFile == f }
        open.keys.filter { it.parentFile == f }.forEach { k -> open.remove(k)?.value = emptyList() }
        f.deleteRecursively()
        Unit
    }

    /** How much of [book] has been written down, from 0 to 1, or of the tracks [which] of it. */
    fun part(book: Book, which: List<Int> = book.tracks.indices.toList()): Float {
        if (which.isEmpty()) return 0f
        // A track of unknown length counts like the others do on average, and only once it is whole.
        val known = which.map { book.tracks[it].seconds * 1000 }.filter { it > 0 }
        val mean = if (known.isEmpty()) 1.0 else known.average()
        val done = which.sumOf { n ->
            val t = book.tracks[n]
            if (t.seconds > 0) spansOf(book.id, t.url).sumOf { (minOf(it.until, end(t)) - it.from).coerceAtLeast(0) }.toDouble().coerceAtMost(t.seconds * 1000) else if (missing(book, n) == null) mean else 0.0
        }
        return (done / which.sumOf { n -> (book.tracks[n].seconds * 1000).takeIf { it > 0 } ?: mean }).toFloat().coerceIn(0f, 1f)
    }

    /** Every place in [book] where the words are said in this order. The last one may be only begun. */
    fun find(book: Book, words: String, most: Int = 200): List<Found> {
        val asked = words.split(' ').map(::bare).filter { it.isNotEmpty() }
        if (asked.isEmpty()) return emptyList()
        val found = ArrayList<Found>()
        for ((n, t) in book.tracks.withIndex()) {
            val all = wordsOf(peek(file(book.id, t.url)))
            val plain = all.map { bare(it.text) }
            for (i in 0..all.size - asked.size) {
                if (!asked.indices.all { k -> if (k == asked.lastIndex) plain[i + k].startsWith(asked[k]) else plain[i + k] == asked[k] }) continue
                fun said(from: Int, to: Int) = all.subList(from.coerceIn(0, all.size), to.coerceIn(0, all.size)).joinToString(" ") { it.text }
                found += Found(Spot(n, all[i].at), said(i - 8, i), said(i, i + asked.size), said(i + asked.size, i + asked.size + 12))
                if (found.size == most) return found
            }
        }
        return found
    }

    companion object {
        private const val OPEN = 8
        const val DAY = 24 * 3600_000L
        private val NAME = Regex("([\\p{L}\\p{N}_-]+)/([0-9a-f]+\\.txt)")

        /** The id of a book as the name of a file. */
        internal fun safe(id: String) = id.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString("")

        /** Where a track ends for whoever does not know how long it is. */
        internal fun end(t: Track) = if (t.seconds > 0) (t.seconds * 1000).toLong() else DAY

        private fun bare(word: String) = word.lowercase().filter { it.isLetterOrDigit() }

        fun wordsOf(pieces: List<Piece>): List<Word> = pieces.flatMap { p -> p.words.indices.map { Word(p.words[it], p.at[it]) } }

        /** The first stretch between [from] and [until] that nobody has written down. */
        fun gap(pieces: List<Piece>, from: Long, until: Long): LongRange? {
            var at = from
            for (p in pieces) {
                if (p.until <= at) continue
                // A breath between two pieces is no gap.
                if (p.from > at + 400) return if (at + 400 >= until) null else at..minOf(p.from, until)
                at = p.until
            }
            return if (at + 400 >= until) null else at..until
        }

        private fun ends(w: Word) = w.text.trimEnd('"', '\u201D', '\'').lastOrNull() in ".!?"

        /** The whole sentence that [line] is part of, or as much of it as is there. */
        fun sentence(words: List<Word>, line: List<Word>): List<Word> {
            var from = words.indexOf(line[0]).takeIf { it >= 0 } ?: return line
            var to = from + line.lastIndex
            while (from > 0 && to - from < 60 && !ends(words[from - 1])) from--
            while (to < words.lastIndex && to - from < 60 && !ends(words[to])) to++
            return words.subList(from, to + 1)
        }

        /** Words in lines as long as a breath: up to the end of a sentence, a pause, or [most] words. */
        fun lines(words: List<Word>, most: Int = 14): List<List<Word>> {
            val lines = ArrayList<List<Word>>()
            var start = 0
            for (i in words.indices) {
                val n = i - start + 1
                val last = words[i].text.lastOrNull { it != '"' && it != '\u201D' && it != '\'' }
                val pause = i == words.lastIndex || words[i + 1].at - words[i].at > 1500
                if (n >= most || pause || last in ".!?" && n > 3 || last in ",;:" && n > 8) { lines += words.subList(start, i + 1); start = i + 1 }
            }
            return lines
        }
    }
}

private operator fun String.contains(c: Char?) = c != null && indexOf(c) >= 0
