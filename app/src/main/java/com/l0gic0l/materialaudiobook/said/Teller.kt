package com.l0gic0l.materialaudiobook.said

import android.content.Intent
import android.os.Bundle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Library
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.Store
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.tritomite.client.Jobs
import com.l0gic0l.tritomite.client.Tritomite
import com.l0gic0l.tritomite.client.TritomiteTrouble
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** What has happened in a book up to [until], and nothing of what comes after. */
@Serializable
data class Story(
    val text: String,
    val until: Spot,
    /** The [com.l0gic0l.materialaudiobook.data.Track.key] of the track it ends in, as tracks can move. */
    val track: String,
    /** From the beginning, or else only the last stretch before [until]. */
    val whole: Boolean = true,
    /** The last words that were heard, as they were said. */
    val last: String = "",
)

/** The first and the latest sentences about somebody in a book, up to [until], out of the [count] there are. */
data class Who(val name: String, val lines: List<Pair<Spot, String>>, val count: Int, val until: Spot)

/** How a story is coming along: first the phone listens, then it writes. */
data class Telling(val writing: Boolean = false, val part: Float = 0f, val trouble: String? = null)

/** Has a text written: what to do, what to do it with, and how many tokens at most. */
fun interface Pen { suspend fun write(system: String, prompt: String, most: Int): String }

/**
 * Tells what has happened in a book so far. The words come from the [scribe], and the model that writes from Tritomite.
 *
 * The model holds about twenty minutes of speech at once, so it makes a note of every few minutes, then notes of notes, and of
 * those the story. It never gets to see a word from beyond the place of the person, nor the title of the book, as it may
 * know how a famous one ends.
 */
class Teller(private val library: Library, private val scribe: Hearing, private val line: Tritomite, dir: File, private val pen: Pen = penOf(line)) {
    /** The notes by what they were made of, so that nothing is summed up twice, and the story that was told last. */
    @Serializable
    private data class Kept(val notes: Map<String, String> = emptyMap(), val story: Story? = null)

    private val store = Store(dir)
    private val folder = dir
    private val turn = Mutex()
    private val told = MutableStateFlow<Map<String, Story?>>(emptyMap())
    /** The last story of each book that [look] was called for. Ask [fitting] whether it can be shown. */
    val stories: StateFlow<Map<String, Story?>> = told.asStateFlow()

    /** Whether Tritomite is on the phone. */
    val home: Boolean get() = line.installed
    /** Opens Tritomite with a model that writes on offer, or the page to get Tritomite from. */
    fun opening(): Intent = (line.opening(Jobs.PART_TEXT) ?: line.getting()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val tritomite: StateFlow<Tritomite.State> get() = line.state

    private fun name(id: String) = Texts.safe(id) + ".json"
    private fun kept(id: String) = store.read(name(id), Kept.serializer()) ?: Kept()

    suspend fun look(id: String) { if (id !in told.value) { val s = withContext(Dispatchers.IO) { kept(id).story }; told.update { if (id in it) it else it + (id to s) } } }

    suspend fun drop(id: String) = turn.withLock { told.update { it - id }; withContext(Dispatchers.IO) { File(folder, name(id)).delete() }; Unit }

    /** How many milliseconds up to [to] nobody has written down yet. */
    fun unheard(book: Book, to: Spot, whole: Boolean): Long = stretches(book, begin(book, to, whole), to).sumOf { (n, r) -> scribe.texts.left(book, n, r.first, r.last) }

    /** Whether the words up to [to] can't be had without a speech model. */
    fun deaf(book: Book, to: Spot, whole: Boolean): Boolean = scribe.deaf && stretches(book, begin(book, to, whole), to).any { (n, r) -> !(book.tracks[n].page && library.now.prefs.captions) && scribe.texts.gap(book, n, r.first, r.last) != null }

    /** Tells what has happened up to [to]: from the beginning, or only of the last stretch. */
    suspend fun tell(id: String, to: Spot, whole: Boolean, on: (Telling) -> Unit = {}): Story = turn.withLock {
        val book = library.now.book(id) ?: throw Trouble("This book is gone.")
        val from = begin(book, to, whole)
        val all = stretches(book, from, to)
        val total = withContext(Dispatchers.IO) { unheard(book, to, whole) }.coerceAtLeast(1)
        on(Telling())
        for ((n, r) in all) scribe.writeRange(book, n, r) { on(Telling(part = (1 - unheard(book, to, whole).toFloat() / total).coerceIn(0f, 1f))) }
        // Both models at once would be a lot of memory.
        if (!library.now.prefs.readAlong) line.rest()

        on(Telling(writing = true))
        withContext(Dispatchers.IO) {
            val words = all.map { (n, r) -> n to scribe.texts.words(book, n).filter { it.at >= r.first && it.at < r.last } }
            val last = lastOf(words.lastOrNull { it.second.isNotEmpty() }?.second ?: throw Trouble("Nothing was said up to here."))
            var keep = kept(id)
            val passages = words.flatMap { (_, w) -> passages(w) }
            // One for each passage, about a sixth of that for the notes of notes, and the story.
            val steps = passages.count { !it.short } * 7 / 6 + 1
            var done = 0
            suspend fun note(task: String, text: String, most: Int): String {
                val key = key(task + text)
                val note = keep.notes[key] ?: pen.write(RULES, "<text>\n$text\n</text>\n\n$task", most).also { keep = keep.copy(notes = keep.notes + (key to it)); store.write(name(id), Kept.serializer(), keep) }
                on(Telling(writing = true, part = (++done / steps.toFloat()).coerceAtMost(1f)))
                return note
            }
            val notes = folded(passages.map { p -> if (p.short) p else note(NOTE, p, 220) }) { note(FOLD, it.joinToString("\n\n"), 260) }
            val story = Story(note(TELL, fitting(notes).joinToString("\n\n"), 420), to, book.tracks[to.track].key, whole, last)
            store.write(name(id), Kept.serializer(), keep.copy(story = story))
            told.update { it + (id to story) }
            story
        }
    }

    /** What was said up to [to] and is written down, with the track it is in. Nothing is listened to for it. */
    private fun said(book: Book, to: Spot): List<Pair<Int, Word>> = stretches(book, begin(book, to, true), to).flatMap { (n, r) -> scribe.texts.words(book, n).filter { it.at >= r.first && it.at < r.last }.map { n to it } }

    /** The names that were said up to [to], the latest first. */
    suspend fun names(book: Book, to: Spot): List<String> = withContext(Dispatchers.Default) { Names.of(said(book, to).map { it.second.text }) }

    /** What was said of [name] up to [to], word for word. A small model gets too much wrong here, and the book itself says it best. */
    suspend fun who(book: Book, to: Spot, name: String): Who = withContext(Dispatchers.Default) {
        val said = said(book, to)
        val words = said.map { it.second.text }
        val names = Names.of(words)
        var meant = names.find { it.equals(name.trim(), true) } ?: name.trim()
        var all = Names.sentences(words, meant)
        if (all.isEmpty()) { meant = Names.like(names, name) ?: throw Trouble("\u201C$meant\u201D has not come up so far, or was written down in another way."); all = Names.sentences(words, meant) }
        val few = if (all.size <= 5) all else all.take(3) + all.takeLast(2)
        Who(meant, few.map { r -> Spot(said[r.first].first, said[r.first].second.at) to words.subList(r.first, r.last + 1).joinToString(" ") }, all.size, to)
    }

    companion object {
        /** The stretch of a passage. It is counted from the start of the track, so that the same words always make the same passage. */
        const val SPAN = 8 * 60_000L
        /** How far back the last stretch reaches. */
        const val RECENT = 30 * 60_000L
        /** Languages other than English take more tokens for a letter. More than this would leave no room for the answer. */
        private const val LETTERS = 8_500
        private const val FOLD_BY = 6

        internal const val RULES = "You help someone follow an audiobook. Use only what is written in the text you are given. If you recognize the book, add nothing that you know about it, and never hint at what comes later. A machine wrote the words down by ear, so names can be misspelled. Leave out announcements of the reader and advertisements. Write in the language of the text, in plain sentences without headings, lists or remarks of your own."
        // What to do comes after the text. Before it, small models copy the text instead.
        internal const val NOTE = "The text above is one passage of a longer audiobook. Make a note of at most 90 words for someone who is listening to it: who is there, what they do or what is explained, and what has changed at the end."
        internal const val FOLD = "The text above is notes on passages of an audiobook, in order. Condense them into one note of 80 to 120 words. Join what belongs together, drop small details, and keep the names, what matters for the story, and how things stand at the end."
        internal const val TELL = "The text above is notes on everything the listener has heard so far, in order. They return after a break. Retell it to them in your own words, in the present tense and in two or three short paragraphs of 120 to 180 words altogether. Do not copy the notes: say who the main people are and what it is about, then what led to what, and at the end how things stand where they stopped."

        /** Whether there is enough behind [spot] for a story to be of use. */
        fun worth(book: Book, spot: Spot): Boolean = spot.at > 3 * 60_000L || !book.isShow && spot.track > 0

        /** Whether there is more behind [spot] than the last stretch. */
        fun long(book: Book, spot: Spot): Boolean = if (!book.isShow && book.length > 0) book.elapsed(spot) > RECENT * 3 / 2 else spot.at > RECENT * 3 / 2

        /** The [story] of [book] for whoever is at [spot], unless they have gone back since: then it would tell too much. */
        fun fitting(story: Story?, book: Book, spot: Spot): Story? =
            story?.takeIf { s -> book.tracks.getOrNull(s.until.track)?.key == s.track && !s.until.after(spot) && (!book.isShow || s.until.track == spot.track) }

        internal fun Spot.after(o: Spot) = track > o.track || track == o.track && at > o.at

        /** Where a story up to [to] begins. An episode of a show stands for itself. */
        internal fun begin(book: Book, to: Spot, whole: Boolean): Spot {
            val first = if (book.isShow) Spot(to.track) else Spot()
            if (whole) return first
            val back = if (!book.isShow && book.length > 0) book.spotAt(book.elapsed(to) - RECENT) else Spot(to.track, (to.at - RECENT).coerceAtLeast(0))
            // From the start of a passage on, for its note may be there already.
            return back.copy(at = back.at / SPAN * SPAN)
        }

        /** The tracks from [from] to [to], each with the stretch of it that lies between them. */
        internal fun stretches(book: Book, from: Spot, to: Spot): List<Pair<Int, LongRange>> = (from.track..to.track).filter { it in book.tracks.indices }.map { n ->
            n to (if (n == from.track) from.at else 0)..(if (n == to.track) to.at else Texts.end(book.tracks[n]))
        }

        /** The [words] of a track in passages that the model can hold. */
        internal fun passages(words: List<Word>): List<String> = words.groupBy { it.at / SPAN }.toSortedMap().values.flatMap { part ->
            val out = ArrayList<StringBuilder>()
            for (w in part) { if (out.isEmpty() || out.last().length + w.text.length > LETTERS) out += StringBuilder() else out.last().append(' '); out.last().append(w.text) }
            out.map { it.toString() }
        }

        /** So little that it is its own note. */
        private val String.short get() = length < 400

        /** Puts old notes together, six at a time, until few are left. The newest stay as they are, for they matter most. */
        internal suspend fun folded(notes: List<String>, fold: suspend (List<String>) -> String): List<String> {
            val n = (notes.size - 2).coerceAtLeast(0) / FOLD_BY * FOLD_BY
            if (n == 0) return notes
            return folded(notes.take(n).chunked(FOLD_BY).map { fold(it) }, fold) + notes.drop(n)
        }

        /** The [notes], shortened where a very long book has left too many of them. */
        internal fun fitting(notes: List<String>): List<String> {
            if (notes.sumOf { it.length } <= LETTERS) return notes
            val each = LETTERS / notes.size
            return notes.map { n -> if (n.length <= each) n else n.take(each).let { t -> t.take((t.lastIndexOfAny(charArrayOf('.', '!', '?')) + 1).takeIf { it > each / 2 } ?: each) } }
        }

        /** The sentence that was heard last, or the last two when it had only begun. */
        internal fun lastOf(words: List<Word>): String {
            fun ends(w: Word) = w.text.trimEnd('"', '\u201D', '\'').let { t -> t.isNotEmpty() && t.last() in ".!?" && t !in TITLES }
            var from = words.lastIndex
            while (from > 0 && words.size - from < 45 && !(words.size - from >= 8 && ends(words[from - 1]))) from--
            return words.drop(from).joinToString(" ") { it.text }.filter { it !in "\"\u201C\u201D" }.trimEnd(',', ';', ':') + if (ends(words.last())) "" else "\u2026"
        }

        private val TITLES = setOf("Mr.", "Mrs.", "Ms.", "Dr.", "St.")

        private fun key(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

        private fun penOf(line: Tritomite) = Pen { system, prompt, most ->
            val ask = Bundle().apply { putString(Jobs.SYSTEM, system); putString(Jobs.PROMPT, prompt); putDouble(Jobs.TEMPERATURE, 0.2); putInt(Jobs.MOST, most) }
            val text = try { line.work(Jobs.WRITE, ask).getString(Jobs.TEXT).orEmpty() } catch (e: TritomiteTrouble) {
                Journal.note("Story", "${e.message}")
                throw Trouble(e.message ?: "Tritomite could not write that.")
            }
            text.replace(Regex("(?s)<think>.*?</think>"), "").trim().ifEmpty { throw Trouble("The model wrote nothing. Try again.") }
        }
    }
}
