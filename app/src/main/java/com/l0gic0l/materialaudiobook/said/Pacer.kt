package com.l0gic0l.materialaudiobook.said

import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Library
import com.l0gic0l.materialaudiobook.data.Spot
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Finds out how fast a book is read. Where nothing of it is written down yet, three minutes are. */
class Pacer(private val library: Library, private val hearing: Hearing, private val rest: () -> Unit = {}) {
    private val listening = MutableStateFlow<String?>(null)
    /** The id of the book whose reader is being listened to. */
    val busy: StateFlow<String?> = listening.asStateFlow()

    /** Whether there is a way to hear what is said in [book] at [spot]. */
    fun can(book: Book, spot: Spot): Boolean = !hearing.deaf || book.tracks.getOrNull(spot.track)?.page == true

    /** How many words a minute the reader of [book] says, and keeps it with the book. Null when that can't be told. */
    suspend fun find(book: Book, spot: Spot): Int? {
        library.now.of(book).words.takeIf { it > 0 }?.let { return it }
        listening.value = book.id
        try {
            val words = withContext(Dispatchers.IO) { known(book, spot.track) } ?: if (can(book, spot)) listen(book, spot) else null
            if (words != null && library.now.book(book.id) != null) library.progress(book.id) { copy(words = words) }
            return words
        } finally {
            listening.value = null
        }
    }

    private fun known(book: Book, track: Int): Int? = (listOf(track) + (book.tracks.indices - track)).firstNotNullOfOrNull { of(hearing.texts.words(book, it)) }

    private suspend fun listen(book: Book, spot: Spot): Int? = try {
        val end = Texts.end(book.tracks[spot.track])
        val from = spot.at.coerceAtMost(end - SAMPLE).coerceAtLeast(0)
        hearing.writeRange(book, spot.track, from..minOf(from + SAMPLE, end)) {}
        withContext(Dispatchers.IO) { of(hearing.texts.words(book, spot.track)) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Journal.note("Speech", "The pace of ${book.title}: $e")
        null
    } finally {
        rest()
    }

    companion object {
        private const val SAMPLE = 180_000L
        private const val FEWEST = 200

        /** Words a minute, with the pauses that belong to reading and without music or silence. Null for too few words, or a number nobody reads at. */
        fun of(words: List<Word>): Int? {
            if (words.size < FEWEST) return null
            val time = words.zipWithNext { a, b -> (b.at - a.at).coerceIn(0, 2_000) }.sum()
            return if (time == 0L) null else ((words.size - 1) * 60_000f / time).roundToInt().takeIf { it in 60..320 }
        }
    }
}
