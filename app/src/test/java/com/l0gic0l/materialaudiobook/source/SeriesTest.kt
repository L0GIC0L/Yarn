package com.l0gic0l.materialaudiobook.source

import com.l0gic0l.materialaudiobook.data.Book
import com.l0gic0l.materialaudiobook.data.Progress
import com.l0gic0l.materialaudiobook.data.Shelf
import com.l0gic0l.materialaudiobook.data.ShelfSort
import com.l0gic0l.materialaudiobook.data.Track
import com.l0gic0l.materialaudiobook.data.UiPrefs
import com.l0gic0l.materialaudiobook.ui.library.Filter
import com.l0gic0l.materialaudiobook.ui.library.View
import com.l0gic0l.materialaudiobook.ui.library.listed
import com.l0gic0l.materialaudiobook.ui.library.numbered
import com.l0gic0l.materialaudiobook.ui.library.piles
import com.l0gic0l.materialaudiobook.ui.library.together
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesTest {
    @Test fun `the series in a title`() {
        fun of(title: String) = Series.of(title)?.let { it.name to it.number }
        assertEquals("The Lord of the Rings" to 2.0, of("The Two Towers (The Lord of the Rings, Book 2)"))
        assertEquals("The Lord of the Rings" to 2.0, of("The Two Towers: The Lord of the Rings, Book Two"))
        assertEquals("The Lord of the Rings" to 3.0, of("The Lord of the Rings, Book 3: The Return of the King"))
        assertEquals("Mistborn" to 1.0, of("The Final Empire [Mistborn #1] Unabridged"))
        assertEquals("The Stormlight Archive" to 2.5, of("Edgedancer - The Stormlight Archive, Book 2.5"))
        assertEquals("Les Mis\u00e9rables" to 2.0, of("Les Mis\u00e9rables, Vol. 2"))
        assertEquals("Decline and Fall" to 4.0, of("Decline and Fall, Volume IV"))
        for (t in listOf("Pride and Prejudice", "The Jungle Book", "Fahrenheit 451", "Catch-22", "1984", "The Book of Three", "Emma (version 2)", "The Time Machine (Unabridged)")) assertNull(t, Series.of(t))
    }

    private fun book(id: String, series: String = "", number: Double? = null, author: String = "") = Book(id, id, author, series = series, number = number, tracks = listOf(Track("1", id, 60.0)))

    @Test fun `books lie on piles`() {
        val shelf = Shelf(listOf(book("b", "S", 2.0, "Jane Austen"), book("x", author = "H. G. Wells").copy(shelves = listOf("Night")), book("a", "s", 1.0, "Jane Austen"), book("lone", "T")), prefs = UiPrefs(sort = ShelfSort.TITLE))
        fun look(view: View, stacks: Boolean = true) = piles(shelf.listed(Filter.ALL, ""), view, stacks).map { p -> p.name to p.books.map { it.id } }
        assertEquals(listOf("s" to listOf("a", "b"), "" to listOf("lone"), "" to listOf("x")), look(View.BOOKS))
        assertEquals(4, look(View.BOOKS, false).size)
        assertEquals(listOf("s" to listOf("a", "b"), "T" to listOf("lone")), look(View.SERIES))
        assertEquals(listOf("Night" to listOf("x")), look(View.CATEGORIES))
        assertEquals(listOf("Jane Austen", "H. G. Wells"), look(View.AUTHORS).map { it.first })
        assertEquals(listOf("a", "b"), shelf.series("S").map { it.id })
        assertEquals("b", shelf.after(shelf.book("a")!!)?.id)
        assertNull(shelf.copy(progress = mapOf("b" to Progress(finished = true))).after(shelf.book("a")!!))
        assertNull(shelf.after(shelf.book("x")!!))
        // Finished ones can be left out, but not from a search.
        val hiding = shelf.copy(prefs = UiPrefs(hideFinished = true), progress = mapOf("a" to Progress(finished = true)))
        assertEquals(3, hiding.listed(Filter.ALL, "").size)
        assertEquals(listOf("a"), hiding.listed(Filter.FINISHED, "").map { it.id })
        assertEquals(2, hiding.listed(Filter.ALL, "austen").size)
    }

    @Test fun `numbers in a series stay where they fit`() {
        assertEquals(listOf(3.0, 5.0), numbered(listOf(book("a", "S", 3.0), book("b", "S", 5.0))).values.toList())
        assertEquals(listOf(1.0, 2.0), numbered(listOf(book("b", "S", 5.0), book("a", "S", 3.0))).values.toList())
        assertEquals(listOf(1.0, 2.0), numbered(listOf(book("a", "S", 3.0), book("b"))).values.toList())
        assertEquals(listOf("a", "b", "new"), together(listOf(book("b", "S", 2.0), book("a", "S", 1.0)), listOf(book("new"))).map { it.id })
    }
}
