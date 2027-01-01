package com.l0gic0l.materialaudiobook.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.assertIsDisplayed
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Bookmark
import com.l0gic0l.materialaudiobook.data.Chapter
import com.l0gic0l.materialaudiobook.data.Origin
import com.l0gic0l.materialaudiobook.data.Progress
import com.l0gic0l.materialaudiobook.data.Song
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.StartPage
import com.l0gic0l.materialaudiobook.data.ThemeMode
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.data.UiPrefs
import com.l0gic0l.materialaudiobook.source.Hit
import com.l0gic0l.materialaudiobook.ui.library.PartsPage
import com.l0gic0l.materialaudiobook.source.Part
import com.l0gic0l.materialaudiobook.source.Place
import com.l0gic0l.materialaudiobook.source.Wish
import com.l0gic0l.materialaudiobook.ui.adaptive.Fold
import com.l0gic0l.materialaudiobook.ui.player.Panel
import com.l0gic0l.materialaudiobook.ui.player.PanelPage
import com.l0gic0l.materialaudiobook.ui.settings.SettingsActions
import com.l0gic0l.materialaudiobook.ui.settings.findSettings
import com.l0gic0l.materialaudiobook.ui.settings.settingsPages
import com.l0gic0l.materialaudiobook.ui.theme.AudiobookTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Walks through the app and takes a picture of every page. */
@RunWith(RobolectricTestRunner::class)
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val model by lazy { AppModel(ApplicationProvider.getApplicationContext<Application>()) }

    private fun book(id: String, title: String, author: String, parts: Int, minutes: Int, origin: Origin = Origin.LIBRIVOX) = Book(
        id, title, author, "Karen Savage", "A well-loved story, told in full. Volunteers read it aloud, chapter by chapter, and gave the recording to everyone.", origin = origin, link = "https://archive.org/details/$id",
        tracks = List(parts) { Track("Chapter ${it + 1}", "https://archive.org/download/$id/$it.mp3", minutes * 60.0 + it * 7) }, genres = listOf("Romance", "Comedy"), torrent = "https://archive.org/download/$id/${id}_archive.torrent",
    )

    private fun fill(prefs: UiPrefs = UiPrefs(dynamicColor = false, reduceMotion = true)) = with(model.library) {
        prefs { prefs }
        val all = listOf(
            book("pride", "Pride and Prejudice", "Jane Austen", 61, 11), book("time", "The Time Machine", "H. G. Wells", 12, 17), book("moby", "Moby Dick, or the Whale", "Herman Melville", 135, 10),
            book("sherlock", "The Adventures of Sherlock Holmes", "Arthur Conan Doyle", 12, 55), book("alice", "Alice's Adventures in Wonderland", "Lewis Carroll", 12, 14), book("frank", "Frankenstein", "Mary Shelley", 24, 21, Origin.SERVER),
        )
        all.forEachIndexed { i, b -> add(b, at = 1000L + i) }
        change("frank") { copy(tracks = tracks.map { it.copy(file = "x", bytes = 9_000_000) }) }
        progress("pride") { Progress(Spot(17, 312_000), 9_000, bookmarks = listOf(Bookmark(1, Spot(3, 61_000), "The first ball"), Bookmark(2, Spot(12, 5_000)))) }
        progress("time") { Progress(Spot(4, 312_000), 8_000) }
        progress("alice") { Progress(Spot(), 5_000, finished = true) }
        listOf(1500L, 2400, 900, 0, 1800, 2100, 1260).forEachIndexed { i, s -> if (now.secondsOn(LocalDate.now().minusDays(6L - i)) == 0L) listened(s, LocalDate.now().minusDays(6L - i)) }
    }

    @Before fun clear() {
        // Robolectric leaves out what starts it in the app.
        val context = ApplicationProvider.getApplicationContext<Application>()
        if (!WorkManager.isInitialized()) WorkManager.initialize(context, Configuration.Builder().build())
        model.library.now.books.forEach { model.library.remove(it.id) }
    }

    private fun show(fold: Fold = Fold()) = mutableStateOf<Opening?>(null).let { none -> rule.setContent { Shell(model, none, fold) } }
    private fun shot(name: String) { rule.waitForIdle(); captureScreenRoboImage("src/test/screenshots/$name.png") }
    private fun tab(name: String) = rule.onAllNodesWithText(name).onLast().performClick()

    @Test fun `first start`() { model.prefs { UiPrefs(dynamicColor = false, reduceMotion = true) }; show(); rule.onNodeWithText("Find your first book").assertExists(); shot("empty") }

    @Test fun `what moves ends in its place`() {
        fill(UiPrefs(dynamicColor = false))
        show()
        tab("Library")
        rule.waitForIdle()
        rule.onAllNodesWithText("Pride and Prejudice").onFirst().assertIsDisplayed()
        shot("library_moving")
        rule.onNodeWithText("Series").performClick()
        rule.onNodeWithText("No series yet", substring = true).assertIsDisplayed()
        shot("library_no_series")
        rule.onNodeWithText("Books").performClick()
        rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Moby Dick, or the Whale"))
        rule.onAllNodesWithText("Moby Dick, or the Whale").onFirst().performClick()
        rule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("Chapter 9"))
        // The title of the page has gone, so the bar says it.
        rule.onAllNodesWithText("Moby Dick, or the Whale").onFirst().assertIsDisplayed()
        shot("book_scrolled")
    }

    @Test fun `the shelf at a glance`() {
        fill(); show()
        tab("Library")
        rule.onNodeWithContentDescription("Waiting: 3,", substring = true).performClick(); rule.waitForIdle()
        rule.onNodeWithText("Moby Dick, or the Whale").assertExists(); rule.onNodeWithText("Frankenstein").assertExists()
        rule.onNodeWithText("The Time Machine").assertDoesNotExist()
        rule.onNodeWithText("All").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("In hand: 2,", substring = true).assertExists()
    }
    @Test fun `every page`() {
        fill()
        show()
        shot("listen")
        tab("Library"); shot("library")
        rule.onNodeWithContentDescription("Show as a list").performClick(); shot("library_list")
        rule.onNodeWithContentDescription("Add a book").performClick(); shot("add")
        rule.onNodeWithText("Server").performClick(); shot("server")
    }

    @Test fun `a book and the player`() {
        fill()
        show()
        rule.onAllNodesWithText("Pride and Prejudice").onFirst().performClick()
        shot("book")
        rule.onNodeWithText("Copy torrent link").assertExists()
        rule.onNodeWithContentDescription("Open the player: Pride and Prejudice").performClick()
        shot("player")
        rule.onNodeWithContentDescription("Speed: 1\u00D7").performClick(); shot("speed")
        assertEquals("pride", model.player.now.value.book)
        assertEquals(Spot(17, 312_000), model.player.spot)
    }

    @Test fun `the same pace in every book`() {
        fill()
        val b = model.library.now.book("pride")!!
        val texts = model.app.scribe.texts
        texts.drop(b.id)
        model.library.progress("pride") { copy(speed = 1.2f) }
        model.library.progress("time") { copy(words = 120) }
        rule.runOnUiThread { model.player.open(b, play = false) }
        rule.setContent { val now by model.player.now.collectAsState(); AudiobookTheme(model.library.now.prefs) { Surface { PanelPage(Panel.SPEED, model, b, Spot(17, 312_000), now) { } } } }
        fun tap() = rule.onNodeWithText("Same pace in every book").performClick()
        fun settle(words: String) = rule.waitUntil(20_000) { rule.onAllNodesWithText(words, substring = true).fetchSemanticsNodes().isNotEmpty() }
        tap(); settle("Yarn needs the speech model for that")
        assertEquals(0, model.library.now.prefs.pace)
        texts.add(b.id, b.tracks[3].url, com.l0gic0l.materialaudiobook.said.Piece(0, 150_000, List(300) { "word" }, List(300) { it * 400L }))
        tap(); settle("180 words a minute, where this reader says 150")
        shot("same_pace")
        val s = model.library.now
        assertEquals(1.2f, s.speedOf(s.of(b)), 0.001f); assertEquals(1.5f, s.speedOf(s.progress["time"]!!), 0.001f)
        tap(); settle("The others follow this one: 180 words a minute")
        assertEquals(0, model.library.now.prefs.pace); assertEquals(1.2f, model.library.now.of(b).speed)
        texts.drop(b.id)
    }

    private fun talk() {
        val day = 1766203200L
        val titles = listOf("Our Holiday Party Went Off the Rails", "I Have To Return All of It", "This Is Worse Than We Thought", "They Changed the Deal Again", "Everyone Is Mad at Us")
        model.library.add(Book("wan", "A Weekly Tech Show", "Somebody", about = "Two people talk about the technology of the week.", origin = Origin.FEED, link = "https://example.com/feed", show = true, genres = listOf("Technology"),
            tracks = titles.mapIndexed { i, t -> Track("$t - Show ${i + 1}", "https://example.com/$i.mp3", 11_000.0 + i * 700, file = if (i == 3) "3.mp3" else null, guid = "g$i", day = day + i * 604_800L) }))
        model.library.progress("wan") { copy(spot = Spot(3, 4_000_000), heard = Long.MAX_VALUE, places = mapOf("g3" to 4_000_000L, "g1" to 900_000L), done = setOf("g2")) }
    }

    @Test @Config(qualifiers = "w412dp-h900dp-night-xhdpi") fun `a talk show and its episodes`() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        fill(UiPrefs(dynamicColor = false, reduceMotion = true, theme = ThemeMode.DARK)); talk()
        show()
        shot("show_listen")
        rule.onAllNodesWithText("A Weekly Tech Show").onFirst().performClick()
        shot("show_top")
        rule.onAllNodes(hasScrollAction()).onLast().performScrollToNode(hasText("Our Holiday Party", substring = true))
        shot("show")
        rule.onNodeWithContentDescription("More: This Is Worse Than We Thought - Show 3").performClick()
        rule.onNodeWithText("Mark as not heard").performClick()
        rule.waitForIdle()
        assertTrue(model.library.now.progress["wan"]!!.done.isEmpty())
        rule.onNodeWithContentDescription("Open the player: A Weekly Tech Show").performClick()
        rule.onNodeWithText("Episodes").performClick()
        shot("show_panel")
        model.library.remove("wan")
    }

    @Test @Config(qualifiers = "w1008dp-h840dp-land-night-xhdpi") fun `a talk show on an unfolded phone`() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        fill(UiPrefs(dynamicColor = false, reduceMotion = true, theme = ThemeMode.DARK)); talk()
        show()
        rule.onAllNodesWithText("A Weekly Tech Show").onFirst().performClick()
        shot("fold_show")
        rule.onNodeWithContentDescription("Open the player: A Weekly Tech Show").performClick()
        shot("fold_show_player")
        model.library.remove("wan")
    }

    private fun middle(name: String) {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        fill()
        show()
        rule.onNodeWithContentDescription("Open the player: Pride and Prejudice").performClick()
        val whole = rule.onRoot().fetchSemanticsNode().boundsInRoot.center.x
        fun centered(node: SemanticsNodeInteraction) = assertEquals(whole, node.fetchSemanticsNode().boundsInRoot.center.x, 2f)
        centered(rule.onAllNodesWithText("11 h 16 min left").onLast())
        rule.runOnUiThread { with(model.player) { open(model.library.now.book("pride")!!, play = false); jump(Spot(20, 60_000)) } }
        rule.waitForIdle()
        centered(rule.onNodeWithContentDescription("Back to where you were"))
        shot("go_back_$name")
    }
    @Test @Config(qualifiers = "w360dp-h780dp-xhdpi") fun `the top of the player is centered on a small phone`() = middle("small")
    @Test @Config(qualifiers = "w1008dp-h840dp-land-xhdpi") fun `the top of the player is centered on an unfolded phone`() = middle("fold")

    @Test fun `sleep, chapters and bookmarks`() {
        fill()
        val shelf = model.library.now
        val now = model.player.now.value
        rule.setContent { AudiobookTheme(shelf.prefs) { Surface { PanelPage(panel.value, model, shelf.books[0], Spot(17, 312_000), now) { } } } }
        for (p in Panel.entries) { rule.runOnUiThread { panel.value = p }; shot("panel_${p.name.lowercase()}") }
    }
    private val panel = mutableStateOf(Panel.CHAPTERS)

    @Test @Config(qualifiers = "w412dp-h900dp-night-xhdpi") fun `music beside the book`() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        val songs = listOf(Song("Gymnop\u00E9die No. 1", "Erik Satie", "https://example.org/1.mp3"), Song("Weightless and a title that goes on for longer", "Marconi Union", "https://example.org/2.mp3"))
        fill(UiPrefs(dynamicColor = false, reduceMotion = true, theme = ThemeMode.DARK, music = songs))
        val shelf = model.library.now
        val now = model.player.now.value
        rule.setContent { AudiobookTheme(shelf.prefs) { Surface { PanelPage(Panel.SOUNDS, model, shelf.books[0], Spot(17, 312_000), now) { } } } }
        rule.onNodeWithText("Music").performClick()
        rule.onNodeWithContentDescription("Remove ${songs[0].title}").performClick()
        assertEquals(songs.drop(1), model.library.now.prefs.music)
        rule.runOnUiThread { model.songs = Finds(hits = listOf(Hit("a", "Clair de Lune", "Claude Debussy", null, 300.0, Origin.YOUTUBE, "https://www.youtube.com/watch?v=a"), Hit("b", "Rain on Me", "Somebody", null, 7200.0, Origin.YOUTUBE, "https://www.youtube.com/watch?v=b"))) }
        shot("music_found")
        rule.onAllNodesWithContentDescription("Add").onFirst().performClick()
        assertEquals(listOf("Marconi Union", "Claude Debussy"), model.library.now.prefs.music.map { it.artist })
        rule.runOnUiThread { model.findMusic("") }
        shot("music")
    }

    @Test fun `YouTube on the Discover page`() {
        fill()
        fun hit(title: String, hours: Int) = Hit(title, title, "LibriVox Audiobooks", null, hours * 3600.0, Origin.YOUTUBE, "https://www.youtube.com/watch?v=x")
        model.finds = Finds(Wish(place = Place.YOUTUBE), listOf(hit("Mansfield Park by Jane Austen, read by Karen Savage", 7), hit("The Lausiac History by Palladius", 4), hit("My Inventions by Nikola Tesla", 5), hit("Persuasion by Jane Austen", 7)), page = 1, end = true)
        show()
        tab("Discover")
        rule.onNodeWithText("Creative Commons only").assertExists()
        shot("youtube")
    }

    @Test fun `several videos become one book`() {
        fill()
        fun hit(n: Int) = Hit("v$n", "The Great Gatsby Chapter $n | Audiobook", "The Essential Reads", null, 1500.0 + n * 60, Origin.YOUTUBE, "https://www.youtube.com/watch?v=v$n")
        model.finds = Finds(Wish(place = Place.YOUTUBE), listOf(hit(2), hit(1), hit(4), hit(3)), page = 1, end = true)
        show()
        tab("Discover")
        rule.onNodeWithText("Choose parts").performClick()
        for (n in listOf(2, 1)) rule.onAllNodesWithText("Gatsby Chapter $n", substring = true).onLast().performClick()
        rule.onNodeWithText("2 chosen").assertExists()
        rule.runOnUiThread { model.pick(hit(4)) }
        rule.onNodeWithText("3 chosen").assertExists()
        shot("choose_parts")
        rule.onNodeWithText("One book").performClick()
        rule.waitForIdle()
        assertEquals(listOf("v1", "v2", "v4"), model.gather!!.parts.map { it.hit.id })
        val lower = rule.onNodeWithContentDescription("Move The Great Gatsby Chapter 1 | Audiobook")
        lower.performTouchInput { down(center); repeat(12) { moveBy(androidx.compose.ui.geometry.Offset(0f, height / 5f)) }; up() }
        rule.waitForIdle()
        assertEquals(listOf("v2", "v1", "v4"), model.gather!!.taken.map { it.id })
        val id = model.finishGather()!!
        val b = model.library.now.book(id)!!
        assertEquals("The Great Gatsby", b.title)
        assertEquals(listOf("v2", "v1", "v4"), b.tracks.map { it.url.substringAfter("v=") })
        // Later on, too; the place in the book goes along.
        model.library.progress(id) { copy(spot = Spot(0, 42)) }
        rule.runOnUiThread { model.arrange(b); model.changeGather { with(listOf(taken[2], taken[0])) }; model.takePart(hit(3)); assertEquals(id, model.finishGather()) }
        assertEquals(listOf("v4", "v2", "v3"), model.library.now.book(id)!!.tracks.map { it.url.substringAfter("v=") })
        assertEquals(Spot(1, 42), model.library.now.progress[id]!!.spot)
    }

    @Test fun `parts are checked before they are one book`() {
        fill()
        val g = Gather("The Great Gatsby", "The Essential Reads", listOf(1, 2, 4, 5, 6).map { n -> Part(Hit("v$n", "The Great Gatsby Chapter $n | Audiobook", "The Essential Reads", null, 1500.0 + n * 60, Origin.YOUTUBE), n != 6) })
        rule.setContent { AudiobookTheme(model.library.now.prefs) { Surface { PartsPage(model, g) { } } } }
        rule.onNodeWithText("One book of 4 parts").assertExists()
        rule.onNodeWithText("Not found: 3").assertExists()
        shot("parts")
    }

    @Test fun `computer voices and podcasts on the Discover page`() {
        fill()
        model.finds = Finds(Wish(place = Place.GUTENBERG), listOf("The Moon-Voyage" to "Jules Verne", "The Time Machine" to "H. G. Wells", "My Lady's Money" to "Wilkie Collins", "Styles" to "Agatha Christie").map { (t, a) -> Hit(t, t, a, null, origin = Origin.ARCHIVE) }, page = 1, end = true)
        show()
        tab("Discover")
        rule.onNodeWithText("Read by a computer voice", substring = true).assertExists()
        shot("gutenberg")
        rule.runOnUiThread { model.finds = Finds(Wish(place = Place.PODCASTS), listOf(Hit("a", "The Magnus Archives", "Rusty Quill", null, origin = Origin.FEED, parts = 200), Hit("b", "A long novel in parts", "Somebody", null, origin = Origin.FEED, parts = 41)), page = 1, end = true) }
        rule.onNodeWithText("Rusty Quill", substring = true).assertExists()
        shot("podcasts")
    }

    @Test fun `a book without audio asks for files`() {
        fill()
        model.library.add(Book("page", "The Hobbit", "J. R. R. Tolkien", about = "From a page.", origin = Origin.LINK, link = "https://example.com/hobbit"))
        show()
        tab("Library")
        rule.onAllNodesWithText("The Hobbit").onLast().performClick()
        rule.onNodeWithText("Choose audio files").assertExists()
        shot("book_no_audio")
        assertTrue(rule.onAllNodesWithText("Copy torrent link").fetchSemanticsNodes().isEmpty())
    }

    @Test fun `settings in the dark`() {
        fill(UiPrefs(dynamicColor = false, reduceMotion = true, theme = ThemeMode.DARK))
        show()
        shot("listen_dark")
        tab("Settings"); shot("settings_dark")
        rule.onNodeWithText("Look").performScrollTo().performClick()
        rule.onNodeWithText("Accent color").performScrollTo(); shot("settings_look_dark")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.onNodeWithContentDescription("Open the player: Pride and Prejudice").performClick(); shot("player_dark")
    }

    @Test @Config(qualifiers = "w884dp-h1104dp-xhdpi") fun `unfolded`() {
        fill()
        show()
        shot("wide_listen")
        tab("Library"); shot("wide_library")
        rule.onAllNodesWithText("Moby Dick, or the Whale").onFirst().performClick()
        shot("wide_library_book")
        tab("Settings"); shot("wide_settings")
        rule.onNodeWithContentDescription("Open the player: Pride and Prejudice").performClick(); shot("wide_player")
    }

    @Test @Config(qualifiers = "w884dp-h850dp-xhdpi") fun `half open like a laptop`() {
        fill()
        show(Fold(tabletop = true))
        rule.onNodeWithContentDescription("Open the player: Pride and Prejudice").performClick(); shot("tabletop_player")
    }

    @Test @Config(qualifiers = "w1008dp-h840dp-land-night-xhdpi") fun `unfolded and held sideways`() {
        fill(UiPrefs(dynamicColor = false, reduceMotion = true, theme = ThemeMode.DARK))
        fun hit(title: String) = Hit(title, title, "LibriVox", null, origin = Origin.ARCHIVE)
        model.finds = Finds(Wish(place = Place.LIBRIVOX), listOf("Emma", "Persuasion", "Mansfield Park", "Walden", "Dracula").map(::hit), page = 1, end = true)
        show()
        shot("fold_listen")
        tab("Discover")
        rule.onNodeWithText("Title, author or subject").assertExists()
        shot("fold_discover")
        rule.onNodeWithText("Popular").performClick()
        rule.onNodeWithText("A to Z").assertExists()
        shot("fold_order")
    }

    @Test @Config(qualifiers = "w1008dp-h840dp-land-xhdpi") fun `a book beside the library`() {
        fill()
        model.library.change("pride") { copy(shelves = listOf("Classics")) }
        show()
        tab("Library")
        rule.onNodeWithText("Categories").performClick()
        rule.onNodeWithText("Classics").performClick()
        rule.onAllNodesWithText("Pride and Prejudice").onFirst().performClick()
        rule.onNodeWithText("Copy torrent link").assertExists()
        rule.onNodeWithContentDescription("Add a book").assertExists()
        shot("fold_library_book")
        rule.onNodeWithContentDescription("Open the player: Pride and Prejudice").performClick(); shot("fold_player")
    }

    @Test fun `a place that is switched off has no tab, and the app opens where it is told`() {
        fill(UiPrefs(dynamicColor = false, reduceMotion = true, start = StartPage.DISCOVER, hidden = setOf(Place.PODCASTS.name, Place.LIBRIVOX.name)))
        show()
        rule.onNodeWithText("Title, author or subject").assertExists()
        assertTrue(rule.onAllNodesWithText("Podcasts").fetchSemanticsNodes().isEmpty())
        assertEquals(Place.YOUTUBE, model.place)
        shot("fewer_places")
    }

    @Test @Config(qualifiers = "w1008dp-h840dp-land-night-xhdpi") fun `unfolded with large letters`() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        fill(UiPrefs(dynamicColor = false, reduceMotion = true, theme = ThemeMode.DARK))
        model.finds = Finds(Wish(place = Place.LIBRIVOX), listOf("Emma", "Persuasion", "Mansfield Park").map { Hit(it, it, "LibriVox", null, origin = Origin.ARCHIVE) }, page = 1, end = true)
        show()
        shot("large_listen")
        rule.onNodeWithContentDescription("Open the player: Pride and Prejudice").performClick(); shot("large_player")
        rule.onNodeWithContentDescription("Close the player").performClick()
        tab("Discover")
        rule.onAllNodesWithText("Emma").onLast().performClick()
        shot("large_discover_book")
        tab("Settings"); shot("large_settings")
    }

    private fun rings() = with(model.library) {
        add(book("r2", "The Two Towers (The Lord of the Rings, Book 2)", "J. R. R. Tolkien", 21, 60, Origin.SERVER), at = 10000)
        add(book("r1", "The Fellowship of the Ring (The Lord of the Rings, Book 1)", "J. R. R. Tolkien", 22, 60, Origin.SERVER), at = 10001)
        add(book("r3", "The Return of the King", "J. R. R. Tolkien", 19, 60, Origin.SERVER), at = 10002)
        change("time") { copy(shelves = listOf("For the train")) }
        change("moby") { copy(shelves = listOf("For the train")) }
    }

    @Test fun `series, categories and removing several books`() {
        fill(); rings()
        show()
        tab("Library")
        rule.onNodeWithText("The Lord of the Rings").assertExists()
        shot("library_series_pile")
        // The third one has to be put in by hand.
        rule.onNodeWithText("The Return of the King").performTouchInput { longClick() }
        rule.onNodeWithText("1 chosen").assertExists()
        shot("library_chosen")
        rule.onAllNodesWithText("Series").onLast().performClick()
        shot("series_sheet")
        rule.onAllNodesWithText("The Lord of the Rings").onLast().performClick()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        assertEquals(listOf("r1", "r2", "r3"), model.library.now.series("The Lord of the Rings").map { it.id })
        assertEquals(listOf(1.0, 2.0, 3.0), model.library.now.series("The Lord of the Rings").map { it.number })
        rule.onNodeWithText("Series").performClick()
        rule.onNodeWithText("The Lord of the Rings").performClick()
        shot("library_series_open")
        rule.onNodeWithContentDescription("Back to all").performClick()
        rule.onNodeWithText("Categories").performClick(); shot("library_categories")
        rule.onNodeWithText("Books").performClick()
        rule.onNodeWithContentDescription("Choose books").performClick()
        rule.onNodeWithText("The Lord of the Rings").performClick()
        rule.onNodeWithText("3 chosen").assertExists()
        rule.onNodeWithText("Remove").performClick()
        shot("library_remove")
        rule.onAllNodesWithText("Remove").onLast().performClick()
        rule.waitForIdle()
        assertEquals(6, model.library.now.books.size)
        rule.onNodeWithText("Undo").performClick()
        rule.waitForIdle()
        assertEquals(3, model.library.now.series("The Lord of the Rings").size)
    }

    @Test @Config(qualifiers = "w1008dp-h840dp-land-night-xhdpi") fun `the settings beside their pages`() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f)
        fill(UiPrefs(dynamicColor = false, reduceMotion = true, theme = ThemeMode.DARK, bedtime = true)); rings()
        show()
        tab("Library"); shot("fold_library_series")
        tab("Settings"); shot("fold_settings")
        for (p in settingsPages(model.library.now, model, SettingsActions())) {
            rule.onAllNodes(hasText(p.title) and hasAnyAncestor(hasScrollAction())).onFirst().performScrollTo().performClick()
            rule.onNodeWithText(p.groups[0].rows[0].title).assertExists()
            shot("fold_settings_${p.id}")
        }
    }

    @Test fun `every setting is found by its name`() {
        val pages = settingsPages(model.library.now, model, SettingsActions())
        for (p in pages) for (r in p.groups.flatMap { it.rows }) assertTrue(r.title, findSettings(pages, r.title).any { (page, rows) -> page === p && r in rows })
        assertEquals(listOf("Look"), findSettings(pages, "accent colour").map { it.first.title })
        assertTrue(findSettings(pages, "no such thing").isEmpty())
        // The same title twice would leave two rows that nobody can tell apart.
        pages.flatMap { p -> p.groups.flatMap { it.rows }.map { it.title } }.let { assertEquals(it.toSet().size, it.size) }
    }

    @Test fun `nothing is lost`() {
        fill()
        val b = model.library.now.book("time")!!
        val p = model.player
        fun ways() = model.library.now.of(b).ways
        rule.runOnUiThread {
            p.open(b, play = false)
            p.skip(30); assertTrue("a short skip is no loss", ways().isEmpty())
            repeat(3) { p.skip(30) }
            assertEquals(listOf(Spot(4, 312_000)), ways().map { it.spot }); assertEquals(Spot(4, 312_000), p.leftAt.value?.spot)
            p.jump(Spot(9, 5_000)); assertEquals(Spot(4, 432_000), ways()[0].spot)
            p.jumpBack(); assertEquals(Spot(4, 432_000), p.spot); assertEquals("going back can be taken back as well", Spot(9, 5_000), ways()[0].spot)
            // The timer is set, the book goes on for ten minutes, and it stops.
            p.sleepIn(10); p.exo.seekTo(5, 40_000); p.nod(10 * 60_000L)
            assertEquals(Spot(4, 432_000), ways()[0].spot); assertEquals(com.l0gic0l.materialaudiobook.play.Player.ASLEEP, p.leftAt.value?.note)
        }
        val said = "The Time Traveller smiled round at us. Then, still smiling faintly, he walked slowly out of the room. We heard his slippers".split(' ')
        val texts = model.app.scribe.texts
        texts.drop(b.id); texts.add(b.id, b.tracks[4].url, com.l0gic0l.materialaudiobook.said.Piece(420_000, 440_000, said, said.indices.map { 424_000L + it * 380 }))
        val now = p.now.value
        val prefs = model.library.now.prefs
        rule.setContent { AudiobookTheme(prefs) { Surface { PanelPage(Panel.MARKS, model, b, Spot(5, 40_000), now) { } } } }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("still smiling faintly", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("panel_ways")
        rule.onNodeWithText("still smiling faintly", substring = true).performClick()
        rule.runOnUiThread { assertEquals("at the start of the sentence", Spot(4, 424_000L + 7 * 380), p.spot) }
        texts.drop(b.id)
    }

    @Test fun `a quote as a picture`() {
        val card = com.l0gic0l.materialaudiobook.ui.player.QuoteCard(rule.activity)
        val cover = android.graphics.Bitmap.createBitmap(300, 420, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFB04A3A.toInt()) }
        val short = "It is a truth universally acknowledged, that a single man in possession of a good fortune, must be in want of a wife."
        card.paint(short, "Pride and Prejudice", "Jane Austen", 8f, cover).captureRoboImage("src/test/screenshots/quote_short.png")
        card.paint(List(6) { short }.joinToString(" "), "The Adventures of Sherlock Holmes and all of his other stories in one book", "", 220f, null).captureRoboImage("src/test/screenshots/quote_long.png")
        assertTrue("a few words are large", card.fit("Call me Ishmael.", 900, 870).layoutInput.style.fontSize.value > 90)
        assertTrue("too much is cut", card.fit(List(40) { short }.joinToString(" "), 900, 870).hasVisualOverflow)
    }

    @Test fun `read along, search and quotes`() {
        fill()
        val b = model.library.now.book("pride")!!
        val texts = model.app.scribe.texts
        texts.drop(b.id)
        val said = "It is a truth universally acknowledged, that a single man in possession of a good fortune, must be in want of a wife. However little known the feelings or views of such a man may be on his first entering a neighbourhood, this truth is so well fixed in the minds of the surrounding families. My dear Mr. Bennet, said his lady to him one day, have you heard that Netherfield Park is let at last?".split(' ')
        show()
        rule.onNodeWithContentDescription("Open the player: Pride and Prejudice").performClick()
        rule.onNodeWithContentDescription("Read along").performClick()
        rule.onNodeWithText("English, 104 MB").assertExists()
        shot("words_model")
        rule.runOnUiThread { texts.add(b.id, b.tracks[17].url, com.l0gic0l.materialaudiobook.said.Piece(300_000, 330_000, said, said.indices.map { 304_000L + it * 330 })) }
        shot("words")
        // The word at the end of the first line starts at 305 seconds or so.
        rule.onNodeWithText("It is a truth", substring = true).performTouchInput { click(center) }
        rule.waitForIdle()
        assertTrue("${model.player.spot}", model.player.spot.at in 304_001..309_000)
        rule.onNodeWithText("It is a truth", substring = true).performTouchInput { longClick(center) }
        shot("words_line")
        rule.onNodeWithText("Save as a quote").performClick()
        rule.waitForIdle()
        assertTrue(model.library.now.of(b).bookmarks.last().quote.startsWith("It is a truth"))
        model.library.now.of(b).bookmarks.last().let { m ->
            assertEquals("up to the next sentence", 303_880L..304_000L + m.quote.split(' ').size * 330, texts.time(b, m.spot, m.quote))
            assertEquals("a guess where nothing is written down", 9_880L..10_000L + 3 * 420 + 600, texts.time(b, Spot(2, 10_000), "Call me Ishmael."))
        }
        rule.onNodeWithContentDescription("Search what was said").performClick()
        shot("said")
        rule.onNodeWithContentDescription("More about this quote").performClick()
        shot("said_quote")
        rule.onNodeWithText("Share the voice").assertExists()
        rule.onNodeWithText("Play from here").assertExists()
        rule.onNodeWithText("Copy this line").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Share the voice").fetchSemanticsNodes().isEmpty() }
        rule.onNode(hasSetTextAction()).performTextInput("truth")
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Said 2 times").fetchSemanticsNodes().isNotEmpty() }
        shot("said_found")
        texts.drop(b.id)
    }

    @Test fun `nothing in the player moves while a video loads`() {
        fill()
        model.library.add(Book("tube", "My Inventions", "Nikola Tesla", origin = Origin.YOUTUBE, tracks = listOf(Track("My Early Life", "https://www.youtube.com/watch?v=abcdefghijk", 3600.0, page = true))))
        val b = model.library.now.book("tube")!!
        val state = mutableStateOf(com.l0gic0l.materialaudiobook.play.Now("tube", playing = true))
        rule.setContent { AudiobookTheme(model.library.now.prefs) { Surface { com.l0gic0l.materialaudiobook.ui.player.Face(model, b, state.value, { }, { }) { } } } }
        fun places() = listOf("My Early Life").map { rule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot } + listOf("Pause", "Forward 30 seconds", "Speed: 1\u00D7").map { rule.onNodeWithContentDescription(it).fetchSemanticsNode().boundsInRoot }
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(1_000)
        val before = places()
        rule.runOnUiThread { state.value = state.value.copy(loading = true); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }
        rule.mainClock.advanceTimeBy(1_000)
        assertEquals(before, places())
        repeat(80) { rule.mainClock.advanceTimeBy(50) }
        rule.onNodeWithText("Asking YouTube", substring = true).assertExists()
        assertEquals(before, places())
        captureScreenRoboImage("src/test/screenshots/player_loading.png")
    }

    @Test fun `statistics`() {
        fill()
        val today = LocalDate.now()
        for (m in 0..9) for ((id, h) in listOf("pride" to 7 - m % 4, "time" to m % 3, "sherlock" to 2)) model.library.listened(h * 3600L, today.minusMonths(m.toLong()), model.library.now.book(id))
        show()
        rule.onNodeWithText("in a row").performClick()
        rule.onNodeWithText("When you will finish").assertExists()
        shot("stats")
        rule.onNodeWithText("Authors").performScrollTo(); shot("stats_authors")
    }
}
