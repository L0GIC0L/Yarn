package com.l0gic0l.materialaudiobook.ui.player

import com.l0gic0l.materialaudiobook.ui.expressive.PopIcon
import androidx.compose.material.icons.rounded.MusicNote
import com.l0gic0l.materialaudiobook.data.Noise
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Progress
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.left
import com.l0gic0l.materialaudiobook.data.part
import com.l0gic0l.materialaudiobook.play.Now
import com.l0gic0l.materialaudiobook.play.Player
import com.l0gic0l.materialaudiobook.ui.AppModel
import com.l0gic0l.materialaudiobook.ui.adaptive.HingeSplit
import com.l0gic0l.materialaudiobook.ui.adaptive.LocalRoom
import com.l0gic0l.materialaudiobook.ui.adaptive.Room
import com.l0gic0l.materialaudiobook.ui.adaptive.currentFold
import com.l0gic0l.materialaudiobook.ui.clock
import com.l0gic0l.materialaudiobook.ui.dayOf
import com.l0gic0l.materialaudiobook.ui.components.Cover
import com.l0gic0l.materialaudiobook.ui.components.WavySeekBar
import com.l0gic0l.materialaudiobook.ui.components.rememberCoverHue
import com.l0gic0l.materialaudiobook.ui.expressive.MorphShape
import com.l0gic0l.materialaudiobook.ui.expressive.RollingText
import com.l0gic0l.materialaudiobook.ui.expressive.rememberMorphingShape
import com.l0gic0l.materialaudiobook.ui.expressive.Fitting
import com.l0gic0l.materialaudiobook.ui.motion.decorativeMotion
import com.l0gic0l.materialaudiobook.ui.motion.pressScale
import com.l0gic0l.materialaudiobook.ui.motion.rememberSeconds
import com.l0gic0l.materialaudiobook.ui.motion.rememberTick
import com.l0gic0l.materialaudiobook.ui.span
import com.l0gic0l.materialaudiobook.ui.theme.CoverTheme
import com.l0gic0l.materialaudiobook.ui.theme.LocalPrefs
import com.l0gic0l.materialaudiobook.ui.theme.corner
import com.l0gic0l.materialaudiobook.ui.times
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The book the player shows: the one loaded, or the last one heard. */
@Composable
private fun shownBook(model: AppModel, now: Now): Book? {
    val shelf by model.shelf.collectAsStateWithLifecycle()
    return shelf.book(now.book) ?: shelf.current.firstOrNull()
}

/** Where the person is in [book], a few times a second. */
@Composable
private fun rememberSpot(model: AppModel, book: Book, now: Now): State<Spot> = produceState(model.library.now.of(book).spot, book.id, now) {
    while (true) {
        value = if (now.book == book.id && model.player.exo.mediaItemCount > 0) model.player.spot else model.library.now.of(book).spot
        delay(if (now.playing) 250 else 500)
    }
}

/** The player as a bar above the tabs. */
@Composable
fun MiniPlayer(model: AppModel, onOpen: () -> Unit) {
    val now by model.player.now.collectAsStateWithLifecycle()
    val shown = shownBook(model, now)
    // The last book stays while the bar goes away.
    var last by remember { mutableStateOf(shown) }
    if (shown != null) last = shown
    AnimatedVisibility(shown != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        val book = last ?: return@AnimatedVisibility
        CoverTheme(rememberCoverHue(book.cover, book.title)) {
            val scheme = MaterialTheme.colorScheme
            val spot by rememberSpot(model, book, now)
            val playing = now.playing && now.book == book.id
            val tick = rememberTick()
            val press = remember { MutableInteractionSource() }
            var up by remember { mutableFloatStateOf(0f) }
            Surface(
                onOpen,
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).pressScale(press, 0.98f).semantics { contentDescription = "Open the player: ${book.title}" }
                    .draggable(rememberDraggableState { up += it }, Orientation.Vertical, onDragStopped = { if (up < -40) onOpen(); up = 0f }),
                shape = corner(26.dp), color = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer, interactionSource = press,
            ) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(book.cover, book.title, book.author, Modifier.size(52.dp), corner(18.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(book.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(book.chapters.getOrNull(book.chapterAt(spot))?.title.orEmpty(), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton({ tick(); if (now.book == book.id) model.player.skip(-model.library.now.prefs.back) }) { Icon(Icons.Rounded.Replay, "Skip back") }
                    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                        val part = Progress(spot).part(book)
                        CircularWavyProgressIndicator({ part }, Modifier.size(52.dp), color = scheme.primary, trackColor = scheme.primary.copy(alpha = 0.2f), amplitude = { if (playing) 1f else 0f })
                        IconButton({ tick(); model.player.toggle() }) { PopIcon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play") }
                    }
                }
            }
        }
    }
}

internal enum class Panel { CHAPTERS, SPEED, SLEEP, MARKS, SOUNDS }

/** The whole player. It rises over the app, and a drag down puts it away. */
@Composable
fun PlayerScreen(model: AppModel, open: Boolean, onClose: () -> Unit, onBook: (String) -> Unit, onSaid: (String) -> Unit) {
    val now by model.player.now.collectAsStateWithLifecycle()
    val book = shownBook(model, now)
    val at = remember { Animatable(if (open) 1f else 0f) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    LaunchedEffect(open) { at.animateTo(if (open) 1f else 0f, spec) }
    LaunchedEffect(open, book == null) { if (open && book == null) onClose() }
    if (book == null || at.value <= 0.001f && !open) return
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val high = constraints.maxHeight.toFloat()
        val drag = Modifier.draggable(rememberDraggableState { d -> scope.launch { at.snapTo((at.value - d / high).coerceIn(0f, 1f)) } }, Orientation.Vertical, onDragStopped = { speed ->
            if (speed > 1200 || at.value < 0.7f) { onClose(); at.animateTo(0f, spec) } else at.animateTo(1f, spec)
        })
        CoverTheme(rememberCoverHue(book.cover, book.title)) {
            val scheme = MaterialTheme.colorScheme
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val away = 1 - at.value.coerceAtMost(1f)
                    translationY = away * size.height
                    shape = androidx.compose.foundation.shape.RoundedCornerShape((48 * minOf(1f, away * 6)).dp)
                    clip = away > 0
                }.background(Brush.verticalGradient(listOf(scheme.primaryContainer, scheme.surface)))
                    // Nothing under the player is to be touched.
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }.then(drag),
            ) { CompositionLocalProvider(LocalContentColor provides scheme.onSurface) { Face(model, book, now, onClose, { onSaid(book.id) }) { onBook(book.id) } } }
        }
    }
}

@Composable
internal fun Face(model: AppModel, book: Book, now: Now, onClose: () -> Unit, onSaid: () -> Unit, onBook: () -> Unit) {
    val spot by rememberSpot(model, book, now)
    val prefs = LocalPrefs.current
    val view = LocalView.current
    DisposableEffect(prefs.awake) { view.keepScreenOn = prefs.awake; onDispose { view.keepScreenOn = false } }
    val playing = now.playing && now.book == book.id
    val tick = rememberTick()
    var panel by rememberSaveable { mutableStateOf<Panel?>(null) }
    val room = LocalRoom.current
    val inside = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
    val picture: @Composable (Modifier) -> Unit = { m ->
        Crossfade(prefs.readAlong, m, MaterialTheme.motionScheme.defaultEffectsSpec(), "words") { words ->
            if (words) Words(model, book, now, spot, Modifier.fillMaxSize(), onSaid)
            else BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) { Picture(model, book, playing, minOf(maxWidth, maxHeight, 480.dp)) }
        }
    }
    val controls: @Composable (Modifier) -> Unit = { m -> Controls(model, book, now, spot, playing, m) { panel = it } }
    Column(inside) {
        // The middle is that of the screen, however many buttons there are on either side.
        Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            IconButton(onClose, Modifier.align(Alignment.CenterStart)) { Icon(Icons.Rounded.KeyboardArrowDown, "Close the player", Modifier.size(32.dp)) }
            val left by model.player.leftAt.collectAsStateWithLifecycle()
            Box(Modifier.align(Alignment.Center).padding(horizontal = 100.dp)) {
                if (left != null && now.book == book.id) FilledTonalButton({ tick(); model.player.jumpBack() }, Modifier.semantics { contentDescription = if (left?.note == Player.ASLEEP) "Back to where you were surely awake" else "Back to where you were" }, contentPadding = PaddingValues(horizontal = 16.dp)) { Icon(Icons.AutoMirrored.Rounded.Undo, null, Modifier.size(18.dp)); Fitting(if (left?.note == Player.ASLEEP) "Awake here" else "Go back", Modifier.padding(start = 8.dp)) }
                else Fitting(book.left(spot)?.let { "${span((it / if (prefs.realTime) now.speed else 1f).toLong())} left" } ?: "Part ${spot.track + 1} of ${book.tracks.size}", style = MaterialTheme.typography.titleSmall)
            }
            Row(Modifier.align(Alignment.CenterEnd)) {
                IconToggleButton(prefs.readAlong, { v -> tick(); model.prefs { copy(readAlong = v) } }) { Icon(Icons.Rounded.Lyrics, "Read along") }
                IconButton(onBook) { Icon(Icons.Rounded.Info, "About this book") }
            }
        }
        when (room) {
            Room.TABLETOP -> HingeSplit(false, currentFold().hinge, first = picture, second = { controls(it) })
            Room.BOOK, Room.PAIR -> HingeSplit(true, currentFold().hinge, first = picture, second = { m ->
                BoxWithConstraints(m) {
                    if (maxHeight < 620.dp || book.chapters.size < 2) controls(Modifier.fillMaxSize())
                    else Column { controls(Modifier.fillMaxWidth()); Box(Modifier.weight(1f)) { Chapters(model, book, spot) { } } }
                }
            })
            Room.PHONE -> { picture(Modifier.weight(1f).fillMaxWidth()); controls(Modifier.fillMaxWidth()) }
            else -> Row(Modifier.weight(1f)) { picture(Modifier.weight(1f).fillMaxHeight()); controls(Modifier.weight(1.1f).fillMaxHeight()) }
        }
    }
    panel?.let { PanelSheet(it, model, book, spot, now) { panel = null } }
}

/** The cover on a shape that turns while there is sound. */
@Composable
private fun Picture(model: AppModel, book: Book, playing: Boolean, size: Dp) {
    val scheme = MaterialTheme.colorScheme
    val seconds = rememberSeconds(playing && LocalPrefs.current.spin && decorativeMotion())
    val grown by animateFloatAsState(if (playing) 1f else 0.9f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "cover")
    val outer = remember { Morph(MaterialShapes.Cookie12Sided, MaterialShapes.Cookie12Sided) }
    val inner = remember { Morph(MaterialShapes.Sunny, MaterialShapes.Sunny) }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().graphicsLayer { scaleX = grown; scaleY = grown }.background(scheme.primary.copy(alpha = 0.14f), MorphShape(outer, 0f, seconds.floatValue * 6f)))
        Box(Modifier.fillMaxSize(0.9f).graphicsLayer { scaleX = grown; scaleY = grown }.background(scheme.tertiary.copy(alpha = 0.16f), MorphShape(inner, 0f, -seconds.floatValue * 9f)))
        Cover(book.cover, book.title, book.author, Modifier.fillMaxSize(0.72f).graphicsLayer { val s = 0.94f + (grown - 0.9f) * 0.6f; scaleX = s; scaleY = s }, corner(44.dp))
    }
}

@Composable
private fun Controls(model: AppModel, book: Book, now: Now, spot: Spot, playing: Boolean, modifier: Modifier, onPanel: (Panel) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val prefs = model.shelf.collectAsStateWithLifecycle().value.prefs
    val sleep by model.player.sleep.collectAsStateWithLifecycle()
    val index = book.chapterAt(spot)
    val chapter = book.chapters.getOrNull(index)
    val end = book.chapterEnd(index) ?: model.player.exo.duration.takeIf { it > 0 && now.book == book.id }
    // The bar is the chapter, or all of the book.
    val whole = prefs.wholeBar && book.length > 0 && !book.isShow
    val length = if (whole) book.length else if (end != null && chapter != null) (end - chapter.at).coerceAtLeast(1) else 0
    val inside = if (whole) book.elapsed(spot) else spot.at - (chapter?.at ?: 0)
    var dragged by remember { mutableStateOf<Float?>(null) }
    val tick = rememberTick()
    // Before anything is loaded, the first touch loads the book.
    fun ready(then: () -> Unit) { tick(); if (now.book != book.id) model.player.open(book, play = false); then() }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(chapter?.title.orEmpty(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
        // Said in place of something else: a new line would push the cover up. A skip of some seconds is not worth a word.
        val asks = playing && now.loading && book.tracks.getOrNull(spot.track)?.let { it.page && it.file == null } == true
        val asking by produceState(false, asks) { value = false; if (asks) { delay(2_500); value = true } }
        Text(if (asking) "Asking YouTube" else listOf(book.title, book.author).filter { it.isNotEmpty() }.joinToString(" \u00B7 "), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        Column(Modifier.widthIn(max = 520.dp).padding(top = 10.dp)) {
            val value = if (length > 0) (inside.toFloat() / length).coerceIn(0f, 1f) else 0f
            WavySeekBar(value, playing && !now.loading, "${clock(inside)} of ${clock(length)}", { f -> ready { if (whole) model.player.jump(book.spotAt((f * length).toLong())) else if (chapter != null) model.player.jump(Spot(chapter.track, chapter.at + (f * length).toLong())) } }, onDrag = { dragged = it })
            Row(Modifier.fillMaxWidth()) {
                Text(clock(dragged?.let { (it * length).toLong() } ?: inside), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = if (dragged != null) scheme.primary else scheme.onSurfaceVariant)
                Text(if (book.isShow) dayOf(book.tracks.getOrNull(spot.track)?.day ?: 0) else "Chapter ${index + 1} of ${book.chapters.size}", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                Text(if (length > 0) "-${clock(length - (dragged?.let { (it * length).toLong() } ?: inside))}" else "", Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
            }
        }
        val trouble = now.trouble?.takeIf { now.book == book.id }
        if (trouble != null) Column(Modifier.widthIn(max = 520.dp).padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(trouble, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = scheme.error)
            FilledTonalButton({ tick(); model.player.again() }, Modifier.padding(top = 6.dp)) { Text("Try again") }
        }
        // A key gives way to its neighbor when that one is pressed.
        Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(top = 16.dp).height(92.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Key(0.62f, 60.dp, scheme.secondaryContainer, scheme.onSecondaryContainer, corner(20.dp), "Previous chapter", { ready { model.player.chapter(-1) } }) { Icon(Icons.Rounded.SkipPrevious, null) }
            Key(0.9f, 76.dp, scheme.secondaryContainer, scheme.onSecondaryContainer, corner(26.dp), "Back ${prefs.back} seconds", { ready { model.player.skip(-prefs.back) } }) { Text("\u2212${prefs.back}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold) }
            Key(1.25f, 92.dp, scheme.primary, scheme.onPrimary, corner(if (playing) 30.dp else 46.dp), if (playing) "Pause" else "Play", { tick(); if (now.book != book.id) model.play(book) else model.player.toggle() }) {
                if (now.loading && playing) CircularWavyProgressIndicator(Modifier.size(44.dp), color = scheme.onPrimary, trackColor = scheme.onPrimary.copy(alpha = 0.25f)) else PopIcon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(46.dp))
            }
            Key(0.9f, 76.dp, scheme.secondaryContainer, scheme.onSecondaryContainer, corner(26.dp), "Forward ${prefs.forward} seconds", { ready { model.player.skip(prefs.forward) } }) { Text("+${prefs.forward}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold) }
            Key(0.62f, 60.dp, scheme.secondaryContainer, scheme.onSecondaryContainer, corner(20.dp), "Next chapter", { ready { model.player.chapter(1) } }) { Icon(Icons.Rounded.SkipNext, null) }
        }
        val shelf = model.shelf.collectAsStateWithLifecycle().value
        val marks = shelf.of(book).bookmarks.size
        Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(top = 18.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val speed = if (now.book == book.id) now.speed else shelf.speedOf(shelf.of(book))
            Tool(Icons.Rounded.Speed, times(speed), "Speed", speed != 1f, 0) { ready { onPanel(Panel.SPEED) } }
            Tool(Icons.Rounded.Bedtime, sleep?.let { s -> s.left?.let { clock(it + 999) } ?: "Chapter" } ?: "Sleep", "Sleep timer", sleep != null, 1) { ready { onPanel(Panel.SLEEP) } }
            Tool(if (marks > 0) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkAdd, if (marks > 0) "$marks" else "Mark", "Bookmarks", marks > 0, 2) { ready { onPanel(Panel.MARKS) } }
            val beside = prefs.noise != Noise.NONE || prefs.musicOn && prefs.music.isNotEmpty()
            Tool(Icons.Rounded.MusicNote, "Sounds", "Noise and music", beside, 3) { tick(); onPanel(Panel.SOUNDS) }
            Tool(Icons.AutoMirrored.Rounded.List, if (book.isShow) "Episodes" else "Chapters", if (book.isShow) "Episodes" else "Chapters", false, 4) { ready { onPanel(Panel.CHAPTERS) } }
        }
    }
}

/** A key of the player. Pressed, it takes some room from the ones beside it and gets rounder. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.Key(weight: Float, height: Dp, color: androidx.compose.ui.graphics.Color, on: androidx.compose.ui.graphics.Color, shape: Shape, says: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val wide by animateFloatAsState(if (pressed) weight * 1.28f else weight, MaterialTheme.motionScheme.fastSpatialSpec(), label = "key")
    val high by animateFloatAsState(if (pressed) 0.92f else 1f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "keyHeight")
    Surface(onClick, Modifier.weight(wide.coerceAtLeast(0.1f)).height(height * high).semantics { contentDescription = says }, shape = shape, color = color, contentColor = on, interactionSource = press) { Box(contentAlignment = Alignment.Center) { content() } }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Tool(icon: ImageVector, words: String, says: String, on: Boolean, index: Int, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val press = remember { MutableInteractionSource() }
    Surface(onClick, Modifier.weight(1f).pressScale(press).semantics { contentDescription = "$says: $words" }, shape = com.l0gic0l.materialaudiobook.ui.expressive.sideShape(index, 5), color = if (on) scheme.tertiaryContainer else scheme.surfaceContainerHigh, contentColor = if (on) scheme.onTertiaryContainer else scheme.onSurface, interactionSource = press) {
        Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null)
            Box(Modifier.padding(start = 2.dp, end = 2.dp, top = 4.dp)) { Fitting(words, style = MaterialTheme.typography.labelLarge) }
        }
    }
}
