package com.l0gic0l.materialaudiobook.ui.settings

import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.l0gic0l.materialaudiobook.work.Writing
import androidx.compose.runtime.produceState
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.PickFolder
import com.l0gic0l.materialaudiobook.data.UiPrefs
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.components.PageColumn
import com.l0gic0l.materialaudiobook.ui.components.PageColumns
import com.l0gic0l.materialaudiobook.ui.components.PageScaffold
import com.l0gic0l.materialaudiobook.ui.components.SearchBar
import com.l0gic0l.materialaudiobook.ui.components.SearchPill
import com.l0gic0l.materialaudiobook.ui.expressive.Badge
import com.l0gic0l.materialaudiobook.ui.expressive.SectionTitle
import com.l0gic0l.materialaudiobook.ui.expressive.ShapeBadge
import com.l0gic0l.materialaudiobook.ui.expressive.Stack
import com.l0gic0l.materialaudiobook.ui.expressive.arriving
import com.l0gic0l.materialaudiobook.ui.expressive.pressedStackShape
import com.l0gic0l.materialaudiobook.ui.theme.tint

/** The page that lies beside the list until another one is chosen. */
const val SETTINGS_FIRST = "playing"

/** The pages of Settings, and a search through every setting. [chosen] is the one that lies beside the list. */
@Composable
fun SettingsScreen(model: AppModel, chosen: String?, visible: Boolean, onServer: () -> Unit, onOpen: (String) -> Unit) {
    // Null while the search is closed.
    var words by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(visible && words != null) { words = null }
    val pages = rememberPages(model, onServer)
    if (words != null) Column(Modifier.fillMaxSize()) {
        SearchBar(words.orEmpty(), "Search settings", { words = it }) { words = null }
        Found(pages, words.orEmpty())
    } else PageScaffold("Settings", null) { inside ->
        PageColumn(inside) {
            SearchPill("Search settings", { words = "" }, Modifier.fillMaxWidth())
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                pages.forEachIndexed { i, page -> PageRow(page, i, pages.size, page.id == chosen, Modifier.arriving(i)) { onOpen(page.id) } }
            }
        }
    }
}

/** One page of Settings. */
@Composable
fun SettingsPageScreen(model: AppModel, id: String, onServer: () -> Unit, onBack: (() -> Unit)?) {
    val page = rememberPages(model, onServer).firstOrNull { it.id == id } ?: return
    PageScaffold(page.title, onBack) { inside ->
        CompositionLocalProvider(LocalPageTint provides tint(page.turn)) {
            // Two columns where they fit, each with about half of the rows.
            val all = page.groups.sumOf { it.rows.size }
            val half = page.groups.runningFold(0) { n, g -> n + g.rows.size }.drop(1).indexOfFirst { it * 2 >= all } + 1
            if (page.groups.size < 2) PageColumn(inside) { Groups(page.groups) }
            else PageColumns(inside, { Groups(page.groups.take(half.coerceAtMost(page.groups.size - 1))) }, { Groups(page.groups.drop(half.coerceAtMost(page.groups.size - 1))) })
        }
    }
}

@Composable
private fun Groups(groups: List<SettingGroup>) = groups.forEachIndexed { i, g ->
    Column(Modifier.arriving(i), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (g.title != null) SectionTitle(g.title)
        SettingStack(g.rows)
    }
}

@Composable
private fun SettingStack(rows: List<SettingRow>) = Stack(rows) { row, shape -> Surface(Modifier.fillMaxWidth(), shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) { row.content() } }

/** A page in the list. Its badge changes shape while it is pressed. */
@Composable
private fun PageRow(page: SettingPage, index: Int, count: Int, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val colors = tint(page.turn)
    Surface(onClick, modifier.fillMaxWidth().semantics { if (chosen) selected = true }, shape = pressedStackShape(index, count, pressed || chosen), color = if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer, interactionSource = press) {
        Row(Modifier.heightIn(min = 80.dp).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(page.icon, BADGES[index % BADGES.size], colors.strong, colors.onStrong, size = 52.dp, active = pressed || chosen)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(page.title, style = MaterialTheme.typography.titleLarge)
                Text(page.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val BADGES = listOf(Badge.COOKIE, Badge.FLOWER, Badge.PUFFY, Badge.CLOVER, Badge.SUNNY, Badge.GEM)

/** Every setting that has all the words, ready to change on the spot. */
@Composable
private fun Found(pages: List<SettingPage>, words: String) {
    val found = findSettings(pages, words)
    if (words.isNotBlank() && found.isEmpty()) Text("Nothing matches \u201C${words.trim()}\u201D", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(32.dp))
    else Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(found, key = { it.first.id }) { (page, rows) ->
                CompositionLocalProvider(LocalPageTint provides tint(page.turn)) {
                    Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(8.dp)) { SectionTitle(page.title); SettingStack(rows) }
                }
            }
        }
    }
}

internal fun findSettings(pages: List<SettingPage>, words: String): List<Pair<SettingPage, List<SettingRow>>> {
    val asked = words.trim().lowercase().split(' ').filter { it.isNotEmpty() }
    if (asked.isEmpty()) return emptyList()
    return pages.map { page ->
        page to page.groups.flatMap { g -> g.rows.filter { row ->
            // American and British spellings of color both find it.
            val text = "${row.title} ${row.words} ${g.title.orEmpty()} ${page.title}".lowercase().let { "$it ${it.replace("color", "colour")}" }
            asked.all { it in text }
        } }
    }.filter { it.second.isNotEmpty() }
}

/** The pages as things are now, with the file pickers and dialogs their rows need. */
@Composable
private fun rememberPages(model: AppModel, onServer: () -> Unit): List<SettingPage> {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var resetting by rememberSaveable { mutableStateOf(false) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { if (it != null) model.export(it) }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model.import(it) }
    val backups = rememberLauncherForActivityResult(PickFolder()) { if (it != null) model.backupTo(it) }
    val log = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { if (it != null) model.exportLog(it) }
    val folder = rememberLauncherForActivityResult(PickFolder()) { if (it != null) model.downloadTo(it) }
    if (resetting) AlertDialog({ resetting = false }, { TextButton({ resetting = false; model.resetPrefs() }) { Text("Reset") } }, dismissButton = { TextButton({ resetting = false }) { Text("Cancel") } }, title = { Text("Reset settings?") }, text = { Text("Your books, places, servers and folders stay.") })
    val there by model.app.voices.there.collectAsStateWithLifecycle()
    val getting by model.app.voices.getting.collectAsStateWithLifecycle()
    val writing by model.app.writing.state.collectAsStateWithLifecycle()
    val count by produceState(0 to 0, shelf.books, writing.keys) {
        value = withContext(Dispatchers.IO) { val scribe = model.app.scribe; shelf.books.filter { scribe.tracksOf(it, false).isNotEmpty() }.let { all -> all.size to all.count(scribe::done) } }
    }
    return settingsPages(shelf, model, ears = Ears(there, getting, writing[Writing.ALL], count.first, count.second), act = SettingsActions(
        save = { save.launch("material-audiobook.json") },
        // Some file managers do not know that a backup is JSON.
        load = { load.launch(arrayOf("application/json", "application/zip", "application/octet-stream", "text/plain")) },
        backups = { backups.launch(null) }, log = { log.launch("material-audiobook-log.txt") }, folder = { folder.launch(null) }, server = onServer, reset = { resetting = true },
        browse = { url -> runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }.onFailure { model.tell("No app can open $url") } },
    ))
}

/** The defaults, but for what says where things of the person are. */
internal fun UiPrefs.reset() = UiPrefs(folder = folder, backupTo = backupTo, backupDays = backupDays, backupLog = backupLog, backedUp = backedUp, backupTrouble = backupTrouble)
