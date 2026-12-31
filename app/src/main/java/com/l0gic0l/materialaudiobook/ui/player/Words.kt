package com.l0gic0l.materialaudiobook.ui.player

import android.content.ClipData
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Ear
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.play.Now
import com.l0gic0l.materialaudiobook.said.Piece
import com.l0gic0l.materialaudiobook.said.Texts
import com.l0gic0l.materialaudiobook.said.Word
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.Watching
import com.l0gic0l.materialaudiobook.ui.megabytes
import com.l0gic0l.materialaudiobook.ui.motion.rememberTick
import com.l0gic0l.materialaudiobook.ui.settings.ActionRow
import com.l0gic0l.materialaudiobook.ui.theme.LocalPrefs
import com.l0gic0l.materialaudiobook.ui.theme.corner
import java.util.IdentityHashMap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The words of the chapter in place of the picture. The one that is said now is lit; a touch on any goes there, and a longer one offers to keep its line. */
@Composable
internal fun Words(model: AppModel, book: Book, now: Now, spot: Spot, modifier: Modifier, onSearch: () -> Unit) {
    val track = book.tracks.getOrNull(spot.track) ?: return
    val pieces by remember(book.id, track.url) { model.app.scribe.texts.of(book.id, track.url) }.collectAsStateWithLifecycle()
    val have by model.app.voices.there.collectAsStateWithLifecycle()
    val trouble by model.app.scribe.trouble.collectAsStateWithLifecycle()
    val captions = LocalPrefs.current.captions && track.page
    if (pieces.isEmpty() && have.isEmpty() && (!captions || trouble != null)) return Ears(model, modifier)

    val index = book.chapterAt(spot)
    val chapter = book.chapters.getOrNull(index)
    val from = chapter?.at ?: 0
    val until = book.chapterEnd(index) ?: Long.MAX_VALUE
    // A piece that has been cut into lines is not cut again when the next one arrives.
    val cut = remember(track.url) { IdentityHashMap<Piece, List<List<Word>>>() }
    val lines = remember(pieces, from, until) {
        pieces.filter { it.until > from && it.from < until }.flatMap { p -> cut.getOrPut(p) { Texts.lines(Texts.wordsOf(listOf(p))) } }.filter { it.last().at >= from && it[0].at < until }
    }
    // The clock of the player, read often enough for single words.
    val mine = now.book == book.id
    val at by produceState(spot.at, now, mine, spot.takeIf { !now.playing }) {
        value = if (mine && model.player.exo.mediaItemCount > 0) model.player.spot.at else spot.at
        while (mine && now.playing) { delay(60); value = model.player.spot.at }
    }
    val here by remember(lines) { androidx.compose.runtime.derivedStateOf { lines.indexOfLast { it[0].at <= at } } }
    val list = rememberLazyListState((here - 1).coerceAtLeast(0))
    val scope = rememberCoroutineScope()
    var free by remember { mutableStateOf(false) }
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) free = true } }
    // Whoever scrolled away is left alone until the words are touched, or for a while.
    LaunchedEffect(free, list.isScrollInProgress) { if (free && !list.isScrollInProgress) { delay(8_000); free = false } }
    var picked by remember { mutableStateOf<List<Word>?>(null) }
    val feel = LocalHapticFeedback.current
    fun go(to: Long) { free = false; if (mine) model.player.jump(Spot(spot.track, to)) else model.play(book, Spot(spot.track, to)) }

    BoxWithConstraints(modifier.padding(horizontal = 8.dp)) {
        val high = constraints.maxHeight
        LaunchedEffect(here, free, high, lines.isEmpty()) { if (!free && here >= 0) list.animateScrollToItem(here, 0) }
        LazyColumn(
            Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
                drawContent()
                // The words come out of nothing below, and go into nothing above.
                drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.12f to Color.Black, 0.8f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            },
            list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = maxHeight * 0.3f, bottom = maxHeight * 0.6f), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(lines, key = { _, l -> l[0].at to l.size }) { i, line ->
                val word = if (i == here) line.indexOfLast { it.at <= at } else -1
                Line(line, i < here, i == here, word, { go(it.at) }) { feel.performHapticFeedback(HapticFeedbackType.LongPress); picked = Texts.sentence(lines.flatten(), line) }
            }
        }
        val waiting = pieces.none { at in it.from until it.until }
        AnimatedVisibility(waiting, Modifier.align(if (lines.isEmpty()) Alignment.Center else Alignment.BottomCenter).padding(12.dp), enter = fadeIn(), exit = fadeOut()) {
            Surface(shape = corner(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Row(Modifier.padding(start = 10.dp, end = 18.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (trouble == null) LoadingIndicator(Modifier.size(40.dp))
                    Text(trouble ?: if (captions && have.isEmpty()) "Looking for captions" else "Writing down this part", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AnimatedVisibility(free, enter = fadeIn(), exit = fadeOut()) { FilledTonalIconButton({ free = false; scope.launch { if (here >= 0) list.animateScrollToItem(here) } }) { Icon(Icons.Rounded.CenterFocusStrong, "Back to the word that is said") } }
            FilledTonalIconButton(onSearch) { Icon(Icons.Rounded.Search, "Search what was said") }
        }
    }
    picked?.let { line -> ModalBottomSheet({ picked = null }) { LinePage(model, book, Spot(spot.track, line[0].at), line.joinToString(" ") { it.text }, { go(line[0].at) }) { picked = null } } }
}

@Composable
private fun Line(line: List<Word>, over: Boolean, here: Boolean, word: Int, onWord: (Word) -> Unit, onHold: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val color by animateColorAsState(if (here) scheme.onSurface else if (over) scheme.onSurface.copy(alpha = 0.45f) else scheme.onSurface.copy(alpha = 0.6f), MaterialTheme.motionScheme.defaultEffectsSpec(), label = "line")
    val starts = remember(line) { var n = 0; line.map { w -> n.also { n += w.text.length + 1 } } }
    val text = buildAnnotatedString {
        line.forEachIndexed { i, w ->
            if (i > 0) append(' ')
            // Light and shade only, for a bolder word would push the others around.
            withStyle(if (i == word) SpanStyle(color = scheme.onPrimary, background = scheme.primary) else if (here && i < word) SpanStyle(color = scheme.primary) else SpanStyle()) { append(w.text) }
        }
    }
    val size = LocalPrefs.current.textSize.sp
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    val press by rememberUpdatedState(onWord)
    val hold by rememberUpdatedState(onHold)
    Text(
        text, color = color, onTextLayout = { laid = it }, fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = (size * 1.35f).sp, fontFamily = MaterialTheme.typography.headlineSmall.fontFamily,
        modifier = Modifier.fillMaxWidth().semantics { onClick("Play from here") { press(line[0]); true }; onLongClick("Keep this line") { hold(); true } }.pointerInput(line) {
            detectTapGestures(onLongPress = { hold() }) { p -> laid?.let { l -> val c = l.getOffsetForPosition(p); press(line[starts.indexOfLast { it <= c }.coerceAtLeast(0)]) } }
        },
    )
}

/** What can be done with a line. */
@Composable
internal fun LinePage(model: AppModel, book: Book, spot: Spot, text: String, onPlay: () -> Unit, onRemove: (() -> Unit)? = null, onClose: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
        Text("\u201C$text\u201D", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (onRemove == null) ActionRow("Save as a quote", "It is with the bookmarks of the book", Icons.Rounded.FormatQuote) { model.quote(book, spot, text); onClose() }
        ActionRow("Play from here", null, Icons.Rounded.PlayArrow) { onPlay(); onClose() }
        ActionRow("Share as a picture", "In the colors of the cover", Icons.Rounded.Image) { model.shareCard(book, text); onClose() }
        ActionRow("Share the voice", "This line as it is read", Icons.Rounded.RecordVoiceOver) { model.shareClip(book, spot, text); onClose() }
        ActionRow("Share the words", null, Icons.Rounded.Share) { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, quoted(text, book)), null)); onClose() }
        ActionRow("Copy this line", null, Icons.Rounded.ContentCopy) { context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(book.title, quoted(text, book))); onClose() }
        if (onRemove != null) ActionRow("Remove this quote", null, Icons.Rounded.Close) { onRemove(); onClose() }
    }
}

internal fun quoted(text: String, book: Book) = "\u201C$text\u201D\n" + listOf(book.title, book.author).filter { it.isNotEmpty() }.joinToString(", ")

/** Asks which model should listen, before there is any. */
@Composable
internal fun Ears(model: AppModel, modifier: Modifier = Modifier) {
    val voices = model.app.voices
    val moving by voices.moving.collectAsStateWithLifecycle()
    val tick = rememberTick()
    // The model may arrive while this is open.
    Watching(voices)
    Box(modifier) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
            Text("Read along", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            val m = moving
            if (m != null) {
                Text("Moving your model to Tritomite", style = MaterialTheme.typography.titleMedium)
                LinearWavyProgressIndicator({ m.part }, Modifier.widthIn(max = 360.dp).fillMaxWidth())
            } else {
                Text("Choose a speech model. It is kept in Tritomite, an app that all your apps can share. Nothing leaves the phone.", Modifier.widthIn(max = 420.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                for (e in Ear.entries.filter(voices::fits)) FilledTonalButton({ tick(); model.getEar(e) }, Modifier.widthIn(max = 420.dp).fillMaxWidth(), shape = corner(24.dp), contentPadding = PaddingValues(18.dp, 12.dp)) {
                    Icon(Icons.Rounded.Download, null)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text("${e.label}, ${megabytes(e.bytes)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(e.about, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
