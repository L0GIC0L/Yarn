package com.l0gic0l.materialaudiobook.ui.player

import com.l0gic0l.materialaudiobook.ui.expressive.blockShape
import com.l0gic0l.materialaudiobook.data.Noise
import androidx.compose.ui.semantics.selected
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.BlurCircular
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Water
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.WaterDrop
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.SoundShape
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.play.Now
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.book.Entry
import com.l0gic0l.materialaudiobook.ui.clock
import com.l0gic0l.materialaudiobook.ui.expressive.ConnectedChoice
import com.l0gic0l.materialaudiobook.ui.expressive.RollingText
import com.l0gic0l.materialaudiobook.ui.motion.rememberTick
import com.l0gic0l.materialaudiobook.ui.settings.ChoiceRow
import com.l0gic0l.materialaudiobook.ui.settings.SwitchRow
import com.l0gic0l.materialaudiobook.ui.theme.corner
import com.l0gic0l.materialaudiobook.ui.times
import kotlin.math.roundToInt

@Composable
internal fun PanelSheet(panel: Panel, model: AppModel, book: Book, spot: Spot, now: Now, onClose: () -> Unit) {
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = panel != Panel.CHAPTERS)) { PanelPage(panel, model, book, spot, now, onClose) }
}

@Composable
internal fun PanelPage(panel: Panel, model: AppModel, book: Book, spot: Spot, now: Now, onClose: () -> Unit) = when (panel) {
    Panel.CHAPTERS -> Chapters(model, book, spot, onClose)
    Panel.SPEED -> Speed(model, now)
    Panel.SLEEP -> SleepTimer(model, onClose)
    Panel.MARKS -> Marks(model, book, spot, onClose)
    Panel.SOUNDS -> Sounds(model)
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp).semantics { heading() })

@Composable
internal fun Chapters(model: AppModel, book: Book, spot: Spot, onClose: () -> Unit) {
    val here = book.chapterAt(spot)
    val list = rememberLazyListState((here - 2).coerceAtLeast(0))
    Column {
        Heading("Chapters")
        LazyColumn(state = list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            itemsIndexed(book.chapters) { i, c ->
                Entry(c.title, book.chapterEnd(i)?.let { clock(it - c.at) }.orEmpty(), i, book.chapters.size, i == here, {
                    if (i == here) Icon(Icons.Rounded.GraphicEq, "You are here", tint = MaterialTheme.colorScheme.primary) else Text("${i + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }) { model.player.jump(Spot(c.track, c.at)); onClose() }
            }
        }
    }
}

@Composable
private fun Speed(model: AppModel, now: Now) {
    val prefs = model.shelf.collectAsStateWithLifecycle().value.prefs
    val tick = rememberTick()
    fun set(v: Float) { if (v != now.speed) { tick(); model.player.speed(v) } }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        RollingText(times(now.speed), style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.ExtraBold), color = MaterialTheme.colorScheme.primary)
        Slider(now.speed, { set((it * 20).roundToInt() / 20f) }, Modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { contentDescription = "Speed" }, valueRange = 0.5f..3f)
        val steps = listOf(0.8f, 1f, 1.2f, 1.5f, 1.75f, 2f)
        ConnectedChoice(steps.map(::times), steps.indexOf(now.speed), Modifier.padding(horizontal = 20.dp), perRow = 6) { set(steps[it]) }
        Text("This book keeps its own speed.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
        Surface(Modifier.padding(horizontal = 16.dp), shape = corner(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column {
                SwitchRow("Skip silence", "Shorten long pauses", Icons.Rounded.ContentCut, prefs.skipSilence) { v -> model.prefs { copy(skipSilence = v) } }
                ChoiceRow("Sound", "Which pitches come out stronger", Icons.Rounded.GraphicEq, SoundShape.entries.map { it.label }, prefs.sound.ordinal) { v -> model.prefs { copy(sound = SoundShape.entries[v]) } }
                ChoiceRow("Voice boost", "Louder, for quiet recordings", Icons.Rounded.RecordVoiceOver, listOf("Off", "+3 dB", "+6 dB", "+9 dB"), prefs.boost) { v -> model.prefs { copy(boost = v) } }
            }
        }
    }
}

/** What is heard behind the book. While nothing plays, a touch lets it be heard for a moment. */
@Composable
private fun Sounds(model: AppModel) {
    val prefs = model.shelf.collectAsStateWithLifecycle().value.prefs
    val scheme = MaterialTheme.colorScheme
    val tick = rememberTick()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
        Heading("Background sound")
        val rows = Noise.entries.chunked(3)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            rows.forEachIndexed { y, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    row.forEachIndexed { x, n ->
                        val on = n == prefs.noise
                        Surface({ tick(); model.prefs { copy(noise = n) }; model.player.ambience.choose(n, prefs.noiseLevel); model.player.ambience.trial() }, Modifier.weight(1f).semantics { selected = on }, shape = if (on) corner(28.dp) else blockShape(y, rows.size, x, row.size), color = if (on) scheme.primary else scheme.surfaceContainerHighest, contentColor = if (on) scheme.onPrimary else scheme.onSurface) {
                            Column(Modifier.padding(horizontal = 4.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(n.icon, null)
                                Text(n.label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        Text("How loud", Modifier.padding(start = 24.dp, top = 20.dp), style = MaterialTheme.typography.titleMedium)
        // Kept while the finger moves, and written down once it lets go.
        var level by remember(prefs.noiseLevel) { mutableFloatStateOf(prefs.noiseLevel.toFloat()) }
        Slider(level, { level = it; model.player.ambience.choose(prefs.noise, it.roundToInt()) }, Modifier.padding(horizontal = 24.dp).semantics { contentDescription = "How loud the background is" }, enabled = prefs.noise != Noise.NONE, onValueChangeFinished = { model.prefs { copy(noiseLevel = level.roundToInt()) }; model.player.ambience.trial() }, valueRange = 2f..100f)
        Text("It plays along with the book, and gets quieter with it when the sleep timer runs out.", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
    }
}

private val Noise.icon: ImageVector get() = when (this) {
    Noise.NONE -> Icons.AutoMirrored.Rounded.VolumeOff
    Noise.RAIN -> Icons.Rounded.WaterDrop
    Noise.STORM -> Icons.Rounded.Thunderstorm
    Noise.WAVES -> Icons.Rounded.Waves
    Noise.STREAM -> Icons.Rounded.Water
    Noise.WIND -> Icons.Rounded.Air
    Noise.FIRE -> Icons.Rounded.LocalFireDepartment
    Noise.NIGHT -> Icons.Rounded.Nightlight
    Noise.WHITE -> Icons.Rounded.Grain
    Noise.PINK -> Icons.Rounded.BlurOn
    Noise.BROWN -> Icons.Rounded.BlurCircular
}

@Composable
private fun SleepTimer(model: AppModel, onClose: () -> Unit) {
    val prefs = model.shelf.collectAsStateWithLifecycle().value.prefs
    val sleep by model.player.sleep.collectAsStateWithLifecycle()
    val tick = rememberTick()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val s = sleep
        RollingText(if (s == null) "${prefs.sleepMinutes} min" else s.left?.let { clock(it + 999) } ?: "End of chapter", style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.ExtraBold), color = MaterialTheme.colorScheme.primary)
        Text(if (s == null) "until the book stops" else if (prefs.sleepShake && s.left != null) "Shake the phone to start again" else "Good night", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(prefs.sleepMinutes.toFloat(), { v -> val m = (v / 5).roundToInt() * 5; if (m != model.library.now.prefs.sleepMinutes) { tick(); model.prefs { copy(sleepMinutes = m) } } }, Modifier.semantics { contentDescription = "Minutes" }, valueRange = 5f..120f)
        val steps = listOf(10, 15, 30, 45, 60)
        ConnectedChoice(steps.map { "$it" }, steps.indexOf(prefs.sleepMinutes), perRow = 5) { i -> model.prefs { copy(sleepMinutes = steps[i]) } }
        Button({ model.player.sleepIn(prefs.sleepMinutes); onClose() }, modifier = Modifier.fillMaxWidth().height(56.dp), shapes = ButtonDefaults.shapes()) { Text(if (s == null) "Start" else "Start again", style = MaterialTheme.typography.titleMedium) }
        FilledTonalButton({ model.player.sleepAtChapterEnd(); onClose() }, modifier = Modifier.fillMaxWidth().height(56.dp), shapes = ButtonDefaults.shapes()) { Text("At the end of this chapter", style = MaterialTheme.typography.titleMedium) }
        if (s != null) FilledTonalButton({ model.player.noSleep(); onClose() }, modifier = Modifier.fillMaxWidth().height(56.dp), shapes = ButtonDefaults.shapes()) { Text("Turn off", style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun Marks(model: AppModel, book: Book, spot: Spot, onClose: () -> Unit) {
    val context = LocalContext.current
    val progress = model.shelf.collectAsStateWithLifecycle().value.of(book)
    val marks = progress.bookmarks.sortedBy { book.elapsed(it.spot) }
    var note by rememberSaveable { mutableStateOf("") }
    fun time(s: Spot) = clock(if (book.length > 0) book.elapsed(s) else s.at)
    Column(Modifier.imePadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Heading("Bookmarks") }
            if (marks.isNotEmpty()) IconButton({
                val text = marks.joinToString("\n", "${book.title}\n\n") { m -> listOf(time(m.spot), book.chapters.getOrNull(book.chapterAt(m.spot))?.title.orEmpty(), m.note, if (m.quote.isEmpty()) "" else "\u201C${m.quote}\u201D").filter { it.isNotEmpty() }.joinToString(" \u00B7 ") }
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            }, Modifier.padding(end = 12.dp)) { Icon(Icons.Rounded.Share, "Share the bookmarks") }
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(note, { note = it }, Modifier.weight(1f), label = { Text("Note, if you like") }, singleLine = true, shape = corner(20.dp))
            Button({ model.player.bookmark(note.trim()); note = "" }, modifier = Modifier.padding(start = 10.dp, top = 8.dp).height(56.dp), shapes = ButtonDefaults.shapes()) { Icon(Icons.Rounded.BookmarkAdd, null, Modifier.size(20.dp)); Text(time(spot), modifier = Modifier.padding(start = 8.dp)) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 24.dp)) {
            itemsIndexed(marks, key = { _, m -> m.made }) { i, m ->
                Entry(m.words(book), time(m.spot), i, marks.size, false, { Icon(if (m.quote.isEmpty()) Icons.Rounded.Bookmark else Icons.Rounded.FormatQuote, null, tint = MaterialTheme.colorScheme.tertiary) }, trailing = {
                    IconButton({ model.library.progress(book.id) { copy(bookmarks = bookmarks - m) } }) { Icon(Icons.Rounded.Close, "Remove this bookmark") }
                }) { model.player.jump(m.spot); onClose() }
            }
            if (progress.trail.isNotEmpty()) item("trail") { Text("Where you began to listen", Modifier.padding(start = 4.dp, top = 20.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            itemsIndexed(progress.trail, key = { _, m -> "t${m.made}" }) { i, m ->
                Entry(DateUtils.formatDateTime(context, m.made, DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_WEEKDAY), time(m.spot), i, progress.trail.size, false, { Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.primary) }) { model.player.jump(m.spot); onClose() }
            }
        }
    }
}
