package com.l0gic0l.materialaudiobook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.l0gic0l.materialaudiobook.source.Hit
import com.l0gic0l.materialaudiobook.source.Parts
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.Gather
import com.l0gic0l.materialaudiobook.ui.clock
import com.l0gic0l.materialaudiobook.ui.expressive.ReorderList
import com.l0gic0l.materialaudiobook.ui.expressive.STACK
import com.l0gic0l.materialaudiobook.ui.expressive.stackShape
import com.l0gic0l.materialaudiobook.ui.theme.corner

/** Several videos on their way to be one book, for the person to check, sort and name. [onBook] opens it. */
@Composable
fun PartsSheet(model: AppModel, onBook: (String) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(model::closeGather, sheetState = state) { model.gather?.let { PartsPage(model, it, onBook) } }
}

@Composable
internal fun PartsPage(model: AppModel, g: Gather, onBook: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val list = rememberLazyListState()
    val taken = g.taken
    val others = g.others
    var words by rememberSaveable(g.from, g.book) { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    // Two lines of a title and one below them, also in a large font.
    val high = with(LocalDensity.current) { 20.dp + 60.sp.toDp() }
    Column(Modifier.padding(horizontal = 20.dp).imePadding()) {
        Text(if (taken.size == 1) "One book of 1 part" else "One book of ${taken.size} parts", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
        LazyColumn(Modifier.weight(1f, fill = false), list, contentPadding = PaddingValues(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            item("names") {
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(g.title, { model.changeGather { copy(title = it) } }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Title") }, shape = corner(20.dp))
                    OutlinedTextField(g.author, { model.changeGather { copy(author = it) } }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Author") }, shape = corner(20.dp))
                    val missing = Parts.missing(g.parts)
                    if (missing.isNotEmpty()) Text("Not found: ${missing.joinToString()}", style = MaterialTheme.typography.bodyMedium, color = scheme.error, modifier = Modifier.padding(horizontal = 4.dp))
                    if (taken.size > 1) Text("Drag the handles to change the order.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
            item(STACK) {
                ReorderList(taken, { it.id }, { it.title }, { new -> model.changeGather { with(new) } }, color = scheme.secondaryContainer, high = high, list = list) { h ->
                    Text("${taken.indexOf(h) + 1}", Modifier.padding(start = 16.dp).widthIn(min = 22.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = scheme.primary)
                    Words(h, null, Modifier.weight(1f).padding(horizontal = 10.dp))
                    if (taken.size > 1) IconButton({ model.dropPart(h) }) { Icon(Icons.Rounded.Close, "Leave out: ${h.title}") }
                }
            }
            if (g.videos) item("more") {
                Column(Modifier.padding(top = 20.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("More videos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.semantics { heading() })
                    fun look() { keyboard?.hide(); model.findMore(words) }
                    OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search YouTube") }, shape = corner(28.dp), trailingIcon = { IconButton(::look, enabled = words.isNotBlank()) { Icon(Icons.Rounded.Search, "Search") } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { look() })
                    when {
                        g.searching -> Row(verticalAlignment = Alignment.CenterVertically) { LoadingIndicator(Modifier.size(40.dp)); Text("Looking for other parts on YouTube", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium) }
                        g.trouble != null -> Text(g.trouble, style = MaterialTheme.typography.bodyMedium, color = scheme.error)
                        others.isNotEmpty() -> Text("Touch those that belong to the book.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                        else -> Text("To add a part, search for its title.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                }
            } else if (others.isNotEmpty()) item("out") { Text("Left out", Modifier.padding(top = 20.dp, bottom = 10.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            itemsIndexed(others, key = { _, h -> h.id }) { i, h ->
                Surface({ model.takePart(h) }, Modifier.fillMaxWidth().animateItem(), shape = stackShape(i, others.size), color = scheme.surfaceContainerHighest) {
                    Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Words(h, h.author.takeIf { it.isNotEmpty() && g.videos }, Modifier.weight(1f).padding(end = 10.dp))
                        Icon(Icons.Rounded.Add, "Add as a part", tint = scheme.primary)
                    }
                }
            }
        }
        Button({ model.finishGather()?.let(onBook) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp).height(60.dp), enabled = taken.isNotEmpty(), shapes = ButtonDefaults.shapes()) { Text(if (g.book == null) "Add to the library" else "Save", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun Words(hit: Hit, by: String?, modifier: Modifier) = Column(modifier) {
    Text(hit.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
    val more = listOfNotNull(clock((hit.seconds * 1000).toLong()).takeIf { hit.seconds > 0 }, by).joinToString(" \u00B7 ")
    if (more.isNotEmpty()) Text(more, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
