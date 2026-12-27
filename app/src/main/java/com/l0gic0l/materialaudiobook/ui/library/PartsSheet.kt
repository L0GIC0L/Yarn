package com.l0gic0l.materialaudiobook.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialaudiobook.source.Parts
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.Gather
import com.l0gic0l.materialaudiobook.ui.clock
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
    val count = g.parts.count { it.on }
    Column(Modifier.padding(horizontal = 20.dp).imePadding()) {
        Text("One book of $count parts", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            item("names") {
                Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(g.title, { model.changeGather { copy(title = it) } }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Title") }, shape = corner(20.dp))
                    OutlinedTextField(g.author, { model.changeGather { copy(author = it) } }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Author") }, shape = corner(20.dp))
                    val missing = Parts.missing(g.parts)
                    if (missing.isNotEmpty()) Text("Not found: ${missing.joinToString()}", style = MaterialTheme.typography.bodyMedium, color = scheme.error, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
            itemsIndexed(g.parts, key = { _, p -> p.hit.id }) { i, p ->
                fun take() = model.changeGather { copy(parts = parts.map { if (it.hit.id == p.hit.id) it.copy(on = !it.on) else it }) }
                Surface(::take, Modifier.fillMaxWidth().animateItem(), shape = stackShape(i, g.parts.size), color = if (p.on) scheme.secondaryContainer else scheme.surfaceContainerHighest) {
                    Row(Modifier.padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(p.on, { take() })
                        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                            Text(p.hit.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (p.hit.seconds > 0) Text(clock((p.hit.seconds * 1000).toLong()), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                        }
                        IconButton({ model.movePart(i, -1) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Move up: ${p.hit.title}") }
                        IconButton({ model.movePart(i, 1) }, enabled = i < g.parts.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "Move down: ${p.hit.title}") }
                    }
                }
            }
        }
        Button({ model.finishGather()?.let(onBook) }, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp).height(60.dp), enabled = count > 0, shapes = ButtonDefaults.shapes()) { Text("Add to the library", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
    }
}
