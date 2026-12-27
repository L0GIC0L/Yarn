package com.l0gic0l.materialaudiobook.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.source.Leaf
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.theme.corner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A server or a catalog, page by page. */
@Composable
fun SourceScreen(model: AppModel, id: String, onBook: (String) -> Unit, onBack: () -> Unit) {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val source = shelf.sources.firstOrNull { it.id == id } ?: return
    // The pages that lead to the open one, which comes last. The first page has no path.
    var path by rememberSaveable { mutableStateOf(listOf<String>()) }
    var leaf by remember { mutableStateOf<Leaf?>(null) }
    var trouble by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var more by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var words by rememberSaveable { mutableStateOf("") }
    // Where a search looks. It stays while its answers load.
    var library by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(path, tries, words) {
        leaf = null
        trouble = null
        val searching = library != null && words.isNotBlank()
        if (searching) delay(450)
        model.open(source, if (searching) "$library?q=${words.trim()}" else path.lastOrNull()).fold({ leaf = it; library = it.search }, { trouble = it.message })
    }
    BackHandler(path.isNotEmpty()) { path = path.dropLast(1) }
    PageScaffold(leaf?.title ?: source.name, { if (path.isEmpty()) onBack() else path = path.dropLast(1) }, subtitle = source.kind.label, actions = {
        IconButton({ onBack(); model.library.removeSource(source.id); model.tell("Removed ${source.name}", "Undo") { model.library.addSource(source) } }) { Icon(Icons.Rounded.LinkOff, "Remove this server") }
    }) { inside ->
        val l = leaf
        Column(inside.fillMaxSize()) {
            if (library != null) OutlinedTextField(
                words, { words = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), singleLine = true, shape = corner(28.dp), placeholder = { Text("Title or author") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (words.isNotEmpty()) IconButton({ words = "" }) { Icon(Icons.Rounded.Close, "Clear") } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
            if (l == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { trouble?.let { Trouble(it) { tries++ } } ?: LoadingIndicator(Modifier.size(72.dp)) }
            else LazyVerticalGrid(GridCells.Adaptive(156.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(l.doors, span = { GridItemSpan(maxLineSpan) }) { d ->
                    Surface({ path = path + d.path }, Modifier.fillMaxWidth(), shape = corner(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                            Text(d.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (d.about.isNotEmpty()) Text(d.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                items(l.books) { h -> HitTile(h) { onBook(model.look(h, source)) } }
                if (l.doors.isEmpty() && l.books.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("No audiobooks here.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (l.next != null) item(span = { GridItemSpan(maxLineSpan) }) {
                    FilledTonalButton({ more = true; scope.launch { model.open(source, l.next).fold({ n -> leaf = l.copy(doors = l.doors + n.doors, books = (l.books + n.books).distinctBy { it.id }, next = n.next) }, { model.tell(it.message ?: "That did not work.") }); more = false } }, enabled = !more) { Text(if (more) "Loading" else "Show more") }
                }
            }
        }
    }
}
