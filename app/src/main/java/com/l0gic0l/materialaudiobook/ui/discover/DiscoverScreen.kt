package com.l0gic0l.materialaudiobook.ui.discover

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Source
import com.l0gic0l.materialaudiobook.source.Genre
import com.l0gic0l.materialaudiobook.source.Hit
import com.l0gic0l.materialaudiobook.source.Order
import com.l0gic0l.materialaudiobook.source.Place
import com.l0gic0l.materialaudiobook.source.Podcasts
import com.l0gic0l.materialaudiobook.source.Tongue
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.components.Cover
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.components.PageTabs
import com.l0gic0l.materialaudiobook.ui.components.keyboardUp
import com.l0gic0l.materialaudiobook.ui.expressive.Badge
import com.l0gic0l.materialaudiobook.ui.expressive.ShapeBadge
import com.l0gic0l.materialaudiobook.ui.motion.pressScale
import com.l0gic0l.materialaudiobook.ui.span
import com.l0gic0l.materialaudiobook.ui.theme.corner
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** LibriVox, YouTube, Project Gutenberg and podcasts to search and browse, and the servers the person added. */
@Composable
fun DiscoverScreen(model: AppModel, onBook: (String) -> Unit, onSource: (String) -> Unit, onAdd: () -> Unit) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val wish = model.finds.wish
    val places = remember(shelf.prefs.hidden) { Place.entries.filter { it.name !in shelf.prefs.hidden }.ifEmpty { listOf(Place.LIBRIVOX) } }
    val pager = rememberPagerState(places.indexOf(model.place).coerceAtLeast(0)) { places.size }
    val scope = rememberCoroutineScope()
    var tongues by remember { mutableStateOf(false) }
    LaunchedEffect(places) { model.turnTo(model.place.takeIf { it in places } ?: places[0]) }
    // A page searches once it has come to rest, and not while the finger passes over it.
    LaunchedEffect(pager, places) { snapshotFlow { pager.settledPage }.drop(1).collect { i -> places.getOrNull(i)?.let { if (it != model.place) model.turnTo(it) } } }
    LaunchedEffect(model.place, places) { val to = places.indexOf(model.place); if (to >= 0 && pager.settledPage != to && !pager.isScrollInProgress) pager.scrollToPage(to) }
    PageScaffold("Discover", null, actions = {
        if (wish.place == Place.LIBRIVOX || wish.place == Place.YOUTUBE) Box {
            IconButton({ tongues = true }) { Icon(Icons.Rounded.Language, "Language: ${wish.tongue.label}") }
            DropdownMenu(tongues, { tongues = false }, shape = corner(20.dp)) {
                for (t in Tongue.entries) DropdownMenuItem({ Text(t.label) }, { tongues = false; model.search(wish.copy(tongue = t)) }, trailingIcon = if (t == wish.tongue) ({ Icon(Icons.Rounded.Check, "Chosen") }) else null)
            }
        }
        IconButton(onAdd) { Icon(Icons.Rounded.Add, "Add a book") }
    }, typing = keyboardUp, tabs = {
        val tabs: @Composable () -> Unit = { PageTabs(places.map { it.label }, pager.currentPage.coerceIn(places.indices)) { scope.launch { pager.animateScrollToPage(it) } } }
        BoxWithConstraints {
            if (maxWidth < 760.dp) Column { tabs(); SearchField(model, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)) }
            else Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1.5f)) { tabs() }; SearchField(model, Modifier.weight(1f).padding(end = 16.dp, bottom = 4.dp)) }
        }
    }) { inside ->
        Box(inside.fillMaxSize()) {
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { places.getOrNull(it) ?: it }) { i -> PlacePage(model, places.getOrNull(i) ?: return@HorizontalPager, shelf.sources, onBook, onSource) }
            model.picked?.let { PickBar(it.size, model::stopPicking, model::gatherPicked, Modifier.align(Alignment.BottomCenter)) }
        }
    }
}

/** The one search of all places. It stays where it is while the books scroll under it. */
@Composable
private fun SearchField(model: AppModel, modifier: Modifier) {
    val wish = model.finds.wish
    val keyboard = LocalSoftwareKeyboardController.current
    TextField(
        wish.words, { model.search(model.finds.wish.copy(words = it), typing = true) }, modifier, singleLine = true, shape = corner(28.dp), placeholder = { Text("Title, author or subject") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (wish.words.isEmpty()) null else ({ IconButton({ model.search(wish.copy(words = "")) }) { Icon(Icons.Rounded.Close, "Clear") } }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { keyboard?.hide() },
        colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    )
}

/** What the books are sorted by. It looks like the subjects beside it, and opens a menu. */
@Composable
private fun OrderChip(order: Order, onOrder: (Order) -> Unit) = Box {
    var open by remember { mutableStateOf(false) }
    FilterChip(true, { open = true }, { Text(order.label) }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, "Sorted by", Modifier.size(18.dp)) }, trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp)) }, shape = corner(20.dp))
    DropdownMenu(open, { open = false }, shape = corner(20.dp)) {
        for (o in Order.entries) DropdownMenuItem({ Text(o.label) }, { open = false; onOrder(o) }, trailingIcon = if (o == order) ({ Icon(Icons.Rounded.Check, "Chosen") }) else null)
    }
}

/** What one place has: ways to narrow the search, and the books. */
@Composable
private fun PlacePage(model: AppModel, place: Place, sources: List<Source>, onBook: (String) -> Unit, onSource: (String) -> Unit) {
    val finds = model.findsOf(place)
    val wish = finds.wish
    val grid = rememberLazyGridState()
    LaunchedEffect(grid) { snapshotFlow { grid.layoutInfo.let { (it.visibleItemsInfo.lastOrNull()?.index ?: 0) >= it.totalItemsCount - 8 && it.totalItemsCount > 12 } }.collect { if (it && model.findsOf(place).trouble == null) model.searchOn(place) } }
    LazyVerticalGrid(GridCells.Adaptive(156.dp), Modifier.fillMaxSize(), grid, contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, if (model.picked != null) 110.dp else 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (sources.isNotEmpty()) item("sources", span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(sources, key = { it.id }) { s ->
                    Surface({ onSource(s.id) }, shape = corner(24.dp), color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer) {
                        Row(Modifier.padding(start = 10.dp, end = 20.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShapeBadge(Icons.Rounded.Dns, Badge.GEM, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.onTertiary, size = 40.dp)
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(s.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(s.kind.label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
        item("genres", span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // YouTube and Apple sort by what fits best.
                if (place != Place.YOUTUBE && place != Place.PODCASTS) item("order") { OrderChip(wish.order) { model.search(wish.copy(order = it)) } }
                if (place == Place.PODCASTS) items(Podcasts.TOPICS) { t -> val on = t.equals(wish.words.trim(), ignoreCase = true); FilterChip(on, { model.search(wish.copy(words = if (on) "" else t)) }, { Text(t) }, leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null, shape = corner(16.dp)) }
                else if (place != Place.GUTENBERG) items(Genre.entries) { g -> val on = g == wish.genre; FilterChip(on, { model.search(wish.copy(genre = if (on) null else g)) }, { Text(g.label) }, leadingIcon = if (on) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null, shape = if (on) corner(20.dp) else corner(10.dp)) }
            }
        }
        if (wish.place == Place.YOUTUBE) item("free", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(wish.free, { model.search(wish.copy(free = !wish.free)) }, { Text("Creative Commons only") }, leadingIcon = if (wish.free) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null, shape = corner(16.dp))
                FilterChip(model.picked != null, { if (model.picked == null) model.startPicking() else model.stopPicking() }, { Text("Choose parts") }, leadingIcon = if (model.picked != null) ({ Icon(Icons.Rounded.Check, null, Modifier.size(18.dp)) }) else null, shape = corner(16.dp))
                }
                if (wish.words.isBlank()) Text("LibriVox readings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 10.dp))
            }
        }
        if (wish.place == Place.GUTENBERG) item("spoken", span = { GridItemSpan(maxLineSpan) }) { About("Read by a computer voice") }
        items(finds.hits, key = { it.id }) { h -> 
            val picked = model.picked
            HitTile(h, Modifier.animateItem(), number = picked?.let { it.indexOf(h) + 1 }, onHold = if (h.origin == Origin.YOUTUBE) ({ model.pick(h) }) else null) { if (picked != null && h.origin == Origin.YOUTUBE) model.pick(h) else onBook(model.look(h)) }
        }
        item("end", span = { GridItemSpan(maxLineSpan) }) {
            when {
                finds.trouble != null -> Trouble(finds.trouble) { if (finds.page == 0) model.search(wish) else model.searchOn(place) }
                finds.loading -> Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    LoadingIndicator(Modifier.size(64.dp))
                    if (wish.place == Place.YOUTUBE && finds.page == 0) Text("Asking YouTube. The first time takes a little longer.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                }
                finds.hits.isEmpty() -> Text(if (wish.place == Place.LIBRIVOX || wish.place == Place.YOUTUBE) "Nothing found. Try fewer words or another language." else "Nothing found. Try fewer words.", Modifier.fillMaxWidth().padding(28.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                finds.end -> Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) { Icon(Icons.Rounded.AutoStories, null, tint = MaterialTheme.colorScheme.outline) }
            }
        }
    }
}

/** What to do with the videos that were chosen as parts. */
@Composable
private fun PickBar(count: Int, onStop: () -> Unit, onDone: () -> Unit, modifier: Modifier) {
    Surface(modifier.padding(16.dp).fillMaxWidth(), shape = corner(28.dp), color = MaterialTheme.colorScheme.tertiaryContainer, shadowElevation = 6.dp) {
        Row(Modifier.padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onStop) { Icon(Icons.Rounded.Close, "Stop choosing") }
            Text(if (count == 0) "Touch the parts of one book" else "$count chosen", Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.titleSmall)
            Button(onDone, enabled = count > 0) { Text("One book") }
        }
    }
}

@Composable
private fun About(words: String) = Text(words, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Trouble(words: String, onAgain: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(words, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(onAgain, Modifier.padding(top = 14.dp)) { Text("Try again") }
    }
}

@Composable
internal fun HitTile(hit: Hit, modifier: Modifier = Modifier, number: Int? = null, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val chosen = number != null && number > 0
    Surface(modifier.pressScale(press).clip(corner(28.dp)).combinedClickable(press, LocalIndication.current, onLongClickLabel = if (onHold != null) "Choose as a part" else null, onLongClick = onHold, onClick = onClick).semantics { if (number != null) selected = chosen }, shape = corner(28.dp), color = if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent) {
        Column {
            Box {
                Cover(hit.cover, hit.title, hit.author, Modifier.fillMaxWidth(), corner(28.dp))
                if (number != null) Surface(Modifier.align(Alignment.TopEnd).padding(10.dp).size(34.dp), shape = corner(17.dp), color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)) { Box(contentAlignment = Alignment.Center) { if (chosen) Text("$number", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold) } }
            }
            Text(hit.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp))
            Text(listOfNotNull(hit.author.ifEmpty { null }, span((hit.seconds * 1000).toLong()).takeIf { hit.seconds > 0 }, "${hit.parts} ${if (hit.origin == Origin.FEED) "episodes" else "parts"}".takeIf { hit.parts > 1 }).joinToString(" \u00B7 "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp))
        }
    }
}
