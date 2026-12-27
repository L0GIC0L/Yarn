package com.l0gic0l.materialaudiobook.said

import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.source.Trouble
import com.l0gic0l.materialaudiobook.source.YouTube
import com.l0gic0l.materialaudiobook.source.parse
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.sin
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TextsTest {
    @get:Rule val folder = TemporaryFolder()
    private val book = Book("b/../1", "A Tale", tracks = listOf(Track("One", "u1", 60.0), Track("Two", "u2", 60.0)))

    private fun piece(from: Long, until: Long, text: String) = text.split(' ').let { w -> Piece(from, until, w, w.indices.map { from + it * 300L }) }

    @Test fun `what was written down is there after a new start, and found`() {
        val texts = Texts(folder.root)
        texts.add(book.id, "u1", piece(20_000, 40_000, "it was the worst of times,"))
        texts.add(book.id, "u1", piece(0, 20_000, "It was the best of times;"))
        texts.add(book.id, "u2", piece(0, 5_000, "The Best-known time"))
        val again = Texts(folder.root)
        assertEquals(listOf(0L, 20_000L), again.of(book.id, "u1").value.map { it.from })
        assertEquals(45f / 120, again.part(book), 0.001f)
        assertEquals(5_000L..60_000L, again.missing(book, 1))
        // Two writers at the same place leave no word twice.
        again.add(book.id, "u2", piece(4_000, 9_000, "x x x x y z"))
        assertEquals(listOf("The", "Best-known", "time", "y", "z"), again.of(book.id, "u2").value.flatMap { it.words })
        val box = ByteArrayOutputStream().also(again::pack).toByteArray()
        val other = Texts(File(folder.root.parentFile, folder.root.name + "-2"))
        assertEquals(2, other.unpack(box.inputStream()))
        assertEquals(0, other.unpack(box.inputStream()))
        assertEquals(again.find(book, "times"), other.find(book, "times"))
        other.drop(book.id)
        assertEquals(listOf(Spot(0, 900), Spot(0, 20_000)), again.find(book, "best of").map { it.spot } + again.find(book, "It was the wor").map { it.spot })
        val f = again.find(book, "BEST of TIMES").single()
        assertEquals("It was the", f.before); assertEquals("best of times;", f.match); assertTrue(f.after.startsWith("it was the worst"))
        assertEquals(3, again.find(book, "times").size + again.find(book, "time").count { it.spot.track == 1 })
        assertTrue(again.find(book, " ,").isEmpty())
        // The name of a book cannot lead out of the folder.
        assertTrue(folder.root.listFiles()!!.single().isDirectory)
        again.drop(book.id)
        assertTrue(again.of(book.id, "u1").value.isEmpty())
        assertTrue(folder.root.listFiles()!!.isEmpty())
    }

    @Test fun `a line that was cut off when the phone died spoils nothing`() {
        Texts(folder.root).add("x", "u", piece(0, 9_000, "all is well"))
        folder.root.walk().first { it.isFile }.appendText("{\"from\":9000,\"un")
        assertEquals(1, Texts(folder.root).of("x", "u").value.size)
    }

    @Test fun `gaps`() {
        val p = listOf(Piece(0, 20_000), Piece(20_100, 40_000), Piece(60_000, 80_000))
        assertEquals(40_000L..60_000L, Texts.gap(p, 5_000, 100_000))
        assertEquals(80_000L..100_000L, Texts.gap(p, 60_000, 100_000))
        assertEquals(40_000L..50_000L, Texts.gap(p, 0, 50_000))
        assertNull(Texts.gap(p, 0, 40_000))
        assertEquals(0L..10L * 1000, Texts.gap(emptyList(), 0, 10_000))
    }

    @Test fun `lines end with sentences and pauses`() {
        val words = "He sat down on the stone. \u201CWell,\u201D he said, \u201Cthat is that.\u201D And then nothing".split(' ').mapIndexed { i, w -> Word(w, i * 300L + if (i > 13) 5_000 else 0) }
        assertEquals(listOf("He sat down on the stone.", "\u201CWell,\u201D he said, \u201Cthat is that.\u201D", "And then", "nothing").map { it.split(' ').size }.sum(), words.size)
        val lines = Texts.lines(words).map { l -> l.joinToString(" ") { it.text } }
        assertEquals("He sat down on the stone.", lines[0])
        assertEquals("\u201CWell,\u201D he said, \u201Cthat is that.\u201D", lines[1])
        assertEquals(words.size, Texts.lines(words).sumOf { it.size })
        val long = Texts.lines("It began. It is a truth universally acknowledged that a single man in possession of a good fortune must want a wife. However".split(' ').mapIndexed { i, w -> Word(w, i * 300L) })
        assertEquals("It is a truth universally acknowledged that a single man in possession of a good fortune must want a wife.", Texts.sentence(long.flatten(), long[1]).joinToString(" ") { it.text })
        assertTrue(Texts.lines(List(100) { Word("la", it * 100L) }).all { it.size <= 14 })
    }

    @Test fun `pieces of words are put together`() {
        val (words, at) = Voices.joined(arrayOf(" Af", "ter", " ear", "ly", " night", "f", "all", ",", " the", " ", "x", "<unk>", " ."), FloatArray(13) { it * 0.5f }, 10_000)
        assertEquals(listOf("After", "early", "nightfall,", "the", "x."), words)
        assertEquals(listOf(10_000L, 10_920L, 11_920L, 13_920L, 14_420L), at)
        assertEquals(emptyList<String>(), Voices.joined(emptyArray(), FloatArray(0), 0).first)
    }

    @Test fun `sound is cut where it is quiet`() {
        val rate = 8_000
        // Loud, with a breath of half a second at 17.
        val sound = FloatArray(rate * 50) { i -> val t = i.toDouble() / rate; if (t in 17.0..17.5) 0f else (0.5 * sin(t * 2000)).toFloat() }
        val takes = ArrayList<Take>()
        val cuts = Cuts { takes += it; true }
        for (i in sound.indices step 1000) cuts.add(3_000 + i * 1000L / rate, rate, sound.copyOfRange(i, i + 1000))
        cuts.finish(53_000)
        assertEquals(3_000, takes[0].from)
        assertEquals(20_250.0, takes[0].until.toDouble(), 200.0)
        assertTrue(takes.all { it.sound.size <= rate * 24 })
        assertEquals(sound.size, takes.sumOf { it.sound.size })
        takes.zipWithNext { a, b -> assertEquals(a.until, b.from) }
        assertFalse(Cuts { false }.add(0, rate, sound))
    }

    @Test fun `a model is unpacked, but not a damaged one`() {
        val bytes = ByteArrayOutputStream().also { out ->
            TarArchiveOutputStream(BZip2CompressorOutputStream(out)).use { t ->
                for ((name, text) in listOf("./m/tokens.txt" to "a 1", "./m/test/0.wav" to "x", "m/../out" to "bad", "../out" to "bad")) { t.putArchiveEntry(TarArchiveEntry(name).apply { size = text.length.toLong() }); t.write(text.toByteArray()); t.closeArchiveEntry() }
            }
        }.toByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val into = File(folder.root, "model").apply { mkdirs() }
        Voices.unpack(bytes.inputStream(), into, sha)
        assertEquals(listOf("tokens.txt"), into.list()!!.toList())
        assertEquals(listOf("model"), folder.root.list()!!.toList())
        assertThrows(Trouble::class.java) { Voices.unpack(bytes.inputStream(), into, "0") }
        assertFalse(into.exists())
    }

    @Test fun `captions of YouTube`() {
        val own = YouTube.captionsOf(parse("""{"events":[{"tStartMs":0,"dDurationMs":900,"segs":[{"utf8":"[Music]"}]},{"tStartMs":1000,"dDurationMs":3000,"segs":[{"utf8":"Call me\nIshmael."}]}]}"""))!!
        assertEquals(listOf("Call", "me", "Ishmael."), own.words)
        assertEquals(1000L, own.at[0]); assertTrue(own.at.zipWithNext().all { (a, b) -> a < b }); assertEquals(4000L, own.until)
        val heard = YouTube.captionsOf(parse("""{"events":[{"tStartMs":0,"dDurationMs":9000,"id":1},{"tStartMs":500,"dDurationMs":4000,"segs":[{"utf8":"some"},{"utf8":" years","tOffsetMs":300},{"utf8":" ago","tOffsetMs":700}]},{"tStartMs":2000,"aAppend":1,"segs":[{"utf8":"\n"}]}]}"""))!!
        assertEquals(listOf("some", "years", "ago"), heard.words)
        assertEquals(listOf(500L, 800L, 1200L), heard.at)
        assertNull(YouTube.captionsOf(parse("""{"events":[]}""")))
    }
}
