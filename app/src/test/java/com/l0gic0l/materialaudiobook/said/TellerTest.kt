package com.l0gic0l.materialaudiobook.said

import android.app.Application
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Library
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.Store
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.data.Vault
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.tritomite.client.Tritomite
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The story so far: it knows all that was heard, and nothing else. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TellerTest {
    @get:Rule val dir = TemporaryFolder()

    private object Open : Vault { override fun seal(text: String) = text; override fun open(sealed: String) = sealed }
    private val library by lazy { Library(Store(dir.root), File(dir.root, "books"), CoroutineScope(Dispatchers.Default), Dispatchers.IO, Open) }

    /** Says the number of its second every second, in every track. Like the real one it hears further than it was asked to. */
    private inner class Ears : Hearing {
        override val texts = Texts(File(dir.root, "words"))
        override var deaf = false
        val heard = mutableListOf<Pair<Int, LongRange>>()
        override suspend fun writeRange(book: Book, n: Int, range: LongRange, onMore: suspend () -> Unit) {
            val gap = texts.gap(book, n, range.first, range.last) ?: return
            heard += n to gap
            val at = (gap.first / 1000 until gap.last / 1000 + 100).map { it * 1000 }
            texts.add(book.id, book.tracks[n].url, Piece(gap.first, gap.last + 100_000, at.map { "t${n}s${it / 1000}." }, at))
            onMore()
        }
    }
    private val ears by lazy { Ears() }
    private val asked = mutableListOf<Pair<String, String>>()
    private var refuse = false
    private val pen = Pen { system, prompt, _ -> if (refuse) throw Trouble("No"); asked += system to prompt; "Note ${asked.size}. " + "It goes on like that. ".repeat(25) }
    private fun teller() = Teller(library, ears, Tritomite(RuntimeEnvironment.getApplication()), File(dir.root, "stories"), pen)
    private val teller by lazy { teller() }

    private fun book(tracks: Int, minutes: Int, show: Boolean? = null) = Book("b", "Secret Title", "Secret Author", tracks = List(tracks) { Track("Secret chapter $it", "u$it", minutes * 60.0) }, show = show).also(library::add)
    private fun tell(to: Spot, whole: Boolean = true) = runBlocking { teller.tell("b", to, whole) }
    private fun said() = Regex("t(\\d+)s(\\d+)").findAll(asked.joinToString(" ") { it.second }).map { it.groupValues[1].toInt() to it.groupValues[2].toInt() }.toSet()

    @Test fun `nothing beyond the place is told`() {
        book(3, 20)
        val s = tell(Spot(1, 605_000))
        assertEquals((0 until 1200).map { 0 to it }.toSet() + (0 until 605).map { 1 to it }, said())
        assertTrue("more is written down than may be told", ears.texts.words(library.now.book("b")!!, 1).any { it.at > 605_000 })
        assertTrue("a model may know how a famous book ends", asked.none { "Secret" in it.first + it.second })
        assertTrue(s.last.endsWith("t1s604.")); assertFalse("t1s605" in s.last)
        assertEquals(Spot(1, 605_000), s.until); assertTrue(s.whole)
    }

    @Test fun `what was noted once is not asked for again`() {
        book(3, 20)
        tell(Spot(1, 605_000))
        // Three passages of the first track, two of the second, and the story.
        assertEquals(6, asked.size); asked.clear(); ears.heard.clear()
        assertEquals(teller.stories.value["b"], tell(Spot(1, 605_000))); assertEquals(0, asked.size); assertEquals(0, ears.heard.size)
        // Further on, only the passage that has grown, the new one, and the story.
        tell(Spot(1, 1_100_000)); assertEquals(3, asked.size)
        asked.clear()
        // A new start of the app knows the story, and the notes.
        val again = teller()
        runBlocking { again.look("b"); assertEquals(Spot(1, 1_100_000), again.stories.value["b"]!!.until); again.tell("b", Spot(1, 1_100_000), true) }
        assertEquals(0, asked.size)
        runBlocking { again.drop("b") }; assertNull(again.stories.value["b"]); assertEquals(0, File(dir.root, "stories").list()!!.size)
    }

    @Test fun `an old story is not shown to whoever went back`() {
        val b = book(3, 20)
        val s = tell(Spot(1, 605_000))
        assertNotNull(Teller.fitting(s, b, Spot(1, 605_000))); assertNotNull(Teller.fitting(s, b, Spot(2, 0)))
        assertNull(Teller.fitting(s, b, Spot(1, 604_000))); assertNull(Teller.fitting(s, b, Spot(0, 900_000)))
        assertNull("the tracks have moved", Teller.fitting(s, b.copy(tracks = b.tracks.drop(1)), Spot(1, 700_000)))
    }

    @Test fun `only the last stretch`() {
        book(6, 20)
        assertTrue(teller.unheard(library.now.book("b")!!, Spot(4, 300_000), true) == 85 * 60_000L)
        val s = tell(Spot(4, 300_000), whole = false)
        assertFalse(s.whole)
        // Half an hour back is 15 minutes into the third track, whose passage began at 8.
        assertEquals((480 until 1200).map { 2 to it }.toSet() + (0 until 1200).map { 3 to it } + (0 until 300).map { 4 to it }, said())
    }

    @Test fun `an episode stands for itself`() {
        book(3, 20, show = true)
        tell(Spot(1, 605_000)); assertEquals(setOf(1), said().map { it.first }.toSet())
        assertFalse(Teller.worth(library.now.book("b")!!, Spot(2, 1_000))); assertTrue(Teller.worth(library.now.book("b")!!.copy(show = false), Spot(2, 1_000)))
    }

    @Test fun `a long book fits into the model`() {
        book(60, 30)
        tell(Spot(59, 1_000_000))
        val longest = asked.maxOf { it.second.length }
        assertTrue("$longest letters", longest < 10_000)
        assertEquals("one story", 1, asked.count { Teller.TELL in it.second })
        assertTrue(asked.count { Teller.FOLD in it.second } > 30)
    }

    @Test fun `the newest notes stay as they are`() = runBlocking {
        val put = { l: List<String> -> "(" + l.joinToString("") + ")" }
        fun n(k: Int) = (0 until k).map { ('a' + it).toString() }
        assertEquals(n(7), Teller.folded(n(7)) { put(it) })
        assertEquals(listOf("(abcdef)", "g", "h"), Teller.folded(n(8)) { put(it) })
        assertEquals(listOf("(abcdef)", "(ghijkl)", "m", "n"), Teller.folded(n(14)) { put(it) })
    }

    @Test fun `trouble leaves the old story alone`() {
        book(3, 20)
        val s = tell(Spot(0, 605_000))
        refuse = true
        assertEquals("No", assertThrows(Trouble::class.java) { tell(Spot(1, 605_000)) }.message)
        assertEquals(s, teller.stories.value["b"])
        refuse = false; asked.clear()
        // What was heard the first time is not listened to again.
        ears.heard.clear(); tell(Spot(1, 605_000)); assertEquals(0, ears.heard.size)
    }

    @Test fun `the last words`() {
        fun words(t: String) = t.split(' ').mapIndexed { i, w -> Word(w, i * 300L) }
        assertEquals("And then he opened the door to the garden.", Teller.lastOf(words("It rained. And then he opened the door to the garden.")))
        assertEquals("He took the lamp from its hook on the wall. Then she\u2026", Teller.lastOf(words("Yes. He took the lamp from its hook on the wall. Then she")))
        assertEquals("If you do not marry Mr. Collins, I will not see you.", Teller.lastOf(words("Well. \u201CIf you do not marry Mr. Collins, I will not see you.\u201D")))
    }

    @Test fun `without a speech model`() {
        val b = book(2, 20)
        ears.deaf = true
        assertTrue(teller.deaf(b, Spot(1, 0), true))
        runBlocking { ears.writeRange(b, 0, 0L..1_200_000L) {} }
        assertFalse("all of it is written down already", teller.deaf(b, Spot(1, 0), true))
    }
}
