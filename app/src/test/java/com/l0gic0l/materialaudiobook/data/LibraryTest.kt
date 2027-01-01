package com.l0gic0l.materialaudiobook.data

import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.TestScope
import com.l0gic0l.materialaudiobook.ui.library.Filter
import com.l0gic0l.materialaudiobook.ui.library.glance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LibraryTest {
    @get:Rule val dir = TemporaryFolder()

    private object Backwards : Vault {
        override fun seal(text: String) = text.reversed()
        override fun open(sealed: String) = sealed.reversed()
    }

    private fun TestScope.library() = Library(Store(dir.root), File(dir.root, "books"), backgroundScope, StandardTestDispatcher(testScheduler), Backwards)
    private fun book(vararg urls: String) = Book("b", "Book", tracks = urls.map { Track(it, it, 100.0) })

    @Test fun `places in a book`() {
        val b = book("1", "2", "3").copy(marks = listOf(Chapter("A", 1, 0), Chapter("B", 1, 60_000)))
        assertEquals(300_000, b.length)
        assertEquals(Spot(1, 50_000), b.spotAt(150_000))
        assertEquals(150_000, b.elapsed(Spot(1, 50_000)))
        assertEquals(listOf("1", "A", "B", "3"), b.chapters.map { it.title })
        assertEquals(2, b.chapterAt(Spot(1, 60_000)))
        assertEquals(60_000L, b.chapterEnd(1))
        assertEquals(100_000L, b.chapterEnd(2))
        assertEquals(0.5f, Progress(Spot(1, 50_000)).part(b))
        // Without audio nothing falls over.
        Book("e", "Empty").let { assertEquals(Spot(), it.spotAt(5)); assertEquals(0, it.length); assertEquals(0f, Progress().part(it)) }
    }

    @Test fun `everything is there again the next time, and secrets are locked on disk`() = runTest {
        val l = library()
        advanceTimeBy(1)
        l.add(book("1"))
        l.progress("b") { copy(spot = Spot(0, 42), heard = 7) }
        l.prefs { copy(back = 5) }
        l.addSource(Source("s", SourceKind.SHELF, "Home", "http://nas", "secret"))
        advanceTimeBy(2_000)
        val again = library().now
        assertEquals(42, again.progress["b"]!!.spot.at)
        assertEquals(5, again.prefs.back)
        assertEquals("secret", again.sources[0].token)
        assertFalse("secret" in File(dir.root, "sources.json").readText())
        assertFalse("secret" in l.backup())
    }

    private fun episode(n: Int, address: String = "https://a/$n.mp3?updated=1", guid: String = "g$n") = Track("E$n", address, 6000.0, guid = guid, day = n * 86_400L)

    @Test fun `each episode of a show has its own place`() {
        val b = Book("s", "Show", tracks = List(4) { episode(it) }, show = true)
        // It begins with the newest, and goes on where the person was.
        assertEquals(Spot(3), Progress().entry(b))
        val p = Progress(Spot(1), heard = 1).reached(b, Spot(1, 90_000)).reached(b, Spot(3, 5_000))
        assertEquals(Spot(1, 90_000), p.spotIn(b, 1))
        assertEquals(Spot(3, 5_000), p.spotIn(b, 3))
        assertEquals(Spot(1), p.entry(b).copy(at = 0))
        // The thanks at the end need not be heard.
        val done = p.reached(b, Spot(3, 5_950_000))
        assertTrue("g3" in done.done)
        assertEquals(Spot(3), done.spotIn(b, 3))
        assertEquals(Spot(2), done.copy(spot = Spot(3, 5_950_000)).entry(b))
        assertEquals(0.5f, Progress(Spot(1, 3_000_000), heard = 1).part(b))
        assertEquals(3_000_000L, b.left(Spot(1, 3_000_000)))
    }

    @Test fun `a show keeps its old episodes and its places when the feed moves on`() = runTest {
        val l = library()
        // As an earlier version of the app has written it down: without names, and nobody has said that it is a show.
        l.add(Book("s", "Show", tracks = List(3) { episode(it, guid = "").copy(file = "$it.mp3") }))
        l.progress("s") { copy(spot = Spot(1, 7), heard = 1) }
        l.add(Book("s", "Show", tracks = List(3) { episode(it + 1, "https://a/${it + 1}.mp3?updated=2") }, show = true))
        val b = l.now.books[0]
        assertEquals(listOf("E0", "E1", "E2", "E3"), b.tracks.map { it.title })
        assertEquals(listOf("0.mp3", "1.mp3", "2.mp3", null), b.tracks.map { it.file })
        assertEquals("https://a/1.mp3?updated=2", b.tracks[1].url)
        assertEquals(Spot(1, 7), l.now.of(b).spot)
        // The person knows better.
        l.change("s") { copy(show = false) }
        l.add(b.copy(show = true))
        assertEquals(false, l.now.books[0].show)
    }

    @Test fun `new episodes in front do not move the place`() = runTest {
        val l = library()
        l.add(book("1", "2"))
        l.changeTrack("b", 1) { copy(file = "0002.mp3") }
        l.progress("b") { copy(spot = Spot(1, 9), bookmarks = listOf(Bookmark(1, Spot(0, 3)))) }
        l.add(book("0", "1", "2"))
        assertEquals(Spot(2, 9), l.now.progress["b"]!!.spot)
        assertEquals(Spot(1, 3), l.now.progress["b"]!!.bookmarks[0].spot)
        assertEquals("0002.mp3", l.now.books[0].tracks[2].file)
    }

    @Test fun `downloads in a folder of the person`() = runTest {
        val there = hashSetOf("content://x/1", "content://x/other")
        val l = Library(Store(dir.root), File(dir.root, "books"), backgroundScope, StandardTestDispatcher(testScheduler), Backwards, object : Outside {
            override fun inside(folder: String) = there.toSet()
            override fun delete(folder: String, files: List<String>) { there.removeAll(files.toSet()) }
        })
        l.prefs { copy(folder = "content://x") }
        l.add(book("1", "2"))
        l.change("b") { copy(folder = "content://x/b", tracks = listOf(tracks[0].copy(file = "content://x/1"), tracks[1].copy(file = "content://x/gone"))) }
        // What the person deleted with another app is played from the web again.
        assertEquals(listOf("content://x/1", null), l.copiesOf(l.now.books[0]))
        assertFalse("content://" in l.backup())
        l.restore(l.backup())
        assertEquals("content://x", l.now.prefs.folder)
        l.deleteDownloads("b")
        advanceTimeBy(1)
        assertEquals(setOf("content://x/other"), there)
        assertNull(l.now.books[0].folder)
    }

    @Test fun `a removed book can come back`() = runTest {
        val l = library()
        l.add(book("1"))
        val b = l.now.books[0]
        l.remove("b")
        assertNull(l.now.book("b"))
        l.restore(b, Progress(Spot(0, 5)))
        assertEquals(5, l.now.of(b).spot.at)
    }

    @Test fun `a backup adds and keeps the later place`() = runTest {
        val l = library()
        l.add(book("1"))
        l.progress("b") { copy(heard = 10, spot = Spot(0, 1)) }
        val text = l.backup()
        l.progress("b") { copy(heard = 20, spot = Spot(0, 2)) }
        l.restore(text)
        assertEquals(2, l.now.progress["b"]!!.spot.at)
        assertEquals(1, l.now.books.size)
    }

    @Test fun `days in a row`() {
        val today = LocalDate.of(2026, 3, 1)
        val s = Shelf(days = mapOf("2026-02-28" to 100L, "2026-02-27" to 100L, "2026-02-25" to 100L))
        assertEquals(2, s.streak(today))
        assertEquals(3, s.copy(days = s.days + ("2026-03-01" to 60L)).streak(today))
        assertEquals(0, Shelf().streak(today))
    }

    @Test fun `a broken file does not stop the app`() = runTest {
        File(dir.root, "books.json").writeText("{oops")
        assertTrue(library().now.books.isEmpty())
        assertTrue(File(dir.root, "books.json.broken").exists())
    }

    @Test fun `videos are split by their chapters, and stay so`() = runTest {
        val l = library()
        l.add(book("1", "2"))
        l.change("b") { copy(shelves = listOf("Classics"), cover = "/own.jpg") }
        l.split("2", listOf(Chapter("One", 0, 0), Chapter("Two", 0, 50_000)))
        l.split("1", listOf(Chapter("Whole", 0, 0)))
        assertEquals(listOf("1", "One", "Two"), l.now.book("b")!!.chapters.map { it.title })
        // A second time changes nothing.
        l.split("2", listOf(Chapter("X", 0, 0), Chapter("Y", 0, 1)))
        assertEquals(listOf("1", "One", "Two"), l.now.book("b")!!.chapters.map { it.title })
        l.add(book("0", "1", "2"))
        assertEquals(listOf("0", "1", "One", "Two"), l.now.book("b")!!.chapters.map { it.title })
        assertEquals(listOf("Classics"), l.now.categories)
        assertEquals("/own.jpg", l.now.book("b")!!.cover)
    }

    @Test fun `statistics by month and author`() = runTest {
        val l = library()
        val today = LocalDate.of(2026, 3, 10)
        val b = book("1", "2").copy(author = "Jane Austen", tracks = listOf(Track("1", "1", 7200.0)))
        l.add(b)
        l.listened(1800, today, b)
        l.listened(1800, today.minusDays(1), b)
        l.listened(600, LocalDate.of(2026, 1, 3))
        l.progress("b") { copy(heard = 1, spot = Spot(0, 0), speed = 2f) }
        val stats = Stats(l.now, today)
        assertEquals(4200L, stats.seconds)
        assertEquals(listOf(600L, 0L, 3600L), stats.months.takeLast(3).map { it.second })
        assertEquals(12, stats.months.size)
        assertEquals(listOf("Jane Austen" to 3600L), stats.authors)
        assertEquals(1800L, stats.pace)
        // An hour is left at double speed, which is two days of half an hour.
        assertEquals(today.plusDays(2), stats.ends(l.now.books[0]))
        assertEquals(3_600_000L, l.now.left(b))
        // One that waits comes on top, at the usual speed, and a show or a finished book does not.
        l.add(book("1").copy(id = "w", link = "w", tracks = listOf(Track("1", "w1", 3600.0))))
        l.add(book("1").copy(id = "s", link = "s", tracks = listOf(Track("1", "s1", 3600.0)), show = true))
        l.add(book("1").copy(id = "f", link = "f", tracks = listOf(Track("1", "f1", 3600.0)))); l.progress("f") { copy(finished = true) }
        assertEquals(today.plusDays(4), Stats(l.now, today).ends())
        assertEquals(1 to 3_600_000L, l.now.glance(Filter.STARTED)); assertEquals(2 to 3_600_000L, l.now.glance(Filter.NEW)); assertEquals(1 to 3_600_000L, l.now.glance(Filter.FINISHED))
        listOf("w", "s", "f").forEach { l.remove(it) }
        // What was heard outlives the book, and comes along in a backup without counting twice.
        val text = l.backup()
        l.remove("b")
        l.restore(text)
        assertEquals(listOf("Jane Austen" to 3600L), Stats(l.now, today).authors)
    }

    @Test fun `copies that came ahead go once they are heard`() = runTest {
        val l = library()
        l.add(book("1", "2", "3"))
        l.change("b") { copy(tracks = tracks.mapIndexed { i, t -> t.copy(file = "$i", ahead = i != 1) }) }
        l.clearHeard("b", 2)
        assertEquals(listOf(null, "1", "2"), l.now.books[0].tracks.map { it.file })
    }
}
