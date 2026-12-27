package com.l0gic0l.materialaudiobook.ui.book

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Progress
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.dayOf
import com.l0gic0l.materialaudiobook.ui.expressive.stackShape
import com.l0gic0l.materialaudiobook.ui.span
import com.l0gic0l.materialaudiobook.ui.theme.corner

/** The episodes of a show, the newest on top. [here] is the track the person is in. */
internal fun LazyListScope.episodes(model: AppModel, book: Book, p: Progress, here: Int, onPlay: (Int) -> Unit) =
    items(book.tracks.indices.reversed().toList(), key = { "e$it" }) { n -> Episode(model, book, p, n, n == here) { onPlay(n) } }

@Composable
private fun Episode(model: AppModel, book: Book, p: Progress, n: Int, here: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val t = book.tracks[n]
    val done = t.key in p.done
    val ms = (t.seconds * 1000).toLong()
    val at = if (done) 0 else p.places[t.key] ?: 0
    Surface(onClick, Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(bottom = 3.dp), shape = stackShape(book.tracks.size - 1 - n, book.tracks.size), color = if (here) scheme.secondaryContainer else scheme.surfaceContainer) {
        Row(Modifier.heightIn(min = 72.dp).padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(if (here) Icons.Rounded.GraphicEq else if (done) Icons.Rounded.Check else Icons.Rounded.PlayArrow, if (here) "You are here" else if (done) "Heard" else null, tint = if (done && !here) scheme.outline else scheme.primary)
            }
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(t.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (here) FontWeight.Bold else FontWeight.Medium, color = if (done && !here) scheme.onSurfaceVariant else scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val long = if (ms <= 0) null else if (at > 0) "${span(ms - at)} left" else span(ms)
                Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(listOfNotNull(dayOf(t.day).ifEmpty { null }, long).joinToString(" \u00B7 "), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1)
                    if (t.onDevice) Icon(Icons.Rounded.DownloadDone, "Downloaded", Modifier.padding(start = 6.dp).size(16.dp), tint = scheme.primary)
                }
                if (at > 0 && ms > 0) LinearWavyProgressIndicator({ (at.toFloat() / ms).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 6.dp), amplitude = { 0f })
            }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More: ${t.title}") }
                DropdownMenu(menu, { menu = false }, shape = corner(20.dp)) {
                    @Composable fun entry(words: String, act: () -> Unit) = DropdownMenuItem({ Text(words) }, { menu = false; act() })
                    if (t.file != null) entry("Delete download") { model.deleteEpisode(book, t) } else if (!t.onDevice) entry("Download") { model.download(book, t) }
                    if (model.library.now.book(book.id) != null) entry(if (done) "Mark as not heard" else "Mark as heard") { model.heard(book, t, !done) }
                }
            }
        }
    }
}
