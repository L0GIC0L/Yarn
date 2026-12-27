package com.l0gic0l.materialaudiobook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.source.Series
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.expressive.ReorderList
import com.l0gic0l.materialaudiobook.ui.expressive.STACK
import com.l0gic0l.materialaudiobook.ui.theme.corner

/** Puts [books] into a series, and all of that series in order. [onDone] is called when something was saved. */
@Composable
fun SeriesSheet(model: AppModel, books: List<Book>, onDone: () -> Unit = {}, onClose: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onClose, sheetState = state) { SeriesPage(model, books) { onDone(); onClose() } }
}

/** The books in the order they had or were chosen in, those with a number first. */
internal fun together(there: List<Book>, new: List<Book>): List<Book> = (there + new).distinctBy { it.id }.let { all ->
    val numbers = all.associate { it.id to (it.number ?: Series.of(it.title)?.number) }
    all.sortedBy { numbers[it.id] ?: Double.MAX_VALUE }
}

/** The numbers of a series in the order of [books]. They stay when they fit it, as somebody may own only the third and the fifth. */
internal fun numbered(books: List<Book>): Map<String, Double?> {
    val known = books.map { it.number ?: Series.of(it.title)?.number }
    val fits = known.none { it == null } && known.zipWithNext().all { (a, b) -> a!! < b!! }
    return books.mapIndexed { i, b -> b.id to if (fits) known[i] else i + 1.0 }.toMap()
}

@Composable
internal fun SeriesPage(model: AppModel, books: List<Book>, onDone: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shelf = model.library.now
    var name by rememberSaveable { mutableStateOf(books.firstOrNull { it.series.isNotEmpty() }?.series ?: books.firstNotNullOfOrNull { Series.of(it.title)?.name }.orEmpty()) }
    val key = name.trim()
    var order by remember(key.lowercase()) { mutableStateOf(together(shelf.series(key), books)) }
    val numbers = numbered(order)
    val list = rememberLazyListState()
    val high = with(LocalDensity.current) { 20.dp + 44.sp.toDp() }
    Column(Modifier.padding(horizontal = 20.dp).imePadding()) {
        Text("Series", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
        LazyColumn(Modifier.weight(1f, fill = false), list, contentPadding = PaddingValues(vertical = 14.dp)) {
            item("name") {
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Name") }, placeholder = { Text("The Lord of the Rings") }, shape = corner(20.dp))
                    val known = shelf.seriesNames.filter { !it.equals(key, ignoreCase = true) }
                    if (known.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (s in known.take(12)) FilterChip(false, { name = s }, { Text(s) }, shape = corner(10.dp)) }
                    if (order.size > 1) Text("Drag the handles to change the order.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
            item(STACK) {
                ReorderList(order, { it.id }, { it.title }, { order = it }, color = scheme.secondaryContainer, high = high, list = list) { b ->
                    Text(Series.written(numbers[b.id]), Modifier.padding(start = 16.dp).widthIn(min = 22.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = scheme.primary)
                    Text(b.title, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(Modifier.padding(top = 8.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (books.any { it.series.isNotEmpty() }) OutlinedButton({ model.library.series("", books.associate { it.id to null }); onDone() }, modifier = Modifier.weight(1f).height(60.dp), shapes = ButtonDefaults.shapes()) { Text("Take out") }
            Button({ model.library.series(key, numbers); onDone() }, modifier = Modifier.weight(1f).height(60.dp), enabled = key.isNotEmpty(), shapes = ButtonDefaults.shapes()) { Text("Save", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        }
    }
}

/** Which categories [books] are in, and a new one. One that only some are in is left as it is until it is touched. */
@Composable
fun CategoriesDialog(model: AppModel, books: List<Book>, onDone: () -> Unit = {}, onClose: () -> Unit) {
    val all = model.library.now.categories
    var on by rememberSaveable { mutableStateOf(all.filter { c -> books.all { c in it.shelves } }) }
    var off by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var new by rememberSaveable { mutableStateOf("") }
    AlertDialog(onClose, {
        TextButton({
            val add = (on + new.trim()).filter { it.isNotEmpty() }
            for (b in books) model.library.change(b.id) { copy(shelves = (shelves - off.toSet() + add).distinct()) }
            onDone()
            onClose()
        }) { Text("Save") }
    }, dismissButton = { TextButton(onClose) { Text("Cancel") } }, title = { Text("Categories") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in all) FilterChip(c in on, { if (c in on) { on = on - c; off = off + c } else { on = on + c; off = off - c } }, { Text(c) }, shape = if (c in on) corner(20.dp) else corner(10.dp))
            }
            OutlinedTextField(new, { new = it }, label = { Text("New category") }, singleLine = true, shape = corner(16.dp))
        }
    })
}
