package com.l0gic0l.materialaudiobook.said

import com.l0gic0l.materialaudiobook.data.AppJson
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Spot
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable

/** What is said in a track between two times, word by word; [at] has when each word begins. All in milliseconds. */
@Serializable
data class Piece(val from: Long, val until: Long, val words: List<String> = emptyList(), val at: List<Long> = emptyList())

data class Word(val text: String, val at: Long)

/** A few words of [track] that fit a search, with what is said around them. */
data class Found(val spot: Spot, val before: String, val match: String, val after: String)

/** Keeps what has been written down, in one file for each track. Every line of it is a [Piece]. */
class Texts(private val dir: File) {
    private val open = ConcurrentHashMap<File, MutableStateFlow<List<Piece>>>()

    private fun folder(book: String) = File(dir, book.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString(""))
    private fun file(book: String, url: String) = File(folder(book), url.hashCode().toUInt().toString(16) + ".txt")
    private fun flow(book: String, url: String) = file(book, url).let { f -> open.getOrPut(f) { MutableStateFlow(read(f)) } }

    private fun read(f: File): List<Piece> = if (!f.exists()) emptyList() else f.readLines().mapNotNull { l -> runCatching { AppJson.decodeFromString(Piece.serializer(), l) }.getOrNull()?.takeIf { it.words.size == it.at.size } }.sortedBy { it.from }

    /** The pieces of the track at [url], in order. */
    fun of(book: String, url: String): StateFlow<List<Piece>> = flow(book, url)

    fun add(book: String, url: String, piece: Piece) {
        val f = file(book, url)
        synchronized(this) { f.parentFile?.mkdirs(); f.appendText(AppJson.encodeToString(Piece.serializer(), piece) + "\n") }
        flow(book, url).update { all -> (all + piece).sortedBy { it.from } }
    }

    fun drop(book: String) {
        val f = folder(book)
        open.keys.filter { it.parentFile == f }.forEach { k -> open.remove(k)?.value = emptyList() }
        f.deleteRecursively()
    }

    /** How many milliseconds of [book] have been written down. */
    fun written(book: Book): Long = book.tracks.sumOf { t -> flow(book.id, t.url).value.sumOf { it.until - it.from } }

    /** Every place in [book] where the words are said in this order. The last one may be only begun. */
    fun find(book: Book, words: String, most: Int = 200): List<Found> {
        val asked = words.split(' ').map(::bare).filter { it.isNotEmpty() }
        if (asked.isEmpty()) return emptyList()
        val found = ArrayList<Found>()
        for ((n, t) in book.tracks.withIndex()) {
            val all = wordsOf(flow(book.id, t.url).value)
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

        /** The whole sentence that [line] is part of, or as much of it as is there. */
        fun sentence(words: List<Word>, line: List<Word>): List<Word> {
            fun ends(w: Word) = w.text.trimEnd('"', '\u201D', '\'').lastOrNull() in ".!?"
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
