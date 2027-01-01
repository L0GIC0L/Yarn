package com.l0gic0l.materialaudiobook.data

import com.l0gic0l.materialaudiobook.source.Series
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlin.math.roundToInt

/** Everything the app knows. */
data class Shelf(
    val books: List<Book> = emptyList(),
    val progress: Map<String, Progress> = emptyMap(),
    /** Seconds listened on each day, by its date. */
    val days: Map<String, Long> = emptyMap(),
    val prefs: UiPrefs = UiPrefs(),
    val sources: List<Source> = emptyList(),
    /** What was listened to and when, by the id of the book. */
    val heard: Map<String, Heard> = emptyMap(),
) {
    fun book(id: String?): Book? = books.firstOrNull { it.id == id }
    fun of(book: Book): Progress = progress[book.id] ?: Progress()

    /** How fast to play a book with the progress [p]: at its own speed, or so that its reader keeps the pace the person likes. */
    fun speedOf(p: Progress): Float = p.speed ?: if (prefs.pace > 0 && p.words > 0) ((prefs.pace.toFloat() / p.words * 20).roundToInt() / 20f).coerceIn(0.7f, 2.5f) else prefs.speed

    /** What is left of [book], in ms, by the clock of someone who listens at their speed, unless they want the length of the recording. */
    fun left(book: Book): Long? = of(book).let { p -> book.left(p.spot)?.let { if (prefs.realTime) (it / speedOf(p)).toLong() else it } }

    /** Books begun and not finished, the latest first. */
    val current: List<Book> get() = books.filter { of(it).started }.sortedByDescending { of(it).heard }

    /** The book someone asked for aloud, by its title or its author; without words the one they are in. */
    fun sought(words: String?): Book? {
        val q = words?.trim().orEmpty()
        if (q.isEmpty()) return current.firstOrNull()
        return books.firstOrNull { it.title.contains(q, ignoreCase = true) } ?: books.firstOrNull { it.author.contains(q, ignoreCase = true) } ?: current.firstOrNull()
    }

    /** The categories there are, by name. */
    val categories: List<String> get() = books.flatMap { it.shelves }.distinct().sortedBy { it.lowercase() }

    /** The books of the series [name], in order. */
    fun series(name: String): List<Book> = if (name.isEmpty()) emptyList() else books.filter { it.series.equals(name, ignoreCase = true) }.sortedWith(compareBy({ it.number ?: Double.MAX_VALUE }, { it.title.lowercase() }))
    val seriesNames: List<String> get() = books.map { it.series }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    /** What comes after [book] in its series and has not been heard to its end. */
    fun after(book: Book): Book? = series(book.series).let { all -> all.drop(all.indexOfFirst { it.id == book.id } + 1).firstOrNull { !of(it).finished && it.tracks.isNotEmpty() } }

    fun secondsOn(day: LocalDate): Long = days[day.toString()] ?: 0

    /** Days in a row with some listening, up to [today]. Today counts once there is any, and breaks nothing before that. */
    fun streak(today: LocalDate): Int {
        var day = if (secondsOn(today) >= STREAK) today else today.minusDays(1)
        var n = 0
        while (secondsOn(day) >= STREAK) { n++; day = day.minusDays(1) }
        return n
    }

    private companion object { const val STREAK = 60 }
}

/** What a backup holds. Tokens of servers stay out of it. */
@Serializable
data class Backup(val books: List<Book>, val progress: Map<String, Progress>, val days: Map<String, Long>, val prefs: UiPrefs, val sources: List<Source> = emptyList(), val heard: Map<String, Heard> = emptyMap())

/** Keeps the [Shelf] and writes down what changes. */
@OptIn(FlowPreview::class)
class Library(private val store: Store, val folder: File, private val scope: CoroutineScope, private val io: CoroutineDispatcher, private val vault: Vault, private val outside: Outside = Outside.None) {
    private val shelf = MutableStateFlow(
        Shelf(
            store.read(BOOKS, books).orEmpty(), store.read(PROGRESS, progress).orEmpty(), store.read(DAYS, days).orEmpty(),
            store.read(PREFS, UiPrefs.serializer()) ?: UiPrefs(), store.read(SOURCES, sources).orEmpty().map { it.secrets { s -> vault.open(s).orEmpty() } }, store.read(HEARD, heard).orEmpty(),
        ),
    )
    val state: StateFlow<Shelf> = shelf.asStateFlow()
    val now: Shelf get() = shelf.value

    init {
        fun <T> keep(name: String, of: KSerializer<T>, dress: (T) -> T = { it }, pick: (Shelf) -> T) =
            shelf.map { pick(it) }.distinctUntilChanged().drop(1).sample(400).onEach { runCatching { store.write(name, of, dress(it)) } }.flowOn(io).launchIn(scope)
        keep(BOOKS, books) { it.books }
        keep(PROGRESS, progress) { it.progress }
        keep(DAYS, days) { it.days }
        keep(HEARD, heard) { it.heard }
        keep(PREFS, UiPrefs.serializer()) { it.prefs }
        keep(SOURCES, sources, { all -> all.map { it.secrets { s -> vault.seal(s).orEmpty() } } }) { it.sources }
    }

    fun prefs(change: UiPrefs.() -> UiPrefs) = shelf.update { it.copy(prefs = it.prefs.change()) }

    /** Adds a book, or what is new in one that is there already. Its downloads stay. */
    fun add(book: Book, at: Long = System.currentTimeMillis()) = shelf.update { s ->
        val old = s.book(book.id)
        if (old == null) return@update s.copy(books = s.books + book.copy(added = at).placed())
        val new = old.renewed(book)
        s.copy(books = s.books.map { if (it.id == book.id) new else it }, progress = s.progress.moved(old, new))
    }

    fun change(id: String, change: Book.() -> Book) = shelf.update { s -> s.copy(books = s.books.map { if (it.id == id) it.change() else it }) }

    /** Splits the track at [url] into [chapters], in every book that has it whole. */
    fun split(url: String, chapters: List<Chapter>) {
        if (chapters.size < 2) return
        for (b in now.books) if (b.tracks.any { it.url == url }) change(b.id) {
            val at = tracks.indexOfFirst { it.url == url }
            if (at < 0 || marks.any { it.track == at }) this else copy(marks = (marks + chapters.map { it.copy(track = at) }).sortedWith(compareBy({ it.track }, { it.at })))
        }
    }

    /** Puts books into a series as they come, each with its number. */
    fun series(name: String, numbers: Map<String, Double?>) = shelf.update { s -> s.copy(books = s.books.map { b -> if (b.id in numbers) b.copy(series = name, number = if (name.isEmpty()) null else numbers[b.id]) else b }) }

    fun changeTrack(id: String, track: Int, change: Track.() -> Track) = change(id) { copy(tracks = tracks.mapIndexed { i, t -> if (i == track) t.change() else t }) }
    fun progress(id: String, change: Progress.() -> Progress) = shelf.update { s -> s.copy(progress = s.progress + (id to (s.progress[id] ?: Progress()).change())) }

    fun remove(id: String) {
        clearOutside(now.book(id))
        shelf.update { s -> s.copy(books = s.books.filter { it.id != id }, progress = s.progress - id) }
        folderOf(id).deleteRecursively()
    }

    /** Puts back what [remove] took, except for its downloads. */
    fun restore(book: Book, progress: Progress) = shelf.update { s ->
        s.copy(books = s.books + book.bare(), progress = s.progress + (book.id to progress))
    }

    fun deleteDownloads(id: String) {
        clearOutside(now.book(id))
        change(id) { bare() }
        folderOf(id).listFiles()?.filter { !it.name.startsWith("cover") }?.forEach { it.delete() }
    }

    /** Deletes the copies that came ahead of listening and lie before track [until]. */
    fun clearHeard(id: String, until: Int) {
        val book = now.book(id) ?: return
        val old = book.tracks.take(until).filter { it.ahead && it.file != null }
        if (old.isEmpty()) return
        dropCopies(book, old)
        change(id) { copy(tracks = tracks.map { t -> if (old.any { it.url == t.url }) t.copy(file = null, bytes = 0, ahead = false) else t }) }
    }

    /** Deletes the downloaded copy of one track. */
    fun deleteDownload(id: String, track: Int) {
        val book = now.book(id) ?: return
        dropCopies(book, listOfNotNull(book.tracks.getOrNull(track)))
        changeTrack(id, track) { copy(file = null, bytes = 0, ahead = false) }
    }

    /** Deletes the downloaded copies of [tracks] of [book]. */
    fun dropCopies(book: Book, tracks: List<Track>) {
        val (out, own) = tracks.mapNotNull { it.file }.partition { it.isOutside }
        own.forEach { File(folderOf(book.id), it).delete() }
        if (book.folder != null && out.isNotEmpty()) scope.launch(io) { outside.delete(book.folder, out) }
    }

    private fun clearOutside(book: Book?) {
        val folder = book?.folder ?: return
        val files = book.tracks.mapNotNull { it.file }.filter { it.isOutside }
        scope.launch(io) { outside.delete(folder, files) }
    }

    fun listened(seconds: Long, day: LocalDate = LocalDate.now(), book: Book? = null) = shelf.update { s ->
        val h = book?.let { b -> (s.heard[b.id] ?: Heard(b.title)).run { copy(title = b.title, author = b.author, days = days + (day.toString() to (days[day.toString()] ?: 0) + seconds)) } }
        s.copy(days = s.days + (day.toString() to s.secondsOn(day) + seconds), heard = if (h == null) s.heard else s.heard + (book.id to h))
    }

    fun addSource(source: Source) = shelf.update { s -> s.copy(sources = if (s.sources.any { it.id == source.id }) s.sources.map { if (it.id == source.id) source else it } else s.sources + source) }

    /** Changes a source that is still there. */
    fun changeSource(id: String, change: Source.() -> Source) = shelf.update { s -> s.copy(sources = s.sources.map { if (it.id == id) it.change() else it }) }
    fun removeSource(id: String) = shelf.update { s -> s.copy(sources = s.sources.filter { it.id != id }) }

    fun folderOf(id: String) = File(folder, id.map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }.joinToString(""))

    /** The address of the downloaded copy of each track, or null where there is none any more. */
    fun copiesOf(book: Book): List<String?> {
        val there = if (book.folder != null && book.tracks.any { it.file?.isOutside == true }) outside.inside(book.folder) else emptySet()
        val folder = folderOf(book.id)
        return book.tracks.map { t -> t.file?.let { f -> if (f.isOutside) f.takeIf { it in there } else File(folder, f).takeIf { it.exists() }?.toURI()?.toString() } }
    }

    /** Writes at once what otherwise waits a moment. */
    fun flush() {
        val s = now
        runCatching { store.write(PROGRESS, progress, s.progress); store.write(DAYS, days, s.days); store.write(HEARD, heard, s.heard) }
    }

    fun backup(): String = now.run { AppJson.encodeToString(Backup.serializer(), Backup(books.map { it.bare() }, progress, days, prefs.copy(folder = "", backupTo = "", backupTrouble = "", backedUp = 0), sources.map { it.copy(token = "", user = "", renew = "", device = "") }, heard)) }

    /** Adds what is in a backup. Where both know a book, the one heard last wins. */
    fun restore(text: String): Int {
        val b = AppJson.decodeFromString(Backup.serializer(), text)
        shelf.update { s ->
            val known = s.books.map { it.id }.toSet()
            s.copy(
                books = s.books + b.books.filter { it.id !in known },
                progress = (s.progress.keys + b.progress.keys).associateWith { id -> listOfNotNull(s.progress[id], b.progress[id]).maxBy { it.heard } },
                days = (s.days.keys + b.days.keys).associateWith { maxOf(s.days[it] ?: 0, b.days[it] ?: 0) },
                heard = b.heard + s.heard.mapValues { (id, h) -> b.heard[id]?.let { o -> h.copy(days = (h.days.keys + o.days.keys).associateWith { maxOf(h.days[it] ?: 0, o.days[it] ?: 0) }) } ?: h },
                // The folders of another phone mean nothing here.
                prefs = b.prefs.copy(folder = s.prefs.folder, backupTo = s.prefs.backupTo, backupTrouble = s.prefs.backupTrouble, backedUp = s.prefs.backedUp),
                sources = s.sources + b.sources.filter { n -> s.sources.none { it.id == n.id } },
            )
        }
        return b.books.size
    }

    private companion object {
        const val BOOKS = "books.json"
        const val PROGRESS = "progress.json"
        const val DAYS = "days.json"
        const val HEARD = "heard.json"
        const val PREFS = "settings.json"
        const val SOURCES = "sources.json"
        val books = ListSerializer(Book.serializer())
        val progress = MapSerializer(String.serializer(), Progress.serializer())
        val days = MapSerializer(String.serializer(), Long.serializer())
        val heard = MapSerializer(String.serializer(), Heard.serializer())
        val sources = ListSerializer(Source.serializer())
    }
}

private val String.isOutside get() = startsWith("content:")

/** This book in the series its title names, unless it is in one already. */
private fun Book.placed(): Book = if (series.isNotEmpty() || isShow) this else Series.of(title)?.let { copy(series = it.name, number = it.number) } ?: this

/** This book without its downloads. */
private fun Book.bare() = copy(folder = null, tracks = tracks.map { it.copy(file = null, bytes = 0, ahead = false) })

/** Finds the track of this list that a feed now tells of anew: by its name there, by its address, or by the address without what the server adds to it. */
internal fun List<Track>.twins(): (Track) -> Track? {
    fun bare(t: Track) = t.url.substringBefore('?')
    val names = filter { it.guid.isNotEmpty() }.associateBy { it.guid }
    val urls = associateBy { it.url }
    val bare = filter { it.guid.isEmpty() }.groupBy(::bare).filterValues { it.size == 1 }
    return { t -> names[t.guid] ?: urls[t.url] ?: bare[bare(t)]?.single()?.takeIf { t.guid.isNotEmpty() } }
}

/** This book with the tracks of [new], which may have more of them. What is known about a track that stays is kept. */
private fun Book.renewed(new: Book): Book {
    val twin = tracks.twins()
    val show = show ?: new.show
    val fresh = new.tracks.map { t -> twin(t)?.let { o -> o to t.copy(file = o.file, bytes = o.bytes, ahead = o.ahead, seconds = if (o.file != null && o.seconds > 0 || t.seconds <= 0) o.seconds else t.seconds) } ?: (null to t) }
    // Feeds of shows let go of old episodes. Here they stay, and so do the numbers of all others.
    val all = if (show == true) { val now = fresh.filter { it.first != null }.associate { it.first!!.url to it.second }; tracks.map { now[it.url] ?: it } + fresh.filter { it.first == null }.map { it.second } } else fresh.map { it.second }
    val at = fresh.mapNotNull { (o, t) -> o?.let { it.url to all.indexOf(t) } }.toMap() + if (show == true) tracks.withIndex().associate { (i, t) -> t.url to i } else emptyMap()
    return new.copy(
        added = added, folder = folder, shelves = shelves, fresh = this.fresh, show = show, series = series.ifEmpty { new.series }, number = if (series.isEmpty()) new.number else number, cover = cover?.takeIf { it.startsWith("/") } ?: new.cover, tracks = all,
        marks = new.marks.ifEmpty { marks.mapNotNull { m -> tracks.getOrNull(m.track)?.let { at[it.url] }?.let { m.copy(track = it) } }.sortedWith(compareBy({ it.track }, { it.at })) },
    )
}

/** Where tracks moved, because a feed put new ones in front, places in the book move with them. */
private fun Map<String, Progress>.moved(old: Book, new: Book): Map<String, Progress> {
    val p = this[old.id] ?: return this
    val twin = old.tracks.twins()
    val to = new.tracks.withIndex().mapNotNull { (i, t) -> twin(t)?.let { it.url to i } }.toMap()
    fun Spot.moved() = old.tracks.getOrNull(track)?.let { to[it.url] }?.let { copy(track = it) } ?: Spot(track.coerceIn(0, (new.tracks.size - 1).coerceAtLeast(0)), at)
    return this + (old.id to p.copy(spot = p.spot.moved(), bookmarks = p.bookmarks.map { it.copy(spot = it.spot.moved()) }, trail = p.trail.map { it.copy(spot = it.spot.moved()) }, ways = p.ways.map { it.copy(spot = it.spot.moved()) }))
}

private fun Source.secrets(change: (String) -> String) = copy(token = if (token.isEmpty()) "" else change(token), renew = if (renew.isEmpty()) "" else change(renew))
