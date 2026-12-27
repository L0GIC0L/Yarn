package com.l0gic0l.materialaudiobook.play

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaConstants
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.materialaudiobook.AudiobookApp
import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Chapter
import com.l0gic0l.materialaudiobook.data.Progress
import com.l0gic0l.materialaudiobook.data.Shelf
import com.l0gic0l.materialaudiobook.data.Spot
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.work.Downloads
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CarTest {
    private fun book(id: String, title: String, author: String, series: String = "", number: Double? = null) = Book(id, title, author, series = series, number = number, tracks = List(4) { Track("Part ${it + 1}", "$id$it", 600.0) })
    private val shelf = Shelf(
        listOf(book("f", "The Fellowship of the Ring", "J. R. R. Tolkien", "The Lord of the Rings", 1.0).copy(tracks = List(4) { Track("Part ${it + 1}", "f$it", 600.0, file = "x") }, marks = listOf(Chapter("Prologue", 0, 0), Chapter("A Long-expected Party", 0, 60_000))),
            book("t", "The Two Towers", "J. R. R. Tolkien", "The Lord of the Rings", 2.0), book("e", "Emma", "Jane Austen").copy(shelves = listOf("Night"))),
        mapOf("f" to Progress(Spot(1, 300_000), heard = 5)),
    )
    private val car = Car(shelf, null) { Uri.parse("content://c/${it.id}") }
    private fun titles(id: String) = car.inside(id)!!.map { it.mediaMetadata.title.toString() }
    private val MediaItem.group get() = mediaMetadata.extras!!.getString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE)

    @Test fun `what a car shows`() {
        assertEquals(listOf("Listen", "Chapters", "Downloaded", "Library"), titles(Car.ROOT))
        assertEquals(listOf("Continue" to "f", "Next in the series" to "t", "Waiting for you" to "e"), car.inside(Car.LISTEN)!!.map { it.group to it.mediaId })
        assertEquals(listOf("The Fellowship of the Ring"), titles(Car.DOWNLOADED))
        assertEquals(listOf("All books", "The Lord of the Rings", "Night", "Jane Austen", "J. R. R. Tolkien"), titles(Car.LIBRARY))
        assertEquals(listOf("1. The Fellowship of the Ring", "2. The Two Towers"), titles("series:The Lord of the Rings"))
        assertEquals(listOf("Emma"), titles("category:Night"))
        assertEquals(listOf("Prologue", "A Long-expected Party", "\u25B6 Part 2", "Part 3", "Part 4"), titles(Car.CHAPTERS))
        assertNull(car.inside("nowhere"))
        val book = car.inside(Car.LISTEN)!![0].mediaMetadata.extras!!
        assertEquals(0.375, book.getDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE), 0.001)
        assertEquals(MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED, book.getLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS))
        // Everything that can be opened can be found by its id, or the car may not follow it.
        for (id in listOf(Car.ROOT, Car.LIBRARY)) for (i in car.inside(id)!!) assertEquals(i.mediaId, car.find(i.mediaId)?.mediaId)
        assertEquals("Listen", car.find(Car.LISTEN)?.mediaMetadata?.title)
    }

    @Test fun `choosing and searching`() {
        val party = car.search("long expected".replace(' ', '-')).single()
        assertEquals("f" to Spot(0, 60_000), Car.chosen(shelf, party.mediaId)!!.let { it.first.id to it.second })
        assertEquals("e" to null, Car.chosen(shelf, "e")!!.let { it.first.id to it.second })
        assertEquals("f" to null, Car.chosen(shelf, "f/2")!!.let { it.first.id to it.second })
        assertNull(Car.chosen(shelf, "gone"))
        assertEquals(listOf("t"), car.search("towers tolkien").map { it.mediaId })
        assertTrue(car.search(" ").isEmpty())
    }

    @Test fun `a book without a cover has a drawn one`() {
        val app = ApplicationProvider.getApplicationContext<Application>() as AudiobookApp
        val b = book("covers", "Emma", "Jane Austen")
        app.library.add(b)
        val address = Covers.of(app, b)
        val picture = app.contentResolver.openInputStream(address)!!.use { BitmapFactory.decodeStream(it) }
        assertEquals(512, picture.width)
        assertNotEquals(address, Covers.of(app, b.copy(title = "Emma, again")))
        assertTrue(runCatching { app.contentResolver.openInputStream(Uri.parse("content://${address.authority}/other/1")) }.isFailure)
        app.library.remove(b.id)
    }

    @Test fun `the next parts to fetch`() {
        val b = book("b", "B", "").let { it.copy(tracks = it.tracks.mapIndexed { i, t -> if (i == 2) t.copy(file = "x") else t }) }
        assertEquals(listOf(1, 3), Downloads.wanted(b, 1, 3))
        assertEquals(emptyList<Int>(), Downloads.wanted(b, 1, 0))
    }
}
