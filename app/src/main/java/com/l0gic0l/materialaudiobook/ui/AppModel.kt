package com.l0gic0l.materialaudiobook.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Ear
import com.l0gic0l.materialaudiobook.data.Bookmark
import com.l0gic0l.materialaudiobook.data.Journal
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.PhoneFolder
import com.l0gic0l.materialaudiobook.data.Source
import com.l0gic0l.materialaudiobook.data.SourceKind
import com.l0gic0l.materialaudiobook.data.Song
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.data.UiPrefs
import com.l0gic0l.materialaudiobook.ui.settings.reset
import com.l0gic0l.materialaudiobook.source.Hit
import com.l0gic0l.materialaudiobook.source.Leaf
import com.l0gic0l.materialaudiobook.source.Links
import com.l0gic0l.materialaudiobook.source.Part
import com.l0gic0l.materialaudiobook.source.Parts
import com.l0gic0l.materialaudiobook.source.Place
import com.l0gic0l.materialaudiobook.source.Locked
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.materialaudiobook.source.Wish
import com.l0gic0l.materialaudiobook.source.YouTube
import com.l0gic0l.materialaudiobook.source.idOf
import com.l0gic0l.materialaudiobook.work.BackupWorker
import com.l0gic0l.materialaudiobook.work.EpisodesWorker
import android.content.ClipData
import androidx.core.content.FileProvider
import com.l0gic0l.materialaudiobook.ui.components.coverOf
import com.l0gic0l.materialaudiobook.ui.components.hueOf
import com.l0gic0l.materialaudiobook.ui.components.mainHue
import com.l0gic0l.materialaudiobook.ui.player.QuoteCard
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Something to tell the person, and what they can do about it. */
class Notice(val text: String, val action: String? = null, val until: Long = Long.MAX_VALUE, val act: () -> Unit = {})

/** A book that is looked at without being in the library. */
data class Preview(val hit: Hit, val source: Source? = null, val book: Book? = null, val trouble: String? = null)

/**
 * A book that is being put together from several videos. Those that are taken come first, in the order of the book. [from]
 * is the page of the video it began with, and [book] the one in the library whose parts these are.
 */
data class Gather(val title: String = "", val author: String = "", val parts: List<Part> = emptyList(), val searching: Boolean = false, val trouble: String? = null, val from: String? = null, val book: String? = null, val videos: Boolean = true) {
    val taken: List<Hit> get() = parts.filter { it.on }.map { it.hit }
    val others: List<Hit> get() = parts.filter { !it.on }.map { it.hit }
    fun with(taken: List<Hit>, others: List<Hit> = this.others) = copy(parts = taken.map { Part(it) } + others.filter { h -> taken.none { it.id == h.id } }.distinctBy { it.id }.map { Part(it, false) })
}

/** What a search has found so far. */
data class Finds(val wish: Wish = Wish(), val hits: List<Hit> = emptyList(), val page: Int = 0, val loading: Boolean = false, val end: Boolean = false, val trouble: String? = null)

class AppModel(application: Application) : AndroidViewModel(application) {
    val app = application as AudiobookApp
    val library = app.library
    val player = app.player
    val shelf = library.state

    private val notices = Channel<Notice>(Channel.BUFFERED)
    val told = notices.receiveAsFlow()
    /** Uses the model [ear] from now on, and goes to Tritomite for it where it is missing. */
    fun getEar(ear: Ear) { prefs { copy(ear = ear) }; if (ear !in app.voices.there.value) openTritomite(ear) }

    fun openTritomite(ear: Ear? = null) = try { app.startActivity(app.voices.opening(ear)) } catch (_: ActivityNotFoundException) { tell("No app here can open that page") }

    /** Goes to Tritomite for a model that writes. */
    fun openWriter() = try { app.startActivity(app.teller.opening()) } catch (_: ActivityNotFoundException) { tell("No app here can open that page") }

    /** Has the story of a book told up to where the person is: from the start, or only the last stretch. */
    fun tellStory(id: String, whole: Boolean) = app.stories.start(id, whole)

    /** Writes down the words of every download. */
    fun writeDownloads() {
        val start = { app.writing.startAll(); tell(if (library.now.prefs.writeCharging) "Your downloads are written down while the phone charges" else "Writing down your downloads") }
        if (app.voices.there.value.isNotEmpty()) return start()
        openTritomite(library.now.prefs.ear)
        tell("Get the speech model first, then try again")
    }

    private var pacing: Job? = null
    /** Why the pace could not be kept. It is said where that was asked for, as a message would lie behind the sheet. */
    val noPace = MutableStateFlow<String?>(null)
    /** Has every book read at the pace that [book] has now, or each at its own speed again. */
    fun samePace(book: Book, on: Boolean) {
        pacing?.cancel()
        noPace.value = null
        val speed = player.now.value.speed
        if (!on) {
            library.progress(book.id) { copy(speed = speed) }
            prefs { copy(pace = 0) }
            return
        }
        pacing = viewModelScope.launch {
            val able = app.pacer.can(book, player.spot)
            val words = app.pacer.find(book, player.spot)
            if (words == null) { noPace.value = if (able) "The reader can't be understood here. Try again further on" else "Yarn needs the speech model for that. It is in the settings, under Read along"; return@launch }
            // In this order the book keeps its speed all the while.
            prefs { copy(pace = (words * speed).roundToInt()) }
            library.progress(book.id) { copy(speed = null) }
            player.applySpeed()
        }
    }

    fun quote(book: Book, spot: Spot, text: String) {
        val mark = Bookmark(System.currentTimeMillis(), spot, quote = text)
        library.progress(book.id) { copy(bookmarks = bookmarks + mark) }
        tell("Quote saved", "Undo") { library.progress(book.id) { copy(bookmarks = bookmarks - mark) } }
    }

    /** Shares [text] as a picture in the color of the cover. */
    fun shareCard(book: Book, text: String) = hand("image/png", "${nameFor(book)}.png") { to ->
        val cover = book.cover?.let { coverOf(app, it, 420) }
        val picture = withContext(Dispatchers.Default) { QuoteCard(app).paint(text, book.title, book.author, cover?.let(::mainHue) ?: hueOf(book.title), cover) }
        withContext(Dispatchers.IO) { to.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    /** Shares how [text] sounds, which is said at [spot]. */
    fun shareClip(book: Book, spot: Spot, text: String) = hand("audio/mp4", "${nameFor(book)}.m4a") { to ->
        val range = withContext(Dispatchers.IO) { app.scribe.texts.time(book, spot, text) }
        app.scribe.clip(book, spot.track, range, to)
    }

    private fun nameFor(book: Book) = book.title.map { if (it.isLetterOrDigit() || it in " -_") it else ' ' }.joinToString("").trim().take(60).ifEmpty { "Quote" }

    private var handing: Job? = null
    /** Has [make] write a file, and lets the person choose an app for it. */
    private fun hand(type: String, name: String, make: suspend (File) -> Unit) {
        handing?.cancel()
        handing = viewModelScope.launch {
            try {
                val to = withContext(Dispatchers.IO) { File(app.cacheDir, "shared").apply { deleteRecursively(); mkdirs() }.resolve(name) }
                make(to)
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", to)
                val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = ClipData.newRawUri(null, uri)
                app.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) { tell(trouble(e)) }
        }
    }

    fun tell(text: String, action: String? = null, until: Long = Long.MAX_VALUE, act: () -> Unit = {}) { notices.trySend(Notice(text, action, until, act)) }

    init {
        viewModelScope.launch { player.messages.collect { tell(it, "Try again", act = player::again) } }
        viewModelScope.launch { player.hints.collect { tell(it) } }
        viewModelScope.launch { shelf.map { s -> s.prefs.newEpisodes && s.books.any { it.origin == Origin.FEED } }.distinctUntilChanged().collect { EpisodesWorker.watch(app, it) } }
        viewModelScope.launch { shelf.map { it.prefs.storyReady to it.prefs.wifiOnly }.distinctUntilChanged().collect { (on, wifi) -> app.stories.keepReady(on, wifi) } }
        // Whoever looks at the app much later does not care any more.
        viewModelScope.launch { player.dodged.collect { s -> tell(s.kind.done, "Undo", System.currentTimeMillis() + 10_000) { player.hear(s) } } }
    }

    private val scope get() = viewModelScope
    private fun trouble(e: Exception): String { if (e is CancellationException) throw e; Journal.note("App", "$e"); return e.message?.takeIf { e is Trouble } ?: "Something went wrong. Try again." }

    fun prefs(change: UiPrefs.() -> UiPrefs) = library.prefs(change)

    /** Puts the settings back, and offers the way back. */
    fun resetPrefs() { val before = library.now.prefs; prefs { reset() }; tell("Settings are as at first", "Undo") { prefs { before } } }

    fun forgetStreams() {
        val size = player.streamed
        // What plays right now may still need its piece.
        if (player.now.value.playing) tell("Pause the book first") else { scope.launch(Dispatchers.IO) { player.forgetStreams() }; tell(if (size > 0) "Cleared ${megabytes(size)}" else "There was nothing") }
    }

    // Search

    private val found = mutableStateMapOf<Place, Finds>()
    private val searches = HashMap<Place, Job>()

    /** Where the person looks now. */
    var place by mutableStateOf(Place.LIBRIVOX)
        private set
    fun findsOf(place: Place): Finds = found[place] ?: Finds(Wish(place = place))
    var finds: Finds
        get() = findsOf(place)
        internal set(new) { place = new.wish.place; found[place] = new }

    /** Turns to another [place], and looks for the same words there. */
    fun turnTo(place: Place) {
        val last = finds.wish
        this.place = place
        val there = findsOf(place)
        val wish = there.wish.copy(words = last.words, genre = last.genre, tongue = last.tongue)
        if (wish != there.wish || there.page == 0 && !there.loading) search(wish)
    }

    /** Looks for [wish]; with [typing] it waits until the person has stopped. */
    fun search(wish: Wish, typing: Boolean = false) {
        searches[wish.place]?.cancel()
        finds = Finds(wish, loading = true)
        searches[wish.place] = scope.launch { if (typing) delay(if (wish.place == Place.YOUTUBE || wish.place == Place.PODCASTS) 900 else 450); more(wish, 1) }
    }

    fun searchOn(place: Place = this.place) {
        val now = findsOf(place)
        if (now.loading || now.end || now.page == 0) return
        found[place] = now.copy(loading = true, trouble = null)
        searches[place] = scope.launch { more(now.wish, now.page + 1) }
    }

    private suspend fun more(wish: Wish, page: Int) {
        found[wish.place] = try {
            val new = when (wish.place) {
                Place.YOUTUBE -> app.youtube.search(wish, page)
                Place.PODCASTS -> app.podcasts.search(wish, page)
                Place.LIBRIVOX, Place.GUTENBERG, Place.RADIO -> app.archive.search(wish, page)
            }
            findsOf(wish.place).copy(hits = (findsOf(wish.place).hits + new).distinctBy { it.id }, page = page, loading = false, end = new.isEmpty(), trouble = null)
        } catch (e: Exception) {
            findsOf(wish.place).copy(loading = false, trouble = trouble(e))
        }
    }

    // Books that are only looked at

    val previews = mutableStateMapOf<String, Preview>()

    /** Opens what a list shows, and gives the id its page goes by. */
    fun look(hit: Hit, source: Source? = null): String {
        val id = when (hit.origin) { Origin.LIBRIVOX, Origin.ARCHIVE -> "ia-${hit.id}"; Origin.SERVER -> idOf("abs", "${source?.id}/${hit.id}"); else -> hit.id }
        if (library.now.book(id) == null && previews[id]?.book == null) { previews[id] = Preview(hit, source); load(id) }
        return id
    }

    fun load(id: String) {
        val p = previews[id] ?: return
        previews[id] = p.copy(trouble = null)
        scope.launch {
            previews[id] = try {
                val book = when {
                    p.source != null -> app.servers.book(p.source, p.hit)
                    p.hit.origin == Origin.YOUTUBE -> app.youtube.book(p.hit.link)
                    p.hit.origin == Origin.FEED -> app.links.book(p.hit.link)
                    else -> app.archive.book(p.hit.id, library.now.prefs.smallFiles)
                }
                p.copy(book = book.copy(id = id), trouble = null)
            } catch (e: Exception) {
                p.copy(trouble = trouble(e))
            }
        }
    }

    // Music beside the book

    /** What a search for music has found. */
    var songs by mutableStateOf(Finds())
        internal set
    private var humming: Job? = null

    /** Looks for music on YouTube; an address is added at once. */
    fun findMusic(words: String) {
        humming?.cancel()
        if (words.isBlank()) { songs = Finds(); return }
        songs = Finds(loading = true)
        humming = scope.launch {
            songs = try {
                if (Links.addressIn(words) != null) { app.links.book(words).let { b -> addMusic(songsOf(b)) }; Finds() }
                else app.youtube.music(words.trim()).let { Finds(hits = it, trouble = if (it.isEmpty()) "Nothing found" else null) }
            } catch (e: Exception) { Finds(trouble = trouble(e)) }
        }
    }

    private fun songsOf(b: Book) = b.tracks.map { Song(it.title.ifEmpty { b.title }, b.author, it.url) }

    fun addMusic(new: List<Song>) { if (new.isNotEmpty()) prefs { copy(music = (music + new).distinctBy { it.url }, musicOn = true) } }
    fun addMusicFiles(files: List<Uri>) {
        scope.launch { try { addMusic(songsOf(app.device.files(files))) } catch (e: Exception) { tell(trouble(e)) } }
    }

    // Books in several videos

    var gather by mutableStateOf<Gather?>(null)
        internal set

    /** The videos chosen so far, in that order; null while none are being chosen. */
    var picked by mutableStateOf<List<Hit>?>(null)
        internal set
    fun pick(hit: Hit) { picked = picked.orEmpty().let { if (hit in it) it - hit else it + hit } }
    fun startPicking() { picked = emptyList() }
    fun stopPicking() { picked = null }
    fun gatherPicked() {
        val all = picked.orEmpty()
        if (all.isEmpty()) return
        // Titles that count tell the order better than the order of the touches.
        val sorted = if (all.map { Parts.numbers(it.title) }.let { n -> n.all { it.isNotEmpty() } && n.distinct().size == n.size }) Parts.sorted(all) else all
        gather = Gather(titleOf(sorted), sorted[0].author, sorted.map { Part(it) })
    }

    private fun titleOf(parts: List<Hit>) = Parts.nameOf(parts[0].title).ifEmpty { parts[0].title }

    /** What was found to go with a video, by the id of its page. */
    val series = mutableStateMapOf<String, Gather>()

    /** Looks for the other parts of the book that the video [book] is a part of. */
    fun findParts(book: Book, id: String = book.id) {
        if (series[id]?.searching == true || series[id]?.parts?.isNotEmpty() == true) return
        val track = book.tracks.singleOrNull()?.takeIf { it.page } ?: return
        val seed = Hit(idOf("yt", track.url.substringAfter("v=").substringBefore('&')), track.title, book.author, book.cover, track.seconds, Origin.YOUTUBE, track.url)
        val start = Gather(titleOf(listOf(seed)), book.author, listOf(Part(seed)), from = id, book = id.takeIf { library.now.book(it) != null })
        series[id] = start.copy(searching = true)
        scope.launch {
            val done = try { start.copy(parts = app.youtube.parts(seed)) } catch (e: Exception) { start.copy(trouble = trouble(e)) }
            series[id] = done
            // The person may have opened it meanwhile, and begun to choose.
            changeGather {
                if (from != id) this
                else if (taken.size < 2 && others.isEmpty()) copy(parts = done.parts, searching = false, trouble = done.trouble)
                else with(taken, others + done.parts.map { it.hit }).copy(searching = false)
            }
        }
    }

    /** Shows what goes with the video [book], and looks for it where nobody has yet. */
    fun openParts(book: Book) {
        val known = series[book.id]
        if (known == null || known.trouble != null) { series.remove(book.id); findParts(book) }
        gather = series[book.id]?.copy(book = book.id.takeIf { library.now.book(it) != null })
    }

    /** Opens the parts of a book in the library, to put them in order. */
    fun arrange(book: Book) {
        val hits = book.tracks.map { t -> Hit(if (t.page) idOf("yt", t.url.substringAfter("v=").substringBefore('&')) else t.url, t.title, book.author, null, t.seconds, book.origin, t.url) }
        gather = Gather(book.title, book.author, hits.map { Part(it) }, book = book.id, videos = book.origin == Origin.YOUTUBE)
    }

    private var looking: Job? = null

    /** Looks on YouTube for more videos that could be parts. */
    fun findMore(words: String) {
        if (words.isBlank()) return
        looking?.cancel()
        changeGather { copy(searching = true, trouble = null) }
        looking = scope.launch {
            try {
                val new = app.youtube.lookFor(words.trim())
                changeGather { with(taken, new + others).copy(searching = false, trouble = if (new.isEmpty()) "Nothing found. Try fewer words." else null) }
            } catch (e: Exception) {
                changeGather { copy(searching = false, trouble = trouble(e)) }
            }
        }
    }

    fun closeGather() { looking?.cancel(); gather = null }
    fun changeGather(change: Gather.() -> Gather) { gather = gather?.change() }
    fun takePart(hit: Hit) = changeGather { with(Parts.put(taken, hit)) }
    fun dropPart(hit: Hit) = changeGather { with(taken - hit, listOf(hit) + others) }

    /** Makes one book of the parts that are taken, and gives its id. */
    fun finishGather(): String? {
        val g = gather ?: return null
        val parts = g.taken.ifEmpty { return null }
        val made = YouTube.bookOf(parts, g.title.trim().ifEmpty { titleOf(parts) }, g.author.trim())
        val old = library.now.book(g.book)
        looking?.cancel()
        gather = null
        picked = null
        if (old != null) { rearrange(old, made); return old.id }
        val book = made
        add(book)
        tell("Added ${book.title}")
        return book.id
    }

    /** Gives the book [old] the parts of [new], and keeps all else that is known about it. */
    private fun rearrange(old: Book, new: Book) {
        app.downloads.stop(old.id)
        player.close(old.id)
        val known = old.tracks.associateBy { it.url }
        val tracks = new.tracks.map { known[it.url] ?: it }
        val gone = old.tracks.filter { t -> tracks.none { it.url == t.url } }
        library.dropCopies(old, gone)
        val at = tracks.withIndex().associate { (i, t) -> t.url to i }
        library.add(old.copy(title = new.title, author = new.author, tracks = tracks, marks = old.marks.mapNotNull { m -> old.tracks.getOrNull(m.track)?.let { at[it.url] }?.let { m.copy(track = it) } }))
        series.remove(old.id)
        tell("Saved ${new.title}")
    }

    // The library

    fun add(book: Book) {
        val new = library.now.book(book.id) == null
        library.add(book)
        if (new && library.now.prefs.downloadOnAdd && !book.isShow && !book.onDevice && book.tracks.isNotEmpty()) download(book)
        if (new) catchUp(book.id)
    }

    /** Goes on from where another app of the same server is, if the person listened there last. */
    fun catchUp(id: String) {
        val book = library.now.book(id) ?: return
        val source = sourceOf(book) ?: return
        scope.launch {
            val there = app.servers.heard(source, book) ?: return@launch
            // Nobody wants to be pulled away while listening.
            if (player.now.value.let { it.book == id && it.playing } || library.now.of(book).heard >= there.at) return@launch
            val spot = if (there.finished) Spot() else book.spotAt(there.elapsed)
            library.progress(id) { copy(spot = spot, finished = there.finished, heard = there.at) }
            player.follow(id, spot)
        }
    }

    fun sourceOf(book: Book): Source? = if (book.origin != Origin.SERVER) null else library.now.sources.firstOrNull { book.link.startsWith(it.url.trimEnd('/') + "/") }

    fun play(book: Book, at: Spot? = null) {
        if (library.now.book(book.id) == null) add(book)
        val known = library.now.book(book.id) ?: return
        // Somewhere else in the book that is playing is a jump, with a way back.
        if (at != null && player.now.value.book == book.id && player.exo.mediaItemCount == known.tracks.size) { player.jump(at); player.exo.play() } else player.open(known, at)
    }

    fun remove(book: Book) = removeAll(listOf(book))

    fun removeAll(books: List<Book>) {
        val before = books.map { it to library.now.of(it) }
        for (b in books) { player.close(b.id); app.downloads.stop(b.id); previews.remove(b.id); app.writing.stop(b.id); app.stories.stop(b.id); library.remove(b.id) }
        // What was written down stays until nobody can want the books back.
        scope.launch { delay(60_000); for (b in books) if (library.now.book(b.id) == null) { app.scribe.texts.drop(b.id); app.teller.drop(b.id) } }
        tell(if (books.size == 1) "Removed ${books[0].title}" else "Removed ${books.size} books", "Undo") { before.forEach { (b, p) -> library.restore(b, p) } }
    }

    fun finish(books: List<Book>, done: Boolean) = books.forEach { b -> library.progress(b.id) { if (done) copy(finished = true, spot = Spot(), heard = System.currentTimeMillis()) else copy(finished = false, heard = 0) } }

    fun download(book: Book, one: Track? = null) {
        if (library.now.book(book.id) == null) library.add(book)
        // All of a show would fill the phone.
        val track = one ?: if (book.isShow) book.tracks.getOrNull(library.now.of(book).entry(book).track) else null
        app.downloads.start(book.id, library.now.prefs.wifiOnly, track?.key)
    }

    /** When the feed of a show was asked last, by its id. */
    private val asked = HashMap<String, Long>()

    /** Looks for new episodes when the person opens a show, without a word. */
    fun refresh(id: String) {
        val book = library.now.book(id)?.takeIf { it.origin == Origin.FEED && it.link.isNotEmpty() } ?: return
        if (book.show == false || System.currentTimeMillis() - (asked[id] ?: 0) < 15 * 60_000) return
        asked[id] = System.currentTimeMillis()
        scope.launch { runCatching { EpisodesWorker.look(app, book) }; library.change(id) { copy(fresh = 0) } }
    }

    fun heard(book: Book, track: Track, done: Boolean) = library.progress(book.id) { if (done) heard(track) else copy(done = this.done - track.key) }

    fun deleteEpisode(book: Book, track: Track) {
        // The player reads the file until it is told of the address.
        if (player.now.value.book == book.id) player.close(book.id)
        library.deleteDownload(book.id, book.tracks.indexOfFirst { it.key == track.key })
    }

    fun deleteDownloads(book: Book) {
        app.downloads.stop(book.id)
        if (player.now.value.book == book.id) player.close(book.id)
        library.deleteDownloads(book.id)
    }

    /** Asks a feed for new episodes. */
    fun renew(book: Book) = work(if (book.isShow) "Looking for episodes" else "Looking for new parts") {
        val more = EpisodesWorker.look(app, book)
        library.change(book.id) { copy(fresh = 0) }
        tell(if (more > 0) "$more new" else "Nothing new")
    }

    // Adding

    /** What is being worked on, in words; null when nothing is. */
    var busy by mutableStateOf<String?>(null)
        private set
    private var working: Job? = null

    private fun work(words: String, then: suspend () -> Unit) {
        if (busy != null) return
        busy = words
        working = scope.launch {
            try { then() } catch (e: Exception) { tell(trouble(e)) } finally { busy = null }
        }
    }

    fun stopWork() { working?.cancel() }

    /** The address of a server that wants a name and a password before it shows anything. */
    var locked by mutableStateOf<String?>(null)

    /** Adds what is at an address, and opens it. With a [user], the server is told who is asking, now and from then on. */
    fun addLink(text: String, user: String = "", password: String = "", onAdded: (String) -> Unit) = work("Reading that address") {
        val url = Links.addressIn(text)?.toHttpUrlOrNull() ?: throw Trouble("That is not a web address.")
        val name = user.ifEmpty { url.username }
        // Whoever puts them into the address does not want them on show in the library.
        val clean = url.newBuilder().username("").password("").build()
        val root = clean.resolve("./").toString()
        val source = if (name.isEmpty()) null else Source(idOf("source", root), SourceKind.FOLDER, clean.host, root, password.ifEmpty { url.password }, name)
        val old = library.now.sources
        if (source != null) library.addSource(source)
        val book = try {
            app.links.book(clean.toString(), library.now.prefs.smallFiles)
        } catch (e: Exception) {
            if (source != null) { library.removeSource(source.id); old.firstOrNull { it.id == source.id }?.let(library::addSource) }
            if (e is Locked) { if (source != null) throw Trouble("The server does not take that name and password."); locked = clean.toString(); return@work }
            throw e
        }
        locked = null
        add(book)
        onAdded(book.id)
        tell(if (book.tracks.isEmpty()) "Added without audio. Choose the files that belong to it." else "Added ${book.title}")
    }

    fun addFiles(files: List<Uri>, onAdded: (String) -> Unit) = work("Reading the files") {
        val book = app.device.files(files)
        add(book)
        onAdded(book.id)
    }

    /** Keeps the right to write to [tree] after the app has ended. */
    private fun hold(tree: Uri): Boolean {
        val held = runCatching { app.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }.isSuccess
        if (!held) tell("The app may not write to that folder. Choose another.")
        return held
    }

    /** Splits the videos of [book] by the chapters YouTube knows. */
    fun splitVideos(book: Book) = work("Asking YouTube for chapters") {
        val whole = book.tracks.withIndex().filter { (i, t) -> t.page && book.marks.none { it.track == i } }
        for ((n, t) in whole.withIndex()) {
            if (whole.size > 1) busy = "Video ${n + 1} of ${whole.size}"
            library.split(t.value.url, app.youtube.chapters(t.value.url))
        }
        val split = library.now.book(book.id)?.let { b -> whole.count { (i, _) -> b.marks.any { it.track == i } } } ?: 0
        tell(if (split == 0) "YouTube has no chapters for this" else if (whole.size == 1) "Split into chapters" else "Split $split of ${whole.size} videos into chapters")
    }

    /** Gives [book] the picture at [from] as its cover. */
    fun cover(book: Book, from: Uri) = work("Reading the picture") {
        val path = withContext(Dispatchers.IO) {
            val bytes = app.contentResolver.openInputStream(from)?.use { it.readBytes() } ?: throw Trouble("That picture can't be read.")
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }.also { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) }
            var by = 1
            while (minOf(size.outWidth, size.outHeight) / (by * 2) >= 800) by *= 2
            val picture = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = by }) ?: throw Trouble("That is not a picture.")
            val folder = library.folderOf(book.id).apply { mkdirs() }
            // A new name each time, as pictures are remembered by it.
            val file = File(folder, "cover-${System.currentTimeMillis()}.jpg")
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            folder.listFiles()?.filter { it.name.startsWith("cover-") && it != file }?.forEach { it.delete() }
            file.path
        }
        library.change(book.id) { copy(cover = path) }
    }

    /** Where downloads go from now on; null is inside the app. */
    fun downloadTo(tree: Uri?) {
        if (tree != null && !hold(tree)) return
        prefs { copy(folder = tree?.toString().orEmpty()) }
        tell(if (tree == null) "New downloads stay inside the app" else "New downloads go to ${PhoneFolder.nameOf(tree.toString())}")
    }

    fun addFolder(tree: Uri) = work("Looking through the folder") {
        val books = app.device.tree(tree) { n -> busy = "Found $n so far" }
        books.forEach(::add)
        tell(if (books.size == 1) "Added ${books[0].title}" else "Added ${books.size} books")
    }

    /** Gives [book] files from the phone. */
    fun attach(book: Book, files: List<Uri>) = work("Reading the files") {
        val now = library.now.book(book.id) ?: book
        val whole = app.device.attach(now, files)
        if (player.now.value.book == book.id) player.close(book.id)
        library.add(whole)
        library.change(book.id) { whole.copy(added = added) }
    }

    /** Tries the server or catalog first, so that a wrong address or key shows at once. */
    fun addSource(kind: SourceKind, address: String, user: String, key: String, onDone: () -> Unit) = work("Connecting") {
        val url = Links.addressIn(address)?.let { if (kind == SourceKind.FOLDER) it.trimEnd('/') + "/" else it.trimEnd('/') } ?: throw Trouble("That is not a web address.")
        val bare = Source(idOf("source", url), kind, kind.label, url)
        val old = library.now.sources.firstOrNull { it.id == bare.id }
        // Without a name it is a key of Audiobookshelf, or a place that is open to everyone.
        val source = if (user.isBlank()) bare.copy(token = key.trim()) else app.servers.signIn(bare, user.trim(), key)
        library.addSource(source)
        try {
            val leaf = app.servers.open(source)
            library.changeSource(source.id) { copy(name = if (kind == SourceKind.OPDS) leaf.title else Uri.parse(url).host ?: kind.label) }
        } catch (e: Exception) {
            if (old != null) library.addSource(old) else library.removeSource(source.id)
            throw e
        }
        onDone()
    }

    suspend fun open(source: Source, path: String?): Result<Leaf> = try { Result.success(app.servers.open(source, path)) } catch (_: Locked) { Result.failure(Trouble("The server wants you to sign in again. Connect it once more under Add a book.")) } catch (e: Exception) { Result.failure(Trouble(trouble(e))) }

    // Backup and the parts that age

    fun export(to: Uri) = work("Writing the backup") {
        withContext(Dispatchers.IO) { (app.contentResolver.openOutputStream(to, "wt") ?: throw Trouble("That file can't be written.")).use { it.write(library.backup().toByteArray()) } }
        tell("Backup saved")
    }

    fun import(from: Uri) = work("Reading the backup") {
        val bytes = withContext(Dispatchers.IO) { app.contentResolver.openInputStream(from)?.use { it.readBytes() } } ?: throw Trouble("That file can't be read.")
        // The words of books lie beside the backups as an archive.
        if (bytes.size > 1 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            val parts = withContext(Dispatchers.IO) { app.scribe.texts.unpack(bytes.inputStream()) }
            tell(if (parts == 0) "There is nothing new in it" else "Restored the words of $parts parts")
            return@work
        }
        val text = bytes.decodeToString()
        val n = try { library.restore(text) } catch (e: IllegalArgumentException) { throw Trouble("That is not a backup of this app.", e) }
        tell("Restored $n books")
    }

    fun exportLog(to: Uri) = work("Writing the log") {
        withContext(Dispatchers.IO) { (app.contentResolver.openOutputStream(to, "wt") ?: throw Trouble("That file can't be written.")).use { it.write(Journal.text().toByteArray()) } }
        tell("Log saved")
    }

    /** Where backups go by themselves from now on; null for nowhere. */
    fun backupTo(tree: Uri?) {
        if (tree != null && !hold(tree)) return
        prefs { copy(backupTo = tree?.toString().orEmpty(), backupTrouble = "", backedUp = if (tree == null) backedUp else 0) }
        BackupWorker.every(app, if (tree == null) 0 else library.now.prefs.backupDays)
        tell(if (tree == null) "No more backups by themselves" else "Backups go to ${PhoneFolder.nameOf(tree.toString())}")
    }

    fun backupEvery(days: Int) {
        prefs { copy(backupDays = days) }
        if (library.now.prefs.backupTo.isNotEmpty()) BackupWorker.every(app, days)
    }

    fun updateYouTube() = work("Updating yt-dlp") { tell("yt-dlp is now at ${app.youtube.update()}") }
}
