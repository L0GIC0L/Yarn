package com.l0gic0l.materialaudiobook.ui.library

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import com.l0gic0l.materialaudiobook.ui.expressive.arriving
import com.l0gic0l.materialaudiobook.ui.expressive.ShapeBadge
import com.l0gic0l.materialaudiobook.ui.expressive.Badge
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.rounded.SearchOff
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Shelf
import com.l0gic0l.materialaudiobook.data.Stats
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import com.l0gic0l.materialaudiobook.data.ShelfSort
import com.l0gic0l.materialaudiobook.data.part
import com.l0gic0l.materialaudiobook.source.Series
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.components.Cover
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.components.PageTabs
import com.l0gic0l.materialaudiobook.ui.components.SearchBar
import com.l0gic0l.materialaudiobook.ui.expressive.stackShape
import com.l0gic0l.materialaudiobook.ui.megabytes
import com.l0gic0l.materialaudiobook.ui.motion.pressScale
import com.l0gic0l.materialaudiobook.ui.motion.rememberTick
import com.l0gic0l.materialaudiobook.ui.span
import com.l0gic0l.materialaudiobook.ui.theme.corner

internal enum class Filter(val label: String) {
    ALL("All"), STARTED("In progress"), NEW("Not started"), FINISHED("Finished"), DOWNLOADED("Downloaded"), DEVICE("On this device")
}

/** The ways to look at the library. Without a book that belongs there, a way says [nothing]. */
internal enum class View(val label: String, val nothing: String) {
    BOOKS("Books", "Books you add are kept here."),
    SERIES("Series", "No series yet. Hold a book to choose it, choose the others too, and touch Series."),
    CATEGORIES("Categories", "No categories yet. Hold a book to choose it, and touch Category."),
    AUTHORS("Authors", "None of your books names an author."),
}

/** What takes one place in the library: a book, or several that go together under a [name]. */
internal data class Pile(val name: String, val books: List<Book>, val series: Boolean = false) {
    val id: String get() = if (name.isEmpty()) books[0].id else "pile $name"
}

/** The books that match, in the order that was chosen. */
internal fun Shelf.listed(filter: Filter, words: String): List<Book> {
    val asked = words.lowercase().split(' ').filter { it.isNotEmpty() }
    val fitting = books.filter { b ->
        val p = of(b)
        val text = "${b.title} ${b.series} ${b.author} ${b.narrator} ${b.genres.joinToString(" ")} ${b.shelves.joinToString(" ")}".lowercase()
        asked.all { it in text } && when (filter) {
            Filter.ALL -> !prefs.hideFinished || !p.finished || asked.isNotEmpty()
            Filter.STARTED -> p.started
            Filter.NEW -> p.heard == 0L && !p.finished
            Filter.FINISHED -> p.finished
            Filter.DOWNLOADED -> b.tracks.any { it.file != null }
            Filter.DEVICE -> b.onDevice && b.tracks.none { it.file != null }
        }
    }
    return when (prefs.sort) {
        ShelfSort.RECENT -> fitting.sortedByDescending { maxOf(of(it).heard, it.added) }
        ShelfSort.ADDED -> fitting.sortedByDescending { it.added }
        ShelfSort.TITLE -> fitting.sortedBy { it.title.lowercase().removePrefix("the ").removePrefix("a ") }
        // By last name, as on a real shelf.
        ShelfSort.AUTHOR -> fitting.sortedBy { lastName(it.author) }
        ShelfSort.LENGTH -> fitting.sortedByDescending { it.length }
    }
}

private fun lastName(author: String) = author.substringBefore(',').trim().substringAfterLast(' ').lowercase()
private val inOrder = compareBy<Book>({ it.number ?: Double.MAX_VALUE }, { it.title.lowercase() })

/** What the [view] shows of [books]. The books of a series lie on one pile where its first one would be. */
internal fun piles(books: List<Book>, view: View, stacks: Boolean): List<Pile> = when (view) {
    View.BOOKS -> if (!stacks) books.map { Pile("", listOf(it)) } else books.groupBy { it.series.lowercase().ifEmpty { "/${it.id}" } }.values.map { all -> if (all.size == 1) Pile("", all) else Pile(all[0].series, all.sortedWith(inOrder), true) }
    View.SERIES -> books.filter { it.series.isNotEmpty() }.groupBy { it.series.lowercase() }.values.map { Pile(it[0].series, it.sortedWith(inOrder), true) }.sortedBy { it.name.lowercase() }
    View.CATEGORIES -> books.flatMap { b -> b.shelves.map { it to b } }.groupBy({ it.first }, { it.second }).map { (name, all) -> Pile(name, all) }.sortedBy { it.name.lowercase() }
    View.AUTHORS -> books.filter { it.author.isNotEmpty() }.groupBy { it.author }.map { (name, all) -> Pile(name, all) }.sortedBy { lastName(it.name) }
}

/** The books of the person. While something else lies on top it is [covered], and leaves the back button alone. */
@Composable
fun LibraryScreen(model: AppModel, onBook: (String) -> Unit, onAdd: () -> Unit, covered: Boolean = false, onDownload: (List<Book>) -> Unit = { it.forEach(model::download) }) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val tick = rememberTick()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var view by rememberSaveable { mutableStateOf(View.BOOKS) }
    var words by rememberSaveable { mutableStateOf<String?>(null) }
    var sorting by remember { mutableStateOf(false) }
    // The name of the pile that is open.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    // The ids that are chosen, in the order they were touched; null while none are being chosen.
    var chosen by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var asking by rememberSaveable { mutableStateOf<Ask?>(null) }

    val books = remember(shelf, filter, words) { shelf.listed(filter, words.orEmpty()) }
    val all = remember(books, view, shelf.prefs.stacks, words) { piles(books, view, shelf.prefs.stacks && words.isNullOrBlank()) }
    val pile = open?.let { o -> all.firstOrNull { it.name.equals(o, ignoreCase = true) } }
    val shown = pile?.books?.map { Pile("", listOf(it)) } ?: all
    val picked = chosen?.mapNotNull(shelf::book)

    BackHandler(!covered && pile != null) { open = null }
    BackHandler(!covered && chosen != null) { chosen = null }

    fun toggle(p: Pile) {
        val ids = p.books.map { it.id }
        val now = chosen.orEmpty()
        tick()
        chosen = if (ids.all { it in now }) now - ids.toSet() else now + (ids - now.toSet())
    }
    fun touch(p: Pile) = if (chosen != null) toggle(p) else if (p.name.isEmpty()) onBook(p.books[0].id) else open = p.name

    val content: @Composable (Modifier) -> Unit = { inside ->
        Box(inside.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                if (pile != null) Row(Modifier.padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ open = null }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to all") }
                    Text(pile.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                } else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Filter.entries) { f ->
                        FilterChip(f == filter, { filter = f }, { Text(f.label) }, leadingIcon = if (f == filter) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null, shape = if (f == filter) corner(20.dp) else corner(10.dp))
                    }
                }
                val numbered = pile?.series == true
                val glance = pile == null && view == View.BOOKS && filter == Filter.ALL && words.isNullOrBlank() && chosen == null && shelf.books.size > 1
                val room = if (chosen != null) 148.dp else 104.dp
                if (shown.isEmpty()) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                    val none = filter == Filter.ALL && words.isNullOrBlank()
                    ShapeBadge(if (none) Icons.AutoMirrored.Rounded.LibraryBooks else Icons.Rounded.SearchOff, Badge.COOKIE, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer, size = 96.dp)
                    Text(if (none) view.nothing else "No book fits.", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
                } else if (shelf.prefs.grid) LazyVerticalGrid(GridCells.Adaptive(shelf.prefs.coverSize.wide.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, room), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item(span = { GridItemSpan(maxLineSpan) }) { if (glance) Glance(shelf) { filter = it } else Count(shown, view) }
                    itemsIndexed(shown, key = { _, p -> p.id }) { i, p -> Tile(p, shelf, numbered, chosen?.containsAll(p.books.map { it.id }), Modifier.animateItem().first(i), { toggle(p) }) { touch(p) } }
                } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, room), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    item { if (glance) Glance(shelf) { filter = it } else Count(shown, view) }
                    itemsIndexed(shown, key = { _, p -> p.id }) { i, p -> Line(p, shelf, numbered, chosen?.containsAll(p.books.map { it.id }), stackShape(i, shown.size), Modifier.animateItem().first(i), { toggle(p) }) { touch(p) } }
                }
            }
            if (picked != null) Deeds(picked, shelf, Modifier.align(Alignment.BottomCenter)) { a ->
                when (a) {
                    Ask.DOWNLOAD -> { onDownload(picked.filter { !it.onDevice && it.tracks.isNotEmpty() }); chosen = null }
                    Ask.FINISH -> { model.finish(picked, !picked.all { shelf.of(it).finished }); chosen = null }
                    else -> asking = a
                }
            }
        }
    }

    if (words != null && chosen == null) Column(Modifier.fillMaxSize()) {
        SearchBar(words.orEmpty(), "Search your books", { words = it }) { words = null }
        content(Modifier)
    } else PageScaffold(
        if (picked != null) (if (picked.isEmpty()) "Choose books" else "${picked.size} chosen") else "Library", null,
        actions = {
            if (chosen != null) {
                val here = shown.flatMap { p -> p.books.map { it.id } }.distinct()
                IconButton({ chosen = if (chosen!!.containsAll(here)) emptyList() else (chosen!! + here).distinct() }) { Icon(Icons.Rounded.SelectAll, "Choose all") }
                IconButton({ chosen = null }) { Icon(Icons.Rounded.Close, "Stop choosing") }
            } else {
                IconButton({ words = "" }) { Icon(Icons.Rounded.Search, "Search") }
                if (shelf.books.isNotEmpty()) IconButton({ chosen = emptyList() }) { Icon(Icons.Rounded.Checklist, "Choose books") }
                IconButton({ model.prefs { copy(grid = !grid) } }) { Icon(if (shelf.prefs.grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView, if (shelf.prefs.grid) "Show as a list" else "Show as a grid") }
                Box {
                    IconButton({ sorting = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort") }
                    DropdownMenu(sorting, { sorting = false }, shape = corner(20.dp)) {
                        for (s in ShelfSort.entries) DropdownMenuItem({ Text(s.label) }, { model.prefs { copy(sort = s) }; sorting = false }, trailingIcon = if (s == shelf.prefs.sort) ({ Icon(Icons.Rounded.Check, "Chosen") }) else null)
                        HorizontalDivider()
                        DropdownMenuItem({ Text("Series as one") }, { model.prefs { copy(stacks = !stacks) }; sorting = false }, trailingIcon = if (shelf.prefs.stacks) ({ Icon(Icons.Rounded.Check, "On") }) else null)
                    }
                }
            }
        },
        tabs = if (chosen != null) null else ({ PageTabs(View.entries.map { it.label }, view.ordinal) { view = View.entries[it]; open = null } }),
        floating = { if (chosen == null) MediumFloatingActionButton(onAdd, shape = corner(24.dp)) { Icon(Icons.Rounded.Add, "Add a book", Modifier.size(28.dp)) } },
        content = content,
    )

    if (picked != null) when (asking) {
        Ask.SERIES -> SeriesSheet(model, picked, { chosen = null }) { asking = null }
        Ask.CATEGORY -> CategoriesDialog(model, picked, { chosen = null }) { asking = null }
        Ask.REMOVE -> AlertDialog({ asking = null }, {
            TextButton({ asking = null; chosen = null; model.removeAll(picked) }) { Text("Remove") }
        }, dismissButton = { TextButton({ asking = null }) { Text("Cancel") } }, title = { Text(if (picked.size == 1) "Remove this book?" else "Remove ${picked.size} books?") }, text = {
            val bytes = picked.filter { b -> b.tracks.any { it.file != null } }.sumOf { it.bytes }
            Text(if (bytes > 0) "Your places and bookmarks go too, and downloads of ${megabytes(bytes)}. Undo brings back all but the downloads." else "Your places and bookmarks go too. Undo brings them back.")
        })
        else -> Unit
    }
}

/** What can be done with the books that are chosen. */
internal enum class Ask(val label: String, val icon: ImageVector) {
    SERIES("Series", Icons.AutoMirrored.Rounded.LibraryBooks), CATEGORY("Category", Icons.Rounded.CollectionsBookmark), DOWNLOAD("Download", Icons.Rounded.Download), FINISH("Finished", Icons.Rounded.DoneAll), REMOVE("Remove", Icons.Rounded.Delete)
}

@Composable
private fun Deeds(picked: List<Book>, shelf: Shelf, modifier: Modifier, onAsk: (Ask) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier.padding(12.dp).widthIn(max = 560.dp).fillMaxWidth(), shape = corner(32.dp), color = scheme.surfaceContainerHighest, contentColor = scheme.onSurface, shadowElevation = 6.dp) {
        Row(Modifier.padding(6.dp)) {
            for (a in Ask.entries) {
                val on = picked.isNotEmpty() && (a != Ask.DOWNLOAD || picked.any { !it.onDevice && it.tracks.isNotEmpty() })
                // Red on whatever the wallpaper gives can be hard to see, so it brings its own ground along.
                val red = a == Ask.REMOVE && on
                Surface({ onAsk(a) }, Modifier.weight(1f), enabled = on, shape = corner(26.dp), color = if (red) scheme.errorContainer else Color.Transparent, contentColor = if (red) scheme.onErrorContainer else scheme.onSurface.copy(alpha = if (on) 1f else 0.38f)) {
                    Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(a.icon, null)
                        Text(if (a == Ask.FINISH && on && picked.all { shelf.of(it).finished }) "Unheard" else a.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Count(shown: List<Pile>, view: View) {
    val books = shown.flatMap { it.books }.distinctBy { it.id }
    val length = books.sumOf { it.length }
    val groups = if (view == View.BOOKS || shown.none { it.name.isNotEmpty() }) null else when (view) { View.SERIES -> "${shown.size} series"; View.AUTHORS -> if (shown.size == 1) "1 author" else "${shown.size} authors"; else -> if (shown.size == 1) "1 category" else "${shown.size} categories" }
    Text(listOfNotNull(groups, if (books.size == 1) "1 book" else "${books.size} books", span(length).takeIf { length > 0 }).joinToString(", "), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
}

/** What is in hand, what waits and what is done, with the time each takes. A touch shows only those. */
@Composable
private fun Glance(shelf: Shelf, onFilter: (Filter) -> Unit) = Column(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val groups = listOf(
            Triple(Filter.STARTED, "In hand", Icons.Rounded.Headphones) to (scheme.primaryContainer to scheme.onPrimaryContainer),
            Triple(Filter.NEW, "Waiting", Icons.Rounded.HourglassTop) to (scheme.tertiaryContainer to scheme.onTertiaryContainer),
            Triple(Filter.FINISHED, "Done", Icons.Rounded.DoneAll) to (scheme.surfaceContainerHigh to scheme.onSurface),
        )
        for ((group, colors) in groups) {
            val (filter, name, icon) = group
            val (count, time) = remember(shelf, filter) { shelf.glance(filter) }
            val note = if (count == 0) "None" else if (time < 60_000) if (count == 1) "1 book" else "$count books" else if (filter == Filter.FINISHED) hours(time) else "${hours(time)} left"
            val press = remember { MutableInteractionSource() }
            Surface({ onFilter(filter) }, Modifier.weight(1f).fillMaxHeight().pressScale(press).clearAndSetSemantics { contentDescription = "$name: $count, $note"; role = Role.Button; onClick("Show these") { onFilter(filter); true } }, enabled = count > 0, shape = corner(24.dp), color = colors.first, contentColor = colors.second, interactionSource = press) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$count", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                        Icon(icon, null, Modifier.size(22.dp))
                    }
                    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(note, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    val today = LocalDate.now()
    val stats = remember(shelf.days, shelf.progress, shelf.books, shelf.prefs.speed, today) { Stats(shelf, today) }
    stats.ends()?.let { Text("At ${span(stats.pace * 1000)} a day, all of it takes until ${far(it, today)}.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)) }
}

/** How many books [filter] has, and the time they take: what is left of those that are not finished, and all of those that are. Shows have no end, so they only count. */
internal fun Shelf.glance(filter: Filter): Pair<Int, Long> = books.filter { of(it).let { p -> when (filter) { Filter.STARTED -> p.started; Filter.FINISHED -> p.finished; else -> p.heard == 0L && !p.finished } } }
    .let { all -> all.size to all.filter { !it.isShow && it.length > 0 }.sumOf { if (filter == Filter.FINISHED) it.length else left(it) ?: 0 } }

/** Of many hours nobody needs the minutes. */
private fun hours(ms: Long) = if (ms < 36_000_000) span(ms) else "${(ms + 1_800_000) / 3_600_000} h"

/** A day this month or next, and later only the month. */
private fun far(day: LocalDate, today: LocalDate): String =
    day.format(DateTimeFormatter.ofPattern(if (day < today.plusDays(45)) "MMMM d" else if (day.year == today.year) "MMMM" else "MMMM yyyy"))

/** The first screenful rises into place. What a scroll brings is there at once. */
@Composable
private fun Modifier.first(index: Int) = if (index < 12) arriving(index) else this

/** The covers of a pile: one alone, or the first ones side by side. */
@Composable
private fun Covers(pile: Pile, modifier: Modifier, shape: Shape, gap: Int) {
    val first = pile.books[0]
    if (pile.books.size == 1) Cover(first.cover, first.title, first.author, modifier, shape)
    else Surface(modifier.aspectRatio(1f), shape = shape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        // Two or three lie over each other like cards, more of them side by side.
        if (pile.books.size < 4) BoxWithConstraints(Modifier.padding(gap.dp)) {
            val n = pile.books.size
            val wide = maxWidth * (if (n == 2) 0.68f else 0.56f)
            pile.books.forEachIndexed { i, b -> ((maxWidth - wide) * (i / (n - 1f))).let { at -> Cover(b.cover, b.title, b.author, Modifier.offset(at, at).size(wide), corner((gap * 2.5f).dp)) } }
        } else Column(Modifier.padding(gap.dp), verticalArrangement = Arrangement.spacedBy(gap.dp)) {
            for (row in pile.books.take(4).chunked(2)) Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
                for (b in row) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Cover(b.cover, b.title, b.author, Modifier.fillMaxWidth(), corner((gap * 2.5f).dp)) }
            }
        }
    }
}

private fun label(p: Pile, numbered: Boolean) = p.name.ifEmpty { p.books[0].let { b -> if (numbered && b.number != null) "${Series.written(b.number)}. ${b.title}" else b.title } }

/** A small round sign for a choice. */
@Composable
private fun Choice(on: Boolean, modifier: Modifier = Modifier) = Surface(modifier.size(32.dp), shape = corner(16.dp), color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) { if (on) Icon(Icons.Rounded.Check, null, Modifier.padding(6.dp), tint = MaterialTheme.colorScheme.onPrimary) }

@Composable
private fun Tile(pile: Pile, shelf: Shelf, numbered: Boolean, chosen: Boolean?, modifier: Modifier, onHold: () -> Unit, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val book = pile.books[0]
    val one = pile.name.isEmpty()
    val part = if (one) shelf.of(book).part(book) else 0f
    Surface(modifier.pressScale(press).clip(corner(28.dp)).combinedClickable(press, ripple(), onLongClickLabel = "Choose", onLongClick = onHold, onClick = onClick).semantics { if (chosen != null) selected = chosen }, shape = corner(28.dp), color = if (chosen == true) MaterialTheme.colorScheme.primaryContainer else Color.Transparent) {
        Column {
            Box {
                Covers(pile, Modifier.fillMaxWidth(), corner(28.dp), 8)
                if (chosen != null) Choice(chosen, Modifier.align(Alignment.TopEnd).padding(8.dp))
                else if (one && book.fresh > 0) Surface(Modifier.align(Alignment.TopEnd).padding(8.dp), shape = corner(14.dp), color = MaterialTheme.colorScheme.tertiary) { Text("${book.fresh} new", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onTertiary, modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)) }
                else if (one && (part == 1f || book.onDevice && book.tracks.any { it.file != null })) Surface(Modifier.align(Alignment.TopEnd).padding(8.dp), shape = corner(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(if (part == 1f) Icons.Rounded.Check else Icons.Rounded.DownloadDone, if (part == 1f) "Finished" else "Downloaded", Modifier.padding(5.dp).size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            if (part > 0f && part < 1f) LinearWavyProgressIndicator({ part }, Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp), amplitude = { 0f })
            Text(label(pile, numbered), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp))
            Text(if (one) book.author.ifEmpty { book.origin.label } else about(pile, shelf), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
        }
    }
}

private fun about(pile: Pile, shelf: Shelf): String {
    val done = pile.books.count { shelf.of(it).finished }
    return listOfNotNull(if (pile.books.size == 1) "1 book" else "${pile.books.size} books", "$done finished".takeIf { done > 0 }).joinToString(" \u00B7 ")
}

@Composable
private fun Line(pile: Pile, shelf: Shelf, numbered: Boolean, chosen: Boolean?, shape: Shape, modifier: Modifier, onHold: () -> Unit, onClick: () -> Unit) {
    val book = pile.books[0]
    val one = pile.name.isEmpty()
    val p = shelf.of(book)
    Surface(modifier.fillMaxWidth().clip(shape).combinedClickable(onLongClickLabel = "Choose", onLongClick = onHold, onClick = onClick).semantics { if (chosen != null) selected = chosen }, shape = shape, color = if (chosen == true) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Covers(pile, Modifier.size(64.dp), corner(18.dp), 4)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(label(pile, numbered), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val left = if (p.started && shelf.left(book) != null) "${span(shelf.left(book) ?: 0)} left" else if (p.finished) "Finished" else if (book.isShow) "${book.tracks.size} episodes" else span(book.length).takeIf { book.length > 0 }
                Text(if (one) listOfNotNull(book.author.ifEmpty { null }, left).joinToString(" \u00B7 ").ifEmpty { book.origin.label } else about(pile, shelf), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val part = if (one) p.part(book) else 0f
                if (part > 0f && part < 1f) LinearWavyProgressIndicator({ part }, Modifier.fillMaxWidth().padding(top = 8.dp), amplitude = { 0f })
            }
            if (chosen != null) Choice(chosen, Modifier.padding(start = 10.dp))
        }
    }
}
