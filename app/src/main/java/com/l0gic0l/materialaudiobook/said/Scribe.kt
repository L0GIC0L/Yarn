package com.l0gic0l.materialaudiobook.said

import android.net.Uri
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Ear
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Library
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.play.Player
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.materialaudiobook.source.YouTube
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** What was written down, and who writes down the rest. */
interface Hearing {
    val texts: Texts
    /** Whether there is no model to listen with. */
    val deaf: Boolean
    /** Writes down what is missing between two places in track [n] of [book]. [onMore] hears of each piece that is there. */
    suspend fun writeRange(book: Book, n: Int, range: LongRange, onMore: suspend () -> Unit)
}

/** Writes down what is said: the chapter that plays and the next one while the person reads along, or a whole book. */
class Scribe(private val library: Library, private val player: Player, private val voices: Voices, override val texts: Texts, private val youtube: YouTube, private val scope: CoroutineScope) : Hearing {
    private val sound by lazy { Sound(player.sources) }

    private val said = MutableStateFlow<String?>(null)
    /** Why the words don't come; null while all is well. */
    val trouble: StateFlow<String?> = said.asStateFlow()

    /** The model to use: the one that was chosen, or whichever is there. */
    private fun ear(): Ear? = voices.there.value.let { have -> library.now.prefs.ear.takeIf { it in have } ?: have.firstOrNull() }

    override val deaf: Boolean get() = ear() == null

    init {
        scope.launch {
            combine(library.state, player.now, voices.there) { s, n, have -> if (s.prefs.readAlong) n.book to have else null to have }.distinctUntilChanged().collectLatest { (id, _) ->
                said.value = null
                if (id == null) { withContext(Dispatchers.Default) { voices.close() }; return@collectLatest }
                follow(id)
            }
        }
    }

    /** What to write down next for whoever is at [spot], as a track and a stretch of it. */
    private fun need(book: Book, spot: Spot): Pair<Int, LongRange>? {
        val here = book.chapterAt(spot)
        for (i in here..here + 1) {
            val c = book.chapters.getOrNull(i) ?: return null
            val from = if (i == here) (spot.at - 1_000).coerceAtLeast(c.at) else c.at
            // A chapter without an end that anyone knows, and one that lasts for hours, are written down piece by piece.
            val until = minOf(book.chapterEnd(i) ?: Long.MAX_VALUE, from + AHEAD)
            texts.gap(book, c.track, from, until)?.let { return c.track to it }
        }
        return null
    }

    private suspend fun follow(id: String) {
        var wait = 2_000L
        var idle = 0
        while (true) {
            val book = library.now.book(id) ?: return
            val need = need(book, player.spot)
            if (need == null || ear() == null && !book.tracks[need.first].page) {
                // A model takes hundreds of megabytes, too many to hold for nothing.
                if (++idle == 60) withContext(Dispatchers.Default) { voices.close() }
                delay(1_000)
                continue
            }
            idle = 0
            val (track, range) = need
            try {
                write(book, track, range) { at -> withContext(Dispatchers.Main) { need(book, player.spot).let { it != null && it.first == track && kotlin.math.abs(it.second.first - at) < 1_000 } } }
                said.value = null
                wait = 2_000
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Journal.note("Speech", "${book.title}: $e")
                said.value = if (e is Trouble) e.message else "The words of this part can't be written down. The next try is on its way."
                delay(wait)
                wait = (wait * 2).coerceAtMost(120_000)
            }
        }
    }

    /** Who reads along and who writes whole books would else hear the same stretch twice. */
    private val turns = Mutex()

    /** The videos that have no captions to use. */
    private val without = ConcurrentHashMap.newKeySet<String>()

    /** Writes down [range] of the track [n] of [book], for as long as [more] says so of the place it has reached. */
    suspend fun write(book: Book, n: Int, range: LongRange, more: suspend (Long) -> Boolean) {
        val track = book.tracks[n]
        if (track.page && library.now.prefs.captions && track.url !in without) {
            val piece = try { youtube.captions(track.url) } catch (e: CancellationException) { throw e } catch (e: Exception) { Journal.note("Speech", "No captions: $e"); null }
            if (piece != null) { texts.add(book.id, track.url, piece.copy(until = maxOf(piece.until, (track.seconds * 1000).toLong()))); return }
            without += track.url
        }
        val ear = ear() ?: throw Trouble("Fetch a speech model first.")
        val address = Uri.parse(library.copiesOf(book)[n] ?: track.url)
        val job = coroutineContext
        withContext(Dispatchers.IO) {
            var at = range.first
            while (at + 400 < range.last) {
                // One at a time, by turns, and only what the other has not written down meanwhile.
                turns.withLock {
                    val gap = texts.gap(book, n, at, range.last) ?: return@withContext
                    at = gap.first
                    val start = at
                    var takes = 0
                    runInterruptible {
                        sound.read(address, start, gap.last) { take ->
                            job.ensureActive()
                            val (words, times) = voices.hear(ear, take.sound, take.rate, take.from)
                            // The end of a file can come before the end it was said to have.
                            texts.add(book.id, track.url, Piece(at, maxOf(take.until, at + 1), words, times))
                            at = maxOf(take.until, at + 1)
                            ++takes < 6
                        }
                    }
                    // Fewer takes than asked for mean that the sound is over.
                    if (takes < 6 && at < gap.last) { texts.add(book.id, track.url, Piece(at, gap.last)); at = gap.last }
                }
                // Between two turns there is time to ask whether anyone still waits for this.
                if (!more(at)) break
            }
        }
    }

    /** Writes the sound of [range] in track [n] of [book] into the file [to]. */
    suspend fun clip(book: Book, n: Int, range: LongRange, to: File) {
        val address = Uri.parse(library.copiesOf(book)[n] ?: book.tracks[n].url)
        runInterruptible(Dispatchers.IO) {
            val takes = ArrayList<Take>()
            sound.read(address, range.first, range.last) { takes += it; true }
            val whole = FloatArray(takes.sumOf { it.sound.size })
            var at = 0
            for (t in takes) { t.sound.copyInto(whole, at); at += t.sound.size }
            Clip.write(to, takes.firstOrNull()?.rate ?: 16_000, whole)
        }
    }

    /** The tracks of [book] to write down by themselves: all of it, or only what is on the phone. */
    fun tracksOf(book: Book, all: Boolean): List<Int> = book.tracks.indices.filter { all || book.tracks[it].onDevice }

    /** Whether all of what is on the phone of [book] has been written down. */
    fun done(book: Book): Boolean = tracksOf(book, false).all { texts.missing(book, it) == null }

    /** Writes down what is missing of [id]: of [all] its tracks, or of those on the phone. [onPart] hears how much is done. */
    suspend fun writeAll(id: String, all: Boolean = true, onPart: suspend (Float) -> Unit) {
        val book = library.now.book(id) ?: return
        val tracks = tracksOf(book, all)
        for (n in tracks) writeRange(book, n, 0..Texts.end(book.tracks[n])) { onPart(texts.part(book, tracks)) }
    }

    override suspend fun writeRange(book: Book, n: Int, range: LongRange, onMore: suspend () -> Unit) {
        while (true) {
            val gap = texts.gap(book, n, range.first, range.last) ?: return
            // Whoever reads along writes too, so it is asked each time what is still missing.
            write(book, n, gap) { at -> onMore(); texts.gap(book, n, range.first, range.last)?.first?.let { kotlin.math.abs(it - at) < 1_000 } == true }
        }
    }

    /** Lets go of the model, when nobody reads along. */
    fun rest() { if (!library.now.prefs.readAlong) voices.close() }

    private companion object { const val AHEAD = 45 * 60_000L }
}
