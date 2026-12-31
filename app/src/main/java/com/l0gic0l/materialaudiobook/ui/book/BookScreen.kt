package com.l0gic0l.materialaudiobook.ui.book

import com.l0gic0l.materialaudiobook.ui.expressive.PopIcon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Progress
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.left
import com.l0gic0l.materialaudiobook.data.part
import com.l0gic0l.materialaudiobook.said.Teller
import com.l0gic0l.materialaudiobook.source.Parts
import com.l0gic0l.materialaudiobook.source.Torrents
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.adaptive.HingeSplit
import com.l0gic0l.materialaudiobook.ui.adaptive.currentFold
import com.l0gic0l.materialaudiobook.ui.clock
import com.l0gic0l.materialaudiobook.ui.components.Cover
import com.l0gic0l.materialaudiobook.ui.components.appBarInsets
import com.l0gic0l.materialaudiobook.ui.components.rememberCoverHue
import com.l0gic0l.materialaudiobook.ui.discover.Trouble
import com.l0gic0l.materialaudiobook.ui.expressive.MorphShape
import com.l0gic0l.materialaudiobook.ui.expressive.stackShape
import com.l0gic0l.materialaudiobook.source.Series
import com.l0gic0l.materialaudiobook.ui.library.CategoriesDialog
import com.l0gic0l.materialaudiobook.ui.library.SeriesSheet
import com.l0gic0l.materialaudiobook.ui.library.WorkButton
import com.l0gic0l.materialaudiobook.ui.megabytes
import com.l0gic0l.materialaudiobook.ui.motion.decorativeMotion
import com.l0gic0l.materialaudiobook.ui.motion.rememberSeconds
import com.l0gic0l.materialaudiobook.ui.span
import com.l0gic0l.materialaudiobook.ui.theme.CoverTheme
import com.l0gic0l.materialaudiobook.ui.theme.corner
import com.l0gic0l.materialaudiobook.work.Fetching

/** Everything about one book, in the library or not yet. */
@Composable
fun BookScreen(model: AppModel, id: String, onBack: () -> Unit, onPlayer: () -> Unit, onDownload: (Book) -> Unit, onBook: (String) -> Unit = {}, onSaid: () -> Unit = {}, onStory: () -> Unit = {}) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val now by model.player.now.collectAsStateWithLifecycle()
    val fetching by model.app.downloads.state.collectAsStateWithLifecycle()
    val preview = model.previews[id]
    LaunchedEffect(id) { model.catchUp(id); model.refresh(id) }
    val mine = shelf.book(id)
    val book = mine ?: preview?.book
    val title = book?.title ?: preview?.hit?.title ?: ""
    val cover = book?.cover ?: preview?.hit?.cover
    val author = book?.author ?: preview?.hit?.author ?: ""
    var menu by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { files -> if (files.isNotEmpty() && book != null) model.attach(book, files) }
    val picture = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null && mine != null) model.cover(mine, it) }
    var placing by rememberSaveable { mutableStateOf(false) }
    var collecting by rememberSaveable { mutableStateOf(false) }
    fun choose() = pick.launch(arrayOf("audio/*", "application/ogg", "video/mp4"))
    CoverTheme(rememberCoverHue(cover, title)) {
        val scheme = MaterialTheme.colorScheme
        val main = rememberLazyListState()
        val side = rememberLazyListState()
        // Once the page runs below the bar, the bar has a ground, and the title when that has gone.
        val under by remember { derivedStateOf { main.canScrollBackward || side.canScrollBackward } }
        val gone by remember { derivedStateOf { main.firstVisibleItemIndex > 0 } }
        val ground by animateColorAsState(if (under) scheme.primaryContainer else scheme.primaryContainer.copy(alpha = 0f), MaterialTheme.motionScheme.defaultEffectsSpec(), label = "bar")
        Scaffold(containerColor = scheme.background, topBar = {
            TopAppBar({
                AnimatedVisibility(gone, enter = slideInVertically { it / 2 } + fadeIn(), exit = slideOutVertically { it / 2 } + fadeOut()) { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }, navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }, windowInsets = appBarInsets, colors = TopAppBarDefaults.topAppBarColors(containerColor = ground), actions = {
                if (book != null) Box {
                    IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }, shape = corner(20.dp)) {
                        @Composable fun entry(words: String, act: () -> Unit) = DropdownMenuItem({ Text(words) }, { menu = false; act() })
                        if (mine != null) {
                            if (!mine.isShow) entry(if (shelf.of(mine).finished) "Mark as not finished" else "Mark as finished") { model.library.progress(id) { if (finished) copy(finished = false, heard = 0) else copy(finished = true, spot = Spot(), heard = System.currentTimeMillis()) } }
                            if (shelf.of(mine).started && !mine.isShow) entry("Start over") { model.play(mine, Spot()) }
                            entry("Edit title and author") { editing = true }
                            entry("Series") { placing = true }
                            entry("Categories") { collecting = true }
                            if (mine.tracks.isNotEmpty()) entry("What was said") { onSaid() }
                            if (shelf.of(mine).started && Teller.worth(mine, shelf.of(mine).spot)) entry("The story so far") { onStory() }
                            entry("Choose a cover") { picture.launch("image/*") }
                            if (mine.tracks.withIndex().any { (i, t) -> t.page && mine.marks.none { it.track == i } }) entry("Split by YouTube chapters") { model.splitVideos(mine) }
                            entry("Add audio files") { choose() }
                            // A feed or a server has its own order.
                            if (mine.tracks.size > 1 && mine.origin != Origin.FEED && mine.origin != Origin.SERVER) entry("Arrange the parts") { model.arrange(mine) }
                            if (mine.origin == Origin.FEED) { entry(if (mine.isShow) "Look for episodes" else "Look for new parts") { model.renew(mine) }; entry(if (mine.isShow) "Treat as a book" else "Treat as a podcast") { model.library.change(id) { copy(show = !isShow) } } }
                            if (mine.tracks.any { it.file != null }) entry("Delete the download (${megabytes(mine.bytes)})") { model.deleteDownloads(mine) }
                        }
                        if (book.link.startsWith("http")) {
                            entry("Open the web page") { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, book.link.toUri())) } }
                            entry("Share") { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${book.title}\n${book.link}"), null)) }
                        }
                        if (mine != null) entry("Remove from the library") { onBack(); model.remove(mine) }
                    }
                }
            })
        }) { room ->
            fun LazyListScope.head() {
                item("top") { Top(cover, title, author, book, now.playing && now.book == id) }
                if (book == null) item("wait") { Box(Modifier.padding(36.dp)) { preview?.trouble?.let { Trouble(it) { model.load(id) } } ?: LoadingIndicator(Modifier.size(72.dp)) } }
                else {
                    item("actions") { Actions(model, book, mine != null, shelf.of(book), now.book == id && now.playing, fetching[id], onPlayer, onDownload, ::choose) }
                    // Whoever has no Tritomite finds it in the menu, and is not told on every page what they lack.
                    if (mine != null && model.app.teller.home && shelf.of(book).let { it.started && Teller.worth(book, it.spot) }) item("story") { StoryCard(model, book, shelf.of(book).spot, onStory) }
                    if (book.about.isNotEmpty()) item("about") { About(book) }
                    val others = shelf.series(book.series)
                    if (others.size > 1) item("series") { InSeries(book, others, onBook) }
                }
            }
            fun LazyListScope.parts() {
                if (book != null) {
                    val p = shelf.of(book)
                    if (p.bookmarks.isNotEmpty()) {
                        item("marks") { Title("Bookmarks") }
                        itemsIndexed(p.bookmarks.sortedBy { book.elapsed(it.spot) }, key = { _, m -> "m${m.made}" }) { i, m ->
                            Entry(m.words(book), clock(if (book.length > 0 && !book.isShow) book.elapsed(m.spot) else m.spot.at), i, p.bookmarks.size, false, { Icon(if (m.quote.isEmpty()) Icons.Rounded.Bookmark else Icons.Rounded.FormatQuote, null, tint = scheme.tertiary) }, trailing = {
                                IconButton({ model.library.progress(id) { copy(bookmarks = bookmarks - m) } }) { Icon(Icons.Rounded.Close, "Remove this bookmark") }
                            }) { model.play(book, m.spot); onPlayer() }
                        }
                    }
                    if (book.isShow) {
                        item("parts") { Title(if (book.tracks.size == 1) "1 episode" else "${book.tracks.size} episodes") }
                        episodes(model, book, p, if (p.started) p.spot.track else -1) { n -> model.play(book, p.spotIn(book, n)); onPlayer() }
                    } else if (book.tracks.isNotEmpty()) {
                        val here = if (p.started) book.chapterAt(p.spot) else -1
                        item("parts") { Title(if (book.chapters.size == 1) "1 chapter" else "${book.chapters.size} chapters") }
                        itemsIndexed(book.chapters, key = { i, _ -> i }) { i, c ->
                            val end = book.chapterEnd(i)
                            val track = book.tracks[c.track]
                            Entry(c.title, if (end != null) clock(end - c.at) else "", i, book.chapters.size, i == here, {
                                if (i == here) Icon(Icons.Rounded.GraphicEq, "You are here", tint = scheme.primary)
                                else Text("${i + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = scheme.primary)
                            }, trailing = if (track.file != null) ({ Icon(Icons.Rounded.DownloadDone, "Downloaded", Modifier.size(18.dp), tint = scheme.outline) }) else null) { model.play(book, Spot(c.track, c.at)); onPlayer() }
                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to scheme.primaryContainer, 0.5f to scheme.background))) {
                val space = PaddingValues(start = 16.dp, end = 16.dp, top = room.calculateTopPadding(), bottom = 28.dp)
                if (maxWidth < 700.dp) LazyColumn(Modifier.fillMaxSize(), main, contentPadding = space, horizontalAlignment = Alignment.CenterHorizontally) { head(); parts() }
                else HingeSplit(true, currentFold().hinge, first = { m -> LazyColumn(m, main, contentPadding = space, horizontalAlignment = Alignment.CenterHorizontally) { head() } }, second = { m -> LazyColumn(m, side, contentPadding = space, horizontalAlignment = Alignment.CenterHorizontally) { parts() } })
            }
        }
        if (placing && mine != null) SeriesSheet(model, listOf(mine)) { placing = false }
        if (collecting && mine != null) CategoriesDialog(model, listOf(mine)) { collecting = false }
        if (editing && mine != null) EditDialog(mine, { editing = false }) { t, a, n -> model.library.change(id) { copy(title = t, author = a, narrator = n) } }
    }
}

@Composable
private fun Top(cover: String?, title: String, author: String, book: Book?, playing: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val seconds = rememberSeconds(playing && decorativeMotion())
    val halo = remember { Morph(MaterialShapes.Cookie12Sided, MaterialShapes.Cookie12Sided) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(292.dp).background(scheme.primary.copy(alpha = 0.16f), MorphShape(halo, 0f, seconds.floatValue * 8f)))
            Cover(cover, title, author, Modifier.size(212.dp), corner(40.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp).widthIn(max = 560.dp).semantics { heading() })
        if (author.isNotEmpty()) Text(author, style = MaterialTheme.typography.titleMedium, color = scheme.primary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        if (book != null) {
            if (book.narrator.isNotEmpty()) Text("Read by ${book.narrator}", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
            if (book.series.isNotEmpty()) Text(if (book.number != null) "${book.series}, book ${Series.written(book.number)}" else book.series, style = MaterialTheme.typography.titleSmall, color = scheme.tertiary, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (w in listOfNotNull(span(book.length).takeIf { book.length > 0 && !book.isShow }, if (book.isShow) "Podcast" else book.origin.label) + book.genres.take(3)) Surface(shape = corner(12.dp), color = scheme.secondaryContainer) { Text(w, style = MaterialTheme.typography.labelLarge, color = scheme.onSecondaryContainer, maxLines = 1, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
            }
        }
    }
}

@Composable
private fun Actions(model: AppModel, book: Book, mine: Boolean, p: Progress, playing: Boolean, fetching: Fetching?, onPlayer: () -> Unit, onDownload: (Book) -> Unit, onFiles: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val busy = model.busy
        if (book.tracks.isEmpty()) {
            // A page told about the book, but its audio is somewhere else.
            Text("This book has no audio yet. Choose the files that belong to it.", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = scheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
            Button(onFiles, modifier = Modifier.fillMaxWidth().height(64.dp), enabled = busy == null, shapes = ButtonDefaults.shapes()) { Icon(Icons.Rounded.AudioFile, null); Text(busy ?: "Choose audio files", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp)) }
            return@Column
        }
        Button({ if (playing) model.player.toggle() else { model.play(book); onPlayer() } }, modifier = Modifier.fillMaxWidth().height(64.dp), shapes = ButtonDefaults.shapes()) {
            PopIcon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(28.dp))
            Text(if (playing) "Pause" else if (book.isShow && !p.started) "Latest episode" else if (p.finished) "Listen again" else if (p.started) "Continue" else "Listen", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
        }
        if (p.started) Column(Modifier.padding(horizontal = 6.dp)) {
            LinearWavyProgressIndicator({ p.part(book) }, Modifier.fillMaxWidth().padding(top = 6.dp), amplitude = { if (playing) 1f else 0f })
            Text(if (book.isShow) listOfNotNull(book.tracks.getOrNull(p.spot.track)?.title, book.left(p.spot)?.let { "${span(it)} left" }).joinToString(" \u00B7 ") else if (book.length > 0) "${(p.part(book) * 100).toInt()}% heard, ${span(book.length - book.elapsed(p.spot))} left" else "Part ${p.spot.track + 1} of ${book.tracks.size}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
        if (busy != null) WorkButton(model, "", false) { }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!mine) FilledTonalButton({ model.add(book); model.tell("Added to your library") }, modifier = Modifier.weight(1f).height(52.dp), shapes = ButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Rounded.LibraryBooks, null, Modifier.size(20.dp)); Text("Add", modifier = Modifier.padding(start = 8.dp)) }
            if (!book.isShow && !book.onDevice && (fetching == null || fetching.trouble != null)) {
                FilledTonalButton({ onDownload(book) }, modifier = Modifier.weight(1f).height(52.dp), shapes = ButtonDefaults.shapes()) { Icon(Icons.Rounded.Download, null, Modifier.size(20.dp)); Text("Download", modifier = Modifier.padding(start = 8.dp)) }
            }
        }
        if (book.origin == Origin.YOUTUBE && book.tracks.size == 1 && book.tracks[0].page) Others(model, book)
        if (book.origin == Origin.YOUTUBE && !book.onDevice) Text("Download only what you have the right to.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
        val torrent = Torrents.of(book)
        if (torrent != null) TorrentButtons(torrent) { model.tell(it) }
        if (fetching != null) Surface(Modifier.fillMaxWidth(), shape = corner(24.dp), color = if (fetching.trouble != null) scheme.errorContainer else scheme.surfaceContainerHigh) {
            Row(Modifier.padding(start = 18.dp, top = 8.dp, bottom = 8.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(fetching.trouble ?: if (fetching.waiting) "Waiting for ${if (model.library.now.prefs.wifiOnly) "Wi-Fi" else "a connection"}" else "Downloading, ${(fetching.part * 100).toInt()}%", style = MaterialTheme.typography.titleSmall)
                    if (fetching.trouble == null) { if (fetching.waiting) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp)) else LinearWavyProgressIndicator({ fetching.part }, Modifier.fillMaxWidth().padding(top = 8.dp)) }
                }
                IconButton({ model.app.downloads.stop(book.id) }) { Icon(Icons.Rounded.Close, "Stop the download") }
            }
        }
    }
}

/** The other videos of a book that comes in parts. They are looked for at once when the title counts. */
@Composable
private fun Others(model: AppModel, book: Book) {
    val found = model.series[book.id]
    LaunchedEffect(book.id) { if (found == null && Parts.numbers(book.tracks[0].title).isNotEmpty()) model.findParts(book) }
    val count = found?.taken?.size ?: 0
    OutlinedButton({ model.openParts(book) }, modifier = Modifier.fillMaxWidth().height(52.dp), shapes = ButtonDefaults.shapes()) {
        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(20.dp))
        Text(if (found?.searching == true) "Looking for the other parts" else if (count > 1) "One book of $count parts" else "Find the other parts", modifier = Modifier.padding(start = 8.dp))
    }
}

/** The Internet Archive's own torrent of an item, for whoever would rather fetch it that way. */
@Composable
private fun TorrentButtons(torrent: String, onTold: (String) -> Unit) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton({
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Torrent", torrent))
            // From Android 13 on the phone says so itself.
            if (Build.VERSION.SDK_INT < 33) onTold("Copied")
        }, modifier = Modifier.weight(1f).height(48.dp), shapes = ButtonDefaults.shapes()) { Icon(Icons.Rounded.ContentCopy, null, Modifier.size(18.dp)); Text("Copy torrent link", maxLines = 1, modifier = Modifier.padding(start = 8.dp)) }
        OutlinedButton({
            // Torrent clients answer to the type; a browser fetches the file for one when none does.
            val uri = torrent.toUri()
            val ways = listOf(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/x-bittorrent"), Intent(Intent.ACTION_VIEW, uri))
            if (ways.none { runCatching { context.startActivity(it) }.isSuccess }) onTold("No app opens torrents on this phone.")
        }, modifier = Modifier.weight(1f).height(48.dp), shapes = ButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp)); Text("Torrent client", maxLines = 1, modifier = Modifier.padding(start = 8.dp)) }
    }
}

@Composable
private fun About(book: Book) {
    var whole by rememberSaveable { mutableStateOf(false) }
    Surface({ whole = !whole }, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(top = 10.dp).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()), shape = corner(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Text(book.about, style = MaterialTheme.typography.bodyLarge, maxLines = if (whole) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(20.dp))
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = 6.dp, top = 22.dp, bottom = 10.dp).semantics { heading() })

/** A row of a list: something in front, a name, a time. */
@Composable
internal fun Entry(title: String, time: String, index: Int, count: Int, here: Boolean, front: @Composable () -> Unit, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(bottom = 3.dp), shape = stackShape(index, count), color = if (here) scheme.secondaryContainer else scheme.surfaceContainer) {
        Row(Modifier.padding(start = 10.dp, end = if (trailing == null) 18.dp else 12.dp, top = 6.dp, bottom = 6.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { front() }
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (here) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
            Text(time, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
            if (trailing != null) Box(Modifier.padding(start = 6.dp)) { trailing() }
        }
    }
}

@Composable
private fun EditDialog(book: Book, onClose: () -> Unit, onDone: (String, String, String) -> Unit) {
    var title by rememberSaveable { mutableStateOf(book.title) }
    var author by rememberSaveable { mutableStateOf(book.author) }
    var narrator by rememberSaveable { mutableStateOf(book.narrator) }
    AlertDialog(onClose, { TextButton({ onDone(title.trim(), author.trim(), narrator.trim()); onClose() }, enabled = title.isNotBlank()) { Text("Save") } }, dismissButton = { TextButton(onClose) { Text("Cancel") } }, title = { Text("Edit the book") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Title") }, shape = corner(16.dp))
            OutlinedTextField(author, { author = it }, label = { Text("Author") }, shape = corner(16.dp))
            OutlinedTextField(narrator, { narrator = it }, label = { Text("Narrator") }, shape = corner(16.dp))
        }
    })
}

/** The other books of the series this one is in. */
@Composable
private fun InSeries(book: Book, all: List<Book>, onBook: (String) -> Unit) = Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
    Title(book.series)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(all, key = { it.id }) { b ->
            val here = b.id == book.id
            Surface({ if (!here) onBook(b.id) }, Modifier.width(112.dp), shape = corner(22.dp), color = if (here) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent) {
                Column {
                    Cover(b.cover, b.title, b.author, Modifier.fillMaxWidth(), corner(22.dp))
                    Text(listOf(Series.written(b.number), b.title).filter { it.isNotEmpty() }.joinToString(". "), style = MaterialTheme.typography.labelLarge, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(8.dp))
                }
            }
        }
    }
}
