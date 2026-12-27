package com.l0gic0l.materialaudiobook.ui.library

import android.content.ClipboardManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.l0gic0l.materialaudiobook.data.PickFolder
import com.l0gic0l.materialaudiobook.data.SourceKind
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.expressive.Badge
import com.l0gic0l.materialaudiobook.ui.expressive.ConnectedChoice
import com.l0gic0l.materialaudiobook.ui.expressive.ShapeBadge
import com.l0gic0l.materialaudiobook.ui.expressive.stackShape
import com.l0gic0l.materialaudiobook.ui.theme.corner

/** The ways to bring in books: an address, files, a folder, or a whole server. [onBook] opens what was added. */
@Composable
fun AddSheet(model: AppModel, link: String, serving: Boolean, onClose: () -> Unit, onBook: (String) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet({ if (model.busy == null) onClose() }, sheetState = state) { AddPage(model, link, onClose, onBook, serving) }
}

@Composable
internal fun AddPage(model: AppModel, link: String, onClose: () -> Unit, onBook: (String) -> Unit, serving: Boolean = false) {
    var address by rememberSaveable { mutableStateOf(link) }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var server by rememberSaveable { mutableStateOf(serving) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) model.addFiles(it, onBook) }
    val folder = rememberLauncherForActivityResult(PickFolder()) { if (it != null) { model.addFolder(it); onClose() } }
    AnimatedContent(server, Modifier.verticalScroll(rememberScrollState()).imePadding(), label = "add") { connecting ->
        if (connecting) ServerForm(model, { server = false }, onClose)
        else Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 28.dp)) {
            Text("Add a book", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
            AddressField(address, { address = it; model.locked = null }, "Web address", Modifier.padding(top = 16.dp), enabled = model.busy == null) { if (address.isNotBlank()) model.addLink(address, onAdded = onBook) }
            Text(
                "An audio file or a folder on your own server, a page about a book, a podcast feed, a playlist, an Internet Archive item, or a YouTube video you may download. Where there is no audio, the book gets its title, author and cover, and you add the files.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 14.dp),
            )
            val locked = model.locked != null
            if (locked) Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("This server wants a name and a password. $SAFE", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 4.dp))
                OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), enabled = model.busy == null, singleLine = true, label = { Text("Name") }, shape = corner(20.dp))
                Secret(password, { password = it }, "Password", model.busy == null)
            }
            WorkButton(model, if (locked) "Sign in and add" else "Add this address", address.isNotBlank() && (!locked || user.isNotBlank())) { if (locked) model.addLink(address, user.trim(), password, onBook) else model.addLink(address, onAdded = onBook) }
            Column(Modifier.padding(top = 22.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Way("Files on this phone", "MP3, M4B and others, as one book", Icons.Rounded.AudioFile, Badge.CLOVER, 0) { files.launch(arrayOf("audio/*", "application/ogg", "video/mp4")) }
                Way("A folder", "Every folder with audio in it becomes a book", Icons.Rounded.FolderOpen, Badge.PUFFY, 1) { folder.launch(null) }
                Way("A server", "Audiobookshelf, Jellyfin, WebDAV, a web folder or an OPDS catalog", Icons.Rounded.Dns, Badge.GEM, 2) { server = true }
            }
        }
    }
}

/** A field for an address, with a button that pastes. */
@Composable
internal fun AddressField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onDone: () -> Unit = {}) {
    val context = LocalContext.current
    OutlinedTextField(
        value, onChange, modifier.fillMaxWidth(), enabled = enabled, singleLine = true, label = { Text(label) }, shape = corner(20.dp), leadingIcon = { Icon(Icons.Rounded.Link, null) },
        trailingIcon = {
            if (value.isEmpty()) IconButton({ context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()?.let(onChange) }) { Icon(Icons.Rounded.ContentPaste, "Paste") }
            else IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Clear") }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false), keyboardActions = KeyboardActions { onDone() },
    )
}

/** Starts something that takes a while, and then says what is going on. */
@Composable
internal fun WorkButton(model: AppModel, words: String, enabled: Boolean, onClick: () -> Unit) {
    val busy = model.busy
    if (busy == null) Button(onClick, modifier = Modifier.fillMaxWidth().height(56.dp), enabled = enabled, shapes = ButtonDefaults.shapes()) { Text(words, style = MaterialTheme.typography.titleMedium) }
    else Surface(Modifier.fillMaxWidth(), shape = corner(28.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            LoadingIndicator(Modifier.size(40.dp))
            Text(busy, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 10.dp))
            TextButton({ model.stopWork() }) { Text("Cancel") }
        }
    }
}

@Composable
private fun Way(title: String, about: String, icon: ImageVector, badge: Badge, index: Int, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick, Modifier.fillMaxWidth(), shape = stackShape(index, 3), color = scheme.surfaceContainerHighest) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(icon, badge, scheme.primaryContainer, scheme.onPrimaryContainer)
            Column(Modifier.padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(about, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ServerForm(model: AppModel, onBack: () -> Unit, onDone: () -> Unit) {
    var kind by rememberSaveable { mutableStateOf(SourceKind.SHELF) }
    var address by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Connect a server", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.semantics { heading() })
        ConnectedChoice(SourceKind.entries.map { it.label }, kind.ordinal, perRow = 2) { kind = SourceKind.entries[it] }
        AddressField(address, { address = it }, when (kind) {
            SourceKind.SHELF -> "Address, such as 192.168.1.20:13378"
            SourceKind.JELLYFIN -> "Address, such as 192.168.1.20:8096"
            SourceKind.FOLDER -> "Address of the folder"
            SourceKind.OPDS -> "Address of the catalog"
        }, enabled = model.busy == null)
        OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), enabled = model.busy == null, singleLine = true, label = { Text(if (kind == SourceKind.JELLYFIN || kind == SourceKind.SHELF) "Name" else "Name, if it asks for one") }, shape = corner(20.dp))
        val keyed = kind == SourceKind.SHELF && user.isBlank()
        if (keyed || kind == SourceKind.JELLYFIN || user.isNotBlank()) Secret(key, { key = it }, if (keyed) "Password, or an API key without a name" else "Password", model.busy == null)
        Text(
            when (kind) {
                SourceKind.SHELF -> "Your books, and your place in them on every device. The password is used once to sign in and is not kept. "
                SourceKind.JELLYFIN -> "Needs Jellyfin 10.10 or later, and a library of the type Books. The password is used once to sign in and is not kept. "
                SourceKind.FOLDER -> "WebDAV, such as Nextcloud, or any web server that lists its files. "
                SourceKind.OPDS -> "Catalogs of libraries and publishers. Only audiobooks are shown. "
            } + SAFE,
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
        )
        val ready = address.isNotBlank() && when (kind) { SourceKind.SHELF -> key.isNotBlank(); SourceKind.JELLYFIN -> user.isNotBlank(); else -> true }
        WorkButton(model, "Connect", ready) { model.addSource(kind, address, user, if (keyed || user.isNotBlank()) key else "") { model.tell("Connected. It is on the Discover page."); onDone() } }
        TextButton(onBack, enabled = model.busy == null) { Text("Back") }
    }
}

private const val SAFE = "What you enter is stored encrypted on this phone and goes to that server only."

@Composable
private fun Secret(value: String, onChange: (String) -> Unit, label: String, enabled: Boolean) =
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), enabled = enabled, singleLine = true, label = { Text(label) }, shape = corner(20.dp), visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done))
