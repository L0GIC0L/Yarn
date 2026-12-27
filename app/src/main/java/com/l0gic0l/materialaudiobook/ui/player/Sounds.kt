package com.l0gic0l.materialaudiobook.ui.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BlurCircular
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Roofing
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.Water
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Noise
import com.l0gic0l.materialaudiobook.data.Song
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.clock
import com.l0gic0l.materialaudiobook.ui.expressive.ConnectedChoice
import com.l0gic0l.materialaudiobook.ui.expressive.blockShape
import com.l0gic0l.materialaudiobook.ui.expressive.stackShape
import com.l0gic0l.materialaudiobook.ui.motion.rememberTick
import com.l0gic0l.materialaudiobook.ui.theme.corner
import kotlin.math.roundToInt

/** What is heard beside the book: noise, music, or both. While nothing plays, a touch lets it be heard for a moment. */
@Composable
internal fun Sounds(model: AppModel) {
    val prefs = model.shelf.collectAsStateWithLifecycle().value.prefs
    var page by rememberSaveable { mutableIntStateOf(if (prefs.musicOn && prefs.noise == Noise.NONE) 1 else 0) }
    val tick = rememberTick()
    Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ConnectedChoice(listOf("Noise", "Music"), page, icons = listOf(Icons.Rounded.Grain, Icons.Rounded.MusicNote)) { tick(); page = it }
        if (page == 0) {
            Tiles(prefs.noise) { n -> tick(); model.prefs { copy(noise = n) }; model.player.ambience.choose(n, prefs.noiseLevel); model.player.ambience.trial() }
            Loudness("Noise volume", prefs.noiseLevel, prefs.noise != Noise.NONE, { model.player.ambience.choose(prefs.noise, it) }) { model.prefs { copy(noiseLevel = it) }; model.player.ambience.trial() }
        } else Music(model)
    }
}

@Composable
private fun Tiles(now: Noise, onPick: (Noise) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val rows = Noise.entries.chunked(3)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        rows.forEachIndexed { y, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEachIndexed { x, n ->
                    val on = n == now
                    Surface({ onPick(n) }, Modifier.weight(1f).semantics { selected = on }, shape = if (on) corner(28.dp) else blockShape(y, rows.size, x, row.size), color = if (on) scheme.primary else scheme.surfaceContainerHighest, contentColor = if (on) scheme.onPrimary else scheme.onSurface) {
                        Column(Modifier.padding(horizontal = 4.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(n.icon, null)
                            Text(n.label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

/** [onMove] hears of every step while the finger moves, [onSet] of where it let go. */
@Composable
private fun Loudness(says: String, level: Int, enabled: Boolean, onMove: (Int) -> Unit, onSet: (Int) -> Unit) {
    var at by remember(level) { mutableFloatStateOf(level.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(at, { at = it; onMove(it.roundToInt()) }, Modifier.weight(1f).padding(start = 14.dp).semantics { contentDescription = says }, enabled = enabled, onValueChangeFinished = { onSet(at.roundToInt()) }, valueRange = 2f..100f)
    }
}

@Composable
private fun Music(model: AppModel) {
    val prefs = model.shelf.collectAsStateWithLifecycle().value.prefs
    val now by model.player.band.now.collectAsStateWithLifecycle()
    val finds = model.songs
    val scheme = MaterialTheme.colorScheme
    val tick = rememberTick()
    var words by rememberSaveable { mutableStateOf("") }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) model.addMusicFiles(it) }
    val some = prefs.music.isNotEmpty()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            words, { words = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text("YouTube or link", maxLines = 1) }, shape = corner(28.dp), leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = if (words.isEmpty() && finds.hits.isEmpty()) null else ({ IconButton({ words = ""; model.findMusic("") }) { Icon(Icons.Rounded.Close, "Clear") } }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { model.findMusic(words); defaultKeyboardAction(ImeAction.Done) },
        )
        FilledTonalIconButton({ files.launch(arrayOf("audio/*", "application/ogg")) }, Modifier.size(52.dp)) { Icon(Icons.Rounded.AudioFile, "Files on this phone") }
    }
    if (finds.loading) LoadingIndicator(Modifier.fillMaxWidth().size(56.dp))
    finds.trouble?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = scheme.error) }
    if (finds.hits.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        finds.hits.forEachIndexed { i, h ->
            val have = prefs.music.any { it.url == h.link }
            SongRow(h.title, h.author, i, finds.hits.size, false, { tick(); if (have) model.prefs { copy(music = music.filter { it.url != h.link }) } else model.addMusic(listOf(Song(h.title, h.author, h.link))) }, clock((h.seconds * 1000).toLong())) { Icon(if (have) Icons.Rounded.Check else Icons.Rounded.Add, if (have) "Added" else "Add", Modifier.padding(12.dp), tint = scheme.primary) }
        }
    }
    if (some) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilledIconToggleButton(prefs.musicOn, { v -> tick(); model.prefs { copy(musicOn = v) }; if (v) model.player.band.trial() }, Modifier.size(52.dp)) { if (now.loading) LoadingIndicator(Modifier.size(32.dp), color = scheme.onPrimary) else Icon(if (prefs.musicOn) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (prefs.musicOn) "Music off" else "Music on") }
            FilledTonalIconButton({ tick(); model.player.band.next() }, Modifier.size(52.dp), enabled = prefs.musicOn) { Icon(Icons.Rounded.SkipNext, "Next song") }
            FilledIconToggleButton(prefs.shuffle, { v -> tick(); model.prefs { copy(shuffle = v) } }, Modifier.size(52.dp)) { Icon(Icons.Rounded.Shuffle, "Shuffle") }
            Text(if (now.trouble) "Does not play" else "", style = MaterialTheme.typography.labelLarge, color = scheme.error, maxLines = 1)
        }
        Loudness("Music volume", prefs.musicLevel, prefs.musicOn, { model.player.band.louder(it) }) { model.prefs { copy(musicLevel = it) }; model.player.band.trial() }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            prefs.music.forEachIndexed { i, s ->
                val on = prefs.musicOn && s.url == now.url
                SongRow(s.title, s.artist, i, prefs.music.size, on, { tick(); if (prefs.musicOn) model.player.band.play(s.url) else model.prefs { copy(musicOn = true) } }, null) {
                    if (on) Icon(Icons.Rounded.GraphicEq, "Plays now", tint = scheme.primary)
                    IconButton({ tick(); model.prefs { copy(music = music - s) } }) { Icon(Icons.Rounded.Close, "Remove ${s.title}") }
                }
            }
        }
    }
}

@Composable
private fun SongRow(title: String, artist: String, index: Int, count: Int, on: Boolean, onClick: () -> Unit, length: String?, end: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onClick, Modifier.fillMaxWidth(), shape = stackShape(index, count), color = if (on) scheme.secondaryContainer else scheme.surfaceContainerHighest) {
        Row(Modifier.heightIn(min = 60.dp).padding(start = 18.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val about = listOfNotNull(artist.ifEmpty { null }, length).joinToString(" \u00B7 ")
                if (about.isNotEmpty()) Text(about, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            end()
        }
    }
}

private val Noise.icon: ImageVector get() = when (this) {
    Noise.NONE -> Icons.AutoMirrored.Rounded.VolumeOff
    Noise.RAIN -> Icons.Rounded.WaterDrop
    Noise.ROOF -> Icons.Rounded.Roofing
    Noise.STORM -> Icons.Rounded.Thunderstorm
    Noise.WAVES -> Icons.Rounded.Waves
    Noise.STREAM -> Icons.Rounded.Water
    Noise.WIND -> Icons.Rounded.Air
    Noise.FIRE -> Icons.Rounded.LocalFireDepartment
    Noise.NIGHT -> Icons.Rounded.Nightlight
    Noise.WHITE -> Icons.Rounded.Grain
    Noise.PINK -> Icons.Rounded.BlurOn
    Noise.BROWN -> Icons.Rounded.BlurCircular
}
