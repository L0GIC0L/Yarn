package com.l0gic0l.materialaudiobook.source

/** A video that may be a part of a book, and whether it is taken. */
data class Part(val hit: Hit, val on: Boolean = true)

/** Tells from the titles of videos which of them are parts of one book, and in which order. */
object Parts {
    private const val NUMBER = "\\d{1,4}|[ivxl]{1,7}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve"
    private const val NAMES = "parts?|pt|chapters?|chap|ch|book|volume|vol|episode|ep|section|disc|cd|tape|partie|chapitre|tome|teil|kapitel|band|folge|parte|cap[ií]tulo|libro|cz\u0119\u015b\u0107|rozdzia\u0142|hoofdstuk|deel"
    private val MARK = Regex(
        // "Part 3", "Chapters 4-6", "PT 1", "Vol. 3 of 3"
        "(?i)(?:\\b(?:$NAMES)(?!\\p{L})\\.?\\s*#?\\s*($NUMBER)\\b" +
            // "#3", "3 of 9", "3/9"
            "|#(\\d{1,4})\\b|\\b(\\d{1,3})\\s*(?:/|of)\\s*\\d{1,3}\\b" +
            // "01 - A Scandal", but not "3 hours of rain"
            "|^\\W*(\\d{1,3})[a-z]?(?=\\s*[-\u2013\u2014.:)|_]|\\s+\\p{L})(?!\\s*-?\\s*(?:hours?|hrs?|h|minutes|mins?|st|nd|rd|th)\\b))" +
            "(?:\\s*(?:-|\u2013|to|&|and|,)\\s*\\d{1,4}\\b)?(?:\\s*(?:/|of)\\s*\\d{1,3}\\b)?",
    )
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
        return if (wordsOf(head).isNotEmpty()) head else title.substring(mark.range.last + 1).let { rest -> MARK.find(rest)?.let { m -> rest.substring(0, m.range.first).trim(*EDGES).takeIf { wordsOf(it).isNotEmpty() } } ?: rest.replace(MARK, " ") }.trim(*EDGES)
    }

    /** All that a title says except for its numbers. */
    private fun restOf(title: String) = wordsOf(title.replace(MARK, " "))
    private fun alike(x: Set<String>, y: Set<String>) = if (x.isEmpty() || y.isEmpty()) 0.0 else (x intersect y).size.toDouble() / (x union y).size

    private val EDGES = charArrayOf(' ', '-', '\u2013', '\u2014', '|', ':', ',', '(', '[', '.', ')', ']', '\u2022')

    // The author is in some of the titles only.
    private fun wordsOf(name: String): Set<String> = name.lowercase().replace(Regex("\\bby\\s[^|(\\[\u2013-]*"), " ").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() && it !in DULL }.toSet()

    /** Whether two titles name the same book. The words before the number count, or the whole titles when hardly anything else differs. */
    fun sameBook(a: String, b: String): Boolean = alike(wordsOf(nameOf(a)), wordsOf(nameOf(b))) >= 0.7 || alike(restOf(a), restOf(b)) >= 0.85

    /** Whether a playlist called [list] can be the book the video [title] is from. */
    fun fits(list: String, title: String): Boolean {
        val x = wordsOf(list)
        val y = wordsOf(nameOf(title))
        return x.isNotEmpty() && y.isNotEmpty() && (x intersect y).size >= 0.6 * minOf(x.size, y.size)
    }

    /**
     * The videos among [found] that belong with [seed], in order, and after them, not taken, those that might. Of two with
     * the same number only the first is taken.
     */
    fun of(seed: Hit, found: List<Hit>): List<Part> {
        val all = (listOf(seed) + found).distinctBy { it.id }
        val same = if (numbers(seed.title).isEmpty()) listOf(seed) else all.filter { it.id == seed.id || it.author == seed.author && numbers(it.title).isNotEmpty() && sameBook(seed.title, it.title) && it.seconds >= minOf(90.0, seed.seconds) }
        // The video that was asked about wins over its double.
        val seen = hashSetOf(numbers(seed.title))
        val parts = sorted(same).map { Part(it, it.id == seed.id || seen.add(numbers(it.title))) }
        return parts.filter { it.on } + parts.filter { !it.on } + maybe(seed, all.filter { h -> parts.none { it.hit.id == h.id } })
    }

    /** Those of [found] that could be about the book of [seed], the likeliest first. */
    fun maybe(seed: Hit, found: List<Hit>): List<Part> {
        val name = wordsOf(nameOf(seed.title))
        fun score(h: Hit): Double {
            val words = restOf(h.title)
            val fits = if (name.isEmpty()) 0.0 else (name intersect words).size.toDouble() / name.size
            return if (fits < 0.5 || h.seconds < 90) 0.0 else fits + (if (h.author == seed.author) 0.5 else 0.0) + (if (numbers(h.title).isNotEmpty()) 0.2 else 0.0)
        }
        return found.map { it to score(it) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(40).map { Part(it.first, false) }
    }

    /** [parts] with [new] among them: where its number belongs, or else at the end. */
    fun put(parts: List<Hit>, new: Hit): List<Hit> {
        val all = sorted(parts + new)
        return if (numbers(new.title).isNotEmpty() && all - new == parts) all else parts + new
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
