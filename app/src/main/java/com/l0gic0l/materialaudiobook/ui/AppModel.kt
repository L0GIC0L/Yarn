package com.l0gic0l.materialaudiobook.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Source
import com.l0gic0l.materialaudiobook.data.SourceKind
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.UiPrefs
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Something to tell the person, and what they can do about it. */
class Notice(val text: String, val action: String? = null, val until: Long = Long.MAX_VALUE, val act: () -> Unit = {})

/** A book that is looked at without being in the library. */
data class Preview(val hit: Hit, val source: Source? = null, val book: Book? = null, val trouble: String? = null)

/** A book that is being put together from several videos. */
data class Gather(val title: String = "", val author: String = "", val parts: List<Part> = emptyList(), val searching: Boolean = false, val trouble: String? = null)

/** What a search has found so far. */
data class Finds(val wish: Wish = Wish(), val hits: List<Hit> = emptyList(), val page: Int = 0, val loading: Boolean = false, val end: Boolean = false, val trouble: String? = null)

class AppModel(application: Application) : AndroidViewModel(application) {
    val app = application as AudiobookApp
    val library = app.library
    val player = app.player
    val shelf = library.state

    private val notices = Channel<Notice>(Channel.BUFFERED)
    val told = notices.receiveAsFlow()
    fun tell(text: String, action: String? = null, until: Long = Long.MAX_VALUE, act: () -> Unit = {}) { notices.trySend(Notice(text, action, until, act)) }

    init {
        viewModelScope.launch { player.messages.collect { tell(it, "Try again", act = player::again) } }
        // Whoever looks at the app much later does not care any more.
        viewModelScope.launch { player.dodged.collect { s -> tell(s.kind.done, "Undo", System.currentTimeMillis() + 10_000) { player.hear(s) } } }
    }

    private val scope get() = viewModelScope
    private fun trouble(e: Exception): String { if (e is CancellationException) throw e; return e.message?.takeIf { e is Trouble } ?: "Something went wrong. Try again." }

    fun prefs(change: UiPrefs.() -> UiPrefs) = library.prefs(change)

    // Search

    var finds by mutableStateOf(Finds())
        internal set
    private var searching: Job? = null

    /** Looks for [wish]; with [typing] it waits until the person has stopped. */
    fun search(wish: Wish, typing: Boolean = false) {
        searching?.cancel()
        finds = Finds(wish, loading = true)
        searching = scope.launch { if (typing) delay(if (wish.place == Place.YOUTUBE || wish.place == Place.PODCASTS) 900 else 450); more(wish, 1) }
    }

    fun searchOn() {
        if (finds.loading || finds.end) return
        finds = finds.copy(loading = true, trouble = null)
        searching = scope.launch { more(finds.wish, finds.page + 1) }
    }

    private suspend fun more(wish: Wish, page: Int) {
        finds = try {
            val new = when (wish.place) {
                Place.YOUTUBE -> app.youtube.search(wish, page)
                Place.PODCASTS -> app.podcasts.search(wish, page)
                Place.LIBRIVOX, Place.GUTENBERG -> app.archive.search(wish, page)
            }
            finds.copy(hits = (finds.hits + new).distinctBy { it.id }, page = page, loading = false, end = new.isEmpty(), trouble = null)
        } catch (e: Exception) {
            finds.copy(loading = false, trouble = trouble(e))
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
        series[id] = Gather(searching = true)
        scope.launch {
            series[id] = try {
                val parts = app.youtube.parts(seed)
                if (parts.count { it.on } < 2) Gather(trouble = "Found no other parts on that channel. To choose them yourself, hold a video on Discover, then touch the others.") else Gather(titleOf(listOf(seed)), book.author, parts)
            } catch (e: Exception) {
                Gather(trouble = trouble(e))
            }
        }
    }

    fun openGather(found: Gather) { gather = found }
    fun closeGather() { gather = null }
    fun changeGather(change: Gather.() -> Gather) { gather = gather?.change() }
    fun movePart(at: Int, step: Int) = changeGather { if (at + step !in parts.indices) this else copy(parts = parts.toMutableList().apply { add(at + step, removeAt(at)) }) }

    /** Makes one book of the parts that are taken, and gives its id. */
    fun finishGather(): String? {
        val g = gather ?: return null
        val parts = g.parts.filter { it.on }.map { it.hit }.ifEmpty { return null }
        val book = YouTube.bookOf(parts, g.title.trim().ifEmpty { titleOf(parts) }, g.author.trim())
        add(book)
        gather = null
        picked = null
        tell("Added ${book.title}")
        return book.id
    }

    // The library

    fun add(book: Book) {
        val new = library.now.book(book.id) == null
        library.add(book)
        if (new && library.now.prefs.downloadOnAdd && !book.onDevice && book.tracks.isNotEmpty()) download(book)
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

    fun remove(book: Book) {
        val progress = library.now.of(book)
        player.close(book.id)
        app.downloads.stop(book.id)
        previews.remove(book.id)
        library.remove(book.id)
        tell("Removed ${book.title}", "Undo") { library.restore(book, progress) }
    }

    fun download(book: Book) {
        if (library.now.book(book.id) == null) library.add(book)
        app.downloads.start(book.id, library.now.prefs.wifiOnly)
    }

    fun deleteDownloads(book: Book) {
        app.downloads.stop(book.id)
        if (player.now.value.book == book.id) player.close(book.id)
        library.deleteDownloads(book.id)
    }

    /** Asks a feed for new episodes. */
    fun renew(book: Book) = work("Looking for new parts") {
        val new = app.links.book(book.link)
        val more = new.tracks.size - book.tracks.size
        library.add(new.copy(id = book.id, title = book.title, author = book.author))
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
        val text = withContext(Dispatchers.IO) { app.contentResolver.openInputStream(from)?.use { it.readBytes().decodeToString() } } ?: throw Trouble("That file can't be read.")
        val n = try { library.restore(text) } catch (e: IllegalArgumentException) { throw Trouble("That is not a backup of this app.", e) }
        tell("Restored $n books")
    }

    fun updateYouTube() = work("Updating yt-dlp") { tell("yt-dlp is now at ${app.youtube.update()}") }
}
