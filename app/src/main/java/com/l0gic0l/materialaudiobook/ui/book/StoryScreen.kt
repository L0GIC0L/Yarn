package com.l0gic0l.materialaudiobook.ui.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.said.Story
import com.l0gic0l.materialaudiobook.said.Teller
import com.l0gic0l.materialaudiobook.said.Telling
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.Watching
import com.l0gic0l.materialaudiobook.ui.clock
import com.l0gic0l.materialaudiobook.ui.components.PageColumn
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.components.rememberCoverHue
import com.l0gic0l.materialaudiobook.ui.expressive.Badge
import com.l0gic0l.materialaudiobook.ui.expressive.ShapeBadge
import com.l0gic0l.materialaudiobook.ui.expressive.arriving
import com.l0gic0l.materialaudiobook.ui.megabytes
import com.l0gic0l.materialaudiobook.ui.span
import com.l0gic0l.materialaudiobook.ui.theme.CoverTheme
import com.l0gic0l.materialaudiobook.ui.theme.corner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The story of [book] that may be shown to whoever is at [spot]. */
@Composable
private fun storyOf(model: AppModel, book: Book, spot: Spot): Story? {
    val teller = model.app.teller
    LaunchedEffect(book.id) { teller.look(book.id) }
    val all by teller.stories.collectAsStateWithLifecycle()
    return Teller.fitting(all[book.id], book, spot)
}

/** What has happened in a book, for whoever comes back to it. Nothing here goes beyond the place they are at. */
@Composable
fun StoryScreen(model: AppModel, id: String, onPlayer: () -> Unit, onBack: () -> Unit) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val book = shelf.book(id) ?: return
    val spot = shelf.of(book).spot
    val story = storyOf(model, book, spot)
    val going by model.app.stories.state.collectAsStateWithLifecycle()
    val job = going[id]
    CoverTheme(rememberCoverHue(book.cover, book.title)) {
        PageScaffold("The story so far", onBack, book.title) { inside ->
            PageColumn(inside) {
                if (story != null) {
                    Told(story, book)
                    Button({ model.play(book); onPlayer() }, modifier = Modifier.fillMaxWidth().height(64.dp), shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(28.dp))
                        Text("Continue", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
                    }
                }
                if (job != null && job.trouble == null) Coming(job) { model.app.stories.stop(id) }
                else Ask(model, book, spot, story, job?.trouble)
                Text("Your phone writes this by itself, from what was said up to your place. It knows nothing of what comes after, and it can get things wrong.", Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Told(story: Story, book: Book) {
    val scheme = MaterialTheme.colorScheme
    val chapter = book.chapters.getOrNull(book.chapterAt(story.until))
    Surface(Modifier.fillMaxWidth().arriving(0), shape = corner(32.dp), color = scheme.surfaceContainer) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text((if (story.whole) "Up to " else "The last half hour, up to ") + listOfNotNull(chapter?.title?.takeIf { it.isNotEmpty() }, clock(story.until.at - (chapter?.at ?: 0))).joinToString(", "), style = MaterialTheme.typography.labelLarge, color = scheme.primary, fontWeight = FontWeight.Bold)
            SelectionContainer { Text(story.text, style = MaterialTheme.typography.bodyLarge) }
        }
    }
    if (story.last.isNotEmpty()) Surface(Modifier.fillMaxWidth().arriving(1), shape = corner(32.dp), color = scheme.tertiaryContainer, contentColor = scheme.onTertiaryContainer) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("The last you heard", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text("\u201C${story.last}\u201D", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Coming(job: Telling, onStop: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), shape = corner(32.dp), color = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (job.writing) "Summing it up" else "Going over what you have heard", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (job.part > 0) LinearWavyProgressIndicator({ job.part }, Modifier.fillMaxWidth(), color = scheme.primary, trackColor = scheme.primary.copy(alpha = 0.2f)) else LinearWavyProgressIndicator(Modifier.fillMaxWidth(), color = scheme.primary, trackColor = scheme.primary.copy(alpha = 0.2f))
            Text("You can leave this page. Next time it only has to catch up.", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onStop, Modifier.height(48.dp)) { Text("Stop") }
        }
    }
}

/** What stands between the person and the story: an app, a model, or only their wish. */
@Composable
private fun Ask(model: AppModel, book: Book, spot: Spot, story: Story?, trouble: String?) {
    val scheme = MaterialTheme.colorScheme
    val teller = model.app.teller
    val state by teller.tritomite.collectAsStateWithLifecycle()
    val have by model.app.voices.there.collectAsStateWithLifecycle()
    val ear = model.shelf.collectAsStateWithLifecycle().value.prefs.ear
    // The person comes back from Tritomite to this page.
    if (!state.writes || have.isEmpty()) Watching(model.app.voices)
    // By the minute, as the place moves on all the time while the book plays.
    val missing by produceState<Pair<Long, Boolean>?>(null, book.id, spot.track, spot.at / 60_000, have, story) { value = withContext(Dispatchers.IO) { teller.unheard(book, spot, true) to teller.deaf(book, spot, true) } }
    val (unheard, deaf) = missing ?: return
    if (!Teller.worth(book, spot)) return
    val moved = story == null || !story.whole || story.until.track != spot.track || spot.at - story.until.at > 3 * 60_000L
    if (!moved && trouble == null) return
    Surface(Modifier.fillMaxWidth(), shape = corner(32.dp), color = scheme.secondaryContainer, contentColor = scheme.onSecondaryContainer) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            @Composable fun head(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            @Composable fun body(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)
            if (trouble != null) body(trouble)
            when {
                !state.writes -> {
                    head(if (teller.home) "Needs a model that writes" else "Needs Tritomite")
                    body(if (teller.home) "Tritomite has it. It takes about 2.6 GB, once for all your apps." else "An app that keeps the models all your apps share. Yarn does everything else without it.")
                    Button({ model.openWriter() }, Modifier.height(48.dp)) { Text(if (teller.home) "Open Tritomite" else "Get Tritomite") }
                }
                deaf -> {
                    head("Needs a speech model")
                    body("It hears what was said in the part you have listened to. Tritomite keeps it for all your apps.")
                    Button({ model.getEar(ear) }, Modifier.height(48.dp)) { Text("Get ${ear.label}, ${megabytes(ear.bytes)}") }
                }
                else -> {
                    head(if (story != null && story.whole) "You are further now" else "Remind me of this")
                    val stream = (0..spot.track).any { book.tracks.getOrNull(it)?.onDevice == false }
                    if (unheard > 5 * 60_000L) body("Your phone first has to go over ${span(unheard)} of sound${if (stream) ", over the network" else ""}. That can take a while, and it goes on without you.")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button({ model.tellStory(book.id, true) }, Modifier.height(48.dp)) { Text(if (story != null && story.whole) "Catch up" else "From the start") }
                        if (Teller.long(book, spot)) OutlinedButton({ model.tellStory(book.id, false) }, Modifier.height(48.dp)) { Text("Last half hour") }
                    }
                }
            }
        }
    }
}

/** The way to the story on the page of a book, with its first lines once there is one. */
@Composable
internal fun StoryCard(model: AppModel, book: Book, spot: Spot, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val story = storyOf(model, book, spot)
    val job = model.app.stories.state.collectAsStateWithLifecycle().value[book.id]
    Surface(onOpen, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(top = 10.dp), shape = corner(28.dp), color = scheme.tertiaryContainer, contentColor = scheme.onTertiaryContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(Icons.Rounded.AutoStories, Badge.SUNNY, scheme.tertiary, scheme.onTertiary, size = 44.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("The story so far", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (job != null && job.trouble == null) (if (job.writing) "Summing it up" else "Going over what you have heard") else story?.text ?: "What has happened up to your place, and nothing beyond it", style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.ChevronRight, null)
        }
    }
}
