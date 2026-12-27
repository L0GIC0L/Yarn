package com.l0gic0l.materialaudiobook.source

/** A video that may be a part of a book, and whether it is taken. */
data class Part(val hit: Hit, val on: Boolean = true)

/** Tells from the titles of videos which of them are parts of one book, and in which order. */
object Parts {
    private const val NUMBER = "\\d{1,4}|[ivxl]{1,7}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve"
    private val MARK = Regex("(?i)(?:\\b(?:part|parts|pt|chapter|chapters|ch|chap|book|volume|vol|episode|ep|section|disc|cd|tape)\\b\\.?\\s*#?\\s*($NUMBER)\\b|#(\\d{1,4})\\b|\\b(\\d{1,3})\\s*(?:/|of)\\s*\\d{1,3}\\b)(?:\\s*(?:-|\u2013|to|&|and|,)\\s*\\d{1,4}\\b)?(?:\\s*(?:/|of)\\s*\\d{1,3}\\b)?")
    private val WORDS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve")
    /** What says nothing about which book it is. */
    private val DULL = setOf("the", "a", "an", "of", "and", "full", "complete", "unabridged", "audiobook", "audiobooks", "audio", "book", "books", "free", "read", "with", "for", "in", "hd")

    /** The numbers in a title, "Book 2, Chapter 5 of 9" being 2 and 5. Empty when it names no part. */
    fun numbers(title: String): List<Int> = MARK.findAll(title).mapNotNull { m -> m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.let(::valueOf) }.toList()

    private fun valueOf(word: String): Int? = word.lowercase().let { w -> w.toIntOrNull() ?: (WORDS.indexOf(w) + 1).takeIf { it > 0 } ?: roman(w) }

    private fun roman(w: String): Int? {
        val v = w.map { mapOf('i' to 1, 'v' to 5, 'x' to 10, 'l' to 50)[it] ?: return null }
        return v.indices.sumOf { i -> if (i + 1 < v.size && v[i] < v[i + 1]) -v[i] else v[i] }.takeIf { it > 0 }
    }

    /** What stands before the number, or behind it when that is where the title begins. */
    fun nameOf(title: String): String {
        val mark = MARK.find(title) ?: return title.trim()
        val head = title.substring(0, mark.range.first).trim(*EDGES)
        return if (wordsOf(head).isNotEmpty()) head else title.substring(mark.range.last + 1).replace(MARK, " ").trim(*EDGES)
    }
    private val EDGES = charArrayOf(' ', '-', '\u2013', '\u2014', '|', ':', ',', '(', '[', '.', ')', ']', '\u2022')

    // The author is in some of the titles only.
    private fun wordsOf(name: String): Set<String> = name.lowercase().replace(Regex("\\bby\\s[^|(\\[\u2013-]*"), " ").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in DULL }.toSet()

    fun sameBook(a: String, b: String): Boolean {
        val x = wordsOf(nameOf(a))
        val y = wordsOf(nameOf(b))
        return x.isNotEmpty() && y.isNotEmpty() && (x intersect y).size >= 0.7 * (x union y).size
    }

    /** Whether a playlist called [list] can be the book the video [title] is from. */
    fun fits(list: String, title: String): Boolean {
        val x = wordsOf(list)
        val y = wordsOf(nameOf(title))
        return x.isNotEmpty() && y.isNotEmpty() && (x intersect y).size >= 0.6 * minOf(x.size, y.size)
    }

    /** The videos among [found] that belong with [seed], in order. Of two with the same number only the first is taken. */
    fun of(seed: Hit, found: List<Hit>): List<Part> {
        if (numbers(seed.title).isEmpty()) return emptyList()
        // Channels announce a new part in a video of some seconds.
        val same = (listOf(seed) + found).distinctBy { it.id }.filter { it.id == seed.id || numbers(it.title).isNotEmpty() && sameBook(seed.title, it.title) && it.seconds >= minOf(90.0, seed.seconds) }
        val seen = HashSet<List<Int>>()
        return sorted(same).map { Part(it, seen.add(numbers(it.title))) }
    }

    fun sorted(hits: List<Hit>): List<Hit> = hits.sortedWith { a, b ->
        val x = numbers(a.title)
        val y = numbers(b.title)
        x.zip(y).firstOrNull { (p, q) -> p != q }?.let { (p, q) -> p.compareTo(q) } ?: x.size.compareTo(y.size)
    }

    /** The numbers that are not there, where the parts simply count up. */
    fun missing(parts: List<Part>): List<Int> {
        val n = parts.filter { it.on }.map { numbers(it.hit.title) }
        if (n.isEmpty() || n.any { it.size != 1 }) return emptyList()
        val all = n.map { it[0] }.toSet()
        return (1..all.max()).filter { it !in all }.take(20)
    }
}
