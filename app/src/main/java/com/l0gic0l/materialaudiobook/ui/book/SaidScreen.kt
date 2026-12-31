package com.l0gic0l.materialaudiobook.ui.book

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import com.l0gic0l.materialaudiobook.data.Bookmark
import com.l0gic0l.materialaudiobook.ui.player.LinePage
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.said.Found
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.Watching
import com.l0gic0l.materialaudiobook.ui.clock
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.expressive.SectionTitle
import com.l0gic0l.materialaudiobook.ui.expressive.stackShape
import com.l0gic0l.materialaudiobook.ui.megabytes
import com.l0gic0l.materialaudiobook.ui.player.quoted
import com.l0gic0l.materialaudiobook.ui.theme.corner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Looks through what was said in a book, as far as it has been written down, and keeps its quotes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaidScreen(model: AppModel, id: String, onPlayer: () -> Unit, onBack: () -> Unit) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val book = shelf.book(id) ?: return
    val writing by model.app.writing.state.collectAsStateWithLifecycle()
    var words by rememberSaveable { mutableStateOf("") }
    val texts = model.app.scribe.texts
    val part by produceState(0f, book, writing[id]) {
        while (true) { value = withContext(Dispatchers.IO) { texts.part(book) }; delay(5_000) }
    }
    val found by produceState<List<Found>?>(null, words, part) {
        if (words.isBlank()) { value = null; return@produceState }
        delay(200)
        value = withContext(Dispatchers.IO) { texts.find(book, words) }
    }
    var opened by remember { mutableStateOf<Bookmark?>(null) }
    fun play(spot: Spot) { model.play(book, spot); onPlayer() }
    PageScaffold("What was said", onBack, book.title, typing = words.isNotEmpty()) { inside ->
        LazyColumn(inside.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            item("search") {
                OutlinedTextField(words, { words = it }, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(bottom = 12.dp), placeholder = { Text("A word or a few that you remember") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, trailingIcon = if (words.isEmpty()) null else ({ IconButton({ words = "" }) { Icon(Icons.Rounded.Close, "Clear search") } }), singleLine = true, shape = corner(28.dp))
            }
            val f = found
            if (words.isNotBlank()) {
                if (f != null) item("count") { Box(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(bottom = 8.dp)) { SectionTitle(if (f.isEmpty()) "Not said in what is written down" else if (f.size == 1) "Said once" else if (f.size == 200) "The first 200 places" else "Said ${f.size} times") } }
                itemsIndexed(f.orEmpty(), key = { _, x -> "${x.spot.track}/${x.spot.at}/${x.match}" }) { i, x -> Place(book, x, i, f!!.size) { play(x.spot) } }
            }
            item("written") { Written(model, book, part) }
            val quotes = shelf.of(book).bookmarks.filter { it.quote.isNotEmpty() }.sortedByDescending { it.made }
            if (words.isBlank() && quotes.isNotEmpty()) {
                item("quotes") { Quotes(book, quotes.map { it.quote }) }
                itemsIndexed(quotes, key = { _, m -> m.made }) { i, m ->
                    Told(i, quotes.size, clock(if (book.length > 0) book.elapsed(m.spot) else m.spot.at), { play(m.spot) }, { IconButton({ opened = m }) { Icon(Icons.Rounded.MoreVert, "More about this quote") } }) { Text("\u201C${m.quote}\u201D", style = MaterialTheme.typography.bodyLarge) }
                }
            } else if (words.isBlank()) item("none") { Text("Hold a line while you read along, and it is kept here as a quote.", Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    opened?.let { m -> ModalBottomSheet({ opened = null }) { LinePage(model, book, m.spot, m.quote, { play(m.spot) }, { model.library.progress(id) { copy(bookmarks = bookmarks - m) } }) { opened = null } } }
}

@Composable
private fun Quotes(book: Book, quotes: List<String>) {
    val context = LocalContext.current
    Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionTitle("Quotes", Modifier.weight(1f))
        IconButton({ context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, quotes.joinToString("\n\n") { quoted(it, book) }), null)) }) { Icon(Icons.Rounded.Share, "Share the quotes") }
    }
}

@Composable
private fun Place(book: Book, x: Found, index: Int, count: Int, onClick: () -> Unit) = Told(index, count, clock(if (book.length > 0) book.elapsed(x.spot) else x.spot.at), onClick, null) {
    val scheme = MaterialTheme.colorScheme
    Text(buildAnnotatedString { append(x.before); if (x.before.isNotEmpty()) append(' '); withStyle(SpanStyle(scheme.primary, fontWeight = FontWeight.ExtraBold)) { append(x.match) }; append(' '); append(x.after) }, style = MaterialTheme.typography.bodyLarge)
    Text(book.chapters.getOrNull(book.chapterAt(x.spot))?.title.orEmpty(), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
}

@Composable
private fun Told(index: Int, count: Int, time: String, onClick: () -> Unit, trailing: (@Composable () -> Unit)?, content: @Composable () -> Unit) = Surface(onClick, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(bottom = 3.dp), shape = stackShape(index, count), color = MaterialTheme.colorScheme.surfaceContainer) {
    Row(Modifier.padding(start = 18.dp, end = if (trailing == null) 18.dp else 4.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { content() }
        Text(time, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        trailing?.invoke()
    }
}

/** How much of the book is written down, and the wish for the rest. */
@Composable
private fun Written(model: AppModel, book: Book, part: Float) {
    val scheme = MaterialTheme.colorScheme
    val writing by model.app.writing.state.collectAsStateWithLifecycle()
    val voices = model.app.voices
    val have by voices.there.collectAsStateWithLifecycle()
    val moving by voices.moving.collectAsStateWithLifecycle()
    if (have.isEmpty()) Watching(voices)
    val job = writing[book.id]
    val on = job != null && job.trouble == null
    Surface(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(vertical = 10.dp), shape = corner(28.dp), color = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val percent = (part * 100).toInt()
            Text(if (part >= 0.995f) "The whole book is written down" else "$percent% is written down", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            LinearWavyProgressIndicator({ part }, Modifier.fillMaxWidth(), color = scheme.primary, trackColor = scheme.primary.copy(alpha = 0.2f), amplitude = { if (on) 1f else 0f })
            val m = moving
            if (part < 0.995f) when {
                m != null -> Text("Moving the speech model to Tritomite, ${(m.part * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                on -> Button({ model.app.writing.stop(book.id) }, Modifier.height(48.dp)) { Text("Stop") }
                have.isEmpty() && book.tracks.none { it.page } -> {
                    Text("Needs a speech model. Tritomite keeps it for all your apps.", style = MaterialTheme.typography.bodyMedium)
                    val ear = shelfEar(model)
                    Button({ model.getEar(ear) }, Modifier.height(48.dp)) { Text("Get ${ear.label}, ${megabytes(ear.bytes)}") }
                }
                else -> {
                    job?.trouble?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Button({ model.app.writing.start(book.id) }, Modifier.height(48.dp)) { Text("Write down the rest") }
                }
            }
        }
    }
}

@Composable
private fun shelfEar(model: AppModel) = model.shelf.collectAsStateWithLifecycle().value.prefs.ear
