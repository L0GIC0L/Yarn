package com.l0gic0l.materialaudiobook.ui.library

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Shelf
import com.l0gic0l.materialaudiobook.data.ShelfSort
import com.l0gic0l.materialaudiobook.data.part
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.components.Cover
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.components.SearchBar
import com.l0gic0l.materialaudiobook.ui.expressive.stackShape
import com.l0gic0l.materialaudiobook.ui.motion.pressScale
import com.l0gic0l.materialaudiobook.ui.span
import com.l0gic0l.materialaudiobook.ui.theme.corner

internal enum class Filter(val label: String) {
    ALL("All"), STARTED("In progress"), NEW("Not started"), FINISHED("Finished"), DOWNLOADED("Downloaded"), DEVICE("On this device")
}

/** The books that match, in the order that was chosen. */
internal fun Shelf.listed(filter: Filter, words: String, collection: String? = null): List<Book> {
    val asked = words.lowercase().split(' ').filter { it.isNotEmpty() }
    val fitting = books.filter { b ->
        val p = of(b)
        val text = "${b.title} ${b.author} ${b.narrator} ${b.genres.joinToString(" ")}".lowercase()
        (collection == null || collection in b.shelves) && asked.all { it in text } && when (filter) {
            Filter.ALL -> true
            Filter.STARTED -> p.started
            Filter.NEW -> p.heard == 0L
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
        ShelfSort.AUTHOR -> fitting.sortedBy { it.author.substringBefore(',').trim().substringAfterLast(' ').lowercase() }
        ShelfSort.LENGTH -> fitting.sortedByDescending { it.length }
    }
}

@Composable
fun LibraryScreen(model: AppModel, onBook: (String) -> Unit, onAdd: () -> Unit) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    var words by rememberSaveable { mutableStateOf<String?>(null) }
    var sorting by remember { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val collections = shelf.collections
    val collection = chosen?.takeIf { it in collections }
    val books = remember(shelf, filter, words, collection) { shelf.listed(filter, words.orEmpty(), collection) }
    val content: @Composable (Modifier) -> Unit = { inside ->
        Column(inside.fillMaxSize()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(collections) { c ->
                    FilterChip(c == collection, { chosen = if (c == collection) null else c }, { Text(c) }, leadingIcon = { Icon(if (c == collection) Icons.Rounded.Check else Icons.Rounded.CollectionsBookmark, null, Modifier.size(18.dp)) }, shape = if (c == collection) corner(20.dp) else corner(10.dp))
                }
                items(Filter.entries) { f ->
                    FilterChip(f == filter, { filter = f }, { Text(f.label) }, leadingIcon = if (f == filter) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null, shape = if (f == filter) corner(20.dp) else corner(10.dp))
                }
            }
            if (books.isEmpty()) Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(if (shelf.books.isEmpty()) "Books you add are kept here." else "No book fits.", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            } else if (shelf.prefs.grid) LazyVerticalGrid(GridCells.Adaptive(156.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 104.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item(span = { GridItemSpan(maxLineSpan) }) { Count(books) }
                items(books, key = { it.id }) { Tile(it, shelf, Modifier.animateItem()) { onBook(it.id) } }
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 10.dp, 16.dp, 104.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                item { Count(books) }
                itemsIndexed(books, key = { _, b -> b.id }) { i, b -> Line(b, shelf, stackShape(i, books.size), Modifier.animateItem()) { onBook(b.id) } }
            }
        }
    }
    if (words != null) Column(Modifier.fillMaxSize()) {
        SearchBar(words.orEmpty(), "Search your books", { words = it }) { words = null }
        content(Modifier)
    } else PageScaffold(
        "Library", null,
        actions = {
            IconButton({ words = "" }) { Icon(Icons.Rounded.Search, "Search") }
            IconButton({ model.prefs { copy(grid = !grid) } }) { Icon(if (shelf.prefs.grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView, if (shelf.prefs.grid) "Show as a list" else "Show as a grid") }
            Box {
                IconButton({ sorting = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort") }
                DropdownMenu(sorting, { sorting = false }, shape = corner(20.dp)) {
                    for (s in ShelfSort.entries) DropdownMenuItem({ Text(s.label) }, { model.prefs { copy(sort = s) }; sorting = false }, trailingIcon = if (s == shelf.prefs.sort) ({ Icon(Icons.Rounded.Check, "Chosen") }) else null)
                }
            }
        },
        floating = { MediumFloatingActionButton(onAdd, shape = corner(24.dp)) { Icon(Icons.Rounded.Add, "Add a book", Modifier.size(28.dp)) } },
        content = content,
    )
}

@Composable
private fun Count(books: List<Book>) {
    val length = books.sumOf { it.length }
    Text(listOfNotNull(if (books.size == 1) "1 book" else "${books.size} books", span(length).takeIf { length > 0 }).joinToString(", "), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
}

@Composable
private fun Tile(book: Book, shelf: Shelf, modifier: Modifier, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val part = shelf.of(book).part(book)
    Surface(onClick, modifier.pressScale(press), shape = corner(28.dp), color = Color.Transparent, interactionSource = press) {
        Column {
            Box {
                Cover(book.cover, book.title, book.author, Modifier.fillMaxWidth(), corner(28.dp))
                if (part == 1f || book.onDevice && book.tracks.any { it.file != null }) Surface(Modifier.align(Alignment.TopEnd).padding(8.dp), shape = corner(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Icon(if (part == 1f) Icons.Rounded.Check else Icons.Rounded.DownloadDone, if (part == 1f) "Finished" else "Downloaded", Modifier.padding(5.dp).size(18.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            if (part > 0f && part < 1f) LinearWavyProgressIndicator({ part }, Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp), amplitude = { 0f })
            Text(book.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp))
            Text(book.author.ifEmpty { book.origin.label }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
        }
    }
}

@Composable
private fun Line(book: Book, shelf: Shelf, shape: Shape, modifier: Modifier, onClick: () -> Unit) {
    val p = shelf.of(book)
    Surface(onClick, modifier.fillMaxWidth(), shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(book.cover, book.title, book.author, Modifier.size(64.dp), corner(18.dp))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val left = if (p.started && book.length > 0) "${span(book.length - book.elapsed(p.spot))} left" else if (p.finished) "Finished" else span(book.length).takeIf { book.length > 0 }
                Text(listOfNotNull(book.author.ifEmpty { null }, left).joinToString(" \u00B7 ").ifEmpty { book.origin.label }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val part = p.part(book)
                if (part > 0f && part < 1f) LinearWavyProgressIndicator({ part }, Modifier.fillMaxWidth().padding(top = 8.dp), amplitude = { 0f })
            }
        }
    }
}
