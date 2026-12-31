package com.l0gic0l.materialaudiobook.ui.listen

import com.l0gic0l.materialaudiobook.ui.expressive.PopIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Shelf
import com.l0gic0l.materialaudiobook.data.left
import com.l0gic0l.materialaudiobook.data.part
import com.l0gic0l.materialaudiobook.said.Teller
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.adaptive.LocalRoom
import com.l0gic0l.materialaudiobook.ui.adaptive.Room
import com.l0gic0l.materialaudiobook.ui.components.Cover
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.components.rememberCoverHue
import com.l0gic0l.materialaudiobook.ui.expressive.Badge
import com.l0gic0l.materialaudiobook.ui.expressive.RollingText
import com.l0gic0l.materialaudiobook.ui.expressive.ShapeBadge
import com.l0gic0l.materialaudiobook.ui.expressive.arriving
import com.l0gic0l.materialaudiobook.ui.expressive.rememberMorphingShape
import com.l0gic0l.materialaudiobook.ui.motion.pressScale
import com.l0gic0l.materialaudiobook.ui.motion.rememberTick
import com.l0gic0l.materialaudiobook.ui.span
import com.l0gic0l.materialaudiobook.ui.theme.CoverTheme
import com.l0gic0l.materialaudiobook.ui.theme.corner
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle

@Composable
fun ListenScreen(model: AppModel, onBook: (String) -> Unit, onStats: () -> Unit, onPlayer: () -> Unit, onAdd: () -> Unit, onDiscover: () -> Unit, onStory: (String) -> Unit = {}) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val now by model.player.now.collectAsStateWithLifecycle()
    val greeting = remember { when (LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" } }
    val wide = LocalRoom.current.let { it == Room.PAIR || it == Room.BOOK }
    PageScaffold(greeting, null, clear = true) { inside ->
        Box(inside.fillMaxSize().fadingEdges()) {
            if (shelf.books.isEmpty()) Empty(onAdd, onDiscover)
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp), horizontalAlignment = Alignment.Start) {
                val current = shelf.current
                val hero: (@Composable (Modifier) -> Unit)? = current.firstOrNull()?.let { book -> { m -> Hero(book, shelf, now.playing && now.book == book.id, m.arriving(0), onOpen = { if (now.book == book.id) onPlayer() else onBook(book.id) }, onStory = if (away(shelf, book) && now.book != book.id && model.app.teller.home) ({ onStory(book.id) }) else null) { if (now.book == book.id) model.player.toggle() else model.play(book) } } }
                if (wide && hero != null) item("hero") { AsHigh({ hero(Modifier) }) { Days(shelf, onStats, Modifier.arriving(1), null) } }
                else {
                    if (hero != null) item("hero") { hero(Modifier) }
                    item("days") { Days(shelf, onStats, Modifier.arriving(1)) }
                }
                val new = shelf.books.filter { shelf.of(it).heard == 0L }.sortedByDescending { it.added }.take(12)
                val done = shelf.books.filter { shelf.of(it).finished && !it.isShow }.sortedByDescending { shelf.of(it).heard }.take(12)
                val strips = listOf("Pick up again" to current.drop(1).take(12), "Waiting for you" to new, "Finished" to done).filter { it.second.isNotEmpty() }
                // Where there is room for two strips side by side, a short one leaves no empty half behind it.
                strips.chunked(if (wide) 2 else 1).forEachIndexed { r, row ->
                    item(row[0].first) { Row(Modifier.fillMaxWidth()) { for ((name, books) in row) Strip(name, books, shelf, Modifier.weight(1f).arriving(r + 2), onBook) } }
                }
            }
        }
    }
}

/** Two things side by side, the [second] made as high as the [first]. Both bring a margin of 16 dp, and the two in the middle become one. */
@Composable
private fun AsHigh(first: @Composable () -> Unit, second: @Composable () -> Unit) = Layout(listOf(first, second), Modifier.fillMaxWidth()) { (a, b), room ->
    val margin = 16.dp.roundToPx()
    val left = (room.maxWidth * 0.535f).toInt()
    val one = a.first().measure(Constraints(minWidth = left, maxWidth = left, minHeight = 220.dp.roundToPx()))
    val two = b.first().measure(Constraints.fixed(room.maxWidth - left + margin, one.height))
    layout(room.maxWidth, one.height) {
        one.place(0, 0)
        two.place(left - margin, 0)
    }
}

/** Lets a list fade out at its top and bottom, where nothing else marks its end. */
private fun Modifier.fadingEdges() = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val edge = 14.dp.toPx() / size.height
    drawRect(Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1 - edge to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
}

/** Whether [book] has been left alone for so long that some of it may be forgotten. */
private fun away(shelf: Shelf, book: Book): Boolean = shelf.of(book).let { p -> System.currentTimeMillis() - p.heard > 3 * 24 * 3600_000L && Teller.worth(book, p.spot) }

/** The book in hand, large, in the colors of its cover. */
@Composable
private fun Hero(book: Book, shelf: Shelf, playing: Boolean, modifier: Modifier, onOpen: () -> Unit, onStory: (() -> Unit)?, onPlay: () -> Unit) = CoverTheme(rememberCoverHue(book.cover, book.title)) {
    val scheme = MaterialTheme.colorScheme
    val p = shelf.of(book)
    val press = remember { MutableInteractionSource() }
    val tick = rememberTick()
    Surface(onOpen, modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp).pressScale(press, 0.98f), shape = corner(36.dp), color = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer, interactionSource = press) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(book.cover, book.title, book.author, Modifier.size(132.dp), corner(28.dp))
                Column(Modifier.padding(start = 18.dp).weight(1f)) {
                    Text("Continue listening", style = MaterialTheme.typography.labelLarge, color = scheme.primary, fontWeight = FontWeight.Bold)
                    Text(book.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    if (book.author.isNotEmpty()) Text(book.author, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
            }
            Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(book.chapters.getOrNull(book.chapterAt(p.spot))?.title.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinearWavyProgressIndicator({ p.part(book) }, Modifier.fillMaxWidth().padding(vertical = 8.dp), color = scheme.primary, trackColor = scheme.primary.copy(alpha = 0.22f), amplitude = { if (playing) 1f else 0f })
                    Text(book.left(p.spot)?.let { "${span(it)} left" } ?: "Part ${p.spot.track + 1} of ${book.tracks.size}", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.width(18.dp))
                Surface({ tick(); onPlay() }, Modifier.size(72.dp).semantics { contentDescription = if (playing) "Pause" else "Play" }, shape = rememberMorphingShape(if (playing) MaterialShapes.Cookie9Sided else MaterialShapes.Circle), color = scheme.primary, contentColor = scheme.onPrimary) {
                    Box(contentAlignment = Alignment.Center) { PopIcon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(36.dp)) }
                }
            }
            if (onStory != null) FilledTonalButton(onStory, modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(48.dp), shapes = ButtonDefaults.shapes()) { Icon(Icons.Rounded.AutoStories, null, Modifier.size(20.dp)); Text("The story so far", modifier = Modifier.padding(start = 8.dp)) }
        }
    }
}

/** Today against the goal, the days in a row, and the week. Without a height of its own it is as [high] as its place. */
@Composable
private fun Days(shelf: Shelf, onStats: () -> Unit, modifier: Modifier, high: Dp? = 172.dp) {
    val scheme = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val minutes = shelf.secondsOn(today) / 60
    val goal = shelf.prefs.goalMinutes.coerceAtLeast(1)
    val part by animateFloatAsState((minutes.toFloat() / goal).coerceIn(0f, 1f), MaterialTheme.motionScheme.slowSpatialSpec(), label = "goal")
    val streak = shelf.streak(today)
    Row(modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp).then(if (high != null) Modifier.height(high) else Modifier.fillMaxHeight()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(onStats, Modifier.weight(1f).fillMaxHeight(), shape = corner(32.dp), color = scheme.surfaceContainerHigh) {
            Box(Modifier.clearAndSetSemantics { contentDescription = "$minutes of $goal minutes today. Opens your statistics." }, contentAlignment = Alignment.Center) {
                CircularWavyProgressIndicator({ part }, Modifier.size(136.dp), color = scheme.primary, trackColor = scheme.secondaryContainer)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    RollingText("$minutes", style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold), color = scheme.primary)
                    Text("of $goal min", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                }
            }
        }
        Surface(onStats, Modifier.weight(1.15f).fillMaxHeight(), shape = corner(32.dp), color = scheme.tertiaryContainer, contentColor = scheme.onTertiaryContainer) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ShapeBadge(Icons.Rounded.LocalFireDepartment, Badge.SUNNY, scheme.tertiary, scheme.onTertiary, size = 40.dp, active = streak > 0)
                    Column(Modifier.padding(start = 10.dp)) {
                        Text(if (streak == 1) "1 day" else "$streak days", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                        Text("in a row", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
                Spacer(Modifier.weight(1f))
                val week = (6 downTo 0).map { today.minusDays(it.toLong()) }
                val most = maxOf(goal * 60L, week.maxOf { shelf.secondsOn(it) })
                Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "This week: ${span(week.sumOf { shelf.secondsOn(it) } * 1000)}" }, horizontalArrangement = Arrangement.SpaceBetween) {
                    for (d in week) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.size(12.dp, if (high == null) 96.dp else 60.dp)) {
                            val r = CornerRadius(size.width / 2)
                            drawRoundRect(scheme.tertiary.copy(alpha = 0.18f), cornerRadius = r)
                            val s = shelf.secondsOn(d)
                            if (s >= 60) (size.height * s / most).coerceAtLeast(size.width).let { h -> drawRoundRect(scheme.tertiary, Offset(0f, size.height - h), Size(size.width, h), r) }
                        }
                        Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, LocalConfiguration.current.locales[0]), style = MaterialTheme.typography.labelSmall, fontWeight = if (d == today) FontWeight.ExtraBold else null, modifier = Modifier.padding(top = 3.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Strip(title: String, books: List<Book>, shelf: Shelf, modifier: Modifier, onBook: (String) -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() })
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(books, key = { it.id }) { b ->
                val press = remember { MutableInteractionSource() }
                Surface({ onBook(b.id) }, Modifier.width(136.dp).pressScale(press), shape = corner(24.dp), color = androidx.compose.ui.graphics.Color.Transparent, interactionSource = press) {
                    Column {
                        Cover(b.cover, b.title, b.author, Modifier.fillMaxWidth(), corner(24.dp))
                        val part = shelf.of(b).part(b)
                        if (part > 0f && part < 1f) LinearWavyProgressIndicator({ part }, Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp), amplitude = { 0f })
                        Text(b.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Empty(onAdd: () -> Unit, onDiscover: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        ShapeBadge(Icons.Rounded.Explore, Badge.COOKIE, scheme.primaryContainer, scheme.onPrimaryContainer, Modifier.arriving(0), size = 152.dp)
        Text("Find your first book", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 28.dp).arriving(1))
        Text("Thousands of classics read by volunteers, free and in the public domain. Or bring your own, from a web address or this phone.", style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp, bottom = 26.dp).widthIn(max = 420.dp).arriving(2))
        Button(onDiscover, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(60.dp).arriving(3), shapes = ButtonDefaults.shapes()) { Icon(Icons.Rounded.Explore, null); Text("Browse LibriVox", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp)) }
        Spacer(Modifier.height(10.dp))
        FilledTonalButton(onAdd, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().height(60.dp).arriving(4), shapes = ButtonDefaults.shapes()) { Icon(Icons.Rounded.Add, null); Text("Add your own", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 10.dp)) }
    }
}
